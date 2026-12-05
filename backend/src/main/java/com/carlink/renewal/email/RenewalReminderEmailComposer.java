package com.carlink.renewal.email;

import com.carlink.common.config.CarLinkProperties;
import com.carlink.notification.email.EmailLayout;
import com.carlink.renewal.model.RenewalNotice;
import com.carlink.sticker.model.PlanYear;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Renewal reminder (English, like every CarLink email). */
@Component
public class RenewalReminderEmailComposer {

    public record EmailContent(String subject, String html, String text) {
    }

    /** One sticker to renew: its car, its last reminder stage and its dates. */
    public record Item(String car, RenewalNotice notice, Instant expiresAt, Instant alertsUntil) {
    }

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).withZone(PlanYear.ZONE);

    private static final String INTRO =
            "Here is what needs renewing. You pay on delivery, and nothing is ever charged automatically.";
    private static final String NOTE =
            "You receive a new sticker with the same QR code, so there is nothing to activate. "
                    + "If you renew before alerts stop, the new year starts when the current one ends.";

    private final String site;

    /** For tests and previews: links the logo to the public site. */
    public RenewalReminderEmailComposer() {
        this.site = EmailLayout.DEFAULT_SITE;
    }

    @Autowired
    public RenewalReminderEmailComposer(CarLinkProperties properties) {
        this.site = EmailLayout.site(properties.publicUrl());
    }

    public EmailContent compose(String firstName, List<Item> items, String renewUrl) {
        RenewalNotice most = items.stream().map(Item::notice).max(Enum::compareTo).orElse(RenewalNotice.NONE);
        String subject = switch (most) {
            case ALERTS_OFF -> "CarLink: alerts have stopped, time to renew";
            case ENDED -> "CarLink: your year has ended, time to renew";
            case WEEK_LEFT -> "CarLink: only a few days left to renew";
            default -> "CarLink: time to renew";
        };
        String heading = switch (most) {
            case ALERTS_OFF -> "Your alerts have stopped";
            case ENDED -> "Your CarLink year has ended";
            case WEEK_LEFT -> "A few days left to renew";
            default -> "Time to renew";
        };
        boolean named = firstName != null && !firstName.isBlank();
        String hello = named ? "Hello " + firstName.trim() + "," : "Hello,";

        StringBuilder rows = new StringBuilder();
        StringBuilder text = new StringBuilder(hello).append("\n\n").append(INTRO).append("\n\n");
        for (Item item : items) {
            rows.append(row(item.car(), line(item)));
            text.append("- ").append(item.car()).append(": ").append(line(item)).append('\n');
        }
        text.append('\n').append(NOTE).append("\n\nRenew: ").append(renewUrl).append("\n\nCarLink\n");

        String content = EmailLayout.section(
                EmailLayout.heading(heading)
                        + EmailLayout.paragraph(escape(hello) + " " + escape(INTRO))
                        + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                        + "style=\"margin-top:18px;background:#f8fafc;border:1px solid " + EmailLayout.BORDER
                        + ";border-radius:14px;\">" + rows + "</table>"
                        + EmailLayout.paragraph(escape(NOTE))
                        + EmailLayout.button(renewUrl, "Renew my sticker")
                        + EmailLayout.linkFallback("Button not working? Copy this link into your browser:", renewUrl),
                "34px 36px 34px");

        String html = EmailLayout.page(new EmailLayout.Page(site, EmailLayout.Lang.EN, subject, INTRO,
                "Renewal", content,
                "You received this email because a CarLink sticker on your account is due for renewal."));
        return new EmailContent(subject, html, text.toString());
    }

    private static String line(Item i) {
        return switch (i.notice()) {
            case ALERTS_OFF -> "alerts stopped on " + DATE.format(i.alertsUntil());
            case ENDED -> "ended on " + DATE.format(i.expiresAt())
                    + ", alerts active until " + DATE.format(i.alertsUntil());
            default -> "valid until " + DATE.format(i.expiresAt());
        };
    }

    private static String row(String car, String line) {
        return "<tr><td style=\"padding:12px 18px;font-family:" + EmailLayout.FONT + ";font-size:15px;line-height:22px;"
                + "color:" + EmailLayout.INK + ";\"><strong>" + escape(car)
                + "</strong><br><span style=\"font-size:14px;color:" + EmailLayout.SOFT + ";\">" + escape(line)
                + "</span></td></tr>";
    }

    private static String escape(String s) {
        return EmailLayout.esc(s);
    }
}
