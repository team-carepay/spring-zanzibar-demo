package com.carepay.demo.security.keys;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/** Loads all keys once, through the {@link SecretUnwrapper} of the configured cloud. */
@Component
public class ConfiguredMasterKeyProvider implements MasterKeyProvider {
    static final int MASTER_KEY_BYTES = 32;
    private static final int MIN_BLIND_INDEX_BYTES = 32;

    private final int currentVersion;
    private final Map<Integer, SecretKey> masterKeys = new HashMap<>();
    private final SecretKey blindIndexKey;

    public ConfiguredMasterKeyProvider(final EncryptionProperties properties, final SecretUnwrapper unwrapper) {
        if (properties.masterKeys() == null || properties.masterKeys().isEmpty()) {
            throw new IllegalStateException("encryption.master-keys must define at least one master key");
        }
        properties.masterKeys().forEach((version, secret) -> {
            if (version < 0 || version > 255) {
                throw new IllegalStateException("master key version must be 0-255 (stored in one byte): " + version);
            }
            final byte[] key = unwrapper.unwrap(Base64.getDecoder().decode(secret));
            if (key.length != MASTER_KEY_BYTES) {
                throw new IllegalStateException("master key version " + version + " must be " + MASTER_KEY_BYTES + " bytes, got " + key.length);
            }
            masterKeys.put(version, new SecretKeySpec(key, "AES"));
        });
        currentVersion = properties.currentMasterKeyVersion() != null ? properties.currentMasterKeyVersion() : java.util.Collections.max(masterKeys.keySet());
        if (!masterKeys.containsKey(currentVersion)) {
            throw new IllegalStateException("encryption.current-master-key-version " + currentVersion + " has no master key configured");
        }
        if (properties.blindIndexKey() == null) {
            throw new IllegalStateException("encryption.blind-index-key is required");
        }
        final byte[] index = unwrapper.unwrap(Base64.getDecoder().decode(properties.blindIndexKey()));
        if (index.length < MIN_BLIND_INDEX_BYTES) {
            throw new IllegalStateException("encryption.blind-index-key must be at least " + MIN_BLIND_INDEX_BYTES + " bytes");
        }
        blindIndexKey = new SecretKeySpec(index, "HmacSHA256");
    }

    @Override
    public int currentVersion() {
        return currentVersion;
    }

    @Override
    public SecretKey masterKey(final int version) {
        final SecretKey masterKey = masterKeys.get(version);
        if (masterKey == null) {
            throw new IllegalStateException("No master key configured for version " + version + "; was it retired before all rows were re-wrapped?");
        }
        return masterKey;
    }

    @Override
    public SecretKey blindIndexKey() {
        return blindIndexKey;
    }
}
