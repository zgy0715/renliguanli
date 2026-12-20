-- HRMS 基线表结构（兼容 H2 MySQL 模式与 MySQL 8）
CREATE TABLE att_leave (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    type VARCHAR(32),
    start_time DATETIME(6),
    end_time DATETIME(6),
    days DOUBLE,
    reason VARCHAR(256),
    approver_id BIGINT,
    status VARCHAR(16),
    approver_comment VARCHAR(256),
    decided_by BIGINT,
    decided_at DATETIME(6),
    created_at DATETIME(6),
    updated_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE att_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    work_date DATE,
    check_in TIME(6),
    check_out TIME(6),
    method VARCHAR(16),
    status VARCHAR(16),
    work_hours DOUBLE,
    overtime_hours DOUBLE,
    remark VARCHAR(128),
    confirmed BOOLEAN,
    created_at DATETIME(6),
    PRIMARY KEY (id)
);
CREATE INDEX idx_att_emp_date ON att_record (employee_id, work_date);
CREATE INDEX idx_att_month ON att_record (work_date);

CREATE TABLE att_shift (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(64) NOT NULL,
    type VARCHAR(32),
    dept_id BIGINT,
    work_start TIME(6),
    work_end TIME(6),
    standard_hours INTEGER,
    flexible BOOLEAN,
    late_grace_minutes INTEGER,
    work_days VARCHAR(32),
    status INTEGER,
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE emp_contract (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    type VARCHAR(32),
    contract_no VARCHAR(64),
    start_date DATE,
    end_date DATE,
    sign_date DATE,
    status VARCHAR(16),
    e_signed BOOLEAN,
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE emp_education (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    degree VARCHAR(16),
    school VARCHAR(64),
    major VARCHAR(64),
    start_date DATE,
    end_date DATE,
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE org_department (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(64) NOT NULL,
    code VARCHAR(32),
    parent_id BIGINT,
    leader_id BIGINT,
    sort INTEGER,
    status INTEGER,
    created_at DATETIME(6),
    updated_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE org_position (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(64) NOT NULL,
    code VARCHAR(32),
    level VARCHAR(16),
    dept_id BIGINT,
    category VARCHAR(32),
    created_at DATETIME(6),
    updated_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE emp_employee (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_no VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    gender VARCHAR(16),
    birth_date DATE,
    id_card VARCHAR(32),
    phone VARCHAR(32),
    email VARCHAR(128),
    address VARCHAR(64),
    avatar VARCHAR(256),
    department_id BIGINT,
    position_id BIGINT,
    level VARCHAR(16),
    manager_id BIGINT,
    hire_date DATE,
    regular_date DATE,
    leave_date DATE,
    status VARCHAR(16) NOT NULL,
    education VARCHAR(16),
    school VARCHAR(64),
    major VARCHAR(64),
    marital_status VARCHAR(16),
    political_status VARCHAR(16),
    nationality VARCHAR(16),
    native_place VARCHAR(32),
    base_salary DECIMAL(38,2),
    bank_card VARCHAR(32),
    emergency_contact VARCHAR(32),
    emergency_phone VARCHAR(32),
    tags VARCHAR(256),
    grid_cell VARCHAR(8),
    profile_score INTEGER,
    created_at DATETIME(6),
    updated_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_emp_no UNIQUE (employee_no),
    CONSTRAINT fk_emp_dept FOREIGN KEY (department_id) REFERENCES org_department (id),
    CONSTRAINT fk_emp_position FOREIGN KEY (position_id) REFERENCES org_position (id)
);
CREATE INDEX idx_emp_dept ON emp_employee (department_id);
CREATE INDEX idx_emp_status ON emp_employee (status);

CREATE TABLE emp_transfer (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    type VARCHAR(32),
    from_dept_id BIGINT,
    to_dept_id BIGINT,
    from_position_id BIGINT,
    to_position_id BIGINT,
    from_level VARCHAR(16),
    to_level VARCHAR(16),
    effective_date DATE,
    reason VARCHAR(256),
    operator_id BIGINT,
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE hr_announcement (
    id BIGINT NOT NULL AUTO_INCREMENT,
    title VARCHAR(128) NOT NULL,
    type VARCHAR(16),
    content VARCHAR(2000),
    publisher_id BIGINT,
    pinned BOOLEAN,
    publish_time DATETIME(6),
    status VARCHAR(16),
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE hr_certificate (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    type VARCHAR(16),
    purpose VARCHAR(128),
    status VARCHAR(16),
    effective_date DATE,
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE hr_todo (
    id BIGINT NOT NULL AUTO_INCREMENT,
    title VARCHAR(128) NOT NULL,
    type VARCHAR(32),
    assignee_id BIGINT,
    biz_id BIGINT,
    priority VARCHAR(8),
    status VARCHAR(16),
    due_time DATETIME(6),
    created_at DATETIME(6),
    completed_at DATETIME(6),
    PRIMARY KEY (id)
);
CREATE INDEX idx_todo_assignee ON hr_todo (assignee_id, status);

CREATE TABLE pay_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    pay_month VARCHAR(8) NOT NULL,
    base_salary DECIMAL(38,2),
    position_salary DECIMAL(38,2),
    performance_salary DECIMAL(38,2),
    allowance DECIMAL(38,2),
    overtime_pay DECIMAL(38,2),
    bonus DECIMAL(38,2),
    gross_amount DECIMAL(38,2),
    social_pension DECIMAL(38,2),
    social_medical DECIMAL(38,2),
    social_unemployment DECIMAL(38,2),
    housing_fund DECIMAL(38,2),
    tax DECIMAL(38,2),
    deduction DECIMAL(38,2),
    deduction_total DECIMAL(38,2),
    net_amount DECIMAL(38,2),
    status VARCHAR(16),
    operator_id BIGINT,
    pay_date DATE,
    created_at DATETIME(6),
    updated_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_pay_emp_month UNIQUE (employee_id, pay_month)
);
CREATE INDEX idx_pay_month ON pay_record (pay_month);
CREATE INDEX idx_pay_emp ON pay_record (employee_id);

CREATE TABLE perf_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    period VARCHAR(16),
    mode VARCHAR(16),
    score DOUBLE,
    rating VARCHAR(4),
    status VARCHAR(16),
    interview_note VARCHAR(512),
    evaluator_id BIGINT,
    created_at DATETIME(6),
    PRIMARY KEY (id)
);
CREATE INDEX idx_perf_emp ON perf_record (employee_id);

CREATE TABLE recruit_candidate (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(64) NOT NULL,
    phone VARCHAR(32),
    email VARCHAR(128),
    position VARCHAR(64),
    channel VARCHAR(32),
    education VARCHAR(16),
    work_years INTEGER,
    resume_score INTEGER,
    status VARCHAR(32),
    apply_date DATE,
    remark VARCHAR(256),
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE recruit_job (
    id BIGINT NOT NULL AUTO_INCREMENT,
    title VARCHAR(64) NOT NULL,
    dept_id BIGINT,
    headcount INTEGER,
    filled INTEGER,
    status VARCHAR(16),
    priority VARCHAR(8),
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE sys_dict (
    id BIGINT NOT NULL AUTO_INCREMENT,
    type VARCHAR(64) NOT NULL,
    label VARCHAR(32) NOT NULL,
    value VARCHAR(64) NOT NULL,
    sort INTEGER,
    status INTEGER,
    PRIMARY KEY (id)
);

CREATE TABLE sys_operation_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    operator_id BIGINT,
    operator_name VARCHAR(255),
    module VARCHAR(64),
    action VARCHAR(32),
    target_id BIGINT,
    result VARCHAR(16),
    description VARCHAR(512),
    ip VARCHAR(64),
    created_at DATETIME(6),
    PRIMARY KEY (id)
);
CREATE INDEX idx_log_created ON sys_operation_log (created_at);
CREATE INDEX idx_log_module_action ON sys_operation_log (module, action);

CREATE TABLE sys_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL,
    password VARCHAR(255) NOT NULL,
    display_name VARCHAR(64),
    role VARCHAR(32) NOT NULL,
    employee_id BIGINT,
    status INTEGER,
    token_version INTEGER NOT NULL DEFAULT 0,
    last_login_at DATETIME(6),
    created_at DATETIME(6),
    updated_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_user_username UNIQUE (username)
);

CREATE TABLE train_course (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(128) NOT NULL,
    category VARCHAR(32),
    teacher VARCHAR(64),
    hours DOUBLE,
    online BOOLEAN,
    description VARCHAR(512),
    avg_rating DOUBLE,
    learner_count INTEGER,
    status VARCHAR(16),
    created_at DATETIME(6),
    PRIMARY KEY (id)
);

CREATE TABLE train_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT,
    course_id BIGINT,
    status VARCHAR(16),
    progress INTEGER,
    exam_score DOUBLE,
    passed BOOLEAN,
    enrolled_at DATETIME(6),
    completed_at DATETIME(6),
    PRIMARY KEY (id)
);
CREATE INDEX idx_trainee ON train_record (employee_id);
