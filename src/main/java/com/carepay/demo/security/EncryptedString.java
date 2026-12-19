package com.carepay.demo.security;

import com.fasterxml.jackson.annotation.JsonIgnoreType;
import java.io.Serializable;

import jakarta.persistence.Embeddable;
import lombok.Getter;

/**
 * Represents an encrypted string.
 * <p>
 * Never part of any JSON: before the flush it holds the clear text, and entities are serialized in events
 * (event_publication table, Kafka). Expose the value explicitly, with {@link #decrypt()}.
 */
@JsonIgnoreType
@Embeddable
public class EncryptedString implements Serializable {

    /**
     * The ciphertext (encypted) string value
     */
    @Getter
    protected byte[] encrypted;

    /**
     * The hash of the original string value (in lowercase), used for searching
     */
    @Getter
    protected byte[] hash;

    /**
     * Default constructor for Hibernate
     */
    protected EncryptedString() {
        // used by Hibernate
    }

    public EncryptedString(final byte[] encrypted, final byte[] hash) {
        this.encrypted = encrypted;
        this.hash = hash;
    }

    public String decrypt() {
        throw new IllegalStateException("Key is not set");
    }

    public static EncryptedString of(final String clearText) {
        return new ClearTextString(clearText);
    }

}
