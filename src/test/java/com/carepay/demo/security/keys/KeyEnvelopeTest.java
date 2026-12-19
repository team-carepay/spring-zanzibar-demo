package com.carepay.demo.security.keys;

import java.util.Arrays;

import com.carepay.demo.security.EncryptionUtils;
import org.junit.jupiter.api.Test;

import static com.carepay.demo.security.keys.KeyTestSupport.provider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeyEnvelopeTest {
    private final KeyEnvelope v0 = new KeyEnvelope(provider(0, 0));

    @Test
    void envelopeIs41BytesWithVersionAsFirstByte() {
        final byte[] envelope = v0.wrap(EncryptionUtils.generateKey());

        assertThat(envelope).hasSize(41); // 1 version + 40 (AES-KWP of 32 bytes)
        assertThat(envelope[0]).isZero();
        assertThat(v0.versionOf(envelope)).isZero();
    }

    @Test
    void wrapUnwrapRoundTrip() {
        final var dek = EncryptionUtils.generateKey();

        assertThat(v0.unwrap(v0.wrap(dek)).getEncoded()).isEqualTo(dek.getEncoded());
        assertThat(v0.unwrap(v0.wrap(dek)).getAlgorithm()).isEqualTo("AES");
    }

    @Test
    void versionByteSupportsAll256Versions() {
        final var v255 = new KeyEnvelope(provider(255, 255));

        final byte[] envelope = v255.wrap(EncryptionUtils.generateKey());

        assertThat(v255.versionOf(envelope)).isEqualTo(255); // unsigned, not -1
        assertThat(v255.unwrap(envelope)).isNotNull();
    }

    @Test
    void rotationOldEnvelopesStayReadableAndAreFlaggedForRewrap() {
        final var dek = EncryptionUtils.generateKey();
        final byte[] oldEnvelope = v0.wrap(dek);
        final var rotated = new KeyEnvelope(provider(1, 0, 1)); // v1 current, v0 kept until rewrapped

        assertThat(rotated.needsRewrap(oldEnvelope)).isTrue();
        assertThat(rotated.unwrap(oldEnvelope).getEncoded()).isEqualTo(dek.getEncoded());

        final byte[] rewrapped = rotated.wrap(rotated.unwrap(oldEnvelope));
        assertThat(rotated.versionOf(rewrapped)).isEqualTo(1);
        assertThat(rotated.needsRewrap(rewrapped)).isFalse();
        assertThat(rotated.unwrap(rewrapped).getEncoded()).isEqualTo(dek.getEncoded());
    }

    @Test
    void retiringAMasterKeyTooEarlyFailsLoudly() {
        final byte[] oldEnvelope = v0.wrap(EncryptionUtils.generateKey());
        final var retired = new KeyEnvelope(provider(1, 1));

        assertThatThrownBy(() -> retired.unwrap(oldEnvelope)).isInstanceOf(IllegalStateException.class).hasMessageContaining("version 0");
    }

    @Test
    void tamperedOrWrongMasterKeyIsRejected() {
        final byte[] envelope = v0.wrap(EncryptionUtils.generateKey());
        final byte[] tampered = envelope.clone();
        tampered[10] ^= 1;
        final var otherMasterKey = new KeyEnvelope(new ConfiguredMasterKeyProvider(
                KeyTestSupport.props(0, java.util.Map.of(0, KeyTestSupport.b64(7, 32)), KeyTestSupport.b64(99, 32)), new PlainSecretUnwrapper()));

        assertThatThrownBy(() -> v0.unwrap(tampered)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> otherMasterKey.unwrap(envelope)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void wrappingIsDeterministicPerMasterKey() {
        final var dek = EncryptionUtils.generateKey();

        assertThat(Arrays.equals(v0.wrap(dek), v0.wrap(dek))).isTrue();
    }
}
