package com.carepay.demo.security.keys;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration of the key hierarchy.
 * <p>
 * Every secret value below (master keys and blind-index key) is base64 and is protected by the root key of the selected
 * {@code provider}: with AWS KMS each value is a KMS ciphertext blob, with {@code local} it is the plain key
 * (development only!).
 *
 * @param provider          where the root key lives: {@code auto} (default: AWS KMS when running on AWS, else plain), {@code aws-kms} or {@code local}
 * @param currentMasterKeyVersion optional override of the master key version (0-255) used to wrap new data keys;
 *                                defaults to the highest configured version. Set it to stage a rollout: ship the new
 *                                key to all instances first, then switch the version.
 * @param masterKeys              master key per version (32 bytes AES), keep old versions until all rows are re-wrapped
 * @param blindIndexKey     HMAC key (32+ bytes) for the searchable alias hash
 */
@ConfigurationProperties(prefix = "encryption")
public record EncryptionProperties(
        @DefaultValue("auto") String provider,
        Integer currentMasterKeyVersion,
        Map<Integer, String> masterKeys,
        String blindIndexKey,
        @DefaultValue Maintenance maintenance) {

    @ConstructorBinding
    public EncryptionProperties {
        // compact constructor for spring binding
    }

    /**
     * @param enabled   whether to re-wrap/re-index when the application starts (idempotent; disable for huge tables)
     * @param batchSize rows per transaction
     */
    public record Maintenance(@DefaultValue("true") boolean enabled, @DefaultValue("500") int batchSize) {
    }
}
