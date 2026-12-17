package com.anarmammadov.devices.service;

import java.util.UUID;

public class VersionMismatchException extends RuntimeException {

    public VersionMismatchException(UUID id) {
        super("Device " + id + " has changed since it was read");
    }
}
