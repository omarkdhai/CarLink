package com.carlink.renewal.service;

import com.carlink.order.model.StickerPackage;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Renewal prices use the pack prices: 1 sticker costs a single, 2 a double, 20
 * a business pack, and any other number the cheapest mix. Mirrored for display
 * by {@code renewalPrice} in the frontend's {@code lib/pricing.ts}.
 */
public final class RenewalPricing {

    /** One order line; {@code stickersPerPack} is how many stickers each pack really renews. */
    public record Line(StickerPackage pack, int quantity, int stickersPerPack) {
        public BigDecimal subtotal() {
            return pack.packPrice().multiply(BigDecimal.valueOf(quantity));
        }
    }

    private RenewalPricing() {
    }

    public static List<Line> lines(int stickers) {
        int businessSize = StickerPackage.BUSINESS.stickersPerPack();
        List<Line> lines = new ArrayList<>();
        if (stickers / businessSize > 0) {
            lines.add(new Line(StickerPackage.BUSINESS, stickers / businessSize, businessSize));
        }
        int rest = stickers % businessSize;
        List<Line> small = new ArrayList<>();
        if (rest / 2 > 0) {
            small.add(new Line(StickerPackage.DOUBLE, rest / 2, 2));
        }
        if (rest % 2 > 0) {
            small.add(new Line(StickerPackage.SINGLE, 1, 1));
        }
        // 19 stickers in small packs would cost more than 20 in a business pack.
        if (total(small).compareTo(StickerPackage.BUSINESS.packPrice()) > 0) {
            lines.add(new Line(StickerPackage.BUSINESS, 1, rest));
        } else {
            lines.addAll(small);
        }
        return lines;
    }

    /** Price of the stickers, without delivery. */
    public static BigDecimal total(List<Line> lines) {
        return lines.stream().map(Line::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
