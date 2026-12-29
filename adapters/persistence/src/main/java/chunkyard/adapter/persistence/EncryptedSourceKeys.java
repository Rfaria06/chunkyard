package chunkyard.adapter.persistence;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import javax.crypto.Cipher;
import javax.crypto.KDF;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.HKDFParameterSpec;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import chunkyard.core.mod.Source;
import chunkyard.core.mod.port.SourceKeys;

/**
 * Encrypts the keys that people gave Chunkyard, so that a copy of the database is not enough to use them. What opens them
 * comes from the secret that Chunkyard shares with the sign-in provider, which is not in the database.
 */
@ApplicationScoped
class EncryptedSourceKeys implements SourceKeys {

    private static final Logger LOG = Logger.getLogger(EncryptedSourceKeys.class);

    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int START_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    private final EntityManager entityManager;
    private final SecretKey secret;
    private final SecureRandom random = new SecureRandom();

    EncryptedSourceKeys(EntityManager entityManager,
            @ConfigProperty(name = "quarkus.oidc.credentials.secret") String clientSecret) {
        this.entityManager = entityManager;
        try {
            this.secret = KDF.getInstance("HKDF-SHA256").deriveKey("AES", HKDFParameterSpec.ofExtract()
                    .addIKM(clientSecret.getBytes(StandardCharsets.UTF_8))
                    .thenExpand("chunkyard mod source keys".getBytes(StandardCharsets.UTF_8), KEY_BYTES));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String nameOf(Source source) {
        return source.name().toLowerCase(Locale.ROOT) + "-key";
    }

    /** Empty as well if the secret is another one now, because then nobody can open what was stored. */
    @Override
    @Transactional
    public Optional<String> find(Source source) {
        SettingEntity setting = entityManager.find(SettingEntity.class, nameOf(source));
        if (setting == null) {
            return Optional.empty();
        }
        byte[] stored = Base64.getDecoder().decode(setting.value);
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, secret, new GCMParameterSpec(TAG_BITS, stored, 0, START_BYTES));
            cipher.updateAAD(nameOf(source).getBytes(StandardCharsets.UTF_8));
            return Optional.of(new String(cipher.doFinal(stored, START_BYTES, stored.length - START_BYTES),
                    StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            LOG.warnf("The key for %s cannot be read anymore, because the client secret for signing in has changed. Enter it"
                    + " again in the settings", source);
            return Optional.empty();
        }
    }

    @Override
    @Transactional
    public void save(Source source, String key) {
        byte[] start = new byte[START_BYTES];
        random.nextBytes(start);
        SettingEntity setting = new SettingEntity();
        setting.name = nameOf(source);
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, secret, new GCMParameterSpec(TAG_BITS, start));
            cipher.updateAAD(setting.name.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(key.getBytes(StandardCharsets.UTF_8));
            byte[] both = Arrays.copyOf(start, START_BYTES + encrypted.length);
            System.arraycopy(encrypted, 0, both, START_BYTES, encrypted.length);
            setting.value = Base64.getEncoder().encodeToString(both);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
        entityManager.merge(setting);
    }

    @Override
    @Transactional
    public void delete(Source source) {
        SettingEntity setting = entityManager.find(SettingEntity.class, nameOf(source));
        if (setting != null) {
            entityManager.remove(setting);
        }
    }
}
