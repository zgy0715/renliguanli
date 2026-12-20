package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.common.SecurityUtil;
import com.hrms.domain.employee.Contract;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.employee.Transfer;
import com.hrms.domain.org.Position;
import com.hrms.domain.recruitment.Candidate;
import com.hrms.domain.recruitment.JobRequisition;
import com.hrms.domain.recruitment.RecruitmentStage;
import com.hrms.dto.CandidateConvertRequest;
import com.hrms.repository.CandidateRepository;
import com.hrms.repository.ContractRepository;
import com.hrms.repository.DepartmentRepository;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.JobRequisitionRepository;
import com.hrms.repository.PositionRepository;
import com.hrms.repository.RecruitmentStageRepository;
import com.hrms.repository.TransferRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 招聘全链路：候选人阶段留痕 → Offer 后唯一转入职（创建员工/合同/异动记录）→ 回写招聘需求缺口。
 */
@Service
@RequiredArgsConstructor
public class RecruitmentService {

    private static final Set<String> STAGES = Set.of("简历筛选", "初试", "复试", "HR面", "Offer", "入职", "淘汰");

    private final CandidateRepository candidateRepository;
    private final JobRequisitionRepository jobRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final PositionRepository positionRepository;
    private final ContractRepository contractRepository;
    private final TransferRepository transferRepository;
    private final RecruitmentStageRepository stageRepository;
    private final AuditService auditService;

    @Transactional
    public Candidate createCandidate(Candidate candidate) {
        if (!StringUtils.hasText(candidate.getName())) throw new BizException("候选人姓名不能为空");
        String status = StringUtils.hasText(candidate.getStatus()) ? candidate.getStatus() : "简历筛选";
        if (!STAGES.contains(status)) throw new BizException("非法的候选人阶段：" + status);
        if ("入职".equals(status)) throw new BizException("新增候选人不能直接设置为入职，请通过「转为员工」办理");
        if (candidate.getJobId() != null && !jobRepository.existsById(candidate.getJobId())) {
            throw new BizException("关联的招聘需求不存在");
        }
        candidate.setName(candidate.getName().trim());
        candidate.setStatus(status);
        if (candidate.getApplyDate() == null) candidate.setApplyDate(LocalDate.now());
        candidate.setCreatedAt(LocalDateTime.now());
        candidate = candidateRepository.save(candidate);
        logStage(candidate.getId(), null, status, "创建候选人");
        auditService.record("招聘", "CREATE",
                "新增候选人：" + candidate.getName() + "（" + status + "）", candidate.getId(), "SUCCESS");
        return candidate;
    }

