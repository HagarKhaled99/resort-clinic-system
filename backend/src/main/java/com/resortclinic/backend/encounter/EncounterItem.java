package com.resortclinic.backend.encounter;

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

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One entry of a list on the visit (table "encounter_items", Flyway V40): a complaint, a diagnosis, a request … */
@Entity
@Table(name = "encounter_items")
public class EncounterItem {

    public enum Kind { MAIN_COMPLAINT, DIAGNOSIS, SUSPECTED_DIAGNOSIS, TREATMENT, INSTRUCTION, INVESTIGATION }

    public enum Category { LAB_BLOOD, LAB_URINE, LAB_OTHER, XRAY, ULTRASOUND, CT, MRI, OTHER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "encounter_id")
    private Encounter encounter;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private Kind kind;

    @Column(nullable = false)
    private String label;

    /** Only for investigations: which kind of laboratory test or imaging. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private Category category;

    @Column(nullable = false)
    private int position;

    protected EncounterItem() {
        // for JPA
    }

    EncounterItem(Encounter encounter, Kind kind, String label, Category category, int position) {
        this.encounter = encounter;
        this.kind = kind;
        this.label = label;
        this.category = category;
        this.position = position;
    }

    public Kind getKind() { return kind; }
    public String getLabel() { return label; }
    public Category getCategory() { return category; }
}
