package com.anarmammadov.devices.domain;

/**
 * Thrown when an operation is not allowed because the device is in use.
 * Mapped to HTTP 409 Conflict.
 */
public class DeviceInUseException extends RuntimeException {

    public DeviceInUseException(String message) {
        super(message);
    }
}
