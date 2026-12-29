package chunkyard.adapter.s3;

import java.net.URI;
import java.util.Optional;

import jakarta.enterprise.context.Dependent;

import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Everything is optional, because it is only needed if somebody wants S3. */
@Dependent
class S3Settings {

    @ConfigProperty(name = "chunkyard.s3.endpoint")
    Optional<URI> endpoint;

    @ConfigProperty(name = "chunkyard.s3.region", defaultValue = "us-east-1")
    String region;

    @ConfigProperty(name = "chunkyard.s3.bucket", defaultValue = "chunkyard")
    String bucket;

    @ConfigProperty(name = "chunkyard.s3.access-key")
    Optional<String> accessKey;

    @ConfigProperty(name = "chunkyard.s3.secret-key")
    Optional<String> secretKey;
}
