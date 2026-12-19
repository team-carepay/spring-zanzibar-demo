package com.carepay.demo.common.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.domain.AfterDomainEventPublication;
import org.springframework.data.domain.DomainEvents;

@Getter
@SuperBuilder(toBuilder = true)
@MappedSuperclass
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class ModifiableEntity {
    private static final Instant MAX_INSTANT = Instant.parse("9999-12-31T00:00:00.00Z");

    @Id
    @Column(columnDefinition = "BIGINT")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Setter(value = AccessLevel.PRIVATE)
    protected Long id;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @CreatedBy
    @Column(name = "created_by", updatable = false)
    private String createdBy;

    /**
     * Timestamp when the entity was deleted.
     */
    @Column(name = "deleted_at", nullable = false)
    Instant deletedAt;
    /**
     * Name of the principal user that (soft-)deleted the entity.
     */
    @Column(name = "deleted_by")
    String deletedBy;
    /**
     * Reason for deletion
     */
    @Column(name = "deleted_reason", length = 32)
    @Enumerated(EnumType.STRING)
    DeletedReason deletedReason;
    @LastModifiedDate
    @Column(name = "modified_at")
    private Instant modifiedAt;
    @LastModifiedBy
    @Column(name = "modified_by")
    private String modifiedBy;
    @Version
    private Short sequence; // smallint: https://vladmihalcea.com/hypersistence-optimizer/docs/user-guide/#IntegerVersionColumnSizeEvent
    /**
     * Transient flag used to indicate that the entity is marked for deletion
     */
    @Transient
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean deleted;

    // Own event list instead of extending AbstractAggregateRoot, which has no @SuperBuilder.
    @Transient
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private final transient List<Object> domainEvents = new ArrayList<>();

    protected void registerEvent(final Object event) {
        domainEvents.add(event);
    }

    @DomainEvents
    protected Collection<Object> domainEvents() {
        return Collections.unmodifiableList(domainEvents);
    }

    @AfterDomainEventPublication
    protected void clearDomainEvents() {
        domainEvents.clear();
    }

    /**
     * Set the deletedAt timestamp far into the future
     */
    @PrePersist
    protected void onCreate() {
        deletedAt = MAX_INSTANT;
    }

    /**
     * If the entity is marked for deletion, we can copy the username.
     */
    @PreUpdate
    protected void onDelete() {
        if (deleted) {
            deletedBy = modifiedBy;
        }
    }

    /**
     * Deletes the entity
     *
     * @param when timestamp when the entity was or will be deleted
     */
    public void delete(final Instant when) {
        delete(when, DeletedReason.OTHER);
    }

    /**
     * Deletes the entity
     *
     * @param when   timestamp when the entity was or will be deleted
     * @param reason reason why the entity is deleted
     */
    public void delete(final Instant when, final DeletedReason reason) {
        deletedAt = when;
        deletedReason = reason;
        deleted = true;
    }

    /**
     * Utility method to indicate if an object has been deleted.
     */
    public boolean isDeleted() {
        return deletedAt != null && !deletedAt.equals(MAX_INSTANT);
    }
}
