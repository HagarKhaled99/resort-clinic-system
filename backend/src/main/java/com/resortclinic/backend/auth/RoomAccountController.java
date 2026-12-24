package com.resortclinic.backend.auth;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.patient.PatientDto;
import com.resortclinic.backend.stay.GuestStay;
import com.resortclinic.backend.stay.RoomGuestService;
import com.resortclinic.backend.stay.RoomGuestService.RoomGuestDto;
import com.resortclinic.backend.stay.StayService;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

/**
 * Room-based guest login (doctor's feedback, P1). Every hotel room has one permanent account (e.g. SR-214), shared by
 * everybody in the room. The HOTEL opens and closes it when the guests check in and out (see hotel/HotelController) –
 * the clinic cannot. Doctor and nurse:
 *   GET  /api/auth/room-accounts                  every room: occupied, until when, which of the clinic's patients are in it
 *                                                 (no names of hotel guests who have not used the clinic)
 *   GET  /api/rooms/{roomId}/guests               a walk-in: who is in this room (to register the right person)
 *   POST /api/rooms/{roomId}/guests/{stayId}/clinic   register that guest at the clinic (patient record from the hotel's data)
 */
@RestController
public class RoomAccountController {

    public record RoomPerson(Long stayId, String name, boolean child) {
    }

    /**
     * patientIds: the clinic's patients in the room. guestName / guests: only for the hotel (the clinic does not see hotel
     * guests who have not used the clinic). checkInDate: the arrival – the hotel needs it when a guest forgets the password.
     */
    public record RoomDto(String roomId, boolean occupied, List<Long> patientIds, String guestName, List<RoomPerson> guests,
                          int guestCount, LocalDate checkInDate, LocalDate checkOutDate) {

        public static RoomDto of(User u, List<GuestStay> inRoom, boolean withNames) {
            boolean occupied = u.canLogIn(LocalDate.now()) && !inRoom.isEmpty();
            if (!occupied) return new RoomDto(u.getUsername().toUpperCase(), false, List.of(), null, List.of(), 0, null, null);
            return new RoomDto(u.getUsername().toUpperCase(), true,
                    inRoom.stream().map(GuestStay::getPatientId).filter(Objects::nonNull).toList(),
                    withNames ? inRoom.get(0).getFullName() : null,
                    withNames ? inRoom.stream().map(s -> new RoomPerson(s.getId(), s.getFullName(), s.isChild())).toList() : List.of(),
                    inRoom.size(), inRoom.get(0).getArrivalDate(), u.getCheckOutDate());
        }
    }

    private final UserRepository users;
    private final StayService stays;
    private final RoomGuestService roomGuests;

    public RoomAccountController(UserRepository users, StayService stays, RoomGuestService roomGuests) {
        this.users = users;
        this.stays = stays;
        this.roomGuests = roomGuests;
    }

    @GetMapping("/api/auth/room-accounts")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional(readOnly = true)
    public List<RoomDto> rooms() {
        return users.findByRoleAndPhoneNumberIsNullOrderByUsername(Role.PATIENT).stream()
                .map(u -> RoomDto.of(u, stays.inRoom(u), false)).toList();
    }

    /** A guest walks in: the nurse looks up the room to register the right person (only this one room is shown). */
    @GetMapping("/api/rooms/{roomId}/guests")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional(readOnly = true)
    public List<RoomGuestDto> guestsOf(@PathVariable String roomId) {
        return roomGuests.guests(occupiedRoom(roomId));
    }

    @PostMapping("/api/rooms/{roomId}/guests/{stayId}/clinic")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional
    public PatientDto registerAtClinic(@PathVariable String roomId, @PathVariable Long stayId) {
        return PatientDto.from(roomGuests.useClinic(occupiedRoom(roomId), stayId));
    }

    private User occupiedRoom(String roomId) {
        String key = roomId.trim().toLowerCase().replaceAll("^([a-z]+)[\\s-]*(\\d+)$", "$1-$2");
        return users.findByUsername(key).filter(User::isRoomAccount).filter(u -> u.canLogIn(LocalDate.now()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Nobody is checked in to room " + roomId.trim().toUpperCase() + "."));
    }
}
