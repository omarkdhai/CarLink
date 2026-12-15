package com.carlink.promo.service;

import com.carlink.admin.dto.AdminActor;
import com.carlink.admin.service.AuditLogService;
import com.carlink.common.exception.ApiException;
import com.carlink.common.exception.BadRequestException;
import com.carlink.common.exception.ConflictException;
import com.carlink.order.dto.OrderItemRequest;
import com.carlink.order.model.StickerPackage;
import com.carlink.promo.dto.AdminPromoCodeView;
import com.carlink.promo.dto.PromoCheckResponse;
import com.carlink.promo.dto.PromoCodeCreateRequest;
import com.carlink.promo.model.PromoCode;
import com.carlink.promo.repository.PromoCodeRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PromoCodeServiceTest {

    private final PromoCodeRepository repository = mock(PromoCodeRepository.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final PromoCodeService service = new PromoCodeService(repository, audit);
    private final AdminActor admin = new AdminActor(UUID.randomUUID(), "203.0.113.1", "test");

    private static List<OrderItemRequest> items(StickerPackage pkg, int qty) {
        return List.of(new OrderItemRequest(pkg, qty));
    }

    private PromoCode stored(String code, int percent, Instant from, Instant until, Integer max, int used, boolean active) {
        PromoCode p = PromoCode.builder().id(UUID.randomUUID()).code(code).percentOff(percent)
                .validFrom(from).validUntil(until).maxUses(max).usedCount(used).active(active)
                .createdAt(Instant.now()).build();
        when(repository.findByCode(code)).thenReturn(Optional.of(p));
        return p;
    }

    private PromoCode valid(String code, int percent) {
        Instant now = Instant.now();
        return stored(code, percent, now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(1)), null, 0, true);
    }

    private static String errorCode(Throwable t) {
        return ((ApiException) t).getCode();
    }

    // ————————— the price —————————

    @Test
    void twentyPercentOffASingleStickerKeepsDeliveryFull() {
        valid("WELCOME20", 20);

        PromoCheckResponse r = service.check(" welcome20 ", items(StickerPackage.SINGLE, 1));

        assertThat(r.code()).isEqualTo("WELCOME20");
        assertThat(r.subtotal()).isEqualByComparingTo("29.00");
        assertThat(r.discount()).isEqualByComparingTo("5.80");
        assertThat(r.deliveryFee()).isEqualByComparingTo("7.00");
        assertThat(r.total()).isEqualByComparingTo("30.20");
    }

    @Test
    void discountsThePackOfTwoAndEveryPackOrdered() {
        valid("PACK20", 20);

        assertThat(service.check("PACK20", items(StickerPackage.DOUBLE, 1)).total()).isEqualByComparingTo("46.20");
        PromoCheckResponse two = service.check("PACK20", items(StickerPackage.DOUBLE, 2));
        assertThat(two.discount()).isEqualByComparingTo("19.60");
        assertThat(two.total()).isEqualByComparingTo("85.40");
    }

    @Test
    void roundsTheDiscountToTheCent() {
        valid("ODD", 15);

        assertThat(service.check("ODD", items(StickerPackage.SINGLE, 1)).discount())
                .isEqualByComparingTo("4.35");
    }

    @Test
    void doesNotApplyToTheBusinessPack() {
        valid("BIZ", 20);

        assertThatThrownBy(() -> service.check("BIZ", items(StickerPackage.BUSINESS, 1)))
                .satisfies(t -> assertThat(errorCode(t)).isEqualTo("PROMO_NOT_APPLICABLE"));
    }

    // ————————— why a code is refused —————————

    @Test
    void reportsEachReasonACodeCannotBeUsed() {
        Instant now = Instant.now();
        Instant past = now.minus(Duration.ofDays(5));
        Instant future = now.plus(Duration.ofDays(5));
        stored("SOON", 10, future, future.plus(Duration.ofDays(1)), null, 0, true);
        stored("OLD", 10, past, now.minus(Duration.ofDays(1)), null, 0, true);
        stored("FULL", 10, past, future, 3, 3, true);
        stored("OFF", 10, past, future, null, 0, false);

        assertThat(reason("NOPE")).isEqualTo("PROMO_NOT_FOUND");
        assertThat(reason("SOON")).isEqualTo("PROMO_NOT_STARTED");
        assertThat(reason("OLD")).isEqualTo("PROMO_EXPIRED");
        assertThat(reason("FULL")).isEqualTo("PROMO_USED_UP");
        assertThat(reason("OFF")).isEqualTo("PROMO_DISABLED");
        assertThat(reason("   ")).isEqualTo("PROMO_NOT_FOUND");
    }

    private String reason(String code) {
        try {
            service.check(code, items(StickerPackage.SINGLE, 1));
            return "ACCEPTED";
        } catch (BadRequestException e) {
            return e.getCode();
        }
    }

    // ————————— checkout —————————

    @Test
    void redeemCountsOneUseAndReturnsTheDiscount() {
        PromoCode p = valid("WELCOME20", 20);
        when(repository.redeem(eq(p.getId()), any())).thenReturn(1);

        PromoCodeService.Applied applied = service.redeem("welcome20", items(StickerPackage.SINGLE, 1));

        assertThat(applied.promoCodeId()).isEqualTo(p.getId());
        assertThat(applied.code()).isEqualTo("WELCOME20");
        assertThat(applied.discount()).isEqualByComparingTo("5.80");
        verify(repository).redeem(eq(p.getId()), any());
    }

    @Test
    void losingTheRaceForTheLastUseRefusesTheOrder() {
        PromoCode p = stored("LAST", 20, Instant.now().minus(Duration.ofDays(1)),
                Instant.now().plus(Duration.ofDays(1)), 5, 4, true);
        when(repository.redeem(eq(p.getId()), any())).thenReturn(0);

        assertThatThrownBy(() -> service.redeem("LAST", items(StickerPackage.SINGLE, 1)))
                .satisfies(t -> assertThat(errorCode(t)).isEqualTo("PROMO_USED_UP"));
    }

    // ————————— admin —————————

    @Test
    void createsTheAdminsCodeForWholeDaysAndAuditsIt() {
        when(repository.existsByCode("RAMADAN20")).thenReturn(false);
        when(repository.save(any(PromoCode.class))).thenAnswer(inv -> {
            PromoCode p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });
        LocalDate today = LocalDate.now(PromoCodeService.ZONE);

        AdminPromoCodeView view = service.create(
                new PromoCodeCreateRequest(" ramadan20 ", 20, today, today.plusDays(9), 100), admin);

        ArgumentCaptor<PromoCode> saved = ArgumentCaptor.forClass(PromoCode.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getCode()).isEqualTo("RAMADAN20");
        assertThat(saved.getValue().getValidFrom()).isEqualTo(today.atStartOfDay(PromoCodeService.ZONE).toInstant());
        assertThat(saved.getValue().getValidUntil())
                .isEqualTo(today.plusDays(10).atStartOfDay(PromoCodeService.ZONE).toInstant());
        assertThat(view.validFrom()).isEqualTo(today);
        assertThat(view.validUntil()).isEqualTo(today.plusDays(9));
        assertThat(view.status()).isEqualTo("ACTIVE");
        assertThat(view.maxUses()).isEqualTo(100);
        verify(audit).record(eq("PROMO_CREATE"), eq("PROMO_CODE"), any(), eq(admin.adminId()),
                anyString(), anyString(), anyMap());
    }

    @Test
    void generatesACodeWhenTheAdminLeavesItBlank() {
        when(repository.existsByCode(anyString())).thenReturn(false);
        when(repository.save(any(PromoCode.class))).thenAnswer(inv -> inv.getArgument(0));
        LocalDate today = LocalDate.now(PromoCodeService.ZONE);

        AdminPromoCodeView view = service.create(new PromoCodeCreateRequest("", 10, today, today, null), admin);

        assertThat(view.code()).matches("[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{8}");
        assertThat(view.maxUses()).isNull();
    }

    @Test
    void refusesBadDatesBadCodesAndDuplicates() {
        LocalDate today = LocalDate.now(PromoCodeService.ZONE);
        when(repository.existsByCode("TAKEN")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new PromoCodeCreateRequest("A1B", 10, today, today.minusDays(1), null), admin))
                .satisfies(t -> assertThat(errorCode(t)).isEqualTo("PROMO_DATES"));
        assertThatThrownBy(() -> service.create(
                new PromoCodeCreateRequest("A1B", 10, today.minusDays(9), today.minusDays(1), null), admin))
                .satisfies(t -> assertThat(errorCode(t)).isEqualTo("PROMO_DATES"));
        assertThatThrownBy(() -> service.create(new PromoCodeCreateRequest("bad code!", 10, today, today, null), admin))
                .satisfies(t -> assertThat(errorCode(t)).isEqualTo("PROMO_CODE_FORMAT"));
        assertThatThrownBy(() -> service.create(new PromoCodeCreateRequest("taken", 10, today, today, null), admin))
                .isInstanceOf(ConflictException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void disablingAuditsOnceAndTheCodeStopsWorking() {
        PromoCode p = valid("STOPME", 10);
        when(repository.findById(p.getId())).thenReturn(Optional.of(p));

        AdminPromoCodeView view = service.setActive(p.getId(), false, admin);
        service.setActive(p.getId(), false, admin);

        assertThat(view.status()).isEqualTo("DISABLED");
        verify(audit).record(eq("PROMO_DISABLE"), eq("PROMO_CODE"), eq(p.getId()), any(), any(), any(), anyMap());
        assertThat(reason("STOPME")).isEqualTo("PROMO_DISABLED");
    }

    @Test
    void discountMathHelperMatchesTheExample() {
        assertThat(com.carlink.order.service.OrderPricing.discount(new BigDecimal("49.00"), 20))
                .isEqualByComparingTo("9.80");
    }
}
