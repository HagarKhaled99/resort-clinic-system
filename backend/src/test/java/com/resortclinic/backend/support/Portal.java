package com.resortclinic.backend.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

/** The steps of a guest in the tests: hotel check-in, room login, registration at the clinic with an own PIN. */
public final class Portal {

    private static final LocalDate TODAY = LocalDate.now();

    /** A registered person: their clinic record and the token they read with (null for a child). */
    public record Person(long patientId, String identity) {
    }

    private final MockMvc mvc;
    private final TestTokens tokens;

    public Portal(MockMvc mvc, TestTokens tokens) {
        this.mvc = mvc;
        this.tokens = tokens;
    }

    /** The hotel checks these people in (JSON objects) and the room login is opened. Returns its Authorization header. */
    public String checkIn(String room, String... people) throws Exception {
        String companions = String.join(",", List.of(people).subList(1, people.length));
        mvc.perform(post("/api/hotel/check-in").header("Authorization", tokens.hotel()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roomId\":\"%s\",\"arrivalDate\":\"%s\",\"departureDate\":\"%s\",\"password\":\"room-pass\",\"guest\":%s,\"companions\":[%s]}"
                        .formatted(room, TODAY, TODAY.plusDays(6), people[0], companions))).andExpect(status().isOk());
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"room-pass\",\"role\":\"patient\"}".formatted(room)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    public String ref(String login, String name) throws Exception {
        String guests = mvc.perform(get("/api/room/guests").header("Authorization", login))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.<List<String>>read(guests, "$[?(@.name == '" + name + "')].ref").get(0);
    }

    public static String details(String dateOfBirth, String passport, String pin) {
        return "{\"dateOfBirth\":\"%s\",\"sex\":\"FEMALE\",\"nationality\":\"Italian\",\"phone\":\"+39 3471234567\",\"email\":\"own@example.com\",\"language\":\"it\",\"passportNumber\":\"%s\"%s}"
                .formatted(dateOfBirth, passport, pin == null ? "" : ",\"pin\":\"" + pin + "\"");
    }

    /** identity = the guardian's token when a child is registered, otherwise null. */
    public ResultActions registerCall(String login, String name, String details, String identity) throws Exception {
        var request = post("/api/room/guests/" + ref(login, name) + "/register").header("Authorization", login)
                .contentType(MediaType.APPLICATION_JSON).content(details);
        if (identity != null) request.header("X-Identity-Token", identity);
        return mvc.perform(request);
    }

    public Person register(String login, String name, String dateOfBirth, String passport, String pin, String identity) throws Exception {
        String body = registerCall(login, name, details(dateOfBirth, passport, pin), identity)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return new Person(JsonPath.<Number>read(body, "$.patientId").longValue(),
                pin == null ? null : JsonPath.read(body, "$.identity.token"));
    }

    public ResultActions verify(String login, String name, String pin) throws Exception {
        return mvc.perform(post("/api/room/guests/" + ref(login, name) + "/identity").header("Authorization", login)
                .contentType(MediaType.APPLICATION_JSON).content("{\"pin\":\"" + pin + "\"}"));
    }
}
