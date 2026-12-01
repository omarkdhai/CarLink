package com.carlink.renewal.service;

import com.carlink.common.exception.ConflictException;
import com.carlink.order.model.Order;
import com.carlink.order.model.OrderKind;
import com.carlink.order.model.OrderStatus;
import com.carlink.renewal.model.StickerRenewal;
import com.carlink.renewal.repository.StickerRenewalRepository;
import com.carlink.sticker.model.PlanYear;
import com.carlink.sticker.model.Sticker;
import com.carlink.sticker.repository.StickerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The only place a renewal changes a sticker's end date. A renewal counts when
 * its order becomes DELIVERED (cash on delivery: that is when it is paid), and
 * is undone if the order leaves DELIVERED. Each row remembers the dates, so
 * repeating a status change never adds a second year.
 */
@Service
@RequiredArgsConstructor
public class RenewalLedger {

    private final StickerRenewalRepository renewalRepository;
    private final StickerRepository stickerRepository;
    private final PlanPolicy planPolicy;

    /** Call with the order row locked, in the transaction that changes its status. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onStatusChange(Order order, OrderStatus from, OrderStatus to) {
        if (order.getKind() != OrderKind.RENEWAL || from == to) {
            return;
        }
        if (to == OrderStatus.DELIVERED) {
            apply(order, Instant.now());
        } else if (from == OrderStatus.DELIVERED) {
            undo(order);
        }
    }

    private void apply(Order order, Instant now) {
        List<StickerRenewal> rows = renewalRepository.findByOrderId(order.getId());
        Map<UUID, Sticker> stickers = lock(rows);
        for (StickerRenewal row : rows) {
            if (row.getNewExpiresAt() != null) {
                continue; // already counted
            }
            Sticker sticker = stickers.get(row.getSticker().getId());
            row.setPreviousExpiresAt(sticker.getExpiresAt());
            row.setNewExpiresAt(PlanYear.after(planPolicy.renewalStart(sticker.getExpiresAt(), now)));
            sticker.changeExpiry(row.getNewExpiresAt());
        }
    }

    private void undo(Order order) {
        List<StickerRenewal> rows = renewalRepository.findByOrderId(order.getId());
        Map<UUID, Sticker> stickers = lock(rows);
        for (StickerRenewal row : rows) {
            if (row.getNewExpiresAt() == null) {
                continue;
            }
            Sticker sticker = stickers.get(row.getSticker().getId());
            if (!row.getNewExpiresAt().equals(sticker.getExpiresAt())) {
                throw new ConflictException("RENEWAL_SUPERSEDED",
                        "A later renewal of one of these stickers was already delivered. Undo that one first.");
            }
            sticker.changeExpiry(row.getPreviousExpiresAt());
            row.setPreviousExpiresAt(null);
            row.setNewExpiresAt(null);
        }
    }

    private Map<UUID, Sticker> lock(List<StickerRenewal> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        return stickerRepository.findAllByIdForUpdate(rows.stream().map(r -> r.getSticker().getId()).toList())
                .stream().collect(Collectors.toMap(Sticker::getId, Function.identity()));
    }
}
