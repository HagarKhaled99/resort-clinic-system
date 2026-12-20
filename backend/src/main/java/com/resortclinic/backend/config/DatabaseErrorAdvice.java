package com.resortclinic.backend.config;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Dec 2026: a failed insert showed the whole SQL statement on the hotel desk – with the guest's name, address and
 * passport number in it. The screen now gets a short sentence; the log gets only the kind of error, no guest data.
 */
@RestControllerAdvice
public class DatabaseErrorAdvice {

    private static final Logger log = LoggerFactory.getLogger(DatabaseErrorAdvice.class);

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> conflict(DataIntegrityViolationException e) {
        Throwable root = e.getMostSpecificCause();
        log.warn("Database rule broken: {}", root.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message",
                "This could not be saved because it conflicts with data already in the system. "
                        + "Check the details and try again; if it happens again, tell the clinic's IT contact."));
    }
}
