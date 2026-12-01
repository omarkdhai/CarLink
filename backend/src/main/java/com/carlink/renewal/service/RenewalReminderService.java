package com.carlink.renewal.service;

import com.carlink.common.config.CarLinkProperties;
import com.carlink.notification.email.EmailSender;
import com.carlink.renewal.config.RenewalProperties;
import com.carlink.renewal.email.RenewalReminderEmailComposer;
import com.carlink.renewal.email.RenewalReminderEmailComposer.Item;
import com.carlink.renewal.model.RenewalNotice;
import com.carlink.sticker.model.Sticker;
import com.carlink.sticker.repository.StickerRepository;
import com.carlink.user.model.User;
import com.carlink.vehicle.model.Vehicle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Daily renewal reminders: 30 and 7 days before the end of the year, at the
 * end, and when alerts stop. One e-mail per owner covers all their stickers.
 * Each stage is recorded after a successful send (a failed one is retried the
 * next day), and stickers whose renewal is on its way are left alone. Only
 * counts are logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RenewalReminderService {

    private final StickerRepository stickerRepository;
    private final EmailSender emailSender;
    private final RenewalReminderEmailComposer composer;
    private final PlanPolicy planPolicy;
    private final RenewalProperties props;
    private final CarLinkProperties carLinkProperties;
    private final TransactionTemplate transactionTemplate;

    @Scheduled(cron = "${carlink.renewal.reminder-cron:0 0 9 * * *}", zone = "Africa/Tunis")
    public void scheduledReminders() {
        if (props.isRemindersEnabled()) {
            sendReminders(Instant.now());
        }
    }

    /** Sends what is due at {@code now}; returns how many e-mails were sent. */
    public int sendReminders(Instant now) {
        Map<UUID, List<Sticker>> byOwner = new LinkedHashMap<>();
        for (Sticker s : stickerRepository.findForRenewalNotice(
                now.plus(Duration.ofDays(30)), RenewalNotice.ALERTS_OFF.ordinal())) {
            if (noticeFor(s, now).ordinal() > s.getRenewalNotice()) {
                byOwner.computeIfAbsent(s.getOwner().getId(), k -> new ArrayList<>()).add(s);
            }
        }

        int sent = 0;
        int failed = 0;
        for (List<Sticker> stickers : byOwner.values()) {
            if (sent + failed >= props.getReminderBatch()) {
                break; // the rest goes out tomorrow
            }
            try {
                send(stickers, now);
                sent++;
            } catch (RuntimeException ex) {
                failed++;
                log.warn("A renewal reminder could not be sent ({})", ex.getClass().getSimpleName());
            }
        }
        if (!byOwner.isEmpty()) {
            log.info("Renewal reminders: {} due, {} sent, {} failed", byOwner.size(), sent, failed);
        }
        return sent;
    }

    private void send(List<Sticker> stickers, Instant now) {
        User owner = stickers.get(0).getOwner();
        List<Item> items = stickers.stream()
                .map(s -> new Item(carName(s.getVehicle()), noticeFor(s, now),
                        s.getExpiresAt(), planPolicy.alertsUntil(s.getExpiresAt())))
                .toList();
        var email = composer.compose(owner.getFirstName(), items,
                carLinkProperties.baseUrl() + "/stickers/renew");
        emailSender.sendHtml(owner.getEmail(), email.subject(), email.html(), email.text());
        // Same end date only: a renewal delivered meanwhile starts a new cycle.
        transactionTemplate.executeWithoutResult(tx -> stickers.forEach(s ->
                stickerRepository.recordRenewalNotice(
                        s.getId(), s.getExpiresAt(), noticeFor(s, now).ordinal())));
    }

    private RenewalNotice noticeFor(Sticker sticker, Instant now) {
        Instant end = sticker.getExpiresAt();
        if (!planPolicy.alertsOn(end, now)) {
            return RenewalNotice.ALERTS_OFF;
        }
        if (!now.isBefore(end)) {
            return RenewalNotice.ENDED;
        }
        if (!now.isBefore(end.minus(Duration.ofDays(7)))) {
            return RenewalNotice.WEEK_LEFT;
        }
        return now.isBefore(end.minus(Duration.ofDays(30))) ? RenewalNotice.NONE : RenewalNotice.MONTH_LEFT;
    }

    private static String carName(Vehicle v) {
        if (v == null) {
            return "Sticker CarLink";
        }
        return v.getNickname() != null && !v.getNickname().isBlank() ? v.getNickname() : v.getLicensePlate();
    }
}
