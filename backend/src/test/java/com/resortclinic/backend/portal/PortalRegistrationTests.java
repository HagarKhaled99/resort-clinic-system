package com.resortclinic.backend.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.Portal;
import com.resortclinic.backend.support.TestTokens;

/**
 * Hotel / clinic separation (doctor's feedback Dec 2026): the clinic learns only the name and the room of a guest; the
 * person becomes a patient by registering with their own details – in the portal, or with the nurse.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class PortalRegistrationTests {

    private static final LocalDate TODAY = LocalDate.now();
    private static final String CHILD_DOB = TODAY.minusYears(7).toString();
    private static final String MOTHER = """
            {"fullName":"Sofia Bianchi","passportNumber":"IT8805031","dateOfBirth":"1988-05-03","sex":"FEMALE","nationality":"Italian","phone":"+39 3471234567","language":"it"}""";
    private static final String FATHER = """
            {"fullName":"Marco Bianchi","passportNumber":"IT8601201","dateOfBirth":"1986-01-20","sex":"MALE","nationality":"Italian","language":"it"}""";
    private static final String CHILD = """
            {"fullName":"Giulia Bianchi","passportNumber":"IT1907001","dateOfBirth":"%s","sex":"FEMALE","nationality":"Italian"}""".formatted(CHILD_DOB);

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;

    private Portal portal;
    private String room;

    @BeforeEach
    void theFamilyChecksIn() throws Exception {
        portal = new Portal(mockMvc, tokens);
        room = portal.checkIn("SR-121", MOTHER, FATHER, CHILD);
    }

    private long patients() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class);
    }

    @Test
    void theClinicGetsTheNameAndTheRoomAndNothingElse() throws Exception {
        String portalView = mockMvc.perform(get("/api/room/guests").header("Authorization", room))
                .andExpect(jsonPath("$[0].name").value("Sofia Bianchi")) // the main guest first
                .andExpect(jsonPath("$[0].room").value("SR-121"))
                .andExpect(jsonPath("$[0].registered").value(false))
                .andReturn().getResponse().getContentAsString();
        String nurseView = mockMvc.perform(get("/api/rooms/sr 121/guests").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3)).andReturn().getResponse().getContentAsString();
        for (String view : new String[] {portalView, nurseView}) {
            assertThat(view).doesNotContain("1988").doesNotContain("IT8805031").doesNotContain("3471234567").doesNotContain("Italian");
        }
        java.util.Map<String, Object> guest = JsonPath.read(nurseView, "$[0]");
        assertThat(guest.keySet()).containsExactlyInAnyOrder("ref", "name", "room", "patientId");
        mockMvc.perform(get("/api/rooms/SR-121/guests").header("Authorization", tokens.hotel())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/rooms/SR-999/guests").header("Authorization", tokens.nurse())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/patients").param("q", "Bianchi").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$").isEmpty()); // nobody is a patient yet
    }

    @Test
    void anAdultRegistersWithTheirOwnDetailsAndChoosesAPin() throws Exception {
        long before = patients();
        String noPin = Portal.details("1988-05-03", "IT8805031", null);
        portal.registerCall(room, "Sofia Bianchi", noPin.replace("own@example.com", ""), null).andExpect(status().isBadRequest());
        Portal.Person sofia = portal.register(room, "Sofia Bianchi", "1988-05-03", "IT8805031", "2719", null);
        assertThat(patients()).isEqualTo(before + 1);
        mockMvc.perform(get("/api/patients/me").header("Authorization", room).header("X-Patient-Id", sofia.patientId())
                        .header("X-Identity-Token", sofia.identity()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Sofia Bianchi"))
                .andExpect(jsonPath("$.placeOfStay").value("Sunrise Resort"))
                .andExpect(jsonPath("$.room").value("121"));
        portal.registerCall(room, "Sofia Bianchi", Portal.details("1988-05-03", "IT8805031", "9999"), null).andExpect(status().isConflict());
    }

    /** Never matched by name + room (or anything typed in the portal): a new empty record, and the staff compare the two. */
    @Test
    void aRecordThatLooksTheSameIsNeverOpenedOnlyReviewed() throws Exception {
        String hotelIvan = "{\"fullName\":\"Ivan Petrov\",\"passportNumber\":\"RU7401234\",\"dateOfBirth\":\"1974-07-02\",\"sex\":\"MALE\",\"nationality\":\"Russian\",\"phone\":\"+7 9123456677\"}";
        String login = portal.checkIn("CB-108", hotelIvan);
        Long known = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        Portal.Person ivan = portal.register(login, "Ivan Petrov", "1974-07-02", "RU7401234", "2719", null);
        assertThat(ivan.patientId()).isNotEqualTo(known);
        mockMvc.perform(get("/api/patients/me").header("Authorization", login).header("X-Identity-Token", ivan.identity()))
                .andExpect(jsonPath("$.chronicDiseases").doesNotExist()); // no medical data of the known Ivan
        mockMvc.perform(get("/api/patients/" + known).header("Authorization", login)).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM patient_identity_reviews WHERE status = 'OPEN'", Long.class)).isPositive();
    }

    @Test
    void aChildIsRegisteredByAParentWhoShowedWhoTheyAreAndOnlyThatParentReadsIt() throws Exception {
        String child = Portal.details(CHILD_DOB, "IT1907001", null);
        portal.registerCall(room, "Giulia Bianchi", child, null).andExpect(status().isForbidden()); // nobody has proved anything
        Portal.Person sofia = portal.register(room, "Sofia Bianchi", "1988-05-03", "IT8805031", "2719", null);
        Portal.Person giulia = portal.register(room, "Giulia Bianchi", CHILD_DOB, "IT1907001", null, sofia.identity());
        Portal.Person marco = portal.register(room, "Marco Bianchi", "1986-01-20", "IT8601201", "3344", null);

        String booking = "{\"date\":\"%s\",\"time\":\"18:30\",\"reason\":\"Ear ache since last night\"}".formatted(TODAY.plusDays(1));
        mockMvc.perform(post("/api/appointments").header("Authorization", room).contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isBadRequest()); // several people: for whom?
        mockMvc.perform(post("/api/appointments").header("Authorization", room).header("X-Patient-Id", giulia.patientId())
                        .contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.patientId").value(giulia.patientId()));

        mockMvc.perform(get("/api/appointments/mine").header("Authorization", room)).andExpect(jsonPath("$").isEmpty()); // no PIN, nothing
        mockMvc.perform(get("/api/appointments/mine").header("Authorization", room).header("X-Identity-Token", sofia.identity()))
                .andExpect(jsonPath("$[0].patientId").value(giulia.patientId()));
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room).header("X-Identity-Token", sofia.identity()))
                .andExpect(jsonPath("$.length()").value(2));
        // the father is another adult and not the guardian on the clinic's record
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room).header("X-Identity-Token", marco.identity()))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].fullName").value("Marco Bianchi"));
        mockMvc.perform(get("/api/appointments/mine").header("Authorization", room).header("X-Identity-Token", marco.identity()))
                .andExpect(jsonPath("$").isEmpty());

        Long anna = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Anna Müller'", Long.class);
        mockMvc.perform(post("/api/appointments").header("Authorization", room).header("X-Patient-Id", anna.toString())
                .contentType(MediaType.APPLICATION_JSON).content(booking)).andExpect(status().isForbidden()); // not in this room
    }

    @Test
    void theGuestGivesTheTravelDetailsOfThePaperForm() throws Exception {
        String details = Portal.details("1988-05-03", "IT8805031", "2719").replace("}", ",\"address\":\"Via Roma 1, Milano\",\"arrivalDate\":\"%s\",\"departureDate\":\"%s\",\"travelCompany\":\"Sun Tours\",\"tourGuidePhone\":\"+20 1001234567\"}");
        portal.registerCall(room, "Sofia Bianchi", details.formatted(TODAY, TODAY.minusDays(1)), null).andExpect(status().isBadRequest());
        String body = portal.registerCall(room, "Sofia Bianchi", details.formatted(TODAY.minusDays(2), TODAY.plusDays(3)), null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        mockMvc.perform(get("/api/patients/" + JsonPath.read(body, "$.patientId")).header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$.address").value("Via Roma 1, Milano")).andExpect(jsonPath("$.arrivalDate").value(TODAY.minusDays(2).toString()))
                .andExpect(jsonPath("$.travelCompany").value("Sun Tours")).andExpect(jsonPath("$.tourGuidePhone").value("+20 1001234567"));
    }

    @Test
    void theNurseRegistersAWalkInAndConnectsTheRoom() throws Exception {
        String guests = mockMvc.perform(get("/api/rooms/SR-121/guests").header("Authorization", tokens.nurse()))
                .andReturn().getResponse().getContentAsString();
        String ref = JsonPath.<java.util.List<String>>read(guests, "$[?(@.name == 'Marco Bianchi')].ref").get(0);
        Number id = JsonPath.read(mockMvc.perform(post("/api/patients").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"fullName":"Marco Bianchi","dateOfBirth":"1986-01-20","sex":"MALE","nationality":"Italian","passportNumber":"IT8601201",
                                 "patientType":"GUEST","placeOfStay":"Sunrise Resort","room":"121","email":"marco@example.com"}"""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String link = "{\"ref\":\"" + ref + "\"}";
        mockMvc.perform(post("/api/patients/" + id + "/room-link").header("Authorization", tokens.hotel())
                .contentType(MediaType.APPLICATION_JSON).content(link)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/patients/" + id + "/room-link").header("Authorization", tokens.nurse())
                .contentType(MediaType.APPLICATION_JSON).content(link)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/patients/" + id + "/portal-access").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$.active").value(true)).andExpect(jsonPath("$.room").value("SR-121"))
                .andExpect(jsonPath("$.pinSet").value(false));
        Long anna = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Anna Müller'", Long.class);
        mockMvc.perform(post("/api/patients/" + anna + "/room-link").header("Authorization", tokens.nurse())
                .contentType(MediaType.APPLICATION_JSON).content(link)).andExpect(status().isConflict()); // he is somebody else already
    }

    /** An emergency needs no registration and no PIN: the clinic gets the name and the room. */
    @Test
    void anUnregisteredGuestReportsAnEmergencyWithNameAndRoomOnly() throws Exception {
        long before = patients();
        String report = "{\"type\":\"Breathing difficulty\",\"location\":\"Room SR-121\"%s}";
        mockMvc.perform(post("/api/emergencies").header("Authorization", room).contentType(MediaType.APPLICATION_JSON)
                        .content(report.formatted(",\"guestRef\":\"" + portal.ref(room, "Marco Bianchi") + "\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reportedBy").value("Marco Bianchi"))
                .andExpect(jsonPath("$.reporterPatientId").doesNotExist())
                .andExpect(jsonPath("$.trackingKey").isNotEmpty());
        mockMvc.perform(post("/api/emergencies").header("Authorization", room).contentType(MediaType.APPLICATION_JSON)
                        .content(report.formatted(""))) // nobody chosen: still accepted, under the login's name
                .andExpect(status().isCreated()).andExpect(jsonPath("$.reportedBy").value("Sofia Bianchi"));
        assertThat(patients()).isEqualTo(before);
    }

    @Test
    void afterCheckOutTheRoomOpensNothingButTheClinicKeepsTheRecord() throws Exception {
        Portal.Person sofia = portal.register(room, "Sofia Bianchi", "1988-05-03", "IT8805031", "2719", null);
        mockMvc.perform(post("/api/hotel/rooms/SR-121/check-out").header("Authorization", tokens.hotel())).andExpect(status().isOk());
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room).header("X-Identity-Token", sofia.identity()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/patients/" + sofia.patientId()).header("Authorization", tokens.nurse())).andExpect(status().isOk());
        mockMvc.perform(get("/api/patients/" + sofia.patientId() + "/portal-access").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$.active").value(false));
    }
}
