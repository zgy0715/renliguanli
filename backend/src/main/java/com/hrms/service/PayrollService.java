package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.common.SecurityUtil;
import com.hrms.domain.attendance.AttendanceRecord;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.payroll.PayrollBatch;
import com.hrms.domain.payroll.PayrollRecord;
import com.hrms.domain.payroll.PayrollRule;
import com.hrms.dto.PayrollRuleRequest;
import com.hrms.repository.AttendanceRecordRepository;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.PayrollBatchRepository;
import com.hrms.repository.PayrollRecordRepository;
import com.hrms.repository.PayrollRuleRepository;
import com.hrms.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 薪酬核算：规则版本化 + 累计预扣个税 + 社保公积金基数封顶 + 入离职折算 + 缺勤/加班 + 月度批次。
 * 核算人与复核人分离；gross = 应发项之和，deductionTotal = 扣减项之和，net = gross - deductionTotal。
 */
@Service
@RequiredArgsConstructor
public class PayrollService {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal WORK_DAYS = new BigDecimal("21.75");
    private static final BigDecimal HOURS_PER_DAY = new BigDecimal("8");

    private final PayrollRecordRepository payrollRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final PayrollRuleRepository ruleRepository;
    private final PayrollBatchRepository batchRepository;
    private final AuditService auditService;

    // ==================== 查询 ====================

