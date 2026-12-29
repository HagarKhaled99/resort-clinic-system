package com.resortclinic.backend.validation;

import static com.resortclinic.backend.validation.WrongInput.json;
import static com.resortclinic.backend.validation.WrongInput.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.support.TestTokens;

/** Typing mistakes in the clinic's own forms: visit, measurements, prescription, stock, follow-up, statistics. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class WrongClinicInputTests {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestTokens tokens;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private jakarta.persistence.EntityManager database;
    private WrongInput input;
    private Long patient;

    @BeforeEach
    void setUp() {
        input = new WrongInput(mvc);
        patient = jdbc.queryForObject("SELECT MIN(id) FROM patients", Long.class);
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    private String visit(String part) {
        return "{\"patientId\":" + patient + ",\"mainComplaints\":[\"Cough\"]," + part + "}";
    }

    /** The same limits for the nurse's measurement and the doctor's visit. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "\"temperature\":386      | Temperature must be at most 44",
            "\"temperature\":-5       | Temperature must be at least 30",
            "\"temperature\":\"hot\"  | Temperature must be a number",
            "\"weight\":0             | Weight must be at least 1",
            "\"weight\":7200          | Weight must be at most 300",
            "\"pulse\":0              | Pulse must be at least 20",
            "\"pulse\":999            | Pulse must be at most 250",
            "\"spo2\":101             | Oxygen saturation must be at most 100",
            "\"respiratoryRate\":-1   | Respiratory rate must be at least 5",
            "\"systolic\":1200        | Upper blood pressure must be at most 260",
            "\"systolic\":80,\"diastolic\":120  | upper value must be higher than the lower",
            "\"systolic\":90,\"diastolic\":90   | upper value must be higher than the lower",
            "\"consciousness\":\"Z\"  | Consciousness must be A, C, V, P or U"})
    void measurementsThatCannotBeTrue(String typed, String message) throws Exception {
        long visits = count("encounters");
        long recordings = count("nurse_vital_signs");
        input.refused(POST, "/api/encounters", tokens.doctor(), visit("\"vitalSigns\":{" + typed + "}"), message);
        input.refused(POST, "/api/patients/" + patient + "/vital-signs", tokens.nurse(), "{" + typed + "}", message);
        assertThat(count("encounters")).isEqualTo(visits);
        assertThat(count("nurse_vital_signs")).isEqualTo(recordings);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "\"quantity\":-3       | Quantity must be at least 1",
            "\"quantity\":0        | Quantity must be at least 1",
            "\"quantity\":100000   | Quantity must be at most 10000",
            "\"quantity\":99999999999 | Quantity",
            "\"quantity\":\"two\"  | Quantity must be a number",
            "\"durationDays\":0    | Number of days must be at least 1",
            "\"durationDays\":7000 | Number of days must be at most 365"})
    void aPrescriptionLineThatCannotBeTrue(String typed, String message) throws Exception {
        input.refused(POST, "/api/encounters", tokens.doctor(),
                visit("\"prescriptions\":[{\"name\":\"Paracetamol\",\"dispensed\":false," + typed + "}]"), message);
    }

    @Test
    void theRestOfAVisit() throws Exception {
        input.refused(POST, "/api/encounters", tokens.doctor(), visit("\"gestationWeeks\":90"), "Pregnancy week must be at most 45");
        input.refused(POST, "/api/encounters", tokens.doctor(), visit("\"followUp\":{\"date\":\"" + TODAY.minusDays(1)
                + "\",\"time\":\"09:00\",\"reason\":\"Check\"}"), "date is in the past");
        input.refused(POST, "/api/encounters", tokens.doctor(), visit("\"followUp\":{\"date\":\"" + TODAY.plusYears(100)
                + "\",\"time\":\"09:00\",\"reason\":\"Check\"}"), "more than one year from now");
        input.refused(POST, "/api/encounters", tokens.doctor(), "{\"mainComplaints\":[\"Cough\"]}", "Patient id is missing");
        input.refused(POST, "/api/encounters", tokens.doctor(), "{\"patientId\":" + patient + "}", "at least one main complaint");
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "\"1700-05-01\" | \"09:00\" | date is in the past",
            "\"2199-05-01\" | \"09:00\" | more than one year from now",
            "\"2027-02-30\" | \"09:00\" | Date is not a real date",
            "\"TOMORROW\"   | \"03:00\" | clinic hours",
            "\"TOMORROW\"   | \"25:00\" | Time is not a real date or time",
            "null           | \"09:00\" | Date is missing"})
    void aFollowUpAtAnImpossibleTime(String date, String time, String message) throws Exception {
        long before = count("follow_ups");
        String body = json(Map.of("patientId", "" + patient, "date", date.replace("TOMORROW", TODAY.plusDays(1).toString()), "time", time, "reason", "\"Check\""));
        input.refused(POST, "/api/follow-ups", tokens.nurse(), body, message);
        assertThat(count("follow_ups")).isEqualTo(before);
    }

    private static final Map<String, String> DELIVERY = Map.of("name", "\"Test Syrup\"", "type", "\"Syrup\"", "batchNumber", "\"TS-1\"",
            "quantity", "20", "expiry", "\"" + YearMonth.now().plusYears(2) + "\"");

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "quantity    | -5            | Quantity must be at least 1",
            "quantity    | 5000000       | Quantity must be at most 100000",
            "quantity    | null          | Quantity is missing",
            "minQuantity | -1            | Minimum stock must be at least 0",
            "expiry      | \"2027-13\"   | must look like 2027-05",
            "expiry      | \"next year\" | must look like 2027-05",
            "expiry      | \"1700-05\"   | already over or more than ten years away",
            "expiry      | \"2199-05\"   | already over or more than ten years away",
            "name        | \"\"          | Name is missing",
            "batchNumber | \"  \"        | Batch number is missing",
            "type        | \"Chocolate\" | Type"})
    void aDeliveryThatCannotBeTrue(String field, String typed, String message) throws Exception {
        long before = count("medications");
        input.refused(POST, "/api/medications", tokens.nurse(), with(DELIVERY, field, typed), message);
        assertThat(count("medications")).isEqualTo(before);
    }

    @Test
    void stockCorrections() throws Exception {
        assertThat(input.status(POST, "/api/medications", tokens.nurse(), json(DELIVERY))).isBetween(200, 201);
        Long batch = jdbc.queryForObject("SELECT id FROM medication_batches WHERE batch_number = 'TS-1'", Long.class);
        String url = "/api/medications/batches/" + batch + "/adjust";
        input.refused(POST, url, tokens.nurse(), "{\"quantityChange\":-5,\"reason\":\" \"}", "Reason is missing");
        input.refused(POST, url, tokens.nurse(), "{\"quantityChange\":2000000000,\"reason\":\"Found\"}", "at most 100000");
        assertThat(input.status(POST, url, tokens.nurse(), "{\"quantityChange\":-21,\"reason\":\"Broken\"}")).as("more than there is").isEqualTo(409);
        database.flush();
        assertThat(jdbc.queryForObject("SELECT quantity FROM medication_batches WHERE id = ?", Integer.class, batch)).isEqualTo(20);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-13", "2026-00", "december", "1/2026"})
    void aMonthThatDoesNotExist(String month) throws Exception {
        for (String url : new String[] {"/api/statistics/monthly?month=", "/api/statistics/rooms?month="}) {
            input.refused(GET, url + month, tokens.doctor(), null, "Month is not a real date or time");
        }
        input.refused(GET, "/api/hotel/statistics?month=" + month, tokens.hotel(), null, "Month is not a real date or time");
    }

    @Test
    void wrongValuesInTheAddress() throws Exception {
        input.refused(GET, "/api/encounters?date=1700-99-99", tokens.doctor(), null, "Date is not a real date");
        input.refused(GET, "/api/encounters?from=2020-01-01&to=2026-01-01", tokens.doctor(), null, "range of at most one year");
        assertThat(input.status(GET, "/api/patients/999999", tokens.doctor(), null)).isEqualTo(404);
    }

    @Test
    void theIntakeFormIsNotSignedInTheFuture() throws Exception {
        input.refused(POST, "/api/patients/" + patient + "/intake-forms", tokens.nurse(),
                "{\"language\":\"en\",\"sex\":\"FEMALE\",\"signedDate\":\"" + TODAY.plusDays(2) + "\",\"answers\":{\"1\":{\"value\":\"no\"}}}",
                "cannot be in the future");
    }
}
