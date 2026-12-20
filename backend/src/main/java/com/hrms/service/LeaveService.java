package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.domain.attendance.AttendanceRecord;
import com.hrms.domain.attendance.LeaveRequest;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.hr.Todo;
import com.hrms.domain.system.User;
import com.hrms.dto.LeaveApplyRequest;
import com.hrms.repository.AttendanceRecordRepository;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.LeaveRequestRepository;
import com.hrms.repository.TodoRepository;
import com.hrms.repository.UserRepository;
import com.hrms.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 请假审批闭环：员工提交/撤回 → 主管或 HR 审批 → 额度、考勤、待办与审计联动。
 * 状态机：PENDING → APPROVED / REJECTED / CANCELLED（终态不可再变更，重复审批被行锁 + 状态校验拦截）。
 */
@Service
@RequiredArgsConstructor
public class LeaveService {

    private static final Set<String> LEAVE_TYPES = Set.of("年假", "事假", "病假", "婚假", "产假", "调休");
    private static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED", "CANCELLED");
    private static final String TODO_TYPE_APPROVAL = "审批";
    private static final String TODO_TYPE_NOTICE = "通知";

    private final LeaveRequestRepository leaveRepository;
    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;
    private final TodoRepository todoRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final LeaveBalanceService balanceService;
    private final AuditService auditService;

    // ==================== 员工端 ====================

    @Transactional(readOnly = true)
    public List<Map<String, Object>> myLeaves(Long employeeId) {
        Map<Long, Employee> empMap = employeeMap();
        return leaveRepository.findByEmployeeIdOrderByCreatedAtDesc(employeeId).stream()
                .map(l -> toView(l, empMap, false))
                .collect(Collectors.toList());
    }

