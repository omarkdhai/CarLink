package com.carlink.promo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * A new promo code. Dates are calendar days in Tunisia: the code works from
 * the start of {@code validFrom} to the end of {@code validUntil}.
 *
 * @param code       optional: the admin's own code (letters, digits, '-'); generated when blank
 * @param percentOff 1 to 90 percent off the sticker price
 * @param maxUses    optional limit on how many orders may use it; null = unlimited
 */
public record PromoCodeCreateRequest(
        @Size(max = 32) String code,
        @Min(1) @Max(90) int percentOff,
        @NotNull LocalDate validFrom,
        @NotNull LocalDate validUntil,
        @Min(1) @Max(100000) Integer maxUses
) {
}
