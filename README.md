# WorkLedger

Enterprise workforce and timesheet management system — attendance tracking, weekly timesheet
approval workflows, leave management with balances, monthly reporting with CSV export, and a
complete audit trail. Built with Spring Boot 3 / Java 21 and PostgreSQL.

> WorkLedger is an original portfolio project. It is not affiliated with ADP and does not
> reproduce any proprietary interface, branding, or assets. It does **not** calculate legally
> compliant payroll, taxation, or salary deductions.

---

## 1. Project introduction

WorkLedger is a full-stack, production-oriented Java web application that models how mid-size
companies track employee time: people clock in and out, roll their hours into weekly
timesheets, managers approve or reject them, leave requests draw down per-year balances, and
administrators audit everything and export monthly reports.

Every workflow is backed by real business rules enforced in both the service layer **and** the
database: a strict timesheet state machine, one-open-session guarantees under concurrency,
timezone-correct attendance math, and balance arithmetic that can never go negative.

## 2. Business problem

Spreadsheet-based time tracking breaks down exactly where companies need it most:

- **No single source of truth** — attendance edits silently change already-approved weeks.
  WorkLedger snapshots attendance into immutable timesheet entries.
- **Approvals race** — two managers clicking "approve" at once must not double-count.
  WorkLedger serializes approvals with pessimistic locking and a state machine.
- **Leave balances drift** — concurrent approvals overdrawing a balance are a classic bug.
  WorkLedger locks the balance row and rejects the loser.
- **No accountability** — without an audit trail, disputes are unresolvable. WorkLedger writes
  audit rows in the same transaction as every sensitive action.
- **Reports nobody trusts** — reports here are SQL aggregations over *approved* data only.

## 3. Key features

- **Three roles** — EMPLOYEE, MANAGER, ADMIN — with role-specific dashboards and navigation
- **Attendance** — clock in/out, unpaid breaks, overnight sessions, overtime per work policy,
  timezone-correct work dates, one-open-session guarantee even under concurrency
- **Weekly timesheets** — Monday-first weeks generated from attendance, immutable daily
  snapshots, submit / approve / reject / revise workflow with enforced review authority
  (only the assigned manager, never yourself)
- **Leave management** — ANNUAL / SICK / UNPAID types, working-day calculation, overlap
  detection, yearly balances deducted only on approval, concurrency-safe
- **Reporting** — monthly per-employee and per-department reports over approved entries,
  month-crossing weeks counted correctly, CSV export hardened against formula injection
- **Audit logging** — append-only trail for employee lifecycle, timesheet transitions, leave
  decisions, and balance changes, written in-transaction
- **Administration** — employee onboarding (no public registration), departments, work
  policies, leave-balance management, soft deactivation preserving history
- **REST API + web UI** — the same service layer drives both; the API is DTO-only with
  RFC 7807 errors, CSRF protection, and OpenAPI/Swagger documentation

## 4. Technology stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 3.4.1 (Spring MVC, Spring Data JPA, Spring Security 6) |
| Database | PostgreSQL 14, Flyway migrations, Hibernate 6 (`ddl-auto: validate`) |
| Frontend | Thymeleaf + thymeleaf-extras-springsecurity6, Bootstrap 5.3.3, Chart.js 4.4.7 (vendored — no CDN) |
| API docs | springdoc-openapi 2.7 (Swagger UI) |
| Build | Maven 3.9 (wrapper included) |
| Tests | JUnit 5, Mockito, AssertJ, Spring MockMvc; integration tests against real PostgreSQL (JUnit + maven-failsafe) |
| Packaging | Executable jar; multi-stage Dockerfile; docker-compose |

## 5. MVC architecture diagram

```mermaid
flowchart TB
    Browser -->|HTML form / page| WC[Web Controllers]
    Client[API client] -->|JSON + XSRF header| RC[REST Controllers]
    SEC[Spring Security filter chain<br/>authn · CSRF · authorization] -.-> WC & RC
    WC & RC --> SVC[Service layer<br/>business rules · transactions · locking]
    SVC --> AUD[AuditService]
    SVC --> REPO[Spring Data JPA repositories]
    REPO --> PG[(PostgreSQL<br/>constraints · indexes · locks)]
    WC --> T[Thymeleaf views<br/>Bootstrap · Chart.js]
    RC --> DTO[DTO + RFC 7807 problem responses]
```

## 6. Module architecture

Package-by-feature under `com.workledger`; cross-module access goes through services only.

