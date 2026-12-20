package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.hr.Certificate;
import com.hrms.domain.hr.Todo;
import com.hrms.domain.system.User;
import com.hrms.repository.CertificateRepository;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.TodoRepository;
import com.hrms.repository.UserRepository;
import com.hrms.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 电子证明审批闭环：员工申请 → HR/管理员审批 → 生成带编号与有效期的可下载文件；
 * 下载仅限本人或 ADMIN/HR，且校验开具状态与有效期。
 */
@Service
@RequiredArgsConstructor
public class CertificateService {

    private static final Set<String> TYPES = Set.of("EMPLOYMENT", "INCOME");
    private static final Set<String> STATUSES = Set.of("PENDING", "ISSUED", "REJECTED");
    private static final String TODO_TYPE = "审批";
    private static final String BIZ_TYPE = "CERTIFICATE";
    private static final int VALID_MONTHS = 3;

    private final CertificateRepository certificateRepository;
    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;
    private final TodoRepository todoRepository;
    private final DataScopeService dataScopeService;
    private final AuditService auditService;

    public record CertificateFile(String filename, byte[] content) {
    }

    @Transactional(readOnly = true)
    public List<Certificate> myCertificates(Long employeeId) {
        return certificateRepository.findByEmployeeIdOrderByCreatedAtDesc(employeeId);
    }

    @Transactional
    public Certificate apply(Long employeeId, String type, String purpose) {
        Employee e = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new BizException("员工档案不存在"));
        String t = type == null ? "" : type.trim().toUpperCase();
        if (!TYPES.contains(t)) throw new BizException("不支持的证明类型：" + type);
        String p = purpose == null ? "" : purpose.trim();
        if (!StringUtils.hasText(p)) throw new BizException("请填写证明用途");
        if (p.length() > 128) throw new BizException("证明用途不能超过 128 个字符");
        Certificate c = new Certificate();
        c.setEmployeeId(employeeId);
        c.setType(t);
        c.setPurpose(p);
        c.setStatus("PENDING");
        c.setEffectiveDate(LocalDate.now());
        c.setCreatedAt(LocalDateTime.now());
        c = certificateRepository.save(c);
        createApprovalTodo(c, e);
        auditService.record("证明管理", "CREATE",
                "提交证明申请：" + e.getName() + "（" + e.getEmployeeNo() + "）" + typeText(t), c.getId(), "SUCCESS");
        return c;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> approvals(LoginUser user, String status) {
        if (!"ADMIN".equals(user.role()) && !"HR".equals(user.role()) && !"MANAGER".equals(user.role())) {
            throw new BizException(403, "无权限查看证明审批");
        }
        List<Certificate> all;
        if (StringUtils.hasText(status)) {
            String st = status.trim().toUpperCase();
            if (!STATUSES.contains(st)) throw new BizException("非法的证明状态：" + status);
            all = certificateRepository.findByStatusOrderByCreatedAtDesc(st);
        } else {
            all = certificateRepository.findAllByOrderByCreatedAtDescIdDesc();
        }
        DataScopeService.Scope scope = dataScopeService.resolve(user);
        Map<Long, Employee> empMap = employeeRepository.findAll().stream()
                .collect(Collectors.toMap(Employee::getId, e -> e, (a, b) -> a));
        boolean canDecide = "ADMIN".equals(user.role()) || "HR".equals(user.role());
        return all.stream()
                .filter(c -> scope.allows(c.getEmployeeId()))
                .map(c -> toView(c, empMap, canDecide && "PENDING".equals(c.getStatus())))
                .collect(Collectors.toList());
    }

    @Transactional
    public Map<String, Object> approve(LoginUser user, Long id, String comment) {
        return decide(user, id, true, comment);
    }

    @Transactional
    public Map<String, Object> reject(LoginUser user, Long id, String comment) {
        return decide(user, id, false, comment);
    }

