package com.resortclinic.backend.stay;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.hotel.Hotels;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientIdentityService;
import com.resortclinic.backend.patient.PatientRepository;
import com.resortclinic.backend.patient.PatientRequest;
import com.resortclinic.backend.user.User;

/**
 * The people in a hotel room and when they become clinic patients (owner: Hagar; Flyway V20).
 *
 * The hotel registers everybody in the room at check-in, but the clinic does not see them: a hotel guest becomes a
 * patient only when they use the clinic – they book an appointment, send the intake form or report an emergency in the
 * room portal, or the nurse registers them as a walk-in (useClinic). A guest the clinic already knew (same name and
 * date of birth, e.g. last year's stay) keeps their record, so their history and planned follow-ups stay with them.
 */
@Service
public class RoomGuestService {

    /** One person in the room, as the room portal and the clinic's room look-up show them. */
    public record RoomGuestDto(Long stayId, String name, LocalDate dateOfBirth, String sex, String nationality,
                               String language, boolean child, Long guardianStayId, String guardianName, boolean mainGuest,
                               Long patientId, String room, String hotel, LocalDate arrivalDate, LocalDate departureDate,
                               String passportNumber, String noPassportReason) {
    }

    private final GuestStayRepository stays;
    private final PatientRepository patients;
    private final StayService stayService;
    private final PatientIdentityService identity;

    public RoomGuestService(GuestStayRepository stays, PatientRepository patients, StayService stayService,
                            PatientIdentityService identity) {
        this.stays = stays;
        this.patients = patients;
        this.stayService = stayService;
        this.identity = identity;
    }

    @Transactional(readOnly = true)
    public List<RoomGuestDto> guests(User room) {
        List<GuestStay> inRoom = stayService.inRoom(room);
        Map<Long, GuestStay> byId = inRoom.stream().collect(Collectors.toMap(GuestStay::getId, Function.identity()));
        return inRoom.stream().map(s -> {
            GuestStay guardian = s.getGuardianStayId() == null ? null : byId.get(s.getGuardianStayId());
            return new RoomGuestDto(s.getId(), s.getFullName(), s.getDateOfBirth(), s.getSex(), s.getNationality(),
                    s.getLanguage(), s.isChild(), s.getGuardianStayId(), guardian == null ? null : guardian.getFullName(),
                    s.isMainGuest(), s.getPatientId(), s.getRoom(), s.getHotel(), s.getArrivalDate(), s.getPlannedDeparture(),
                    s.getPassportNumber(), s.getNoPassportReason());
        }).toList();
    }

    /**
     * The room portal's list: everybody in the room, WITHOUT date of birth, passport / ID number or no-passport reason –
     * the room login is shared, and those details are what the identity check asks for (G2).
     */
    @Transactional(readOnly = true)
    public List<RoomGuestDto> guestsForPortal(User room) {
        return guests(room).stream().map(g -> new RoomGuestDto(g.stayId(), g.name(), null, g.sex(), g.nationality(),
                g.language(), g.child(), g.guardianStayId(), g.guardianName(), g.mainGuest(), g.patientId(), g.room(), g.hotel(),
                g.arrivalDate(), g.departureDate(), null, null)).toList();
    }

    /** Patient records of the people in the room who have used the clinic. */
    @Transactional(readOnly = true)
    public List<Long> patientIds(User room) {
        return stayService.inRoom(room).stream().map(GuestStay::getPatientId).filter(Objects::nonNull).toList();
    }

