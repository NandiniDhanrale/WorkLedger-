# Interview Q&A — based on the actual WorkLedger code

Twenty-five questions an interviewer can ask about this codebase, with answers grounded in
the real implementation.

**1. Why a modular monolith instead of microservices?**
The domain is tightly interconnected: timesheets snapshot attendance, approvals deduct leave
balances, reports aggregate all of it. Splitting into services would turn method calls into
network calls and force distributed transactions. The modules are still cleanly separated
(package-by-feature, cross-module access only through services), so extraction remains possible
if scale ever demands it. See `docs/architecture.md`.

**2. Walk me through the controller → service → repository flow for approving a timesheet.**
`TimesheetApiController.approve` parses the path id and calls `TimesheetService.approve`. The
service loads the timesheet **with a pessimistic write lock** (`findByIdForUpdate`), verifies
the caller is the employee's assigned manager, rejects self-review, validates the state
machine (SUBMITTED only), mutates the row, writes an audit record, and commits — all in one
`@Transactional` method. The repository is a plain Spring Data interface; no business logic
lives in the controller.

**3. How do you prevent two managers approving the same timesheet simultaneously?**
Three layers: the `@Lock(PESSIMISTIC_WRITE)` query serializes the reviews at the database row;
the state machine check inside the transaction turns the loser into a 409 conflict; and
`@Version` optimistic locking is a backstop. `TimesheetWorkflowIT` proves it with two threads:
exactly one success, one `InvalidStateTransitionException`.

**4. How is duplicate clock-in prevented under concurrency?**
A partial unique index — `uq_attendance_open_session ON attendance (employee_id) WHERE
clock_out_at IS NULL` — makes it impossible for two open sessions to exist, even if two app
threads race. The second insert violates the index and is mapped to 409.
`AttendanceConcurrencyIT` fires 8 concurrent clock-ins and asserts exactly one succeeds.

**5. Why use `TIMESTAMPTZ`/`Instant` rather than `LocalDateTime`?**
`LocalDateTime` has no timezone — it silently corrupts instants when servers or users move
zones. `TIMESTAMPTZ` stores absolute time; Hibernate is pinned to UTC
(`hibernate.jdbc.time_zone=UTC`). Business *dates* are derived in the employee's work-policy
timezone from those instants.

**6. How do you test time-dependent logic like overtime and overnight sessions?**
Services never call `Instant.now()` directly; they depend on an injected `java.time.Clock`
bean (`ClockConfig`). Unit tests substitute a fixed/mutable clock, so overnight sessions and
threshold math are deterministic.

**7. How does overtime calculation handle multiple sessions in one day?**
Sessions are processed in chronological order; worked minutes accumulate, and any minutes
beyond the policy's `overtime_threshold_minutes` become overtime. Chronological allocation
matters when entries feed weekly totals — see `AttendanceServiceTest`.

**8. Why are timesheet entries separate rows instead of recomputing from attendance?**
Immutability of approved data. Once a week is approved, later attendance corrections must not
rewrite history. `timesheet_entries` are snapshots taken at generation time; revising a
rejected timesheet rebuilds them explicitly, in place, by date.

**9. What was the Hibernate flush problem in revision, and how did you solve it?**
Hibernate flushes inserts before deletes, so clearing all entries and re-inserting the same
dates violated `uq_entry_timesheet_date`. `rebuildEntries` now diffs by date: update existing
rows in place, insert only new dates, delete only removed dates.

**10. How do leave balances stay consistent under concurrent approvals?**
`approve` locks the balance row (`SELECT … FOR UPDATE`), re-checks sufficiency inside the
transaction, deducts, and commits. The database constraint `chk_used_within_total
(used_days <= total_days)` is the final guarantee. `LeaveBalanceConcurrencyIT`: two 4-day
approvals against a 5-day balance → exactly one succeeds.

**11. Why is balance deducted at approval, not at request time?**
Requests are speculative; most systems only consume entitlement when leave is granted. It also
avoids refund complexity on rejection. UNPAID leave never touches balances at all.

**12. Explain your CSRF design.**
`CookieCsrfTokenRepository` (JS/Postman-readable cookie) plus
`CsrfTokenRequestAttributeHandler`, which validates the raw token sent as header/param.
Browser forms submit hidden `_csrf` fields; API clients send `X-XSRF-TOKEN`. Login rotates
both session and token, so clients reload a page after login — exactly what real browsers do.
CSRF is never disabled, including in tests: MockMvc tests use `SecurityMockMvcRequestPostProcessors.csrf()`.

**13. How does authorization work beyond URL rules?**
Two layers. The filter chain gates URLs by role (`/admin/**` → ADMIN, etc.). Services then
enforce resource-level rules: managers only review their own team, employees only see their
own data, nobody approves their own submissions. `SecurityWebIT` exercises real form logins
for all three roles and cross-role access attempts.

