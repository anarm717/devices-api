package com.anarmammadov.devices.domain;

import java.util.UUID;

public class DeviceNotFoundException extends RuntimeException {

    public DeviceNotFoundException(UUID id) {
        super("Device " + id + " not found");
    }
}
