package com.hrms.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class OnboardRequest {

    @NotBlank(message = "工号不能为空")
    @Size(max = 32, message = "工号不能超过 32 个字符")
    private String employeeNo;

    @NotBlank(message = "姓名不能为空")
    @Size(max = 64, message = "姓名不能超过 64 个字符")
    private String name;

    private String gender;
    @Size(max = 32, message = "手机号过长")
    private String phone;
    @Size(max = 128, message = "邮箱过长")
    private String email;
    private String education;
    private String level;

    @NotNull(message = "所属部门不能为空")
    private Long departmentId;

    @NotNull(message = "岗位不能为空")
    private Long positionId;

    private Long managerId;

    @DecimalMin(value = "0", message = "基本工资不能为负")
    private BigDecimal baseSalary;

    @NotNull(message = "入职日期不能为空")
    private LocalDate hireDate;

    private String contractType;
    private LocalDate contractEndDate;

    /** 可选：入职同时创建员工自助账号 */
    @Size(max = 32, message = "用户名过长")
    private String username;
    @Size(max = 64, message = "密码过长")
    private String password;
}
