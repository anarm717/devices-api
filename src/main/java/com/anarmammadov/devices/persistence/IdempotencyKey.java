package com.anarmammadov.devices.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/** Remembers which device a POST with a given Idempotency-Key created. */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKey implements Persistable<String> {

    @Id
    @Column(name = "idempotency_key")
    private String key;

    @Column(name = "request_hash", nullable = false, updatable = false)
    private String requestHash;

    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // The id is assigned, so tell Spring Data to INSERT instead of merging.
    @Transient
    private boolean isNew = true;

    protected IdempotencyKey() {
    }

    public IdempotencyKey(String key, String requestHash, UUID deviceId, Instant createdAt) {
        this.key = key;
        this.requestHash = requestHash;
        this.deviceId = deviceId;
        this.createdAt = createdAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }

    @Override
    public String getId() {
        return key;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public UUID getDeviceId() {
        return deviceId;
    }
}