    @Transactional
    public Map<String, Object> apply(Long employeeId, LeaveApplyRequest request) {
        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new BizException("员工档案不存在"));
        if ("LEFT".equals(employee.getStatus()) || "SUSPEND".equals(employee.getStatus())) {
            throw new BizException("当前员工状态不可申请请假");
        }
        String type = request.getType().trim();
        if (!LEAVE_TYPES.contains(type)) {
            throw new BizException("不支持的请假类型：" + type);
        }
        LocalDateTime start = request.getStartTime();
        LocalDateTime end = request.getEndTime();
        if (!end.isAfter(start)) {
            throw new BizException("结束时间必须晚于开始时间");
        }
        long calendarDays = ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate()) + 1;
        if (calendarDays > 366) {
            throw new BizException("单次请假跨度不能超过 366 天");
        }
        double days = round1(calendarDays);

        // 重叠校验：待审批 / 已通过的申请在时间上不能重叠
        boolean overlap = leaveRepository.findByEmployeeIdOrderByCreatedAtDesc(employeeId).stream()
                .filter(l -> "PENDING".equals(l.getStatus()) || "APPROVED".equals(l.getStatus()))
                .filter(l -> l.getStartTime() != null && l.getEndTime() != null)
                .anyMatch(l -> l.getStartTime().isBefore(end) && l.getEndTime().isAfter(start));
        if (overlap) {
            throw new BizException("所选时间与已有待审批或已通过的请假申请重叠");
        }
        balanceService.validateQuota(employee, type, days, start.getYear());

        LeaveRequest leave = new LeaveRequest();
        leave.setEmployeeId(employeeId);
        leave.setType(type);
        leave.setStartTime(start);
        leave.setEndTime(end);
        leave.setDays(days);
        leave.setReason(request.getReason().trim());
        // 审批人优先取直属上级；未绑定主管账号时由 HR/管理员兜底审批
        leave.setApproverId(employee.getManagerId());
        leave.setStatus("PENDING");
        leave.setCreatedAt(LocalDateTime.now());
        leave.setUpdatedAt(LocalDateTime.now());
        leave = leaveRepository.save(leave);

        createApprovalTodo(leave, employee);
        auditService.record("请假管理", "CREATE",
                String.format("提交请假申请：%s(%s) %s %.1f 天", employee.getName(), employee.getEmployeeNo(), type, days),
                leave.getId(), "SUCCESS");
        return toView(leave, Map.of(employeeId, employee), false);
    }

    @Transactional
    public void cancel(Long employeeId, Long leaveId) {
        LeaveRequest leave = leaveRepository.findByIdForUpdate(leaveId)
                .orElseThrow(() -> new BizException("请假申请不存在"));
        if (!employeeId.equals(leave.getEmployeeId())) {
            auditService.record("请假管理", "CANCEL", "尝试撤回他人请假申请 #" + leaveId, leaveId, "FAILURE");
            throw new BizException(403, "只能撤回本人的请假申请");
        }
        if (!"PENDING".equals(leave.getStatus())) {
            throw new BizException("仅待审批状态的申请可以撤回，当前状态：" + leave.getStatus());
        }
        leave.setStatus("CANCELLED");
        leave.setUpdatedAt(LocalDateTime.now());
        leaveRepository.save(leave);
        closeApprovalTodos(leave.getId());
        auditService.record("请假管理", "CANCEL", "撤回请假申请 #" + leaveId + "（" + leave.getType() + " " + leave.getDays() + "天）",
                leaveId, "SUCCESS");
    }

    // ==================== 审批端 ====================

    @Transactional(readOnly = true)
    public List<Map<String, Object>> approvals(LoginUser user, String status) {
        if (!"ADMIN".equals(user.role()) && !"HR".equals(user.role()) && !"MANAGER".equals(user.role())) {
            throw new BizException(403, "无权限查看审批列表");
        }
        List<LeaveRequest> all;
        if (StringUtils.hasText(status)) {
            String st = status.trim().toUpperCase();
            if (!STATUSES.contains(st)) throw new BizException("非法的审批状态：" + status);
            all = leaveRepository.findByStatusOrderByCreatedAtDesc(st);
        } else {
            all = leaveRepository.findAllByOrderByCreatedAtDescIdDesc();
        }
        Map<Long, Employee> empMap = employeeMap();
        return all.stream()
                .filter(l -> canManage(user, l, empMap))
                .map(l -> toView(l, empMap, canDecide(user, l)))
                .collect(Collectors.toList());
    }

    @Transactional
    public Map<String, Object> approve(LoginUser user, Long leaveId, String comment) {
        return decide(user, leaveId, true, comment);
    }

    @Transactional
    public Map<String, Object> reject(LoginUser user, Long leaveId, String comment) {
        return decide(user, leaveId, false, comment);
    }

    private Map<String, Object> decide(LoginUser user, Long leaveId, boolean approved, String comment) {
        LeaveRequest leave = leaveRepository.findByIdForUpdate(leaveId)
                .orElseThrow(() -> new BizException("请假申请不存在"));
        Map<Long, Employee> empMap = employeeMap();
        Employee applicant = empMap.get(leave.getEmployeeId());
        if (!canManage(user, leave, empMap)) {
            auditService.record("请假管理", approved ? "APPROVE" : "REJECT",
                    "越权处理请假申请 #" + leaveId, leaveId, "FAILURE");
            throw new BizException(403, "无权审批该请假申请");
        }
        if (!"PENDING".equals(leave.getStatus())) {
            auditService.record("请假管理", approved ? "APPROVE" : "REJECT",
                    "重复处理请假申请 #" + leaveId + "，当前状态 " + leave.getStatus(), leaveId, "FAILURE");
            throw new BizException("该申请已处理，请勿重复操作");
        }
        String decisionComment = comment == null ? "" : comment.trim();
        if (!approved && !StringUtils.hasText(decisionComment)) {
            throw new BizException("驳回申请时请填写审批意见");
        }
        if (decisionComment.length() > 256) {
            throw new BizException("审批意见不能超过 256 个字符");
        }

        leave.setStatus(approved ? "APPROVED" : "REJECTED");
        leave.setApproverComment(StringUtils.hasText(decisionComment) ? decisionComment : (approved ? "同意" : null));
        leave.setDecidedBy(user.id());
        leave.setDecidedAt(LocalDateTime.now());
        leave.setUpdatedAt(LocalDateTime.now());
        leaveRepository.save(leave);

        if (approved) {
            if (applicant != null) updateAttendanceForLeave(applicant, leave);
        }
        closeApprovalTodos(leave.getId());
        notifyApplicant(leave, applicant, approved);
        auditService.record("请假管理", approved ? "APPROVE" : "REJECT",
                String.format("%s请假申请 #%d：%s %s %.1f 天", approved ? "通过" : "驳回", leaveId,
                        applicant != null ? applicant.getName() : ("员工#" + leave.getEmployeeId()),
                        leave.getType(), leave.getDays() == null ? 0 : leave.getDays()),
                leaveId, "SUCCESS");
        return toView(leave, empMap, false);
    }

    // ==================== 权限 ====================

    /** ADMIN/HR 可处理全部；MANAGER 仅可处理本人审批链上申请人（直属上级或隔级上级）的申请 */
    private boolean canManage(LoginUser user, LeaveRequest leave, Map<Long, Employee> empMap) {
        if ("ADMIN".equals(user.role()) || "HR".equals(user.role())) return true;
        if (!"MANAGER".equals(user.role()) || user.employeeId() == null) return false;
        Long managerEmpId = user.employeeId();
        if (managerEmpId.equals(leave.getApproverId())) return true;
        Employee current = empMap.get(leave.getEmployeeId());
        int guard = 0;
        while (current != null && current.getManagerId() != null && guard++ < 20) {
            if (managerEmpId.equals(current.getManagerId())) return true;
            current = empMap.get(current.getManagerId());
        }
        return false;
    }

    private boolean canDecide(LoginUser user, LeaveRequest leave) {
        return "PENDING".equals(leave.getStatus());
    }

    // ==================== 联动 ====================

    private void updateAttendanceForLeave(Employee applicant, LeaveRequest leave) {
        List<AttendanceRecord> changed = new ArrayList<>();
        LocalDate date = leave.getStartTime().toLocalDate();
        LocalDate endDate = leave.getEndTime().toLocalDate();
        while (!date.isAfter(endDate)) {
            DayOfWeek dow = date.getDayOfWeek();
            if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
                AttendanceRecord record = attendanceRepository
                        .findFirstByEmployeeIdAndWorkDateOrderByIdAsc(applicant.getId(), date)
                        .orElse(null);
                if (record == null) {
                    record = new AttendanceRecord();
                    record.setEmployeeId(applicant.getId());
                    record.setWorkDate(date);
                    record.setMethod("SYSTEM");
                    record.setCreatedAt(LocalDateTime.now());
                }
                record.setStatus("LEAVE");
                record.setCheckIn(null);
                record.setCheckOut(null);
                record.setWorkHours(0.0);
                record.setOvertimeHours(0.0);
                record.setRemark(("请假审批通过：" + leave.getType() + "（申请 #" + leave.getId() + "）"));
                record.setConfirmed(true);
                changed.add(record);
            }
            date = date.plusDays(1);
        }
        if (!changed.isEmpty()) attendanceRepository.saveAll(changed);
    }

    private void createApprovalTodo(LeaveRequest leave, Employee applicant) {
        User approverUser = null;
        if (leave.getApproverId() != null) {
            approverUser = userRepository.findFirstByEmployeeIdOrderByIdAsc(leave.getApproverId()).orElse(null);
        }
        if (approverUser == null) {
            approverUser = userRepository.findFirstByRoleAndStatusOrderByIdAsc("HR", 1)
                    .or(() -> userRepository.findFirstByRoleAndStatusOrderByIdAsc("ADMIN", 1))
                    .orElse(null);
        }
        if (approverUser == null) return;
        Todo todo = new Todo();
        todo.setTitle("请假审批待处理：" + applicant.getName() + " · " + leave.getType()
                + " · " + leave.getDays() + "天");
        todo.setType(TODO_TYPE_APPROVAL);
        todo.setBizType("LEAVE");
        todo.setAssigneeId(approverUser.getId());
        todo.setBizId(leave.getId());
        todo.setPriority("高");
        todo.setStatus("PENDING");
        todo.setDueTime(LocalDateTime.now().plusDays(1));
        todo.setCreatedAt(LocalDateTime.now());
        todoRepository.save(todo);
    }

    private void closeApprovalTodos(Long leaveId) {
        List<Todo> todos = todoRepository.findByBizIdAndBizTypeAndType(leaveId, "LEAVE", TODO_TYPE_APPROVAL);
        boolean dirty = false;
        for (Todo todo : todos) {
            if (!"COMPLETED".equals(todo.getStatus())) {
                todo.setStatus("COMPLETED");
                todo.setCompletedAt(LocalDateTime.now());
                dirty = true;
            }
        }
        if (dirty) todoRepository.saveAll(todos);
    }

    private void notifyApplicant(LeaveRequest leave, Employee applicant, boolean approved) {
        if (leave.getEmployeeId() == null) return;
        User user = userRepository.findFirstByEmployeeIdOrderByIdAsc(leave.getEmployeeId()).orElse(null);
        if (user == null) return;
        Todo todo = new Todo();
        todo.setTitle("请假申请" + (approved ? "已通过" : "已驳回") + "：" + leave.getType()
                + "（" + leave.getDays() + "天）");
        todo.setType(TODO_TYPE_NOTICE);
        todo.setBizType("LEAVE");
        todo.setAssigneeId(user.getId());
        todo.setBizId(leave.getId());
        todo.setPriority("中");
        todo.setStatus("PENDING");
        todo.setDueTime(LocalDateTime.now().plusDays(3));
        todo.setCreatedAt(LocalDateTime.now());
        todoRepository.save(todo);
    }

    // ==================== 视图 ====================

    private Map<Long, Employee> employeeMap() {
        return employeeRepository.findAll().stream()
                .collect(Collectors.toMap(Employee::getId, e -> e, (a, b) -> a));
    }

    private Map<String, Object> toView(LeaveRequest l, Map<Long, Employee> empMap, boolean canDecide) {
        Employee e = empMap.get(l.getEmployeeId());
        Employee approver = l.getApproverId() == null ? null : empMap.get(l.getApproverId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.getId());
        m.put("employeeId", l.getEmployeeId());
        m.put("employeeNo", e != null ? e.getEmployeeNo() : "-");
        m.put("employeeName", e != null ? e.getName() : "-");
        m.put("department", e != null && e.getDepartment() != null ? e.getDepartment().getName() : "-");
        m.put("position", e != null && e.getPosition() != null ? e.getPosition().getName() : "-");
        m.put("type", l.getType());
        m.put("startTime", l.getStartTime());
        m.put("endTime", l.getEndTime());
        m.put("days", l.getDays());
        m.put("reason", l.getReason());
        m.put("approverId", l.getApproverId());
        m.put("approverName", approver != null ? approver.getName() : "-");
        m.put("status", l.getStatus());
        m.put("approverComment", l.getApproverComment());
        m.put("decidedAt", l.getDecidedAt());
        m.put("createdAt", l.getCreatedAt());
        m.put("updatedAt", l.getUpdatedAt());
        m.put("canDecide", canDecide);
        return m;
    }

    private double round1(double v) {
        return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
