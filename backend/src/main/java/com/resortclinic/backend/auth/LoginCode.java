package com.resortclinic.backend.auth;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A forgot-password code (V36): only its hash is kept; 10 minutes, 5 tries, single use. */
@Entity
@Table(name = "login_codes")
public class LoginCode {

    static final int MAX_ATTEMPTS = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private Long guestStayId;

    @Column(nullable = false)
    private String codeHash;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private int attempts;

    private LocalDateTime usedAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected LoginCode() {
    }

    public LoginCode(Long userId, Long guestStayId, String codeHash, LocalDateTime now) {
        this.userId = userId;
        this.guestStayId = guestStayId;
        this.codeHash = codeHash;
        this.createdAt = now;
        this.expiresAt = now.plusMinutes(10);
    }

    public boolean isUsable(LocalDateTime now) {
        return usedAt == null && attempts < MAX_ATTEMPTS && now.isBefore(expiresAt);
    }

    public void wrongTry() { attempts++; }

    public void use(LocalDateTime now) { usedAt = now; }

    public Long getGuestStayId() { return guestStayId; }

    public String getCodeHash() { return codeHash; }
}
