package com.carlink.promo.dto;

import com.carlink.order.dto.OrderItemRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** The order page asks: what does this code take off this basket? */
public record PromoCheckRequest(
        @NotBlank @Size(max = 32) String code,
        @NotEmpty @Valid List<OrderItemRequest> items
) {
}
