package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.common.PageResult;
import com.hrms.domain.employee.Contract;
import com.hrms.domain.employee.Education;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.employee.Transfer;
import com.hrms.dto.EmployeeVO;
import com.hrms.dto.EmployeeWriteRequest;
import com.hrms.common.SecurityUtil;
import com.hrms.repository.*;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final ContractRepository contractRepository;
    private final EducationRepository educationRepository;
    private final TransferRepository transferRepository;
    private final PositionRepository positionRepository;
    private final PayrollRecordRepository payrollRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final PerformanceRecordRepository performanceRepository;
    private final TrainingRecordRepository trainingRepository;
    private final LeaveRequestRepository leaveRepository;
    private final CertificateRepository certificateRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public PageResult<EmployeeVO> search(String keyword, Long deptId, String status,
                                         String level, String education, String gender, String tag,
                                         int page, int size) {
        if (page < 1 || size < 1 || size > 100) throw new BizException("页码必须大于 0，每页条数为 1–100");
        Pageable pageable = PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "id"));
        Set<Long> deptIds = collectDeptIds(deptId);
        Specification<Employee> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (StringUtils.hasText(keyword)) {
                String k = "%" + keyword + "%";
                ps.add(cb.or(cb.like(root.get("name"), k),
                        cb.like(root.get("employeeNo"), k),
                        cb.like(root.get("phone"), k)));
            }
            if (deptId != null && !deptIds.isEmpty()) {
                ps.add(root.get("department").get("id").in(deptIds));
            }
            if (StringUtils.hasText(status)) {
                ps.add(cb.equal(root.get("status"), status));
            }
            if (StringUtils.hasText(level)) {
                ps.add(cb.equal(root.get("level"), level));
            }
            if (StringUtils.hasText(education)) {
                ps.add(cb.equal(root.get("education"), education));
            }
            if (StringUtils.hasText(gender)) {
                ps.add(cb.equal(root.get("gender"), gender));
            }
            if (StringUtils.hasText(tag)) {
                ps.add(cb.like(root.get("tags"), "%" + tag + "%"));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
        Page<Employee> result = employeeRepository.findAll(spec, pageable);
        Map<Long, String> empNameMap = employeeRepository.findAll().stream()
                .collect(Collectors.toMap(Employee::getId, Employee::getName, (a, b) -> a));
        List<EmployeeVO> vos = result.getContent().stream()
                .map(e -> toVO(e, empNameMap))
                .collect(Collectors.toList());
        return new PageResult<>(result.getTotalElements(), vos);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        Employee e = employeeRepository.findById(id)
                .orElseThrow(() -> new BizException("员工不存在"));
        Map<String, Object> result = new LinkedHashMap<>();
        // 返回扁平字段（departmentName/positionName/managerName），避免前端拿原生实体渲染出 undefined
        Map<String, Object> emp = new LinkedHashMap<>();
        emp.put("id", e.getId());
        emp.put("employeeNo", e.getEmployeeNo());
        emp.put("name", e.getName());
        emp.put("gender", e.getGender());
        emp.put("birthDate", e.getBirthDate());
        emp.put("phone", e.getPhone());
        emp.put("email", e.getEmail());
        emp.put("departmentName", e.getDepartment() != null ? e.getDepartment().getName() : "-");
        emp.put("positionName", e.getPosition() != null ? e.getPosition().getName() : "-");
        emp.put("level", e.getLevel());
        emp.put("hireDate", e.getHireDate());
        emp.put("regularDate", e.getRegularDate());
        emp.put("status", e.getStatus());
        emp.put("education", e.getEducation());
        emp.put("school", e.getSchool());
        emp.put("major", e.getMajor());
        if (canReadSalary()) emp.put("baseSalary", e.getBaseSalary());
        emp.put("tags", e.getTags());
        emp.put("gridCell", e.getGridCell());
        String managerName = null;
        if (e.getManagerId() != null) {
            Employee m = employeeRepository.findById(e.getManagerId()).orElse(null);
            if (m != null) managerName = m.getName();
        }
        emp.put("managerId", e.getManagerId());
        emp.put("managerName", managerName);
        result.put("employee", emp);
        result.put("contracts", contractRepository.findByEmployeeIdOrderByIdAsc(id));
        result.put("education", educationRepository.findByEmployeeIdOrderByStartDateAsc(id));
        result.put("transfers", transferRepository.findByEmployeeIdOrderByEffectiveDateAsc(id));
        result.put("managerName", managerName);
        return result;
    }

    @Transactional
    public Employee create(EmployeeWriteRequest input) {
        if (!StringUtils.hasText(input.employeeNo()) || !StringUtils.hasText(input.name())) {
            throw new BizException("姓名和工号不能为空");
        }
        if (input.hireDate() == null) throw new BizException("入职日期不能为空");
        Employee employee = new Employee();
        apply(input, employee);
        if (employee.getStatus() == null) employee.setStatus("ACTIVE");
        employee.setCreatedAt(LocalDateTime.now());
        employee.setUpdatedAt(LocalDateTime.now());
        return employeeRepository.save(employee);
    }

    @Transactional
    public Employee update(Long id, EmployeeWriteRequest input) {
        Employee e = employeeRepository.findById(id)
                .orElseThrow(() -> new BizException(404, "员工不存在"));
        apply(input, e);
        e.setUpdatedAt(LocalDateTime.now());
        return employeeRepository.save(e);
    }

    @Transactional
    public void delete(Long id) {
        if (!employeeRepository.existsById(id)) throw new BizException(404, "员工不存在");
        // Historical business records must remain attributable. Use an offboarding workflow instead.
        if (payrollRepository.existsByEmployeeId(id) || attendanceRepository.existsByEmployeeId(id)
                || performanceRepository.existsByEmployeeId(id) || trainingRepository.existsByEmployeeId(id)
                || leaveRepository.existsByEmployeeId(id) || certificateRepository.existsByEmployeeId(id)
                || userRepository.existsByEmployeeId(id) || contractRepository.existsByEmployeeId(id)
                || transferRepository.existsByEmployeeId(id)) {
            throw new BizException(409, "该员工存在业务记录或关联账号，不能删除，请通过离职流程保留档案");
        }
        educationRepository.deleteByEmployeeId(id);
        employeeRepository.findAll().stream().filter(e -> id.equals(e.getManagerId()))
                .forEach(e -> e.setManagerId(null));
        departmentRepository.findAll().stream().filter(d -> id.equals(d.getLeaderId()))
                .forEach(d -> d.setLeaderId(null));
        employeeRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<String> allTags() {
        return employeeRepository.findAll().stream()
                .map(Employee::getTags)
                .filter(StringUtils::hasText)
                .flatMap(t -> Arrays.stream(t.split(",")))
                .distinct()
                .sorted()
                .collect(Collectors.toList());
    }

    private Set<Long> collectDeptIds(Long deptId) {
        if (deptId == null) return Collections.emptySet();
        Set<Long> ids = new HashSet<>();
        Deque<Long> pending = new ArrayDeque<>();
        pending.add(deptId);
        var departments = departmentRepository.findAll();
        while (!pending.isEmpty()) {
            Long parent = pending.removeFirst();
            if (!ids.add(parent)) continue;
            departments.stream().filter(d -> parent.equals(d.getParentId()))
                    .map(d -> d.getId()).forEach(pending::addLast);
        }
        return ids;
    }

    private boolean canReadSalary() {
        return Set.of("ADMIN", "HR").contains(SecurityUtil.currentUser().role());
    }

    private EmployeeVO toVO(Employee e, Map<Long, String> empNameMap) {
        return new EmployeeVO(
                e.getId(), e.getEmployeeNo(), e.getName(), e.getGender(), e.getBirthDate(),
                e.getPhone(), e.getEmail(),
                e.getDepartment() != null ? e.getDepartment().getId() : null,
                e.getDepartment() != null ? e.getDepartment().getName() : null,
                e.getPosition() != null ? e.getPosition().getId() : null,
                e.getPosition() != null ? e.getPosition().getName() : null,
                e.getLevel(), e.getHireDate(), e.getRegularDate(), e.getStatus(), e.getEducation(),
                canReadSalary() ? e.getBaseSalary() : null, e.getTags(), e.getGridCell(),
                e.getManagerId(), e.getManagerId() != null ? empNameMap.get(e.getManagerId()) : null,
                e.getProfileScore(), e.getAvatar());
    }

    private void apply(EmployeeWriteRequest src, Employee dst) {
        if (src.employeeNo() != null) {
            String employeeNo = src.employeeNo().trim();
            if (employeeNo.isEmpty()) throw new BizException("工号不能为空");
            if (!employeeNo.equals(dst.getEmployeeNo()) && employeeRepository.existsByEmployeeNo(employeeNo)) {
                throw new BizException(409, "工号已存在：" + employeeNo);
            }
            dst.setEmployeeNo(employeeNo);
        }
        if (src.name() != null) {
            if (src.name().isBlank()) throw new BizException("姓名不能为空");
            dst.setName(src.name().trim());
        }
        if (src.gender() != null) dst.setGender(src.gender());
        if (src.phone() != null) dst.setPhone(src.phone().trim());
        if (src.email() != null) dst.setEmail(src.email().trim());
        if (src.status() != null) dst.setStatus(src.status());
        if (src.level() != null) dst.setLevel(src.level());
        if (src.tags() != null) dst.setTags(src.tags());
        if (src.education() != null) dst.setEducation(src.education());
        if (src.department() != null) dst.setDepartment(departmentRepository.findById(src.department().id())
                .orElseThrow(() -> new BizException("部门不存在")));
        if (src.position() != null) dst.setPosition(positionRepository.findById(src.position().id())
                .orElseThrow(() -> new BizException("岗位不存在")));
        if (src.managerId() != null) {
            if (src.managerId().equals(dst.getId()) || !employeeRepository.existsById(src.managerId())) {
                throw new BizException("直属上级无效");
            }
            dst.setManagerId(src.managerId());
        }
        if (src.baseSalary() != null) dst.setBaseSalary(src.baseSalary());
        if (src.hireDate() != null) dst.setHireDate(src.hireDate());
        if (src.leaveDate() != null) dst.setLeaveDate(src.leaveDate());
        if (dst.getLeaveDate() != null && dst.getHireDate() != null && dst.getLeaveDate().isBefore(dst.getHireDate())) {
            throw new BizException("离职日期不能早于入职日期");
        }
    }
}
