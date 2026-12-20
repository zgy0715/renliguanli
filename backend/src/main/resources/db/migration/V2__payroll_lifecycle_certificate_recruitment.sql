-- 薪酬规则/批次、员工生命周期、证明审批、招聘转入职
CREATE TABLE pay_rule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    version VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,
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
    created_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_pay_rule_version UNIQUE (version)
);

INSERT INTO pay_rule (version, name, effective_from, effective_to, social_base_min, social_base_max,
                      housing_base_min, housing_base_max, pension_rate, medical_rate, unemployment_rate,
                      housing_fund_rate, tax_threshold, overtime_multiplier, created_at)
VALUES ('2026.1', '默认演示规则（2026）', DATE '2026-01-01', NULL, 5000.00, 30000.00,
        5000.00, 30000.00, 0.080000, 0.020000, 0.005000, 0.120000, 5000.00, 1.50, CURRENT_TIMESTAMP);

CREATE TABLE pay_batch (
    id BIGINT NOT NULL AUTO_INCREMENT,
    pay_month VARCHAR(8) NOT NULL,
    status VARCHAR(16) NOT NULL,
    rule_version VARCHAR(32),
    employee_count INTEGER,
    total_gross DECIMAL(38,2),
    total_net DECIMAL(38,2),
    total_tax DECIMAL(38,2),
    calculated_by BIGINT,
    calculated_at DATETIME(6),
    confirmed_by BIGINT,
    confirmed_at DATETIME(6),
    paid_by BIGINT,
    paid_at DATETIME(6),
    version INTEGER,
    created_at DATETIME(6),
    updated_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_pay_batch_month UNIQUE (pay_month)
);

ALTER TABLE pay_record ADD COLUMN batch_id BIGINT;
ALTER TABLE pay_record ADD COLUMN rule_version VARCHAR(32);
ALTER TABLE pay_record ADD COLUMN calc_detail VARCHAR(2000);
CREATE INDEX idx_pay_batch ON pay_record (batch_id);

ALTER TABLE emp_employee ADD COLUMN source_candidate_id BIGINT;
ALTER TABLE emp_employee ADD CONSTRAINT uk_emp_source_candidate UNIQUE (source_candidate_id);

ALTER TABLE hr_certificate ADD COLUMN approver_comment VARCHAR(256);
ALTER TABLE hr_certificate ADD COLUMN decided_by BIGINT;
ALTER TABLE hr_certificate ADD COLUMN decided_at DATETIME(6);
ALTER TABLE hr_certificate ADD COLUMN issued_at DATETIME(6);
ALTER TABLE hr_certificate ADD COLUMN valid_until DATE;
ALTER TABLE hr_certificate ADD COLUMN certificate_no VARCHAR(64);
CREATE INDEX idx_cert_emp ON hr_certificate (employee_id);

ALTER TABLE hr_todo ADD COLUMN biz_type VARCHAR(32);

ALTER TABLE recruit_candidate ADD COLUMN job_id BIGINT;
ALTER TABLE recruit_candidate ADD COLUMN converted_employee_id BIGINT;

CREATE TABLE recruit_stage (
    id BIGINT NOT NULL AUTO_INCREMENT,
    candidate_id BIGINT NOT NULL,
    from_status VARCHAR(32),
    to_status VARCHAR(32),
    operator_id BIGINT,
    note VARCHAR(256),
    created_at DATETIME(6),
    PRIMARY KEY (id)
);
CREATE INDEX idx_stage_candidate ON recruit_stage (candidate_id);
