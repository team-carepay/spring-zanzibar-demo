package com.carepay.demo.security;

import java.security.Key;

import com.carepay.demo.security.keys.KeyEnvelope;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * JPA converter for the per-row AES key: the key is stored wrapped by a master key, see {@link KeyEnvelope}.
 */
@Component
@Converter(autoApply = true)
@RequiredArgsConstructor
public class AESKeyConverter implements AttributeConverter<Key, byte[]> {
    private final KeyEnvelope keyEnvelope;

    @Override
    public byte[] convertToDatabaseColumn(final Key key) {
        if (key == null) {
            return null;
        }
        return keyEnvelope.wrap(key);
    }

    @Override
    public Key convertToEntityAttribute(final byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        return keyEnvelope.unwrap(bytes);
    }
}
