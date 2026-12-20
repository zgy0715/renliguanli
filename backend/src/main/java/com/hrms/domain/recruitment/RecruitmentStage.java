package com.hrms.domain.recruitment;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 候选人阶段流转记录（只追加，保留面试/评价/淘汰原因）
 */
@Data
@Entity
@Table(name = "recruit_stage", indexes = {
        @Index(name = "idx_stage_candidate", columnList = "candidateId")
})
public class RecruitmentStage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long candidateId;

    @Column(length = 32)
    private String fromStatus;

    @Column(length = 32)
    private String toStatus;

    private Long operatorId;

    @Column(length = 256)
    private String note;

    private LocalDateTime createdAt;
}
