package com.resortclinic.backend.validation;

import java.time.LocalDate;

/**
 * Limits that catch typing mistakes (a birth year of 1700, a stay of 90 years). They are NOT clinical thresholds: a value
 * inside them can still be unusual, a value outside them cannot be true. Used by the hotel and by the clinic; the same
 * limits are in src/utils/plausible.js for the forms.
 */
public final class Plausible {

    /** The oldest person ever documented lived 122 years; nobody in a resort is older than this. */
    public static final int MAX_AGE = 120;
    public static final int MAX_STAY_DAYS = 365;
    public static final LocalDate FIRST_STAY = LocalDate.of(2020, 1, 1);

    /** Letters of any alphabet, no digits: "Anna-Maria O'Neil", "محمد علي" – not "12345" or "???". */
    public static final String NAME = "(?=.*\\p{L})[^\\p{Nd}]*";
    /** At least five letters or digits: "-----" is no passport number. */
    public static final String PASSPORT = "(?=(?:[ -]*[A-Za-z0-9]){5})[A-Za-z0-9 -]{5,20}";
    /** "name@example.com": the standard check alone also accepts "name@example". */
    public static final String EMAIL = "|[^@]+@[^@]+\\.[^@.]{2,}";

    private Plausible() {
    }

    /** What is wrong with this date of birth, or null. */
    public static String birthDateProblem(LocalDate born, LocalDate today) {
        if (born == null) return null;
        if (born.isAfter(today)) return "Date of birth cannot be in the future.";
        if (!born.plusYears(MAX_AGE + 1).isAfter(today)) {
            return "Please check the date of birth: nobody is older than " + MAX_AGE + " years.";
        }
        return null;
    }

    /** What is wrong with these dates of a stay, or null. Every date may be missing. */
    public static String stayProblem(LocalDate arrival, LocalDate departure, LocalDate born, LocalDate today) {
        if (arrival != null) {
            if (born != null && arrival.isBefore(born)) return "The arrival date cannot be before the date of birth.";
            if (arrival.isBefore(FIRST_STAY) || arrival.isAfter(today.plusYears(1))) return "Please check the arrival date.";
        }
        if (departure != null) {
            if (arrival != null && departure.isBefore(arrival)) return "The departure date cannot be before the arrival date.";
            if (departure.isBefore(FIRST_STAY) || departure.isAfter(today.plusYears(2))) return "Please check the departure date.";
            if (arrival != null && arrival.plusDays(MAX_STAY_DAYS).isBefore(departure)) {
                return "Please check the dates: a stay is not longer than one year.";
            }
        }
        return null;
    }
}
