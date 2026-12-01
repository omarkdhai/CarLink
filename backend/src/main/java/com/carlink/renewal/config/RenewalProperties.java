package com.carlink.renewal.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Yearly plan rules ({@code carlink.renewal.*}). */
@Getter
@Setter
@ConfigurationProperties(prefix = "carlink.renewal")
public class RenewalProperties {

    /** Alerts keep working this long after the paid year, e.g. while the new sticker is delivered. */
    private int graceDays = 30;
    /** How long before the end of the year a sticker can be renewed. */
    private int windowDays = 60;
    private boolean remindersEnabled = true;
    /** Reminder e-mails per daily run (the free Brevo plan allows 300 e-mails a day in all). */
    private int reminderBatch = 150;
    /**
     * The older API that gives a vehicle its own QR code without a sticker.
     * Off: those codes never expire, so they would be a way around the plan.
     */
    private boolean selfServiceQr = false;
}
