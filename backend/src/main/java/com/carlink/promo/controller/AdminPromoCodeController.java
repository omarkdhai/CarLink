package com.carlink.promo.controller;

import com.carlink.admin.dto.AdminActor;
import com.carlink.common.exception.UnauthorizedException;
import com.carlink.promo.dto.AdminPromoCodeView;
import com.carlink.promo.dto.PromoCodeCreateRequest;
import com.carlink.promo.service.PromoCodeService;
import com.carlink.security.principal.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** Admin: create, list and enable or disable promo codes. Every change is audited. */
@RestController
@RequestMapping("/api/v1/admin/promo-codes")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin promo codes")
public class AdminPromoCodeController {

    private final PromoCodeService promoCodeService;

    @GetMapping
    @Operation(summary = "List promo codes, newest first")
    public Page<AdminPromoCodeView> list(
            @PageableDefault(size = 30, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return promoCodeService.list(pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a promo code (blank code = generated)")
    public AdminPromoCodeView create(@AuthenticationPrincipal UserPrincipal principal,
                                     @Valid @RequestBody PromoCodeCreateRequest body,
                                     HttpServletRequest request) {
        return promoCodeService.create(body, actor(principal, request));
    }

    @PatchMapping("/{id}/active")
    @Operation(summary = "Enable or disable a promo code")
    public AdminPromoCodeView setActive(@AuthenticationPrincipal UserPrincipal principal,
                                        @PathVariable UUID id,
                                        @RequestBody Map<String, Boolean> body,
                                        HttpServletRequest request) {
        boolean active = Boolean.TRUE.equals(body.get("active"));
        return promoCodeService.setActive(id, active, actor(principal, request));
    }

    private static AdminActor actor(UserPrincipal principal, HttpServletRequest request) {
        if (principal == null) {
            throw new UnauthorizedException("Authentication required");
        }
        return new AdminActor(principal.id(), request.getRemoteAddr(), request.getHeader("User-Agent"));
    }
}
