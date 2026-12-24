package com.resortclinic.backend.push;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

/**
 * Emergency alerts on the doctor's phone (owner: Hagar, Dec 2026): a push notification with sound and vibration, also
 * when the phone is locked or the browser is closed. Free (the browsers' own push services). OFF unless
 * VAPID_PUBLIC_KEY and VAPID_PRIVATE_KEY are set (made once with `npx web-push generate-vapid-keys`).
 * Sending never blocks or fails the emergency report: it runs in the background. A phone that turned the alerts off
 * (push service answers 404 / 410) is removed.
 */
@Service
public class PushService {

    private static final Logger log = LoggerFactory.getLogger(PushService.class);

    private final PushSubscriptionRepository subscriptions;
    private final UserRepository users;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String publicKey;
    private final String privateKey;
    private final String subject;

    public PushService(PushSubscriptionRepository subscriptions, UserRepository users,
                       @Value("${VAPID_PUBLIC_KEY:}") String publicKey, @Value("${VAPID_PRIVATE_KEY:}") String privateKey,
                       @Value("${MAIL_FROM:}") String contact) {
        this.subscriptions = subscriptions;
        this.users = users;
        this.publicKey = publicKey == null ? "" : publicKey.trim();
        this.privateKey = privateKey == null ? "" : privateKey.trim();
        this.subject = contact == null || contact.isBlank() ? "mailto:clinic@guestcare.example" : "mailto:" + contact.trim();
    }

    public boolean isConfigured() {
        return !publicKey.isEmpty() && !privateKey.isEmpty();
    }

    public String publicKey() {
        return publicKey;
    }

    /** A new emergency: every phone of the doctor(s) rings. title / body are short; url opens the emergency page. */
    public void notifyDoctors(String title, String body, String url) {
        if (!isConfigured()) return;
        List<Long> doctors = users.findAll().stream().filter(u -> u.getRole() == Role.DOCTOR).map(User::getId).toList();
        List<PushSubscription> phones = subscriptions.findByUserIdIn(doctors);
        String json = "{\"title\":%s,\"body\":%s,\"url\":%s,\"tag\":\"emergency\"}".formatted(quote(title), quote(body), quote(url));
        for (PushSubscription phone : phones) send(phone, json);
    }

    private void send(PushSubscription phone, String json) {
        try {
            byte[] body = WebPush.encrypt(json.getBytes(StandardCharsets.UTF_8), phone.getP256dh(), phone.getAuth());
            HttpRequest request = HttpRequest.newBuilder(URI.create(phone.getEndpoint()))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", WebPush.vapidHeader(phone.getEndpoint(), publicKey, privateKey, subject,
                            System.currentTimeMillis() / 1000))
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("TTL", "3600")
                    .header("Urgency", "high")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).thenAccept(response -> {
                if (response.statusCode() == 404 || response.statusCode() == 410) {
                    subscriptions.deleteByEndpoint(phone.getEndpoint()); // the phone turned the alerts off
                } else if (response.statusCode() >= 300) {
                    log.warn("Push to a doctor's phone was refused: HTTP {}", response.statusCode());
                }
            });
        } catch (Exception e) {
            log.warn("Push to a doctor's phone failed: {}", e.getClass().getSimpleName());
        }
    }

    static String quote(String s) {
        String text = s == null ? "" : s;
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.append('"').toString();
    }
}
