package com.resortclinic.backend.dss;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.dss.DssDtos.ClinicalRequest;
import com.resortclinic.backend.dss.DssDtos.ClinicalResult;
import com.resortclinic.backend.dss.DssDtos.MedicationRequest;
import com.resortclinic.backend.dss.DssDtos.MedicationResult;
import com.resortclinic.backend.exchange.ResortPlaces;
import com.resortclinic.backend.user.CurrentUserService;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;

import jakarta.validation.Valid;

/**
 * Rule-based decision support (clinic staff only – patients get 403, the hotel only sees possible clusters).
 *   POST /api/dss/clinical                 doctor + nurse: alerts and NEWS2 for the visit form as it is now
 *   POST /api/dss/medication               doctor: medication safety of the prescription lines
 *   POST /api/dss/suggestions              doctor: suspected diagnoses and investigations to consider (rules SUG-…)
 *   GET  /api/dss/surveillance?asOf=…      doctor: possible clusters (Monthly Statistics); hotel: per hotel only, no rooms or patients
 *   GET  /api/dss/patients/{id}/alerts     doctor + nurse: what the DSS showed for a patient (audit)
 * The rule texts and approvals are in DssRuleController.
 */
@RestController
public class DssController {

    private final ClinicalDecisionService clinical;
    private final MedicationSafetyService medication;
    private final SurveillanceService surveillance;
    private final DssAlertLog log;
    private final SuggestionService suggestions;
    private final CurrentUserService currentUser;

    public DssController(ClinicalDecisionService clinical, MedicationSafetyService medication,
                         SurveillanceService surveillance, DssAlertLog log, SuggestionService suggestions,
                         CurrentUserService currentUser) {
        this.clinical = clinical;
        this.medication = medication;
        this.surveillance = surveillance;
        this.log = log;
        this.suggestions = suggestions;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/dss/clinical")
    @PreAuthorize("hasRole('DOCTOR')") // clinical interpretation: doctor only (instructor feedback)
    public ClinicalResult clinical(@Valid @RequestBody ClinicalRequest request) {
        return clinical.evaluate(request);
    }

    @PostMapping("/api/dss/medication")
    @PreAuthorize("hasRole('DOCTOR')")
    public MedicationResult medication(@Valid @RequestBody MedicationRequest request) {
        return medication.evaluate(request);
    }

    @PostMapping("/api/dss/suggestions")
    @PreAuthorize("hasRole('DOCTOR')")
    public DssDtos.SuggestionResult suggestions(@Valid @RequestBody DssDtos.SuggestionRequest request) {
        return suggestions.evaluate(request);
    }

    /** What the doctor already acknowledged for a saved visit (not asked again when the visit is corrected). */
    @GetMapping("/api/dss/encounters/{encounterId}/acknowledgements")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<DssAlertLog.Acknowledged> acknowledgements(@PathVariable Long encounterId) {
        return log.acknowledgedFor(encounterId);
    }

    @GetMapping("/api/dss/surveillance")
    @PreAuthorize("hasAnyRole('DOCTOR','HOTEL')")
    public SurveillanceService.Result surveillance(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        LocalDate day = asOf == null ? LocalDate.now() : asOf;
        User me = currentUser.require(jwt);
        return me.getRole() == Role.HOTEL
                ? surveillance.forHotel(day, me.getHotelCode() == null ? null : ResortPlaces.hotelOf(me.getHotelCode() + "-1"))
                : surveillance.evaluate(day);
    }

    @GetMapping("/api/dss/patients/{patientId}/alerts")
    @PreAuthorize("hasRole('DOCTOR')") // clinical interpretation: doctor only (instructor feedback)
    public List<DssAlertLog.LogEntry> alerts(@PathVariable Long patientId) {
        return log.forPatient(patientId);
    }
}
