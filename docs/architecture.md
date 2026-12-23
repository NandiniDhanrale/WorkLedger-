# WorkLedger — Architecture

## Overview

WorkLedger is a **modular monolith** built with Spring Boot 3 (Spring MVC, Spring Data JPA,
Spring Security), PostgreSQL 14, and server-rendered Thymeleaf pages. A single deployable
unit contains all modules, organized package-by-feature under `com.workledger`.

## Why Spring MVC

- The product is a classic enterprise CRUD + workflow application: forms, approval queues,
  reports. Spring MVC with server-side rendering delivers this with far less complexity than
  a SPA + separate frontend, and one artifact simplifies deployment and security review.
- Spring MVC gives first-class integration with Spring Security (form login, CSRF, method
  security) and Bean Validation, so the web layer and the REST API share one security model.
- The team skill set targeted by this project (enterprise Java) centers on Spring MVC; choosing
  it keeps the codebase approachable and interview-discussable.

## Why a modular monolith (and not microservices)

- The domain (employees, attendance, timesheets, leave, reports) is tightly interconnected:
  timesheets snapshot attendance, approvals update balances, reports aggregate everything.
  Splitting that across services would replace method calls with network calls and distributed
  transactions without any scaling benefit at this size.
- A modular monolith still enforces boundaries: each module owns its entities, repositories,
  and services, and cross-module access goes through service interfaces — so modules can be
  extracted later if ever needed.
- One database, one transaction manager: approvals, balance deductions, and audit writes
  commit atomically. That guarantee is the core correctness property of the system.

## Module map

```mermaid
flowchart TB
    subgraph Web Layer
        WC[Web controllers<br/>Thymeleaf pages]
        API[REST controllers<br/>DTO-only JSON]
    end

    subgraph Modules
        EMP[employee<br/>EmployeeService]
        ATT[attendance<br/>AttendanceService]
        TS[timesheet<br/>TimesheetService]
        LV[leave<br/>LeaveService]
        RPT[reporting<br/>ReportService]
        AUD[audit<br/>AuditService]
        SEC[security<br/>SecurityConfig / CurrentEmployeeProvider]
        DSH[dashboard<br/>DashboardService]
    end

    subgraph Data
        DB[(PostgreSQL 14<br/>Flyway-migrated schema)]
    end

    WC --> EMP & ATT & TS & LV & RPT & DSH
    API --> EMP & ATT & TS & LV & RPT & AUD
    SEC -. guards .-> WC
    SEC -. guards .-> API
    EMP & ATT & TS & LV & RPT --> DB
    EMP & ATT & TS & LV --> AUD
    AUD --> DB
```

## Controller → Service → Repository flow

1. **Controllers** (`*WebController`, `*ApiController`) do no business logic. They parse input,
   call a service, and map results to views or DTOs. Web controllers translate business
   exceptions into flash messages; REST exceptions are handled centrally by
   `GlobalExceptionHandler` (RFC 7807 `application/problem+json`).
2. **Services** (`*Service`) own all business rules: state machines, authority checks,
   balance accounting, overtime computation. They are `@Transactional` boundaries.
3. **Repositories** (Spring Data JPA) execute queries. Complex or null-tolerant searches use
   dynamic JPQL (`EmployeeSearchRepositoryImpl`); aggregate queries return projections instead
   of loading entities.

REST controllers never expose JPA entities — only DTOs — so internal schema and lazy-loading
behavior cannot leak into the API contract.

## Transactions and consistency

- Every mutating service method is `@Transactional`. Approval operations load the target row
  with a **pessimistic write lock** (`SELECT … FOR UPDATE` via `@Lock(PESSIMISTIC_WRITE)`),
  so two managers approving the same timesheet serialize: the first commits, the second sees
  the new state and fails with a state-transition conflict.
- Entities carry `@Version` for **optimistic locking** as a second line of defense.
- **Audit rows are written inside the same transaction** as the business change, so an audit
  record exists if and only if the action committed.
- Timesheet entries are immutable snapshots of attendance at generation/refresh time; later
  edits to attendance history cannot silently alter a submitted week. Revision rebuilds entries
  **in place** (update/insert/delete by date) to avoid unique-constraint flush conflicts.

## Concurrency

| Scenario | Mechanism |
|---|---|
| Two concurrent clock-ins for one employee | Partial unique index `uq_attendance_open_session` — second insert fails and maps to 409 |
| Two concurrent timesheet approvals | Pessimistic lock on the timesheet row + state machine validation |
| Two concurrent leave approvals draining one balance | Pessimistic lock on the `leave_balances` row; insufficient balance rejects the second approval |
| Duplicate weekly timesheet | Unique constraint `(employee_id, week_start_date)` |
| Optimistic concurrency on shared entities | `@Version` columns |

These behaviors are exercised by real multithreaded integration tests
(`AttendanceConcurrencyIT`, `TimesheetWorkflowIT`, `LeaveBalanceConcurrencyIT`).

## Time handling

All timestamps are `TIMESTAMPTZ` in PostgreSQL and `java.time.Instant` in Java
(`hibernate.jdbc.time_zone=UTC`). Business dates (`work_date`, week boundaries) are computed
in the employee's **work-policy timezone** using an injected `java.time.Clock`, which makes
overnight sessions and overtime rules deterministic and testable.

## Security model

- **Authentication:** session-based form login (BCrypt password hashes). Session fixation is
  prevented by rotating the session at login.
- **CSRF:** cookie-based tokens (`CookieCsrfTokenRepository`) validated with
  `CsrfTokenRequestAttributeHandler`; browser forms submit hidden `_csrf` fields, API clients
  send `X-XSRF-TOKEN`. CSRF is never disabled.
- **Authorization:** URL rules in `SecurityConfig` (`/admin/**` → ADMIN, `/manager/**` →
  MANAGER, `/api/**` role-gated) plus **resource-level checks in services** — a manager can
  only review their own team's timesheets/leave, employees only see their own data, and nobody
  can approve their own submissions.
- **Errors:** RFC 7807 problem responses without internal details; sensitive data is never
  written to logs or DTOs. Actuator exposes only `/actuator/health` with no details.
- **API vs web split:** unauthenticated API calls get `401 application/problem+json`; web
  requests redirect to `/login`. Access denied → 403 problem JSON (API) or a 403 page (web).

## How attendance becomes an approved report

```mermaid
flowchart LR
    A[Clock in/out events<br/>attendance rows] -->|generate / refresh| B[Timesheet entries<br/>immutable daily snapshots]
    B -->|employee submits| C[SUBMITTED timesheet]
    C -->|manager approves<br/>pessimistic lock| D[APPROVED timesheet]
    D -->|SQL aggregation only| E[Monthly / department reports<br/>CSV export]
    C -. rejected .-> F[REJECTED]
    F -. revise .-> B
```

Reports aggregate **approved timesheet entries only** with SQL `GROUP BY` — records are never
loaded into memory for aggregation, and month-crossing weeks count only the days inside the
requested month.

## Frontend

Server-rendered Thymeleaf templates with a shared fragment layout (sidebar, navbar, alerts,
badges, pagination, breadcrumbs), Bootstrap 5 and Chart.js vendored locally (no CDN runtime
dependency), and a small `app.js` for the clock widget and charts fed by real backend data.
thymeleaf-extras-springsecurity6 drives role-based navigation visibility.
