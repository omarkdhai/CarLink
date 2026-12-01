package com.carlink.order.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Pins the shop prices; the frontend copy is checked by pricing.test.ts. */
class StickerPackageTest {

    @ParameterizedTest
    @CsvSource({"SINGLE, 29.00, 1", "DOUBLE, 49.00, 2", "BUSINESS, 450.00, 20"})
    void pricesAndStickerCounts(StickerPackage pack, BigDecimal price, int stickers) {
        assertThat(pack.packPrice()).isEqualByComparingTo(price);
        assertThat(pack.stickersPerPack()).isEqualTo(stickers);
    }
}
