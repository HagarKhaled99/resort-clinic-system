package com.resortclinic.backend.exchange;

import java.util.List;

/**
 * THE ONLY CONNECTION between the hotel system and the clinic system (doctor's feedback, Dec 2026).
 *
 * The clinic may learn exactly two things about a hotel guest: the NAME and the ROOM NUMBER. Everything else – date of
 * birth, passport, phone, e-mail, nationality, dates of the stay – the clinic asks the patient itself.
 * {@code reference} is a random key without any personal information. It exists because a name and a room are not an
 * identity (names repeat, rooms change): the clinic uses it to know that it still speaks about the same person.
 *
 * Nothing flows the other way: the hotel is never told who uses the clinic. ArchitectureBoundaryTests checks that no
 * other class crosses the border.
 */
public interface HotelGuestDirectory {

    record HotelGuest(String reference, String name, String room) {
    }

    /** The people a signed-in account stands for: everybody staying in the room now, or the one resort employee. */
    List<HotelGuest> ofAccount(Long accountId);

    /** The people staying in this room now ("SR-214"); empty when the room is free or unknown. */
    List<HotelGuest> inRoom(String roomId);

    /** Is this person still staying in the hotel (or still employed)? Ends the clinic's portal access after check-out. */
    boolean isPresent(String reference);
}
