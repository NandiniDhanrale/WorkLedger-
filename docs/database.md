# WorkLedger — Database Design

PostgreSQL 14. Schema is owned by Flyway migrations (`src/main/resources/db/migration/`);
Hibernate runs with `ddl-auto: validate`, so the Java entity model must match the migration
exactly and the schema is never altered automatically at runtime.

## ER diagram

```mermaid
erDiagram
    departments ||--o{ employees : "employs"
    work_policies ||--o{ employees : "governs"
    employees ||--o{ employees : "manages"
    employees ||--o{ attendance : "records"
    employees ||--o{ timesheets : "owns"
    timesheets ||--o{ timesheet_entries : "contains"
    employees ||--o{ leave_requests : "requests"
    employees ||--o{ leave_balances : "holds"
    employees ||--o{ audit_logs : "acts"
    employees }o--o| employees : "reviews"

    departments {
        bigint id PK
        varchar name UK
        varchar description
        timestamptz created_at
    }
    work_policies {
        bigint id PK
        varchar name UK
        varchar timezone
        int standard_daily_minutes
        int overtime_threshold_minutes
        int standard_weekly_days
        int default_unpaid_break_minutes
    }
    employees {
        bigint id PK
        varchar employee_code UK
        varchar first_name
        varchar last_name
        varchar email UK
        varchar password_hash
        bigint department_id FK
        bigint manager_id FK
        bigint work_policy_id FK
        varchar role "EMPLOYEE | MANAGER | ADMIN"
        date joining_date
        boolean active
    }
    attendance {
        bigint id PK
        bigint employee_id FK
        date work_date
        timestamptz clock_in_at
        timestamptz clock_out_at
        int unpaid_break_minutes
        int total_worked_minutes
        int regular_minutes
        int overtime_minutes
        varchar status "OPEN | COMPLETED"
        int version
    }
    timesheets {
        bigint id PK
        bigint employee_id FK
        date week_start_date "UK with employee_id"
        date week_end_date
        int total_worked_minutes
        int regular_minutes
        int overtime_minutes
        varchar status "DRAFT | SUBMITTED | APPROVED | REJECTED"
        timestamptz submitted_at
        timestamptz reviewed_at
        bigint reviewed_by_id FK
        varchar rejection_reason
        int version
    }
    timesheet_entries {
        bigint id PK
        bigint timesheet_id FK "cascade delete"
        date work_date "UK with timesheet_id"
        int total_worked_minutes
        int regular_minutes
        int overtime_minutes
    }
    leave_requests {
        bigint id PK
        bigint employee_id FK
        varchar leave_type "ANNUAL | SICK | UNPAID"
        date start_date
        date end_date
        int requested_days
        varchar reason
        varchar status "PENDING | APPROVED | REJECTED | CANCELLED"
        bigint reviewed_by_id FK
        timestamptz reviewed_at
        varchar rejection_reason
        int version
    }
    leave_balances {
        bigint id PK
        bigint employee_id FK
        varchar leave_type
        int balance_year "UK with employee_id+type"
        int total_days
        int used_days
        int version
    }
    audit_logs {
        bigint id PK
        bigint actor_employee_id FK
        varchar action
        varchar entity_type
        bigint entity_id
        timestamptz event_at
        varchar previous_status
        varchar new_status
        varchar metadata
    }
```

## Relationships

- `employees.manager_id` is a self-reference forming the reporting hierarchy. A check
  constraint forbids an employee being their own manager; the service layer additionally
  validates role, active status, and management cycles.
- `timesheets` ↔ `timesheet_entries` is one-to-many with `ON DELETE CASCADE`. Entries are
  immutable daily snapshots of attendance at generation time — one row per work date
  (`uq_entry_timesheet_date`).
- `leave_balances` is keyed by `(employee_id, leave_type, balance_year)`; the year is the
  year of the request's start date.
- `audit_logs` is append-only: rows are inserted in the same transaction as the business
  action and never updated or deleted.

## Integrity constraints enforced by the database

| Constraint | Rule |
|---|---|
| `chk_employee_not_own_manager` | `manager_id <> id` |
| `chk_clockout_after_clockin` | clock-out strictly after clock-in |
| `chk_break_within_session` | unpaid break cannot exceed session length |
| `chk_timesheet_week_length` | week is exactly 7 days |
| `chk_timesheet_week_monday` | weeks start on Monday (`ISODOW = 1`) |
| `chk_used_within_total` | leave usage never exceeds entitlement |
| `uq_timesheet_employee_week` | one timesheet per employee per week |
| `uq_balance_employee_type_year` | one balance row per employee/type/year |
| `uq_entry_timesheet_date` | one entry per date inside a timesheet |
| `uq_attendance_open_session` (partial unique index) | at most one open session per employee — the linchpin of clock-in concurrency safety |

`SchemaConstraintsIT` inserts violating rows with raw SQL and asserts every one of these is
rejected by PostgreSQL — the constraints are verified, not assumed.

## Indexing

Indexes cover the actual query patterns: employee lookups by name/manager/department,
attendance by `(employee_id, work_date)` and `work_date` (team-day and monthly range scans),
timesheets by employee/status/week (queues and reports), leave by employee/status/dates
(overlap checks and queues), balances by employee, and audit by event time, entity, and actor.

## Time semantics

- All event timestamps are `TIMESTAMPTZ`; Hibernate maps them to `Instant` with the JVM/JDBC
  pinned to UTC (`hibernate.jdbc.time_zone=UTC`), so instants are unambiguous everywhere.
- Business *dates* (`work_date`, week boundaries, leave days) are calendar dates derived in
  the employee's work-policy timezone. An overnight session (in at 22:00, out at 06:00) is
  attributed to the date on which it started in that timezone.
- Services depend on an injected `java.time.Clock`, never `Instant.now()` directly, which is
  what makes overtime/overnight behavior unit-testable.

## Locking strategy

- `@Version` optimistic locking on mutable entities (`attendance`, `timesheets`,
  `leave_requests`, `leave_balances`).
- `@Lock(PESSIMISTIC_WRITE)` (`SELECT … FOR UPDATE`) on the rows mutated by approvals:
  timesheets at review time and leave balances at deduction time. Combined with the state
  machine, concurrent approvals deterministically produce one success and one conflict.
