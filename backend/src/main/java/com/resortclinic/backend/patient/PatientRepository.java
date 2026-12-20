package com.resortclinic.backend.patient;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    /** Search by name, room or nationality (same as the search box on the React page). */
    @Query("""
            SELECT p FROM Patient p
            WHERE LOWER(p.fullName) LIKE LOWER(CONCAT('%', :q, '%'))
               OR LOWER(p.room) LIKE LOWER(CONCAT('%', :q, '%'))
               OR LOWER(p.nationality) LIKE LOWER(CONCAT('%', :q, '%'))
            ORDER BY p.fullName""")
    List<Patient> search(@Param("q") String q);

    List<Patient> findAllByOrderByFullNameAsc();
}
