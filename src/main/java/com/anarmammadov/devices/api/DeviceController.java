package com.anarmammadov.devices.api;

import com.anarmammadov.devices.api.dto.CreateDeviceRequest;
import com.anarmammadov.devices.api.dto.DeviceResponse;
import com.anarmammadov.devices.api.dto.PatchDeviceRequest;
import com.anarmammadov.devices.api.dto.UpdateDeviceRequest;
import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.service.DeviceService;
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

@RestController
@RequestMapping("/api/v1/devices")
public class DeviceController {

    private final DeviceService service;

    public DeviceController(DeviceService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<DeviceResponse> create(@Valid @RequestBody CreateDeviceRequest request) {
        Device device = service.create(request.name(), request.brand(), request.state());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(device.getId())
                .toUri();
        return ResponseEntity.created(location).body(DeviceResponse.from(device));
    }

    @GetMapping("/{id}")
    public DeviceResponse get(@PathVariable UUID id) {
        return DeviceResponse.from(service.get(id));
    }

    /**
     * One collection endpoint serves "fetch all", "fetch by brand" and "fetch by state";
     * the filters can also be combined.
     */
    @GetMapping
    public PagedModel<DeviceResponse> list(
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) DeviceState state,
            @PageableDefault(size = 20, sort = "creationTime", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return new PagedModel<>(service.list(brand, state, pageable).map(DeviceResponse::from));
    }

    @PutMapping("/{id}")
    public DeviceResponse replace(@PathVariable UUID id, @Valid @RequestBody UpdateDeviceRequest request) {
        return DeviceResponse.from(service.update(id, request.name(), request.brand(), request.state()));
    }

    @PatchMapping("/{id}")
    public DeviceResponse patch(@PathVariable UUID id, @Valid @RequestBody PatchDeviceRequest request) {
        return DeviceResponse.from(service.update(id, request.name(), request.brand(), request.state()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
