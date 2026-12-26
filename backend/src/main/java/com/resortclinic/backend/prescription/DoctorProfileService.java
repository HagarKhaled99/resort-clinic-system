package com.resortclinic.backend.prescription;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The head of a prescription: the clinic and the doctor's professional details, as the doctor entered them (empty until then). */
@Service
public class DoctorProfileService {

    public record Profile(String doctorName, String professionalTitle, String registrationNumber, String clinicName,
                          String clinicAddress, String clinicPhone) {
    }

    public record Change(@Size(max = 150) String professionalTitle, @Size(max = 60) String registrationNumber,
                         @NotBlank @Size(max = 120) String clinicName, @Size(max = 200) String clinicAddress,
                         @Size(max = 30) String clinicPhone) {
    }

    private final JdbcTemplate jdbc;

    public DoctorProfileService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Profile get(Long doctorId) {
        return jdbc.queryForObject("""
                SELECT u.full_name, p.professional_title, p.registration_number, c.clinic_name, c.clinic_address, c.clinic_phone
                FROM users u LEFT JOIN doctor_profiles p ON p.user_id = u.id CROSS JOIN clinic_settings c
                WHERE u.id = ? AND c.id = 1""", (rs, n) -> new Profile(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6)), doctorId);
    }

    @Transactional
    public Profile change(Long doctorId, Change c) {
        if (jdbc.update("UPDATE doctor_profiles SET professional_title = ?, registration_number = ?, updated_at = CURRENT_TIMESTAMP WHERE user_id = ?",
                clean(c.professionalTitle()), clean(c.registrationNumber()), doctorId) == 0) {
            jdbc.update("INSERT INTO doctor_profiles (user_id, professional_title, registration_number) VALUES (?, ?, ?)", doctorId,
                    clean(c.professionalTitle()), clean(c.registrationNumber()));
        }
        jdbc.update("UPDATE clinic_settings SET clinic_name = ?, clinic_address = ?, clinic_phone = ? WHERE id = 1",
                c.clinicName().trim(), clean(c.clinicAddress()), clean(c.clinicPhone()));
        return get(doctorId);
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
