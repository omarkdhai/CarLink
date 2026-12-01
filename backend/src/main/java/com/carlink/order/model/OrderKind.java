package com.carlink.order.model;

/** {@code NEW} mints stickers; {@code RENEWAL} adds a year to existing ones (reprinted, same QR). */
public enum OrderKind {
    NEW,
    RENEWAL
}
