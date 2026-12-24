package com.resortclinic.backend.emergency;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.resortclinic.backend.push.PushService;

/**
 * An emergency nobody answered rings the doctor's phone again every minute, for 10 minutes – like a pager,
 * so it is not mistaken for an ordinary message. It stops as soon as the doctor acknowledges or declines it.
 */
@Component
public class EmergencyReminderJob {

    static final int MINUTES = 10;

    private final EmergencyAlertRepository alerts;
    private final PushService push;

    public EmergencyReminderJob(EmergencyAlertRepository alerts, PushService push) {
        this.alerts = alerts;
        this.push = push;
    }

    /** The emergencies still waiting for the doctor, between 1 and 10 minutes old. */
    List<EmergencyAlert> unanswered(LocalDateTime now) {
        return alerts.findByStatusInOrderByCreatedAtDesc(List.of(EmergencyAlert.Status.SENT)).stream()
                .filter(a -> a.getCreatedAt().isBefore(now.minusMinutes(1)) && a.getCreatedAt().isAfter(now.minusMinutes(MINUTES)))
                .toList();
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void ringAgain() {
        if (!push.isConfigured()) return;
        for (EmergencyAlert a : unanswered(LocalDateTime.now())) {
            push.notifyDoctors("🚨 STILL WAITING – Emergency: " + a.getType(),
                    a.getLocation() + " – nobody has answered yet. Tap to open.", "/emergency");
        }
    }
}
