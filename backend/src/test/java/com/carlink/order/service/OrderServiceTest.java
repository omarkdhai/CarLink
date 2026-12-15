package com.carlink.order.service;

import com.carlink.TestProperties;
import com.carlink.common.config.CarLinkProperties;
import com.carlink.common.exception.BadRequestException;
import com.carlink.common.exception.NotFoundException;
import com.carlink.common.security.TokenGenerator;
import com.carlink.notification.email.EmailSender;
import com.carlink.order.dto.OrderCreateRequest;
import com.carlink.order.dto.OrderItemRequest;
import com.carlink.order.dto.OrderResponse;
import com.carlink.order.dto.OrderSummaryResponse;
import com.carlink.order.email.OrderConfirmationEmailComposer;
import com.carlink.order.model.Governorate;
import com.carlink.order.model.Order;
import com.carlink.order.model.OrderItem;
import com.carlink.order.model.OrderStatus;
import com.carlink.order.model.StickerPackage;
import com.carlink.order.repository.OrderItemRepository;
import com.carlink.order.repository.OrderRepository;
import com.carlink.qr.service.QrImageGenerator;
import com.carlink.sticker.model.Sticker;
import com.carlink.sticker.repository.StickerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private StickerRepository stickerRepository;
    @Mock private QrImageGenerator imageGenerator;
    @Mock private EmailSender emailSender;
    @Mock private com.carlink.user.repository.UserRepository userRepository;
    @Mock private com.carlink.admin.service.AuditLogService auditLogService;

    private final com.carlink.privacy.PhoneCipher cipher = new com.carlink.privacy.PhoneCipher(
            "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f");

    private final TokenGenerator tokenGenerator = new TokenGenerator();
    private final CarLinkProperties properties = TestProperties.minimal();
    private final OrderConfirmationEmailComposer confirmationEmailComposer =
            new OrderConfirmationEmailComposer();
    private final com.carlink.promo.service.PromoCodeService promoCodeService =
            org.mockito.Mockito.mock(com.carlink.promo.service.PromoCodeService.class);
    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(orderRepository, orderItemRepository,
                stickerRepository, tokenGenerator, imageGenerator, properties,
                emailSender, confirmationEmailComposer, userRepository, cipher, auditLogService,
                org.mockito.Mockito.mock(com.carlink.renewal.repository.StickerRenewalRepository.class),
                org.mockito.Mockito.mock(com.carlink.renewal.service.RenewalLedger.class),
                promoCodeService);
    }

    private OrderCreateRequest orderRequest(List<OrderItemRequest> items) {
        return new OrderCreateRequest(
                items,
                "Aymen Ben Ali",
                "+21655123456",
                "buyer@example.com",
                Governorate.TUNIS,
                "12 Rue de Carthage",
                "Ring the bell");
    }

    private void stubPersistSucceeds() {
        when(orderRepository.existsByReference(anyString())).thenReturn(false);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderItemRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stickerRepository.save(any(Sticker.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ---------- create ----------

    @Test
    void aPromoCodeTakesItsPercentOffTheStickerPriceNotTheDelivery() {
        stubPersistSucceeds();
        java.util.UUID promoId = java.util.UUID.randomUUID();
        when(promoCodeService.redeem(eq("WELCOME20"), any()))
                .thenReturn(new com.carlink.promo.service.PromoCodeService.Applied(
                        promoId, "WELCOME20", 20, new java.math.BigDecimal("5.80")));
        OrderCreateRequest request = new OrderCreateRequest(
                List.of(new OrderItemRequest(StickerPackage.SINGLE, 1)), "Aymen Ben Ali", "+21655123456",
                "buyer@example.com", Governorate.TUNIS, "12 Rue de Carthage", null, null, " welcome20 ");

        OrderResponse response = orderService.create(request);

        // 29.00 - 5.80 + 7.00 delivery.
        assertThat(response.totalAmount()).isEqualByComparingTo("30.20");
        assertThat(response.promoCode()).isEqualTo("WELCOME20");
        assertThat(response.discountAmount()).isEqualByComparingTo("5.80");
        ArgumentCaptor<Order> order = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(order.capture());
        assertThat(order.getValue().getPromoCodeId()).isEqualTo(promoId);
        // The email shows the discount and keeps delivery at 7.00.
        verify(emailSender).sendHtml(eq("buyer@example.com"), anyString(),
                contains("-5.80 TND"), contains("Delivery: 7.00 TND"));
    }

    @Test
    void anOrderWithoutACodeNeverTouchesPromoCodes() {
        stubPersistSucceeds();

        OrderResponse response = orderService.create(orderRequest(List.of(new OrderItemRequest(StickerPackage.SINGLE, 1))));

        assertThat(response.totalAmount()).isEqualByComparingTo("36.00");
        assertThat(response.discountAmount()).isEqualByComparingTo("0");
        org.mockito.Mockito.verifyNoInteractions(promoCodeService);
    }

    @Test
    void createUsesServerSidePricesAndMintsExactNumberOfStickers() {
        stubPersistSucceeds();
        // DOUBLE packs ×2 = 4 physical stickers, 49.00 × 2 + 7.00 delivery = 105.00 TND.
        OrderCreateRequest request = orderRequest(
                List.of(new OrderItemRequest(StickerPackage.DOUBLE, 2)));

        OrderResponse response = orderService.create(request);

        assertThat(response.reference()).startsWith("CL-");
        assertThat(response.totalAmount()).isEqualByComparingTo("105.00");
        assertThat(response.currency()).isEqualTo("TND");
        assertThat(response.status()).isEqualTo("PLACED");
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).unitPrice()).isEqualByComparingTo("49.00");
        // The buyer gets no token, QR or activation code.
        assertThat(response.toString()).doesNotContain("rawToken", "activationCode", "/c/");

        // Hashes for lookup; raw values only AES-GCM encrypted, matching the hashes.
        ArgumentCaptor<Sticker> saved = ArgumentCaptor.forClass(Sticker.class);
        verify(stickerRepository, times(4)).save(saved.capture());
        saved.getAllValues().forEach(sticker -> {
            assertThat(sticker.getTokenHash()).matches("[0-9a-f]{64}");
            assertThat(sticker.getTokenEnc()).startsWith("v1:");
            assertThat(sticker.getActivationCodeEnc()).startsWith("v1:");
            assertThat(tokenGenerator.sha256(cipher.decrypt(sticker.getTokenEnc())))
                    .isEqualTo(sticker.getTokenHash());
            assertThat(tokenGenerator.sha256(tokenGenerator.normalizeActivationCode(
                    cipher.decrypt(sticker.getActivationCodeEnc())))).isEqualTo(sticker.getActivationCodeHash());
        });

        // Confirmation email is sent to the buyer with the reference and totals.
        verify(emailSender).sendHtml(eq("buyer@example.com"), contains("is confirmed"),
                contains("CL-"), contains("Aymen Ben Ali"));
        verify(emailSender).sendHtml(eq("buyer@example.com"), anyString(),
                contains("105.00 TND"), contains("Need help? Reply to this email."));
    }

    @Test
    void createStillSucceedsWhenConfirmationEmailFails() {
        stubPersistSucceeds();
        doThrow(new RuntimeException("smtp unavailable"))
                .when(emailSender).sendHtml(anyString(), anyString(), anyString(), anyString());

        OrderResponse response = orderService.create(orderRequest(
                List.of(new OrderItemRequest(StickerPackage.SINGLE, 1))));

        assertThat(response.reference()).startsWith("CL-");
        assertThat(response.status()).isEqualTo("PLACED");
    }

    @Test
    void createRejectsOrdersAboveStickerCap() {
        OrderCreateRequest request = orderRequest(
                List.of(new OrderItemRequest(StickerPackage.BUSINESS, 6))); // 120 stickers

        assertThatThrownBy(() -> orderService.create(request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("maximum");
        verify(orderRepository, never()).save(any());
        verify(stickerRepository, never()).save(any());
    }

    @Test
    void createRetriesReferenceWhileItCollides() {
        // First generated reference collides, the retry succeeds.
        when(orderRepository.existsByReference(anyString())).thenReturn(true).thenReturn(false);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderItemRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stickerRepository.save(any(Sticker.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = orderService.create(orderRequest(
                List.of(new OrderItemRequest(StickerPackage.SINGLE, 1))));

        assertThat(response.reference()).matches("CL-[A-Z0-9]{8}");
        verify(orderRepository, times(2)).existsByReference(anyString());
    }

    @Test
    void createNormalizesEmailAndTrimsOptionalNotes() {
        stubPersistSucceeds();
        OrderCreateRequest request = new OrderCreateRequest(
                List.of(new OrderItemRequest(StickerPackage.SINGLE, 1)),
                "  Aymen Ben Ali  ",
                "+21655123456",
                "  Buyer@Example.COM ",
                Governorate.SFAX,
                "  Avenue Habib Bourguiba  ",
                "   ");

        OrderResponse response = orderService.create(request);

        // Captured order carries normalized values.
        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(orderCaptor.capture());
        assertThat(orderCaptor.getValue().getEmail()).isEqualTo("buyer@example.com");
        assertThat(orderCaptor.getValue().getDeliveryNotes()).isNull();
        assertThat(orderCaptor.getValue().getGovernorate()).isEqualTo(Governorate.SFAX);
        // No style sent (older clients): dark stickers.
        assertThat(orderCaptor.getValue().getStickerStyle()).isEqualTo(com.carlink.order.model.StickerStyle.DARK);
        assertThat(response.stickerStyle()).isEqualTo("DARK");
        assertThat(response.totalAmount()).isEqualByComparingTo("36.00");
    }

    // ---------- summary ----------

    @Test
    void summaryReturnsTokenFreePiiFreeViewAndStickerCount() {
        Order order = Order.builder()
                .id(UUID.randomUUID())
                .reference("CL-ABC12345")
                .customerName("Aymen Ben Ali")
                .mobile("+21655123456")
                .email("buyer@example.com")
                .governorate(Governorate.TUNIS)
                .deliveryAddress("12 Rue de Carthage")
                .status(OrderStatus.PLACED)
                .totalAmount(new BigDecimal("29.00"))
                .currency("TND")
                .createdAt(Instant.now())
                .build();
        OrderItem item = OrderItem.builder()
                .id(UUID.randomUUID())
                .order(order)
                .stickerPackage(StickerPackage.SINGLE)
                .quantity(1)
                .unitPrice(new BigDecimal("29.00"))
                .stickersPerPack(1)
                .subtotal(new BigDecimal("29.00"))
                .build();

        when(orderRepository.findByReference("CL-ABC12345")).thenReturn(Optional.of(order));
        when(orderItemRepository.findAllByOrderId(order.getId())).thenReturn(List.of(item));

        OrderSummaryResponse summary = orderService.summary("CL-ABC12345");

        assertThat(summary.reference()).isEqualTo("CL-ABC12345");
        assertThat(summary.stickerCount()).isEqualTo(1);
        assertThat(summary.status()).isEqualTo("PLACED");
        assertThat(summary.totalAmount()).isEqualByComparingTo("29.00");
        // No PII, no sticker tokens can leak through the summary.
        assertThat(summary.toString())
                .doesNotContain("Aymen")
                .doesNotContain("+216")
                .doesNotContain("Carthage")
                .doesNotContain("rawToken");
    }

    @Test
    void summaryUnknownReferenceIs404() {
        when(orderRepository.findByReference("NOPE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.summary("NOPE"))
                .isInstanceOf(NotFoundException.class);
    }
}