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

/** Renewal reminder, in French then Tunisian Arabic (accounts store no language). */
@Component
public class RenewalReminderEmailComposer {

    public record EmailContent(String subject, String html, String text) {
    }

    /** One sticker to renew: its car, its last reminder stage and its dates. */
    public record Item(String car, RenewalNotice notice, Instant expiresAt, Instant alertsUntil) {
    }

    private static final DateTimeFormatter FR =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH).withZone(PlanYear.ZONE);
    private static final DateTimeFormatter DIGITS =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT).withZone(PlanYear.ZONE);

    private static final String INTRO_FR =
            "Voici ce qu'il faut renouveler. Vous payez à la livraison, et rien n'est prélevé automatiquement.";
    private static final String NOTE_FR =
            "Vous recevez un sticker neuf avec le même QR code : rien à activer. "
                    + "Si vous renouvelez avant l'arrêt des alertes, la nouvelle année commence à la fin de l'année en cours.";
    private static final String INTRO_AR =
            "هذا اللي لازمو يتجدّد. تخلّص كي يوصلك، و ما يتقصّ منك شي وحدو.";
    private static final String NOTE_AR = "يوصلك ملصق جديد بنفس رمز الـ QR، و ما يلزمك تفعّل شي.";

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
            case ALERTS_OFF -> "CarLink : alertes arrêtées, pensez à renouveler";
            case ENDED -> "CarLink : une année est terminée, pensez à renouveler";
            case WEEK_LEFT -> "CarLink : il reste quelques jours pour renouveler";
            default -> "CarLink : pensez à renouveler";
        };
        boolean named = firstName != null && !firstName.isBlank();
        String helloFr = named ? "Bonjour " + firstName.trim() + "," : "Bonjour,";
        String helloAr = named ? "عسلامة " + firstName.trim() + "،" : "عسلامة،";

        StringBuilder rowsFr = new StringBuilder();
        StringBuilder rowsAr = new StringBuilder();
        StringBuilder text = new StringBuilder(helloFr).append("\n\n").append(INTRO_FR).append("\n\n");
        for (Item item : items) {
            rowsFr.append(row(item.car(), lineFr(item)));
            rowsAr.append(row(item.car(), lineAr(item)));
            text.append("- ").append(item.car()).append(" : ").append(lineFr(item)).append('\n');
        }
        text.append('\n').append(NOTE_FR).append("\n\nRenouveler : ").append(renewUrl).append("\n\n")
                .append(helloAr).append("\n\n").append(INTRO_AR).append("\n\n");
        for (Item item : items) {
            text.append("- ").append(item.car()).append(": ").append(lineAr(item)).append('\n');
        }
        text.append('\n').append(NOTE_AR).append("\n\nCarLink\n");

        String button = EmailLayout.button(renewUrl, "Renouveler / جدّد توّا");
        String content = EmailLayout.section(
                "<p style=\"margin:0 0 4px;font-family:" + EmailLayout.FONT + ";font-size:20px;line-height:28px;"
                        + "font-weight:800;color:" + EmailLayout.INK + ";\">" + escape(helloFr) + "</p>"
                        + EmailLayout.paragraph(escape(INTRO_FR))
                        + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                        + "style=\"margin-top:18px;background:#f8fafc;border:1px solid " + EmailLayout.BORDER
                        + ";border-radius:14px;\">" + rowsFr + "</table>"
                        + EmailLayout.paragraph(escape(NOTE_FR))
                        + "<div style=\"text-align:center;\">" + button.replace("margin:26px 0 0;", "margin:26px auto 0;")
                        + "</div>",
                "34px 36px 30px")
                + "<tr><td dir=\"rtl\" lang=\"ar\" align=\"right\" class=\"cl-pad\" style=\"padding:26px 36px 34px;"
                + "border-top:1px solid " + EmailLayout.BORDER + ";font-family:" + EmailLayout.FONT
                + ";text-align:right;\">"
                + "<p style=\"margin:0 0 4px;font-family:" + EmailLayout.FONT + ";font-size:20px;line-height:30px;"
                + "font-weight:800;color:" + EmailLayout.INK + ";\">" + escape(helloAr) + "</p>"
                + EmailLayout.paragraph(escape(INTRO_AR))
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" dir=\"rtl\" "
                + "style=\"margin-top:18px;background:#f8fafc;border:1px solid " + EmailLayout.BORDER
                + ";border-radius:14px;\">" + rowsAr + "</table>"
                + EmailLayout.paragraph(escape(NOTE_AR))
                + "</td></tr>";
        String preheader = INTRO_FR;
        String html = EmailLayout.page(new EmailLayout.Page(site, EmailLayout.Lang.FR, subject, preheader,
                "Renouvellement", content,
                "Vous recevez cet email car un sticker CarLink de votre compte arrive à échéance."));
        return new EmailContent(subject, html, text.toString());
    }

    private static String lineFr(Item i) {
        return switch (i.notice()) {
            case ALERTS_OFF -> "alertes arrêtées depuis le " + FR.format(i.alertsUntil());
            case ENDED -> "terminé le " + FR.format(i.expiresAt())
                    + ", alertes actives jusqu'au " + FR.format(i.alertsUntil());
            default -> "valable jusqu'au " + FR.format(i.expiresAt());
        };
    }

    private static String lineAr(Item i) {
        return switch (i.notice()) {
            case ALERTS_OFF -> "التنبيهات واقفة من " + DIGITS.format(i.alertsUntil());
            case ENDED -> "وفا نهار " + DIGITS.format(i.expiresAt())
                    + "، و التنبيهات تخدم حتى لـ " + DIGITS.format(i.alertsUntil());
            default -> "يخدم حتى لـ " + DIGITS.format(i.expiresAt());
        };
    }

    private static String row(String car, String line) {
        return "<tr><td style=\"padding:12px 18px;font-family:" + EmailLayout.FONT + ";font-size:15px;line-height:22px;"
                + "color:" + EmailLayout.INK + ";\"><strong>" + escape(car)
                + "</strong><br><span style=\"font-size:14px;color:" + EmailLayout.SOFT + ";\">" + escape(line)
                + "</span></td></tr>";
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
