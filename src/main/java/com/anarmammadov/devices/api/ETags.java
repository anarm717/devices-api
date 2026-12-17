package com.anarmammadov.devices.api;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.service.VersionMismatchException;

import java.util.UUID;

/** Maps the entity version to a strong ETag and back. */
final class ETags {

    private ETags() {
    }

    static String of(Device device) {
        return "\"" + device.getVersion() + "\"";
    }

    /**
     * Returns the version an {@code If-Match} header asks for, or {@code null} when there is
     * no precondition. A value that cannot be a current ETag (weak, malformed) never matches.
     */
    static Long expectedVersion(String ifMatch, UUID id) {
        if (ifMatch == null || ifMatch.isBlank() || ifMatch.trim().equals("*")) {
            return null;
        }
        String value = ifMatch.trim();
        if (value.length() < 3 || !value.startsWith("\"") || !value.endsWith("\"")) {
            throw new VersionMismatchException(id);
        }
        try {
            return Long.parseLong(value.substring(1, value.length() - 1));
        } catch (NumberFormatException e) {
            throw new VersionMismatchException(id);
        }
    }
}
