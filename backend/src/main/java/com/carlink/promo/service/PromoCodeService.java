package com.carlink.promo.service;

import com.carlink.admin.dto.AdminActor;
import com.carlink.admin.service.AuditLogService;
import com.carlink.common.exception.BadRequestException;
import com.carlink.common.exception.ConflictException;
import com.carlink.common.exception.NotFoundException;
import com.carlink.order.dto.OrderItemRequest;
import com.carlink.order.service.OrderPricing;
import com.carlink.promo.dto.AdminPromoCodeView;
import com.carlink.promo.dto.PromoCheckResponse;
import com.carlink.promo.dto.PromoCodeCreateRequest;
import com.carlink.promo.model.PromoCode;
import com.carlink.promo.model.PromoStatus;
import com.carlink.promo.repository.PromoCodeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Promo codes: the admin creates and disables them; the order page checks one
 * against a basket; checkout redeems it. Redeeming counts the use in the same
 * transaction as the order, so a rolled-back order gives the use back.
 */
@Service
@RequiredArgsConstructor
public class PromoCodeService {

    /** Dates the admin picks are days in Tunisia. */
    public static final ZoneId ZONE = ZoneId.of("Africa/Tunis");

    private static final Pattern CODE = Pattern.compile("^[A-Z0-9][A-Z0-9-]{2,31}$");
    /** No 0/O or 1/I, so a code read aloud or from a poster is typed right. */
    private static final char[] ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int GENERATED_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PromoCodeRepository repository;
    private final AuditLogService auditLogService;

    /** The discount a valid code gives an order, ready to store on it. */
    public record Applied(UUID promoCodeId, String code, int percentOff, BigDecimal discount) {
    }

    /** Upper case, trimmed; null stays null. */
    public static String normalize(String code) {
        return code == null ? null : code.trim().toUpperCase(Locale.ROOT);
    }

    // ————————— admin —————————

    @Transactional
    public AdminPromoCodeView create(PromoCodeCreateRequest request, AdminActor actor) {
        if (request.validUntil().isBefore(request.validFrom())) {
            throw new BadRequestException("PROMO_DATES", "The end date must be on or after the start date.");
        }
        if (request.validUntil().isBefore(LocalDate.now(ZONE))) {
            throw new BadRequestException("PROMO_DATES", "The end date is already in the past.");
        }
        String code = normalize(request.code());
        if (code == null || code.isEmpty()) {
            code = generateUniqueCode();
        } else if (!CODE.matcher(code).matches()) {
            throw new BadRequestException("PROMO_CODE_FORMAT",
                    "Use 3 to 32 letters, digits or '-', starting with a letter or digit.");
        } else if (repository.existsByCode(code)) {
            throw new ConflictException("PROMO_CODE_TAKEN", "This code already exists.");
        }

        PromoCode saved = repository.save(PromoCode.builder()
                .code(code)
                .percentOff(request.percentOff())
                .validFrom(startOf(request.validFrom()))
                .validUntil(startOf(request.validUntil().plusDays(1)))
                .maxUses(request.maxUses())
                .usedCount(0)
                .active(true)
                .createdBy(actor.adminId())
                .createdAt(Instant.now())
                .build());

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("code", saved.getCode());
        details.put("percentOff", saved.getPercentOff());
        details.put("validFrom", request.validFrom().toString());
        details.put("validUntil", request.validUntil().toString());
        details.put("maxUses", saved.getMaxUses());
        auditLogService.record("PROMO_CREATE", "PROMO_CODE", saved.getId(),
                actor.adminId(), actor.ipAddress(), actor.userAgent(), details);
        return view(saved, Instant.now());
    }

    @Transactional(readOnly = true)
    public Page<AdminPromoCodeView> list(Pageable pageable) {
        Instant now = Instant.now();
        return repository.findAll(pageable).map(p -> view(p, now));
    }

