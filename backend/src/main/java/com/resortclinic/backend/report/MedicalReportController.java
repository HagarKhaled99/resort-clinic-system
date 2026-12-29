package com.resortclinic.backend.report;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.user.CurrentUserService;

/** GET /api/patients/{id}/medical-report/html | /pdf – doctor only; the hotel, the nurse and the portal have no access. */
@RestController
@PreAuthorize("hasRole('DOCTOR')")
public class MedicalReportController {

    private final MedicalReportService service;
    private final CurrentUserService currentUser;

    public MedicalReportController(MedicalReportService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/patients/{id}/medical-report/html")
    public ResponseEntity<String> html(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().contentType(new MediaType("text", "html", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CACHE_CONTROL, "no-store").body(service.html(id, currentUser.require(jwt).getId()));
    }

    @GetMapping("/api/patients/{id}/medical-report/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("medical-report-" + id + ".pdf").build().toString())
                .body(service.pdf(id, currentUser.require(jwt).getId()));
    }
}
