package com.carepay.demo.security.keys;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.crypto.Mac;

import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Component;

/**
 * Searchable "blind index" of an encrypted value: HMAC-SHA256 (32 bytes) of the lower-cased value under a secret key,
 * so exact (case-insensitive) matches stay possible in the database while the hash cannot be brute-forced offline by
 * someone who only has the table.
 */
@Component
@RequiredArgsConstructor
public class BlindIndex {
    private final MasterKeyProvider masterKeyProvider;

    /** @return the hash, or null if the cleartext is null */
    @SneakyThrows
    public byte[] hash(final String cleartext) {
        if (cleartext == null) {
            return null;
        }
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(masterKeyProvider.blindIndexKey());
        return mac.doFinal(cleartext.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }
}