    @Transactional(readOnly = true)
    public Map<String, Object> list(String month) {
        List<PayrollRecord> records = payrollRepository.findByPayMonthOrderByEmployeeIdAsc(month);
        Map<Long, Employee> empMap = employeeRepository.findAll().stream()
                .collect(Collectors.toMap(Employee::getId, e -> e, (a, b) -> a));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PayrollRecord r : records) {
            Employee e = empMap.get(r.getEmployeeId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", r.getId());
            row.put("employeeId", r.getEmployeeId());
            row.put("employeeNo", e != null ? e.getEmployeeNo() : "-");
            row.put("name", e != null ? e.getName() : "-");
            row.put("department", e != null && e.getDepartment() != null ? e.getDepartment().getName() : "-");
            row.put("position", e != null && e.getPosition() != null ? e.getPosition().getName() : "-");
            row.put("baseSalary", r.getBaseSalary());
            row.put("positionSalary", r.getPositionSalary());
            row.put("performanceSalary", r.getPerformanceSalary());
            row.put("overtimePay", r.getOvertimePay());
            row.put("grossAmount", r.getGrossAmount());
            BigDecimal tax = nvl(r.getTax());
            BigDecimal deductionTotal = nvl(r.getDeductionTotal());
            row.put("social", deductionTotal.subtract(tax).subtract(nvl(r.getDeduction())));
            row.put("deduction", r.getDeduction());
            row.put("tax", r.getTax());
            row.put("deductionTotal", r.getDeductionTotal());
            row.put("netAmount", r.getNetAmount());
            row.put("status", r.getStatus());
            row.put("batchId", r.getBatchId());
            row.put("ruleVersion", r.getRuleVersion());
            row.put("calcDetail", r.getCalcDetail());
            rows.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("month", month);
        result.put("rows", rows);
        result.put("count", rows.size());
        batchRepository.findByPayMonth(month).ifPresent(b -> result.put("batch", batchView(b)));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> summary(String month) {
        List<PayrollRecord> records = payrollRepository.findByPayMonth(month);
        BigDecimal gross = sum(records, PayrollRecord::getGrossAmount);
        BigDecimal net = sum(records, PayrollRecord::getNetAmount);
        BigDecimal tax = sum(records, PayrollRecord::getTax);
        BigDecimal deductionTotal = sum(records, PayrollRecord::getDeductionTotal);
        BigDecimal social = deductionTotal.subtract(tax).subtract(sum(records, PayrollRecord::getDeduction));
        BigDecimal base = sum(records, PayrollRecord::getBaseSalary);
        BigDecimal perf = sum(records, PayrollRecord::getPerformanceSalary);
        BigDecimal position = sum(records, PayrollRecord::getPositionSalary);
        BigDecimal allowance = sum(records, PayrollRecord::getAllowance);
        BigDecimal overtime = sum(records, PayrollRecord::getOvertimePay);
        BigDecimal bonus = sum(records, PayrollRecord::getBonus);
        long calculated = records.stream().filter(r -> "CALCULATED".equals(r.getStatus())).count();
        long draft = records.stream().filter(r -> "DRAFT".equals(r.getStatus())).count();
        long paid = records.stream().filter(r -> "PAID".equals(r.getStatus())).count();
        long confirmed = records.stream().filter(r -> "CONFIRMED".equals(r.getStatus())).count();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("month", month);
        result.put("employeeCount", records.size());
        result.put("totalGross", gross);
        result.put("totalNet", net);
        result.put("totalSocial", social);
        result.put("totalTax", tax);
        result.put("avgNet", records.isEmpty() ? ZERO : net.divide(BigDecimal.valueOf(records.size()), 2, RoundingMode.HALF_UP));
        result.put("statusCount", Map.of("DRAFT", draft, "CALCULATED", calculated, "CONFIRMED", confirmed, "PAID", paid));
        result.put("costBreakdown", Map.of("base", base, "position", position, "performance", perf,
                "allowance", allowance, "overtime", overtime, "bonus", bonus));
        batchRepository.findByPayMonth(month).ifPresent(b -> result.put("batch", batchView(b)));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> deptCost(String month) {
        List<PayrollRecord> records = payrollRepository.findByPayMonth(month);
        Map<Long, Employee> empMap = employeeRepository.findAll().stream()
                .collect(Collectors.toMap(Employee::getId, e -> e, (a, b) -> a));
        Map<String, BigDecimal> costByDept = new LinkedHashMap<>();
        for (PayrollRecord r : records) {
            Employee e = empMap.get(r.getEmployeeId());
            String dept = e != null && e.getDepartment() != null ? e.getDepartment().getName() : "未分配";
            costByDept.merge(dept, r.getGrossAmount() == null ? ZERO : r.getGrossAmount(), BigDecimal::add);
        }
        List<Map<String, Object>> list = costByDept.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .map(en -> Map.<String, Object>of("name", en.getKey(), "value", en.getValue()))
                .collect(Collectors.toList());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("month", month);
        result.put("items", list);
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> payslip(Long employeeId, String month) {
        PayrollRecord r = payrollRepository.findByEmployeeIdAndPayMonth(employeeId, month)
                .orElseThrow(() -> new BizException("该月工资条不存在"));
        Employee e = employeeRepository.findById(employeeId).orElse(null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("record", r);
        result.put("employee", e != null ? Map.of(
                "name", e.getName(), "employeeNo", e.getEmployeeNo(),
                "department", e.getDepartment() != null ? e.getDepartment().getName() : "-",
                "position", e.getPosition() != null ? e.getPosition().getName() : "-",
                "level", e.getLevel(), "hireDate", e.getHireDate() != null ? e.getHireDate().toString() : "-") : Map.of());
        return result;
    }

    @Transactional(readOnly = true)
    public List<PayrollBatch> batches(String month) {
        if (StringUtils.hasText(month)) {
            return batchRepository.findByPayMonth(month).map(List::of).orElse(List.of());
        }
        return batchRepository.findAllByOrderByPayMonthDescIdDesc();
    }

    @Transactional(readOnly = true)
    public List<PayrollRule> rules() {
        return ruleRepository.findAllByOrderByEffectiveFromDescIdDesc();
    }

    // ==================== 核算 ====================

    @Transactional
    public int calculate(String month) {
        YearMonth ym = parseMonth(month);
        LoginUser current = SecurityUtil.currentUser();
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();
        PayrollRule rule = ruleRepository.findEffective(monthStart).stream().findFirst()
                .orElseThrow(() -> new BizException("未找到适用于 " + month + " 的薪酬核算规则，请先配置规则版本"));

        PayrollBatch batch = batchRepository.findByPayMonthForUpdate(month).orElse(null);
        if (batch == null) {
            batch = new PayrollBatch();
            batch.setPayMonth(month);
            batch.setStatus("CALCULATED");
            batch.setCreatedAt(LocalDateTime.now());
            try {
                batch = batchRepository.saveAndFlush(batch);
            } catch (DataIntegrityViolationException e) {
                throw new BizException(409, "该月薪酬正在核算，请稍后重试");
            }
        }
        if ("CONFIRMED".equals(batch.getStatus()) || "PAID".equals(batch.getStatus())) {
            throw new BizException("该月薪酬已" + ("PAID".equals(batch.getStatus()) ? "发放" : "确认") + "，不能重新核算");
        }
        List<PayrollRecord> existing = payrollRepository.findByPayMonth(month);
        payrollRepository.deleteAll(existing);
        payrollRepository.flush();

        List<PayrollRecord> batchRecords = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (Employee e : employeeRepository.findAll()) {
            if (!employedInMonth(e, monthStart, monthEnd)) continue;
            batchRecords.add(calculateOne(e, ym, rule, current.id(), batch.getId(), now));
        }
        payrollRepository.saveAll(batchRecords);

        BigDecimal totalGross = ZERO, totalNet = ZERO, totalTax = ZERO;
        for (PayrollRecord p : batchRecords) {
            totalGross = totalGross.add(p.getGrossAmount());
            totalNet = totalNet.add(p.getNetAmount());
            totalTax = totalTax.add(p.getTax());
        }
        batch.setStatus("CALCULATED");
        batch.setRuleVersion(rule.getVersion());
        batch.setEmployeeCount(batchRecords.size());
        batch.setTotalGross(totalGross);
        batch.setTotalNet(totalNet);
        batch.setTotalTax(totalTax);
        batch.setCalculatedBy(current.id());
        batch.setCalculatedAt(now);
        batch.setConfirmedBy(null);
        batch.setConfirmedAt(null);
        batch.setPaidBy(null);
        batch.setPaidAt(null);
        batch.setUpdatedAt(now);
        batchRepository.save(batch);
        auditService.record("薪酬", "UPDATE",
                String.format("核算 %s 月薪酬，共 %d 人，规则版本 %s", month, batchRecords.size(), rule.getVersion()),
                batch.getId(), "SUCCESS");
        return batchRecords.size();
    }

    private PayrollRecord calculateOne(Employee e, YearMonth ym, PayrollRule rule, Long operatorId,
                                        Long batchId, LocalDateTime now) {
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();
        int daysInMonth = ym.lengthOfMonth();
        int startDay = e.getHireDate() != null && !e.getHireDate().isBefore(monthStart)
                ? e.getHireDate().getDayOfMonth() : 1;
        int endDay = e.getLeaveDate() != null && !e.getLeaveDate().isAfter(monthEnd)
                ? e.getLeaveDate().getDayOfMonth() : daysInMonth;
        int paidDays = Math.max(0, endDay - startDay + 1);
        BigDecimal ratio = paidDays >= daysInMonth ? BigDecimal.ONE
                : BigDecimal.valueOf(paidDays).divide(BigDecimal.valueOf(daysInMonth), 6, RoundingMode.HALF_UP);

        BigDecimal fullBase = nvl(e.getBaseSalary());
        BigDecimal base = prorate(fullBase, ratio);
        BigDecimal position = prorate(fullBase.multiply(new BigDecimal("0.15")), ratio);
        BigDecimal performance = prorate(fullBase.multiply(new BigDecimal("0.30")), ratio);
        BigDecimal allowance = ZERO;
        BigDecimal bonus = ZERO;

        List<AttendanceRecord> attendance = attendanceRepository
                .findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(e.getId(), monthStart, monthEnd);
        double overtimeHours = attendance.stream()
                .mapToDouble(r -> r.getOvertimeHours() == null ? 0 : r.getOvertimeHours()).sum();
        long absentDays = attendance.stream().filter(r -> "ABSENT".equals(r.getStatus())).count();

        BigDecimal hourlyRate = fullBase.divide(WORK_DAYS, 6, RoundingMode.HALF_UP)
                .divide(HOURS_PER_DAY, 6, RoundingMode.HALF_UP);
        BigDecimal overtimePay = scale2(hourlyRate.multiply(BigDecimal.valueOf(overtimeHours))
                .multiply(nvl(rule.getOvertimeMultiplier())));
        BigDecimal gross = base.add(position).add(performance).add(allowance).add(overtimePay).add(bonus);

        BigDecimal socialBase = clamp(fullBase, rule.getSocialBaseMin(), rule.getSocialBaseMax());
        BigDecimal pension = scale2(socialBase.multiply(nvl(rule.getPensionRate())));
        BigDecimal medical = scale2(socialBase.multiply(nvl(rule.getMedicalRate())));
        BigDecimal unemployment = scale2(socialBase.multiply(nvl(rule.getUnemploymentRate())));
        BigDecimal socialTotal = pension.add(medical).add(unemployment);
        BigDecimal housingBase = clamp(fullBase, rule.getHousingBaseMin(), rule.getHousingBaseMax());
        BigDecimal housingFund = scale2(housingBase.multiply(nvl(rule.getHousingFundRate())));

        BigDecimal dailyRate = fullBase.divide(WORK_DAYS, 6, RoundingMode.HALF_UP);
        BigDecimal absenceDeduction = scale2(dailyRate.multiply(BigDecimal.valueOf(absentDays)));

        String year = String.valueOf(ym.getYear());
        List<PayrollRecord> ytd = payrollRepository.findByEmployeeIdAndPayMonthBetweenOrderByPayMonthAsc(
                e.getId(), year + "-01", ym.format(MONTH_FMT));
        BigDecimal prevGross = ZERO, prevDeduct = ZERO, prevTax = ZERO;
        int prevMonths = 0;
        for (PayrollRecord r : ytd) {
            if (ym.format(MONTH_FMT).equals(r.getPayMonth())) continue;
            prevGross = prevGross.add(nvl(r.getGrossAmount()));
            prevDeduct = prevDeduct.add(nvl(r.getSocialPension())).add(nvl(r.getSocialMedical()))
                    .add(nvl(r.getSocialUnemployment())).add(nvl(r.getHousingFund()));
            prevTax = prevTax.add(nvl(r.getTax()));
            prevMonths++;
        }
        int cumulativeMonths = prevMonths + 1;
        BigDecimal cumulativeIncome = prevGross.add(gross);
        BigDecimal cumulativeDeduct = prevDeduct.add(socialTotal).add(housingFund);
        BigDecimal cumulativeTaxable = cumulativeIncome.subtract(cumulativeDeduct)
                .subtract(nvl(rule.getTaxThreshold()).multiply(BigDecimal.valueOf(cumulativeMonths)));
        if (cumulativeTaxable.compareTo(ZERO) < 0) cumulativeTaxable = ZERO;
        TaxBracket bracket = bracketOf(cumulativeTaxable);
        BigDecimal cumulativeTax = scale2(cumulativeTaxable.multiply(bracket.rate()).subtract(bracket.quickDeduction()));
        BigDecimal tax = cumulativeTax.subtract(prevTax);
        if (tax.compareTo(ZERO) < 0) tax = ZERO;

        BigDecimal deductionTotal = socialTotal.add(housingFund).add(tax).add(absenceDeduction);
        BigDecimal net = gross.subtract(deductionTotal);

        PayrollRecord p = new PayrollRecord();
        p.setEmployeeId(e.getId());
        p.setPayMonth(ym.format(MONTH_FMT));
        p.setBaseSalary(base);
        p.setPositionSalary(position);
        p.setPerformanceSalary(performance);
        p.setAllowance(allowance);
        p.setOvertimePay(overtimePay);
        p.setBonus(bonus);
        p.setGrossAmount(gross);
        p.setSocialPension(pension);
        p.setSocialMedical(medical);
        p.setSocialUnemployment(unemployment);
        p.setHousingFund(housingFund);
        p.setTax(tax);
        p.setDeduction(absenceDeduction);
        p.setDeductionTotal(deductionTotal);
        p.setNetAmount(net);
        p.setStatus("CALCULATED");
        p.setOperatorId(operatorId);
        p.setBatchId(batchId);
        p.setRuleVersion(rule.getVersion());
        p.setCalcDetail(String.format(java.util.Locale.ROOT,
                "{\"paidDays\":%d,\"daysInMonth\":%d,\"absentDays\":%d,\"socialBase\":%s,\"housingBase\":%s,"
                        + "\"cumulativeMonths\":%d,\"cumulativeTaxable\":%s,\"taxRate\":%s,\"overtimeHours\":%.1f}",
                paidDays, daysInMonth, absentDays, socialBase.toPlainString(), housingBase.toPlainString(),
                cumulativeMonths, cumulativeTaxable.toPlainString(), bracket.rate().toPlainString(), overtimeHours));
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        return p;
    }

    // ==================== 批次状态流转 ====================

    @Transactional
    public Map<String, Object> confirmBatch(Long batchId) {
        PayrollBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new BizException("薪酬批次不存在"));
        if (!"CALCULATED".equals(batch.getStatus())) {
            throw new BizException("仅已核算状态的批次可以确认，当前状态：" + batch.getStatus());
        }
        LoginUser current = SecurityUtil.currentUser();
        if (Objects.equals(current.id(), batch.getCalculatedBy())) {
            throw new BizException(403, "核算人与复核确认人不能为同一人，请由其他管理员/HR 确认");
        }
        batch.setStatus("CONFIRMED");
        batch.setConfirmedBy(current.id());
        batch.setConfirmedAt(LocalDateTime.now());
        batch.setUpdatedAt(LocalDateTime.now());
        batchRepository.save(batch);
        List<PayrollRecord> records = payrollRepository.findByPayMonth(batch.getPayMonth());
        for (PayrollRecord r : records) {
            r.setStatus("CONFIRMED");
            r.setUpdatedAt(LocalDateTime.now());
        }
        payrollRepository.saveAll(records);
        auditService.record("薪酬", "APPROVE",
                "复核确认 " + batch.getPayMonth() + " 月薪酬批次（" + records.size() + " 人）", batch.getId(), "SUCCESS");
        return batchView(batch);
    }

    @Transactional
    public Map<String, Object> payBatch(Long batchId) {
        PayrollBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new BizException("薪酬批次不存在"));
        if (!"CONFIRMED".equals(batch.getStatus())) {
            throw new BizException("请先完成复核确认再发放，当前状态：" + batch.getStatus());
        }
        LoginUser current = SecurityUtil.currentUser();
        LocalDateTime now = LocalDateTime.now();
        batch.setStatus("PAID");
        batch.setPaidBy(current.id());
        batch.setPaidAt(now);
        batch.setUpdatedAt(now);
        batchRepository.save(batch);
        List<PayrollRecord> records = payrollRepository.findByPayMonth(batch.getPayMonth());
        for (PayrollRecord r : records) {
            r.setStatus("PAID");
            r.setPayDate(LocalDate.now());
            r.setUpdatedAt(now);
        }
        payrollRepository.saveAll(records);
        auditService.record("薪酬", "UPDATE",
                "标记发放 " + batch.getPayMonth() + " 月薪酬批次（" + records.size() + " 人，仅状态变更，不执行银行转账）",
                batch.getId(), "SUCCESS");
        return batchView(batch);
    }

    /** 旧版单条状态接口：仅兼容无批次的演示数据，批次所属记录必须走批次流转 */
    @Transactional
    public void updateStatus(Long id, String status) {
        PayrollRecord r = payrollRepository.findById(id)
                .orElseThrow(() -> new BizException("薪酬记录不存在"));
        if (r.getBatchId() != null) {
            throw new BizException("该记录属于核算批次，请通过批次确认/发放接口操作");
        }
        if (!List.of("CALCULATED", "CONFIRMED", "PAID").contains(status)) {
            throw new BizException("非法的薪酬状态：" + status);
        }
        String before = r.getStatus();
        if ("CONFIRMED".equals(status) && !"CALCULATED".equals(r.getStatus())) {
            throw new BizException("仅已核算记录可以确认");
        }
        if ("PAID".equals(status)) {
            if (!"CONFIRMED".equals(r.getStatus())) throw new BizException("请先确认再发放");
            r.setPayDate(LocalDate.now());
        }
        r.setStatus(status);
        r.setUpdatedAt(LocalDateTime.now());
        payrollRepository.save(r);
        auditService.record("薪酬", "UPDATE",
                "薪酬记录 #" + id + " 状态由 " + before + " 调整为 " + status, id, "SUCCESS");
    }

    // ==================== 规则版本 ====================

    @Transactional
    public PayrollRule createRule(PayrollRuleRequest req) {
        String version = req.getVersion().trim();
        if (ruleRepository.existsByVersion(version)) {
            throw new BizException("规则版本已存在：" + version);
        }
        if (req.getEffectiveTo() != null && req.getEffectiveTo().isBefore(req.getEffectiveFrom())) {
            throw new BizException("失效日期不能早于生效日期");
        }
        if (req.getSocialBaseMax().compareTo(req.getSocialBaseMin()) < 0
                || req.getHousingBaseMax().compareTo(req.getHousingBaseMin()) < 0) {
            throw new BizException("缴费基数上限不能小于下限");
        }
        if (req.getPensionRate().compareTo(BigDecimal.ONE) > 0 || req.getMedicalRate().compareTo(BigDecimal.ONE) > 0
                || req.getUnemploymentRate().compareTo(BigDecimal.ONE) > 0
                || req.getHousingFundRate().compareTo(BigDecimal.ONE) > 0) {
            throw new BizException("缴费费率不能大于 1");
        }
        PayrollRule rule = new PayrollRule();
        rule.setVersion(version);
        rule.setName(req.getName().trim());
        rule.setEffectiveFrom(req.getEffectiveFrom());
        rule.setEffectiveTo(req.getEffectiveTo());
        rule.setSocialBaseMin(req.getSocialBaseMin());
        rule.setSocialBaseMax(req.getSocialBaseMax());
        rule.setHousingBaseMin(req.getHousingBaseMin());
        rule.setHousingBaseMax(req.getHousingBaseMax());
        rule.setPensionRate(req.getPensionRate());
        rule.setMedicalRate(req.getMedicalRate());
        rule.setUnemploymentRate(req.getUnemploymentRate());
        rule.setHousingFundRate(req.getHousingFundRate());
        rule.setTaxThreshold(req.getTaxThreshold());
        rule.setOvertimeMultiplier(req.getOvertimeMultiplier());
        rule.setCreatedAt(LocalDateTime.now());
        rule = ruleRepository.save(rule);
        auditService.record("薪酬", "CREATE",
                "新增薪酬规则版本 " + version + "（生效 " + req.getEffectiveFrom() + "）", rule.getId(), "SUCCESS");
        return rule;
    }

    // ==================== 工具 ====================

    private boolean employedInMonth(Employee e, LocalDate monthStart, LocalDate monthEnd) {
        if (e.getHireDate() != null && e.getHireDate().isAfter(monthEnd)) return false;
        if (e.getLeaveDate() != null && e.getLeaveDate().isBefore(monthStart)) return false;
        if ("LEFT".equals(e.getStatus()) && e.getLeaveDate() == null) return false;
        if ("SUSPEND".equals(e.getStatus())) return false;
        return true;
    }

    private YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month, MONTH_FMT);
        } catch (Exception e) {
            throw new BizException("月份格式应为 yyyy-MM：" + month);
        }
    }

