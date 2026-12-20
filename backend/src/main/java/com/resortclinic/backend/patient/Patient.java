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

    /** Set when staff confirmed this record is the same person as another one (V27, gap G1); hidden from lists. */
    @Column(name = "merged_into_id")
    private Long mergedIntoId;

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
        this.passportNumber = normalPassport(r.passportNumber());
        this.noPassportReason = passportNumber != null || r.noPassportReason() == null || r.noPassportReason().isBlank()
                ? null : r.noPassportReason().trim();
    }

    /** "c 0x 12-345" -> "C0X12345": the same passport always looks the same. */
    public static String normalPassport(String passport) {
        if (passport == null || passport.isBlank()) return null;
        return passport.replaceAll("[\\s-]", "").toUpperCase();
    }

    /** Like update, but the hotel's stay data (type, hotel, room, arrival, departure) is kept as it is. */
    public void updateKeepingHotelStay(PatientRequest r) {
        Type type = patientType;
        String place = placeOfStay;
        String roomNow = room;
        LocalDate arrival = arrivalDate;
        LocalDate departure = departureDate;
        update(r);
        patientType = type;
        placeOfStay = place;
        room = roomNow;
        arrivalDate = arrival;
        departureDate = departure;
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

    /**
     * The hotel checked the guest in, changed the stay or registered an employee (owner: Menna):
     * where the person stays and until when. Contact details the hotel leaves empty keep what the clinic has;
     * the medical fields (allergies, diseases, medicines) are never touched by the hotel.
     */
    public void updateFromHotel(Type type, String placeOfStay, String room, LocalDate arrival, LocalDate departure,
                                String phone, String address, String nationality, String language, String passportNumber,
                                String noPassportReason) {
        this.patientType = type;
        this.placeOfStay = placeOfStay;
        this.room = room;
        this.arrivalDate = arrival;
        this.departureDate = departure;
        if (phone != null && !phone.isBlank()) this.phone = phone.trim();
        if (address != null && !address.isBlank()) this.address = address.trim();
        if (nationality != null && !nationality.isBlank()) this.nationality = nationality.trim();
        if (language != null && !language.isBlank()) this.language = language;
        if (passportNumber != null && !passportNumber.isBlank()) {
            this.passportNumber = normalPassport(passportNumber);
            this.noPassportReason = null;
        } else if (this.passportNumber == null && noPassportReason != null && !noPassportReason.isBlank()) {
            this.noPassportReason = noPassportReason.trim();
        }
    }

    /** The hotel changed the departure day (stay extended, or the guest left early). */
    public void changeDeparture(LocalDate departure) {
        this.departureDate = departure;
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
    public Long getMergedIntoId() { return mergedIntoId; }
    public void mergeInto(Long keptId) { this.mergedIntoId = keptId; }
    public String getLanguage() { return language; }
    public String getPassportNumber() { return passportNumber; }
    public String getNoPassportReason() { return noPassportReason; }
    public LocalDate getArrivalDate() { return arrivalDate; }
    public LocalDate getDepartureDate() { return departureDate; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
