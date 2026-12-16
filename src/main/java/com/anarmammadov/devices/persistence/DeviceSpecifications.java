package com.anarmammadov.devices.persistence;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceState;
import org.springframework.data.jpa.domain.Specification;

import java.util.Locale;

/**
 * Optional filters for the device list; a filter that is not given adds no condition.
 */
public final class DeviceSpecifications {

    private DeviceSpecifications() {
    }

    public static Specification<Device> withFilter(String brand, DeviceState state) {
        Specification<Device> spec = Specification.unrestricted();
        if (brand != null && !brand.isBlank()) {
            spec = spec.and(brandEqualsIgnoreCase(brand.trim()));
        }
        if (state != null) {
            spec = spec.and(hasState(state));
        }
        return spec;
    }

    /** Matches the {@code LOWER(brand)} index. */
    static Specification<Device> brandEqualsIgnoreCase(String brand) {
        String lowered = brand.toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get("brand")), lowered);
    }

    static Specification<Device> hasState(DeviceState state) {
        return (root, query, cb) -> cb.equal(root.get("state"), state);
    }
}
