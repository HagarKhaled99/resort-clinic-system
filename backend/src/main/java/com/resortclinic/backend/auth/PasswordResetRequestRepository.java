package com.resortclinic.backend.auth;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PasswordResetRequestRepository extends JpaRepository<PasswordResetRequest, Long> {

    List<PasswordResetRequest> findByStatusOrderByRequestedAtAsc(String status);

    boolean existsByUserIdAndStatus(Long userId, String status);
}
