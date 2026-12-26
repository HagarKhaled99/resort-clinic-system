package com.resortclinic.backend.hotel;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface HotelEmployeeRepository extends JpaRepository<HotelEmployee, Long> {

    List<HotelEmployee> findByDateOfBirth(LocalDate dateOfBirth);
}
