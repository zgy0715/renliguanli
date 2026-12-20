package com.hrms.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class CandidateConvertRequest {

    @NotBlank(message = "工号不能为空")
    @Size(max = 32, message = "工号不能超过 32 个字符")
    private String employeeNo;

    @NotNull(message = "所属部门不能为空")
    private Long departmentId;

    @NotNull(message = "岗位不能为空")
    private Long positionId;

    private Long managerId;
    private String level;

    @DecimalMin(value = "0", message = "基本工资不能为负")
    private BigDecimal baseSalary;

    private LocalDate hireDate;
    private String contractType;
    private LocalDate contractEndDate;
}
