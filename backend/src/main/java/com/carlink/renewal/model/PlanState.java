package com.carlink.renewal.model;

/**
 * Where a sticker is in its paid year. {@code NONE}: not activated yet.
 * {@code ACTIVE}: nothing to do. {@code DUE}: can be renewed. {@code GRACE}: the
 * year is over but alerts still work. {@code EXPIRED}: alerts are off until it
 * is renewed.
 */
public enum PlanState {
    NONE, ACTIVE, DUE, GRACE, EXPIRED;

    public boolean renewable() {
        return this == DUE || this == GRACE || this == EXPIRED;
    }
}
