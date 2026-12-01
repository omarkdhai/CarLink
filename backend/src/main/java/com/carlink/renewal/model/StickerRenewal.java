package com.carlink.renewal.model;

import com.carlink.order.model.Order;
import com.carlink.sticker.model.Sticker;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A sticker renewed by a renewal order. {@code newExpiresAt} is set while the
 * renewal counts (the order is delivered) and null otherwise.
 */
@Entity
@Table(name = "sticker_renewals")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerRenewal {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sticker_id", nullable = false)
    private Sticker sticker;

    @Column(name = "previous_expires_at")
    private Instant previousExpiresAt;

    @Column(name = "new_expires_at")
    private Instant newExpiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public StickerRenewal(Order order, Sticker sticker) {
        this.id = UUID.randomUUID();
        this.order = order;
        this.sticker = sticker;
        this.createdAt = Instant.now();
    }
}
