package com.carlink.renewal.service;

import com.carlink.common.exception.BadRequestException;
import com.carlink.common.exception.ConflictException;
import com.carlink.common.exception.NotFoundException;
import com.carlink.order.dto.OrderResponse;
import com.carlink.order.service.OrderService;
import com.carlink.renewal.dto.RenewalRequest;
import com.carlink.renewal.model.StickerRenewal;
import com.carlink.renewal.repository.StickerRenewalRepository;
import com.carlink.sticker.model.Sticker;
import com.carlink.sticker.model.StickerStatus;
import com.carlink.sticker.repository.StickerRepository;
import com.carlink.user.model.User;
import com.carlink.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Places renewal orders. {@link RenewalLedger} adds the year once they are delivered. */
@Service
@RequiredArgsConstructor
public class RenewalService {

    private final StickerRepository stickerRepository;
    private final StickerRenewalRepository renewalRepository;
    private final OrderService orderService;
    private final UserService userService;
    private final PlanPolicy planPolicy;

    @Transactional
    public OrderResponse create(UUID userId, RenewalRequest request) {
        User user = userService.getUser(userId);
        Set<UUID> ids = new LinkedHashSet<>(request.stickerIds());
        // Locked, so two requests cannot both renew the same sticker.
        List<Sticker> stickers = stickerRepository.findAllByIdForUpdate(ids);
        // Someone else's sticker reads like a missing one.
        boolean allMine = stickers.size() == ids.size() && stickers.stream().allMatch(s ->
                s.getStatus() == StickerStatus.BOUND
                        && s.getOwner() != null && s.getOwner().getId().equals(userId));
        if (!allMine) {
            throw new NotFoundException("Sticker not found");
        }
        if (!renewalRepository.findPendingStickerIds(ids).isEmpty()) {
            throw new ConflictException("RENEWAL_PENDING",
                    "A renewal of one of these stickers is already on its way.");
        }
        Instant now = Instant.now();
        if (!stickers.stream().allMatch(s -> planPolicy.stateOf(s.getExpiresAt(), now).renewable())) {
            throw new BadRequestException("RENEWAL_TOO_EARLY",
                    "One of these stickers cannot be renewed yet.");
        }

        OrderService.PlacedOrder placed =
                orderService.placeRenewal(user, request, RenewalPricing.lines(stickers.size()));
        renewalRepository.saveAll(stickers.stream()
                .map(s -> new StickerRenewal(placed.order(), s))
                .toList());
        return placed.response();
    }
}
