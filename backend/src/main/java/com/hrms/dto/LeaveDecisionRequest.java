package com.hrms.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 审批意见入参
 */
@Data
public class LeaveDecisionRequest {

    @Size(max = 256, message = "审批意见不能超过 256 个字符")
    private String comment;
}
