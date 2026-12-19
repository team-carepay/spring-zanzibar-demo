package com.carepay.demo.security;

import java.lang.reflect.Field;
import java.security.Key;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.carepay.demo.security.keys.BlindIndex;
import lombok.RequiredArgsConstructor;
import org.hibernate.event.spi.PreInsertEvent;
import org.hibernate.event.spi.PreInsertEventListener;
import org.hibernate.event.spi.PreLoadEvent;
import org.hibernate.event.spi.PreLoadEventListener;
import org.hibernate.event.spi.PreUpdateEvent;
import org.hibernate.event.spi.PreUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;

/**
 * Hibernate event listener for encrypting and decrypting entity properties.
 * <p>
 * This listener is triggered before inserting, updating, or loading entities that are that have a field annotated
 * with {@link EncryptionKey}. It handles the encryption and decryption of properties annotated with {@link EncryptedString}.
 */
@Component
@RequiredArgsConstructor
public class HibernateEncryptionListener implements PreInsertEventListener, PreUpdateEventListener, PreLoadEventListener {

    private final BlindIndex blindIndex;

    private static final Map<Class<?>, Optional<Field>> KEY_FIELDS = new ConcurrentHashMap<>();

    /**
     * Hibernate event listener for encrypting entity properties before insertion.
     *
     * @param event the insert event
     * @return true if the operation should be vetoed
     */
    @Override
    public boolean onPreInsert(final PreInsertEvent event) {
        encryptEntity(event.getState(), event.getPersister(), event.getEntity());
        return false;
    }

    /**
     * Hibernate event listener for decrypting entity properties before loading.
     *
     * @param event the load event
     */
    @Override
    public void onPreLoad(final PreLoadEvent event) {
        decryptEntity(event.getState(), event.getPersister(), event.getEntity());
    }

    /**
     * Hibernate event listener for encrypting entity properties before updating.
     *
     * @param event the update event
     * @return true if the operation should be vetoed
     */
    @Override
    public boolean onPreUpdate(final PreUpdateEvent event) {
        encryptEntity(event.getState(), event.getPersister(), event.getEntity());
        return false;
    }

    /**
     * Encrypts the properties of the given entity that are annotated with {@link EncryptedString}.
     *
     * @param state           the entity state
     * @param entityPersister the entity persister
     * @param entity          the entity instance
     */
    public void encryptEntity(final Object[] state, final EntityPersister entityPersister, final Object entity) {
        final Class<?> clazz = entity.getClass();
        final Field keyField = keyField(clazz);
        if (keyField != null) {
            final int keyPropertyIndex = entityPersister.getPropertyIndex(keyField.getName());
            final Key key = Optional.ofNullable((Key)state[keyPropertyIndex]).orElseGet(() -> {
                final Key newKey = EncryptionUtils.generateKey();
                state[keyPropertyIndex] = newKey; // store the newly generated key in the state
                return newKey;
            });
            ReflectionUtils.doWithFields(clazz, field -> encryptProperty(state, entityPersister.getPropertyIndex(field.getName()), key), HibernateEncryptionListener::isFieldEncrypted);
        }
    }

    /**
     * Encrypts the property at the specified index in the entity state.
     *
     * @param state the entity state
     * @param index the index of the property to encrypt
     * @param key   the encryption key
     */
    void encryptProperty(final Object[] state, final int index, final Key key) {
        final EncryptedString currentValue = (EncryptedString) state[index];
        if (currentValue instanceof ClearTextString clearTextString) {
            // Found a cleartext property, let's encrypt it
            final String value = clearTextString.getClearText();
            final byte[] hash = blindIndex.hash(value);
            final byte[] cipherText = EncryptionUtils.encryptString(value, key);
            state[index] = new CipherTextString(cipherText, hash, key);
        }
    }

    /**
     * Decrypts the properties of the given entity that are annotated with {@link EncryptedString}.
     *
     * @param state           the entity state
     * @param entityPersister the entity persister
     * @param entity          the entity instance
     */
    public void decryptEntity(final Object[] state, final EntityPersister entityPersister, final Object entity) {
        final Class<?> clazz = entity.getClass();
        final Field keyField = keyField(clazz);

        if (keyField != null) {
            final int keyPropertyIndex = entityPersister.getPropertyIndex(keyField.getName());
            final Key key = (Key) state[keyPropertyIndex];
            ReflectionUtils.doWithFields(entity.getClass(), field -> decryptProperty(state, entityPersister.getPropertyIndex(field.getName()), key), HibernateEncryptionListener::isFieldEncrypted);
        }
    }

    /**
     * Decrypts the property at the specified index in the entity state.
     *
     * @param state the entity state
     * @param index the index of the property to decrypt
     * @param key   the decryption key
     */
    private void decryptProperty(final Object[] state, final int index, final Key key) {
        final Object value = state[index];
        if (value instanceof EncryptedString encryptedString) {
            state[index] = new CipherTextString(encryptedString, key);
        }
    }

    /**
     * Finds the field annotated with {@link EncryptionKey}, searching superclasses too.
     *
     * @param clazz the entity class
     * @return the key field, or null if the entity is not encrypted
     * @throws IllegalStateException if the class has more than one {@link EncryptionKey} field
     */
    public static Field keyField(final Class<?> clazz) {
        return KEY_FIELDS.computeIfAbsent(clazz, c -> {
            final List<Field> fields = new ArrayList<>();
            ReflectionUtils.doWithFields(c, fields::add, f -> f.isAnnotationPresent(EncryptionKey.class));
            if (fields.size() > 1) {
                throw new IllegalStateException(c.getName() + " has more than one @EncryptionKey field: " + fields);
            }
            return fields.stream().findFirst();
        }).orElse(null);
    }

    /**
     * Checks if the given field is of type {@link EncryptedString}.
     *
     * @param field the field to check
     * @return true if the field can be encrypted, false otherwise
     */
    public static boolean isFieldEncrypted(final Field field) {
        return EncryptedString.class.isAssignableFrom(field.getType());
    }
}
