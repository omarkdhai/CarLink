package com.carlink.order.email;

import com.carlink.common.config.CarLinkProperties;
import com.carlink.notification.email.EmailLayout;
import com.carlink.order.model.Governorate;
import com.carlink.order.model.Order;
import com.carlink.order.model.OrderItem;
import com.carlink.order.model.StickerPackage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Renders the customer-facing order confirmation. Pure formatting: no I/O and
 * no persistence, so it can be unit-tested and previewed without an SMTP
 * server. Raw QR tokens are deliberately absent — they are returned exactly
 * once by the checkout API and must never be re-sent or embedded in email.
 */
@Component
public class OrderConfirmationEmailComposer {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
                    .withZone(ZoneId.of("Africa/Tunis"));

    private static final String RENEWAL_NOTE = "Your new sticker has the same QR code, so there is nothing to "
            + "activate. The extra year is added when it is delivered and paid.";

    private final String site;

    /** For tests and previews: links the logo to the public site. */
    public OrderConfirmationEmailComposer() {
        this.site = EmailLayout.DEFAULT_SITE;
    }

    @Autowired
    public OrderConfirmationEmailComposer(CarLinkProperties properties) {
        this.site = EmailLayout.site(properties.publicUrl());
    }

    private static final String INK = "#0f172a";
    private static final String SOFT = "#64748b";
    private static final String BORDER = "#e2e8f0";

    public EmailContent compose(Order order, List<OrderItem> items) {
        String reference = order.getReference();
        String name = order.getCustomerName();
        boolean renewal = order.getKind() == com.carlink.order.model.OrderKind.RENEWAL;
        String subject = "Your CarLink " + (renewal ? "renewal " : "order ") + reference + " is confirmed";
        String preheader = (renewal ? "Renewal " : "Order ") + reference + " is confirmed. Here are your details and delivery information.";

        BigDecimal itemsSubtotal = items.stream()
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discount = order.getDiscountAmount() == null ? BigDecimal.ZERO : order.getDiscountAmount();
        BigDecimal delivery = order.getTotalAmount().subtract(itemsSubtotal).add(discount);

        String content = contentTemplate()
                .replace("{{NAME}}", escape(name))
                .replace("{{REFERENCE}}", escape(reference))
                .replace("{{DATE}}", escape(DATE_FORMAT.format(order.getCreatedAt()))
                        + (renewal ? "<br><strong>" + escape(RENEWAL_NOTE) + "</strong>" : ""))
                .replace("{{HEADING}}", renewal ? "Your renewal is confirmed!" : "Your order is confirmed!")
                .replace("{{ITEMS}}", itemRows(items, order.getCurrency(), order.getStickerStyle()))
                .replace("{{SUBTOTAL}}", money(itemsSubtotal, order.getCurrency()))
                .replace("{{DISCOUNT_ROW}}", discount.signum() > 0
                        ? discountRow(order.getPromoCode(), discount, order.getCurrency()) : "")
                .replace("{{DELIVERY}}", money(delivery, order.getCurrency()))
                .replace("{{TOTAL}}", money(order.getTotalAmount(), order.getCurrency()))
                .replace("{{DELIVERY_ROWS}}", deliveryRows(order));
        String html = EmailLayout.page(new EmailLayout.Page(site, EmailLayout.Lang.EN, subject, preheader,
                renewal ? "Renewal confirmation" : "Order confirmation", content,
                "You received this email because an order was placed on CarLink with this address."));

        return new EmailContent(subject, html, textBody(order, items, itemsSubtotal, discount, delivery));
    }

    // ————————— HTML parts —————————

