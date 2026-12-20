package com.resortclinic.backend.intake;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The entered answers of one signed paper intake form (table "intake_forms", Flyway V9). */
@Entity
@Table(name = "intake_forms")
public class IntakeForm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(nullable = false)
    private String language;

    /** JSON text, see V9 migration. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String answers;

    @Column(name = "signed_date", nullable = false)
    private LocalDate signedDate;

    @Column(name = "entered_by")
    private Long enteredBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected IntakeForm() {
        // for JPA
    }

    public IntakeForm(Long patientId, String language, String answers, LocalDate signedDate, Long enteredBy) {
        this.patientId = patientId;
        this.language = language;
        this.answers = answers;
        this.signedDate = signedDate;
        this.enteredBy = enteredBy;
    }

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public String getLanguage() { return language; }
    public String getAnswers() { return answers; }
    public LocalDate getSignedDate() { return signedDate; }
    public Long getEnteredBy() { return enteredBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
