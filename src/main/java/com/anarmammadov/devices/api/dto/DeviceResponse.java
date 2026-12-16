package com.anarmammadov.devices.api.dto;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceState;

import java.time.Instant;
import java.util.UUID;

public record DeviceResponse(UUID id, String name, String brand, DeviceState state, Instant creationTime) {

    public static DeviceResponse from(Device device) {
        return new DeviceResponse(
                device.getId(),
                device.getName(),
                device.getBrand(),
                device.getState(),
                device.getCreationTime());
    }
}
