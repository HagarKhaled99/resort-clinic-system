package com.resortclinic.backend.auth;

import java.time.LocalDateTime;

import com.resortclinic.backend.user.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * "I forgot my password" (V11) or "I forgot my personal PIN" (V30) – waits until the right desk handles it:
 * the doctor for clinic staff, the hotel reception for guests, employees and every PIN.
 */
@Entity
@Table(name = "password_reset_requests")
public class PasswordResetRequest {

    public static final String PENDING = "PENDING";
    public static final String DONE = "DONE";
    public static final String ROOM_PASSWORD_RESET = "ROOM_PASSWORD_RESET";
    public static final String PERSONAL_PIN_RESET = "PERSONAL_PIN_RESET";

    @Column(name = "request_type", nullable = false)
    private String requestType = ROOM_PASSWORD_RESET;

    /** PERSONAL_PIN_RESET: the guest whose PIN is reset. */
    @Column(name = "guest_stay_id")
    private Long guestStayId;

    /** APPROVED / REJECTED by the desk; null = closed by a check-in / check-out. */
    @Column(name = "outcome")
    private String outcome;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false)
    private String status = PENDING;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt = LocalDateTime.now();

    @Column(name = "resolved_by")
    private Long resolvedBy;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    protected PasswordResetRequest() {
        // for JPA
    }

    public PasswordResetRequest(User user) {
        this.user = user;
    }

    /** A guest's personal PIN (the room login is the user; the guest is the stay). */
    public static PasswordResetRequest forPin(User room, Long guestStayId) {
        PasswordResetRequest r = new PasswordResetRequest(room);
        r.requestType = PERSONAL_PIN_RESET;
        r.guestStayId = guestStayId;
        return r;
    }

    public boolean isPinReset() { return PERSONAL_PIN_RESET.equals(requestType); }

    public void resolve(Long staffId) {
        close(staffId, staffId == null ? null : "APPROVED");
    }

    public void reject(Long staffId) {
        close(staffId, "REJECTED");
    }

    private void close(Long staffId, String outcome) {
        this.outcome = outcome;
        this.status = DONE;
        this.resolvedBy = staffId;
        this.resolvedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getRequestType() { return requestType; }
    public Long getGuestStayId() { return guestStayId; }
    public String getOutcome() { return outcome; }
    public User getUser() { return user; }
    public String getStatus() { return status; }
    public LocalDateTime getRequestedAt() { return requestedAt; }
    public Long getResolvedBy() { return resolvedBy; }
    public LocalDateTime getResolvedAt() { return resolvedAt; }
}
