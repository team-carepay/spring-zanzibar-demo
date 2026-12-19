package com.carepay.demo.security.keys;

import javax.crypto.SecretKey;

/** Source of the key encryption keys (master keys, versioned) and the blind-index key. */
public interface MasterKeyProvider {
    /** Version used to wrap new data keys. */
    int currentVersion();

    /** The master key for the given version; throws if the version is unknown (e.g. retired too early). */
    SecretKey masterKey(int version);

    /** HMAC key for the searchable hash; independent key material from the master keys. */
    SecretKey blindIndexKey();
}
