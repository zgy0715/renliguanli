package com.hrms.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Explicit write contract: client-supplied IDs and entity defaults cannot overwrite an employee. */
public record EmployeeWriteRequest(
        @Size(max = 32) @Pattern(regexp = ".*\\S.*", message = "工号不能为空") String employeeNo,
        @Size(max = 64) @Pattern(regexp = ".*\\S.*", message = "姓名不能为空") String name,
        @Pattern(regexp = "MALE|FEMALE", message = "性别无效") String gender,
        @Size(max = 32) String phone,
        @Email(message = "邮箱格式不正确") @Size(max = 128) String email,
        @Pattern(regexp = "ACTIVE|PROBATION|LEFT|SUSPEND", message = "员工状态无效") String status,
        @Pattern(regexp = "P[1-8]|M[1-5]", message = "职级无效") String level,
        @Size(max = 16) String education,
        @DecimalMin(value = "0", message = "月薪不能为负数") @Digits(integer = 10, fraction = 2) BigDecimal baseSalary,
        LocalDate hireDate,
        LocalDate leaveDate,
        @Valid Reference department,
        @Valid Reference position,
        @Positive Long managerId,
        @Size(max = 256) String tags) {
    public record Reference(@NotNull @Positive Long id) {}
}
