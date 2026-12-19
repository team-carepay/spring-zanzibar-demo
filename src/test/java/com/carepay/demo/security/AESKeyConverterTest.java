package com.carepay.demo.security;

import com.carepay.demo.security.keys.ConfiguredMasterKeyProvider;
import com.carepay.demo.security.keys.EncryptionProperties;
import com.carepay.demo.security.keys.KeyEnvelope;
import com.carepay.demo.security.keys.PlainSecretUnwrapper;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AESKeyConverterTest {
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private final AESKeyConverter converter = new AESKeyConverter(new KeyEnvelope(new ConfiguredMasterKeyProvider(
            new EncryptionProperties("local", 0, Map.of(0, KEY), KEY, null), new PlainSecretUnwrapper())));

    @Test
    void storesTheKeyWrappedAndReadsItBack() {
        final var key = EncryptionUtils.generateKey();

        final byte[] column = converter.convertToDatabaseColumn(key);

        assertThat(column).hasSize(41).isNotEqualTo(key.getEncoded());
        assertThat(converter.convertToEntityAttribute(column).getEncoded()).isEqualTo(key.getEncoded());
    }

    @Test
    void nullStaysNull() {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }
}
