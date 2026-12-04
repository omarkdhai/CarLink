package com.carlink.notification.email;

import java.time.Year;
import java.time.ZoneId;

/**
 * The one CarLink email design: header with the logo, a content slot, and the
 * footer. Every HTML email is rendered through {@link #page}, so they all look
 * the same and a brand change happens in one place.
 *
 * <p>Email clients are not browsers, so the markup stays conservative: tables
 * for layout, inline styles, no SVG and no scripts.</p>
 * <ul>
 *   <li><b>Logo</b>: a PNG embedded in the message itself ({@code cid:} inline
 *   attachment, added by {@link SmtpEmailSender}). Gmail and Outlook drop inline
 *   SVG, and Zoho, Outlook and Apple Mail privacy mode block images loaded from
 *   the web until the reader clicks "display", so a hosted URL is not enough.</li>
 *   <li><b>Font</b>: Bricolage Grotesque, as in the app, with Rubik for Arabic
 *   (Bricolage has no Arabic letters). Apple Mail, iOS, Samsung and Thunderbird
 *   load it; Gmail and Outlook ignore web fonts and use the system fallback.</li>
 * </ul>
 */
public final class EmailLayout {

    /** Bricolage for Latin text, Rubik for Arabic, then system fonts. */
    public static final String FONT =
            "'Bricolage Grotesque','Rubik','Segoe UI',Helvetica,Arial,sans-serif";

    public static final String INK = "#0f172a";
    public static final String BODY = "#475569";
    public static final String SOFT = "#64748b";
    public static final String FAINT = "#94a3b8";
    public static final String BORDER = "#e2e8f0";
    public static final String BRAND = "#2563eb";
    public static final String BRAND_SOFT = "#eff6ff";
    public static final String CANVAS = "#f1f5f9";

    /** Used when no site address is configured (unit tests, previews). */
    public static final String DEFAULT_SITE = "https://carlink.contact";
    public static final String CONTACT_EMAIL = "hello@carlink.contact";

    /** Content-ID of the embedded logo; the PNG is on the classpath at {@link #LOGO_RESOURCE}. */
    public static final String LOGO_CID = "carlink-logo";
    public static final String LOGO_RESOURCE = "email/carlink-logo.png";

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private EmailLayout() {
    }

    /** Footer and header wording for the email's language. */
    public enum Lang {
        EN("en", "Anonymous contact by QR code", "Questions? Write to"),
        FR("fr", "Contact anonyme par QR code", "Une question ? Écrivez à");

        final String code;
        final String tagline;
        final String help;

        Lang(String code, String tagline, String help) {
            this.code = code;
            this.tagline = tagline;
            this.help = help;
        }
    }

    /**
     * One email.
     *
     * @param site      the public site address, e.g. {@code https://carlink.contact}
     * @param lang      language of the header, footer and {@code <html lang>}
     * @param title     the subject, also the document title
     * @param preheader the grey preview line inbox lists show after the subject
     * @param eyebrow   short label on the right of the header ("Order confirmation")
     * @param content   inner HTML of the white card, already escaped
     * @param reason    footer line saying why this person got the email
     */
    public record Page(String site, Lang lang, String title, String preheader,
                       String eyebrow, String content, String reason) {
    }

