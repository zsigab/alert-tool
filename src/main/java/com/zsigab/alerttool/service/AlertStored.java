package com.zsigab.alerttool.service;

/** Event for an alert that the store saved as new. */
public record AlertStored(long alertId, long sourceId, String alertType) {
}
