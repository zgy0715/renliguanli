package com.hrms.repository;

import com.hrms.domain.recruitment.RecruitmentStage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RecruitmentStageRepository extends JpaRepository<RecruitmentStage, Long> {

    List<RecruitmentStage> findByCandidateIdOrderByCreatedAtAscIdAsc(Long candidateId);
}
