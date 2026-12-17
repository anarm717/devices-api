package com.anarmammadov.devices.service;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceInUseException;
import com.anarmammadov.devices.domain.DeviceNotFoundException;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.domain.VersionMismatchException;
import com.anarmammadov.devices.domain.IdempotencyKeyReuseException;
import com.anarmammadov.devices.persistence.DeviceRepository;
import com.anarmammadov.devices.persistence.IdempotencyKey;
import com.anarmammadov.devices.persistence.IdempotencyKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeviceServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-16T12:00:00Z");
    private static final UUID ID = UUID.randomUUID();

    @Mock
    private DeviceRepository repository;

    @Mock
    private IdempotencyKeyRepository idempotencyKeys;

    @Mock
    private PlatformTransactionManager transactionManager;

    private DeviceService service;

    @BeforeEach
    void setUp() {
        service = new DeviceService(repository, idempotencyKeys, Clock.fixed(NOW, ZoneOffset.UTC), transactionManager);
    }

    @Test
    void createSetsCreationTimeFromClockAndDefaultsStateToAvailable() {
        when(repository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));

        Device created = service.create("Pixel 9", "Google", null, null).device();

        assertThat(created.getCreationTime()).isEqualTo(NOW);
        assertThat(created.getState()).isEqualTo(DeviceState.AVAILABLE);
    }

    @Test
    void createTruncatesCreationTimeToDatabasePrecision() {
        Instant withNanos = Instant.parse("2026-12-16T12:00:00.123456789Z");
        service = new DeviceService(repository, idempotencyKeys, Clock.fixed(withNanos, ZoneOffset.UTC), transactionManager);
        when(repository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.create("Pixel 9", "Google", null, null).device().getCreationTime())
                .isEqualTo(Instant.parse("2026-12-16T12:00:00.123456Z"));
    }

    @Test
    void createKeepsGivenState() {
        when(repository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.create("Pixel 9", "Google", DeviceState.INACTIVE, null).device().getState())
                .isEqualTo(DeviceState.INACTIVE);
    }

    @Test
    void createWithNewIdempotencyKeyStoresTheKey() {
        when(repository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));
        when(idempotencyKeys.findById("key-1")).thenReturn(Optional.empty());

        CreateResult result = service.create("Pixel 9", "Google", null, "key-1");

        assertThat(result.replayed()).isFalse();
        verify(idempotencyKeys).saveAndFlush(any(IdempotencyKey.class));
    }

    @Test
    void createWithKnownIdempotencyKeyReturnsTheFirstDevice() {
        Device first = new Device("Pixel 9", "Google", DeviceState.AVAILABLE, NOW);
        ReflectionTestUtils.setField(first, "id", ID);
        when(repository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));
        when(idempotencyKeys.findById("key-1")).thenReturn(Optional.empty());
        service.create("Pixel 9", "Google", null, "key-1");
        var stored = org.mockito.ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(idempotencyKeys).saveAndFlush(stored.capture());
        IdempotencyKey key = new IdempotencyKey("key-1", stored.getValue().getRequestHash(), ID, NOW);
        when(idempotencyKeys.findById("key-1")).thenReturn(Optional.of(key));
        when(repository.findById(ID)).thenReturn(Optional.of(first));

        CreateResult result = service.create("Pixel 9", "Google", DeviceState.AVAILABLE, "key-1");

        assertThat(result.replayed()).as("explicit AVAILABLE equals the default").isTrue();
        assertThat(result.device()).isSameAs(first);
    }

    @Test
    void createWithKnownIdempotencyKeyButDifferentBodyIsRejected() {
        IdempotencyKey key = new IdempotencyKey("key-1", "hash-of-another-body", ID, NOW);
        when(idempotencyKeys.findById("key-1")).thenReturn(Optional.of(key));

        assertThatThrownBy(() -> service.create("Pixel 9", "Google", null, "key-1"))
                .isInstanceOf(IdempotencyKeyReuseException.class);
        verify(repository, never()).save(any(Device.class));
    }

    @Test
    void getThrowsWhenMissing() {
        when(repository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(ID)).isInstanceOf(DeviceNotFoundException.class);
    }

    @Test
    void updateAppliesChangesAndFlushes() {
        Device device = new Device("Pixel 9", "Google", DeviceState.AVAILABLE, NOW);
        when(repository.findById(ID)).thenReturn(Optional.of(device));
        when(repository.saveAndFlush(device)).thenReturn(device);

        Device updated = service.update(ID, null, "Pixel 10", null, null);

        assertThat(updated.getName()).isEqualTo("Pixel 10");
        verify(repository).saveAndFlush(device);
    }

    @Test
    void updateOfInUseDeviceNameIsRejectedAndNotSaved() {
        Device device = new Device("Pixel 9", "Google", DeviceState.IN_USE, NOW);
        when(repository.findById(ID)).thenReturn(Optional.of(device));

        assertThatThrownBy(() -> service.update(ID, null, "Pixel 10", null, null))
                .isInstanceOf(DeviceInUseException.class);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void updateThrowsWhenMissing() {
        when(repository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(ID, null, "x", null, null))
                .isInstanceOf(DeviceNotFoundException.class);
    }

    @Test
    void updateWithMatchingVersionSucceeds() {
        Device device = new Device("Pixel 9", "Google", DeviceState.AVAILABLE, NOW);
        ReflectionTestUtils.setField(device, "version", 3L);
        when(repository.findById(ID)).thenReturn(Optional.of(device));
        when(repository.saveAndFlush(device)).thenReturn(device);

        assertThat(service.update(ID, 3L, "Pixel 10", null, null).getName()).isEqualTo("Pixel 10");
    }

    @Test
    void updateWithStaleVersionIsRejected() {
        Device device = new Device("Pixel 9", "Google", DeviceState.AVAILABLE, NOW);
        ReflectionTestUtils.setField(device, "version", 3L);
        when(repository.findById(ID)).thenReturn(Optional.of(device));

        assertThatThrownBy(() -> service.update(ID, 2L, "Pixel 10", null, null))
                .isInstanceOf(VersionMismatchException.class);
        assertThat(device.getName()).isEqualTo("Pixel 9");
    }

    @Test
    void deleteWithStaleVersionIsRejected() {
        Device device = new Device("Pixel 9", "Google", DeviceState.AVAILABLE, NOW);
        ReflectionTestUtils.setField(device, "version", 3L);
        when(repository.findById(ID)).thenReturn(Optional.of(device));

        assertThatThrownBy(() -> service.delete(ID, 2L)).isInstanceOf(VersionMismatchException.class);
        verify(repository, never()).delete(any(Device.class));
    }

    @Test
    void deleteRemovesDeviceThatIsNotInUse() {
        Device device = new Device("Pixel 9", "Google", DeviceState.INACTIVE, NOW);
        when(repository.findById(ID)).thenReturn(Optional.of(device));

        service.delete(ID, null);

        verify(repository).delete(device);
    }

    @Test
    void deleteOfInUseDeviceIsRejected() {
        Device device = new Device("Pixel 9", "Google", DeviceState.IN_USE, NOW);
        when(repository.findById(ID)).thenReturn(Optional.of(device));

        assertThatThrownBy(() -> service.delete(ID, null)).isInstanceOf(DeviceInUseException.class);
        verify(repository, never()).delete(any(Device.class));
    }

    @Test
    void deleteThrowsWhenMissing() {
        when(repository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(ID, null)).isInstanceOf(DeviceNotFoundException.class);
    }

    @Test
    void addsIdAsTieBreakerToTheRequestedSort() {
        Pageable byBrand = PageRequest.of(2, 7, Sort.by("brand"));
        Pageable byId = PageRequest.of(0, 7, Sort.by(Sort.Direction.DESC, "id"));

        assertThat(DeviceService.withIdTieBreaker(byBrand).getSort()).isEqualTo(Sort.by("brand", "id"));
        assertThat(DeviceService.withIdTieBreaker(byBrand).getPageNumber()).isEqualTo(2);
        assertThat(DeviceService.withIdTieBreaker(byId)).isSameAs(byId);
        assertThat(DeviceService.withIdTieBreaker(Pageable.unpaged())).isEqualTo(Pageable.unpaged());
    }
}
