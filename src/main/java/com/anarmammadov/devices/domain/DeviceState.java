package com.anarmammadov.devices.domain;

/**
 * Lifecycle state of a device. Only {@link #IN_USE} restricts what can be done with it.
 */
public enum DeviceState {
    AVAILABLE,
    IN_USE,
    INACTIVE
}
