package com.resortclinic.backend.validation;

import static com.resortclinic.backend.validation.WrongInput.json;
import static com.resortclinic.backend.validation.WrongInput.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.support.Portal;
import com.resortclinic.backend.support.TestTokens;

/** Wrong details of a person: clinic form, hotel check-in and the guest's own registration refuse the same mistakes. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class WrongPersonInputTests {

    private static final LocalDate TODAY = LocalDate.now();

    private static final Map<String, String> PATIENT = Map.of("fullName", "\"Ola Nowak\"", "passportNumber", "\"PL8801234\"",
            "dateOfBirth", "\"1988-04-02\"", "sex", "\"FEMALE\"", "nationality", "\"Polish\"", "phone", "\"+48 501234567\"",
            "patientType", "\"GUEST\"");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestTokens tokens;
    @Autowired
    private JdbcTemplate jdbc;
    private WrongInput input;

    @BeforeEach
    void setUp() {
        input = new WrongInput(mvc);
    }

    private long patients() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class);
    }

    /** One wrong field per line: the field, what was typed (raw JSON) and what the user reads. */
    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "dateOfBirth | \"1700-05-01\"    | nobody is older than 120 years",
            "dateOfBirth | \"0088-04-02\"    | nobody is older than 120 years",
            "dateOfBirth | \"2126-05-01\"    | cannot be in the future",
            "dateOfBirth | \"1988-02-30\"    | Date of birth is not a real date",
            "dateOfBirth | \"1988-13-01\"    | Date of birth is not a real date",
            "dateOfBirth | \"yesterday\"     | Date of birth is not a real date",
            "dateOfBirth | null              | Date of birth is missing",
            "fullName    | \"12345\"         | written with letters",
            "fullName    | \"???\"           | written with letters",
            "fullName    | \"   \"           | name",
            "fullName    | null              | Full name is missing",
            "sex         | \"X\"             | Sex must be FEMALE or MALE",
            "nationality | \"\"              | Nationality is missing",
            "phone       | \"call me\"       | Phone must look like +20 1001234567",
            "phone       | \"+20 12\"        | Phone must look like +20 1001234567",
            "passportNumber | \"-----\"      | 5 to 20 letters or digits",
            "passportNumber | \"AB1\"        | 5 to 20 letters or digits",
            "email       | \"ola@example\"   | check the e-mail address",
            "email       | \"ola example\"   | check the e-mail address",
            "patientType | \"VISITOR\"       | Patient type must be GUEST, STAFF or NON_GUEST",
            "arrivalDate | \"1700-01-01\"    | arrival date cannot be before the date of birth",
            "arrivalDate | \"2199-01-01\"    | check the arrival date",
            "departureDate | \"2199-01-01\"  | check the departure date",
            "guardianPatientId | \"abc\"     | Guardian patient id"})
    void theClinicFormRefusesAndSavesNothing(String field, String typed, String message) throws Exception {
        long before = patients();
        input.refused(POST, "/api/patients", tokens.nurse(), with(PATIENT, field, typed), message);
        assertThat(patients()).isEqualTo(before);
    }

    @Test
    void theCorrectFormIsAccepted() throws Exception {
        assertThat(input.status(POST, "/api/patients", tokens.nurse(), json(PATIENT))).isEqualTo(201);
        assertThat(input.status(POST, "/api/patients", tokens.nurse(),
                """
                {"fullName":"Zofia Nowak","passportNumber":"PL0001234","dateOfBirth":"%s","sex":"FEMALE","nationality":"Polish"}
                """.formatted(TODAY.minusYears(120)))).as("120 years old").isEqualTo(201);
    }

    @Test
    void textsThatAreTooLongAreNamed() throws Exception {
        input.refused(POST, "/api/patients", tokens.nurse(), with(PATIENT, "address", "\"" + "a".repeat(201) + "\""),
                "Address is too long (at most 200 characters)");
    }

    @Test
    void severalMistakesAreToldTogether() throws Exception {
        String body = json(Map.of("sex", "\"X\"", "passportNumber", "\"PL8801234\"", "fullName", "\"Ola Nowak\"", "nationality", "\"Polish\""));
        input.refused(POST, "/api/patients", tokens.nurse(), body, "Date of birth is missing. Sex must be FEMALE or MALE.");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {"{\"fullName\": | could not be read", "not json | could not be read", "[] | "})
    void somethingThatIsNoFormAtAll(String body, String message) throws Exception {
        input.refused(POST, "/api/patients", tokens.nurse(), body, message == null ? "" : message);
    }

    @Test
    void aSavedPatientCannotBeChangedToAnImpossibleOne() throws Exception {
        Long id = jdbc.queryForObject("SELECT MIN(id) FROM patients", Long.class);
        var born = jdbc.queryForObject("SELECT date_of_birth FROM patients WHERE id = ?", LocalDate.class, id);
        input.refused(PUT, "/api/patients/" + id, tokens.nurse(), with(PATIENT, "dateOfBirth", "\"1700-05-01\""), "nobody is older");
        input.refused(PUT, "/api/patients/" + id, tokens.nurse(), with(PATIENT, "guardianPatientId", "" + id), "cannot be their own guardian");
        assertThat(jdbc.queryForObject("SELECT date_of_birth FROM patients WHERE id = ?", LocalDate.class, id)).isEqualTo(born);
        input.refused(PUT, "/api/patients/abc", tokens.nurse(), json(PATIENT), "Id must be a number");
    }

    private String checkIn(String born, LocalDate arrival, LocalDate departure) {
        return """
                {"roomId":"CB-377","arrivalDate":"%s","departureDate":"%s",
                 "guest":{"fullName":"Ola Nowak","passportNumber":"PL8801299","dateOfBirth":"%s","sex":"FEMALE","nationality":"Polish",
                          "phone":"+48 501234599"}}""".formatted(arrival, departure, born);
    }

    @Test
    void theHotelRefusesTheSameMistakes() throws Exception {
        String url = "/api/hotel/check-in";
        input.refused(POST, url, tokens.hotel(), checkIn("1700-05-01", TODAY, TODAY.plusDays(5)), "nobody is older than 120 years");
        input.refused(POST, url, tokens.hotel(), checkIn("1988-04-02", TODAY, TODAY.plusYears(90)), "check the departure date");
        input.refused(POST, url, tokens.hotel(), checkIn("1988-04-02", TODAY.minusYears(300), TODAY.plusDays(5)), "arrival date");
        input.refused(POST, url, tokens.hotel(), checkIn("1988-04-02", TODAY, TODAY.plusDays(400)), "not longer than one year");
        input.refused(POST, url, tokens.hotel(), checkIn("1988-04-02", TODAY, TODAY.minusDays(1)), "departure date is in the past");
        assertThat(input.status(POST, url, tokens.hotel(), checkIn("1988-04-02", TODAY, TODAY.plusDays(5)))).isEqualTo(200);
        input.refused(POST, "/api/hotel/rooms/CB-377/departure", tokens.hotel(),
                "{\"departureDate\":\"" + TODAY.plusYears(1).plusDays(9) + "\"}", "not longer than one year");
    }

    @Test
    void theGuestRegisteringInThePortalIsTreatedTheSame() throws Exception {
        Portal portal = new Portal(mvc, tokens);
        String login = portal.checkIn("CB-378", """
                {"fullName":"Giulia Conti","passportNumber":"IT5501299","dateOfBirth":"1990-02-03","sex":"FEMALE","nationality":"Italian",
                 "phone":"+39 3471234599"}""");
        String url = "/api/room/guests/" + portal.ref(login, "Giulia Conti") + "/register";
        long before = patients();
        input.refused(POST, url, login, Portal.details("1700-05-01", "IT5501299", "2468"), "nobody is older than 120 years");
        input.refused(POST, url, login, Portal.details(TODAY.plusDays(1).toString(), "IT5501299", "2468"), "cannot be in the future");
        input.refused(POST, url, login, Portal.details("1990-02-03", "IT5501299", "12"), "PIN must have 4 to 8 digits");
        input.refused(POST, url, login, Portal.details("1990-02-03", "IT5501299", "abcd"), "PIN must have 4 to 8 digits");
        input.refused(POST, url, login, Portal.details("1990-02-03", "IT5501299\",\"departureDate\":\"2199-01-01", "2468"), "check the departure date");
        assertThat(patients()).isEqualTo(before);
        assertThat(input.status(POST, url, login, Portal.details("1990-02-03", "IT5501299", "2468"))).isEqualTo(201);
    }
}