    @Transactional
    public AdminPromoCodeView setActive(UUID id, boolean active, AdminActor actor) {
        PromoCode promo = repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Promo code not found"));
        if (promo.isActive() != active) {
            promo.setActive(active);
            auditLogService.record(active ? "PROMO_ENABLE" : "PROMO_DISABLE", "PROMO_CODE", id,
                    actor.adminId(), actor.ipAddress(), actor.userAgent(), Map.of("code", promo.getCode()));
        }
        return view(promo, Instant.now());
    }

    // ————————— customers —————————

    /** The basket's price with this code, or a 400 with the reason it does not apply. */
    @Transactional(readOnly = true)
    public PromoCheckResponse check(String rawCode, List<OrderItemRequest> items) {
        PromoCode promo = usable(rawCode, Instant.now());
        BigDecimal discount = discountFor(promo, items);
        return new PromoCheckResponse(promo.getCode(), promo.getPercentOff(),
                OrderPricing.subtotal(items).setScale(2), discount,
                OrderPricing.DELIVERY_FEE, OrderPricing.total(items, discount));
    }

    /**
     * Applies the code to a new order and counts the use. Must run inside the
     * order's transaction. Fails with the reason if the code cannot be used,
     * including when the last allowed use was just taken by another order.
     */
    @Transactional
    public Applied redeem(String rawCode, List<OrderItemRequest> items) {
        Instant now = Instant.now();
        PromoCode promo = usable(rawCode, now);
        BigDecimal discount = discountFor(promo, items);
        if (repository.redeem(promo.getId(), now) != 1) {
            throw rejected(PromoStatus.USED_UP);
        }
        return new Applied(promo.getId(), promo.getCode(), promo.getPercentOff(), discount);
    }

    // ————————— helpers —————————

    private PromoCode usable(String rawCode, Instant now) {
        String code = normalize(rawCode);
        Optional<PromoCode> found = code == null || code.isEmpty() ? Optional.empty() : repository.findByCode(code);
        if (found.isEmpty()) {
            throw rejected(PromoStatus.NOT_FOUND);
        }
        PromoStatus status = found.get().statusAt(now);
        if (status != PromoStatus.ACTIVE) {
            throw rejected(status);
        }
        return found.get();
    }

    private static BigDecimal discountFor(PromoCode promo, List<OrderItemRequest> items) {
        BigDecimal eligible = OrderPricing.promoEligible(items);
        if (eligible.signum() == 0) {
            throw new BadRequestException("PROMO_NOT_APPLICABLE",
                    "This code applies to the single sticker and the pack of 2 only.");
        }
        return OrderPricing.discount(eligible, promo.getPercentOff());
    }

    /** One error code per reason, e.g. PROMO_EXPIRED, for the order page to translate. */
    private static BadRequestException rejected(PromoStatus status) {
        String message = switch (status) {
            case NOT_FOUND -> "This promo code does not exist.";
            case NOT_STARTED -> "This promo code is not valid yet.";
            case EXPIRED -> "This promo code has expired.";
            case USED_UP -> "This promo code has been used the maximum number of times.";
            case DISABLED -> "This promo code is no longer available.";
            case ACTIVE -> "This promo code cannot be used.";
        };
        return new BadRequestException("PROMO_" + status.name(), message);
    }

    private static Instant startOf(LocalDate day) {
        return day.atStartOfDay(ZONE).toInstant();
    }

    private static AdminPromoCodeView view(PromoCode p, Instant now) {
        return new AdminPromoCodeView(p.getId(), p.getCode(), p.getPercentOff(),
                LocalDate.ofInstant(p.getValidFrom(), ZONE),
                LocalDate.ofInstant(p.getValidUntil(), ZONE).minusDays(1),
                p.getMaxUses(), p.getUsedCount(), p.isActive(), p.statusAt(now).name(), p.getCreatedAt());
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder(GENERATED_LENGTH);
            for (int i = 0; i < GENERATED_LENGTH; i++) {
                sb.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
            }
            String code = sb.toString();
            if (!repository.existsByCode(code)) {
                return code;
            }
        }
        throw new ConflictException("PROMO_CODE_TAKEN", "Could not generate a free code, try again.");
    }
}
