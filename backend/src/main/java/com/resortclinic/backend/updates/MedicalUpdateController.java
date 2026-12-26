package com.resortclinic.backend.updates;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Doctor only.
 *   GET  /api/medical-updates?q=&specialty=&type=&from=&to=   stored headlines + the state of every source
 *   POST /api/medical-updates/refresh                         ask the sources again (at most every 15 minutes)
 */
@RestController
@PreAuthorize("hasRole('DOCTOR')")
public class MedicalUpdateController {

    private final MedicalUpdateService service;

    public MedicalUpdateController(MedicalUpdateService service) {
        this.service = service;
    }

    @GetMapping("/api/medical-updates")
    public MedicalUpdateService.Page list(@RequestParam(required = false) String q, @RequestParam(required = false) String specialty,
                                          @RequestParam(required = false) String type,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.list(q, specialty, type, from, to);
    }

    @PostMapping("/api/medical-updates/refresh")
    public MedicalUpdateService.Page refresh() {
        service.refresh();
        return service.list(null, null, null, null, null);
    }
}
