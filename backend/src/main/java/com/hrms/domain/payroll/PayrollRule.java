package com.hrms.domain.payroll;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 薪酬核算规则（按生效日期版本化，历史工资保留 ruleVersion 快照）
 */
@Data
@Entity
@Table(name = "pay_rule", uniqueConstraints = {
        @UniqueConstraint(name = "uk_pay_rule_version", columnNames = "version")
})
public class PayrollRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String version;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(nullable = false)
    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    /** 社保缴费基数下限 / 上限 */
    @Column(nullable = false, precision = 38, scale = 2)
    private BigDecimal socialBaseMin;
    @Column(nullable = false, precision = 38, scale = 2)
    private BigDecimal socialBaseMax;

    /** 公积金缴存基数下限 / 上限 */
    @Column(nullable = false, precision = 38, scale = 2)
    private BigDecimal housingBaseMin;
    @Column(nullable = false, precision = 38, scale = 2)
    private BigDecimal housingBaseMax;

    @Column(nullable = false, precision = 10, scale = 6)
    private BigDecimal pensionRate;
    @Column(nullable = false, precision = 10, scale = 6)
    private BigDecimal medicalRate;
    @Column(nullable = false, precision = 10, scale = 6)
    private BigDecimal unemploymentRate;
    @Column(nullable = false, precision = 10, scale = 6)
    private BigDecimal housingFundRate;

    /** 个税起征点（月） */
    @Column(nullable = false, precision = 38, scale = 2)
    private BigDecimal taxThreshold;

    /** 加班费倍数 */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal overtimeMultiplier;

    private LocalDateTime createdAt;
}
