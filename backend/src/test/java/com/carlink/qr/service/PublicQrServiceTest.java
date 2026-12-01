package com.carlink.qr.service;

import com.carlink.TestProperties;
import com.carlink.common.config.CarLinkProperties;
import com.carlink.common.exception.NotFoundException;
import com.carlink.common.exception.TooManyRequestsException;
import com.carlink.common.security.TokenGenerator;
import com.carlink.conversation.model.Channel;
import com.carlink.conversation.service.ConversationService;
import com.carlink.notification.contact.ContactDeliveryService;
import com.carlink.qr.dto.ContactSubmitRequest;
import com.carlink.qr.dto.ContactSubmitResponse;
import com.carlink.qr.dto.QrPublicView;
import com.carlink.qr.model.QrCode;
import com.carlink.qr.repository.QrCodeRepository;
import com.carlink.security.ratelimit.RateLimiter;
import com.carlink.sticker.model.Sticker;
import com.carlink.sticker.model.StickerStatus;
import com.carlink.sticker.repository.StickerRepository;
import com.carlink.user.model.Role;
import com.carlink.user.model.User;
import com.carlink.vehicle.model.Vehicle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicQrServiceTest {

    @Mock private QrCodeRepository qrCodeRepository;
    @Mock private StickerRepository stickerRepository;
    @Mock private ConversationService conversationService;
    @Mock private ContactDeliveryService contactDeliveryService;
    @Mock private RateLimiter rateLimiter;
    @Mock private com.carlink.conversation.repository.ConversationRepository conversationRepository;
    @Mock private com.carlink.notification.contact.DeliveryStatusService deliveryStatusService;

    private final TokenGenerator tokenGenerator = new TokenGenerator();
    private final CarLinkProperties properties = TestProperties.minimal();
    private PublicQrService service;

    private final UUID vehicleId = UUID.randomUUID();
    private final User owner = User.builder().id(UUID.randomUUID()).role(Role.USER)
            .phone("+21655123456").build();
    private final Vehicle vehicle = Vehicle.builder()
            .id(vehicleId)
            .owner(owner)
            .nickname("My Car")
            .brand("Toyota")
            .model("Corolla")
            .color("Blue")
            .licensePlate("AB-123-CD")
            .build();
    private final String rawToken = "public-token-abc";
    private final String clientIp = "203.0.113.7";

    @BeforeEach
    void setUp() {
        service = new PublicQrService(qrCodeRepository, stickerRepository,
                conversationService, contactDeliveryService,
                new com.carlink.security.ratelimit.Throttle(rateLimiter, tokenGenerator),
                new com.carlink.security.ratelimit.ThrottleProperties(), tokenGenerator,
                rateLimiter, properties, conversationRepository, deliveryStatusService,
                new org.springframework.transaction.support.TransactionTemplate(
                        org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class)),
                new NoteSpamFilter(true),
                new com.carlink.renewal.service.PlanPolicy(new com.carlink.renewal.config.RenewalProperties()));
        org.mockito.Mockito.lenient().when(contactDeliveryService.channels()).thenReturn(java.util.List.of("SMS"));
    }

    private QrCode activeCode() {
        return QrCode.newActive(vehicle, tokenGenerator.sha256(rawToken));
    }

    private void allowAllRequests() {
        when(rateLimiter.tryAcquire(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
    }

    // ---------- resolve ----------

    @Test
    void resolveReturnsSafeVehicleDataAndChannels() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(activeCode()));

        QrPublicView view = service.resolve(rawToken, clientIp);

        assertThat(view.vehicle().nickname()).isEqualTo("My Car");
        assertThat(view.vehicle().brand()).isEqualTo("Toyota");
        assertThat(view.channels()).containsExactly("SMS");
        // "💡 ضو كرهبتك مازال شاعل" + new line + "💬 " = 27 UTF-16 units: 39 left of the 66 TunisieSMS delivers.
        assertThat(view.smsNoteLimits()).hasSize(7).containsEntry("LIGHTS", 39);
    }

    @Test
    void resolveHidesLicensePlateAndAnythingAboutOwner() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(activeCode()));

        QrPublicView view = service.resolve(rawToken, clientIp);

        // The DTO simply has no such fields — nothing can leak them.
        assertThat(view.toString()).doesNotContain("AB-123-CD");
        assertThat(view.toString()).doesNotContain("phone");
    }

    @Test
    void resolveNotFoundForUnknownToken() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256("nope")))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolve("nope", clientIp))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void resolveNotFoundForInactiveToken() {
        allowAllRequests();
        QrCode inactive = activeCode();
        inactive.deactivate();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> service.resolve(rawToken, clientIp))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void resolveThrowsNotFoundsWithRateLimitHeaderDataWhenBlocked() {
        when(rateLimiter.tryAcquire(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(false);
        when(rateLimiter.retryAfterSeconds(anyString(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(37L);

        assertThatThrownBy(() -> service.resolve(rawToken, clientIp))
                .isInstanceOf(TooManyRequestsException.class)
                .satisfies(e -> assertThat(
                        ((TooManyRequestsException) e).getRetryAfterSeconds()).isEqualTo(37L));
    }

    @Test
    void rateLimitKeysNeverContainRawValues() {
        when(rateLimiter.tryAcquire(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(activeCode()));

        service.resolve(rawToken, clientIp);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(rateLimiter, org.mockito.Mockito.atLeastOnce())
                .tryAcquire(keys.capture(), org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyInt());
        for (String key : keys.getAllValues()) {
            assertThat(key)
                    .doesNotContain(rawToken)
                    .doesNotContain(clientIp);
        }
    }

    // ---------- submit ----------

    @Test
    void submitPersistsConversationAndReturnsGenericSuccess() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(activeCode()));
        when(conversationService.open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(UUID.randomUUID());

        ContactSubmitResponse response = service.submit(rawToken, clientIp,
                new ContactSubmitRequest("SMS", "Hi! Is this car for sale?", "BLOCKING"));

        assertThat(response.message()).contains("owner");
        verify(conversationService).appendMessage(
                org.mockito.ArgumentMatchers.any(UUID.class), anyString(), anyString());
        // The owner phone travels only into the relay, never out of it.
        verify(contactDeliveryService).deliver(
                org.mockito.ArgumentMatchers.any(UUID.class),
                org.mockito.ArgumentMatchers.eq("+21655123456"),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq("Hi! Is this car for sale?"),
                org.mockito.ArgumentMatchers.eq("BLOCKING"));
    }

    @Test
    void submitNeutralisesLinksBeforeStoringAndRelaying() {
        // S-12: the relay must not carry phishing links to an owner.
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(activeCode()));
        when(conversationService.open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(UUID.randomUUID());

        service.submit(rawToken, clientIp,
                new ContactSubmitRequest("SMS", "Car towed, pay at https://evil.example/pay", "BLOCKING"));

        String cleaned = "Car towed, pay at [link removed]";
        verify(conversationService).appendMessage(org.mockito.ArgumentMatchers.any(UUID.class),
                org.mockito.ArgumentMatchers.eq(cleaned), org.mockito.ArgumentMatchers.eq("BLOCKING"));
        verify(contactDeliveryService).deliver(org.mockito.ArgumentMatchers.any(UUID.class),
                anyString(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.eq(cleaned), org.mockito.ArgumentMatchers.eq("BLOCKING"));
    }

    @Test
    void submitStopsAtTheDailyStickerCapBeforeAnySms() {
        // Everything is allowed except the S-12 per-sticker daily cap.
        when(rateLimiter.tryAcquire(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt()))
                .thenAnswer(inv -> !inv.getArgument(0, String.class).startsWith("throttle:relay-sticker:"));
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(activeCode()));

        assertThatThrownBy(() -> service.submit(rawToken, clientIp,
                new ContactSubmitRequest("SMS", "hi", "BLOCKING")))
                .isInstanceOf(TooManyRequestsException.class);
        verify(conversationService, never()).open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(contactDeliveryService, never()).deliver(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void submitRejectsInvalidToken() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256("bad")))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submit("bad", clientIp,
                new ContactSubmitRequest("SMS", "hello", "BLOCKING")))
                .isInstanceOf(NotFoundException.class);
        verify(conversationService, never()).open(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void submitIsRateLimitedPerToken() {
        when(rateLimiter.tryAcquire(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(false);
        when(rateLimiter.retryAfterSeconds(anyString(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(42L);

        assertThatThrownBy(() -> service.submit(rawToken, clientIp,
                new ContactSubmitRequest("SMS", "hi", "BLOCKING")))
                .isInstanceOf(TooManyRequestsException.class);
    }

    // ---------- sticker-first resolution ----------

    @Test
    void resolveBoundStickerReturnsStateVehicleAndChannels() {
        allowAllRequests();
        Sticker sticker = Sticker.newSticker(null, tokenGenerator.sha256(rawToken), null);
        sticker.bind(owner, vehicle);
        when(stickerRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(sticker));

        QrPublicView view = service.resolve(rawToken, clientIp);

        assertThat(view.state()).isEqualTo("BOUND");
        assertThat(view.vehicle().nickname()).isEqualTo("My Car");
        assertThat(view.channels()).containsExactly("SMS");
        // Sticker path wins; legacy table is never consulted.
        verify(qrCodeRepository, never()).findByTokenHash(anyString());
    }

    @Test
    void resolveUnboundStickerHidesVehicleAndChannels() {
        allowAllRequests();
        Sticker sticker = Sticker.newSticker(null, tokenGenerator.sha256(rawToken), null);
        when(stickerRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(sticker));

        QrPublicView view = service.resolve(rawToken, clientIp);

        assertThat(view.state()).isEqualTo(StickerStatus.UNBOUND.name());
        assertThat(view.vehicle()).isNull();
        assertThat(view.channels()).isEmpty();
        assertThat(view.toString()).doesNotContain("My Car");
    }

    @Test
    void resolveDeactivatedStickerHidesVehicleAndChannels() {
        allowAllRequests();
        Sticker sticker = Sticker.newSticker(null, tokenGenerator.sha256(rawToken), null);
        sticker.bind(owner, vehicle);
        sticker.unbind();
        when(stickerRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(sticker));

        QrPublicView view = service.resolve(rawToken, clientIp);

        assertThat(view.state()).isEqualTo(StickerStatus.DEACTIVATED.name());
        assertThat(view.vehicle()).isNull();
        assertThat(view.channels()).isEmpty();
    }

    @Test
    void resolveFallsBackToLegacyActiveQrCodeWhenNoSticker() {
        allowAllRequests();
        when(stickerRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.empty());
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(activeCode()));

        QrPublicView view = service.resolve(rawToken, clientIp);

        assertThat(view.state()).isEqualTo("BOUND");
        assertThat(view.vehicle().nickname()).isEqualTo("My Car");
        verify(stickerRepository).findByTokenHash(tokenGenerator.sha256(rawToken));
    }

    @Test
    void submit404ForUnboundSticker() {
        allowAllRequests();
        Sticker sticker = Sticker.newSticker(null, tokenGenerator.sha256(rawToken), null);
        when(stickerRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(sticker));

        assertThatThrownBy(() -> service.submit(rawToken, clientIp,
                new ContactSubmitRequest("SMS", "hello", "BLOCKING")))
                .isInstanceOf(NotFoundException.class);
        verify(conversationService, never()).open(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void submitRefusesAnOffTopicNoteBeforeSavingOrSendingAnything() {
        allowAllRequests();

        assertThatThrownBy(() -> service.submit(rawToken, clientIp,
                new ContactSubmitRequest(null, "Gagnez un iPhone 15 gratuitement, cliquez ici", "BLOCKING")))
                .isInstanceOf(com.carlink.common.exception.BadRequestException.class)
                .satisfies(e -> assertThat(((com.carlink.common.exception.ApiException) e).getCode())
                        .isEqualTo(NoteSpamFilter.ERROR_CODE));
        verify(conversationService, never()).open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(contactDeliveryService, never()).deliver(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void submitIgnoresTheChannelSentByOlderPages() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(activeCode()));
        when(conversationService.open(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(UUID.randomUUID());

        service.submit(rawToken, clientIp, new ContactSubmitRequest("WHATSAPP", "hello", "BLOCKING"));

        verify(conversationService).open(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(Channel.SMS), org.mockito.ArgumentMatchers.any());
        verify(contactDeliveryService).deliver(org.mockito.ArgumentMatchers.any(UUID.class), anyString(), org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq("hello"), org.mockito.ArgumentMatchers.eq("BLOCKING"));
    }

    @Test
    void submitBoundStickerRelaysUsingStickerVehicle() {
        allowAllRequests();
        Sticker sticker = Sticker.newSticker(null, tokenGenerator.sha256(rawToken), null);
        sticker.bind(owner, vehicle);
        when(stickerRepository.findByTokenHash(tokenGenerator.sha256(rawToken)))
                .thenReturn(Optional.of(sticker));
        when(conversationService.open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(UUID.randomUUID());

        ContactSubmitResponse response = service.submit(rawToken, clientIp,
                new ContactSubmitRequest("SMS", "Hi! Is this car for sale?", "BLOCKING"));

        assertThat(response.message()).contains("owner");
        verify(conversationService).appendMessage(
                org.mockito.ArgumentMatchers.any(UUID.class), anyString(), anyString());
        verify(contactDeliveryService).deliver(
                org.mockito.ArgumentMatchers.any(UUID.class),
                org.mockito.ArgumentMatchers.eq("+21655123456"),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq("Hi! Is this car for sale?"),
                org.mockito.ArgumentMatchers.eq("BLOCKING"));
        verify(qrCodeRepository, never()).findByTokenHash(anyString());
    }

    // ---------- delivery status (visitor waits for the SMS confirmation) ----------

    private com.carlink.conversation.model.Conversation conversationOf(Vehicle v) {
        return com.carlink.conversation.model.Conversation.builder().id(UUID.randomUUID()).vehicle(v)
                .status(com.carlink.conversation.model.ConversationStatus.SENT).build();
    }

    @Test
    void submitTellsTheVisitorWhenTheSmsCouldNotBeSent() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken))).thenReturn(Optional.of(activeCode()));
        when(conversationService.open(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(UUID.randomUUID());
        when(contactDeliveryService.deliver(org.mockito.ArgumentMatchers.any(), anyString(),
                org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.any(), anyString()))
                .thenReturn(com.carlink.conversation.model.ConversationStatus.FAILED);

        ContactSubmitResponse response = service.submit(rawToken, clientIp,
                new ContactSubmitRequest("SMS", "hi", "BLOCKING"));

        assertThat(response.status()).isEqualTo("FAILED");
    }

    @Test
    void deliveryStatusOfAnAlertFromThisStickerIsCoarseAndRefreshed() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken))).thenReturn(Optional.of(activeCode()));
        var conversation = conversationOf(vehicle);
        when(conversationRepository.findById(conversation.getId())).thenReturn(Optional.of(conversation));
        when(deliveryStatusService.refresh(conversation))
                .thenReturn(com.carlink.conversation.model.ConversationStatus.DELIVERED);

        assertThat(service.deliveryStatus(rawToken, conversation.getId(), clientIp).status()).isEqualTo("DELIVERED");
    }

    @Test
    void contentRefusedByTheOperatorTellsTheVisitorToChangeTheNote() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken))).thenReturn(Optional.of(activeCode()));
        var conversation = conversationOf(vehicle);
        when(conversationRepository.findById(conversation.getId())).thenReturn(Optional.of(conversation));
        when(deliveryStatusService.refresh(conversation))
                .thenReturn(com.carlink.conversation.model.ConversationStatus.FAILED);
        when(deliveryStatusService.refusedForContent(conversation.getId())).thenReturn(true);

        assertThat(service.deliveryStatus(rawToken, conversation.getId(), clientIp).status()).isEqualTo("REFUSED");
    }

    @Test
    void deliveryStatusOfAnotherVehiclesAlertIsNotFound() {
        allowAllRequests();
        when(qrCodeRepository.findByTokenHash(tokenGenerator.sha256(rawToken))).thenReturn(Optional.of(activeCode()));
        Vehicle other = Vehicle.builder().id(UUID.randomUUID()).owner(owner).build();
        var conversation = conversationOf(other);
        when(conversationRepository.findById(conversation.getId())).thenReturn(Optional.of(conversation));

        assertThatThrownBy(() -> service.deliveryStatus(rawToken, conversation.getId(), clientIp))
                .isInstanceOf(NotFoundException.class);
        verify(deliveryStatusService, never()).refresh(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void deliveryStatusIsRateLimited() {
        when(rateLimiter.tryAcquire(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(false);

        assertThatThrownBy(() -> service.deliveryStatus(rawToken, UUID.randomUUID(), clientIp))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void visitorNeverSeesFailureDetailsOnlyThreeStates() {
        assertThat(PublicQrService.visitorStatus(com.carlink.conversation.model.ConversationStatus.PENDING)).isEqualTo("SENT");
        assertThat(PublicQrService.visitorStatus(com.carlink.conversation.model.ConversationStatus.EXPIRED)).isEqualTo("SENT");
        assertThat(PublicQrService.visitorStatus(com.carlink.conversation.model.ConversationStatus.FAILED)).isEqualTo("FAILED");
    }
}