    /**
     * The guest uses the clinic: their patient record is made from the hotel's details – or the record the clinic already
     * had is linked – and returned. Nothing happens if the guest is a patient already.
     */
    @Transactional
    public Patient useClinic(User room, Long stayId) {
        GuestStay stay = stayService.inRoom(room).stream().filter(s -> s.getId().equals(stayId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "This person is not checked in to room " + room.getUsername().toUpperCase() + "."));
        if (stay.getPatientId() != null) {
            return patients.findById(stay.getPatientId()).orElseThrow();
        }
        String phone = stay.getPhone() != null ? stay.getPhone() : contactPhone(stay);
        Patient patient = findKnown(stay.getFullName(), stay.getDateOfBirth(), stay.getPassportNumber()).orElseGet(() -> new Patient(new PatientRequest(
                stay.getFullName(), stay.getDateOfBirth(), stay.getSex(), stay.getNationality(), phone, stay.getAddress(),
                Patient.Type.GUEST.name(), null, null, null, null, null, stay.getLanguage(), null, null, stay.getPassportNumber(),
                stay.getNoPassportReason())));
        patient.updateFromHotel(Patient.Type.GUEST, stay.getHotel(), Hotels.roomNumber(stay.getRoom()), stay.getArrivalDate(),
                stay.getPlannedDeparture(), phone, stay.getAddress(), stay.getNationality(), stay.getLanguage(),
                stay.getPassportNumber(), stay.getNoPassportReason());
        boolean isNew = patient.getId() == null;
        patient = patients.save(patient);
        if (isNew) {
            // G1: the same name + date of birth (or phone, or a passport of another patient type) is NOT linked
            // automatically – the clinic decides (patient_identity_reviews)
            identity.openReviews(patient.getId(), identity.candidates(patient.getFullName(), patient.getDateOfBirth(),
                    patient.getPhone(), patient.getPassportNumber(), patient.getId()), "ROOM_PORTAL");
        }
        stay.linkPatient(patient.getId());
        stays.save(stay);
        return patient;
    }

    /** A child (or a companion without a phone) is reached through the guardian, else the main guest of the room. */
    private String contactPhone(GuestStay stay) {
        List<GuestStay> inRoom = stays.findByRoomAccountIdAndCheckedOutAtIsNullOrderByMainGuestDescIdAsc(stay.getRoomAccountId());
        return inRoom.stream().filter(s -> s.getId().equals(stay.getGuardianStayId())).map(GuestStay::getPhone)
                .filter(Objects::nonNull).findFirst()
                .or(() -> inRoom.stream().filter(GuestStay::isMainGuest).map(GuestStay::getPhone).filter(Objects::nonNull).findFirst())
                .orElse(null);
    }

    /**
     * A hotel guest the clinic already knows FOR CERTAIN: the same passport / ID number of a hotel-guest record.
     * Since the review of Dec 2026 (gap G1) the same name + date of birth is no longer linked automatically: a new record
     * is made and listed as a possible duplicate for a nurse or the doctor (PatientIdentityService), who can merge it.
     */
    @Transactional(readOnly = true)
    public Optional<Patient> findKnown(String fullName, LocalDate dateOfBirth, String passportNumber) {
        String passport = Patient.normalPassport(passportNumber);
        if (passport == null) return Optional.empty();
        return patients.findByPassportNumber(passport).stream()
                .filter(p -> p.getPatientType() == Patient.Type.GUEST && p.getMergedIntoId() == null).findFirst();
    }

    /** The same person (passport / ID number, or name + date of birth) is checked in to a room now. */
    @Transactional(readOnly = true)
    public Optional<GuestStay> inAnyRoom(String fullName, LocalDate dateOfBirth, String passportNumber) {
        String passport = Patient.normalPassport(passportNumber);
        if (passport != null) {
            Optional<GuestStay> byPassport = stays.findByPassportNumberAndCheckedOutAtIsNull(passport).stream().findFirst();
            if (byPassport.isPresent()) return byPassport;
        }
        // Same name + birth date counts as the same person unless both have a (different) passport:
        // two verified documents mean two people (e.g. namesakes), so neither blocks the other.
        String name = normalName(fullName);
        return stays.findByDateOfBirthAndCheckedOutAtIsNull(dateOfBirth).stream()
                .filter(s -> normalName(s.getFullName()).equals(name))
                .filter(s -> passport == null || Patient.normalPassport(s.getPassportNumber()) == null)
                .findFirst();
    }

    public static String normalName(String name) {
        return name.trim().replaceAll("\\s+", " ").toLowerCase();
    }
}
