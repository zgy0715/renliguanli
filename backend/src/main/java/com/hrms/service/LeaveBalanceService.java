package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.domain.attendance.LeaveRequest;
import com.hrms.domain.employee.Employee;
import com.hrms.repository.LeaveRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 假期额度：按自然年度统计已批准天数，并由服务端统一校验可用额度。
 * 当前额度规则为演示口径（年假按司龄、病假/事假/调休/婚假/产假为固定上限），
 * 后续接入企业政策时只需替换本类，不影响请假审批主流程。
 */
@Service
@RequiredArgsConstructor
public class LeaveBalanceService {

    private final LeaveRequestRepository leaveRepository;

    private static final String ANNUAL = "年假";
    private static final List<String> DETAIL_TYPES = List.of("年假", "病假", "事假", "调休");

    @Transactional(readOnly = true)
    public Map<String, Object> balance(Employee employee) {
        int year = Year.now().getValue();
        List<LeaveRequest> leaves = leaveRepository.findByEmployeeIdOrderByCreatedAtDesc(employee.getId());
        double annualTotal = quotaFor(ANNUAL, employee);
        double annualUsed = usedInYear(leaves, ANNUAL, year);
        double sickTotal = quotaFor("病假", employee);
        double sickUsed = usedInYear(leaves, "病假", year);
        double personalTotal = quotaFor("事假", employee);
        double personalUsed = usedInYear(leaves, "事假", year);
        double compTotal = quotaFor("调休", employee);
        double compUsed = usedInYear(leaves, "调休", year);

        List<Map<String, Object>> details = new ArrayList<>();
        Map<String, Object> annual = detail(ANNUAL, annualTotal, annualUsed);
        details.add(annual);
        details.add(detail("病假", sickTotal, sickUsed));
        details.add(detail("事假", personalTotal, personalUsed));
        details.add(detail("调休", compTotal, compUsed));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("year", year);
        result.put("annualLeaveTotal", round1(annualTotal));
        result.put("annualLeaveUsed", round1(annualUsed));
        result.put("annualLeaveRemain", round1(Math.max(0, annualTotal - annualUsed)));
        // 兼容原字段：sickLeave/personalLeave/compTime 表示额度上限
        result.put("sickLeave", round1(sickTotal));
        result.put("sickLeaveUsed", round1(sickUsed));
        result.put("personalLeave", round1(personalTotal));
        result.put("personalLeaveUsed", round1(personalUsed));
        result.put("compTime", round1(compTotal));
        result.put("compTimeUsed", round1(compUsed));
        result.put("breakdown", details);
        return result;
    }

    /** 校验指定年度的剩余额度，不足时抛出业务异常 */
    @Transactional(readOnly = true)
    public void validateQuota(Employee employee, String type, double days, int year) {
        double quota = quotaFor(type, employee);
        if (quota < 0) {
            throw new BizException("不支持的请假类型：" + type);
        }
        double used = usedInYear(leaveRepository.findByEmployeeIdOrderByCreatedAtDesc(employee.getId()), type, year);
        double remain = Math.max(0, quota - used);
        if (days > remain + 0.001) {
            throw new BizException(String.format("「%s」%d 年剩余额度不足：可用 %.1f 天，本次申请 %.1f 天",
                    type, year, remain, days));
        }
    }

    public double quotaFor(String type, Employee employee) {
        if (type == null) return -1;
        return switch (type) {
            case ANNUAL -> annualEntitlement(employee);
            case "病假" -> 12;
            case "事假" -> 10;
            case "调休" -> 16;
            case "婚假" -> 10;
            case "产假" -> 98;
            default -> -1;
        };
    }

    /** 年假额度按司龄：满 10 年 15 天、满 5 年 10 天、其余 5 天（演示口径） */
    private double annualEntitlement(Employee employee) {
        if (employee.getHireDate() == null) return 0;
        int years = (int) java.time.temporal.ChronoUnit.YEARS.between(employee.getHireDate(), LocalDate.now());
        if (years >= 10) return 15;
        if (years >= 5) return 10;
        return 5;
    }

    private double usedInYear(List<LeaveRequest> leaves, String type, int year) {
        return leaves.stream()
                .filter(l -> "APPROVED".equals(l.getStatus()))
                .filter(l -> type.equals(l.getType()))
                .filter(l -> l.getStartTime() != null && l.getStartTime().getYear() == year)
                .mapToDouble(l -> l.getDays() == null ? 0 : l.getDays())
                .sum();
    }

    private Map<String, Object> detail(String type, double total, double used) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("total", round1(total));
        m.put("used", round1(used));
        m.put("remain", round1(Math.max(0, total - used)));
        return m;
    }

    private double round1(double v) {
        return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
