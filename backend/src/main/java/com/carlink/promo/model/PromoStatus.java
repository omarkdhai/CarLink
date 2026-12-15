package com.carlink.promo.model;

/**
 * Where a promo code stands at a given moment. Only {@link #ACTIVE} gives a
 * discount; the others say why not (shown to the admin, and as a reason code
 * to the customer).
 */
public enum PromoStatus {
    ACTIVE,
    NOT_STARTED,
    EXPIRED,
    USED_UP,
    DISABLED,
    /** No code with that name. Never stored, only reported. */
    NOT_FOUND
}
