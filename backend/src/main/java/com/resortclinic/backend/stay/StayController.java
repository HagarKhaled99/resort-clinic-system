package com.resortclinic.backend.stay;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientRepository;

/**
 * Hotel stays (owner: Menna), read only – stays are made by the hotel's check-in and check-out.
 *   GET /api/stays?status=checked-out   guests who left, newest first (the "checked-out guests")
 *   GET /api/stays?status=current       guests in a room now
 *   GET /api/stays?patientId=7          every stay of one patient (a returning guest has several)
 * Doctor and nurse see only the stays of their patients – hotel guests who never used the clinic stay with the hotel (V20).
 */
@RestController
@RequestMapping("/api/stays")
@PreAuthorize("hasAnyRole('DOCTOR','NURSE','HOTEL')")
public class StayController {

    public record StayDto(Long id, Long patientId, String guestName, String room, String hotel, LocalDate arrivalDate,
                          LocalDate plannedDeparture, LocalDateTime checkedInAt, LocalDateTime checkedOutAt, String checkOutType,
                          boolean child, boolean mainGuest) {
    }

    private final GuestStayRepository stays;
    private final PatientRepository patients;

    public StayController(GuestStayRepository stays, PatientRepository patients) {
        this.stays = stays;
        this.patients = patients;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<StayDto> list(@RequestParam(defaultValue = "all") String status, @RequestParam(required = false) Long patientId,
                              Authentication auth) {
        boolean hotel = auth.getAuthorities().stream().anyMatch(a -> "ROLE_HOTEL".equals(a.getAuthority()));
        Sort newest = Sort.by("checkedInAt").descending();
        List<GuestStay> found = patientId != null ? stays.findByPatientIdOrderByArrivalDateDesc(patientId)
                : hotel ? switch (status) {
                    case "checked-out" -> stays.findByCheckedOutAtIsNotNullOrderByCheckedOutAtDesc();
                    case "current" -> stays.findByCheckedOutAtIsNullOrderByRoomAsc();
                    default -> stays.findAll(newest);
                } : switch (status) {
                    case "checked-out" -> stays.findByPatientIdIsNotNullAndCheckedOutAtIsNotNullOrderByCheckedOutAtDesc();
                    case "current" -> stays.findByPatientIdIsNotNullAndCheckedOutAtIsNullOrderByRoomAsc();
                    default -> stays.findByPatientIdIsNotNull(newest);
                };
        return found.stream().map(this::toDto).toList();
    }

    private StayDto toDto(GuestStay s) {
        String name = s.getFullName() != null ? s.getFullName()
                : s.getPatientId() == null ? "Unknown guest" : patients.findById(s.getPatientId()).map(Patient::getFullName).orElse("Unknown patient");
        return new StayDto(s.getId(), s.getPatientId(), name, s.getRoom(), s.getHotel(), s.getArrivalDate(), s.getPlannedDeparture(),
                s.getCheckedInAt(), s.getCheckedOutAt(), s.getCheckOutType() == null ? null : s.getCheckOutType().name(),
                s.getDateOfBirth() != null && s.isChild(), s.isMainGuest());
    }
}
