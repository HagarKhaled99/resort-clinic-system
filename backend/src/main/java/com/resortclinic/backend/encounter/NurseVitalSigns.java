package com.resortclinic.backend.encounter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Vital signs measured by a nurse before the doctor's visit (V34). Objective values only – interpreting them,
 * scoring them (NEWS2) and deciding what they mean stays with the doctor, who confirms them by saving the visit.
 */
@Entity
@Table(name = "nurse_vital_signs")
public class NurseVitalSigns {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "recorded_by", nullable = false)
    private Long recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;

    private Integer systolic;
    private Integer diastolic;
    private Integer pulse;
    private BigDecimal temperature;

    @Column(name = "respiratory_rate")
    private Integer respiratoryRate;

    private Integer spo2;

    @Column(name = "on_oxygen")
    private Boolean onOxygen;

    private String consciousness;
    private BigDecimal weight;

    @Column(name = "encounter_id")
    private Long encounterId;

    @Column(name = "confirmed_by")
    private Long confirmedBy;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    protected NurseVitalSigns() {
    }

    public NurseVitalSigns(Long patientId, Long recordedBy, LocalDateTime recordedAt, Integer systolic, Integer diastolic,
                           Integer pulse, BigDecimal temperature, Integer respiratoryRate, Integer spo2, Boolean onOxygen,
                           String consciousness, BigDecimal weight) {
        this.patientId = patientId;
        this.recordedBy = recordedBy;
        this.recordedAt = recordedAt;
        this.systolic = systolic;
        this.diastolic = diastolic;
        this.pulse = pulse;
        this.temperature = temperature;
        this.respiratoryRate = respiratoryRate;
        this.spo2 = spo2;
        this.onOxygen = onOxygen;
        this.consciousness = consciousness == null || consciousness.isBlank() ? null : consciousness.trim().toUpperCase();
        this.weight = weight;
    }

    /** The doctor saved a visit with these measurements (after reviewing them in the visit form). */
    public void confirm(Long encounterId, Long doctorId, LocalDateTime now) {
        this.encounterId = encounterId;
        this.confirmedBy = doctorId;
        this.confirmedAt = now;
    }

    public boolean isConfirmed() { return encounterId != null; }
    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public Long getRecordedBy() { return recordedBy; }
    public LocalDateTime getRecordedAt() { return recordedAt; }
    public Integer getSystolic() { return systolic; }
    public Integer getDiastolic() { return diastolic; }
    public Integer getPulse() { return pulse; }
    public BigDecimal getTemperature() { return temperature; }
    public Integer getRespiratoryRate() { return respiratoryRate; }
    public Integer getSpo2() { return spo2; }
    public Boolean getOnOxygen() { return onOxygen; }
    public String getConsciousness() { return consciousness; }
    public BigDecimal getWeight() { return weight; }
    public Long getEncounterId() { return encounterId; }
    public Long getConfirmedBy() { return confirmedBy; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
}