    private record TaxBracket(BigDecimal rate, BigDecimal quickDeduction) {
    }

    private TaxBracket bracketOf(BigDecimal taxable) {
        if (taxable.compareTo(new BigDecimal("36000")) <= 0) return new TaxBracket(new BigDecimal("0.03"), ZERO);
        if (taxable.compareTo(new BigDecimal("144000")) <= 0) return new TaxBracket(new BigDecimal("0.10"), new BigDecimal("2520"));
        if (taxable.compareTo(new BigDecimal("300000")) <= 0) return new TaxBracket(new BigDecimal("0.20"), new BigDecimal("16920"));
        if (taxable.compareTo(new BigDecimal("420000")) <= 0) return new TaxBracket(new BigDecimal("0.25"), new BigDecimal("31920"));
        if (taxable.compareTo(new BigDecimal("660000")) <= 0) return new TaxBracket(new BigDecimal("0.30"), new BigDecimal("52920"));
        if (taxable.compareTo(new BigDecimal("960000")) <= 0) return new TaxBracket(new BigDecimal("0.35"), new BigDecimal("85920"));
        return new TaxBracket(new BigDecimal("0.45"), new BigDecimal("181920"));
    }

    private BigDecimal clamp(BigDecimal base, BigDecimal min, BigDecimal max) {
        BigDecimal v = nvl(base);
        if (min != null && v.compareTo(min) < 0) v = min;
        if (max != null && v.compareTo(max) > 0) v = max;
        return v;
    }

