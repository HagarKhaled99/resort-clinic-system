package com.resortclinic.backend.hotel;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A resort employee in the hotel's own staff file (table hotel.employees, Flyway V950). Not a clinic patient. */
@Entity
@Table(name = "employees", schema = "hotel")
public class HotelEmployee {

    /** The employee's portal account. */
    @Id
    @Column(name = "user_id")
    private Long userId;
    @Column(nullable = false)
    private String fullName;
    @Column(nullable = false)
    private LocalDate dateOfBirth;
    @Column(nullable = false)
    private String sex;
    @Column(nullable = false)
    private String nationality;
    private String phone;
    private String address;
    private String language;
    private String passportNumber;
    private String noPassportReason;
    private String housing;
    private String room;

    protected HotelEmployee() {
        // for JPA
    }

    public HotelEmployee(Long userId, HotelDtos.Person p, String housing, String room) {
        this.userId = userId;
        this.fullName = p.fullName().trim();
        this.dateOfBirth = p.dateOfBirth();
        this.sex = p.sex().toUpperCase();
        this.nationality = p.nationality().trim();
        this.phone = p.phone();
        this.address = p.address();
        this.language = p.language();
        this.passportNumber = com.resortclinic.backend.stay.GuestStay.normalDocument(p.passportNumber());
        this.noPassportReason = p.reasonOrNull();
        this.housing = housing;
        this.room = room;
    }

    public Long getUserId() { return userId; }
    public String getFullName() { return fullName; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public String getRoom() { return room; }
}
