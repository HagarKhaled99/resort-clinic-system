package com.resortclinic.backend.patient;

import java.time.LocalDate;

/** What the API returns for a patient. "age" is calculated on the fly, never stored. */
public record PatientDto(
        Long id, String fullName, LocalDate dateOfBirth, int age, String sex, String nationality,
        String phone, String address, String patientType, String placeOfStay, String room,
        String allergies, String chronicDiseases, String currentMedicines,
        String language, LocalDate arrivalDate, LocalDate departureDate, String passportNumber,
        String noPassportReason, String allergyStatus, String email, Long guardianPatientId,
        String travelCompany, String tourGuidePhone) {

    public static PatientDto from(Patient p) {
        return new PatientDto(p.getId(), p.getFullName(), p.getDateOfBirth(), p.ageOn(LocalDate.now()),
                p.getSex().name(), p.getNationality(), p.getPhone(), p.getAddress(),
                p.getPatientType().name(), p.getPlaceOfStay(), p.getRoom(),
                p.getAllergies(), p.getChronicDiseases(), p.getCurrentMedicines(),
                p.getLanguage(), p.getArrivalDate(), p.getDepartureDate(), p.getPassportNumber(),
                p.getNoPassportReason(), p.getAllergyStatus().name(), p.getEmail(), p.getGuardianPatientId(),
                p.getTravelCompany(), p.getTourGuidePhone());
    }
}