    private Map<String, Object> decide(LoginUser user, Long id, boolean approved, String comment) {
        if (!"ADMIN".equals(user.role()) && !"HR".equals(user.role())) {
            throw new BizException(403, "仅管理员或 HR 可以审批证明申请");
        }
        Certificate c = certificateRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BizException("证明申请不存在"));
        if (!"PENDING".equals(c.getStatus())) {
            auditService.record("证明管理", approved ? "APPROVE" : "REJECT",
                    "重复处理证明申请 #" + id + "，当前状态 " + c.getStatus(), id, "FAILURE");
            throw new BizException("该证明申请已处理，请勿重复操作");
        }
        String note = comment == null ? "" : comment.trim();
        if (!approved && !StringUtils.hasText(note)) {
            throw new BizException("驳回证明申请时请填写审批意见");
        }
        LocalDateTime now = LocalDateTime.now();
        c.setDecidedBy(user.id());
        c.setDecidedAt(now);
        if (approved) {
            c.setStatus("ISSUED");
            c.setEffectiveDate(LocalDate.now());
            c.setIssuedAt(now);
            c.setValidUntil(LocalDate.now().plusMonths(VALID_MONTHS));
            c.setCertificateNo(String.format("HRMS-%s-%04d", LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM")), id));
            c.setApproverComment(StringUtils.hasText(note) ? note : "同意");
        } else {
            c.setStatus("REJECTED");
            c.setApproverComment(note);
        }
        certificateRepository.save(c);
        closeTodos(id);
        notifyApplicant(c, approved);
        auditService.record("证明管理", approved ? "APPROVE" : "REJECT",
                (approved ? "开具" : "驳回") + "证明申请 #" + id + "（" + typeText(c.getType()) + "）",
                id, "SUCCESS");
        Map<Long, Employee> empMap = employeeRepository.findAll().stream()
                .collect(Collectors.toMap(Employee::getId, e -> e, (a, b) -> a));
        return toView(c, empMap, false);
    }

    @Transactional
    public CertificateFile downloadMy(Long employeeId, Long id) {
        Certificate c = certificateRepository.findById(id)
                .orElseThrow(() -> new BizException("证明不存在"));
        if (!employeeId.equals(c.getEmployeeId())) {
            auditService.record("证明管理", "EXPORT", "越权下载他人证明 #" + id, id, "FAILURE");
            throw new BizException(403, "只能下载本人的证明");
        }
        return renderDownload(c, "SELF");
    }

    @Transactional
    public CertificateFile downloadAdmin(LoginUser user, Long id) {
        if (!"ADMIN".equals(user.role()) && !"HR".equals(user.role())) {
            throw new BizException(403, "仅管理员或 HR 可以下载证明");
        }
        Certificate c = certificateRepository.findById(id)
                .orElseThrow(() -> new BizException("证明不存在"));
        return renderDownload(c, "ADMIN");
    }

    private CertificateFile renderDownload(Certificate c, String channel) {
        if (!"ISSUED".equals(c.getStatus())) {
            throw new BizException("证明尚未开具，无法下载");
        }
        if (c.getValidUntil() != null && c.getValidUntil().isBefore(LocalDate.now())) {
            throw new BizException("证明已超过有效期，请重新申请");
        }
        Employee e = employeeRepository.findById(c.getEmployeeId())
                .orElseThrow(() -> new BizException("员工档案不存在"));
        String typeText = typeText(c.getType());
        String dept = e.getDepartment() != null ? e.getDepartment().getName() : "-";
        String position = e.getPosition() != null ? e.getPosition().getName() : "-";
        String html = """
                <!DOCTYPE html>
                <html lang="zh-CN"><head><meta charset="UTF-8"><title>%s</title>
                <style>
                  body{font-family:"Microsoft YaHei",SimSun,serif;background:#f5f7fb;margin:0;padding:40px;color:#1f2937}
                  .paper{max-width:720px;margin:0 auto;background:#fff;border:1px solid #d9e2f3;padding:56px 64px;position:relative}
                  h1{text-align:center;letter-spacing:8px;font-size:28px;margin:0 0 12px}
                  .no{text-align:right;color:#64748b;font-size:13px;margin-bottom:32px}
                  p{line-height:2.1;font-size:16px;text-indent:2em;margin:12px 0}
                  .seal{margin-top:56px;text-align:right;line-height:2}
                  .foot{margin-top:28px;font-size:12px;color:#94a3b8;text-align:center}
                </style></head>
                <body><div class="paper">
                  <h1>%s</h1>
                  <div class="no">编号：%s</div>
                  <p>兹证明 <strong>%s</strong>（工号：%s）系我司员工，目前就职于 <strong>%s</strong> 部门，担任 <strong>%s</strong> 岗位。</p>
                  <p>特此证明，本证明仅用于：%s。有效期至 %s。</p>
                  <div class="seal">企业员工管理系统（电子证明）<br/>开具日期：%s</div>
                  <div class="foot">本证明由系统按审批结果自动生成，可通过编号核验；超过有效期自动失效。</div>
                </div></body></html>
                """.formatted(
                escape(typeText), escape(typeText), escape(nvl(c.getCertificateNo())),
                escape(e.getName()), escape(e.getEmployeeNo()), escape(dept), escape(position),
                escape(c.getPurpose()), c.getValidUntil(), c.getEffectiveDate());
        auditService.record("证明管理", "EXPORT",
                (channel.equals("SELF") ? "下载本人证明：" : "下载证明：") + e.getName() + "（" + typeText + "）#" + c.getId(),
                c.getId(), "SUCCESS");
        String filename = typeText + "-" + e.getName() + ".html";
        return new CertificateFile(filename, html.getBytes(StandardCharsets.UTF_8));
    }

    private void createApprovalTodo(Certificate c, Employee e) {
        User approver = userRepository.findFirstByRoleAndStatusOrderByIdAsc("HR", 1)
                .or(() -> userRepository.findFirstByRoleAndStatusOrderByIdAsc("ADMIN", 1))
                .orElse(null);
        if (approver == null) return;
        Todo todo = new Todo();
        todo.setTitle("证明审批待处理：" + e.getName() + " · " + typeText(c.getType()));
        todo.setType(TODO_TYPE);
        todo.setBizType(BIZ_TYPE);
        todo.setAssigneeId(approver.getId());
        todo.setBizId(c.getId());
        todo.setPriority("中");
        todo.setStatus("PENDING");
        todo.setDueTime(LocalDateTime.now().plusDays(2));
        todo.setCreatedAt(LocalDateTime.now());
        todoRepository.save(todo);
    }

    private void closeTodos(Long certificateId) {
        List<Todo> todos = todoRepository.findByBizIdAndBizTypeAndType(certificateId, BIZ_TYPE, TODO_TYPE);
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

    private void notifyApplicant(Certificate c, boolean approved) {
        User user = userRepository.findFirstByEmployeeIdOrderByIdAsc(c.getEmployeeId()).orElse(null);
        if (user == null) return;
        Todo todo = new Todo();
        todo.setTitle("证明申请" + (approved ? "已开具" : "已驳回") + "：" + typeText(c.getType()));
        todo.setType("通知");
        todo.setBizType(BIZ_TYPE);
        todo.setAssigneeId(user.getId());
        todo.setBizId(c.getId());
        todo.setPriority("中");
        todo.setStatus("PENDING");
        todo.setDueTime(LocalDateTime.now().plusDays(3));
        todo.setCreatedAt(LocalDateTime.now());
        todoRepository.save(todo);
    }

    private Map<String, Object> toView(Certificate c, Map<Long, Employee> empMap, boolean canDecide) {
        Employee e = empMap.get(c.getEmployeeId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("employeeId", c.getEmployeeId());
        m.put("employeeNo", e != null ? e.getEmployeeNo() : "-");
        m.put("employeeName", e != null ? e.getName() : "-");
        m.put("department", e != null && e.getDepartment() != null ? e.getDepartment().getName() : "-");
        m.put("position", e != null && e.getPosition() != null ? e.getPosition().getName() : "-");
        m.put("type", c.getType());
        m.put("typeText", typeText(c.getType()));
        m.put("purpose", c.getPurpose());
        m.put("status", c.getStatus());
        m.put("approverComment", c.getApproverComment());
        m.put("certificateNo", c.getCertificateNo());
        m.put("effectiveDate", c.getEffectiveDate());
        m.put("issuedAt", c.getIssuedAt());
        m.put("validUntil", c.getValidUntil());
        m.put("decidedAt", c.getDecidedAt());
        m.put("createdAt", c.getCreatedAt());
        m.put("canDecide", canDecide);
        return m;
    }

    private String typeText(String type) {
        return "INCOME".equals(type) ? "收入证明" : "EMPLOYMENT".equals(type) ? "在职证明" : nvl(type);
    }

    private String nvl(String s) {
        return s == null ? "" : s;
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
