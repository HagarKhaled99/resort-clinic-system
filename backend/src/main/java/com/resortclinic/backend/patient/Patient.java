package com.resortclinic.backend.patient;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One patient record (table "patients", Flyway V4). */
@Entity
@Table(name = "patients")
public class Patient {

    public enum Sex { FEMALE, MALE }

    /** Hotel guest or staff (used in the monthly statistics). */
    public enum Type { GUEST, STAFF, NON_GUEST } // NON_GUEST: staying nearby, no hotel room (Flyway V16)

    /**
     * Structured allergy status (Flyway V27, gap G5): UNKNOWN = never asked; NO_KNOWN_ALLERGIES = asked, none;
     * DOCUMENTED = the allergies text lists them. The DSS never reads an empty allergies field as "no allergies".
     */
    public enum AllergyStatus { UNKNOWN, NO_KNOWN_ALLERGIES, DOCUMENTED }

    private static final java.util.Set<String> NO_ALLERGY_WORDS = java.util.Set.of("none", "no", "nil", "nka", "nkda",
            "no known allergies", "no known drug allergies", "no allergies");

    /** The status an allergies text means when nobody chose one (old records, intake forms). */
    public static AllergyStatus allergyStatusOf(String allergies) {
        if (allergies == null || allergies.isBlank()) return AllergyStatus.UNKNOWN;
        return NO_ALLERGY_WORDS.contains(allergies.trim().toLowerCase()) ? AllergyStatus.NO_KNOWN_ALLERGIES : AllergyStatus.DOCUMENTED;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "date_of_birth", nullable = false)
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private Sex sex;

    @Column(nullable = false)
    private String nationality;

