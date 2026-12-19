package com.carepay.demo.security;

import java.security.Key;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Plain (no Spring) tests for the {@link EncryptedString} family and {@link EncryptionUtils}. */
class EncryptedStringTypesTest {

    private static final Key KEY = EncryptionUtils.generateKey();

    @Test
    void ofCreatesClearTextThatDecryptsToItself() {
        final EncryptedString s = EncryptedString.of("abc");

        assertThat(s).isInstanceOf(ClearTextString.class);
        assertThat(s.decrypt()).isEqualTo("abc");
    }

    @Test
    void cipherTextWithoutKeyDecryptsToNull() {
        assertThat(new CipherTextString(new byte[1], new byte[1], null).decrypt()).isNull();
    }

    @Test
    void cipherTextKeepsCiphertextAndHashOfWrappedValue() {
        final var key = EncryptionUtils.generateKey();
        final byte[] enc = EncryptionUtils.encryptString("x", key);
        final var original = new CipherTextString(enc, new byte[32], KEY);

        final var wrapped = new CipherTextString(original, key);

        assertThat(wrapped.getEncrypted()).isSameAs(enc);
        assertThat(wrapped.getHash()).isEqualTo(original.getHash());
        assertThat(wrapped.decrypt()).isEqualTo("x");
    }

    @Test
    void encryptDecryptRoundTrip() {
        final var key = EncryptionUtils.generateKey();

        assertThat(EncryptionUtils.decrypt(EncryptionUtils.encryptString("héllo ✓", key), key)).isEqualTo("héllo ✓");
    }

    @Test
    void nullAndEmptyAreNotEncryptedAndNothingDecryptsToSomething() {
        final var key = EncryptionUtils.generateKey();

        assertThat(EncryptionUtils.encryptString(null, key)).isNull();
        assertThat(EncryptionUtils.encryptString("", key)).isNull();
        assertThat(EncryptionUtils.decrypt(null, key)).isNull();
        assertThat(EncryptionUtils.decrypt(new byte[0], key)).isNull();
    }

    @Test
    void encryptionIsRandomised() {
        final var key = EncryptionUtils.generateKey();

        assertThat(EncryptionUtils.encryptString("same", key)).isNotEqualTo(EncryptionUtils.encryptString("same", key));
    }

    @Test
    void decryptWithWrongKeyFails() {
        final byte[] enc = EncryptionUtils.encryptString("x", EncryptionUtils.generateKey());

        assertThatThrownBy(() -> EncryptionUtils.decrypt(enc, EncryptionUtils.generateKey())).isInstanceOf(Exception.class);
    }

    @Test
    void generatedKeysAreUnique256BitAes() {
        final var a = EncryptionUtils.generateKey();
        final var b = EncryptionUtils.generateKey();

        assertThat(a.getAlgorithm()).isEqualTo("AES");
        assertThat(a.getEncoded()).hasSize(32).isNotEqualTo(b.getEncoded());
    }
}
