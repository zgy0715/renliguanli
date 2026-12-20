package com.hrms.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 员工请假申请入参
 */
@Data
public class LeaveApplyRequest {

    @NotBlank(message = "请假类型不能为空")
    @Size(max = 32, message = "请假类型过长")
    private String type;

    @NotNull(message = "开始时间不能为空")
    private LocalDateTime startTime;

    @NotNull(message = "结束时间不能为空")
    private LocalDateTime endTime;

    @NotBlank(message = "请假原因不能为空")
    @Size(max = 256, message = "请假原因不能超过 256 个字符")
    private String reason;
}
