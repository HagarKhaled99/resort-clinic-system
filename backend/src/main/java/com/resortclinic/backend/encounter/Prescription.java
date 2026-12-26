package com.resortclinic.backend.encounter;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.resortclinic.backend.encounter.EncounterDtos.PrescriptionRequest;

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
import jakarta.persistence.Table;

/**
 * A medicine prescribed in an encounter (table "prescriptions", Flyway V8 + V41): from the clinic's stock, from the external
 * catalogue or typed by hand. Only a dispensed medicine of the stock takes units out of it (EncounterService.settleStock).
 */
@Entity
@Table(name = "prescriptions")
public class Prescription {

    public enum Source { CLINIC, CATALOG, MANUAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "encounter_id")
    private Encounter encounter;

    @Column(name = "medication_id")
    private Long medicationId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private Source source;

    /** Handed out by the clinic; otherwise the patient buys it in a pharmacy. */
    @Column(nullable = false)
    private boolean dispensed;

    /** Name of a medicine outside the stock. */
    @Column(name = "medicine_name")
    private String medicineName;

    @Column(name = "active_ingredients")
    private String activeIngredients;

    private String strength;
    private Integer quantity;
    private String dose;
    private String frequency;

    @Column(name = "duration_days")
    private Integer durationDays;

    private String route;
    private String instructions;
    private String rxcui;

    @Column(name = "removed_at")
    private LocalDateTime removedAt;

    protected Prescription() {
        // for JPA
    }

    public Prescription(Encounter encounter, PrescriptionRequest r) {
        this.encounter = encounter;
        this.medicationId = r.medicationId();
        this.medicineName = r.medicationId() != null ? null : clean(r.name());
        this.source = r.medicationId() != null ? Source.CLINIC : clean(r.rxcui()) != null ? Source.CATALOG : Source.MANUAL;
        update(r);
    }

    /** The line keeps its id, so the stock already taken for it is known. Another medicine is another line. */
    public void update(PrescriptionRequest r) {
        this.activeIngredients = clean(r.activeIngredient());
        this.rxcui = medicationId == null ? clean(r.rxcui()) : null;
        this.strength = clean(r.strength());
        this.dispensed = medicationId != null && !Boolean.FALSE.equals(r.dispensed());
        this.quantity = r.quantity();
        this.dose = clean(r.dose());
        this.frequency = clean(r.frequency());
        this.durationDays = r.durationDays();
        this.route = clean(r.route());
        this.instructions = clean(r.instructions());
    }

    public boolean isSameMedicine(PrescriptionRequest r) {
        return medicationId != null ? medicationId.equals(r.medicationId())
                : r.medicationId() == null && medicineName.equalsIgnoreCase(String.valueOf(r.name()).trim());
    }

    /** Units that must have left the stock for this line. */
    public int unitsToDispense() {
        return dispensed && removedAt == null && quantity != null ? quantity : 0;
    }

    public void remove() {
        if (removedAt == null) removedAt = LocalDateTime.now();
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public Long getId() { return id; }
    public Encounter getEncounter() { return encounter; }
    public Long getMedicationId() { return medicationId; }
    public Source getSource() { return source; }
    public boolean isDispensed() { return dispensed; }
    public String getMedicineName() { return medicineName; }
    public String getActiveIngredients() { return activeIngredients; }
    public String getStrength() { return strength; }
    public Integer getQuantity() { return quantity; }
    public String getDose() { return dose; }
    public String getFrequency() { return frequency; }
    public Integer getDurationDays() { return durationDays; }
    public String getRoute() { return route; }
    public String getInstructions() { return instructions; }
    public String getRxcui() { return rxcui; }
    public boolean isRemoved() { return removedAt != null; }
}
