package com.carepay.demo.security.keys;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.crypto.Mac;

import org.junit.jupiter.api.Test;

import static com.carepay.demo.security.keys.KeyTestSupport.provider;
import static org.assertj.core.api.Assertions.assertThat;

class BlindIndexTest {
    private final MasterKeyProvider masterKeyProvider = provider(0, 0);
    private final BlindIndex blindIndex = new BlindIndex(masterKeyProvider);

    @Test
    void isHmacSha256OfLowerCasedValue() throws Exception {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(masterKeyProvider.blindIndexKey());

        assertThat(blindIndex.hash("AbC")).hasSize(32).isEqualTo(mac.doFinal("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void nullHashesToNullButEmptyDoesNot() {
        assertThat(blindIndex.hash(null)).isNull();
        assertThat(blindIndex.hash("")).hasSize(32);
    }

    @Test
    void caseInsensitiveButOtherwiseExact() {
        assertThat(blindIndex.hash("ABC")).isEqualTo(blindIndex.hash("abc"));
        assertThat(blindIndex.hash("abc")).isNotEqualTo(blindIndex.hash("abd")).isNotEqualTo(blindIndex.hash("abc "));
    }

    @Test
    void dependsOnTheSecretKeyNotJustTheValue() {
        final var otherKey = new BlindIndex(new ConfiguredMasterKeyProvider(
                KeyTestSupport.props(0, java.util.Map.of(0, KeyTestSupport.b64(1, 32)), KeyTestSupport.b64(42, 32)), new PlainSecretUnwrapper()));

        assertThat(otherKey.hash("abc")).isNotEqualTo(blindIndex.hash("abc"));
    }

    @Test
    void isIndependentOfTheDefaultLocale() {
        final Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR")); // default lower-casing would turn 'I' into dotless 'ı'
            assertThat(blindIndex.hash("TITLE")).isEqualTo(blindIndex.hash("title"));
        } finally {
            Locale.setDefault(previous);
        }
    }
}
