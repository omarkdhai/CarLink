package com.carlink.promo.controller;

import com.carlink.common.config.CarLinkProperties;
import com.carlink.common.exception.TooManyRequestsException;
import com.carlink.promo.dto.PromoCheckRequest;
import com.carlink.promo.dto.PromoCheckResponse;
import com.carlink.promo.service.PromoCodeService;
import com.carlink.security.ratelimit.RateLimiter;
import com.carlink.common.security.TokenGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The order page's "Apply" button. Rate limited per IP like the order
 * endpoints, so codes cannot be guessed by brute force.
 */
@RestController
@RequestMapping("/api/v1/public/promo-codes")
@RequiredArgsConstructor
@Tag(name = "Public promo codes")
public class PublicPromoCodeController {

    private static final int WINDOW_SECONDS = 60;

    private final PromoCodeService promoCodeService;
    private final RateLimiter rateLimiter;
    private final TokenGenerator tokenGenerator;
    private final CarLinkProperties properties;

    @PostMapping("/check")
    @Operation(summary = "Price a basket with a promo code (display only)")
    public PromoCheckResponse check(@Valid @RequestBody PromoCheckRequest body, HttpServletRequest request) {
        String key = "promo-check-ip:" + tokenGenerator.sha256(request.getRemoteAddr());
        int max = properties.ratelimit().orderIpPerMinute();
        if (!rateLimiter.tryAcquire(key, max, WINDOW_SECONDS)) {
            throw new TooManyRequestsException("Too many requests. Try again later.",
                    rateLimiter.retryAfterSeconds(key, max, WINDOW_SECONDS));
        }
        return promoCodeService.check(body.code(), body.items());
    }
}