**14. Why RFC 7807 problem+json errors?**
One machine-readable error contract for every failure mode, produced centrally by
`GlobalExceptionHandler` — no ad-hoc error JSON, and internal details (stack traces, SQL)
never leak. API clients get 401/403 problem responses instead of redirects or HTML.

**15. Why `ddl-auto: validate` with Flyway?**
The schema is reviewed SQL in `V1__init.sql`, applied deterministically; Hibernate merely
validates the entity model matches it. Nothing mutates the schema at runtime — critical for
production safety and reproducibility across environments.

**16. How do you handle Hibernate's null-parameter typing issue in dynamic search?**
Hibernate 6 binds null parameters in null-tolerant JPQL (`:p IS NULL OR …`) as bytea on
PostgreSQL, which breaks `lower(bytea)`. `EmployeeSearchRepositoryImpl` builds JPQL
dynamically, adding filter clauses only when the parameter is non-null — no nulls are ever
bound.

**17. What does `open-in-view: false` force you to do, and why keep it?**
Associations can't be lazy-loaded after the transaction closes, so repositories expose
fetch-join queries (`findDetailedById`, `findDetailedByIds`, `findOpenSession` with
`JOIN FETCH`). Keeping it off makes N+1 problems visible at development time instead of
production.

**18. How do reports avoid loading everything into memory?**
`ReportService` uses SQL `GROUP BY` aggregations over approved `timesheet_entries` joined to
timesheets/employees — projections come back as rows, never entities. Month-crossing weeks
count only in-month days by filtering `work_date` within the month range.

**19. How is CSV export hardened against formula injection?**
`CsvUtils` prefixes any cell starting with `=`, `+`, `-`, `@`, or tab with `'`, and quotes
embedded separators — verified in `CsvUtilsTest` and end-to-end in `ReportingIT`.

**20. Why is there no public registration endpoint?**
Enterprise workforce data is provisioned, not self-signed-up. Accounts are created by admins
only (`POST /api/employees` requires ADMIN), which also prevents bot account spam and
uncontrolled access to company data.

**21. How do you deactivate employees without losing history?**
Soft delete: `active = false`. Foreign keys from attendance, timesheets, leave, and audit
remain valid; deactivated users simply can't authenticate. Hard deletion would orphan or
destroy legally relevant time records.

**22. How is the audit trail tamper-resistant?**
`audit_logs` is append-only — application code only ever inserts, inside the same transaction
as the business action, so an audit row exists iff the action committed. No update/delete
paths exist in the codebase.

**23. Why vendor Bootstrap and Chart.js instead of a CDN?**
No runtime dependency on third-party infrastructure: the app works fully offline/air-gapped,
assets can't be swapped under you (supply-chain), and page loads are deterministic.

**24. What would you do to scale this horizontally?**
Sessions are the main state: move to Spring Session (JDBC/Redis store). The rest is stateless
— the database carries concurrency correctness via locks and constraints, so adding nodes
doesn't change correctness. Read replicas could serve reporting queries.

**25. Which part would you refactor first with more time?**
The web controllers' repetitive try/catch → flash-message plumbing — a small interceptor or
advice could centralize web exception mapping like the REST side already does. Second:
notification hooks on approval events, which the audit module already anticipates.

---

## Suggested git commit messages (for future iterations)

```text
attendance: enforce single open session with partial unique index
timesheets: rebuild revision entries in place to avoid flush conflicts
security: rotate CSRF token at login; validate raw cookie tokens
leave: lock balance row during approval deduction
reporting: aggregate approved entries only; fix month-crossing weeks
chore: vendor bootstrap/chart.js to remove CDN dependency
test: add concurrency ITs for clock-in, approvals, and balances
docs: ER diagram and state machine with mermaid
```

## Resume description

> **WorkLedger — Enterprise Workforce & Timesheet Management System** (Java 21, Spring Boot 3,
> Spring Security 6, Spring Data JPA, PostgreSQL 14, Flyway, Thymeleaf): Designed and built a
> modular-monolith time-tracking platform with three role-based portals covering clock in/out
> with overtime and overnight-shift math, weekly timesheet submission/approval workflows,
> leave management with yearly balances, SQL-aggregated monthly reporting with CSV export, and
> an append-only audit trail. Enforced correctness at the database level with partial unique
> indexes, check constraints, and pessimistic locking — verified by 93 automated tests
> including multithreaded concurrency integration tests proving single-winner behavior for
> duplicate clock-ins, double approvals, and balance overdrafts. Secured with BCrypt auth,
> enforced CSRF, resource-level authorization, RFC 7807 error contracts, and a DTO-only REST
> API documented with OpenAPI/Swagger. Containerized with Docker, CI-verified on GitHub
> Actions.
