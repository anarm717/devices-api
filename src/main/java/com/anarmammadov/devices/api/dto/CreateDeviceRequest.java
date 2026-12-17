package com.anarmammadov.devices.api.dto;

import com.anarmammadov.devices.domain.DeviceState;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/devices}. There is no creationTime: the server sets it. */
public record CreateDeviceRequest(
        @Schema(example = "Pixel 9") @NotBlank @Size(max = 100)
        @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters") String name,
        @Schema(example = "Google") @NotBlank @Size(max = 100)
        @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters") String brand,
        @Schema(description = "Defaults to AVAILABLE when omitted") DeviceState state) {
}
