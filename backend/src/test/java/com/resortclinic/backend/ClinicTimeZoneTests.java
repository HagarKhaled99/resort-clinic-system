package com.resortclinic.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;

import org.junit.jupiter.api.Test;

/** The server runs on the resort's clock, not the host's (Render = UTC). */
class ClinicTimeZoneTests {

    @Test
    void theResortClockIsCairoUnlessAnotherZoneIsSet() {
        assertThat(BackendApplication.clinicZone(null)).isEqualTo(ZoneId.of("Africa/Cairo"));
        assertThat(BackendApplication.clinicZone("  ")).isEqualTo(ZoneId.of("Africa/Cairo"));
        assertThat(BackendApplication.clinicZone("Not/AZone")).isEqualTo(ZoneId.of("Africa/Cairo"));
        assertThat(BackendApplication.clinicZone("Europe/Berlin")).isEqualTo(ZoneId.of("Europe/Berlin"));
    }
}
