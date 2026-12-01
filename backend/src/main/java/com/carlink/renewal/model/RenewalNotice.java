package com.carlink.renewal.model;

/** Reminder e-mails, in order. The ordinal is stored in {@code stickers.renewal_notice}. */
public enum RenewalNotice {
    NONE,
    /** 30 days left. */
    MONTH_LEFT,
    /** 7 days left. */
    WEEK_LEFT,
    /** The year is over; alerts still work during the grace period. */
    ENDED,
    /** Alerts are off. */
    ALERTS_OFF
}
