package com.carepay.demo.security.keys;

/**
 * The only cloud specific part of the key hierarchy: turns a configured secret (protected by the cloud root key)
 * into raw key bytes. Called at startup, never per row. Implement this for AWS KMS, GCP KMS, Azure Key Vault, Vault
 * transit, ... and select it with {@code encryption.provider}.
 */
public interface SecretUnwrapper {
    byte[] unwrap(byte[] protectedSecret);
}
