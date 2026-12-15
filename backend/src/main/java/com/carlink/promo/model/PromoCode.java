package com.carlink.promo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A percentage off the sticker price of a new order, created by an admin and
 * valid from {@code validFrom} (inclusive) to {@code validUntil} (exclusive).
 * {@code usedCount} only grows, through an atomic update when an order is
 * placed, so a limited code can never be used more than {@code maxUses} times.
 */
@Entity
@Table(name = "promo_codes")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PromoCode {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(name = "percent_off", nullable = false)
    private int percentOff;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    @Column(name = "valid_until", nullable = false)
    private Instant validUntil;

    /** Null means unlimited. */
    @Column(name = "max_uses")
    private Integer maxUses;

    @Column(name = "used_count", nullable = false)
    private int usedCount;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Why a code can or cannot be used right now. */
    public PromoStatus statusAt(Instant now) {
        if (!active) {
            return PromoStatus.DISABLED;
        }
        if (now.isBefore(validFrom)) {
            return PromoStatus.NOT_STARTED;
        }
        if (!now.isBefore(validUntil)) {
            return PromoStatus.EXPIRED;
        }
        if (maxUses != null && usedCount >= maxUses) {
            return PromoStatus.USED_UP;
        }
        return PromoStatus.ACTIVE;
    }
}
