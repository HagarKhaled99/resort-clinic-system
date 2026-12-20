package com.resortclinic.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

class DatabaseErrorAdviceTests {

    @Test
    void theScreenGetsASentenceNotTheSqlWithGuestData() {
        var e = new DataIntegrityViolationException("insert into guest_stays ... 'Katarzyna Nowak', 'PO1290000'");
        var response = new DatabaseErrorAdvice().conflict(e);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("message")).contains("could not be saved").doesNotContain("insert", "Nowak", "PO1290000");
    }
}
