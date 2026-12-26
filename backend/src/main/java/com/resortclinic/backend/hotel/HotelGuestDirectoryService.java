package com.resortclinic.backend.hotel;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.exchange.HotelGuestDirectory;
import com.resortclinic.backend.stay.GuestStay;
import com.resortclinic.backend.stay.StayService;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

/** The hotel's side of the border: hands out name + room (and the random reference), nothing else. */
@Service
public class HotelGuestDirectoryService implements HotelGuestDirectory {

    private static final String EMPLOYEE = "EMP-";

    private final UserRepository users;
    private final StayService stays;
    private final HotelEmployeeRepository employees;

    public HotelGuestDirectoryService(UserRepository users, StayService stays, HotelEmployeeRepository employees) {
        this.users = users;
        this.stays = stays;
        this.employees = employees;
    }

    @Override
    @Transactional(readOnly = true)
    public List<HotelGuest> ofAccount(Long accountId) {
        return users.findById(accountId).map(u -> u.isRoomAccount() ? staying(u) : employee(u)).orElse(List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public List<HotelGuest> inRoom(String roomId) {
        String key = roomId.trim().toLowerCase().replaceAll("^([a-z]+)[\\s-]*(\\d+)$", "$1-$2");
        return users.findByUsername(key).filter(User::isRoomAccount).map(this::staying).orElse(List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isPresent(String reference) {
        if (reference == null) return false;
        if (reference.startsWith(EMPLOYEE)) {
            return users.findById(Long.valueOf(reference.substring(EMPLOYEE.length()))).map(User::isActive).orElse(false);
        }
        Optional<GuestStay> stay = stays.byReference(reference).filter(GuestStay::isOpen);
        return stay.flatMap(s -> users.findById(s.getRoomAccountId())).map(u -> u.canLogIn(LocalDate.now())).orElse(false);
    }

    private List<HotelGuest> staying(User room) {
        if (!room.canLogIn(LocalDate.now())) return List.of();
        return stays.inRoom(room).stream().map(s -> new HotelGuest(s.getGuestRef(), s.getFullName(), s.getRoom())).toList();
    }

    private List<HotelGuest> employee(User account) {
        if (account.getPhoneNumber() == null || !account.isActive()) return List.of();
        String room = employees.findById(account.getId()).map(HotelEmployee::getRoom).orElse(null);
        return List.of(new HotelGuest(EMPLOYEE + account.getId(), account.getFullName(), room));
    }
}
