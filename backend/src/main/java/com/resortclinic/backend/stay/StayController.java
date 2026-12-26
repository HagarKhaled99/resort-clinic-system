package com.resortclinic.backend.stay;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hotel stays (owner: Menna), read only and for the HOTEL only – the dates of a stay are hotel data.
 *   GET /api/stays?status=checked-out   guests who left, newest first (the "checked-out guests")
 *   GET /api/stays?status=current       guests in a room now
 */
@RestController
@RequestMapping("/api/stays")
@PreAuthorize("hasRole('HOTEL')")
public class StayController {

    public record StayDto(Long id, String guestName, String room, String hotel, LocalDate arrivalDate,
                          LocalDate plannedDeparture, LocalDateTime checkedInAt, LocalDateTime checkedOutAt, String checkOutType,
                          boolean child, boolean mainGuest) {
    }

    private final GuestStayRepository stays;

    public StayController(GuestStayRepository stays) {
        this.stays = stays;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<StayDto> list(@RequestParam(defaultValue = "all") String status) {
        List<GuestStay> found = switch (status) {
            case "checked-out" -> stays.findByCheckedOutAtIsNotNullOrderByCheckedOutAtDesc();
            case "current" -> stays.findByCheckedOutAtIsNullOrderByRoomAsc();
            default -> stays.findAll(Sort.by("checkedInAt").descending());
        };
        return found.stream().map(s -> new StayDto(s.getId(), s.getFullName(), s.getRoom(), s.getHotel(), s.getArrivalDate(),
                s.getPlannedDeparture(), s.getCheckedInAt(), s.getCheckedOutAt(),
                s.getCheckOutType() == null ? null : s.getCheckOutType().name(), s.isChild(), s.isMainGuest())).toList();
    }
}
