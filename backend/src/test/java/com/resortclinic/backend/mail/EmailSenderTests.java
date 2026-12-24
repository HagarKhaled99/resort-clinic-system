package com.resortclinic.backend.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Guest e-mails (Brevo): off without a key, in the guest's language, never fail the check-in. */
class EmailSenderTests {

    @Test
    void withoutBrevoKeyNothingIsSent() {
        EmailSender mail = new EmailSender(RestClient.builder(), "", "", "https://app");
        assertThat(mail.isConfigured()).isFalse();
        assertThat(mail.sendPassword("anna@example.com", "de", "SR-214", "123456")).isFalse();
    }

    @Test
    void noAddressMeansNoEmail() {
        assertThat(new EmailSender(RestClient.builder(), "key", "clinic@example.com", "https://app")
                .sendResetCode(null, "SR-214", "123456")).isFalse();
    }

    @Test
    void brevoGetsTheMessageInTheGuestsLanguage() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(EmailSender.BREVO_URL))
                .andExpect(header("api-key", "key"))
                .andExpect(jsonPath("$.to[0].email").value("anna@example.com"))
                .andExpect(jsonPath("$.sender.email").value("clinic@example.com"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Zimmer")))
                .andRespond(withSuccess());
        EmailSender mail = new EmailSender(builder, "key", "clinic@example.com", "https://app");
        assertThat(mail.sendPassword("anna@example.com", "de", "SR-214", "123456")).isTrue();
        server.verify();
    }

    @Test
    void aRefusedEmailIsReportedAsNotSent() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(EmailSender.BREVO_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThat(new EmailSender(builder, "key", "clinic@example.com", "https://app")
                .sendResetCode("anna@example.com", "SR-214", "123456")).isFalse();
    }

    @Test
    void theTextsHaveTheRoomAndTheCode() {
        assertThat(EmailSender.passwordText("ar", "SR-214", "123456", "https://app")).contains("SR-214", "123456", "https://app", "الغرفة");
        assertThat(EmailSender.resetCodeText("SR-214", "654321")).contains("SR-214", "654321", "10 minutes");
    }
}
