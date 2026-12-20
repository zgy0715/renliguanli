package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.common.SecurityUtil;
import com.hrms.domain.employee.Contract;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.employee.Transfer;
import com.hrms.domain.hr.Todo;
import com.hrms.domain.org.Department;
import com.hrms.domain.org.Position;
import com.hrms.domain.system.User;
import com.hrms.dto.OnboardRequest;
import com.hrms.dto.LifecycleRequest;
import com.hrms.repository.ContractRepository;
import com.hrms.repository.DepartmentRepository;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.PositionRepository;
import com.hrms.repository.TodoRepository;
import com.hrms.repository.TransferRepository;
import com.hrms.repository.UserRepository;
import com.hrms.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 员工入转调离业务动作：与普通资料编辑分离，动作完成后同步档案、组织关系、合同、账号、待办与历史记录。
 */
@Service
@RequiredArgsConstructor
public class EmployeeLifecycleService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final PositionRepository positionRepository;
    private final ContractRepository contractRepository;
    private final TransferRepository transferRepository;
    private final UserRepository userRepository;
    private final TodoRepository todoRepository;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public Map<String, Object> onboard(OnboardRequest req) {
        String employeeNo = req.getEmployeeNo().trim();
        if (employeeRepository.existsByEmployeeNo(employeeNo)) {
            throw new BizException("工号已存在：" + employeeNo);
        }
        validateOrg(req.getDepartmentId(), req.getPositionId(), req.getManagerId(), null);

        Employee e = new Employee();
        e.setEmployeeNo(employeeNo);
        e.setName(req.getName().trim());
        e.setGender(req.getGender());
        e.setPhone(req.getPhone());
        e.setEmail(req.getEmail());
        e.setEducation(req.getEducation());
        e.setLevel(req.getLevel());
        e.setDepartment(departmentRepository.findById(req.getDepartmentId())
                .orElseThrow(() -> new BizException("所属部门不存在")));
        e.setPosition(positionRepository.findById(req.getPositionId())
                .orElseThrow(() -> new BizException("岗位不存在")));
        e.setManagerId(req.getManagerId());
        e.setBaseSalary(req.getBaseSalary() == null ? BigDecimal.ZERO : req.getBaseSalary());
        e.setHireDate(req.getHireDate());
        e.setStatus("PROBATION");
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        e = employeeRepository.save(e);

        createContract(e, req.getContractType(), req.getHireDate(), req.getContractEndDate());
        recordTransfer(e, "ONBOARD", null, null, null, null, null,
                req.getHireDate(), "入职办理", SecurityUtil.currentUser().id());

        boolean accountCreated = false;
        if (StringUtils.hasText(req.getUsername()) || StringUtils.hasText(req.getPassword())) {
            if (!StringUtils.hasText(req.getUsername()) || !StringUtils.hasText(req.getPassword())) {
                throw new BizException("创建账号时用户名和密码必须同时填写");
            }
            if (!req.getUsername().trim().matches("^[a-zA-Z0-9_.-]{3,32}$")) {
                throw new BizException("用户名需为 3-32 位字母、数字、下划线、点或短横线");
            }
            if (req.getPassword().length() < 6 || req.getPassword().length() > 64) {
                throw new BizException("密码长度需为 6-64 位");
            }
            if (userRepository.existsByUsername(req.getUsername().trim())) {
                throw new BizException("用户名已存在：" + req.getUsername());
            }
            User u = new User();
            u.setUsername(req.getUsername().trim());
            u.setPassword(passwordEncoder.encode(req.getPassword()));
            u.setDisplayName(e.getName());
            u.setRole("EMPLOYEE");
            u.setEmployeeId(e.getId());
            u.setStatus(1);
            u.setTokenVersion(0);
            u.setCreatedAt(LocalDateTime.now());
            u.setUpdatedAt(LocalDateTime.now());
            userRepository.save(u);
            accountCreated = true;
        }

        auditService.record("员工档案", "CREATE",
                "入职办理：" + e.getName() + "（" + e.getEmployeeNo() + "），部门 " + e.getDepartment().getName(),
                e.getId(), "SUCCESS");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("employee", e);
        result.put("accountCreated", accountCreated);
        return result;
    }

    @Transactional
    public Map<String, Object> lifecycle(Long employeeId, LifecycleRequest req) {
        Employee e = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new BizException("员工不存在"));
        String type = req.getType().trim().toUpperCase();
        LocalDate effective = req.getEffectiveDate() == null ? LocalDate.now() : req.getEffectiveDate();
        if (effective.isAfter(LocalDate.now())) {
            throw new BizException("暂不支持未来生效的异动，请到期后再办理");
        }
        if ("LEFT".equals(e.getStatus()) && !"LEAVE".equals(type)) {
            throw new BizException("离职员工不可再办理异动");
        }
        LoginUser current = SecurityUtil.currentUser();
        String desc;
        Transfer transfer = new Transfer();
        transfer.setEmployeeId(employeeId);
        transfer.setType(type);
        transfer.setEffectiveDate(effective);
        transfer.setReason(req.getReason());
        transfer.setOperatorId(current.id());
        transfer.setCreatedAt(LocalDateTime.now());
        transfer.setFromDeptId(e.getDepartment() != null ? e.getDepartment().getId() : null);
        transfer.setFromPositionId(e.getPosition() != null ? e.getPosition().getId() : null);
        transfer.setFromLevel(e.getLevel());

        switch (type) {
            case "TRANSFER" -> {
                Long deptId = req.getToDeptId() != null ? req.getToDeptId()
                        : (e.getDepartment() != null ? e.getDepartment().getId() : null);
                Long positionId = req.getToPositionId() != null ? req.getToPositionId()
                        : (e.getPosition() != null ? e.getPosition().getId() : null);
                if (deptId == null && positionId == null && req.getTargetManagerId() == null) {
                    throw new BizException("调岗至少需要调整部门、岗位或直属上级之一");
                }
                validateOrg(deptId, positionId, req.getTargetManagerId(), employeeId);
                Department dept = departmentRepository.findById(deptId)
                        .orElseThrow(() -> new BizException("目标部门不存在"));
                Position position = positionRepository.findById(positionId)
                        .orElseThrow(() -> new BizException("目标岗位不存在"));
                e.setDepartment(dept);
                e.setPosition(position);
                if (StringUtils.hasText(req.getToLevel())) e.setLevel(req.getToLevel().trim());
                if (req.getTargetManagerId() != null) e.setManagerId(req.getTargetManagerId());
                desc = "调岗：" + e.getName() + " → " + dept.getName() + " / " + position.getName();
            }
            case "PROMOTE" -> {
                if (!StringUtils.hasText(req.getToLevel()) && req.getToPositionId() == null) {
                    throw new BizException("晋升至少需要指定新职级或新岗位");
                }
                Long deptId = e.getDepartment() != null ? e.getDepartment().getId() : null;
                Long positionId = req.getToPositionId() != null
                        ? req.getToPositionId() : (e.getPosition() != null ? e.getPosition().getId() : null);
                validateOrg(deptId, positionId, null, employeeId);
                if (StringUtils.hasText(req.getToLevel())) e.setLevel(req.getToLevel().trim());
                if (req.getToPositionId() != null) {
                    e.setPosition(positionRepository.findById(positionId)
                            .orElseThrow(() -> new BizException("目标岗位不存在")));
                }
                desc = "晋升：" + e.getName() + " → " + (e.getLevel() != null ? e.getLevel() : "-");
            }
            case "REGULAR" -> {
                if (!"PROBATION".equals(e.getStatus())) {
                    throw new BizException("仅试用期员工可以办理转正");
                }
                e.setStatus("ACTIVE");
                e.setRegularDate(effective);
                desc = "转正：" + e.getName() + "（" + effective + " 生效）";
            }
            case "SALARY" -> {
                if (req.getNewBaseSalary() == null) {
                    throw new BizException("调薪必须填写新的基本工资");
                }
                e.setBaseSalary(req.getNewBaseSalary());
                desc = "调薪：" + e.getName() + " 基本工资调整为 " + req.getNewBaseSalary();
            }
            case "LEAVE" -> {
                if ("LEFT".equals(e.getStatus())) {
                    throw new BizException("该员工已办理离职");
                }
                e.setStatus("LEFT");
                e.setLeaveDate(effective);
                desc = "办理离职：" + e.getName() + "（" + e.getEmployeeNo() + "）";
                terminateContracts(employeeId);
                int disabled = disableAccounts(employeeId);
                int handed = handoverTodos(employeeId, e.getManagerId());
                desc += "，停用账号 " + disabled + " 个，交接待办 " + handed + " 条";
            }
            default -> throw new BizException("不支持的异动类型：" + type);
        }
        e.setUpdatedAt(LocalDateTime.now());
        employeeRepository.save(e);

        transfer.setToDeptId(e.getDepartment() != null ? e.getDepartment().getId() : null);
        transfer.setToPositionId(e.getPosition() != null ? e.getPosition().getId() : null);
        transfer.setToLevel(e.getLevel());
        transferRepository.save(transfer);

        auditService.record("员工档案", "UPDATE", desc, employeeId, "SUCCESS");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("employee", e);
        result.put("transferId", transfer.getId());
        return result;
    }

    private void validateOrg(Long deptId, Long positionId, Long managerId, Long employeeId) {
        if (deptId == null || !departmentRepository.existsById(deptId)) {
            throw new BizException("所属部门不存在");
        }
        if (positionId != null) {
            Position position = positionRepository.findById(positionId)
                    .orElseThrow(() -> new BizException("岗位不存在"));
            if (position.getDeptId() != null && !position.getDeptId().equals(deptId)) {
                throw new BizException("所选岗位不属于目标部门");
            }
        }
        if (managerId != null) {
            if (managerId.equals(employeeId)) {
                throw new BizException("直属上级不能是本人");
            }
            Employee manager = employeeRepository.findById(managerId)
                    .orElseThrow(() -> new BizException("直属上级不存在"));
            if ("LEFT".equals(manager.getStatus())) {
                throw new BizException("直属上级已离职");
            }
            if (employeeId != null) {
                Employee cursor = manager;
                int guard = 0;
                while (cursor != null && cursor.getManagerId() != null && guard++ < 50) {
                    if (employeeId.equals(cursor.getManagerId())) {
                        throw new BizException("直属上级不能选择本人的下级，避免组织关系成环");
                    }
                    cursor = employeeRepository.findById(cursor.getManagerId()).orElse(null);
                }
            }
        }
    }

    private void createContract(Employee e, String type, LocalDate start, LocalDate end) {
        Contract c = new Contract();
        String contractType = StringUtils.hasText(type) ? type : "固定期限";
        c.setEmployeeId(e.getId());
        c.setType(contractType);
        c.setContractNo("HT-" + e.getEmployeeNo());
        c.setStartDate(start);
        c.setSignDate(start);
        c.setEndDate("无固定期限".equals(contractType) ? null
                : (end != null ? end : start.plusYears(3)));
        c.setStatus("有效");
        c.setESigned(false);
        c.setCreatedAt(LocalDateTime.now());
        contractRepository.save(c);
    }

    private void recordTransfer(Employee e, String type, Long fromDeptId, Long toDeptId,
                                Long fromPosId, Long toPosId, String fromLevel,
                                LocalDate effective, String reason, Long operatorId) {
        Transfer t = new Transfer();
        t.setEmployeeId(e.getId());
        t.setType(type);
        t.setFromDeptId(fromDeptId);
        t.setToDeptId(toDeptId != null ? toDeptId : (e.getDepartment() != null ? e.getDepartment().getId() : null));
        t.setFromPositionId(fromPosId);
        t.setToPositionId(toPosId != null ? toPosId : (e.getPosition() != null ? e.getPosition().getId() : null));
        t.setFromLevel(fromLevel);
        t.setToLevel(e.getLevel());
        t.setEffectiveDate(effective);
        t.setReason(reason);
        t.setOperatorId(operatorId);
        t.setCreatedAt(LocalDateTime.now());
        transferRepository.save(t);
    }

    private void terminateContracts(Long employeeId) {
        List<Contract> contracts = contractRepository.findByEmployeeIdOrderByIdAsc(employeeId);
        for (Contract c : contracts) {
            c.setStatus("已终止");
        }
        contractRepository.saveAll(contracts);
    }

    private int disableAccounts(Long employeeId) {
        int count = 0;
        for (User u : userRepository.findByEmployeeId(employeeId)) {
            u.setStatus(0);
            u.setTokenVersion((u.getTokenVersion() == null ? 0 : u.getTokenVersion()) + 1);
            u.setUpdatedAt(LocalDateTime.now());
            userRepository.save(u);
            count++;
        }
        return count;
    }

    private int handoverTodos(Long employeeId, Long managerEmployeeId) {
        List<User> users = userRepository.findByEmployeeId(employeeId);
        if (users.isEmpty()) return 0;
        Set<Long> userIds = new HashSet<>();
        for (User u : users) userIds.add(u.getId());

        User target = managerEmployeeId == null ? null
                : userRepository.findFirstByEmployeeIdOrderByIdAsc(managerEmployeeId).orElse(null);
        if (target == null) {
            target = userRepository.findFirstByRoleAndStatusOrderByIdAsc("HR", 1).orElse(null);
        }
        if (target == null) return 0;

        int count = 0;
        for (Long uid : userIds) {
            List<Todo> pending = todoRepository.findByAssigneeIdAndStatus(uid, "PENDING");
            for (Todo t : pending) {
                t.setAssigneeId(target.getId());
                String title = "[交接] " + t.getTitle();
                t.setTitle(title.length() > 128 ? title.substring(0, 128) : title);
                count++;
            }
            if (!pending.isEmpty()) todoRepository.saveAll(pending);
        }
        return count;
    }

}
