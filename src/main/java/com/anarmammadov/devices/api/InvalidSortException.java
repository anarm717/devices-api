package com.anarmammadov.devices.api;

import java.util.Set;
import java.util.TreeSet;

/** A {@code sort} query parameter names a property clients may not sort by. */
class InvalidSortException extends RuntimeException {

    InvalidSortException(String property, Set<String> allowed) {
        super("Cannot sort by '" + property + "'; allowed: " + String.join(", ", new TreeSet<>(allowed)));
    }
}
