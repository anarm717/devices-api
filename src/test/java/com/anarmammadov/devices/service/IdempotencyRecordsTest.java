package com.anarmammadov.devices.service;

import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.persistence.IdempotencyKey;
import com.anarmammadov.devices.persistence.IdempotencyKeyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdempotencyRecordsTest {

    private static final UUID DEVICE_ID = UUID.randomUUID();

    @Mock
    private IdempotencyKeyRepository repository;

    @Test
    void fingerprintChangesWithEveryFieldAndKeepsFieldBoundaries() {
        String base = IdempotencyRecords.fingerprint("Pixel 9", "Google", DeviceState.AVAILABLE);

        assertThat(IdempotencyRecords.fingerprint("Pixel 9", "Google", DeviceState.AVAILABLE)).isEqualTo(base);
        assertThat(IdempotencyRecords.fingerprint("Pixel 8", "Google", DeviceState.AVAILABLE)).isNotEqualTo(base);
        assertThat(IdempotencyRecords.fingerprint("Pixel 9", "Samsung", DeviceState.AVAILABLE)).isNotEqualTo(base);
        assertThat(IdempotencyRecords.fingerprint("Pixel 9", "Google", DeviceState.IN_USE)).isNotEqualTo(base);
        assertThat(IdempotencyRecords.fingerprint("ab", "c", DeviceState.AVAILABLE))
                .isNotEqualTo(IdempotencyRecords.fingerprint("a", "bc", DeviceState.AVAILABLE));
    }

    @Test
    void findsTheDeviceOfAKeyUsedWithTheSameBody() {
        when(repository.findById("key-1")).thenReturn(Optional.of(stored("same")));
        when(repository.findById("key-2")).thenReturn(Optional.empty());
        IdempotencyRecords records = new IdempotencyRecords(repository);

        assertThat(records.findDeviceId("key-1", "same")).contains(DEVICE_ID);
        assertThat(records.findDeviceId("key-2", "same")).isEmpty();
    }

    @Test
    void rejectsAKeyReusedWithAnotherBody() {
        when(repository.findById("key-1")).thenReturn(Optional.of(stored("first-body")));

        assertThatThrownBy(() -> new IdempotencyRecords(repository).findDeviceId("key-1", "second-body"))
                .isInstanceOf(IdempotencyKeyReuseException.class);
    }

    private static IdempotencyKey stored(String fingerprint) {
        return new IdempotencyKey("key-1", fingerprint, DEVICE_ID, Instant.parse("2026-12-16T12:00:00Z"));
    }
}
