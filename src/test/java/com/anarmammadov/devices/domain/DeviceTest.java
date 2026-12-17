package com.anarmammadov.devices.domain;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeviceTest {

    private static final Instant CREATED = Instant.parse("2026-01-01T10:00:00Z");

    private static Device device(DeviceState state) {
        return new Device("Pixel 9", "Google", state, CREATED);
    }

    @Test
    void rejectsBlankNameOrBrandOnCreation() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Device(" ", "Google", DeviceState.AVAILABLE, CREATED));
        assertThatIllegalArgumentException().isThrownBy(() -> new Device("Pixel", "", DeviceState.AVAILABLE, CREATED));
    }

    @Test
    void storesNameAndBrandWithoutSurroundingWhitespace() {
        Device device = new Device("  Pixel 9 ", " Google ", DeviceState.AVAILABLE, CREATED);

        assertThat(device.getName()).isEqualTo("Pixel 9");
        assertThat(device.getBrand()).isEqualTo("Google");
    }

    @Nested
    class Update {

        @ParameterizedTest
        @EnumSource(value = DeviceState.class, names = {"AVAILABLE", "INACTIVE"})
        void changesAllFieldsWhenNotInUse(DeviceState state) {
            Device device = device(state);

            device.update("Galaxy S25", "Samsung", DeviceState.IN_USE);

            assertThat(device.getName()).isEqualTo("Galaxy S25");
            assertThat(device.getBrand()).isEqualTo("Samsung");
            assertThat(device.getState()).isEqualTo(DeviceState.IN_USE);
        }

        @Test
        void nullArgumentsKeepCurrentValues() {
            Device device = device(DeviceState.AVAILABLE);

            device.update(null, null, DeviceState.INACTIVE);

            assertThat(device.getName()).isEqualTo("Pixel 9");
            assertThat(device.getBrand()).isEqualTo("Google");
            assertThat(device.getState()).isEqualTo(DeviceState.INACTIVE);
        }

        @Test
        void neverChangesCreationTime() {
            Device device = device(DeviceState.AVAILABLE);

            device.update("Galaxy S25", "Samsung", DeviceState.INACTIVE);

            assertThat(device.getCreationTime()).isEqualTo(CREATED);
        }

        @Test
        void rejectsNameChangeWhileInUse() {
            Device device = device(DeviceState.IN_USE);

            assertThatThrownBy(() -> device.update("Galaxy S25", null, null))
                    .isInstanceOf(DeviceInUseException.class);
            assertThat(device.getName()).isEqualTo("Pixel 9");
        }

        @Test
        void rejectsBrandChangeWhileInUse() {
            Device device = device(DeviceState.IN_USE);

            assertThatThrownBy(() -> device.update(null, "Samsung", null))
                    .isInstanceOf(DeviceInUseException.class);
            assertThat(device.getBrand()).isEqualTo("Google");
        }

        @Test
        void allowsStateChangeWhileInUse() {
            Device device = device(DeviceState.IN_USE);

            device.update(null, null, DeviceState.AVAILABLE);

            assertThat(device.getState()).isEqualTo(DeviceState.AVAILABLE);
        }

        @Test
        void allowsResendingCurrentNameAndBrandWhileInUse() {
            Device device = device(DeviceState.IN_USE);

            device.update("Pixel 9", "Google", DeviceState.AVAILABLE);

            assertThat(device.getState()).isEqualTo(DeviceState.AVAILABLE);
        }

        @Test
        void surroundingWhitespaceIsNotARenameWhileInUse() {
            Device device = device(DeviceState.IN_USE);

            device.update(" Pixel 9 ", "Google ", DeviceState.INACTIVE);

            assertThat(device.getName()).isEqualTo("Pixel 9");
            assertThat(device.getState()).isEqualTo(DeviceState.INACTIVE);
        }

        @Test
        void rejectsRenameInTheSameUpdateThatReleasesTheDevice() {
            Device device = device(DeviceState.IN_USE);

            assertThatThrownBy(() -> device.update("Galaxy S25", null, DeviceState.AVAILABLE))
                    .isInstanceOf(DeviceInUseException.class);
            assertThat(device.getState()).as("nothing is applied on rejection").isEqualTo(DeviceState.IN_USE);
        }

        @Test
        void rejectsBlankName() {
            Device device = device(DeviceState.AVAILABLE);

            assertThatIllegalArgumentException().isThrownBy(() -> device.update("  ", null, null));
        }
    }

    @Nested
    class Delete {

        @Test
        void inUseDeviceIsNotDeletable() {
            assertThatThrownBy(() -> device(DeviceState.IN_USE).ensureDeletable())
                    .isInstanceOf(DeviceInUseException.class);
        }

        @ParameterizedTest
        @EnumSource(value = DeviceState.class, names = {"AVAILABLE", "INACTIVE"})
        void otherStatesAreDeletable(DeviceState state) {
            assertThatCode(() -> device(state).ensureDeletable()).doesNotThrowAnyException();
        }
    }
}
