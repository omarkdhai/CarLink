package com.carlink.renewal;

import com.carlink.AbstractIntegrationTest;
import com.carlink.auth.service.JwtService;
import com.carlink.notification.email.EmailSender;
import com.carlink.renewal.config.RenewalProperties;
import com.carlink.renewal.service.RenewalReminderService;
import com.carlink.sticker.model.PlanYear;
import com.carlink.sticker.model.Sticker;
import com.carlink.sticker.repository.StickerRepository;
import com.carlink.user.model.Role;
import com.carlink.user.model.User;
import com.carlink.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Yearly plans end to end: activation, expiry, renewal, delivery, undo and reminders. */
class RenewalFlowIntegrationTest extends AbstractIntegrationTest {

    private static int seq;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private StickerRepository stickerRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RenewalReminderService reminders;
    @Autowired private RenewalProperties renewalProperties;
    @MockitoBean private EmailSender emailSender;

    private User owner;
    private String ownerToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        // Reminders look at every sticker: keep other tests' stickers out of the way.
        jdbc.update("UPDATE stickers SET renewal_notice = 4");
        owner = user(Role.USER);
        ownerToken = jwtService.issueAccessToken(owner);
        adminToken = jwtService.issueAccessToken(user(Role.ADMIN));
    }

    @Test
    void theYearStartsAtActivationAndSurvivesReleaseAndReclaim() throws Exception {
        JsonNode codes = order("SINGLE");
        String code = codes.get(0).get("activationCode").asString();
        UUID id = activate(owner, ownerToken, code);

        Instant end = expiry(id);
        assertThat(end).isEqualTo(PlanYear.after(sticker(id).getBoundAt()));
        mine(id).andExpect(jsonPath("$[0].plan").value("ACTIVE"))
                .andExpect(jsonPath("$[0].renewalPending").value(false));

        Instant shorter = endsIn(id, Duration.ofDays(10));
        mockMvc.perform(auth(post("/api/v1/stickers/{id}/deactivate", id), ownerToken))
                .andExpect(status().is2xxSuccessful());
        User other = user(Role.USER);
        assertThat(activate(other, jwtService.issueAccessToken(other), code)).isEqualTo(id);
        assertThat(expiry(id)).isEqualTo(shorter);
    }

    @Test
    void alertsWorkDuringTheGracePeriodThenStopWithoutShowingTheCar() throws Exception {
        JsonNode codes = order("SINGLE");
        UUID id = activate(owner, ownerToken, codes.get(0).get("activationCode").asString());
        String token = codes.get(0).get("rawToken").asString();

        endsIn(id, Duration.ofDays(-29));
        mine(id).andExpect(jsonPath("$[0].plan").value("GRACE"));
        scan(token).andExpect(jsonPath("$.state").value("BOUND"));

        endsIn(id, Duration.ofDays(-31));
        mine(id).andExpect(jsonPath("$[0].plan").value("EXPIRED"));
        scan(token).andExpect(jsonPath("$.state").value("EXPIRED"))
                .andExpect(jsonPath("$.vehicle").doesNotExist());
        mockMvc.perform(post("/api/v1/public/qr/contact").header("X-CarLink-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "BLOCKING", "message", ""))))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM conversations c JOIN vehicles v ON v.id = c.vehicle_id
                 WHERE v.owner_id = ?""", Long.class, owner.getId())).isZero();
    }

    @Test
    void aRenewalCountsOnceWhenDeliveredAndIsUndoneExactly() throws Exception {
        JsonNode codes = order("DOUBLE");
        UUID a = activate(owner, ownerToken, codes.get(0).get("activationCode").asString());
        UUID b = activate(owner, ownerToken, codes.get(1).get("activationCode").asString());
        Instant endA = endsIn(a, Duration.ofDays(20));
        Instant endB = endsIn(b, Duration.ofDays(-5));
        long minted = stickerRepository.count();

        JsonNode placed = objectMapper.readTree(renew(ownerToken, a, b)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andReturn().getResponse().getContentAsString());
        String ref = placed.get("reference").asString();
        assertThat(placed.get("totalAmount").decimalValue()).isEqualByComparingTo("56.00"); // 49 + 7
        verify(emailSender).sendHtml(eq(owner.getEmail()), contains("renewal " + ref),
                contains("same QR code"), anyString());

        // Ordering alone adds nothing, mints nothing, and blocks a second order.
        assertThat(expiry(a)).isEqualTo(endA);
        assertThat(stickerRepository.count()).isEqualTo(minted);
        renew(ownerToken, a).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RENEWAL_PENDING"));

        // Delivered twice, in two ways: one year each, right after the current one.
        setStatus(ref, "DELIVERED").andExpect(status().isNoContent());
        setStatus(ref, "DELIVERED").andExpect(status().isNoContent());
        assertThat(expiry(a)).isEqualTo(PlanYear.after(endA));
        assertThat(expiry(b)).isEqualTo(PlanYear.after(endB));
        setStatus(ref, "PLACED").andExpect(status().isNoContent());
        assertThat(List.of(expiry(a), expiry(b))).containsExactly(endA, endB);
        setStatus(ref, "DELIVERED").andExpect(status().isNoContent());
        assertThat(expiry(a)).isEqualTo(PlanYear.after(endA));
        setStatus(ref, "CANCELLED").andExpect(status().isNoContent());
        assertThat(List.of(expiry(a), expiry(b))).containsExactly(endA, endB);

        // The unverified owner still sees the renewal, and the admin reprints the same codes.
        mockMvc.perform(auth(get("/api/v1/orders/me"), ownerToken))
                .andExpect(jsonPath("$[0].reference").value(ref))
                .andExpect(jsonPath("$[0].kind").value("RENEWAL"));
        JsonNode reprint = objectMapper.readTree(mockMvc.perform(
                        auth(get("/api/v1/admin/orders/{r}/stickers", ref), adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        List<String> urls = new ArrayList<>();
        reprint.forEach(n -> urls.add(n.get("publicUrl").asString()));
        assertThat(urls).containsExactlyInAnyOrder(
                codes.get(0).get("publicUrl").asString(), codes.get(1).get("publicUrl").asString());
    }

    @Test
    void anOlderRenewalCannotBeUndoneAfterALaterOne() throws Exception {
        UUID id = activate(owner, ownerToken, order("SINGLE").get(0).get("activationCode").asString());
        endsIn(id, Duration.ofDays(5));
        String first = deliveredRenewal(id);
        // Two renewals in a row are possible only when the second one is due.
        renew(ownerToken, id).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RENEWAL_TOO_EARLY"));
        Instant changed = endsIn(id, Duration.ofDays(3));

        setStatus(first, "CANCELLED").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RENEWAL_SUPERSEDED"));
        assertThat(expiry(id)).isEqualTo(changed);
        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE reference = ?", String.class, first))
                .isEqualTo("DELIVERED");
    }

    @Test
    void afterAlertsStoppedTheYearStartsOnDelivery() throws Exception {
        JsonNode codes = order("SINGLE");
        UUID id = activate(owner, ownerToken, codes.get(0).get("activationCode").asString());
        endsIn(id, Duration.ofDays(-100));
        deliveredRenewal(id);

        assertThat(expiry(id)).isCloseTo(PlanYear.after(Instant.now()),
                org.assertj.core.api.Assertions.within(1, ChronoUnit.MINUTES));
        scan(codes.get(0).get("rawToken").asString()).andExpect(jsonPath("$.state").value("BOUND"));
    }

    @Test
    void onlyTheOwnerCanRenewAndOnlyWhenDue() throws Exception {
        UUID id = activate(owner, ownerToken, order("SINGLE").get(0).get("activationCode").asString());
        renew(ownerToken, id).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RENEWAL_TOO_EARLY"));

        endsIn(id, Duration.ofDays(10));
        renew(jwtService.issueAccessToken(user(Role.USER)), id).andExpect(status().isNotFound());
        renew(ownerToken, id, UUID.randomUUID()).andExpect(status().isNotFound());
        renew(ownerToken).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/renewals").contentType(MediaType.APPLICATION_JSON)
                .content(json(request(id)))).andExpect(status().isUnauthorized());

        // The same sticker listed twice is renewed, and paid for, once.
        renew(ownerToken, id, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].subtotal").value(29.00));
    }

    @Test
    void twoRequestsAtOncePlaceOneRenewal() throws Exception {
        UUID id = activate(owner, ownerToken, order("SINGLE").get(0).get("activationCode").asString());
        endsIn(id, Duration.ofDays(10));
        Callable<Integer> request = () -> renew(ownerToken, id).andReturn().getResponse().getStatus();
        var pool = Executors.newFixedThreadPool(4);
        try {
            List<Integer> statuses = new ArrayList<>();
            for (var f : pool.invokeAll(List.of(request, request, request, request))) {
                statuses.add(f.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 409, 409, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void vehicleQrCodesWithoutAStickerAreOffByDefault() throws Exception {
        assertThat(new RenewalProperties().isSelfServiceQr()).isFalse();
        UUID id = activate(owner, ownerToken, order("SINGLE").get(0).get("activationCode").asString());
        UUID vehicle = jdbc.queryForObject("SELECT vehicle_id FROM stickers WHERE id = ?", UUID.class, id);
        renewalProperties.setSelfServiceQr(false);
        try {
            mockMvc.perform(auth(post("/api/v1/vehicles/{id}/qr", vehicle), ownerToken))
                    .andExpect(status().isForbidden());
        } finally {
            renewalProperties.setSelfServiceQr(true);
        }
    }

    @Test
    void eachReminderIsSentOncePerStageAndStartsAgainAfterARenewal() throws Exception {
        JsonNode codes = order("DOUBLE");
        UUID a = activate(owner, ownerToken, codes.get(0).get("activationCode").asString());
        UUID b = activate(owner, ownerToken, codes.get(1).get("activationCode").asString());
        Instant end = endsIn(a, Duration.ofDays(200));
        jdbc.update("UPDATE stickers SET expires_at = (SELECT expires_at FROM stickers WHERE id = ?) WHERE id = ?", a, b);
        clearInvocations(emailSender);

        assertThat(reminders.sendReminders(end.minus(Duration.ofDays(31)))).isZero();
        // A failed send is retried.
        doThrow(new IllegalStateException("smtp down")).when(emailSender)
                .sendHtml(anyString(), anyString(), anyString(), anyString());
        assertThat(reminders.sendReminders(end.minus(Duration.ofDays(30)))).isZero();
        doNothing().when(emailSender).sendHtml(anyString(), anyString(), anyString(), anyString());
        clearInvocations(emailSender);

        // One e-mail for both stickers at each stage, never twice.
        for (int days : new int[]{-30, -7, 0, 30}) {
            Instant at = end.plus(Duration.ofDays(days));
            assertThat(reminders.sendReminders(at)).as("day %s", days).isEqualTo(1);
            assertThat(reminders.sendReminders(at.plus(Duration.ofHours(1)))).isZero();
        }
        verify(emailSender, times(4)).sendHtml(eq(owner.getEmail()), anyString(), contains("/stickers/renew"), anyString());

        // A renewal on its way silences reminders; once delivered, the cycle restarts.
        endsIn(a, Duration.ofDays(3));
        endsIn(b, Duration.ofDays(3));
        jdbc.update("UPDATE stickers SET renewal_notice = 1 WHERE id IN (?, ?)", a, b);
        String ref = reference(renew(ownerToken, a, b));
        clearInvocations(emailSender);
        assertThat(reminders.sendReminders(Instant.now())).isZero();
        verify(emailSender, never()).sendHtml(any(), any(), any(), any());
        setStatus(ref, "DELIVERED").andExpect(status().isNoContent());
        assertThat(sticker(a).getRenewalNotice()).isZero();
        assertThat(reminders.sendReminders(expiry(a).minus(Duration.ofDays(30)))).isEqualTo(1);
    }

    // ---------- helpers ----------

    private User user(Role role) {
        User u = User.newUser("renewal" + (++seq) + "-" + UUID.randomUUID() + "@example.com",
                "unused", "Sami", "Test", role);
        u.setPhone("+21655123456");
        return userRepository.save(u);
    }

    private Sticker sticker(UUID id) {
        return stickerRepository.findById(id).orElseThrow();
    }

    private Instant expiry(UUID id) {
        return sticker(id).getExpiresAt();
    }

    private Instant endsIn(UUID id, Duration fromNow) {
        Sticker s = sticker(id);
        s.changeExpiry(Instant.now().plus(fromNow).truncatedTo(ChronoUnit.SECONDS));
        return stickerRepository.save(s).getExpiresAt();
    }

    /** Places a guest order and returns its stickers' codes. */
    private JsonNode order(String pack) throws Exception {
        String body = mockMvc.perform(post("/api/v1/public/orders").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "items", List.of(Map.of("stickerPackage", pack, "quantity", 1)),
                                "customerName", "Guest Buyer",
                                "mobile", "+21697" + (100000 + ++seq),
                                "email", "guest" + UUID.randomUUID() + "@example.com",
                                "governorate", "TUNIS",
                                "deliveryAddress", "1 Rue de la Liberté"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode codes = issuedStickers(objectMapper.readTree(body));
        clearInvocations(emailSender);
        return codes;
    }

    private UUID activate(User who, String token, String code) throws Exception {
        mockMvc.perform(auth(post("/api/v1/stickers/activate-by-code"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code,
                                "details", Map.of("licensePlate", (100 + ++seq) + " TUN 1234")))))
                .andExpect(status().isOk());
        return stickerRepository.findByOwnerIdOrderByCreatedAtDesc(who.getId()).stream()
                .max(java.util.Comparator.comparing(Sticker::getBoundAt)).orElseThrow().getId();
    }

    private ResultActions mine(UUID id) throws Exception {
        return mockMvc.perform(auth(get("/api/v1/stickers/me"), ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()));
    }

    private ResultActions scan(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/public/qr").header("X-CarLink-Token", token))
                .andExpect(status().isOk());
    }

    private static Map<String, Object> request(UUID... ids) {
        Map<String, Object> body = new HashMap<>();
        body.put("stickerIds", List.of(ids));
        body.put("customerName", "Sami Test");
        body.put("mobile", "+21655123456");
        body.put("governorate", "TUNIS");
        body.put("deliveryAddress", "1 Rue de la Liberté");
        body.put("stickerStyle", "LIGHT");
        return body;
    }

    private ResultActions renew(String token, UUID... ids) throws Exception {
        return mockMvc.perform(auth(post("/api/v1/renewals"), token)
                .contentType(MediaType.APPLICATION_JSON).content(json(request(ids))));
    }

    private String reference(ResultActions placed) throws Exception {
        return objectMapper.readTree(placed.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("reference").asString();
    }

    private String deliveredRenewal(UUID id) throws Exception {
        String ref = reference(renew(ownerToken, id));
        setStatus(ref, "DELIVERED").andExpect(status().isNoContent());
        return ref;
    }

    private ResultActions setStatus(String reference, String status) throws Exception {
        return mockMvc.perform(auth(patch("/api/v1/admin/orders/{r}/status", reference), adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("status", status))));
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
        return request.header("Authorization", "Bearer " + token);
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
