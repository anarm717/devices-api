package com.anarmammadov.devices.domain;

import java.util.UUID;

/**
 * Thrown when no device exists for the given id. Mapped to HTTP 404 Not Found.
 */
public class DeviceNotFoundException extends RuntimeException {

    private final UUID id;

    public DeviceNotFoundException(UUID id) {
        super("Device " + id + " not found");
        this.id = id;
    }

    public UUID getId() {
        return id;
    }
}
