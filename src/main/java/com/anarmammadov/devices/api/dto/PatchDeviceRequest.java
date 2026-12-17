package com.anarmammadov.devices.api.dto;

import com.anarmammadov.devices.domain.DeviceState;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code PATCH /api/v1/devices/{id}}. Omitted or null fields stay unchanged. */
public record PatchDeviceRequest(
        @Size(max = 100) @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank")
        @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters") String name,
        @Size(max = 100) @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank")
        @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters") String brand,
        DeviceState state) {
}
