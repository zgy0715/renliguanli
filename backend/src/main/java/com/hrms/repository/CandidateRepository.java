package com.hrms.repository;

import com.hrms.domain.recruitment.Candidate;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CandidateRepository extends JpaRepository<Candidate, Long> {

    List<Candidate> findByStatusOrderByApplyDateDesc(String status);

    List<Candidate> findByChannelOrderByApplyDateDesc(String channel);

    List<Candidate> findAllByOrderByApplyDateDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Candidate c where c.id = :id")
    Optional<Candidate> findByIdForUpdate(@Param("id") Long id);
}
