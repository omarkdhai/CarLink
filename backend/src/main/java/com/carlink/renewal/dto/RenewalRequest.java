package com.carlink.renewal.dto;

import com.carlink.order.model.Governorate;
import com.carlink.order.model.StickerStyle;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * Renew some of the signed-in owner's stickers, cash on delivery. The price is
 * computed by the server and the e-mail is the account's.
 */
public record RenewalRequest(
        @NotEmpty @Size(max = 100) List<@NotNull UUID> stickerIds,
        @NotBlank @Size(max = 100) String customerName,
        @NotBlank @Size(max = 20)
        @Pattern(regexp = "^\\+[1-9][0-9]{6,14}$",
                message = "mobile must be an E.164 number starting with +")
        String mobile,
        @NotNull Governorate governorate,
        @NotBlank @Size(max = 255) String deliveryAddress,
        @Size(max = 500) String deliveryNotes,
        /** DARK or LIGHT design for the reprinted stickers; null means DARK. */
        StickerStyle stickerStyle
) {
}
