package com.hrms.repository;

import com.hrms.domain.payroll.PayrollBatch;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PayrollBatchRepository extends JpaRepository<PayrollBatch, Long> {

    Optional<PayrollBatch> findByPayMonth(String payMonth);

    java.util.List<PayrollBatch> findAllByOrderByPayMonthDescIdDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from PayrollBatch b where b.payMonth = :month")
    Optional<PayrollBatch> findByPayMonthForUpdate(@Param("month") String payMonth);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from PayrollBatch b where b.id = :id")
    Optional<PayrollBatch> findByIdForUpdate(@Param("id") Long id);
}