    @Transactional
    public Candidate updateStatus(Long id, String status, String note) {
        String to = status == null ? "" : status.trim();
        if (!STAGES.contains(to)) throw new BizException("非法的候选人阶段：" + status);
        if ("入职".equals(to)) {
            throw new BizException("请使用「转为员工」办理入职，以生成员工档案并回写招聘需求");
        }
        Candidate c = candidateRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BizException("候选人不存在"));
        if (c.getConvertedEmployeeId() != null) {
            throw new BizException("该候选人已转为员工，不可再调整阶段");
        }
        if (to.equals(c.getStatus())) return c;
        String from = c.getStatus();
        c.setStatus(to);
        candidateRepository.save(c);
        logStage(id, from, to, note);
        auditService.record("招聘", "UPDATE",
                "候选人 " + c.getName() + " 阶段：" + from + " → " + to
                        + (StringUtils.hasText(note) ? "，说明：" + note.trim() : ""),
                id, "SUCCESS");
        return c;
    }

    @Transactional
    public Map<String, Object> convert(Long candidateId, CandidateConvertRequest req) {
        Candidate c = candidateRepository.findByIdForUpdate(candidateId)
                .orElseThrow(() -> new BizException("候选人不存在"));
        if (c.getConvertedEmployeeId() != null || employeeRepository.existsBySourceCandidateId(candidateId)) {
            throw new BizException("该候选人已转为员工，不能重复转入");
        }
        if (!"Offer".equals(c.getStatus()) && !"入职".equals(c.getStatus())) {
            throw new BizException("仅 Offer 或待入职候选人可以转为员工，当前阶段：" + c.getStatus());
        }
        String employeeNo = req.getEmployeeNo().trim();
        if (employeeRepository.existsByEmployeeNo(employeeNo)) {
            throw new BizException("工号已存在：" + employeeNo);
        }
        if (req.getDepartmentId() == null || !departmentRepository.existsById(req.getDepartmentId())) {
            throw new BizException("所属部门不存在");
        }
        Position position = positionRepository.findById(req.getPositionId())
                .orElseThrow(() -> new BizException("岗位不存在"));
        if (position.getDeptId() != null && !position.getDeptId().equals(req.getDepartmentId())) {
            throw new BizException("所选岗位不属于目标部门");
        }
        if (req.getManagerId() != null) {
            Employee manager = employeeRepository.findById(req.getManagerId())
                    .orElseThrow(() -> new BizException("直属上级不存在"));
            if ("LEFT".equals(manager.getStatus())) throw new BizException("直属上级已离职");
        }
        LocalDate hireDate = req.getHireDate() == null ? LocalDate.now() : req.getHireDate();
        LocalDateTime now = LocalDateTime.now();
        Long operatorId = SecurityUtil.currentUser().id();

        Employee e = new Employee();
        e.setEmployeeNo(employeeNo);
        e.setName(c.getName());
        e.setPhone(c.getPhone());
        e.setEmail(c.getEmail());
        e.setEducation(c.getEducation());
        e.setLevel(req.getLevel());
        e.setDepartment(departmentRepository.findById(req.getDepartmentId()).orElseThrow());
        e.setPosition(position);
        e.setManagerId(req.getManagerId());
        e.setBaseSalary(req.getBaseSalary() == null ? new BigDecimal("8000") : req.getBaseSalary());
        e.setHireDate(hireDate);
        e.setStatus("PROBATION");
        e.setSourceCandidateId(candidateId);
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        e = employeeRepository.save(e);

        Contract contract = new Contract();
        String contractType = StringUtils.hasText(req.getContractType()) ? req.getContractType() : "固定期限";
        contract.setEmployeeId(e.getId());
        contract.setType(contractType);
        contract.setContractNo("HT-" + e.getEmployeeNo());
        contract.setStartDate(hireDate);
        contract.setSignDate(hireDate);
        contract.setEndDate("无固定期限".equals(contractType) ? null
                : (req.getContractEndDate() != null ? req.getContractEndDate() : hireDate.plusYears(3)));
        contract.setStatus("有效");
        contract.setESigned(false);
        contract.setCreatedAt(now);
        contractRepository.save(contract);

        Transfer transfer = new Transfer();
        transfer.setEmployeeId(e.getId());
        transfer.setType("ONBOARD");
        transfer.setToDeptId(req.getDepartmentId());
        transfer.setToPositionId(position.getId());
        transfer.setToLevel(req.getLevel());
        transfer.setEffectiveDate(hireDate);
        transfer.setReason("招聘转入职（候选人 #" + candidateId + "）");
        transfer.setOperatorId(operatorId);
        transfer.setCreatedAt(now);
        transferRepository.save(transfer);

        String fromStatus = c.getStatus();
        c.setStatus("入职");
        c.setConvertedEmployeeId(e.getId());
        JobRequisition job = resolveJob(c);
        if (job != null) {
            c.setJobId(job.getId());
            int filled = (job.getFilled() == null ? 0 : job.getFilled()) + 1;
            int headcount = job.getHeadcount() == null ? 0 : job.getHeadcount();
            job.setFilled(filled);
            if (headcount > 0 && filled >= headcount) job.setStatus("FILLED");
            jobRepository.save(job);
        }
        candidateRepository.save(c);
        logStage(candidateId, fromStatus, "入职", "转入职，创建员工 " + e.getEmployeeNo());
        auditService.record("招聘", "UPDATE",
                "候选人 " + c.getName() + " 转为员工（工号 " + employeeNo + "）"
                        + (job != null ? "，招聘需求「" + job.getTitle() + "」已入职 " + job.getFilled() + "/" + job.getHeadcount() : ""),
                candidateId, "SUCCESS");
        auditService.record("员工档案", "CREATE",
                "招聘转入职：" + e.getName() + "（" + e.getEmployeeNo() + "），来源候选人 #" + candidateId,
                e.getId(), "SUCCESS");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("employee", e);
        result.put("candidate", c);
        result.put("job", job);
        return result;
    }

    @Transactional(readOnly = true)
    public List<RecruitmentStage> stages(Long candidateId) {
        return stageRepository.findByCandidateIdOrderByCreatedAtAscIdAsc(candidateId);
    }

    private JobRequisition resolveJob(Candidate c) {
        if (c.getJobId() != null) {
            return jobRepository.findById(c.getJobId()).orElse(null);
        }
        if (!StringUtils.hasText(c.getPosition())) return null;
        List<JobRequisition> matched = jobRepository.findByTitleAndStatusOrderByIdAsc(c.getPosition().trim(), "OPEN");
        return matched.isEmpty() ? null : matched.get(0);
    }

    private void logStage(Long candidateId, String from, String to, String note) {
        RecruitmentStage stage = new RecruitmentStage();
        stage.setCandidateId(candidateId);
        stage.setFromStatus(from);
        stage.setToStatus(to);
        stage.setOperatorId(SecurityUtil.currentUser().id());
        if (StringUtils.hasText(note)) {
            String n = note.trim();
            stage.setNote(n.length() > 256 ? n.substring(0, 256) : n);
        }
        stage.setCreatedAt(LocalDateTime.now());
        stageRepository.save(stage);
    }
}
