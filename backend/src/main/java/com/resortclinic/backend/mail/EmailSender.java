package com.resortclinic.backend.mail;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * E-mails to guests (owner: Hagar; replaces the SMS / WhatsApp buttons, Dec 2026): the temporary room password, the
 * single-use PIN code and the forgot-password code. Sent with Brevo's free plan (300 e-mails a day, no card) over
 * HTTPS – Render's free plan blocks SMTP. OFF unless BREVO_API_KEY and MAIL_FROM (a sender verified in Brevo) are set;
 * then nothing is sent and the hotel desk sees the password / code on screen. Passwords and codes are never logged.
 */
@Component
public class EmailSender {

    static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";
    private static final Logger log = LoggerFactory.getLogger(EmailSender.class);

    /** The e-mail in the guest's language: room, password and where to sign in. */
    static final Map<String, String> TEXT = Map.of(
            "en", "GuestCare clinic app – room %s: your temporary password is %s. Sign in at %s and choose your own password.",
            "ar", "تطبيق عيادة GuestCare – الغرفة %s: كلمة المرور المؤقتة هي %s. سجّل الدخول على %s واختر كلمة مرور خاصة بك.",
            "de", "GuestCare Klinik-App – Zimmer %s: Ihr vorläufiges Passwort ist %s. Melden Sie sich unter %s an und wählen Sie ein eigenes Passwort.",
            "it", "App della clinica GuestCare – camera %s: la password temporanea è %s. Accedi su %s e scegli una tua password.",
            "ru", "Приложение клиники GuestCare – номер %s: ваш временный пароль %s. Войдите на %s и выберите свой пароль.",
            "pl", "Aplikacja kliniki GuestCare – pokój %s: Twoje tymczasowe hasło to %s. Zaloguj się na %s i wybierz własne hasło.");

    /** PIN recovery: the single-use activation code (never the PIN itself). */
    static final Map<String, String> PIN_TEXT = Map.of(
            "en", "GuestCare clinic – %s: your verification code is %s. Enter it in the clinic app and choose your personal PIN. It works once, for 24 hours. Do not share it.",
            "ar", "عيادة GuestCare – %s: رمز التحقق الخاص بك هو %s. أدخله في تطبيق العيادة واختر رقمك السري. يعمل مرة واحدة خلال 24 ساعة. لا تشاركه مع أحد.",
            "de", "GuestCare Klinik – %s: Ihr Bestätigungscode ist %s. Geben Sie ihn in der Klinik-App ein und wählen Sie Ihre persönliche PIN. Er gilt einmal, 24 Stunden lang. Nicht weitergeben.",
            "it", "Clinica GuestCare – %s: il codice di verifica è %s. Inseriscilo nell'app della clinica e scegli il tuo PIN personale. Vale una volta, per 24 ore. Non condividerlo.",
            "ru", "Клиника GuestCare – %s: ваш код подтверждения: %s. Введите его в приложении клиники и выберите личный PIN-код. Код действует один раз, 24 часа. Никому его не сообщайте.",
            "pl", "Klinika GuestCare – %s: Twój kod weryfikacyjny to %s. Wpisz go w aplikacji kliniki i wybierz osobisty PIN. Działa raz, przez 24 godziny. Nie udostępniaj go.");

    static final String SUBJECT = "GuestCare clinic";

    public static String pinCodeText(String language, String name, String code) {
        return PIN_TEXT.getOrDefault(language == null ? "en" : language, PIN_TEXT.get("en")).formatted(name, code);
    }

    public static String passwordText(String language, String login, String password, String appUrl) {
        return TEXT.getOrDefault(language == null ? "en" : language, TEXT.get("en")).formatted(login, password, appUrl);
    }

    static String resetCodeText(String login, String code) {
        return ("GuestCare clinic app – room %s: your code to choose a new password is %s. It works once, for 10 minutes. "
                + "If you did not ask for it, ignore this e-mail.").formatted(login, code);
    }

    static String passwordChangedText(String login) {
        return ("GuestCare clinic app – room %s: the password was just changed. If this was not you, "
                + "please tell the hotel reception at once.").formatted(login);
    }

    private final RestClient http;
    private final String apiKey;
    private final String from;
    private final String appUrl;

    @Autowired
    public EmailSender(@Value("${BREVO_API_KEY:}") String apiKey, @Value("${MAIL_FROM:}") String from,
                       @Value("${APP_URL:https://guestcare-resort-clinic.vercel.app}") String appUrl) {
        this(RestClient.builder(), apiKey, from, appUrl);
    }

    /** For the tests (mock server). */
    EmailSender(RestClient.Builder builder, String apiKey, String from, String appUrl) {
        this.http = builder.build();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.from = from == null ? "" : from.trim();
        this.appUrl = appUrl;
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty() && !from.isEmpty();
    }

    /** The temporary room password. false = e-mail not set up, no address, or Brevo refused (the desk gives it in person). */
    public boolean sendPassword(String email, String language, String login, String password) {
        return send(email, passwordText(language, login, password, appUrl), login);
    }

    /** One guest's single-use code for a new personal PIN (never the PIN itself). */
    public boolean sendPinCode(String email, String language, String name, String code) {
        return send(email, pinCodeText(language, name, code), "PIN code");
    }

    /** The forgot-password code (6 digits, 10 minutes). */
    public boolean sendResetCode(String email, String login, String code) {
        return send(email, resetCodeText(login, code), login);
    }

    /** "Your password was changed" – so a guest notices a change they did not make. */
    public boolean sendPasswordChanged(String email, String login) {
        return send(email, passwordChangedText(login), login);
    }

    private boolean send(String email, String body, String what) {
        if (!isConfigured() || email == null || email.isBlank()) return false;
        try {
            http.post().uri(BREVO_URL)
                    .header("api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("sender", Map.of("name", "GuestCare clinic", "email", from),
                            "to", List.of(Map.of("email", email.trim())),
                            "subject", SUBJECT,
                            "textContent", body))
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (RestClientResponseException e) { // Brevo answered "no": the reason helps the administrator (it has no code in it)
            log.warn("Brevo refused the e-mail for {}: HTTP {}{}", what, e.getStatusCode().value(), e.getStatusCode().value() == 401
                    ? " – wrong API key, or Brevo blocks this server's IP address: turn off IP blocking under Settings > Security > Authorized IPs" : "");
            return false;
        } catch (RestClientException e) {
            log.warn("The e-mail for {} could not be sent: {}", what, e.getClass().getSimpleName());
            return false;
        }
    }
}
