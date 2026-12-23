-- WorkLedger schema baseline (PostgreSQL)

CREATE TABLE departments (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(500),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE work_policies (
    id                          BIGSERIAL PRIMARY KEY,
    name                        VARCHAR(100) NOT NULL UNIQUE,
    timezone                    VARCHAR(64)  NOT NULL,
    standard_daily_minutes      INTEGER NOT NULL CHECK (standard_daily_minutes > 0),
    overtime_threshold_minutes  INTEGER NOT NULL CHECK (overtime_threshold_minutes >= 0),
    standard_weekly_days        INTEGER NOT NULL CHECK (standard_weekly_days BETWEEN 1 AND 7),
    default_unpaid_break_minutes INTEGER NOT NULL DEFAULT 0 CHECK (default_unpaid_break_minutes >= 0),
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE employees (
    id             BIGSERIAL PRIMARY KEY,
    employee_code  VARCHAR(20)  NOT NULL UNIQUE,
    first_name     VARCHAR(80)  NOT NULL,
    last_name      VARCHAR(80)  NOT NULL,
    email          VARCHAR(255) NOT NULL UNIQUE,
    password_hash  VARCHAR(100) NOT NULL,
    phone          VARCHAR(32),
    job_title      VARCHAR(120),
    department_id  BIGINT REFERENCES departments (id),
    manager_id     BIGINT REFERENCES employees (id),
    work_policy_id BIGINT REFERENCES work_policies (id),
    role           VARCHAR(20) NOT NULL CHECK (role IN ('EMPLOYEE', 'MANAGER', 'ADMIN')),
    joining_date   DATE NOT NULL,
    active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_employee_not_own_manager CHECK (manager_id IS NULL OR manager_id <> id)
);

CREATE INDEX idx_employees_name ON employees (last_name, first_name);
CREATE INDEX idx_employees_manager ON employees (manager_id);
CREATE INDEX idx_employees_department ON employees (department_id);

CREATE TABLE attendance (
    id                   BIGSERIAL PRIMARY KEY,
    employee_id          BIGINT NOT NULL REFERENCES employees (id),
    work_date            DATE NOT NULL,
    clock_in_at          TIMESTAMPTZ NOT NULL,
    clock_out_at         TIMESTAMPTZ,
    unpaid_break_minutes INTEGER NOT NULL DEFAULT 0 CHECK (unpaid_break_minutes >= 0),
    total_worked_minutes INTEGER CHECK (total_worked_minutes IS NULL OR total_worked_minutes >= 0),
    regular_minutes      INTEGER CHECK (regular_minutes IS NULL OR regular_minutes >= 0),
    overtime_minutes     INTEGER CHECK (overtime_minutes IS NULL OR overtime_minutes >= 0),
    status               VARCHAR(20) NOT NULL CHECK (status IN ('OPEN', 'COMPLETED')),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    version              INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT chk_clockout_after_clockin CHECK (clock_out_at IS NULL OR clock_out_at > clock_in_at),
    CONSTRAINT chk_break_within_session CHECK (
        clock_out_at IS NULL
        OR unpaid_break_minutes <= GREATEST(0, EXTRACT(EPOCH FROM (clock_out_at - clock_in_at))::INTEGER / 60)
    )
);

-- Only one open (unclosed) attendance session per employee.
CREATE UNIQUE INDEX uq_attendance_open_session ON attendance (employee_id) WHERE clock_out_at IS NULL;
CREATE INDEX idx_attendance_employee_date ON attendance (employee_id, work_date);
CREATE INDEX idx_attendance_work_date ON attendance (work_date);

CREATE TABLE timesheets (
    id                   BIGSERIAL PRIMARY KEY,
    employee_id          BIGINT NOT NULL REFERENCES employees (id),
    week_start_date      DATE NOT NULL,
    week_end_date        DATE NOT NULL,
    total_worked_minutes INTEGER NOT NULL DEFAULT 0 CHECK (total_worked_minutes >= 0),
    regular_minutes      INTEGER NOT NULL DEFAULT 0 CHECK (regular_minutes >= 0),
    overtime_minutes     INTEGER NOT NULL DEFAULT 0 CHECK (overtime_minutes >= 0),
    status               VARCHAR(20) NOT NULL CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED')),
    submitted_at         TIMESTAMPTZ,
    reviewed_at          TIMESTAMPTZ,
    reviewed_by_id       BIGINT REFERENCES employees (id),
    rejection_reason     VARCHAR(1000),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    version              INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uq_timesheet_employee_week UNIQUE (employee_id, week_start_date),
    CONSTRAINT chk_timesheet_week_length CHECK (week_end_date = week_start_date + INTERVAL '6 days'),
    CONSTRAINT chk_timesheet_week_monday CHECK (EXTRACT(ISODOW FROM week_start_date) = 1)
);

CREATE INDEX idx_timesheets_employee ON timesheets (employee_id);
CREATE INDEX idx_timesheets_status ON timesheets (status);
CREATE INDEX idx_timesheets_week ON timesheets (week_start_date);

CREATE TABLE timesheet_entries (
    id                   BIGSERIAL PRIMARY KEY,
    timesheet_id         BIGINT NOT NULL REFERENCES timesheets (id) ON DELETE CASCADE,
    work_date            DATE NOT NULL,
    total_worked_minutes INTEGER NOT NULL DEFAULT 0 CHECK (total_worked_minutes >= 0),
    regular_minutes      INTEGER NOT NULL DEFAULT 0 CHECK (regular_minutes >= 0),
    overtime_minutes     INTEGER NOT NULL DEFAULT 0 CHECK (overtime_minutes >= 0),
    CONSTRAINT uq_entry_timesheet_date UNIQUE (timesheet_id, work_date)
);

CREATE INDEX idx_entries_timesheet ON timesheet_entries (timesheet_id);

CREATE TABLE leave_requests (
    id               BIGSERIAL PRIMARY KEY,
    employee_id      BIGINT NOT NULL REFERENCES employees (id),
    leave_type       VARCHAR(20) NOT NULL CHECK (leave_type IN ('ANNUAL', 'SICK', 'UNPAID')),
    start_date       DATE NOT NULL,
    end_date         DATE NOT NULL,
    requested_days   INTEGER NOT NULL CHECK (requested_days >= 0),
    reason           VARCHAR(1000),
    status           VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    reviewed_by_id   BIGINT REFERENCES employees (id),
    reviewed_at      TIMESTAMPTZ,
    rejection_reason VARCHAR(1000),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    version          INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT chk_leave_date_order CHECK (start_date <= end_date)
);

CREATE INDEX idx_leave_employee ON leave_requests (employee_id);
CREATE INDEX idx_leave_status ON leave_requests (status);
CREATE INDEX idx_leave_dates ON leave_requests (start_date, end_date);

CREATE TABLE leave_balances (
    id           BIGSERIAL PRIMARY KEY,
    employee_id  BIGINT NOT NULL REFERENCES employees (id),
    leave_type   VARCHAR(20) NOT NULL CHECK (leave_type IN ('ANNUAL', 'SICK', 'UNPAID')),
    balance_year INTEGER NOT NULL,
    total_days   INTEGER NOT NULL DEFAULT 0 CHECK (total_days >= 0),
    used_days    INTEGER NOT NULL DEFAULT 0 CHECK (used_days >= 0),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    version      INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uq_balance_employee_type_year UNIQUE (employee_id, leave_type, balance_year),
    CONSTRAINT chk_used_within_total CHECK (used_days <= total_days)
);

CREATE INDEX idx_balance_employee ON leave_balances (employee_id);

CREATE TABLE audit_logs (
    id                BIGSERIAL PRIMARY KEY,
    actor_employee_id BIGINT REFERENCES employees (id),
    action            VARCHAR(100) NOT NULL,
    entity_type       VARCHAR(50)  NOT NULL,
    entity_id         BIGINT,
    event_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    previous_status   VARCHAR(30),
    new_status        VARCHAR(30),
    metadata          VARCHAR(2000)
);

CREATE INDEX idx_audit_event_at ON audit_logs (event_at);
CREATE INDEX idx_audit_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX idx_audit_actor ON audit_logs (actor_employee_id);
