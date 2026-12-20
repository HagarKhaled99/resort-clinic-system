package com.resortclinic.backend.encounter;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface NurseVitalSignsRepository extends JpaRepository<NurseVitalSigns, Long> {

    /** Recordings the doctor has not confirmed in a visit yet, newest first. */
    List<NurseVitalSigns> findByPatientIdAndEncounterIdIsNullAndRecordedAtAfterOrderByRecordedAtDesc(Long patientId,
                                                                                                    LocalDateTime after);
}
