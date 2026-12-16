package com.anarmammadov.devices.api;

import com.anarmammadov.devices.api.dto.CreateDeviceRequest;
import com.anarmammadov.devices.api.dto.DeviceResponse;
import com.anarmammadov.devices.api.dto.PatchDeviceRequest;
import com.anarmammadov.devices.api.dto.UpdateDeviceRequest;
import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.service.DeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@Tag(name = "Devices")
@RestController
@RequestMapping("/api/v1/devices")
public class DeviceController {

    private final DeviceService service;

    public DeviceController(DeviceService service) {
        this.service = service;
    }

    @Operation(summary = "Create a device", description = "creationTime is set by the server; state defaults to AVAILABLE.")
    @ApiResponse(responseCode = "201", description = "Created; Location header points to the new device")
    @ApiResponse(responseCode = "400", description = "Invalid body")
    @PostMapping
    public ResponseEntity<DeviceResponse> create(@Valid @RequestBody CreateDeviceRequest request) {
        Device device = service.create(request.name(), request.brand(), request.state());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(device.getId())
                .toUri();
        return ResponseEntity.created(location).body(DeviceResponse.from(device));
    }

    @Operation(summary = "Fetch a single device")
    @ApiResponse(responseCode = "200", description = "Found")
    @ApiResponse(responseCode = "404", description = "No device with this id")
    @GetMapping("/{id}")
    public DeviceResponse get(@PathVariable UUID id) {
        return DeviceResponse.from(service.get(id));
    }

    /**
     * One collection endpoint serves "fetch all", "fetch by brand" and "fetch by state";
     * the filters can also be combined.
     */
    @Operation(summary = "Fetch devices",
            description = "All devices, or filtered by brand (case-insensitive) and/or state. Paged; default sort creationTime,desc.")
    @ApiResponse(responseCode = "200", description = "A page of devices")
    @GetMapping
    public PagedModel<DeviceResponse> list(
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) DeviceState state,
            @PageableDefault(size = 20, sort = "creationTime", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return new PagedModel<>(service.list(brand, state, pageable).map(DeviceResponse::from));
    }

    @Operation(summary = "Fully update a device", description = "Name and brand cannot change while the device is IN_USE.")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(responseCode = "404", description = "No device with this id")
    @ApiResponse(responseCode = "409", description = "Device in use, or changed concurrently")
    @PutMapping("/{id}")
    public DeviceResponse replace(@PathVariable UUID id, @Valid @RequestBody UpdateDeviceRequest request) {
        return DeviceResponse.from(service.update(id, request.name(), request.brand(), request.state()));
    }

    @Operation(summary = "Partially update a device", description = "Omitted fields are unchanged. Name and brand cannot change while the device is IN_USE.")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(responseCode = "404", description = "No device with this id")
    @ApiResponse(responseCode = "409", description = "Device in use, or changed concurrently")
    @PatchMapping("/{id}")
    public DeviceResponse patch(@PathVariable UUID id, @Valid @RequestBody PatchDeviceRequest request) {
        return DeviceResponse.from(service.update(id, request.name(), request.brand(), request.state()));
    }

    @Operation(summary = "Delete a device", description = "IN_USE devices cannot be deleted.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "No device with this id")
    @ApiResponse(responseCode = "409", description = "Device in use")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
