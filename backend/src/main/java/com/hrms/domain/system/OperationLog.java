package com.hrms.domain.system;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志（全留痕审计）
 */
@Data
@Entity
@Table(name = "sys_operation_log", indexes = {
        @Index(name = "idx_log_created", columnList = "createdAt"),
        @Index(name = "idx_log_module_action", columnList = "module,action")
})
public class OperationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long operatorId;
    private String operatorName;

    /** 模块：员工档案/考勤/薪酬... */
    @Column(length = 64)
    private String module;

    /** 操作类型：CREATE/UPDATE/DELETE/LOGIN/EXPORT/APPROVE/REJECT/CANCEL */
    @Column(length = 32)
    private String action;

    /** 关联业务对象 ID（可空） */
    private Long targetId;

    /** 结果：SUCCESS / FAILURE */
    @Column(length = 16)
    private String result;

    @Column(length = 512)
    private String description;

    @Column(length = 64)
    private String ip;

    private LocalDateTime createdAt;
}
