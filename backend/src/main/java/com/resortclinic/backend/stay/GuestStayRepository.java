package com.resortclinic.backend.stay;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GuestStayRepository extends JpaRepository<GuestStay, Long> {

    /** The people in this room now (main guest first). */
    List<GuestStay> findByRoomAccountIdAndCheckedOutAtIsNullOrderByMainGuestDescIdAsc(Long roomAccountId);

    /** The same person (name + date of birth) in a room now – one person cannot be in two rooms. */
    List<GuestStay> findByDateOfBirthAndCheckedOutAtIsNull(java.time.LocalDate dateOfBirth);

    List<GuestStay> findByPassportNumberAndCheckedOutAtIsNull(String passportNumber);

    List<GuestStay> findByCheckedOutAtIsNullOrderByRoomAsc();

    List<GuestStay> findByCheckedOutAtIsNotNullOrderByCheckedOutAtDesc();

    java.util.Optional<GuestStay> findByGuestRef(String guestRef);
}
