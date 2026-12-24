package com.resortclinic.backend.hotel;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** What the hotel's system sends to /api/hotel/... and what it gets back (owner: Menna). */
public final class HotelDtos {

    private HotelDtos() {
    }

    /** The person as the hotel registered them (passport details). Same rules as the patient form. */
    public record Person(
            @NotBlank @Size(max = 100) String fullName,
            @NotNull @PastOrPresent(message = "Date of birth cannot be in the future") LocalDate dateOfBirth,
            @NotBlank @Pattern(regexp = "(?i)FEMALE|MALE", message = "Sex must be FEMALE or MALE") String sex,
            @NotBlank @Size(max = 60) String nationality,
            @Pattern(regexp = "^\\+\\d{1,4} \\d{6,12}$", message = "Phone must look like +20 1001234567") String phone,
            @Size(max = 200) String address,
            @Pattern(regexp = "en|ar|de|it|ru|pl", message = "Language must be en, ar, de, it, ru or pl") String language,
            @Pattern(regexp = "^[A-Za-z0-9 -]{5,20}$", message = "Passport / ID number: 5 to 20 letters or digits") String passportNumber,
            @Size(max = 200) String noPassportReason,
            @jakarta.validation.constraints.Email(message = "Please check the e-mail address") @Size(max = 120) String email) {

        @jakarta.validation.constraints.AssertTrue(message = com.resortclinic.backend.patient.PatientRequest.PASSPORT_RULE)
        public boolean isPassportOrException() {
            return (passportNumber != null && !passportNumber.isBlank())
                    || noPassportReason != null && !noPassportReason.isBlank() && phone != null && !phone.isBlank();
        }

        /** The passport number, or null when the person is registered with the no-passport exception. */
        public String passportOrNull() {
            return passportNumber == null || passportNumber.isBlank() ? null : passportNumber;
        }

        public String reasonOrNull() {
            return passportOrNull() != null || noPassportReason == null || noPassportReason.isBlank() ? null : noPassportReason.trim();
        }
    }

    /**
     * POST /api/hotel/check-in. roomId = hotel code + room number, e.g. "SR-214".
     * guest = the main guest (an adult, phone needed); companions = everybody else in the room (partner, children…).
     * Children (under 18 on the arrival day) get the main guest as parent / guardian.
     * password = the one the guest chose at the desk; empty = the clinic makes a temporary 6-digit one.
     * email = optional e-mail of the main guest (V35): the temporary password and forgot-password codes go there.
     */
    public record CheckInRequest(
            @NotBlank @Pattern(regexp = "(?i)^[a-z]{2}-\\d{2,4}$", message = "Room must look like SR-214") String roomId,
            @NotNull @Valid Person guest,
            @Size(max = 9, message = "At most 10 people per room") List<@Valid Person> companions,
            @NotNull LocalDate arrivalDate,
            @NotNull LocalDate departureDate,
            @Size(min = 4, max = 64, message = "The password needs at least 4 characters") String password,
            @jakarta.validation.constraints.Email(message = "The e-mail address is not valid") @Size(max = 120) String email) {
    }

    /**
     * guests = everybody now in the room, main guest first. No patient records are made at check-in: the clinic sees a
     * guest only when they use the clinic. knownToClinic = names the clinic already had a record for (linked at once).
     */
    public record CheckInResult(String roomId, String hotel, String guestName, List<String> guests, List<String> knownToClinic,
                                LocalDate checkOutDate, String temporaryPassword, boolean emailSent,
                                List<com.resortclinic.backend.stay.StayService.SetupCode> pinSetupCodes) {
    }

    /** POST /api/hotel/rooms/{roomId}/departure – the stay is extended or shortened. */
    public record DepartureRequest(@NotNull LocalDate departureDate) {
    }

    /** POST /api/hotel/employees – a resort employee gets a portal account (username = phone number). */
    public record EmployeeRequest(@NotNull @Valid Person person,
                                  @Size(max = 100) String housing,
                                  @Size(max = 20) String room) {
    }

    public record EmployeeResult(Long patientId, String name, boolean newPatientRecord, String username,
                                 String temporaryPassword) {
    }
}
