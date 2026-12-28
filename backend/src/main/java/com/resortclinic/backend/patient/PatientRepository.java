package com.resortclinic.backend.patient;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    /** Search by name, room or nationality (same as the search box on the React page). */
    @Query("""
            SELECT p FROM Patient p
            WHERE p.mergedIntoId IS NULL AND (LOWER(p.fullName) LIKE LOWER(CONCAT('%', :q, '%'))
               OR LOWER(p.room) LIKE LOWER(CONCAT('%', :q, '%'))
               OR LOWER(p.nationality) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY p.fullName""")
    List<Patient> search(@Param("q") String q);

    /** Records merged into another one (G1, staff decision) are not listed. */
    List<Patient> findByMergedIntoIdIsNullOrderByFullNameAsc();

    /** Waiting for the nurse: a new PIN code without e-mail, the longest wait first. */
    List<Patient> findByPinHelpRequestedAtIsNotNullAndMergedIntoIdIsNullOrderByPinHelpRequestedAtAsc();

    List<Patient> findByPhone(String phone);

    /** Used by the hotel connection to find a person the clinic already knows (same name and date of birth). */
    List<Patient> findByDateOfBirth(java.time.LocalDate dateOfBirth);

    List<Patient> findByPassportNumber(String passportNumber);
}
