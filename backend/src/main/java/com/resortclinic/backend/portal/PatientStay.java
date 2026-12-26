package com.resortclinic.backend.portal;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The clinic's own note "this person in room SR-214 is our patient 17" (table patient_stays, Flyway V38). Made when the
 * person registers at the clinic, never at check-in. Only the name, the room and a random reference came from the hotel;
 * the departure day is what the patient told the clinic.
 */
@Entity
@Table(name = "patient_stays")
public class PatientStay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private String guestRef;
    @Column(nullable = false)
    private Long patientId;
    private String room;
    private String hotel;
    @Column(nullable = false)
    private LocalDate arrivalDate;
    private LocalDate plannedDeparture;
    private LocalDateTime endedAt;

    protected PatientStay() {
        // for JPA
    }

    public PatientStay(String guestRef, Long patientId, String room, String hotel, LocalDate plannedDeparture) {
        this.guestRef = guestRef;
        this.patientId = patientId;
        this.room = room;
        this.hotel = hotel;
        this.arrivalDate = LocalDate.now();
        this.plannedDeparture = plannedDeparture;
    }

    void end(LocalDateTime when) { this.endedAt = when; }

    public String getGuestRef() { return guestRef; }
    public Long getPatientId() { return patientId; }
    public String getRoom() { return room; }
    public LocalDateTime getEndedAt() { return endedAt; }
}
