package com.carepay.demo.security;

import java.io.Serializable;

import org.hibernate.HibernateException;
import org.hibernate.metamodel.spi.ValueAccess;
import org.hibernate.usertype.CompositeUserType;

public class EncryptedStringType implements CompositeUserType<EncryptedString> {
    /** Property names; please note that Hibernate orders them alphabetically */
    private static final int PROPERTY_HASH = 0;
    private static final int PROPERTY_VALUE = 1;

    /**
     * Get the value of the property with the given index. Properties
     * of the {@link #embeddable()} are sorted by name and assigned an
     * index based on this ordering.
     *
     * @param component an instance of class mapped by this "type"
     * @param property  the property index
     * @return the property value
     */
    @Override
    public Object getPropertyValue(EncryptedString component, int property) throws HibernateException {
        if (component instanceof EncryptedString encryptedString) {
            return switch (property) {
                case PROPERTY_HASH -> encryptedString.getHash();
                case PROPERTY_VALUE -> encryptedString.getEncrypted();
                default -> throw new HibernateException("Invalid property index");
            };
        } else {
            throw new HibernateException("Invalid component type");
        }
    }

    @Override
    public EncryptedString instantiate(ValueAccess values) {
        final byte[] value = values.getValue(PROPERTY_VALUE, byte[].class);
        final byte[] hash = values.getValue(PROPERTY_HASH, byte[].class);
        return null; // new EncryptedString(value, hash);
    }

    /**
     * The class that represents the embeddable mapping of the type.
     */
    @Override
    public Class<?> embeddable() {
        return EncryptedStringEmbeddable.class;
    }

    /**
     * The class returned by {@code instantiate()}.
     */
    @Override
    public Class<EncryptedString> returnedClass() {
        return EncryptedString.class;
    }

    /**
     * Compare two instances of the class mapped by this type for persistence "equality".
     * Equality of the persistent state.
     *
     * @param x
     * @param y
     */
    @Override
    public boolean equals(final EncryptedString x, final EncryptedString y) {
        return x.equals(y);
    }

    /**
     * Get a hashcode for the instance, consistent with persistence "equality"
     *
     * @param x
     */
    @Override
    public int hashCode(final EncryptedString x) {
        return x.hashCode();
    }

    /**
     * Return a deep copy of the persistent state, stopping at entities and at
     * collections. It is not necessary to copy immutable objects, or null
     * values, in which case it is safe to simply return the argument.
     *
     * @param value the object to be cloned, which may be null
     * @return Object a copy
     */
    @Override
    public EncryptedString deepCopy(final EncryptedString value) {
        return value; // EncryptedValue is immutable
    }

    /**
     * Are objects of this type mutable?
     *
     * @return boolean
     */
    @Override
    public boolean isMutable() {
        return false;
    }

    /**
     * Transform the object into its cacheable representation. At the very least this
     * method should perform a deep copy if the type is mutable. That may not be enough
     * for some implementations, however; for example, associations must be cached as
     * identifier values. (optional operation)
     *
     * @param value the object to be cached
     * @return a cacheable representation of the object
     */
    @Override
    public Serializable disassemble(final EncryptedString value) {
        return value;
    }

    /**
     * Reconstruct an object from the cacheable representation. At the very least this
     * method should perform a deep copy if the type is mutable. (optional operation)
     *
     * @param cached the object to be cached
     * @param owner  the owner of the cached object
     * @return a reconstructed object from the cacheable representation
     */
    @Override
    public EncryptedString assemble(final Serializable cached, final Object owner) {
        return (EncryptedString) cached;
    }

    /**
     * During merge, replace the existing (target) value in the entity we are merging to
     * with a new (original) value from the detached entity we are merging. For immutable
     * objects, or null values, it is safe to simply return the first parameter. For
     * mutable objects, it is safe to return a copy of the first parameter. For objects
     * with component values, it might make sense to recursively replace component values.
     *
     * @param detached the value from the detached entity being merged
     * @param managed  the value in the managed entity
     * @param owner
     * @return the value to be merged
     */
    @Override
    public EncryptedString replace(final EncryptedString detached, final EncryptedString managed, final Object owner) {
        return detached;
    }

    public static class EncryptedStringEmbeddable {
        private byte[] hash;
        private byte[] value;
    }
}