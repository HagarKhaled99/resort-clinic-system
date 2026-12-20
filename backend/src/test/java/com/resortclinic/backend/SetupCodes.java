package com.resortclinic.backend;

import org.springframework.jdbc.core.JdbcTemplate;

/** G2 tests: gives a guest the one-time PIN setup code DEMO2468 (the same BCrypt hash as the demo data, V909). */
public final class SetupCodes {

    public static final String CODE = "DEMO2468";
    public static final String HASH = "$2a$10$IcMG814r20Zu4R9q6ypMcuXzOs3sEdbGItcmUISSpl7ftF..k/W3i";

    private SetupCodes() {
    }

    public static void give(JdbcTemplate jdbc, jakarta.persistence.EntityManager em, Object stayId) {
        em.flush(); // the check-in's own code must not overwrite this one later
        jdbc.update("UPDATE guest_stays SET pin_setup_code_hash = ? WHERE id = ?", HASH, ((Number) stayId).longValue());
        em.clear();
    }
}
