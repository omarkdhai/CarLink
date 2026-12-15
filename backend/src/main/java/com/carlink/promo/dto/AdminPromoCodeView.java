package com.carlink.promo.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A promo code as the admin sees it. {@code validFrom} and {@code validUntil}
 * are the first and last calendar days (Tunisia) the code works.
 *
 * @param status ACTIVE, NOT_STARTED, EXPIRED, USED_UP or DISABLED right now
 */
public record AdminPromoCodeView(
        UUID id,
        String code,
        int percentOff,
        LocalDate validFrom,
        LocalDate validUntil,
        Integer maxUses,
        int usedCount,
        boolean active,
        String status,
        Instant createdAt
) {
}
