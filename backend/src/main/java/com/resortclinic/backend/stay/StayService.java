package com.resortclinic.backend.stay;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import java.security.SecureRandom;

import org.springframework.security.crypto.password.PasswordEncoder;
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

    /** One guest's one-time PIN setup code – shown to the reception once, kept only as a hash. */
    public record SetupCode(Long stayId, String name, String code) {
    }

    private static final String CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O, 1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PasswordEncoder passwordEncoder;

    public StayService(GuestStayRepository stays, PasswordEncoder passwordEncoder) {
        this.stays = stays;
        this.passwordEncoder = passwordEncoder;
    }

    /** G2: a new one-time PIN setup code for each of these guests (replaces an unused one). */
    @Transactional
    public List<SetupCode> issueSetupCodes(List<GuestStay> guests) {
        List<SetupCode> codes = new ArrayList<>();
        for (GuestStay stay : guests) {
            StringBuilder code = new StringBuilder();
            for (int k = 0; k < 8; k++) code.append(CODE_LETTERS.charAt(RANDOM.nextInt(CODE_LETTERS.length())));
            stay.setPinSetupCodeHash(passwordEncoder.encode(code.toString()));
            stays.save(stay);
            codes.add(new SetupCode(stay.getId(), stay.getFullName(), code.toString()));
        }
        return codes;
    }

    /** The code as typed: upper case, without spaces or dashes. */
    public static String normalCode(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * Check-in of everybody in the room. Stays still open in the room (the guests before left without a check-out) are
     * closed first. knownPatients: index in "people" → the clinic's patient record of a guest it already knew.
     * Children get the main guest as guardian.
     */
    @Transactional
    public List<GuestStay> open(User room, String hotel, LocalDate arrival, LocalDate departure,
                                List<PersonDetails> people, Map<Integer, Long> knownPatients) {
        close(room, true);
        List<GuestStay> opened = new ArrayList<>();
        Long mainStayId = null;
        for (int i = 0; i < people.size(); i++) {
            PersonDetails person = people.get(i);
            boolean main = i == 0;
            Long guardian = !main && GuestStay.isChild(person.dateOfBirth(), arrival) ? mainStayId : null;
            GuestStay stay = new GuestStay(room.getId(), room.getUsername(), hotel, arrival, departure, person, main, guardian);
            if (knownPatients.containsKey(i)) stay.linkPatient(knownPatients.get(i));
            stay = stays.save(stay);
            if (main) mainStayId = stay.getId();
            opened.add(stay);
        }
        return opened;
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
}