    private static String itemRows(List<OrderItem> items, String currency,
                                   com.carlink.order.model.StickerStyle style) {
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            OrderItem item = items.get(i);
            boolean last = i == items.size() - 1;
            int stickerCount = item.getStickersPerPack() * item.getQuantity();
            rows.append("""
                    <tr>
                      <td style="padding:14px 0;font-size:14px;font-weight:700;line-height:20px;color:%s;%s">
                        %s
                        <div style="margin-top:3px;font-size:12px;font-weight:400;line-height:17px;color:%s;">%d sticker%s &middot; %s each</div>
                      </td>
                      <td align="right" valign="top" style="padding:14px 0 14px 10px;font-size:13px;line-height:20px;color:%s;white-space:nowrap;">&times; %d</td>
                      <td align="right" valign="top" style="padding:14px 0 14px 10px;font-size:14px;font-weight:700;line-height:20px;color:%s;white-space:nowrap;">%s</td>
                    </tr>
                    """.formatted(
                    INK,
                    last ? "" : "border-bottom:1px solid " + BORDER + ";",
                    escape(packageLabel(item.getStickerPackage()) + " · " + styleLabel(style)),
                    SOFT,
                    stickerCount,
                    stickerCount == 1 ? "" : "s",
                    money(item.getUnitPrice(), currency),
                    SOFT,
                    item.getQuantity(),
                    INK,
                    money(item.getSubtotal(), currency)));
        }
        return rows.toString();
    }

    /** "Promo code RAMADAN20  -5.80 TND", in green. */
    private static String discountRow(String code, BigDecimal discount, String currency) {
        return """
                <tr>
                  <td style="padding:4px 0;font-size:13px;line-height:20px;color:#059669;">Promo code %s</td>
                  <td align="right" style="padding:4px 0;font-size:13px;line-height:20px;color:#059669;">-%s</td>
                </tr>
                """.formatted(escape(code), money(discount, currency));
    }

    private static String deliveryRows(Order order) {
        StringBuilder rows = new StringBuilder();
        rows.append(deliveryRow("Name", escape(order.getCustomerName()), false));
        rows.append(deliveryRow("Phone", escape(formatMobile(order.getMobile())), false));
        rows.append(deliveryRow("Address", escape(order.getDeliveryAddress()).replace("\n", "<br>"), false));
        rows.append(deliveryRow("Governorate", escape(governorateLabel(order.getGovernorate())), false));
        String notes = order.getDeliveryNotes();
        if (notes != null && !notes.isBlank()) {
            rows.append(deliveryRow("Notes", escape(notes).replace("\n", "<br>"), false));
        }
        rows.append(deliveryRow("Payment", "Cash on delivery", true));
        return rows.toString();
    }

    private static String deliveryRow(String label, String value, boolean last) {
        return """
                <tr>
                  <td width="112" valign="top" style="padding:12px 12px 12px 18px;font-size:12px;font-weight:600;line-height:20px;color:%s;%s">%s</td>
                  <td valign="top" style="padding:12px 18px 12px 0;font-size:14px;line-height:20px;color:%s;%s">%s</td>
                </tr>
                """.formatted(
                SOFT,
                last ? "" : "border-bottom:1px solid " + BORDER + ";",
                label,
                INK,
                last ? "" : "border-bottom:1px solid " + BORDER + ";",
                value);
    }

    /** Inner rows of the card; the header and footer come from {@link EmailLayout}. */
    private static String contentTemplate() {
        return """
                <tr>
                  <td align="center" class="cl-pad" style="padding:36px 36px 0;font-family:{{FONT}};">
                    <table role="presentation" cellpadding="0" cellspacing="0" border="0">
                      <tr>
                        <td align="center" valign="middle" width="64" height="64" style="width:64px;height:64px;background:#ecfdf5;border-radius:32px;font-family:Arial,sans-serif;font-size:30px;line-height:64px;color:#059669;">&#10003;</td>
                      </tr>
                    </table>
                    <h1 class="cl-title" style="margin:20px 0 0;font-family:{{FONT}};font-size:30px;line-height:36px;font-weight:800;letter-spacing:-.025em;color:#0f172a;">{{HEADING}}</h1>
                    <p style="margin:14px 0 0;font-family:{{FONT}};font-size:16px;line-height:26px;color:#475569;">Thanks, <strong style="color:#0f172a;">{{NAME}}</strong>. We&#8217;ve received your order and will contact you soon to arrange delivery.</p>
                  </td>
                </tr>
                <tr>
                  <td align="center" class="cl-pad" style="padding:24px 36px 0;font-family:{{FONT}};">
                    <table role="presentation" cellpadding="0" cellspacing="0" border="0" style="background:#eff6ff;border:1px solid #dbeafe;border-radius:14px;">
                      <tr>
                        <td align="center" style="padding:12px 28px;font-family:{{FONT}};">
                          <div style="font-size:10px;line-height:14px;font-weight:800;letter-spacing:.16em;text-transform:uppercase;color:#2563eb;">Order</div>
                          <div style="margin-top:3px;font-size:20px;line-height:26px;font-weight:800;letter-spacing:.02em;color:#0f172a;">{{REFERENCE}}</div>
                        </td>
                      </tr>
                    </table>
                    <p style="margin:10px 0 0;font-family:{{FONT}};font-size:12px;line-height:18px;color:#64748b;">Placed on {{DATE}}</p>
                  </td>
                </tr>
                <tr>
                  <td class="cl-pad" style="padding:30px 36px 0;font-family:{{FONT}};">
                    <p style="margin:0 0 10px;font-family:{{FONT}};font-size:11px;line-height:16px;font-weight:800;letter-spacing:.12em;text-transform:uppercase;color:#64748b;">Order details</p>
                    <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="background:#f8fafc;border:1px solid #e2e8f0;border-radius:14px;">
                      <tr>
                        <td style="padding:2px 18px 0;font-family:{{FONT}};">
                          <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="font-family:{{FONT}};">
                            {{ITEMS}}
                          </table>
                        </td>
                      </tr>
                      <tr>
                        <td style="padding:2px 18px 18px;">
                          <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="font-family:{{FONT}};">
                            <tr>
                              <td style="padding:4px 0;font-size:13px;line-height:20px;color:#64748b;">Subtotal</td>
                              <td align="right" style="padding:4px 0;font-size:13px;line-height:20px;color:#0f172a;">{{SUBTOTAL}}</td>
                            </tr>
                            {{DISCOUNT_ROW}}
                            <tr>
                              <td style="padding:4px 0;font-size:13px;line-height:20px;color:#64748b;">Delivery</td>
                              <td align="right" style="padding:4px 0;font-size:13px;line-height:20px;color:#0f172a;">{{DELIVERY}}</td>
                            </tr>
                            <tr>
                              <td style="padding:12px 0 0;font-size:15px;line-height:22px;font-weight:800;color:#0f172a;">Total</td>
                              <td align="right" style="padding:12px 0 0;font-size:18px;line-height:22px;font-weight:800;color:#0f172a;">{{TOTAL}}</td>
                            </tr>
                          </table>
                        </td>
                      </tr>
                    </table>
                  </td>
                </tr>
                <tr>
                  <td class="cl-pad" style="padding:24px 36px 0;font-family:{{FONT}};">
                    <p style="margin:0 0 10px;font-family:{{FONT}};font-size:11px;line-height:16px;font-weight:800;letter-spacing:.12em;text-transform:uppercase;color:#64748b;">Delivery details</p>
                    <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="background:#ffffff;border:1px solid #e2e8f0;border-radius:14px;font-family:{{FONT}};">
                      {{DELIVERY_ROWS}}
                    </table>
                  </td>
                </tr>
                <tr>
                  <td class="cl-pad" style="padding:26px 36px 34px;">
                    <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="background:#eff6ff;border-radius:14px;">
                      <tr>
                        <td align="center" style="padding:18px 22px;font-family:{{FONT}};font-size:14px;line-height:22px;color:#1e3a8a;"><strong style="color:#1e40af;">Need help?</strong> Reply to this email.</td>
                      </tr>
                    </table>
                  </td>
                </tr>
                """.replace("{{FONT}}", EmailLayout.FONT);
    }

    // ————————— plain text —————————

    private static String textBody(Order order, List<OrderItem> items,
                                   BigDecimal itemsSubtotal, BigDecimal discount, BigDecimal delivery) {
        String currency = order.getCurrency();
        StringBuilder text = new StringBuilder();
        boolean renewal = order.getKind() == com.carlink.order.model.OrderKind.RENEWAL;
        text.append(renewal ? "Your renewal is confirmed!\n\n" : "Your order is confirmed!\n\n");
        text.append("Thanks, ").append(order.getCustomerName())
                .append(". We've received your order and will contact you soon to arrange delivery.\n\n");
        text.append("Order: ").append(order.getReference()).append('\n');
        text.append("Placed on ").append(DATE_FORMAT.format(order.getCreatedAt())).append("\n\n");
        if (renewal) {
            text.append(RENEWAL_NOTE).append("\n\n");
        }

        text.append("ORDER DETAILS\n");
        for (OrderItem item : items) {
            int stickerCount = item.getStickersPerPack() * item.getQuantity();
            text.append(packageLabel(item.getStickerPackage()))
                    .append(" · ").append(styleLabel(order.getStickerStyle()))
                    .append(" (").append(stickerCount).append(stickerCount == 1 ? " sticker" : " stickers")
                    .append(") x ").append(item.getQuantity())
                    .append(" at ").append(money(item.getUnitPrice(), currency))
                    .append(": ").append(money(item.getSubtotal(), currency))
                    .append('\n');
        }
        text.append("Subtotal: ").append(money(itemsSubtotal, currency)).append('\n');
        if (discount.signum() > 0) {
            text.append("Promo code ").append(order.getPromoCode()).append(": -")
                    .append(money(discount, currency)).append('\n');
        }
        text.append("Delivery: ").append(money(delivery, currency)).append('\n');
        text.append("Total: ").append(money(order.getTotalAmount(), currency)).append("\n\n");

        text.append("DELIVERY DETAILS\n");
        text.append("Name: ").append(order.getCustomerName()).append('\n');
        text.append("Phone: ").append(formatMobile(order.getMobile())).append('\n');
        text.append("Address: ").append(order.getDeliveryAddress()).append('\n');
        text.append("Governorate: ").append(governorateLabel(order.getGovernorate())).append('\n');
        if (order.getDeliveryNotes() != null && !order.getDeliveryNotes().isBlank()) {
            text.append("Notes: ").append(order.getDeliveryNotes()).append('\n');
        }
        text.append("Payment: Cash on delivery\n\n");
        text.append("Need help? Reply to this email.\n\n");
        text.append("CarLink\n");
        return text.toString();
    }

    // ————————— helpers —————————

    private static String styleLabel(com.carlink.order.model.StickerStyle style) {
        return style == com.carlink.order.model.StickerStyle.LIGHT ? "Light design" : "Dark design";
    }

    private static String packageLabel(StickerPackage stickerPackage) {
        return switch (stickerPackage) {
            case SINGLE -> "Single sticker";
            case DOUBLE -> "Two-sticker pack";
            case BUSINESS -> "Business pack";
        };
    }

    private static String governorateLabel(Governorate governorate) {
        String[] words = governorate.name().split("_");
        StringBuilder label = new StringBuilder();
        for (String word : words) {
            if (!label.isEmpty()) {
                label.append(' ');
            }
            label.append(word.charAt(0)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return label.toString();
    }

    /** "+21655123456" → "+216 55 123 456"; other formats are shown unchanged. */
    private static String formatMobile(String mobile) {
        if (mobile != null && mobile.matches("\\+216\\d{8}")) {
            return "+216 " + mobile.substring(4, 6) + " "
                    + mobile.substring(6, 9) + " " + mobile.substring(9);
        }
        return mobile == null ? "" : mobile;
    }

    private static String money(BigDecimal amount, String currency) {
        return amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                + " " + currency;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public record EmailContent(String subject, String html, String text) {}
}
