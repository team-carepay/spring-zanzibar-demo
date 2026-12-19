package com.carepay.demo.common.persistence;

/**
 * Enum with all possible reasons why an entity is deleted.
 */
public enum DeletedReason {
    /**
     * Right of erasure / right to be forgotten. Indicates that the data subject
     * wants his details to be removed
     */
    ERASURE,

    /**
     * Entity is archived because of normal business rules (e.g. parent closed)
     */
    ARCHIVED,

    /**
     * Test data (e.g. generated data from automated testing systems)
     */
    TEST,

    /**
     * Entity is deleted because of an update on the root entity
     */
    UPDATE,

    /**
     * Any other reason
     */
    OTHER,

}
