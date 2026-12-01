package com.carlink.renewal.email;

import com.carlink.renewal.model.RenewalNotice;
import com.carlink.sticker.model.PlanYear;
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

        String html = """
                <!doctype html>
                <html lang="fr">
                <head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>{{SUBJECT}}</title></head>
                <body style="margin:0;padding:0;background:#f1f5f9;font-family:'Segoe UI',Arial,sans-serif;color:#0f172a;">
                  <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="background:#f1f5f9;padding:32px 14px;">
                    <tr><td align="center">
                      <table role="presentation" width="600" cellpadding="0" cellspacing="0" border="0" style="width:100%;max-width:600px;background:#ffffff;border:1px solid #e2e8f0;border-radius:20px;overflow:hidden;">
                        <tr><td style="background:#2563eb;padding:22px 32px;font-size:22px;font-weight:800;color:#ffffff;">Car<span style="color:#bfdbfe;">Link</span></td></tr>
                        <tr><td style="padding:30px 32px 10px;font-size:15px;line-height:24px;">
                          <p style="margin:0 0 12px;font-size:18px;font-weight:700;">{{HELLO_FR}}</p>
                          <p style="margin:0 0 14px;color:#475569;">{{INTRO_FR}}</p>
                          <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="background:#f8fafc;border:1px solid #e2e8f0;border-radius:14px;">{{ROWS_FR}}</table>
                          <p style="margin:14px 0 22px;color:#475569;">{{NOTE_FR}}</p>
                          <p style="margin:0 0 22px;text-align:center;"><a href="{{URL}}" style="display:inline-block;padding:13px 26px;background:#2563eb;color:#ffffff;font-weight:700;border-radius:12px;text-decoration:none;">Renouveler / جدّد توّا</a></p>
                        </td></tr>
                        <tr><td dir="rtl" lang="ar" align="right" style="padding:22px 32px 30px;border-top:1px solid #e2e8f0;font-size:16px;line-height:28px;">
                          <p style="margin:0 0 10px;font-size:18px;font-weight:700;">{{HELLO_AR}}</p>
                          <p style="margin:0 0 14px;color:#475569;">{{INTRO_AR}}</p>
                          <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" dir="rtl" style="background:#f8fafc;border:1px solid #e2e8f0;border-radius:14px;">{{ROWS_AR}}</table>
                          <p style="margin:14px 0 0;color:#475569;">{{NOTE_AR}}</p>
                        </td></tr>
                      </table>
                    </td></tr>
                  </table>
                </body>
                </html>
                """
                .replace("{{SUBJECT}}", escape(subject))
                .replace("{{INTRO_FR}}", escape(INTRO_FR)).replace("{{NOTE_FR}}", escape(NOTE_FR))
                .replace("{{INTRO_AR}}", escape(INTRO_AR)).replace("{{NOTE_AR}}", escape(NOTE_AR))
                .replace("{{URL}}", escape(renewUrl))
                .replace("{{HELLO_FR}}", escape(helloFr)).replace("{{HELLO_AR}}", escape(helloAr))
                .replace("{{ROWS_FR}}", rowsFr).replace("{{ROWS_AR}}", rowsAr);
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
        return "<tr><td style=\"padding:12px 18px;\"><strong>" + escape(car)
                + "</strong><br><span style=\"color:#64748b;\">" + escape(line) + "</span></td></tr>";
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
