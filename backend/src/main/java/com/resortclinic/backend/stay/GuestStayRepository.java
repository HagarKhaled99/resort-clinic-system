package com.resortclinic.backend.stay;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GuestStayRepository extends JpaRepository<GuestStay, Long> {

    /** The people in this room now (main guest first). */
    List<GuestStay> findByRoomAccountIdAndCheckedOutAtIsNullOrderByMainGuestDescIdAsc(Long roomAccountId);

    /** The same person (name + date of birth) in a room now – one person cannot be in two rooms. */
    List<GuestStay> findByDateOfBirthAndCheckedOutAtIsNull(java.time.LocalDate dateOfBirth);

    List<GuestStay> findByPassportNumberAndCheckedOutAtIsNull(String passportNumber);

    /** Only stays of people who used the clinic (the clinic's "Hotel stays" and "Checked out" lists). */
    List<GuestStay> findByPatientIdIsNotNullAndCheckedOutAtIsNullOrderByRoomAsc();

    List<GuestStay> findByPatientIdIsNotNullAndCheckedOutAtIsNotNullOrderByCheckedOutAtDesc();

    List<GuestStay> findByPatientIdIsNotNull(org.springframework.data.domain.Sort sort);

    List<GuestStay> findByCheckedOutAtIsNullOrderByRoomAsc();

    List<GuestStay> findByCheckedOutAtIsNotNullOrderByCheckedOutAtDesc();

    List<GuestStay> findByPatientIdOrderByArrivalDateDesc(Long patientId);

    List<GuestStay> findByPatientIdAndCheckedOutAtIsNull(Long patientId);

    /** The guest is in a hotel room now (the stay is still open). */
    boolean existsByPatientIdAndCheckedOutAtIsNull(Long patientId);
}
