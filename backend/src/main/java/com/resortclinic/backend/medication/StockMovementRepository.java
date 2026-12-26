package com.resortclinic.backend.medication;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    @Query("SELECT s FROM StockMovement s JOIN FETCH s.batch b JOIN FETCH b.medication ORDER BY s.createdAt DESC, s.id DESC")
    List<StockMovement> findAllNewestFirst();

    @Query("SELECT s FROM StockMovement s JOIN FETCH s.batch WHERE s.prescriptionId = ?1 ORDER BY s.id")
    List<StockMovement> findByPrescriptionId(Long prescriptionId);
}
