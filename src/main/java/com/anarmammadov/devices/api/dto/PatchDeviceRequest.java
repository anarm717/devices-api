package com.anarmammadov.devices.api.dto;

import com.anarmammadov.devices.domain.DeviceState;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code PATCH /api/v1/devices/{id}}. Omitted or null fields stay unchanged. */
public record PatchDeviceRequest(
        @Size(max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String name,
        @Size(max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String brand,
        DeviceState state) {
}
