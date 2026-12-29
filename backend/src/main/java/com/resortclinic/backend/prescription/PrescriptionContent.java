package com.resortclinic.backend.prescription;

import java.time.LocalDate;
import java.util.List;

/**
 * Everything that is printed on a prescription – and nothing else. Frozen as JSON when the doctor issues it. Suspected
 * diagnoses, notes, decision-support warnings, scores and override reasons have no field here, so they cannot get out.
 * requests, treatments, instructions and followUp: only in prescriptions issued before Dec 29, 2026, which stay as they were.
 */
public record PrescriptionContent(String clinicName, String clinicAddress, String clinicPhone, String doctorName,
                                  String doctorTitle, String registrationNumber, String patientName, LocalDate visitDate,
                                  List<String> diagnoses, List<Medicine> medicines, List<Request> requests,
                                  List<String> treatments, List<String> instructions, String followUp) {

    public record Medicine(String name, String activeIngredient, String strength, String dose, String frequency, String duration,
                           String route, Integer quantity, String instructions, boolean fromClinic) {
    }

    /** A laboratory test or imaging the doctor requested. */
    public record Request(String type, String label) {
    }

    boolean isEmpty() {
        return medicines.isEmpty();
    }
}
