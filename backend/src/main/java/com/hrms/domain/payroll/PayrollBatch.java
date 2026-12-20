package com.hrms.domain.payroll;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 月度薪酬核算批次：一月一批，唯一约束 + 行锁保护并发；核算人与确认人分离。
 */
@Data
@Entity
@Table(name = "pay_batch", uniqueConstraints = {
        @UniqueConstraint(name = "uk_pay_batch_month", columnNames = "payMonth")
})
public class PayrollBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 8)
    private String payMonth;

    /** CALCULATED / CONFIRMED / PAID */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(length = 32)
    private String ruleVersion;

    private Integer employeeCount;
    @Column(precision = 38, scale = 2)
    private BigDecimal totalGross;
    @Column(precision = 38, scale = 2)
    private BigDecimal totalNet;
    @Column(precision = 38, scale = 2)
    private BigDecimal totalTax;

    /** 核算人 / 复核确认人 / 发放人 */
    private Long calculatedBy;
    private LocalDateTime calculatedAt;
    private Long confirmedBy;
    private LocalDateTime confirmedAt;
    private Long paidBy;
    private LocalDateTime paidAt;

    @Version
    private Integer version;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
