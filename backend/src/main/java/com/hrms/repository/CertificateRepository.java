package com.hrms.repository;

import com.hrms.domain.hr.Certificate;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CertificateRepository extends JpaRepository<Certificate, Long> {

    List<Certificate> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId);

    List<Certificate> findByStatusOrderByCreatedAtDesc(String status);

    List<Certificate> findAllByOrderByCreatedAtDescIdDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Certificate c where c.id = :id")
    Optional<Certificate> findByIdForUpdate(@Param("id") Long id);

    boolean existsByEmployeeId(Long employeeId);
}
