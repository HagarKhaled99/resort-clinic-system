package com.resortclinic.backend.sms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The optional password SMS (Twilio): off without keys, in the guest's language, never fails the check-in. */
class SmsSenderTests {

    @Test
    void withoutTwilioKeysNothingIsSent() {
        SmsSender sms = new SmsSender(RestClient.builder(), "", "", "", "https://app");
        assertThat(sms.isConfigured()).isFalse();
        assertThat(sms.sendPassword("+49 1701234567", "de", "SR-214", "123456")).isFalse();
    }

    @Test
    void twilioGetsTheMessageInTheGuestsLanguage() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SmsSender.TWILIO_URL.formatted("AC123")))
                .andExpect(header("Authorization", "Basic " + Base64.getEncoder().encodeToString("AC123:secret".getBytes(StandardCharsets.UTF_8))))
                .andExpect(content().formDataContains(java.util.Map.of("To", "+491701234567", "From", "+15550001111")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Zimmer")))
                .andRespond(withSuccess());

        SmsSender sms = new SmsSender(builder, "AC123", "secret", "+15550001111", "https://app");
        assertThat(sms.sendPassword("+49 1701234567", "de", "SR-214", "123456")).isTrue();
        server.verify();
    }

    @Test
    void aRefusedSmsIsReportedAsNotSent() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SmsSender.TWILIO_URL.formatted("AC123"))).andRespond(withStatus(HttpStatus.BAD_REQUEST));
        assertThat(new SmsSender(builder, "AC123", "secret", "+15550001111", "https://app")
                .sendPassword("+49 1701234567", "de", "SR-214", "123456")).isFalse();
    }

    @Test
    void theTextHasTheRoomThePasswordAndTheAddress() {
        assertThat(SmsSender.passwordText("ar", "SR-214", "123456", "https://app")).contains("SR-214", "123456", "https://app", "الغرفة");
        assertThat(SmsSender.passwordText("xx", "SR-214", "123456", "https://app")).startsWith("GuestCare clinic app – room SR-214");
    }
}
