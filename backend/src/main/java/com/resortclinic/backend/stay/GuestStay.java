package com.resortclinic.backend.stay;

import java.time.LocalDate;
import java.time.LocalDateTime;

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

/**
 * One person's hotel stay (table guest_stays, Flyway V13 + V20; owner: Menna). Opened at check-in, closed at check-out –
 * never deleted, so every stay stays in the database. A room shared by a family has one row per person (same room
 * login, same dates); children have a guardian (the adult who checked in with them).
 *
 * patientId is NULL while the person has not used the clinic: the clinic does not see hotel guests until they book,
 * send the intake form, report an emergency or come in as a walk-in (RoomGuestService.useClinic). A guest who comes
 * back is the same patient with one more stay.
 */
@Entity
@Table(name = "guest_stays")
public class GuestStay {

    /** HOTEL = checked out by the reception on the departure day, EARLY = before it, AUTOMATIC = by the night job. */
    public enum CheckOutType { HOTEL, EARLY, AUTOMATIC }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** NULL until the person uses the clinic (V20). */
    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "date_of_birth", nullable = false)
    private LocalDate dateOfBirth;

    @Column(nullable = false)
    private String sex;

    @Column(nullable = false)
    private String nationality;

    private String phone;

    /** Optional e-mail given at check-in (V35): where the forgot-password code goes. */
    private String email;

    private String address;

    private String language;

    /** Passport or national ID number as the hotel saw it (V21). */
    private String passportNumber;

    /** Checked in without a passport / ID (the no-passport exception, V22): why. */
    private String noPassportReason;

    /** The guest the room is booked for (gives the phone number); false = a companion. */
    @Column(name = "main_guest", nullable = false)
    private boolean mainGuest = true;

    /** Children: the stay of the parent who checked in with them. */
    @Column(name = "guardian_stay_id")
    private Long guardianStayId;

    /** G2: BCrypt hash of the one-time PIN setup code the reception gave this guest (V29); null once used. */
    @Column(name = "pin_setup_code_hash")
    private String pinSetupCodeHash;

    /** G2: wrong PIN / setup tries in a row, and until when the person is locked (V30 – survives a restart). */
    @Column(name = "pin_failed_tries", nullable = false)
    private int pinFailedTries;

    @Column(name = "pin_locked_until")
    private LocalDateTime pinLockedUntil;

    @Column(name = "room_account_id")
    private Long roomAccountId;

    @Column(nullable = false)
    private String room;

    @Column(nullable = false)
    private String hotel;

    @Column(name = "arrival_date", nullable = false)
    private LocalDate arrivalDate;

    @Column(name = "planned_departure", nullable = false)
    private LocalDate plannedDeparture;

    @Column(name = "checked_in_at", nullable = false)
    private LocalDateTime checkedInAt = LocalDateTime.now();

    @Column(name = "checked_out_at")
    private LocalDateTime checkedOutAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "check_out_type")
    private CheckOutType checkOutType;

    protected GuestStay() {
        // for JPA
    }

    /** The person as the hotel registered them (passport details). */
    public record PersonDetails(String fullName, LocalDate dateOfBirth, String sex, String nationality, String phone,
                                String address, String language, String passportNumber, String noPassportReason) {
    }

    public GuestStay(Long roomAccountId, String room, String hotel, LocalDate arrivalDate, LocalDate plannedDeparture,
                     PersonDetails person, boolean mainGuest, Long guardianStayId) {
        this.roomAccountId = roomAccountId;
        this.room = room.toUpperCase();
        this.hotel = hotel;
        this.arrivalDate = arrivalDate;
        this.plannedDeparture = plannedDeparture;
        this.fullName = person.fullName().trim();
        this.dateOfBirth = person.dateOfBirth();
        this.sex = person.sex().toUpperCase();
        this.nationality = person.nationality().trim();
        this.phone = blankToNull(person.phone());
        this.address = blankToNull(person.address());
        this.language = blankToNull(person.language());
        this.passportNumber = com.resortclinic.backend.patient.Patient.normalPassport(person.passportNumber());
        this.noPassportReason = passportNumber != null ? null : blankToNull(person.noPassportReason());
        this.mainGuest = mainGuest;
        this.guardianStayId = guardianStayId;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Under 18 on the arrival day. */
    public static boolean isChild(LocalDate dateOfBirth, LocalDate onDay) {
        return dateOfBirth.plusYears(18).isAfter(onDay);
    }

    public boolean isChild() {
        return isChild(dateOfBirth, arrivalDate);
    }

    public String getPinSetupCodeHash() { return pinSetupCodeHash; }

    public void setPinSetupCodeHash(String hash) { this.pinSetupCodeHash = hash; }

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

    /** The person now has a clinic patient record (first booking, intake form, emergency or walk-in). */
    public void linkPatient(Long patientId) {
        this.patientId = patientId;
    }

    /** The guest leaves. The type follows from the day: before the planned departure = EARLY. */
    public void checkOut(LocalDateTime when, boolean automatic) {
        this.checkedOutAt = when;
        this.checkOutType = automatic ? CheckOutType.AUTOMATIC
                : when.toLocalDate().isBefore(plannedDeparture) ? CheckOutType.EARLY : CheckOutType.HOTEL;
    }

    public void changePlannedDeparture(LocalDate departure) {
        this.plannedDeparture = departure;
    }

    public boolean isOpen() { return checkedOutAt == null; }
    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public String getFullName() { return fullName; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public String getSex() { return sex; }
    public String getNationality() { return nationality; }
    public String getPhone() { return phone; }

    public String getEmail() { return email; }

    public void setEmail(String email) { this.email = email == null || email.isBlank() ? null : email.trim().toLowerCase(); }
    public String getAddress() { return address; }
    public String getLanguage() { return language; }
    public String getPassportNumber() { return passportNumber; }
    public String getNoPassportReason() { return noPassportReason; }
    public boolean isMainGuest() { return mainGuest; }

    /**
     * Where a code for this person goes: their own e-mail; for a child the parent / guardian's; otherwise the main
     * guest's or any adult's in the room (e.g. the grown-up son of an older guest). null = the desk helps in person.
     */
    public static String emailFor(GuestStay person, java.util.List<GuestStay> room) {
        if (person.email != null) return person.email;
        for (GuestStay s : room) if (s.email != null && s.id.equals(person.guardianStayId)) return s.email;
        for (GuestStay s : room) if (s.email != null && s.mainGuest) return s.email;
        for (GuestStay s : room) if (s.email != null && !s.isChild()) return s.email;
        return null;
    }
    public Long getGuardianStayId() { return guardianStayId; }
    public Long getRoomAccountId() { return roomAccountId; }
    public String getRoom() { return room; }
    public String getHotel() { return hotel; }
    public LocalDate getArrivalDate() { return arrivalDate; }
    public LocalDate getPlannedDeparture() { return plannedDeparture; }
    public LocalDateTime getCheckedInAt() { return checkedInAt; }
    public LocalDateTime getCheckedOutAt() { return checkedOutAt; }
    public CheckOutType getCheckOutType() { return checkOutType; }
}
