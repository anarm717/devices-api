package com.anarmammadov.devices.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Device entity. The business rules live here, not in the service, so every caller gets them.
 */
@Entity
@Table(name = "devices")
public class Device {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 100)
    private String brand;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DeviceState state;

    @Column(name = "creation_time", nullable = false, updatable = false)
    private Instant creationTime;

    /** Optimistic locking against lost updates. */
    @Version
    private Long version;

    protected Device() {
        // required by JPA
    }

    public Device(String name, String brand, DeviceState state, Instant creationTime) {
        this.name = requireText(name, "name");
        this.brand = requireText(brand, "brand");
        this.state = Objects.requireNonNull(state, "state");
        this.creationTime = Objects.requireNonNull(creationTime, "creationTime");
    }

    /**
     * A {@code null} argument keeps the current value. The in-use rule is checked against
     * the state before this change; resending the current name or brand is not a change.
     */
    public void update(String newName, String newBrand, DeviceState newState) {
        String nextName = newName != null ? requireText(newName, "name") : name;
        String nextBrand = newBrand != null ? requireText(newBrand, "brand") : brand;

        if (state == DeviceState.IN_USE && (!nextName.equals(name) || !nextBrand.equals(brand))) {
            throw new DeviceInUseException(
                    "Device " + id + " is in use: name and brand cannot be changed");
        }
        name = nextName;
        brand = nextBrand;
        if (newState != null) {
            state = newState;
        }
    }

    public void ensureDeletable() {
        if (state == DeviceState.IN_USE) {
            throw new DeviceInUseException("Device " + id + " is in use and cannot be deleted");
        }
    }

    /** Stores text without surrounding whitespace, so filters and comparisons match. */
    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.strip();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getBrand() {
        return brand;
    }

    public DeviceState getState() {
        return state;
    }

    public Instant getCreationTime() {
        return creationTime;
    }

    public Long getVersion() {
        return version;
    }
}
