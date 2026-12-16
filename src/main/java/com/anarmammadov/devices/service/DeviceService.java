package com.anarmammadov.devices.service;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceNotFoundException;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.domain.VersionMismatchException;
import com.anarmammadov.devices.persistence.DeviceRepository;
import com.anarmammadov.devices.persistence.DeviceSpecifications;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Runs each use case in one transaction; the rules themselves are in {@link Device}.
 */
@Service
@Transactional(readOnly = true)
public class DeviceService {

    private final DeviceRepository repository;
    private final Clock clock;

    public DeviceService(DeviceRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public Device create(String name, String brand, DeviceState state) {
        DeviceState initialState = state != null ? state : DeviceState.AVAILABLE;
        // Match PostgreSQL precision so POST returns the same value as later reads.
        Instant creationTime = clock.instant().truncatedTo(ChronoUnit.MICROS);
        return repository.save(new Device(name, brand, initialState, creationTime));
    }

    public Device get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new DeviceNotFoundException(id));
    }

    public Page<Device> list(String brand, DeviceState state, Pageable pageable) {
        return repository.findAll(DeviceSpecifications.withFilter(brand, state), pageable);
    }

    /**
     * Serves both PUT and PATCH: {@code null} keeps the current value. A non-null
     * {@code expectedVersion} must match the stored version (If-Match).
     */
    @Transactional
    public Device update(UUID id, Long expectedVersion, String name, String brand, DeviceState state) {
        Device device = getExpected(id, expectedVersion);
        device.update(name, brand, state);
        // Flush now so a version conflict fails here, before the response is built.
        return repository.saveAndFlush(device);
    }

    @Transactional
    public void delete(UUID id, Long expectedVersion) {
        Device device = getExpected(id, expectedVersion);
        device.ensureDeletable();
        repository.delete(device);
    }

    private Device getExpected(UUID id, Long expectedVersion) {
        Device device = get(id);
        if (expectedVersion != null && !expectedVersion.equals(device.getVersion())) {
            throw new VersionMismatchException(id);
        }
        return device;
    }
}
