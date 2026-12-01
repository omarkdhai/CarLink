package com.carlink.renewal.service;

import com.carlink.renewal.config.RenewalProperties;
import com.carlink.renewal.model.PlanState;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** The yearly plan rules. A missing end date means the year has not started. */
@Component
@RequiredArgsConstructor
public class PlanPolicy {

    private final RenewalProperties props;

    public PlanState stateOf(Instant expiresAt, Instant now) {
        if (expiresAt == null) {
            return PlanState.NONE;
        }
        if (!now.isBefore(alertsUntil(expiresAt))) {
            return PlanState.EXPIRED;
        }
        if (!now.isBefore(expiresAt)) {
            return PlanState.GRACE;
        }
        return now.isBefore(expiresAt.minus(Duration.ofDays(props.getWindowDays())))
                ? PlanState.ACTIVE : PlanState.DUE;
    }

    /** When alerts stop: the end of the year plus the grace period. */
    public Instant alertsUntil(Instant expiresAt) {
        return expiresAt == null ? null : expiresAt.plus(Duration.ofDays(props.getGraceDays()));
    }

    public boolean alertsOn(Instant expiresAt, Instant now) {
        return stateOf(expiresAt, now) != PlanState.EXPIRED;
    }

    /**
     * Where a renewed year starts: right after the current one while alerts
     * still work (no paid day is lost), otherwise now (no day without alerts
     * is charged).
     */
    public Instant renewalStart(Instant expiresAt, Instant now) {
        return expiresAt == null || !alertsOn(expiresAt, now) ? now : expiresAt;
    }
}
