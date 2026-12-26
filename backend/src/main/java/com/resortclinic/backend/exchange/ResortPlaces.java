package com.resortclinic.backend.exchange;

import com.resortclinic.backend.hotel.Hotels;

/** Reads a room number: "SR-214" is room 214 of the Sunrise Resort. Public resort knowledge, no guest data. */
public final class ResortPlaces {

    public static final String STAFF_HOUSING = "Staff housing";

    private ResortPlaces() {
    }

    public static String hotelOf(String room) {
        return room == null ? null : Hotels.nameOf(room).orElse(null);
    }

    public static String numberOf(String room) {
        return room == null || hotelOf(room) == null ? room : Hotels.roomNumber(room);
    }

    /** ("Sunrise Resort", "214") -> "SR-214"; a place that is not one of the hotels keeps the room as it is. */
    public static String fullRoom(String hotel, String room) {
        if (room == null || room.isBlank()) return null;
        return Hotels.NAMES.entrySet().stream().filter(e -> e.getValue().equals(hotel)).map(e -> e.getKey() + "-" + room)
                .findFirst().orElse(room);
    }
}
