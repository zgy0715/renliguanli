package com.hrms.controller;

import com.hrms.common.ApiResponse;
import com.hrms.domain.recruitment.Candidate;
import com.hrms.domain.recruitment.JobRequisition;
import com.hrms.common.BizException;
import com.hrms.repository.CandidateRepository;
import com.hrms.repository.JobRequisitionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.transaction.annotation.Transactional;

@RestController
@RequestMapping("/api/recruitment")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','HR','MANAGER')")
public class RecruitmentController {

    private final CandidateRepository candidateRepository;
    private final JobRequisitionRepository jobRepository;

    @GetMapping("/candidates")
    public ApiResponse<List<Candidate>> candidates(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String channel) {
        boolean hasChannel = channel != null && !channel.isBlank();
        boolean hasStatus = status != null && !status.isBlank();
        if (hasChannel) {
            List<Candidate> list = candidateRepository.findByChannelOrderByApplyDateDesc(channel);
            if (hasStatus) {
                return ApiResponse.ok(list.stream().filter(c -> status.equals(c.getStatus())).toList());
            }
            return ApiResponse.ok(list);
        }
        if (hasStatus) {
            return ApiResponse.ok(candidateRepository.findByStatusOrderByApplyDateDesc(status));
        }
        return ApiResponse.ok(candidateRepository.findAllByOrderByApplyDateDesc());
    }

    @GetMapping("/jobs")
    public ApiResponse<List<JobRequisition>> jobs() {
        return ApiResponse.ok(jobRepository.findAllByOrderByCreatedAtDesc());
    }

    /** 新增候选人仅限管理员 / HR（招聘管理属 HR 职能，主管只读） */
    @PostMapping("/candidates")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Candidate> createCandidate(@RequestBody Candidate candidate) {
        if (candidate.getId() != null) throw new BizException("新增候选人不能指定 ID");
        if (candidate.getName() == null || candidate.getName().isBlank()) throw new BizException("候选人姓名不能为空");
        if (candidate.getStatus() == null) candidate.setStatus("简历筛选");
        if (!"简历筛选".equals(candidate.getStatus())) throw new BizException("新候选人应从简历筛选开始");
        candidate.setCreatedAt(LocalDateTime.now());
        return ApiResponse.ok(candidateRepository.save(candidate));
    }

    /** 推进候选人阶段仅限管理员 / HR */
    @PutMapping("/candidates/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    @Transactional
    public ApiResponse<Candidate> updateStatus(@PathVariable Long id, @RequestParam String status) {
        Candidate c = candidateRepository.findById(id).orElseThrow(() -> new BizException("候选人不存在"));
        if (Objects.equals(c.getStatus(), status)) return ApiResponse.ok(c);
        Map<String, String> next = Map.of("简历筛选", "初试", "初试", "复试", "复试", "HR面", "HR面", "Offer", "Offer", "入职");
        boolean active = next.containsKey(c.getStatus());
        if (!active || !(status.equals(next.get(c.getStatus())) || "淘汰".equals(status))) {
            throw new BizException(409, "候选人只能推进到下一阶段或淘汰，终态不能再次流转");
        }
        c.setStatus(status);
        return ApiResponse.ok(candidateRepository.save(c));
    }
}
