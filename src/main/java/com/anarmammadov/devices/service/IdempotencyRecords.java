package com.anarmammadov.devices.service;

import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.persistence.IdempotencyKey;
import com.anarmammadov.devices.persistence.IdempotencyKeyRepository;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Remembers which device a create request with an Idempotency-Key produced. Callers run it
 * inside their transaction, so the device and its key are stored together.
 */
@Component
public class IdempotencyRecords {

    private final IdempotencyKeyRepository repository;

    public IdempotencyRecords(IdempotencyKeyRepository repository) {
        this.repository = repository;
    }

    /** SHA-256 of the request body; a key may only be reused with the same body. */
    public static String fingerprint(String name, String brand, DeviceState state) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(String.join("\u0000", name, brand, state.name()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    /** The device created earlier with this key, if any. */
    public Optional<UUID> findDeviceId(String key, String fingerprint) {
        return repository.findById(key).map(stored -> {
            if (!stored.getRequestHash().equals(fingerprint)) {
                throw new IdempotencyKeyReuseException();
            }
            return stored.getDeviceId();
        });
    }

    /** Flushes at once, so a concurrent request with the same key fails on the primary key here. */
    public void record(String key, String fingerprint, UUID deviceId, Instant createdAt) {
        repository.saveAndFlush(new IdempotencyKey(key, fingerprint, deviceId, createdAt));
    }
}