    public static String page(Page p) {
        String site = site(p.site());
        String host = site.replaceFirst("^https?://", "");
        return """
                <!doctype html>
                <html lang="%s" xmlns:v="urn:schemas-microsoft-com:vml" xmlns:o="urn:schemas-microsoft-com:office:office">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width,initial-scale=1">
                  <meta http-equiv="X-UA-Compatible" content="IE=edge">
                  <meta name="color-scheme" content="light">
                  <meta name="supported-color-schemes" content="light">
                  <title>%s</title>
                  <!--[if mso]><style>*{font-family:Arial,sans-serif!important}</style><![endif]-->
                  <link rel="preconnect" href="https://fonts.googleapis.com">
                  <link href="https://fonts.googleapis.com/css2?family=Bricolage+Grotesque:opsz,wght@12..96,400..800&amp;family=Rubik:wght@400..800&amp;display=swap" rel="stylesheet">
                  <style>
                    @import url('https://fonts.googleapis.com/css2?family=Bricolage+Grotesque:opsz,wght@12..96,400..800&family=Rubik:wght@400..800&display=swap');
                    body,table,td,a{-webkit-text-size-adjust:100%%;-ms-text-size-adjust:100%%}
                    table,td{mso-table-lspace:0;mso-table-rspace:0}
                    img{border:0;outline:none;text-decoration:none;-ms-interpolation-mode:bicubic}
                    body{margin:0;padding:0;width:100%%!important;background:%s}
                    a{color:%s}
                    @media only screen and (max-width:620px){
                      .cl-shell{padding:16px 8px!important}
                      .cl-pad{padding-left:22px!important;padding-right:22px!important}
                      .cl-title{font-size:25px!important;line-height:31px!important}
                      .cl-eyebrow{display:none!important}
                      .cl-button a{display:block!important}
                    }
                  </style>
                </head>
                <body style="margin:0;padding:0;background:%s;">
                  <div style="display:none;max-height:0;max-width:0;overflow:hidden;opacity:0;mso-hide:all;font-size:1px;line-height:1px;color:%s;">%s&#8199;&#847;&#8199;&#847;&#8199;&#847;&#8199;&#847;&#8199;&#847;&#8199;&#847;</div>
                  <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0" class="cl-shell" style="background:%s;padding:36px 14px;">
                    <tr>
                      <td align="center">
                        <table role="presentation" width="600" cellpadding="0" cellspacing="0" border="0" style="width:100%%;max-width:600px;background:#ffffff;border:1px solid %s;border-radius:20px;overflow:hidden;font-family:%s;color:%s;">
                          <tr><td style="height:5px;line-height:5px;font-size:0;background:%s;">&nbsp;</td></tr>
                          <tr>
                            <td class="cl-pad" style="padding:24px 36px 22px;border-bottom:1px solid %s;">
                              <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0">
                                <tr>
                                  <td align="left" valign="middle">
                                    <a href="%s" target="_blank" style="text-decoration:none;"><img src="cid:%s" width="150" height="34" alt="CarLink" style="display:block;width:150px;height:34px;border:0;font-family:%s;font-size:26px;line-height:34px;font-weight:800;color:%s;"></a>
                                  </td>
                                  <td align="right" valign="middle" class="cl-eyebrow" style="font-family:%s;font-size:10px;line-height:14px;font-weight:800;letter-spacing:.16em;text-transform:uppercase;color:%s;white-space:nowrap;">%s</td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                          %s
                          <tr>
                            <td class="cl-pad" style="padding:24px 36px 28px;background:#f8fafc;border-top:1px solid %s;text-align:center;font-family:%s;">
                              <p style="margin:0;font-size:13px;line-height:19px;font-weight:700;color:%s;">CarLink <span style="font-weight:400;color:%s;">&middot; %s</span></p>
                              <p style="margin:8px 0 0;font-size:12px;line-height:18px;color:%s;">%s <a href="mailto:%s" style="color:%s;text-decoration:none;font-weight:600;">%s</a> &middot; <a href="%s" target="_blank" style="color:%s;text-decoration:none;font-weight:600;">%s</a></p>
                              <p style="margin:10px 0 0;font-size:11px;line-height:16px;color:%s;">%s</p>
                              <p style="margin:6px 0 0;font-size:11px;line-height:16px;color:%s;">&copy; %d CarLink</p>
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(
                p.lang().code,
                esc(p.title()),
                CANVAS, BRAND,
                CANVAS,
                CANVAS, esc(p.preheader()),
                CANVAS,
                BORDER, FONT, INK,
                BRAND,
                BORDER,
                esc(site), LOGO_CID, FONT, INK,
                FONT, BRAND, esc(p.eyebrow()),
                p.content(),
                BORDER, FONT,
                INK, SOFT, esc(p.lang().tagline),
                SOFT, esc(p.lang().help), CONTACT_EMAIL, BRAND, CONTACT_EMAIL, esc(site), BRAND, esc(host),
                FAINT, esc(p.reason()),
                FAINT, Year.now(TUNIS).getValue());
    }

    // ————————— building blocks for the content slot —————————

    /** One full-width row of the card. */
    public static String section(String innerHtml) {
        return section(innerHtml, "28px 36px 0");
    }

    public static String section(String innerHtml, String padding) {
        return "<tr><td class=\"cl-pad\" style=\"padding:" + padding + ";font-family:" + FONT + ";\">"
                + innerHtml + "</td></tr>";
    }

    public static String heading(String text) {
        return "<h1 class=\"cl-title\" style=\"margin:0;font-family:" + FONT
                + ";font-size:28px;line-height:34px;font-weight:800;letter-spacing:-.02em;color:" + INK + ";\">"
                + esc(text) + "</h1>";
    }

    /** A paragraph; {@code html} must already be escaped. */
    public static String paragraph(String html) {
        return "<p style=\"margin:14px 0 0;font-family:" + FONT + ";font-size:16px;line-height:26px;color:"
                + BODY + ";\">" + html + "</p>";
    }

    /** Small grey print, e.g. an expiry notice; {@code html} must already be escaped. */
    public static String note(String html) {
        return "<p style=\"margin:18px 0 0;font-family:" + FONT + ";font-size:13px;line-height:20px;color:"
                + SOFT + ";\">" + html + "</p>";
    }

    /**
     * A button that also renders in Outlook: the colour sits on the table cell,
     * so even clients that ignore padding on links show a solid blue block.
     */
    public static String button(String url, String label) {
        return """
                <table role="presentation" cellpadding="0" cellspacing="0" border="0" class="cl-button" style="margin:26px 0 0;">
                  <tr>
                    <td align="center" bgcolor="%s" style="background:%s;border-radius:12px;">
                      <a href="%s" target="_blank" style="display:inline-block;padding:14px 28px;font-family:%s;font-size:16px;line-height:20px;font-weight:700;color:#ffffff;text-decoration:none;border-radius:12px;">%s</a>
                    </td>
                  </tr>
                </table>
                """.formatted(BRAND, BRAND, esc(url), FONT, esc(label));
    }

    /** "Button not working? Copy this link" with the full address, wrapped. */
    public static String linkFallback(String intro, String url) {
        return "<p style=\"margin:22px 0 0;font-family:" + FONT + ";font-size:12px;line-height:18px;color:"
                + SOFT + ";\">" + esc(intro) + "<br><a href=\"" + esc(url) + "\" target=\"_blank\" style=\"color:"
                + BRAND + ";word-break:break-all;\">" + esc(url) + "</a></p>";
    }

    /** A light-blue call-out box; {@code html} must already be escaped. */
    public static String callout(String html) {
        return "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "style=\"background:" + BRAND_SOFT + ";border:1px solid #dbeafe;border-radius:14px;\"><tr>"
                + "<td style=\"padding:16px 20px;font-family:" + FONT + ";font-size:14px;line-height:22px;color:#1e3a8a;\">"
                + html + "</td></tr></table>";
    }

    /** Site address without a trailing slash; the default when none is set. */
    public static String site(String configured) {
        if (configured == null || configured.isBlank()) {
            return DEFAULT_SITE;
        }
        String s = configured.trim();
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    public static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
