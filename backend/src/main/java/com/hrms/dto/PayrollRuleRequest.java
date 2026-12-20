package com.hrms.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class PayrollRuleRequest {

    @NotBlank(message = "规则版本不能为空")
    @Size(max = 32, message = "规则版本不能超过 32 个字符")
    private String version;

    @NotBlank(message = "规则名称不能为空")
    @Size(max = 64, message = "规则名称不能超过 64 个字符")
    private String name;

    @NotNull(message = "生效日期不能为空")
    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    @NotNull @DecimalMin(value = "0", message = "社保基数下限不能为负")
    private BigDecimal socialBaseMin;
    @NotNull @DecimalMin(value = "0", message = "社保基数上限不能为负")
    private BigDecimal socialBaseMax;
    @NotNull @DecimalMin(value = "0", message = "公积金基数下限不能为负")
    private BigDecimal housingBaseMin;
    @NotNull @DecimalMin(value = "0", message = "公积金基数上限不能为负")
    private BigDecimal housingBaseMax;

    @NotNull @DecimalMin(value = "0", message = "养老费率不能为负")
    private BigDecimal pensionRate;
    @NotNull @DecimalMin(value = "0", message = "医疗费率不能为负")
    private BigDecimal medicalRate;
    @NotNull @DecimalMin(value = "0", message = "失业费率不能为负")
    private BigDecimal unemploymentRate;
    @NotNull @DecimalMin(value = "0", message = "公积金费率不能为负")
    private BigDecimal housingFundRate;

    @NotNull @DecimalMin(value = "0", message = "个税起征点不能为负")
    private BigDecimal taxThreshold;
    @NotNull @DecimalMin(value = "1", message = "加班倍数不能小于 1")
    private BigDecimal overtimeMultiplier;
}
