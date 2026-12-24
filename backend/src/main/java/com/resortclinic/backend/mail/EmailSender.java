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
            "en", "GuestCare clinic app – %s: your single-use code to set a new personal PIN is %s. Open the app, choose your name, \"First time? Set your PIN\". Do not share this code.",
            "ar", "تطبيق عيادة GuestCare – %s: رمزك لمرة واحدة لتعيين رقم سري شخصي جديد هو %s. افتح التطبيق واختر اسمك ثم \"أول مرة؟ عيّن رقمك السري\". لا تشارك هذا الرمز.",
            "de", "GuestCare Klinik-App – %s: Ihr Einmalcode für eine neue persönliche PIN ist %s. App öffnen, Ihren Namen wählen, \"Zum ersten Mal? PIN festlegen\". Code nicht weitergeben.",
            "it", "App della clinica GuestCare – %s: il codice monouso per un nuovo PIN personale è %s. Apri l'app, scegli il tuo nome, \"Prima volta? Imposta il PIN\". Non condividere il codice.",
            "ru", "Приложение клиники GuestCare – %s: одноразовый код для нового личного PIN-кода: %s. Откройте приложение, выберите своё имя, \"Впервые? Задайте PIN-код\". Никому не сообщайте код.",
            "pl", "Aplikacja kliniki GuestCare – %s: jednorazowy kod do ustawienia nowego PIN-u to %s. Otwórz aplikację, wybierz swoje imię, \"Pierwszy raz? Ustaw PIN\". Nie udostępniaj kodu.");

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
        } catch (RestClientException e) {
            log.warn("The e-mail for {} could not be sent: {}", what, e.getClass().getSimpleName());
            return false;
        }
    }
}
