package com.anarmammadov.devices.domain;

import java.util.UUID;

public class VersionMismatchException extends RuntimeException {

    public VersionMismatchException(UUID id) {
        super("Device " + id + " has changed since it was read");
    }
}
