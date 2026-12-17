package com.anarmammadov.devices.api;

import com.anarmammadov.devices.api.dto.CreateDeviceRequest;
import com.anarmammadov.devices.api.dto.DeviceResponse;
import com.anarmammadov.devices.api.dto.PatchDeviceRequest;
import com.anarmammadov.devices.api.dto.UpdateDeviceRequest;
import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.service.CreateResult;
import com.anarmammadov.devices.service.DeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.Set;
import java.util.UUID;

@Tag(name = "Devices")
@RestController
@RequestMapping("/api/v1/devices")
public class DeviceController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";
    // Fields a client may sort by; internal ones such as version are not part of the API.
    static final Set<String> SORTABLE = Set.of("id", "name", "brand", "state", "creationTime");

    private final DeviceService service;

    public DeviceController(DeviceService service) {
        this.service = service;
    }

    @Operation(summary = "Create a device", description = """
            creationTime is set by the server; state defaults to AVAILABLE. \
            With an Idempotency-Key header, retrying the same request returns the device \
            created the first time instead of a duplicate.""")
    @ApiResponse(responseCode = "201", description = "Created (or replayed); Location header points to the device",
            headers = {@Header(name = "Location", description = "URL of the device"),
                    @Header(name = "ETag", description = "Current version, for If-Match"),
                    @Header(name = IDEMPOTENT_REPLAYED, description = "true when an earlier result was returned")})
    @ApiResponse(responseCode = "400", description = "Invalid body or Idempotency-Key")
    @ApiResponse(responseCode = "422", description = "Idempotency-Key reused with a different body")
    @PostMapping
    public ResponseEntity<DeviceResponse> create(
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false)
            @Pattern(regexp = "[\\x21-\\x7E]{1,255}", message = "must be 1-255 visible ASCII characters")
            String idempotencyKey,
            @Valid @RequestBody CreateDeviceRequest request) {
        CreateResult result = service.create(request.name(), request.brand(), request.state(), idempotencyKey);
        Device device = result.device();
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(device.getId())
                .toUri();
        ResponseEntity.BodyBuilder response = ResponseEntity.created(location).eTag(ETags.of(device));
        if (result.replayed()) {
            response.header(IDEMPOTENT_REPLAYED, "true");
        }
        return response.body(DeviceResponse.from(device));
    }

    @Operation(summary = "Fetch a single device", description = "The ETag header carries the version for If-Match.")
    @ApiResponse(responseCode = "200", description = "Found",
            headers = @Header(name = "ETag", description = "Current version, for If-Match"))
    @ApiResponse(responseCode = "404", description = "No device with this id")
    @GetMapping("/{id}")
    public ResponseEntity<DeviceResponse> get(@PathVariable UUID id) {
        return withETag(service.get(id));
    }

    /** Covers fetch all, by brand and by state; the filters can be combined. */
    @Operation(summary = "Fetch devices",
            description = "All devices, or filtered by brand (case-insensitive) and/or state. Paged; default sort creationTime,desc.")
    @ApiResponse(responseCode = "200", description = "A page of devices")
    @GetMapping
    public PagedModel<DeviceResponse> list(
            @RequestParam(required = false) @Size(max = 100) String brand,
            @RequestParam(required = false) DeviceState state,
            @ParameterObject @PageableDefault(size = 20, sort = "creationTime", direction = Sort.Direction.DESC)
            Pageable pageable) {
        pageable.getSort().forEach(order -> {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new InvalidSortException(order.getProperty(), SORTABLE);
            }
        });
        return new PagedModel<>(service.list(brand, state, pageable).map(DeviceResponse::from));
    }

    @Operation(summary = "Fully update a device", description = "Name and brand cannot change while the device is IN_USE.")
    @ApiResponse(responseCode = "200", description = "Updated",
            headers = @Header(name = "ETag", description = "New version, for If-Match"))
    @ApiResponse(responseCode = "404", description = "No device with this id")
    @ApiResponse(responseCode = "409", description = "Device in use, or changed concurrently")
    @ApiResponse(responseCode = "412", description = "If-Match does not match the current version")
    @PutMapping("/{id}")
    public ResponseEntity<DeviceResponse> replace(
            @PathVariable UUID id,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateDeviceRequest request) {
        Long expectedVersion = ETags.expectedVersion(ifMatch, id);
        return withETag(service.update(id, expectedVersion, request.name(), request.brand(), request.state()));
    }

    @Operation(summary = "Partially update a device", description = "Omitted fields are unchanged. Name and brand cannot change while the device is IN_USE.")
    @ApiResponse(responseCode = "200", description = "Updated",
            headers = @Header(name = "ETag", description = "New version, for If-Match"))
    @ApiResponse(responseCode = "404", description = "No device with this id")
    @ApiResponse(responseCode = "409", description = "Device in use, or changed concurrently")
    @ApiResponse(responseCode = "412", description = "If-Match does not match the current version")
    @PatchMapping("/{id}")
    public ResponseEntity<DeviceResponse> patch(
            @PathVariable UUID id,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PatchDeviceRequest request) {
        Long expectedVersion = ETags.expectedVersion(ifMatch, id);
        return withETag(service.update(id, expectedVersion, request.name(), request.brand(), request.state()));
    }

    @Operation(summary = "Delete a device", description = "IN_USE devices cannot be deleted.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "No device with this id")
    @ApiResponse(responseCode = "409", description = "Device in use")
    @ApiResponse(responseCode = "412", description = "If-Match does not match the current version")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID id,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.delete(id, ETags.expectedVersion(ifMatch, id));
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<DeviceResponse> withETag(Device device) {
        return ResponseEntity.ok().eTag(ETags.of(device)).body(DeviceResponse.from(device));
    }
}
