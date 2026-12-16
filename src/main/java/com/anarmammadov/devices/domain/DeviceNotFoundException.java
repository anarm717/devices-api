package com.anarmammadov.devices.domain;

import java.util.UUID;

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
