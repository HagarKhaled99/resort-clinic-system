package com.resortclinic.backend.encounter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** One visit that has happened – a medical record (table "encounters", Flyway V8). */
@Entity
@Table(name = "encounters")
public class Encounter {

    public enum DiagnosisStatus { PROVISIONAL, CONFIRMED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "classification_id")
    private Classification classification;

    /** Set when this visit was started from a follow-up ("Start visit"). */
    @Column(name = "follow_up_id")
    private Long followUpId;

    @Column(name = "visit_datetime", nullable = false)
    private LocalDateTime visitDateTime = LocalDateTime.now();

    @Column(nullable = false)
    private String complaint;

    private String history;
    private String examination;

    @Column(nullable = false)
    private String diagnosis;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "diagnosis_status", nullable = false)
    private DiagnosisStatus diagnosisStatus = DiagnosisStatus.PROVISIONAL;

    private String treatment;
    private String instructions;
    private String notes;

    public enum PregnancyStatus { NOT_PREGNANT, PREGNANT, RECENTLY_PREGNANT, UNKNOWN, NOT_APPLICABLE }

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "pregnancy_status")
    private PregnancyStatus pregnancyStatus;

    @Column(name = "gestation_weeks")
    private Integer gestationWeeks;

    /** One-time id of the visit form (Flyway V32): the same form is never saved twice. */
    @Column(name = "submission_id")
    private String submissionId;

    @OneToOne(mappedBy = "encounter", cascade = CascadeType.ALL)
    private VitalSigns vitalSigns;

    @OneToMany(mappedBy = "encounter", cascade = CascadeType.ALL)
    private List<Prescription> prescriptions = new ArrayList<>();

    @OneToMany(mappedBy = "encounter", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<EncounterItem> items = new ArrayList<>();

    /** Goes up with every change: a form opened before another change cannot overwrite it. */
    @Version
    @Column(nullable = false)
    private int revision = 1;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected Encounter() {
        // for JPA
    }

    public Encounter(Long patientId, Long doctorId, Classification classification, String complaint,
                     String history, String examination, String diagnosis, DiagnosisStatus diagnosisStatus,
                     String treatment, String instructions, String notes) {
        this.patientId = patientId;
        this.doctorId = doctorId;
        this.classification = classification;
        this.complaint = complaint;
        this.history = history;
        this.examination = examination;
        this.diagnosis = diagnosis;
        this.diagnosisStatus = diagnosisStatus == null ? DiagnosisStatus.PROVISIONAL : diagnosisStatus;
        this.treatment = treatment;
        this.instructions = instructions;
        this.notes = notes;
    }

    /** The doctor corrects a saved visit (the version before is kept in encounter_history). */
    public void correct(Classification classification, String complaint, String history, String examination, String diagnosis,
                        DiagnosisStatus diagnosisStatus, String treatment, String instructions, String notes, Long doctorId) {
        this.classification = classification;
        this.complaint = complaint;
        this.history = history;
        this.examination = examination;
        this.diagnosis = diagnosis;
        this.diagnosisStatus = diagnosisStatus;
        this.treatment = treatment;
        this.instructions = instructions;
        this.notes = notes;
        this.updatedAt = LocalDateTime.now();
        this.updatedBy = doctorId;
    }

    public void addItem(EncounterItem.Kind kind, String label, EncounterItem.Category category) {
        items.add(new EncounterItem(this, kind, label, category, items.size()));
    }

    public List<EncounterItem> getItems() { return items; }
    public List<String> labels(EncounterItem.Kind kind) {
        return items.stream().filter(i -> i.getKind() == kind).map(EncounterItem::getLabel).toList();
    }
    public int getRevision() { return revision; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public void setVitalSigns(VitalSigns vitalSigns) { this.vitalSigns = vitalSigns; }
    public void setSubmissionId(String submissionId) { this.submissionId = submissionId; }
    /** Pregnancy changes from visit to visit, so it is recorded on the visit (Flyway V25; used by the DSS). */
    public void setPregnancy(PregnancyStatus status, Integer weeks) {
        this.pregnancyStatus = status;
        this.gestationWeeks = status == PregnancyStatus.PREGNANT ? weeks : null;
    }
    public PregnancyStatus getPregnancyStatus() { return pregnancyStatus; }
    public Integer getGestationWeeks() { return gestationWeeks; }
    public void addPrescription(Prescription p) { prescriptions.add(p); }
    public void linkFollowUp(Long followUpId) { this.followUpId = followUpId; }

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public Long getDoctorId() { return doctorId; }
    public Classification getClassification() { return classification; }
    public Long getFollowUpId() { return followUpId; }
    public LocalDateTime getVisitDateTime() { return visitDateTime; }
    public String getComplaint() { return complaint; }
    public String getHistory() { return history; }
    public String getExamination() { return examination; }
    public String getDiagnosis() { return diagnosis; }
    public DiagnosisStatus getDiagnosisStatus() { return diagnosisStatus; }
    public String getTreatment() { return treatment; }
    public String getInstructions() { return instructions; }
    public String getNotes() { return notes; }
    public VitalSigns getVitalSigns() { return vitalSigns; }
    /** Every line ever saved, also the removed ones (their stock movements point at them). */
    public List<Prescription> getAllPrescriptions() { return prescriptions; }
    /** The prescription as it is now. */
    public List<Prescription> getPrescriptions() { return prescriptions.stream().filter(p -> !p.isRemoved()).toList(); }
}
