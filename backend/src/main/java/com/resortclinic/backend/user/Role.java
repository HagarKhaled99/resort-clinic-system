package com.resortclinic.backend.user;

import com.fasterxml.jackson.annotation.JsonCreator;

/** Who is logged in. Stored in the database as DOCTOR / NURSE / PATIENT. */
public enum Role {
    DOCTOR,
    NURSE,
    /** A patient with a limited account (booking + emergency reporting only). */
    PATIENT;

    /** Accepts "doctor", "Doctor" or "DOCTOR" from the frontend. */
    @JsonCreator
    public static Role from(String value) {
        return Role.valueOf(value.trim().toUpperCase());
    }
}
