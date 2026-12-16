package com.anarmammadov.devices.service;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceNotFoundException;
import com.anarmammadov.devices.domain.DeviceState;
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
 * Use cases for devices. Business rules are enforced by {@link Device}; this class loads,
 * applies and stores within one transaction.
 * <p>
 * Concurrency: every write goes through the entity's {@code @Version}, so if two requests
 * change (or one deletes) the same device at the same time, the later commit fails with
 * an optimistic locking error instead of overwriting the first. This also closes the
 * check-then-act gap in delete: a device cannot become in use between the in-use check
 * and the DELETE without the delete failing.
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

    /** Creates a device; a missing state defaults to {@link DeviceState#AVAILABLE}. */
    @Transactional
    public Device create(String name, String brand, DeviceState state) {
        DeviceState initialState = state != null ? state : DeviceState.AVAILABLE;
        // PostgreSQL stores microseconds. Truncating here makes the response to POST show
        // the same creation time that every later GET returns.
        Instant creationTime = clock.instant().truncatedTo(ChronoUnit.MICROS);
        return repository.save(new Device(name, brand, initialState, creationTime));
    }

    public Device get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new DeviceNotFoundException(id));
    }

    /** Lists devices, optionally filtered by brand (case-insensitive) and/or state. */
    public Page<Device> list(String brand, DeviceState state, Pageable pageable) {
        return repository.findAll(DeviceSpecifications.withFilter(brand, state), pageable);
    }

    /**
     * Updates a device. {@code null} arguments keep the current value, so the same
     * method serves full (PUT) and partial (PATCH) updates.
     */
    @Transactional
    public Device update(UUID id, String name, String brand, DeviceState state) {
        Device device = get(id);
        device.update(name, brand, state);
        // Flush inside the transaction so the returned version is the stored one and
        // an optimistic locking conflict surfaces here, not after the response is built.
        return repository.saveAndFlush(device);
    }

    @Transactional
    public void delete(UUID id) {
        Device device = get(id);
        device.ensureDeletable();
        repository.delete(device);
    }
}
