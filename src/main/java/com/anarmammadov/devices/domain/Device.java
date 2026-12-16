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
 * Device aggregate. The business rules live here rather than in the service so that
 * they hold no matter which code path changes a device:
 * <ul>
 *   <li>the creation time is set once and never changes (no setter, and the column is
 *       {@code updatable = false} so even a stray JPQL update cannot touch it);</li>
 *   <li>name and brand cannot change while the device is in use;</li>
 *   <li>a device in use cannot be deleted.</li>
 * </ul>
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

    /** Optimistic locking: two concurrent updates cannot silently overwrite each other. */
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
     * Applies a change. A {@code null} argument means "keep the current value", which
     * serves both full (PUT) and partial (PATCH) updates.
     * <p>
     * The in-use rule is checked against the state <em>before</em> the change: a device
     * that is in use cannot be renamed in the same request that releases it, while a
     * device can be renamed in the request that puts it into use. Sending the current
     * name or brand again is not a change and is allowed, so a PUT that only flips the
     * state of an in-use device works.
     *
     * @throws DeviceInUseException if the device is in use and name or brand would change
     */
    public void update(String newName, String newBrand, DeviceState newState) {
        boolean nameChanges = newName != null && !newName.equals(name);
        boolean brandChanges = newBrand != null && !newBrand.equals(brand);

        if (state == DeviceState.IN_USE && (nameChanges || brandChanges)) {
            throw new DeviceInUseException(
                    "Device " + id + " is in use: name and brand cannot be changed");
        }
        if (nameChanges) {
            name = requireText(newName, "name");
        }
        if (brandChanges) {
            brand = requireText(newBrand, "brand");
        }
        if (newState != null) {
            state = newState;
        }
    }

    /**
     * @throws DeviceInUseException if the device is in use
     */
    public void ensureDeletable() {
        if (state == DeviceState.IN_USE) {
            throw new DeviceInUseException("Device " + id + " is in use and cannot be deleted");
        }
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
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
