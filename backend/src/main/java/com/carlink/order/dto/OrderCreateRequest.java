package com.carlink.order.dto;

import com.carlink.order.model.Governorate;
import com.carlink.order.model.StickerStyle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Guest checkout form for a COD sticker order. Mobile must be E.164;
 * governorate is one of the 24 Tunisian governorates. Prices and sticker
 * counts are resolved entirely server-side.
 */
public record OrderCreateRequest(
        @NotEmpty @Valid List<OrderItemRequest> items,
        @NotBlank @Size(max = 100) String customerName,
        @NotBlank @Size(max = 20)
        @Pattern(regexp = "^\\+[1-9][0-9]{6,14}$",
                message = "mobile must be an E.164 number starting with +")
        String mobile,
        @NotBlank @Email @Size(max = 255) String email,
        @NotNull Governorate governorate,
        @NotBlank @Size(max = 255) String deliveryAddress,
        @Size(max = 500) String deliveryNotes,
        /** DARK or LIGHT; null (older clients) means DARK. */
        StickerStyle stickerStyle,
        /** Optional promo code; checked again and redeemed when the order is placed. */
        @Size(max = 32) String promoCode
) {
    /** The form without a style choice (older clients): dark stickers. */
    public OrderCreateRequest(List<OrderItemRequest> items, String customerName, String mobile, String email,
                              Governorate governorate, String deliveryAddress, String deliveryNotes) {
        this(items, customerName, mobile, email, governorate, deliveryAddress, deliveryNotes, null, null);
    }

    /** The form without a promo code field (older clients). */
    public OrderCreateRequest(List<OrderItemRequest> items, String customerName, String mobile, String email,
                              Governorate governorate, String deliveryAddress, String deliveryNotes,
                              StickerStyle stickerStyle) {
        this(items, customerName, mobile, email, governorate, deliveryAddress, deliveryNotes, stickerStyle, null);
    }
}
