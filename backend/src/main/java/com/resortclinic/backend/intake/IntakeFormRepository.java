package com.resortclinic.backend.intake;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IntakeFormRepository extends JpaRepository<IntakeForm, Long> {

    List<IntakeForm> findByPatientIdOrderByCreatedAtDesc(Long patientId);
}
