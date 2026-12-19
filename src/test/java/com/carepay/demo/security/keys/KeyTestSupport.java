package com.carepay.demo.security.keys;

import java.util.Base64;
import java.util.Map;

final class KeyTestSupport {
    private KeyTestSupport() {
    }

    static String b64(final int fill, final int length) {
        final byte[] bytes = new byte[length];
        java.util.Arrays.fill(bytes, (byte) fill);
        return Base64.getEncoder().encodeToString(bytes);
    }

    /** Distinct deterministic keys per version: version n is filled with byte n+1. */
    static MasterKeyProvider provider(final int current, final int... versions) {
        final var masterKeys = new java.util.HashMap<Integer, String>();
        for (final int v : versions) {
            masterKeys.put(v, b64(v + 1, 32));
        }
        return new ConfiguredMasterKeyProvider(props(current, masterKeys, b64(99, 32)), new PlainSecretUnwrapper());
    }

    static EncryptionProperties props(final Integer current, final Map<Integer, String> masterKeys, final String blindIndex) {
        return new EncryptionProperties("local", current, masterKeys, blindIndex, new EncryptionProperties.Maintenance(true, 500));
    }
}
