package chunkyard.adapter.s3;

import java.io.FilterInputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.BackupPlace;
import chunkyard.core.backup.port.BackupStorage;
import io.smallrye.common.annotation.Identifier;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** Keeps backups in a bucket. Only uses the plainest calls, which every S3-compatible storage knows. */
@ApplicationScoped
@Identifier("s3")
class BucketStorage implements BackupStorage {

    private static final int INSUFFICIENT_STORAGE = 507;

    private final String bucket;
    private final String host;
    private final S3Client s3;

    BucketStorage(S3Settings settings) {
        this.bucket = settings.bucket;
        this.host = settings.endpoint.map(endpoint -> endpoint.getHost()).orElse("s3." + settings.region + ".amazonaws.com");
        var client = S3Client.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .region(Region.of(settings.region))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(settings.accessKey.orElse(""), settings.secretKey.orElse(""))))
                // Not every storage knows the newer checksums, and Chunkyard has its own.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                // A storage at home rarely has a domain for each bucket.
                .forcePathStyle(settings.endpoint.isPresent());
        settings.endpoint.ifPresent(client::endpointOverride);
        this.s3 = client.build();
    }

    @PreDestroy
    void close() {
        s3.close();
    }

    @Override
    public Map<String, Long> list(String beginning) {
        Map<String, Long> found = new HashMap<>();
        try {
            s3.listObjectsV2Paginator(request -> request.bucket(bucket).prefix(beginning)).contents()
                    .forEach(object -> found.put(object.key(), object.size()));
        } catch (NoSuchBucketException e) {
            createBucket();
        } catch (SdkException e) {
            throw problem(e);
        }
        return found;
    }

    private void createBucket() {
        try {
            s3.createBucket(request -> request.bucket(bucket));
        } catch (SdkException e) {
            throw problem(e);
        }
    }

    @Override
    public void save(String name, long size, Supplier<InputStream> content) {
        try {
            s3.putObject(request -> request.bucket(bucket).key(name),
                    RequestBody.fromContentProvider(content::get, size, "application/octet-stream"));
        } catch (SdkException e) {
            throw problem(e);
        }
    }

    @Override
    public InputStream open(String name) {
        try {
            return new Unfinished(s3.getObject(request -> request.bucket(bucket).key(name)));
        } catch (NoSuchKeyException e) {
            return InputStream.nullInputStream();
        } catch (SdkException e) {
            throw problem(e);
        }
    }

    @Override
    public void delete(String name) {
        try {
            s3.deleteObject(request -> request.bucket(bucket).key(name));
        } catch (SdkException e) {
            throw problem(e);
        }
    }

    @Override
    public BackupPlace place() {
        return new BackupPlace(host + "/" + bucket, false);
    }

    private static ChunkyardException problem(SdkException e) {
        boolean full = e instanceof AwsServiceException answer && answer.statusCode() == INSUFFICIENT_STORAGE;
        return new ChunkyardException(full ? ErrorCode.DISK_FULL : ErrorCode.BACKUPS_UNREACHABLE, e);
    }

    /** Often only the beginning is needed, and closing alone would still download the rest. */
    private static final class Unfinished extends FilterInputStream {

        private final ResponseInputStream<GetObjectResponse> answer;

        Unfinished(ResponseInputStream<GetObjectResponse> answer) {
            super(answer);
            this.answer = answer;
        }

        @Override
        public void close() {
            answer.abort();
        }
    }
}
