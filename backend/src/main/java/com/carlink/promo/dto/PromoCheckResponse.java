package com.carlink.promo.dto;

import java.math.BigDecimal;

/**
 * The price of a basket with a valid code. Display only: the order is priced
 * again, and the code checked again, when it is placed.
 */
public record PromoCheckResponse(
        String code,
        int percentOff,
        BigDecimal subtotal,
        BigDecimal discount,
        BigDecimal deliveryFee,
        BigDecimal total
) {
}