| Module | Responsibility |
|---|---|
| `security` | SecurityConfig, authentication entry points, CurrentEmployeeProvider |
| `employee` / `department` / `policy` | Org structure, onboarding, search |
| `attendance` | Clock events, overtime math, team day views |
| `timesheet` | Weekly snapshots and the approval state machine |
| `leave` | Requests, balances, working-day rules |
| `reporting` | SQL aggregations, CSV export |
| `audit` | Append-only audit trail |
| `dashboard` | Role-specific dashboard projections |
| `common` | Exceptions, RFC 7807 handler, CSV utilities, time formatting |
| `config` | Clock bean, demo-data initializer |

## 7. Database ER diagram

```mermaid
erDiagram
    departments ||--o{ employees : employs
    work_policies ||--o{ employees : governs
    employees ||--o{ employees : manages
    employees ||--o{ attendance : records
    employees ||--o{ timesheets : owns
    timesheets ||--o{ timesheet_entries : contains
    employees ||--o{ leave_requests : requests
    employees ||--o{ leave_balances : holds
    employees ||--o{ audit_logs : acts
```

Full column-level diagram, constraint table, and indexing rationale:
[docs/database.md](docs/database.md)

## 8. Timesheet state-transition diagram

```mermaid
stateDiagram-v2
    [*] --> DRAFT : generate from attendance
    DRAFT --> SUBMITTED : employee submits
    SUBMITTED --> APPROVED : assigned manager approves
    SUBMITTED --> REJECTED : assigned manager rejects (reason required)
    REJECTED --> DRAFT : employee revises (entries rebuilt)
    APPROVED --> [*] : immutable; feeds reports
```

Guards: only the owner submits/revises; only the assigned manager reviews; self-review is
always forbidden; invalid transitions return 409; concurrent reviews serialize on a row lock.

## 9. Project directory structure

```text
workledger/
├── Dockerfile                  # multi-stage build → JRE 21 runtime
├── docker-compose.yml          # app + PostgreSQL 14
├── .env.example                # documented environment template (never commit a real .env)
├── pom.xml
├── .github/workflows/ci.yml    # verify + package with PostgreSQL service
├── docs/
│   ├── architecture.md         # module map, transactions, concurrency, security
│   ├── database.md             # ER diagram, constraints, locking
│   ├── api.md                  # REST reference
│   ├── api/openapi.json        # exported OpenAPI spec
│   ├── postman/                # Postman collection with CSRF automation
│   └── screenshots/            # real UI captures
└── src/
    ├── main/java/com/workledger/
    │   ├── attendance/  audit/  common/  config/  dashboard/  department/
    │   ├── employee/    leave/  policy/  reporting/  security/ timesheet/
    │   └── WorkLedgerApplication.java
    ├── main/resources/
    │   ├── application.yml / application-dev.yml
    │   ├── db/migration/V1__init.sql
    │   ├── static/ (css, js, vendored bootstrap + chart.js)
    │   └── templates/ (admin, auth, employee, error, fragments, manager)
    └── test/java/com/workledger/
        ├── *Test.java          # unit tests (mvn test)
        ├── *IT.java            # integration tests vs PostgreSQL (mvn verify)
        └── support/BaseIntegrationTest.java
```

## 10. Prerequisites

| Tool | Version |
|---|---|
| JDK | 21+ |
| Maven | 3.9+ (or just use `./mvnw`) |
| PostgreSQL | 14+ (local install or Docker) |
| Docker | optional, for containerized run |

## 11. Environment configuration

Configuration is externalized entirely through environment variables (see `.env.example`):

| Variable | Purpose | Default |
|---|---|---|
| `WL_DATABASE_URL` | JDBC URL | `jdbc:postgresql://localhost:5432/workledger` |
| `WL_DATABASE_USERNAME` / `WL_DATABASE_PASSWORD` | DB credentials | `workledger` / *(none)* |
| `SERVER_PORT` | HTTP port | `8080` |
| `WL_DEMO_DATA` | Seed demo dataset (`dev` profile only) | `false` |
| `WL_ADMIN_PASSWORD` / `WL_MANAGER_PASSWORD` / `WL_EMPLOYEE_PASSWORD` | Demo account passwords when demo data is enabled | dev-only defaults |
| `WL_TEST_DATABASE_URL` / `WL_TEST_DATABASE_USERNAME` / `WL_TEST_DATABASE_PASSWORD` | Integration-test database | `localhost:5432/workledger_test` |

## 12. Local installation

