package com.resortclinic.backend.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;

import com.resortclinic.backend.auth.TokenService;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;

/**
 * Shared test helper (owner: Hagar): makes an "Authorization" header value for the demo users.
 * The doctor and nurse exist in the database (Flyway V2), so endpoints that look up the
 * current user work. Usage in a test class:
 *
 *   @SpringBootTest @AutoConfigureMockMvc @Import(TestTokens.class)
 *   ...
 *   @Autowired TestTokens tokens;
 *   mockMvc.perform(get("/api/patients").header("Authorization", tokens.doctor()))
 */
@TestComponent
public class TestTokens {

    @Autowired
    private TokenService tokenService;

    @Autowired(required = false)
    private com.resortclinic.backend.user.UserRepository users;

    @Autowired(required = false)
    private com.resortclinic.backend.portal.PatientStayRepository links;

    public String doctor() {
        return bearer("doctor", "Dr. Mina", Role.DOCTOR);
    }

    public String nurse() {
        return bearer("nurse", "Nurse Mona Ali", Role.NURSE);
    }

    /** The hotels' system account (Flyway V12). */
    public String hotel() {
        return bearer("hotel", "Hotel front desk", Role.HOTEL);
    }

    /** A token for any username/role (the user must exist in the database if the endpoint looks it up). */
    public String bearer(String username, String fullName, Role role) {
        // the real account when it exists: a token carries a fingerprint of the account's current password
        User user = users == null ? null : users.findByUsername(username).orElse(null);
        return "Bearer " + tokenService.createToken(user != null ? user : new User(fullName, username, "-", role));
    }

    /**
     * A resort employee's portal login, already registered at the clinic as this patient (Authorization header).
     * One person behind the login, so writing (booking, intake form) needs no PIN.
     */
    public String employee(String name, String username, Long patientId) {
        User account = users.saveAndFlush(User.employeeAccount(name, username, "-"));
        links.saveAndFlush(new com.resortclinic.backend.portal.PatientStay("EMP-" + account.getId(), patientId, null, "Staff housing", null));
        return bearer(username, name, Role.PATIENT);
    }

    @Autowired(required = false)
    private com.resortclinic.backend.portal.PortalIdentityService identityService;
    @Autowired(required = false)
    private com.resortclinic.backend.patient.PatientRepository patients;
    @Autowired(required = false)
    private org.springframework.security.crypto.password.PasswordEncoder passwords;

    /** The X-Identity-Token of a login made with {@link #employee}: the person has set a PIN and entered it. */
    public String identityOf(String username) {
        User account = users.findByUsername(username).orElseThrow();
        String ref = "EMP-" + account.getId();
        var patient = patients.findById(links.findByGuestRef(ref).orElseThrow().getPatientId()).orElseThrow();
        patient.setPortalPinHash(passwords.encode("2468"));
        patients.saveAndFlush(patient);
        return identityService.verify(account, ref, "2468").token();
    }
}
