package com.carepay.demo.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the {@link java.security.Key} field that holds the per-row AES key of an entity.
 * <p>
 * An entity with exactly one such field has its {@link EncryptedString} fields transparently encrypted and decrypted
 * by {@link HibernateEncryptionListener}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface EncryptionKey {
}
