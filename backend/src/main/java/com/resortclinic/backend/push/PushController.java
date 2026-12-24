package com.resortclinic.backend.push;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.user.CurrentUserService;
import com.resortclinic.backend.user.User;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The doctor turns emergency alerts on or off for this phone (owner: Hagar):
 *   GET    /api/push/key            {"enabled":true,"publicKey":"B…"}   (enabled = VAPID keys set on the server)
 *   POST   /api/push/subscriptions  {"endpoint":"https://…","p256dh":"…","auth":"…"}   from the browser's PushManager
 *   DELETE /api/push/subscriptions  {"endpoint":"https://…"}
 */
@RestController
@RequestMapping("/api/push")
@PreAuthorize("hasRole('DOCTOR')")
public class PushController {

    public record KeyDto(boolean enabled, String publicKey) {
    }

    public record SubscribeRequest(@NotBlank @Size(max = 1000) String endpoint, @NotBlank @Size(max = 200) String p256dh,
                                   @NotBlank @Size(max = 100) String auth) {
    }

    public record UnsubscribeRequest(@NotBlank String endpoint) {
    }

    private final PushService push;
    private final PushSubscriptionRepository subscriptions;
    private final CurrentUserService currentUser;

    public PushController(PushService push, PushSubscriptionRepository subscriptions, CurrentUserService currentUser) {
        this.push = push;
        this.subscriptions = subscriptions;
        this.currentUser = currentUser;
    }

    @GetMapping("/key")
    public KeyDto key() {
        return new KeyDto(push.isConfigured(), push.isConfigured() ? push.publicKey() : null);
    }

    @PostMapping("/subscriptions")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public void subscribe(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SubscribeRequest r) {
        if (!r.endpoint().startsWith("https://")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a push address.");
        User me = currentUser.require(jwt);
        subscriptions.findByEndpoint(r.endpoint()).ifPresentOrElse(
                s -> s.renew(me.getId(), r.p256dh(), r.auth()),
                () -> subscriptions.save(new PushSubscription(me.getId(), r.endpoint(), r.p256dh(), r.auth())));
    }

    @DeleteMapping("/subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void unsubscribe(@Valid @RequestBody UnsubscribeRequest r) {
        subscriptions.deleteByEndpoint(r.endpoint());
    }
}