```bash
# 1. Create the database and user (PostgreSQL 14+)
sudo -u postgres psql -c "CREATE USER workledger WITH PASSWORD 'workledger_dev_pw';"
sudo -u postgres psql -c "CREATE DATABASE workledger OWNER workledger;"
sudo -u postgres psql -c "CREATE DATABASE workledger_test OWNER workledger;"   # for integration tests

# 2. Configure
cp .env.example .env   # edit values; export them or rely on dev-profile defaults

# 3. Compile
./mvnw compile

# 4. Run (dev profile seeds demo data)
export WL_DATABASE_URL=jdbc:postgresql://localhost:5432/workledger
export WL_DATABASE_USERNAME=workledger
export WL_DATABASE_PASSWORD=workledger_dev_pw
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# 5. Open http://localhost:8080 — Flyway migrates the schema automatically on first boot
```

**Tests** — unit tests need no database:

```bash
./mvnw test      # 53 unit tests
./mvnw verify    # additionally runs 40 integration tests against workledger_test
```

**Stop** — `Ctrl+C` the run process, or `pkill -f spring-boot:run`.

**Troubleshooting**

| Symptom | Fix |
|---|---|
| `Connection refused` to PostgreSQL | start the server: `pg_ctlcluster 14 main start` or check Docker container |
| `Schema validation failed` | drop/recreate the DB so Flyway baseline is clean; never edit V1 after it has run |
| 403 on every POST in API clients | re-fetch a page after login — the CSRF token rotates at login; then send `X-XSRF-TOKEN` |
| Port 8080 in use | `SERVER_PORT=9090 ./mvnw spring-boot:run …` |

## 13. Docker installation

```bash
cp .env.example .env      # set WL_DATABASE_PASSWORD (required) and anything else
docker compose up --build
# app on http://localhost:8080, PostgreSQL 14 on localhost:5432 (persistent volume)
docker compose down       # add -v to also delete the database volume
```

The application container waits for PostgreSQL health, then Flyway creates the schema. Demo
data is seeded only when `WL_DEMO_DATA=true` — leave it `false` outside development.

## 14. Demo user setup

With the `dev` profile (demo data enabled), three primary accounts plus a full org chart are
seeded with realistic attendance, timesheets, leave, and audit history:

| Role | Email | Password |
|---|---|---|
| Admin | `admin@workledger.demo` | `AdminPassw0rd!` |
| Manager | `vikram.shah@workledger.demo` | `ManagerPassw0rd!` |
| Employee | `priya.nair@workledger.demo` | `EmployeePassw0rd!` |

A second manager, `lena.kovacs@workledger.demo` (same manager password), has a pending
approval queue. These are development-only credentials — override them via
`WL_*_PASSWORD` and never reuse them anywhere real.

## 15. API documentation

- Reference: [docs/api.md](docs/api.md)
- OpenAPI spec: [docs/api/openapi.json](docs/api/openapi.json) — exported from the running app
- Swagger UI (when running): `http://localhost:8080/swagger-ui.html`

27 endpoints across employees, attendance, timesheets, leave, reports, and audit. JSON in/out,
DTO-only responses, RFC 7807 errors, role-gated.

## 16. Postman instructions

Import `docs/postman/WorkLedger.postman_collection.json` into Postman, then:

1. **Auth → GET login page** — seeds the `XSRF-TOKEN` cookie.
2. **Auth → POST login (form)** — a pre-request script injects the `_csrf` value from the
   cookie; edit `username`/`password` for the role you want.
3. **Auth → GET dashboard** — mandatory once after login: login rotates the CSRF token and
   this re-seeds the cookie jar.
4. Run any other request — a collection-level pre-request script copies the cookie into the
   `X-XSRF-TOKEN` header automatically. Timesheet/leave creation tests stash the new IDs in
   collection variables for the follow-up requests.

## 17. Testing instructions

**93 automated tests, all passing** (executed against PostgreSQL 14 on this machine,
2026-12-23):

```text
Unit tests        (mvn test):    53 run, 0 failures  — service rules, overtime math,
                                   state transitions, CSV injection, validation
Integration tests (mvn verify):  40 run, 0 failures  — real PostgreSQL, real filter chain
  AttendanceConcurrencyIT         5   — duplicate clock-in 409, 8-thread race → exactly 1 session
  TimesheetWorkflowIT             4   — full lifecycle, concurrent approve → 1 success / 1 conflict
  LeaveBalanceConcurrencyIT       1   — two 4-day approvals vs 5-day balance → exactly 1 success
  SecurityWebIT                  16   — form login, CSRF enforcement, role/resource authorization
  ReportingIT                     4   — month-crossing aggregation, CSV injection escaping
  SchemaConstraintsIT            10   — every DB check/unique constraint verified via raw SQL
```

