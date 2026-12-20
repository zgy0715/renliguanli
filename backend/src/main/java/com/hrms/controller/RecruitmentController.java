package com.hrms.controller;

import com.hrms.common.ApiResponse;
import com.hrms.domain.recruitment.Candidate;
import com.hrms.domain.recruitment.JobRequisition;
import com.hrms.domain.recruitment.RecruitmentStage;
import com.hrms.dto.CandidateConvertRequest;
import com.hrms.repository.CandidateRepository;
import com.hrms.repository.JobRequisitionRepository;
import com.hrms.service.RecruitmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/recruitment")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','HR','MANAGER')")
public class RecruitmentController {

    private final CandidateRepository candidateRepository;
    private final JobRequisitionRepository jobRepository;
    private final RecruitmentService recruitmentService;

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

    @PostMapping("/candidates")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Candidate> createCandidate(@RequestBody Candidate candidate) {
        return ApiResponse.ok(recruitmentService.createCandidate(candidate));
    }

    /** 推进候选人阶段（禁止直接流转到「入职」，需使用转为员工接口） */
    @PutMapping("/candidates/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Candidate> updateStatus(@PathVariable Long id, @RequestParam String status,
                                               @RequestParam(required = false) String note) {
        return ApiResponse.ok(recruitmentService.updateStatus(id, status, note));
    }

    /** 候选人转为员工：唯一约束防重复转入，并回写招聘需求已入职人数 */
    @PostMapping("/candidates/{id}/convert")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Map<String, Object>> convert(@PathVariable Long id,
                                                    @Valid @RequestBody CandidateConvertRequest request) {
        return ApiResponse.ok(recruitmentService.convert(id, request));
    }

    /** 候选人阶段流转记录 */
    @GetMapping("/candidates/{id}/stages")
    @PreAuthorize("hasAnyRole('ADMIN','HR','MANAGER')")
    public ApiResponse<List<RecruitmentStage>> stages(@PathVariable Long id) {
        return ApiResponse.ok(recruitmentService.stages(id));
    }
}
