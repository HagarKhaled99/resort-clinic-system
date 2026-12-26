package com.resortclinic.backend.stay;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;


import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.stay.GuestStay.PersonDetails;
import com.resortclinic.backend.user.User;

/**
 * Keeps guest_stays in step with the room logins (owner: Menna). Called by the hotel's check-in / check-out
 * (HotelService) and by the night job (RoomCheckOutJob) – the only places where guests arrive or leave.
 * A room holds one row per person: the main guest first, then the companions (children with the main guest as guardian).
 */
@Service
public class StayService {

    private final GuestStayRepository stays;

    public StayService(GuestStayRepository stays) {
        this.stays = stays;
    }

    /**
     * Check-in of everybody in the room. Stays still open in the room (the guests before left without a check-out) are
     * closed first.
     * Children get the main guest as guardian.
     */
    @Transactional
    public List<GuestStay> open(User room, String hotel, LocalDate arrival, LocalDate departure,
                                List<PersonDetails> people) {
        close(room, true);
        List<GuestStay> opened = new ArrayList<>();
        Long mainStayId = null;
        for (int i = 0; i < people.size(); i++) {
            PersonDetails person = people.get(i);
            boolean main = i == 0;
            Long guardian = !main && GuestStay.isChild(person.dateOfBirth(), arrival) ? mainStayId : null;
            GuestStay stay = new GuestStay(room.getId(), room.getUsername(), hotel, arrival, departure, person, main, guardian);
            stay = stays.save(stay);
            if (main) mainStayId = stay.getId();
            opened.add(stay);
        }
        return opened;
    }

    @Transactional(readOnly = true)
    public java.util.Optional<GuestStay> byReference(String guestRef) {
        return stays.findByGuestRef(guestRef);
    }

    /** The people in the room now (main guest first). */
    @Transactional(readOnly = true)
    public List<GuestStay> inRoom(User room) {
        return stays.findByRoomAccountIdAndCheckedOutAtIsNullOrderByMainGuestDescIdAsc(room.getId());
    }

    /** Check-out by the hotel (automatic = false) or by the night job (automatic = true): everybody in the room leaves. */
    @Transactional
    public List<GuestStay> close(User room, boolean automatic) {
        List<GuestStay> open = inRoom(room);
        LocalDateTime now = LocalDateTime.now();
        open.forEach(stay -> stay.checkOut(now, automatic));
        return stays.saveAll(open);
    }

    @Transactional
    public List<GuestStay> changeDeparture(User room, LocalDate departure) {
        List<GuestStay> open = inRoom(room);
        open.forEach(stay -> stay.changePlannedDeparture(departure));
        return stays.saveAll(open);
    }

    /** The same person (passport / ID number, or name + date of birth) is checked in to a room now. */
    @Transactional(readOnly = true)
    public java.util.Optional<GuestStay> inAnyRoom(String fullName, LocalDate dateOfBirth, String passportNumber) {
        String passport = GuestStay.normalDocument(passportNumber);
        if (passport != null) {
            var byPassport = stays.findByPassportNumberAndCheckedOutAtIsNull(passport).stream().findFirst();
            if (byPassport.isPresent()) return byPassport;
        }
        // Same name + birth date counts as the same person unless both have a (different) passport:
        // two verified documents mean two people (e.g. namesakes), so neither blocks the other.
        String name = normalName(fullName);
        return stays.findByDateOfBirthAndCheckedOutAtIsNull(dateOfBirth).stream()
                .filter(s -> normalName(s.getFullName()).equals(name))
                .filter(s -> passport == null || s.getPassportNumber() == null)
                .findFirst();
    }

    public static String normalName(String name) {
        return name.trim().replaceAll("\\s+", " ").toLowerCase();
    }
}
