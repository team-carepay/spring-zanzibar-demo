package com.carepay.demo.security;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;

import lombok.SneakyThrows;

public final class EncryptionUtils {
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final KeyGenerator KEY_GENERATOR;
    static {
        try {
            KEY_GENERATOR = KeyGenerator.getInstance(EncryptionConstants.KEY_ALGORITHM);
            KEY_GENERATOR.init(256);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize KeyGenerator", e);
        }
    }

    /**
     * Creates a new {@link Cipher} instance with AES algorithm
     *
     * @return a new {@link Cipher} instance
     */
    @SneakyThrows
    public static Cipher getCipher() {
        return Cipher.getInstance(EncryptionConstants.CIPHER_ALGORITHM);
    }

    /**
     * Generates a new random AES key
     *
     * @return a new random AES key
     */
    public static Key generateKey() {
        return KEY_GENERATOR.generateKey();
    }

    /**
     * Encrypts a string using the provided key
     *
     * @param cleartext the string to encrypt
     * @param key the key to use for encryption
     * @return the encrypted string as a byte array, or null if the cleartext is null or empty
     */
    @SneakyThrows
    public static byte[] encryptString(final String cleartext, final Key key) {
        if (cleartext == null || cleartext.isEmpty()) {
            return null;
        }
        final byte[] iv = new byte[IV_LENGTH];
        RANDOM.nextBytes(iv);
        final Cipher cipher = getCipher();
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        final byte[] cipherText = cipher.doFinal(cleartext.getBytes(StandardCharsets.UTF_8));
        final byte[] result = Arrays.copyOf(iv, IV_LENGTH + cipherText.length); // stored as iv || ciphertext
        System.arraycopy(cipherText, 0, result, IV_LENGTH, cipherText.length);
        return result;
    }

    /**
     * Decrypts a byte array using the provided key
     *
     * @param value the byte array to decrypt
     * @param key the key to use for decryption
     * @return the decrypted string, or null if the value is null or empty
     */
    @SneakyThrows
    public static String decrypt(byte[] value, Key key) {
        if (value == null || value.length == 0) {
            return null;
        }
        final Cipher cipher = getCipher();
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, value, 0, IV_LENGTH));
        return new String(cipher.doFinal(value, IV_LENGTH, value.length - IV_LENGTH), StandardCharsets.UTF_8);
    }

    /**
     * Private constructor to prevent instantiation
     */
    private EncryptionUtils() {
        throw new IllegalStateException("Utility class");
    }
}
