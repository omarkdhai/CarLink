package com.carlink.sticker.model;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** One paid year: the same calendar day a year later, in Tunisia. */
public final class PlanYear {

    public static final ZoneId ZONE = ZoneId.of("Africa/Tunis");

    private PlanYear() {
    }

    /** Whole seconds, so the value is identical before and after the database. */
    public static Instant after(Instant start) {
        return start.atZone(ZONE).plusYears(1).toInstant().truncatedTo(ChronoUnit.SECONDS);
    }
}