    private String phone;
    private String address;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "patient_type", nullable = false)
    private Type patientType = Type.GUEST;

    @Column(name = "place_of_stay")
    private String placeOfStay;

    private String room;
    private String allergies;

    @Column(name = "chronic_diseases")
    private String chronicDiseases;

    @Column(name = "current_medicines")
    private String currentMedicines;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "allergy_status", nullable = false)
    private AllergyStatus allergyStatus = AllergyStatus.UNKNOWN;

    /** The guest's own portal PIN (BCrypt) – identity check inside a shared room login (V27, gap G2). */
    @Column(name = "portal_pin_hash")
    private String portalPinHash;

    /** One-time code for a new PIN, given by the clinic (V38): BCrypt hash and end of validity. */
    private String pinCodeHash;
    private LocalDateTime pinCodeExpiresAt;
    @Column(name = "pin_failed_tries", nullable = false)
    private int pinFailedTries;
    private LocalDateTime pinLockedUntil;
    /** Forgot the PIN and has no e-mail: waits for the nurse (V50). */
    private LocalDateTime pinHelpRequestedAt;

    /** The patient's own e-mail, given to the clinic (V38): where a new PIN code goes. */
    private String email;

    /** Children: the parent or guardian, also a clinic patient (V38). */
    private Long guardianPatientId;

    /** Set when staff confirmed this record is the same person as another one (V27, gap G1); hidden from lists. */
    @Column(name = "merged_into_id")
    private Long mergedIntoId;

    /** Added by mistake (V53): not listed any more, nothing is deleted, staff can bring it back. */
    private LocalDateTime hiddenAt;
    private Long hiddenBy;
    private String hiddenReason;

    /** Language of the intake form (en, ar, de, it, ru, pl). */
    private String language;

    /** Passport or national ID number, capitals without spaces (V21). */
    private String passportNumber;

    /** Registered without a passport / ID (the no-passport exception, V22): why. NULL = has a passport number. */
    private String noPassportReason;

    @Column(name = "arrival_date")
    private LocalDate arrivalDate;

    @Column(name = "departure_date")
    private LocalDate departureDate;

    /** Travel company and tour guide telephone (V51). */
    private String travelCompany;
    private String tourGuidePhone;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Patient() {
        // for JPA
    }

    public Patient(PatientRequest request) {
        update(request);
    }

    /** Copies the editable fields from a create / edit request. */
    public final void update(PatientRequest r) {
        this.fullName = r.fullName().trim();
        this.dateOfBirth = r.dateOfBirth();
        this.sex = Sex.valueOf(r.sex().trim().toUpperCase());
        this.nationality = r.nationality().trim();
        this.phone = r.phone();
        this.address = r.address();
        this.patientType = r.patientType() == null ? Type.GUEST : Type.valueOf(r.patientType().trim().toUpperCase());
        this.placeOfStay = r.placeOfStay();
        this.room = r.room();
        this.allergies = r.allergies();
        this.allergyStatus = r.allergyStatus() == null || r.allergyStatus().isBlank()
                ? allergyStatusOf(r.allergies()) : AllergyStatus.valueOf(r.allergyStatus().trim().toUpperCase());
        this.chronicDiseases = r.chronicDiseases();
        this.currentMedicines = r.currentMedicines();
        this.language = r.language();
        this.arrivalDate = r.arrivalDate();
        this.departureDate = r.departureDate();
        this.travelCompany = r.travelCompany();
        this.tourGuidePhone = r.tourGuidePhone();
        this.passportNumber = normalPassport(r.passportNumber());
        this.noPassportReason = passportNumber != null || r.noPassportReason() == null || r.noPassportReason().isBlank()
                ? null : r.noPassportReason().trim();
        if (r.email() != null) this.email = r.email().isBlank() ? null : r.email().trim().toLowerCase();
        if (r.guardianPatientId() != null) this.guardianPatientId = r.guardianPatientId();
    }

    /** Under 18 on that day, by the clinic's own record. */
    public boolean isChildOn(LocalDate day) {
        return dateOfBirth.plusYears(18).isAfter(day);
    }

    /** "SR-214" for room 214 of the Sunrise Resort. */
    public String fullRoom() {
        return com.resortclinic.backend.exchange.ResortPlaces.fullRoom(placeOfStay, room);
    }

    /** "c 0x 12-345" -> "C0X12345": the same passport always looks the same. */
    public static String normalPassport(String passport) {
        if (passport == null || passport.isBlank()) return null;
        return passport.replaceAll("[\\s-]", "").toUpperCase();
    }

    /** Saves the allergy / chronic disease / medicine answers of an intake form into the record. */
    public void applyIntakeAnswers(String allergies, String chronicDiseases, String currentMedicines) {
        if (allergies != null) {
            this.allergies = allergies;
            this.allergyStatus = allergyStatusOf(allergies);
        }
        if (chronicDiseases != null) this.chronicDiseases = chronicDiseases;
        if (currentMedicines != null) this.currentMedicines = currentMedicines;
    }

    /** Age is never stored (TA comment 3) – always calculated from the date of birth. */
    public int ageOn(LocalDate day) {
        return Period.between(dateOfBirth, day).getYears();
    }

    public Long getId() { return id; }
    public String getFullName() { return fullName; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public Sex getSex() { return sex; }
    public String getNationality() { return nationality; }
    public String getPhone() { return phone; }
    public String getAddress() { return address; }
    public Type getPatientType() { return patientType; }
    public String getPlaceOfStay() { return placeOfStay; }
    public String getRoom() { return room; }
    public String getAllergies() { return allergies; }
    public String getChronicDiseases() { return chronicDiseases; }
    public String getCurrentMedicines() { return currentMedicines; }
    public AllergyStatus getAllergyStatus() { return allergyStatus; }
    public String getPortalPinHash() { return portalPinHash; }
    public void setPortalPinHash(String hash) { this.portalPinHash = hash; }
    public String getPinCodeHash() { return pinCodeHash; }
    public LocalDateTime getPinCodeExpiresAt() { return pinCodeExpiresAt; }
    public void setPinCode(String hash, LocalDateTime expiresAt) {
        this.pinCodeHash = hash;
        this.pinCodeExpiresAt = expiresAt;
    }
    public LocalDateTime getPinHelpRequestedAt() { return pinHelpRequestedAt; }
    public void setPinHelpRequestedAt(LocalDateTime at) { this.pinHelpRequestedAt = at; }
    public LocalDateTime getPinLockedUntil() { return pinLockedUntil; }

    /** A wrong try: the fifth in a row locks the person for 15 minutes. */
    public void pinFailed(LocalDateTime now, int maxTries, int lockMinutes) {
        if (pinLockedUntil != null && now.isAfter(pinLockedUntil)) pinFailedTries = 0;
        pinFailedTries++;
        pinLockedUntil = pinFailedTries >= maxTries ? now.plusMinutes(lockMinutes) : null;
    }

    public void pinSucceeded() {
        pinFailedTries = 0;
        pinLockedUntil = null;
    }

    public String getEmail() { return email; }
    void setEmailFrom(Patient other) { this.email = other.email; }
    public Long getGuardianPatientId() { return guardianPatientId; }
    public void setGuardianPatientId(Long id) { this.guardianPatientId = id; }
    public boolean isHidden() { return hiddenAt != null; }
    public LocalDateTime getHiddenAt() { return hiddenAt; }
    public String getHiddenReason() { return hiddenReason; }

    public void hide(String reason, Long userId) {
        hiddenAt = LocalDateTime.now();
        hiddenBy = userId;
        hiddenReason = reason;
    }

    public void restore() {
        hiddenAt = null;
        hiddenBy = null;
        hiddenReason = null;
    }

    public Long getMergedIntoId() { return mergedIntoId; }
    public void mergeInto(Long keptId) { this.mergedIntoId = keptId; }
    public String getLanguage() { return language; }
    public String getPassportNumber() { return passportNumber; }
    public String getNoPassportReason() { return noPassportReason; }
    public LocalDate getArrivalDate() { return arrivalDate; }
    public LocalDate getDepartureDate() { return departureDate; }
    public String getTravelCompany() { return travelCompany; }
    public String getTourGuidePhone() { return tourGuidePhone; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
