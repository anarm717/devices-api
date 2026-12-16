package com.anarmammadov.devices.service;

import com.anarmammadov.devices.domain.Device;

/** The created device, and whether it comes from an earlier request with the same Idempotency-Key. */
public record CreateResult(Device device, boolean replayed) {
}
