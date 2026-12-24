package com.resortclinic.backend.hotel;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.auth.RoomAccountController.RoomDto;
import com.resortclinic.backend.hotel.HotelDtos.CheckInRequest;
import com.resortclinic.backend.user.CurrentUserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import com.resortclinic.backend.hotel.HotelDtos.CheckInResult;
import com.resortclinic.backend.hotel.HotelDtos.DepartureRequest;
import com.resortclinic.backend.hotel.HotelDtos.EmployeeRequest;
import com.resortclinic.backend.hotel.HotelDtos.EmployeeResult;

import jakarta.validation.Valid;

/**
 * Connection for the hotel's own system (owner: Menna). Only the HOTEL account may call it – the hotel
 * signs in once (POST /api/auth/login, username "hotel") and sends its token with every call:
 *
 *   GET  /api/hotel/rooms                          every room, who is in it, until when
 *   POST /api/hotel/check-in                       guest + room + stay → patient record linked to the room login
 *   POST /api/hotel/rooms/{roomId}/check-out       room login off, room free
 *   POST /api/hotel/rooms/{roomId}/departure       {"departureDate":"2026-12-20"} stay extended / shortened
 *   POST /api/hotel/rooms/{roomId}/password        new temporary room password (shown once)
 *   POST /api/hotel/employees                      resort employee → portal account (username = phone)
 *
 * Doctors and nurses only see the rooms (GET /api/auth/room-accounts) and reset forgotten passwords.
 */
@RestController
@RequestMapping("/api/hotel")
@PreAuthorize("hasRole('HOTEL')")
public class HotelController {

    private final HotelService hotel;
    private final CurrentUserService currentUser;

    public HotelController(HotelService hotel, CurrentUserService currentUser) {
        this.hotel = hotel;
        this.currentUser = currentUser;
    }

    /** The hotel of the signed-in reception ("SR", "CB", "DR"), null for the resort's central system. */
    private String scope(Jwt jwt) {
        return currentUser.require(jwt).getHotelCode();
    }

    @GetMapping("/rooms")
    public List<RoomDto> rooms(@AuthenticationPrincipal Jwt jwt) {
        return hotel.rooms(scope(jwt));
    }

    @PostMapping("/check-in")
    public CheckInResult checkIn(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CheckInRequest request) {
        return hotel.checkIn(request, scope(jwt));
    }

    @PostMapping("/rooms/{roomId}/check-out")
    public RoomDto checkOut(@AuthenticationPrincipal Jwt jwt, @PathVariable String roomId) {
        return hotel.checkOut(roomId, scope(jwt));
    }

    @PostMapping("/rooms/{roomId}/departure")
    public RoomDto changeDeparture(@AuthenticationPrincipal Jwt jwt, @PathVariable String roomId,
                                   @Valid @RequestBody DepartureRequest request) {
        return hotel.changeDeparture(roomId, request.departureDate(), scope(jwt));
    }

    /**
     * A guest without e-mail forgot their PIN and stands at the desk: after checking the passport / ID, the reception
     * gives a new single-use PIN code (shown once). The old PIN stops working; the room password is not touched.
     */
    @PostMapping("/guests/{stayId}/pin-code")
    public HotelService.NewPinCode newPinCode(@AuthenticationPrincipal Jwt jwt, @PathVariable Long stayId) {
        return hotel.newPinCode(stayId, scope(jwt));
    }

    /** New guest / forgotten password at the desk: a new temporary room password, shown once. */
    @PostMapping("/rooms/{roomId}/password")
    public HotelService.NewPassword newRoomPassword(@AuthenticationPrincipal Jwt jwt, @PathVariable String roomId) {
        return hotel.newRoomPassword(roomId, scope(jwt));
    }

    @GetMapping("/employees")
    public List<HotelService.EmployeeAccount> employees() {
        return hotel.employees();
    }

    public record Deactivation(@jakarta.validation.constraints.Size(max = 200) String reason) {
    }

    /** G4: the employee left – the login stops, the record is kept. */
    @PostMapping("/employees/{patientId}/deactivate")
    public HotelService.EmployeeAccount deactivate(@PathVariable Long patientId, @RequestBody(required = false) Deactivation d,
                                                   @AuthenticationPrincipal Jwt jwt) {
        return hotel.setEmployeeActive(patientId, false, d == null ? null : d.reason(), currentUser.require(jwt).getId());
    }

    @PostMapping("/employees/{patientId}/reactivate")
    public HotelService.EmployeeAccount reactivate(@PathVariable Long patientId, @AuthenticationPrincipal Jwt jwt) {
        return hotel.setEmployeeActive(patientId, true, null, currentUser.require(jwt).getId());
    }

    @PostMapping("/employees")
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeResult registerEmployee(@Valid @RequestBody EmployeeRequest request) {
        return hotel.registerEmployee(request);
    }
}
