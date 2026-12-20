package com.resortclinic.backend.followup;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.patient.PatientService;

/**
 * The ONE place where follow-ups are created and changed. The encounter module (Menna) calls
 * {@link #createFromEncounter} and {@link #completeWithEncounter} – it never keeps its own copy.
 */
@Service
public class FollowUpService {

    /** Clinic hours for patient bookings: 09:00 – 16:30, every 30 minutes. */
    public static final List<LocalTime> CLINIC_SLOTS = buildSlots();

    private final FollowUpRepository followUps;
    private final PatientService patients;

    public FollowUpService(FollowUpRepository followUps, PatientService patients) {
        this.followUps = followUps;
        this.patients = patients;
    }

    private static List<LocalTime> buildSlots() {
        List<LocalTime> slots = new ArrayList<>();
        for (LocalTime t = LocalTime.of(9, 0); t.isBefore(LocalTime.of(17, 0)); t = t.plusMinutes(30)) {
            slots.add(t);
        }
        return List.copyOf(slots);
    }

    @Transactional(readOnly = true)
    public List<FollowUp> all() {
        return followUps.findAllByOrderByDateAscTimeAsc();
    }

    @Transactional(readOnly = true)
    public List<FollowUp> forPatient(Long patientId) {
        return followUps.findByPatientIdOrderByDateAscTimeAsc(patientId);
    }

    @Transactional(readOnly = true)
    public FollowUp get(Long id) {
        return followUps.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Follow-up " + id + " not found."));
    }

    /** Free clinic slots of a day (past times of today are not offered). */
    @Transactional(readOnly = true)
    public List<String> freeSlots(LocalDate date, LocalDate today, LocalTime now) {
        Set<String> taken = followUps.findByDate(date).stream()
                .map(FollowUp::getBookedSlot)
                .filter(s -> s != null)
                .collect(Collectors.toSet());
        return CLINIC_SLOTS.stream()
                .filter(t -> !date.isEqual(today) || t.isAfter(now))
                .filter(t -> !taken.contains(FollowUp.slotKey(date, t)))
                .map(t -> t.toString().substring(0, 5))
                .toList();
    }

    @Transactional
    public FollowUp createByStaff(Long patientId, LocalDate date, LocalTime time, String reason) {
        return create(patientId, null, FollowUp.Source.STAFF, date, time, reason, FollowUp.Status.UPCOMING);
    }

    /** Called by the encounter module when the doctor ticks "Follow-up: Yes". */
    @Transactional
    public FollowUp createFromEncounter(Long patientId, Long encounterId, LocalDate date, LocalTime time,
                                       String reason) {
        return create(patientId, encounterId, FollowUp.Source.ENCOUNTER, date, time, reason,
                FollowUp.Status.UPCOMING);
    }

    /** Patient portal: a request that the nurse confirms or declines. Only clinic slots, not in the past. */
    @Transactional
    public FollowUp book(Long patientId, LocalDate date, LocalTime time, String reason, LocalDate today) {
        if (date.isBefore(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The date is in the past.");
        }
        if (!CLINIC_SLOTS.contains(time)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please choose one of the clinic time slots.");
        }
        return create(patientId, null, FollowUp.Source.PATIENT_BOOKING, date, time, reason,
                FollowUp.Status.REQUESTED);
    }

    @Transactional
    public FollowUp confirm(Long id) {
        FollowUp f = get(id);
        f.confirm();
        return f;
    }

    @Transactional
    public FollowUp decline(Long id) {
        FollowUp f = get(id);
        f.decline();
        return f;
    }

    @Transactional
    public FollowUp markMissed(Long id) {
        FollowUp f = get(id);
        f.markMissed();
        return f;
    }

    @Transactional
    public FollowUp reschedule(Long id, LocalDate date, LocalTime time) {
        FollowUp f = get(id);
        if (followUps.existsByBookedSlotAndIdNot(FollowUp.slotKey(date, time), id)) {
            throw slotTaken(date, time);
        }
        f.reschedule(date, time);
        return f;
    }

    @Transactional
    public FollowUp undoMissed(Long id) {
        FollowUp f = get(id);
        f.undoMissed();
        return f;
    }

    /**
     * Patient portal: book a MISSED appointment again (same reason, a new free time). The new booking is a
     * request the nurse confirms; the missed one stays MISSED (statistics) and links to the new one.
     */
    @Transactional
    public FollowUp rebookMissed(Long patientId, Long missedId, LocalDate date, LocalTime time, LocalDate today) {
        FollowUp missed = get(missedId);
        if (!missed.getPatientId().equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found.");
        }
        if (missed.getStatus() != FollowUp.Status.MISSED || missed.getRebookedAs() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a missed appointment can be booked again, once.");
        }
        FollowUp booking = book(patientId, date, time, missed.getReason(), today);
        missed.markRebooked(booking.getId());
        return booking;
    }

    /** "Start visit": called by the encounter module when the linked encounter is saved. */
    @Transactional
    public FollowUp completeWithEncounter(Long followUpId, Long encounterId) {
        FollowUp f = get(followUpId);
        f.complete(encounterId);
        return f;
    }

    private FollowUp create(Long patientId, Long encounterId, FollowUp.Source source, LocalDate date,
                            LocalTime time, String reason, FollowUp.Status status) {
        patients.get(patientId);   // 404 if the patient does not exist
        if (followUps.existsByBookedSlot(FollowUp.slotKey(date, time))) {
            throw slotTaken(date, time);
        }
        return followUps.save(new FollowUp(patientId, encounterId, source, date, time, reason.trim(), status));
    }

    private static ResponseStatusException slotTaken(LocalDate date, LocalTime time) {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "The time " + date + " " + time + " is already booked. Please choose another time.");
    }
}