Integration tests run against a **local PostgreSQL instance** — no Testcontainers required.
Point them elsewhere with `WL_TEST_DATABASE_URL/USERNAME/PASSWORD`. CI runs the full `verify`
with a PostgreSQL 14 service container.

A browser-driven end-to-end pass additionally verified all 28 UI flows (login, all dashboards,
queues, forms, authorization blocks) with real screenshots in `docs/screenshots/`.

## 18. Security considerations

- **No public registration** — accounts are created by admins only.
- **BCrypt** password hashing; passwords never logged, never in DTOs, never in audit metadata.
- **CSRF enabled everywhere** — cookie token + header validation; never disabled for tests.
- **Session fixation** protection via rotation at login; `HttpOnly` + `SameSite=Lax` cookies.
- **Two-layer authorization** — URL rules in the security filter chain *and* resource-level
  checks in services (team membership, ownership, no self-review).
- **Database as enforcer** — constraints, the partial unique index, and pessimistic locks make
  race-driven corruption impossible even if application code is bypassed.
- **CSV formula-injection escaping**, RFC 7807 errors without internals, actuator limited to
  a detail-free `/actuator/health`, security headers, parameterized queries everywhere,
  no secrets in the repository (`.env` is git-ignored; `.env.example` documents variables).

## 19. Design decisions

- **Modular monolith over microservices** — the domain is tightly interconnected (snapshots,
  balances, reports); one transaction manager gives atomicity the workflows depend on.
  See [docs/architecture.md](docs/architecture.md).
- **Spring MVC + server rendering** — enterprise form/workflow UX with one artifact and one
  security model shared by web and API.
- **Timesheet entries as immutable snapshots** — approved weeks are insulated from later
  attendance corrections; revision explicitly rebuilds them.
- **`TIMESTAMPTZ` + `Instant` + injected `Clock`** — unambiguous instants, timezone-correct
  business dates, deterministic tests for overnight/overtime logic.
- **Pessimistic locks on approval paths, optimistic `@Version` elsewhere** — approvals are the
  contended operations; everywhere else optimistic locking is cheaper.
- **Flyway + `validate`** — the schema is code-reviewed SQL, never auto-generated at runtime.
- **DTO-only REST** — entity graphs (and lazy-loading behavior) never leak into the contract.

## 20. Known limitations

- No email notifications (no external services configured); approval queues are pull-based.
- Leave balances are allocated manually by admins; no automatic annual accrual scheduler.
- Reporting covers the current schema dimensions (month, department, employee); no custom
  date-range picker yet.
- Single-node session store — horizontal scaling would need Spring Session.
- Timesheet generation covers the employee's own attendance; corrections by managers are not
  yet part of the workflow.
- Not payroll software: no salary, tax, or statutory deduction calculations, by design.

## 21. Future improvements

- Email/notification hooks on approval events (pluggable `NotificationService`).
- Accrual scheduler for yearly leave allocation.
- Spring Session + stateless scaling; cache-Control hardening review.
- Manager-initiated attendance corrections with their own audit trail.
- Actuator metrics + Prometheus endpoint behind admin auth.
- Extracting a module into a service if scale ever demands it — the module boundaries are
  already drawn for that.

## 22. Application screenshots

Real captures of the running application (no mockups). Full set in `docs/screenshots/`.

**Login**

![Login](docs/screenshots/01-login.png)

**Employee dashboard** — clock widget, recent attendance, latest timesheet, leave balances

![Employee dashboard](docs/screenshots/03-employee-dashboard.png)

**Employee timesheet detail** — immutable daily entries, state badge

![Timesheet detail](docs/screenshots/06-employee-timesheet-detail.png)

**Manager timesheet review** — daily breakdown with approve / reject decision

![Manager review](docs/screenshots/15-manager-timesheet-review.png)

**Manager team attendance**

![Team attendance](docs/screenshots/14-manager-team-attendance.png)

**Admin dashboard**

![Admin dashboard](docs/screenshots/16-admin-dashboard.png)

**Admin employee management**

![Employees](docs/screenshots/17-admin-employees.png)

**Monthly reports**

![Reports](docs/screenshots/20-admin-reports.png)

**Audit log**

![Audit](docs/screenshots/21-admin-audit.png)

**Access denied enforcement**

![Access denied](docs/screenshots/10-access-denied.png)
