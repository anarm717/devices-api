package com.anarmammadov.devices.service;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceInUseException;
import com.anarmammadov.devices.domain.DeviceNotFoundException;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.persistence.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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

    private DeviceService service;

    @BeforeEach
    void setUp() {
        service = new DeviceService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createSetsCreationTimeFromClockAndDefaultsStateToAvailable() {
        when(repository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));

        Device created = service.create("Pixel 9", "Google", null);

        assertThat(created.getCreationTime()).isEqualTo(NOW);
        assertThat(created.getState()).isEqualTo(DeviceState.AVAILABLE);
    }

    @Test
    void createTruncatesCreationTimeToDatabasePrecision() {
        Instant withNanos = Instant.parse("2026-12-16T12:00:00.123456789Z");
        service = new DeviceService(repository, Clock.fixed(withNanos, ZoneOffset.UTC));
        when(repository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.create("Pixel 9", "Google", null).getCreationTime())
                .isEqualTo(Instant.parse("2026-12-16T12:00:00.123456Z"));
    }

    @Test
    void createKeepsGivenState() {
        when(repository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.create("Pixel 9", "Google", DeviceState.INACTIVE).getState())
                .isEqualTo(DeviceState.INACTIVE);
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

        Device updated = service.update(ID, "Pixel 10", null, null);

        assertThat(updated.getName()).isEqualTo("Pixel 10");
        verify(repository).saveAndFlush(device);
    }

    @Test
    void updateOfInUseDeviceNameIsRejectedAndNotSaved() {
        Device device = new Device("Pixel 9", "Google", DeviceState.IN_USE, NOW);
        when(repository.findById(ID)).thenReturn(Optional.of(device));

        assertThatThrownBy(() -> service.update(ID, "Pixel 10", null, null))
                .isInstanceOf(DeviceInUseException.class);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void updateThrowsWhenMissing() {
        when(repository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(ID, "x", null, null))
                .isInstanceOf(DeviceNotFoundException.class);
    }

    @Test
    void deleteRemovesDeviceThatIsNotInUse() {
        Device device = new Device("Pixel 9", "Google", DeviceState.INACTIVE, NOW);
        when(repository.findById(ID)).thenReturn(Optional.of(device));

        service.delete(ID);

        verify(repository).delete(device);
    }

    @Test
    void deleteOfInUseDeviceIsRejected() {
        Device device = new Device("Pixel 9", "Google", DeviceState.IN_USE, NOW);
        when(repository.findById(ID)).thenReturn(Optional.of(device));

        assertThatThrownBy(() -> service.delete(ID)).isInstanceOf(DeviceInUseException.class);
        verify(repository, never()).delete(any(Device.class));
    }

    @Test
    void deleteThrowsWhenMissing() {
        when(repository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(ID)).isInstanceOf(DeviceNotFoundException.class);
    }
}
