package com.carlink.promo;

import com.carlink.AbstractIntegrationTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Promo codes end to end on the real database: the admin creates a code, a
 * customer checks it against a basket, places an order with it, and the use
 * limit holds. Also proves the V19 migration and the atomic redeem query.
 */
class PromoCodeFlowIntegrationTest extends AbstractIntegrationTest {

    @Autowired private ObjectMapper objectMapper;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired private com.carlink.user.repository.UserRepository userRepository;
    @Autowired private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    private static int seq;
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Africa/Tunis"));

    @Test
    void adminCreatesACodeAndACustomerUsesItUntilTheLimit() throws Exception {
        String admin = adminToken();
        String code = "TEST" + System.nanoTime() % 1_000_000;

        // Admin: 20% off, today only, usable once.
        mockMvc.perform(post("/api/v1/admin/promo-codes")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code.toLowerCase(), "percentOff", 20,
                                "validFrom", TODAY.toString(), "validUntil", TODAY.toString(), "maxUses", 1))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.usedCount").value(0));

        // Order page: check against one single sticker.
        mockMvc.perform(post("/api/v1/public/promo-codes/check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code, "items", single()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.percentOff").value(20))
                .andExpect(jsonPath("$.discount").value(5.8))
                .andExpect(jsonPath("$.total").value(30.2));

        // Checkout with the code: total and stored code.
        JsonNode order = objectMapper.readTree(placeOrder(code, 200));
        assertThat(new BigDecimal(order.get("totalAmount").asString())).isEqualByComparingTo("30.20");
        assertThat(order.get("promoCode").asString()).isEqualTo(code);
        Integer used = jdbc.queryForObject("SELECT used_count FROM promo_codes WHERE code = ?", Integer.class, code);
        assertThat(used).isEqualTo(1);

        // The single use is gone: both the check and a second order are refused.
        mockMvc.perform(post("/api/v1/public/promo-codes/check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code, "items", single()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PROMO_USED_UP"));
        assertThat(placeOrder(code, 400)).contains("PROMO_USED_UP");

        // The admin list shows the use and the status.
        mockMvc.perform(get("/api/v1/admin/promo-codes").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.code == '" + code + "')].status").value("USED_UP"));
    }

    @Test
    void aDisabledCodeIsRefusedAndOnlyAdminsManageCodes() throws Exception {
        String admin = adminToken();
        String code = "OFF" + System.nanoTime() % 1_000_000;
        String id = objectMapper.readTree(mockMvc.perform(post("/api/v1/admin/promo-codes")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", code, "percentOff", 10,
                                "validFrom", TODAY.toString(), "validUntil", TODAY.plusDays(7).toString()))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asString();

        mockMvc.perform(patch("/api/v1/admin/promo-codes/{id}/active", id)
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("active", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));
        assertThat(placeOrder(code, 400)).contains("PROMO_DISABLED");

        Integer audited = jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action IN ('PROMO_CREATE','PROMO_DISABLE') AND entity_id = ?::uuid",
                Integer.class, id);
        assertThat(audited).isEqualTo(2);

        // Anonymous callers cannot list or create codes.
        mockMvc.perform(get("/api/v1/admin/promo-codes")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/admin/promo-codes").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("percentOff", 50, "validFrom", TODAY.toString(),
                                "validUntil", TODAY.toString()))))
                .andExpect(status().isUnauthorized());
    }

    private static List<Map<String, Object>> single() {
        return List.of(Map.of("stickerPackage", "SINGLE", "quantity", 1));
    }

    /** Places a one-sticker order with the code; returns the body, expecting the given status. */
    private String placeOrder(String code, int expectedStatus) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("items", single());
        body.put("customerName", "Promo Buyer");
        body.put("mobile", "+2165512" + String.format("%04d", ++seq));
        body.put("email", "promo" + seq + "-" + System.nanoTime() + "@example.com");
        body.put("governorate", "TUNIS");
        body.put("deliveryAddress", "12 Rue de Carthage, Tunis");
        body.put("promoCode", code);
        return mockMvc.perform(post("/api/v1/public/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
    }

    private String adminToken() throws Exception {
        String email = "promo-admin" + (++seq) + "-" + System.nanoTime() + "@carlink.test";
        userRepository.save(com.carlink.user.model.User.builder()
                .id(java.util.UUID.randomUUID())
                .email(email)
                .passwordHash(passwordEncoder.encode("Admin123"))
                .firstName("Root").lastName("Admin")
                .role(com.carlink.user.model.Role.ADMIN)
                .active(true).emailVerified(true)
                .build());
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", "Admin123"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
