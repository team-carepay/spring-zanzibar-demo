package com.carepay.demo.security.keys;

import java.security.GeneralSecurityException;
import java.security.Key;
import javax.crypto.Cipher;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Wraps the per-row data encryption key (DEK) with a master key, in the smallest self-describing form:
 * <pre>[1 byte master key version][40 bytes AES-KWP (RFC 5649) of the 32 byte DEK]</pre> = 41 bytes.
 * <p>
 * AES key wrap is deterministic and integrity protected (no IV, no tag to store). Wrapping happens locally, so there
 * is no per-row call to a KMS. A legacy value is a bare 32 byte key; it can still be read and is re-wrapped by
 * {@link EncryptionMaintenance}.
 */
@Component
@RequiredArgsConstructor
public class KeyEnvelope {
    private static final String WRAP_ALGORITHM = "AESWrapPad";

    private final MasterKeyProvider masterKeyProvider;

    public byte[] wrap(final Key dataKey) {
        final int version = masterKeyProvider.currentVersion();
        try {
            final Cipher cipher = Cipher.getInstance(WRAP_ALGORITHM);
            cipher.init(Cipher.WRAP_MODE, masterKeyProvider.masterKey(version));
            final byte[] wrapped = cipher.wrap(dataKey);
            final byte[] envelope = new byte[1 + wrapped.length];
            envelope[0] = (byte) version;
            System.arraycopy(wrapped, 0, envelope, 1, wrapped.length);
            return envelope;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot wrap data key", e);
        }
    }

    public Key unwrap(final byte[] envelope) {
        try {
            final Cipher cipher = Cipher.getInstance(WRAP_ALGORITHM);
            cipher.init(Cipher.UNWRAP_MODE, masterKeyProvider.masterKey(versionOf(envelope)));
            return cipher.unwrap(java.util.Arrays.copyOfRange(envelope, 1, envelope.length), "AES", Cipher.SECRET_KEY);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot unwrap data key (wrong master key or corrupted value)", e);
        }
    }

    /** master key version the value is wrapped with */
    public int versionOf(final byte[] envelope) {
        return envelope[0] & 0xFF;
    }

    /** The master key version used to wrap new data keys. */
    public int currentVersion() {
        return masterKeyProvider.currentVersion();
    }

    public boolean needsRewrap(final byte[] envelope) {
        return versionOf(envelope) != masterKeyProvider.currentVersion();
    }
}
