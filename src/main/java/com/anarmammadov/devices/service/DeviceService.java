package com.anarmammadov.devices.service;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceNotFoundException;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.domain.IdempotencyKeyReuseException;
import com.anarmammadov.devices.domain.VersionMismatchException;
import com.anarmammadov.devices.persistence.DeviceRepository;
import com.anarmammadov.devices.persistence.DeviceSpecifications;
import com.anarmammadov.devices.persistence.IdempotencyKey;
import com.anarmammadov.devices.persistence.IdempotencyKeyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Runs each use case in one transaction; the rules themselves are in {@link Device}.
 */
@Service
@Transactional(readOnly = true)
public class DeviceService {

    private static final Logger log = LoggerFactory.getLogger(DeviceService.class);

    private final DeviceRepository repository;
    private final IdempotencyKeyRepository idempotencyKeys;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public DeviceService(DeviceRepository repository, IdempotencyKeyRepository idempotencyKeys,
                         Clock clock, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.idempotencyKeys = idempotencyKeys;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Creates a device. With an idempotency key, a repeated request returns the device the
     * first one created; the key's primary key in the database settles concurrent repeats.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public CreateResult create(String name, String brand, DeviceState state, String idempotencyKey) {
        CreateResult result = createOrReplay(name, brand, state != null ? state : DeviceState.AVAILABLE, idempotencyKey);
        Device device = result.device();
        if (result.replayed()) {
            log.info("Replayed create of device {} for a repeated idempotency key", device.getId());
        } else {
            log.info("Created device {} in state {}", device.getId(), device.getState());
        }
        return result;
    }

    private CreateResult createOrReplay(String name, String brand, DeviceState state, String idempotencyKey) {
        if (idempotencyKey == null) {
            return transaction.execute(tx -> new CreateResult(insert(name, brand, state, null, null), false));
        }
        String requestHash = hash(name, brand, state);
        try {
            return transaction.execute(tx -> replay(idempotencyKey, requestHash).orElseGet(() ->
                    new CreateResult(insert(name, brand, state, idempotencyKey, requestHash), false)));
        } catch (DataIntegrityViolationException e) {
            // A concurrent request with the same key committed first: answer with its device.
            return transaction.execute(tx -> replay(idempotencyKey, requestHash)).orElseThrow(() -> e);
        }
    }

    private Device insert(String name, String brand, DeviceState state, String idempotencyKey, String requestHash) {
        // Match PostgreSQL precision so POST returns the same value as later reads.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Device device = repository.save(new Device(name, brand, state, now));
        if (idempotencyKey != null) {
            idempotencyKeys.saveAndFlush(new IdempotencyKey(idempotencyKey, requestHash, device.getId(), now));
        }
        return device;
    }

    private Optional<CreateResult> replay(String idempotencyKey, String requestHash) {
        return idempotencyKeys.findById(idempotencyKey).map(stored -> {
            if (!stored.getRequestHash().equals(requestHash)) {
                throw new IdempotencyKeyReuseException();
            }
            return new CreateResult(get(stored.getDeviceId()), true);
        });
    }

    private static String hash(String name, String brand, DeviceState state) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(String.join("\u0000", name, brand, state.name()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    public Device get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new DeviceNotFoundException(id));
    }

    public Page<Device> list(String brand, DeviceState state, Pageable pageable) {
        return repository.findAll(DeviceSpecifications.withFilter(brand, state), withIdTieBreaker(pageable));
    }

    // Rows with equal sort values come back in any order; id makes paging stable.
    static Pageable withIdTieBreaker(Pageable pageable) {
        if (pageable.isUnpaged() || pageable.getSort().getOrderFor("id") != null) {
            return pageable;
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort().and(Sort.by("id")));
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
        Device saved = repository.saveAndFlush(device);
        log.info("Updated device {} to version {}, state {}", id, saved.getVersion(), saved.getState());
        return saved;
    }

    @Transactional
    public void delete(UUID id, Long expectedVersion) {
        Device device = getExpected(id, expectedVersion);
        device.ensureDeletable();
        repository.delete(device);
        log.info("Deleted device {}", id);
    }

    private Device getExpected(UUID id, Long expectedVersion) {
        Device device = get(id);
        if (expectedVersion != null && !expectedVersion.equals(device.getVersion())) {
            throw new VersionMismatchException(id);
        }
        return device;
    }
}