    private BigDecimal prorate(BigDecimal amount, BigDecimal ratio) {
        return scale2(nvl(amount).multiply(ratio));
    }

    private BigDecimal scale2(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal nvl(BigDecimal v) {
        return v == null ? ZERO : v;
    }

    private BigDecimal sum(List<PayrollRecord> records, java.util.function.Function<PayrollRecord, BigDecimal> getter) {
        return records.stream().map(getter).filter(Objects::nonNull).reduce(ZERO, BigDecimal::add);
    }

    private Map<String, Object> batchView(PayrollBatch b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", b.getId());
        m.put("payMonth", b.getPayMonth());
        m.put("status", b.getStatus());
        m.put("ruleVersion", b.getRuleVersion());
        m.put("employeeCount", b.getEmployeeCount());
        m.put("totalGross", b.getTotalGross());
        m.put("totalNet", b.getTotalNet());
        m.put("totalTax", b.getTotalTax());
        m.put("calculatedBy", b.getCalculatedBy());
        m.put("calculatedAt", b.getCalculatedAt());
        m.put("confirmedBy", b.getConfirmedBy());
        m.put("confirmedAt", b.getConfirmedAt());
        m.put("paidBy", b.getPaidBy());
        m.put("paidAt", b.getPaidAt());
        return m;
    }
}
