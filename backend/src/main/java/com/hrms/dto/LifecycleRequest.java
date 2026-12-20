package com.hrms.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 员工业务动作入参：TRANSFER / PROMOTE / REGULAR / SALARY / LEAVE
 */
@Data
public class LifecycleRequest {

    @NotBlank(message = "异动类型不能为空")
    private String type;

    private LocalDate effectiveDate;

    @Size(max = 256, message = "原因不能超过 256 个字符")
    private String reason;

    private Long toDeptId;
    private Long toPositionId;
    @Size(max = 16, message = "职级过长")
    private String toLevel;
    @DecimalMin(value = "0", message = "基本工资不能为负")
    private BigDecimal newBaseSalary;
    private Long targetManagerId;
}
