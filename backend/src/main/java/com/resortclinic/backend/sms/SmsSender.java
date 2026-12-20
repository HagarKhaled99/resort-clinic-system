package com.resortclinic.backend.sms;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Optional SMS with the guest's temporary password (owner: Hagar; feedback Dec 2026).
 * Real SMS costs money, so this is OFF unless TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN and TWILIO_FROM are set in
 * backend/.env (Twilio's free trial only delivers to phone numbers verified in the Twilio console). When it is off,
 * the hotel desk uses its "Send by SMS" button instead (the desk phone's own SMS app – free).
 * The password is never written to the log.
 */
@Component
public class SmsSender {

    static final String TWILIO_URL = "https://api.twilio.com/2010-04-01/Accounts/%s/Messages.json";
    private static final Logger log = LoggerFactory.getLogger(SmsSender.class);

    /** The SMS in the guest's language: room, password and where to sign in. */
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

    public static String pinCodeText(String language, String name, String code) {
        return PIN_TEXT.getOrDefault(language == null ? "en" : language, PIN_TEXT.get("en")).formatted(name, code);
    }

    /** Sends a guest's PIN activation code to their own phone. false = SMS not set up / no phone / refused. */
    public boolean sendPinCode(String phone, String language, String name, String code) {
        return send(phone, pinCodeText(language, name, code), "PIN code");
    }

    private final RestClient http;
    private final String sid;
    private final String token;
    private final String from;
    private final String appUrl;

    @Autowired
    public SmsSender(@Value("${TWILIO_ACCOUNT_SID:}") String sid, @Value("${TWILIO_AUTH_TOKEN:}") String token,
                     @Value("${TWILIO_FROM:}") String from,
                     @Value("${APP_URL:https://guestcare-resort-clinic.vercel.app}") String appUrl) {
        this(RestClient.builder(), sid, token, from, appUrl);
    }

    /** For the tests (mock server). */
    SmsSender(RestClient.Builder builder, String sid, String token, String from, String appUrl) {
        this.http = builder.build();
        this.sid = sid == null ? "" : sid.trim();
        this.token = token == null ? "" : token.trim();
        this.from = from == null ? "" : from.trim();
        this.appUrl = appUrl;
    }

    public boolean isConfigured() {
        return !sid.isEmpty() && !token.isEmpty() && !from.isEmpty();
    }

    public static String passwordText(String language, String login, String password, String appUrl) {
        return TEXT.getOrDefault(language == null ? "en" : language, TEXT.get("en")).formatted(login, password, appUrl);
    }

    /**
     * Sends the temporary password by SMS. true = Twilio accepted it; false = SMS is not set up, there is no phone
     * number, or Twilio refused (the desk then gives the password in person or with its SMS button).
     */
    public boolean sendPassword(String phone, String language, String login, String password) {
        return send(phone, passwordText(language, login, password, appUrl), login);
    }

    private boolean send(String phone, String body, String what) {
        if (!isConfigured() || phone == null || phone.isBlank()) return false;
        String login = what;
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", phone.replace(" ", ""));
        form.add("From", from);
        form.add("Body", body);
        try {
            http.post().uri(TWILIO_URL.formatted(sid))
                    .header("Authorization", "Basic " + Base64.getEncoder()
                            .encodeToString((sid + ":" + token).getBytes(StandardCharsets.UTF_8)))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("The password SMS for {} could not be sent: {}", login, e.getClass().getSimpleName());
            return false;
        }
    }
}
