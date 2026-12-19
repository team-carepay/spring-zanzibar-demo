package com.carepay.demo.security;

import lombok.Getter;

public class ClearTextString extends EncryptedString {
    @Getter
    private String clearText;

    public ClearTextString(final String clearText) {
        // A non-null (empty) hash keeps Hibernate from treating this embeddable as an all-null (= null) value,
        // which would make it never dirty and silently drop a newly set alias.
        super(null, new byte[0]); // placeholder, the real (keyed) hash is computed when the entity is flushed
        this.clearText = clearText;
    }

    @Override
    public String decrypt() {
        return clearText;
    }
}
