package com.resortclinic.backend.portal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientStayRepository extends JpaRepository<PatientStay, Long> {

    Optional<PatientStay> findByGuestRef(String guestRef);

    List<PatientStay> findByGuestRefIn(Collection<String> guestRefs);

    List<PatientStay> findByPatientIdAndEndedAtIsNull(Long patientId);

    List<PatientStay> findByEndedAtIsNull();
}
