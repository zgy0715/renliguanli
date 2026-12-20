-- 存量旧库原地升级脚本（幂等）：将 21 表旧结构升级到与 Flyway V2 一致的新结构，保留全部业务数据
-- 用法：mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 hrms < scripts/mysql-upgrade-legacy.sql
-- 之后首次启动：SPRING_FLYWAY_BASELINE_ON_MIGRATE=true SPRING_FLYWAY_BASELINE_VERSION=2 --spring.profiles.active=mysql
-- 脚本不删除任何表/列/数据，仅新增表、新增列、调整日志字段长度与索引。

DROP PROCEDURE IF EXISTS hrms_add_column;
DROP PROCEDURE IF EXISTS hrms_add_index;

DELIMITER $$
CREATE PROCEDURE hrms_add_column(IN tbl VARCHAR(64), IN col VARCHAR(64), IN ddl TEXT)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = tbl AND column_name = col
  ) THEN
    SET @ddl = CONCAT('ALTER TABLE `', tbl, '` ADD COLUMN `', col, '` ', ddl);
    PREPARE stmt FROM @ddl;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END$$

CREATE PROCEDURE hrms_add_index(IN tbl VARCHAR(64), IN idx VARCHAR(64), IN cols VARCHAR(255), IN uniq TINYINT)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = tbl AND index_name = idx
  ) THEN
    SET @ddl = CONCAT('ALTER TABLE `', tbl, '` ADD ', IF(uniq = 1, 'UNIQUE ', ''), 'INDEX `', idx, '` (', cols, ')');
    PREPARE stmt FROM @ddl;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END$$
DELIMITER ;

-- 1) 请假审批字段
CALL hrms_add_column('att_leave', 'approver_comment', 'VARCHAR(256) NULL');
CALL hrms_add_column('att_leave', 'decided_by', 'BIGINT NULL');
CALL hrms_add_column('att_leave', 'decided_at', 'DATETIME(6) NULL');

-- 2) 账号令牌版本
CALL hrms_add_column('sys_user', 'token_version', 'INT NOT NULL DEFAULT 0');

-- 3) 操作日志字段与索引
CALL hrms_add_column('sys_operation_log', 'target_id', 'BIGINT NULL');
CALL hrms_add_column('sys_operation_log', 'result', 'VARCHAR(16) NULL');
ALTER TABLE sys_operation_log
  MODIFY COLUMN `action` VARCHAR(32) NULL,
  MODIFY COLUMN `module` VARCHAR(64) NULL,
  MODIFY COLUMN `description` VARCHAR(512) NULL,
  MODIFY COLUMN `ip` VARCHAR(64) NULL;
CALL hrms_add_index('sys_operation_log', 'idx_log_created', 'created_at', 0);
CALL hrms_add_index('sys_operation_log', 'idx_log_module_action', 'module, action', 0);

-- 4) 证明审批字段
CALL hrms_add_column('hr_certificate', 'approver_comment', 'VARCHAR(256) NULL');
CALL hrms_add_column('hr_certificate', 'decided_by', 'BIGINT NULL');
CALL hrms_add_column('hr_certificate', 'decided_at', 'DATETIME(6) NULL');
CALL hrms_add_column('hr_certificate', 'issued_at', 'DATETIME(6) NULL');
CALL hrms_add_column('hr_certificate', 'valid_until', 'DATE NULL');
CALL hrms_add_column('hr_certificate', 'certificate_no', 'VARCHAR(64) NULL');
CALL hrms_add_index('hr_certificate', 'idx_cert_emp', 'employee_id', 0);

-- 5) 待办业务类型
CALL hrms_add_column('hr_todo', 'biz_type', 'VARCHAR(32) NULL');

-- 6) 薪酬批次与规则快照
CALL hrms_add_column('pay_record', 'batch_id', 'BIGINT NULL');
CALL hrms_add_column('pay_record', 'rule_version', 'VARCHAR(32) NULL');
CALL hrms_add_column('pay_record', 'calc_detail', 'VARCHAR(2000) NULL');
CALL hrms_add_index('pay_record', 'uk_pay_emp_month', 'employee_id, pay_month', 1);
CALL hrms_add_index('pay_record', 'idx_pay_batch', 'batch_id', 0);

-- 7) 员工来源候选人唯一关联
CALL hrms_add_column('emp_employee', 'source_candidate_id', 'BIGINT NULL');
CALL hrms_add_index('emp_employee', 'uk_emp_source_candidate', 'source_candidate_id', 1);

-- 8) 候选人关联需求 / 已转员工
CALL hrms_add_column('recruit_candidate', 'job_id', 'BIGINT NULL');
CALL hrms_add_column('recruit_candidate', 'converted_employee_id', 'BIGINT NULL');

-- 9) 新表：薪酬规则、薪酬批次、候选人阶段流转
CREATE TABLE IF NOT EXISTS pay_rule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    version VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    social_base_min DECIMAL(38,2) NOT NULL,
    social_base_max DECIMAL(38,2) NOT NULL,
    housing_base_min DECIMAL(38,2) NOT NULL,
    housing_base_max DECIMAL(38,2) NOT NULL,
    pension_rate DECIMAL(10,6) NOT NULL,
    medical_rate DECIMAL(10,6) NOT NULL,
    unemployment_rate DECIMAL(10,6) NOT NULL,
    housing_fund_rate DECIMAL(10,6) NOT NULL,
    tax_threshold DECIMAL(38,2) NOT NULL,
    overtime_multiplier DECIMAL(10,2) NOT NULL,
    created_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pay_rule_version (version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS pay_batch (
    id BIGINT NOT NULL AUTO_INCREMENT,
    pay_month VARCHAR(8) NOT NULL,
    status VARCHAR(16) NOT NULL,
    rule_version VARCHAR(32) NULL,
    employee_count INT NULL,
    total_gross DECIMAL(38,2) NULL,
    total_net DECIMAL(38,2) NULL,
    total_tax DECIMAL(38,2) NULL,
    calculated_by BIGINT NULL,
    calculated_at DATETIME(6) NULL,
    confirmed_by BIGINT NULL,
    confirmed_at DATETIME(6) NULL,
    paid_by BIGINT NULL,
    paid_at DATETIME(6) NULL,
    version INT NULL,
    created_at DATETIME(6) NULL,
    updated_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pay_batch_month (pay_month)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS recruit_stage (
    id BIGINT NOT NULL AUTO_INCREMENT,
    candidate_id BIGINT NOT NULL,
    from_status VARCHAR(32) NULL,
    to_status VARCHAR(32) NULL,
    operator_id BIGINT NULL,
    note VARCHAR(256) NULL,
    created_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY idx_stage_candidate (candidate_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO pay_rule (version, name, effective_from, effective_to, social_base_min, social_base_max,
                      housing_base_min, housing_base_max, pension_rate, medical_rate, unemployment_rate,
                      housing_fund_rate, tax_threshold, overtime_multiplier, created_at)
SELECT '2026.1', '默认演示规则（2026）', '2026-01-01', NULL, 5000.00, 30000.00,
       5000.00, 30000.00, 0.080000, 0.020000, 0.005000, 0.120000, 5000.00, 1.50, NOW()
WHERE NOT EXISTS (SELECT 1 FROM pay_rule WHERE version = '2026.1');

DROP PROCEDURE IF EXISTS hrms_add_column;
DROP PROCEDURE IF EXISTS hrms_add_index;
