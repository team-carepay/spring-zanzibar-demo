package com.carepay.demo.security;

import java.security.Key;

import jakarta.persistence.Transient;
import lombok.Setter;

public class CipherTextString extends EncryptedString {
    /**
     * The encryption key used to encrypt the string value
     */
    @Transient
    @Setter
    private transient Key key;

    @Override
    public String decrypt() {
        return key != null ? EncryptionUtils.decrypt(encrypted, key) : null;
    }

    public CipherTextString(final EncryptedString encryptedString, final Key key) {
        super(encryptedString.encrypted, encryptedString.hash);
        this.key = key;
    }

    public CipherTextString(final byte[] encrypted, final byte[] hash, final Key key) {
        super(encrypted, hash);
        this.key = key;
    }
}
