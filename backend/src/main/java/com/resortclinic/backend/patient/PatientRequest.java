package com.resortclinic.backend.patient;

import java.time.LocalDate;

import com.resortclinic.backend.validation.BirthDate;
import com.resortclinic.backend.validation.Plausible;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of POST /api/patients and PUT /api/patients/{id}.
 * There is no "age" field on purpose (TA comment 3) – it comes from dateOfBirth.
 */
public record PatientRequest(
        @NotBlank @Size(max = 100) @Pattern(regexp = Plausible.NAME, message = "Please check the name: it is written with letters, without digits.") String fullName,
        @NotNull @BirthDate LocalDate dateOfBirth,
        @NotBlank @Pattern(regexp = "(?i)FEMALE|MALE", message = "Sex must be FEMALE or MALE") String sex,
        @NotBlank @Size(max = 60) String nationality,
        @Pattern(regexp = "^\\+\\d{1,4} \\d{6,12}$", message = "Phone must look like +20 1001234567")
        String phone,
        @Size(max = 200) String address,
        @Pattern(regexp = "(?i)GUEST|STAFF|NON_GUEST", message = "Patient type must be GUEST, STAFF or NON_GUEST") String patientType,
        @Size(max = 100) String placeOfStay,
        @Size(max = 20) String room,
        @Size(max = 500) String allergies,
        @Size(max = 500) String chronicDiseases,
        @Size(max = 500) String currentMedicines,
        @Pattern(regexp = "en|ar|de|it|ru|pl", message = "Language must be en, ar, de, it, ru or pl") String language,
        LocalDate arrivalDate,
        LocalDate departureDate,
        @Pattern(regexp = Plausible.PASSPORT, message = "Passport / ID number: 5 to 20 letters or digits") String passportNumber,
        @Size(max = 200) String noPassportReason,
        @Pattern(regexp = "(?i)UNKNOWN|NO_KNOWN_ALLERGIES|DOCUMENTED",
                message = "Allergy status must be UNKNOWN, NO_KNOWN_ALLERGIES or DOCUMENTED") String allergyStatus,
        @jakarta.validation.constraints.Email(regexp = Plausible.EMAIL, message = "Please check the e-mail address") @Size(max = 120) String email,
        Long guardianPatientId,
        @Size(max = 100) String travelCompany,
        @Pattern(regexp = "^\\+\\d{1,4} \\d{6,12}$", message = "The tour guide's phone must look like +20 1001234567")
        String tourGuidePhone) {

    /** Without e-mail, guardian and travel details. */
    public PatientRequest(String fullName, LocalDate dateOfBirth, String sex, String nationality, String phone, String address,
                          String patientType, String placeOfStay, String room, String allergies, String chronicDiseases,
                          String currentMedicines, String language, LocalDate arrivalDate, LocalDate departureDate,
                          String passportNumber, String noPassportReason, String allergyStatus) {
        this(fullName, dateOfBirth, sex, nationality, phone, address, patientType, placeOfStay, room, allergies, chronicDiseases,
                currentMedicines, language, arrivalDate, departureDate, passportNumber, noPassportReason, allergyStatus, null, null, null, null);
    }

    /** Without an allergy status (derived from the allergies text). */
    public PatientRequest(String fullName, LocalDate dateOfBirth, String sex, String nationality, String phone, String address,
                          String patientType, String placeOfStay, String room, String allergies, String chronicDiseases,
                          String currentMedicines, String language, LocalDate arrivalDate, LocalDate departureDate,
                          String passportNumber, String noPassportReason) {
        this(fullName, dateOfBirth, sex, nationality, phone, address, patientType, placeOfStay, room, allergies,
                chronicDiseases, currentMedicines, language, arrivalDate, departureDate, passportNumber, noPassportReason, null);
    }

    /** "Documented" needs the allergies themselves (G5). */
    @AssertTrue(message = "Allergy status DOCUMENTED needs the allergies to be listed")
    public boolean isAllergiesListedWhenDocumented() {
        return allergyStatus == null || !allergyStatus.equalsIgnoreCase("DOCUMENTED") || (allergies != null && !allergies.isBlank());
    }

    /** Without the no-passport exception (the callers that never have one). */
    public PatientRequest(String fullName, LocalDate dateOfBirth, String sex, String nationality, String phone, String address,
                          String patientType, String placeOfStay, String room, String allergies, String chronicDiseases,
                          String currentMedicines, String language, LocalDate arrivalDate, LocalDate departureDate,
                          String passportNumber) {
        this(fullName, dateOfBirth, sex, nationality, phone, address, patientType, placeOfStay, room, allergies,
                chronicDiseases, currentMedicines, language, arrivalDate, departureDate, passportNumber, null);
    }

    /** The no-passport exception: without a passport / ID number, a reason and a phone number are needed instead. */
    public static final String PASSPORT_RULE =
            "Enter the passport / ID number – or tick \"No passport / ID\" and give the reason and a phone number.";

    public static boolean passportOrException(String passport, String reason, String phone) {
        if (passport != null && !passport.isBlank()) return true;
        return reason != null && !reason.isBlank() && phone != null && !phone.isBlank();
    }

    @AssertTrue(message = PASSPORT_RULE)
    public boolean isPassportOrException() {
        return passportOrException(passportNumber, noPassportReason, phone);
    }

    /** The stay in order, or the reason why it cannot be true (checked by PatientService; employees live here for years). */
    public String stayProblem(LocalDate today) {
        boolean employee = "STAFF".equalsIgnoreCase(patientType);
        return employee ? null : Plausible.stayProblem(arrivalDate, departureDate, dateOfBirth, today);
    }
}
