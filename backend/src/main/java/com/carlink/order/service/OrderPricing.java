package com.carlink.order.service;

import com.carlink.order.dto.OrderItemRequest;
import com.carlink.order.model.StickerPackage;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The arithmetic of a new order's price, shared by checkout and the promo code
 * check so both always agree. Prices come from {@link StickerPackage}; the
 * frontend mirrors them in {@code src/lib/pricing.ts}.
 */
public final class OrderPricing {

    /** Flat delivery fee, added once per order and never discounted. */
    public static final BigDecimal DELIVERY_FEE = new BigDecimal("7.00");

    /** Packages a promo code applies to: the single sticker and the pack of 2. */
    public static final Set<StickerPackage> PROMO_PACKAGES = EnumSet.of(StickerPackage.SINGLE, StickerPackage.DOUBLE);

    private OrderPricing() {
    }

    /** Sticker price of the order, without delivery. */
    public static BigDecimal subtotal(List<OrderItemRequest> items) {
        BigDecimal sum = BigDecimal.ZERO;
        for (OrderItemRequest it : items) {
            sum = sum.add(line(it));
        }
        return sum;
    }

    /** The part of the sticker price a promo code may discount. */
    public static BigDecimal promoEligible(List<OrderItemRequest> items) {
        BigDecimal sum = BigDecimal.ZERO;
        for (OrderItemRequest it : items) {
            if (PROMO_PACKAGES.contains(it.stickerPackage())) {
                sum = sum.add(line(it));
            }
        }
        return sum;
    }

    /** {@code percentOff} percent of {@code amount}, to the cent. */
    public static BigDecimal discount(BigDecimal amount, int percentOff) {
        return amount.multiply(BigDecimal.valueOf(percentOff))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    /** What the customer pays: stickers, minus the discount, plus delivery. */
    public static BigDecimal total(List<OrderItemRequest> items, BigDecimal discount) {
        return subtotal(items).subtract(discount).add(DELIVERY_FEE).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal line(OrderItemRequest it) {
        return it.stickerPackage().packPrice().multiply(BigDecimal.valueOf(it.quantity()));
    }
}
