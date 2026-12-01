package com.carlink.renewal.controller;

import com.carlink.common.exception.UnauthorizedException;
import com.carlink.order.dto.OrderResponse;
import com.carlink.renewal.dto.RenewalRequest;
import com.carlink.renewal.service.RenewalService;
import com.carlink.security.principal.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/renewals")
@RequiredArgsConstructor
@Tag(name = "Renewals")
public class RenewalController {

    private final RenewalService renewalService;

    @PostMapping
    @Operation(summary = "Renew your stickers for a year (cash on delivery). "
            + "The year is added when the order is delivered.")
    public OrderResponse create(@AuthenticationPrincipal UserPrincipal principal,
                                @Valid @RequestBody RenewalRequest request) {
        if (principal == null) {
            throw new UnauthorizedException("Authentication required");
        }
        return renewalService.create(principal.id(), request);
    }
}
