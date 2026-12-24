package com.resortclinic.backend.auth;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;

/** Creates the signed JWT token that the frontend sends with every request. */
@Service
public class TokenService {

    private final JwtEncoder encoder;
    private final long expirationMinutes;
    private final long rememberDays;

    public TokenService(JwtEncoder encoder,
                        @Value("${app.jwt.expiration-minutes:480}") long expirationMinutes,
                        @Value("${app.jwt.remember-days:30}") long rememberDays) {
        this.encoder = encoder;
        this.expirationMinutes = expirationMinutes;
        this.rememberDays = rememberDays;
    }

    public String createToken(User user) {
        return createToken(user, false);
    }

    /**
     * remember = "Keep me signed in" on the person's own phone:
     * doctor / nurse 30 days (an emergency alert never waits for a login); a room login until the end of the
     * check-out day (at most 30 days) – each person still enters their own PIN; hotel desks always 8 hours.
     * Every token carries a fingerprint of the password: a new check-in or a password reset ends all old sessions.
     */
    public static final String PASSWORD_CLAIM = "pwd";

    /** A short one-way fingerprint of the password hash (never the hash itself): changes with every new password. */
    public static String passwordFingerprint(User user) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(String.valueOf(user.getPasswordHash()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest, 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String createToken(User user, boolean remember) {
        Instant now = Instant.now();
        long minutes = expirationMinutes;
        if (remember && (user.getRole() == Role.DOCTOR || user.getRole() == Role.NURSE)) {
            minutes = rememberDays * 24 * 60;
        } else if (remember && user.isRoomAccount() && user.getCheckOutDate() != null) {
            Instant endOfCheckOut = user.getCheckOutDate().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
            minutes = Math.max(expirationMinutes,
                    Math.min(rememberDays * 24 * 60, java.time.Duration.between(now, endOfCheckOut).toMinutes()));
        }
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("resort-clinic")
                .issuedAt(now)
                .expiresAt(now.plus(minutes, ChronoUnit.MINUTES))
                .subject(user.getUsername())
                .claim("name", user.getFullName())
                .claim("roles", List.of(user.getRole().name()))
                .claim(PASSWORD_CLAIM, passwordFingerprint(user))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
