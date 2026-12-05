package com.carlink.renewal;

import com.carlink.renewal.config.RenewalProperties;
import com.carlink.renewal.email.RenewalReminderEmailComposer;
import com.carlink.renewal.email.RenewalReminderEmailComposer.Item;
import com.carlink.renewal.model.PlanState;
import com.carlink.renewal.model.RenewalNotice;
import com.carlink.renewal.service.PlanPolicy;
import com.carlink.renewal.service.RenewalPricing;
import com.carlink.sticker.model.PlanYear;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RenewalRulesTest {

    private static final Instant END = Instant.parse("2027-06-15T10:00:00Z");
    private final PlanPolicy policy = new PlanPolicy(new RenewalProperties());

    @ParameterizedTest
    @CsvSource({"-61, ACTIVE", "-60, DUE", "-1, DUE", "0, GRACE", "29, GRACE", "30, EXPIRED", "400, EXPIRED"})
    void stateByDaysAfterTheEnd(int days, PlanState expected) {
        assertThat(policy.stateOf(END, END.plus(Duration.ofDays(days)))).isEqualTo(expected);
    }

    @Test
    void aStickerWithoutAnEndDateHasNotStarted() {
        assertThat(policy.stateOf(null, END)).isEqualTo(PlanState.NONE);
        assertThat(policy.alertsOn(null, END)).isTrue();
        assertThat(PlanState.NONE.renewable()).isFalse();
        assertThat(PlanState.ACTIVE.renewable()).isFalse();
    }

    @Test
    void aYearIsTheSameDayNextYearInTunisia() {
        assertThat(PlanYear.after(Instant.parse("2026-12-01T23:30:00.123456Z")))
                .isEqualTo(Instant.parse("2027-12-01T23:30:00Z"));
        // 29 February ends on 28 February.
        assertThat(PlanYear.after(Instant.parse("2028-02-29T10:00:00Z")))
                .isEqualTo(Instant.parse("2029-02-28T10:00:00Z"));
    }

    @Test
    void renewedYearFollowsTheCurrentOneUnlessAlertsStopped() {
        Instant early = END.minus(Duration.ofDays(20));
        Instant inGrace = END.plus(Duration.ofDays(20));
        Instant late = END.plus(Duration.ofDays(45));
        assertThat(policy.renewalStart(END, early)).isEqualTo(END);
        assertThat(policy.renewalStart(END, inGrace)).isEqualTo(END);
        assertThat(policy.renewalStart(END, late)).isEqualTo(late);
    }

    /** Same cases as pricing.test.ts in the frontend. */
    @ParameterizedTest
    @CsvSource({"1, 29", "2, 49", "3, 78", "4, 98", "18, 441", "19, 450", "20, 450", "21, 479", "39, 900",
            "40, 900", "100, 2250"})
    void renewalPrices(int stickers, BigDecimal price) {
        List<RenewalPricing.Line> lines = RenewalPricing.lines(stickers);
        assertThat(RenewalPricing.total(lines)).isEqualByComparingTo(price);
        // The lines always add up to the stickers really renewed.
        assertThat(lines.stream().mapToInt(l -> l.quantity() * l.stickersPerPack()).sum()).isEqualTo(stickers);
    }

    @Test
    void reminderIsInEnglishAndEscapesOwnerText() {
        Instant until = END.plus(Duration.ofDays(30));
        var mail = new RenewalReminderEmailComposer().compose("Sami <b>",
                List.of(new Item("Clio & Co", RenewalNotice.WEEK_LEFT, END, until),
                        new Item("RAV4", RenewalNotice.ENDED, END, until)),
                "https://carlink.test/stickers/renew");

        assertThat(mail.subject()).isEqualTo("CarLink: your year has ended, time to renew");
        assertThat(mail.html())
                .contains("<html lang=\"en\"", "Hello Sami &lt;b&gt;,", "Clio &amp; Co",
                        "valid until 15 June 2027", "alerts active until 15 July 2027",
                        "Renew my sticker", "https://carlink.test/stickers/renew")
                .doesNotContain("<b>", "{{", "—", "Bonjour", "عسلامة");
        assertThat(mail.text()).contains("Clio & Co: valid until 15 June 2027", "same QR code")
                .doesNotContain("—");
    }
}
