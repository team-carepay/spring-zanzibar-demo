package com.carepay.demo.security.keys;

import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static com.carepay.demo.security.keys.KeyTestSupport.b64;
import static com.carepay.demo.security.keys.KeyTestSupport.props;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfiguredMasterKeyProviderTest {
    private static final SecretUnwrapper PLAIN = new PlainSecretUnwrapper();

    @Test
    void exposesCurrentVersionMasterKeysAndBlindIndexKey() {
        final var provider = new ConfiguredMasterKeyProvider(props(1, Map.of(0, b64(1, 32), 1, b64(2, 32)), b64(9, 40)), PLAIN);

        assertThat(provider.currentVersion()).isEqualTo(1);
        assertThat(provider.masterKey(0).getEncoded()).containsOnly(1);
        assertThat(provider.masterKey(1).getEncoded()).containsOnly(2);
        assertThat(provider.blindIndexKey().getEncoded()).hasSize(40);
        assertThatThrownBy(() -> provider.masterKey(2)).isInstanceOf(IllegalStateException.class).hasMessageContaining("version 2");
    }

    @Test
    void secretsAreRunThroughTheCloudUnwrapper() {
        final var seen = new java.util.ArrayList<byte[]>();
        final SecretUnwrapper kms = secret -> {
            seen.add(secret);
            final byte[] plain = new byte[32]; // pretend the KMS returned this plaintext
            java.util.Arrays.fill(plain, (byte) 5);
            return plain;
        };
        final String blob = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3}); // stands for a KMS ciphertext blob

        final var provider = new ConfiguredMasterKeyProvider(props(0, Map.of(0, blob), blob), kms);

        assertThat(seen).hasSize(2).allSatisfy(s -> assertThat(s).containsExactly(1, 2, 3)); // master key + blind-index key
        assertThat(provider.masterKey(0).getEncoded()).containsOnly(5);
        assertThat(provider.blindIndexKey().getEncoded()).containsOnly(5);
    }

    @Test
    void highestVersionIsCurrentUnlessPinned() {
        final var keys = Map.of(0, b64(1, 32), 2, b64(3, 32), 1, b64(2, 32));

        assertThat(new ConfiguredMasterKeyProvider(props(null, keys, b64(9, 32)), PLAIN).currentVersion()).isEqualTo(2);
        assertThat(new ConfiguredMasterKeyProvider(props(1, keys, b64(9, 32)), PLAIN).currentVersion()).isEqualTo(1); // staged rollout
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatThrownBy(() -> new ConfiguredMasterKeyProvider(props(0, Map.of(), b64(1, 32)), PLAIN)).hasMessageContaining("at least one master key");
        assertThatThrownBy(() -> new ConfiguredMasterKeyProvider(props(0, Map.of(256, b64(1, 32)), b64(1, 32)), PLAIN)).hasMessageContaining("0-255");
        assertThatThrownBy(() -> new ConfiguredMasterKeyProvider(props(0, Map.of(-1, b64(1, 32)), b64(1, 32)), PLAIN)).hasMessageContaining("0-255");
        assertThatThrownBy(() -> new ConfiguredMasterKeyProvider(props(0, Map.of(0, b64(1, 16)), b64(1, 32)), PLAIN)).hasMessageContaining("32 bytes");
        assertThatThrownBy(() -> new ConfiguredMasterKeyProvider(props(3, Map.of(0, b64(1, 32)), b64(1, 32)), PLAIN)).hasMessageContaining("current-master-key-version 3");
        assertThatThrownBy(() -> new ConfiguredMasterKeyProvider(props(0, Map.of(0, b64(1, 32)), null), PLAIN)).hasMessageContaining("blind-index-key is required");
        assertThatThrownBy(() -> new ConfiguredMasterKeyProvider(props(0, Map.of(0, b64(1, 32)), b64(1, 8)), PLAIN)).hasMessageContaining("at least 32");
    }
}
