package com.resortclinic.backend.auth;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoginCodeRepository extends JpaRepository<LoginCode, Long> {

    Optional<LoginCode> findFirstByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(Long userId);

    List<LoginCode> findByUserIdAndUsedAtIsNull(Long userId);

    long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime since);
}
