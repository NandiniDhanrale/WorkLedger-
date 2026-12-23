# WorkLedger — REST API Reference

Base URL: `http://localhost:8080` · All endpoints live under `/api/**`.
Live, machine-readable spec: [`openapi.json`](openapi.json) (exported from the running
application) and Swagger UI at `/swagger-ui.html` when the app is running.

## Conventions

- **Authentication:** session cookie (`JSESSIONID`) obtained through form login — see
  [Authentication & CSRF](#authentication--csrf) below.
- **CSRF:** every mutating request must send the `X-XSRF-TOKEN` header matching the
  `XSRF-TOKEN` cookie.
- **Bodies:** JSON only. **Errors:** RFC 7807 `application/problem+json` from a single
  `@RestControllerAdvice`, e.g.:

  ```json
  {
    "type": "about:blank",
    "title": "Conflict",
    "status": 409,
    "detail": "An attendance session is already open.",
    "instance": "/api/attendance/clock-in"
  }
  ```

- **DTO-only:** responses never expose JPA entities. Sensitive fields (password hashes,
  internal notes) are never serialized.
- **Pagination:** `page` (0-based) and `size` query parameters; responses follow Spring's
  `Page` shape (`content`, `totalElements`, `totalPages`, `number`).

## Authentication & CSRF

```text
GET  /login                        → seeds XSRF-TOKEN cookie (and renders the login page)
POST /login  (form: username, password, _csrf)
                                   → 302 redirect by role; rotates session AND CSRF token
GET  /dashboard (or any page)      → re-seeds the fresh XSRF-TOKEN cookie after rotation
```

API clients therefore follow this exact sequence: GET `/login`, POST `/login` with the token,
GET any page, then call APIs with the newest `XSRF-TOKEN` value in the `X-XSRF-TOKEN` header.
The Postman collection automates this with pre-request scripts.

Unauthenticated API calls return **401 `application/problem+json`** (not a redirect);
authorization failures return **403**.

## Endpoint summary

### Employees

| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/api/employees/me` | authenticated | Own profile |
| GET | `/api/employees` | ADMIN | Search/filter employees — `search`, `departmentId`, `role`, `sort`, paging |
| POST | `/api/employees` | ADMIN | Create employee (`EmployeeCreateRequest`) |
| GET | `/api/employees/{id}` | ADMIN | Employee detail |
| PATCH | `/api/employees/{id}` | ADMIN | Update employee (`EmployeeUpdateRequest`; supports deactivation) |

There is no public registration. Employee creation is admin-only, and deactivation is a soft
delete: employees with history are never hard-deleted.

### Attendance

| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/api/attendance/clock-in` | EMPLOYEE+ | Open a session (409 if one is already open) |
| POST | `/api/attendance/clock-out` | EMPLOYEE+ | Close the open session; body `{ "breakMinutes": 30 }` optional |
| GET | `/api/attendance/me/active` | EMPLOYEE+ | Current open session, if any |
| GET | `/api/attendance/me` | EMPLOYEE+ | Own history, paged |
| GET | `/api/attendance/team?date=YYYY-MM-DD` | MANAGER | Direct reports' attendance for a day |

Worked time = `clock_out − clock_in − unpaid_break`; overtime accrues beyond the work policy's
`overtime_threshold_minutes`, allocated chronologically when a week spans a month boundary.

### Timesheets

| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/api/timesheets` | EMPLOYEE+ | Generate draft for a week — `{ "weekStartDate": "2026-12-14" }` (must be a Monday) |
| GET | `/api/timesheets/me` | EMPLOYEE+ | Own timesheets |
| GET | `/api/timesheets/{id}` | owner or assigned manager | Timesheet with daily entries |
| POST | `/api/timesheets/{id}/submit` | owner | DRAFT → SUBMITTED |
| POST | `/api/timesheets/{id}/revise` | owner | REJECTED → DRAFT; entries rebuilt from current attendance |
| GET | `/api/timesheets/pending` | MANAGER | Team's SUBMITTED queue |
| POST | `/api/timesheets/{id}/approve` | assigned manager | SUBMITTED → APPROVED |
| POST | `/api/timesheets/{id}/reject` | assigned manager | SUBMITTED → REJECTED; body `{ "reason": "…" }` required |

State machine: `DRAFT → SUBMITTED → APPROVED | REJECTED`, `REJECTED → DRAFT`. Any other
transition returns **409**. Self-review is always forbidden, even for admins.

### Leave

| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/api/leaves` | EMPLOYEE+ | Request leave — `{ "leaveType": "ANNUAL\|SICK\|UNPAID", "startDate", "endDate", "reason" }` |
| GET | `/api/leaves/me` | EMPLOYEE+ | Own requests |
| GET | `/api/leaves/balance` | EMPLOYEE+ | Own balances for the current year |
| POST | `/api/leaves/{id}/cancel` | owner | Cancel a PENDING request |
| GET | `/api/leaves/pending` | MANAGER | Team's pending queue |
| POST | `/api/leaves/{id}/approve` | assigned manager | Approves and deducts balance (never for UNPAID) |
| POST | `/api/leaves/{id}/reject` | assigned manager | Body `{ "reason": "…" }` required |

Rules: only Monday–Friday count as leave days; weekend-only requests are rejected; overlapping
approved/pending ranges conflict; balance is deducted **at approval time** under a pessimistic
lock, and insufficient balance rejects the approval — usage can never exceed entitlement
(also enforced by `chk_used_within_total`).

### Reports & audit (ADMIN)

| Method | Path | Description |
|---|---|---|
| GET | `/api/reports/monthly?year=2026&month=12[&departmentId][&employeeId]` | Per-employee totals from **approved timesheet entries** in the month |
| GET | `/api/reports/department?year=2026&month=12` | Per-department rollup |
| GET | `/api/reports/monthly/export?year=2026&month=12[…]` | CSV download — formula-injection-safe (cells starting with `= + - @` or tab are prefixed with `'`) |
| GET | `/api/audit-logs?entityType&actorId&page&size` | Audit trail search |

Reports aggregate in SQL (`GROUP BY`) and never load records into memory; weeks crossing a
month boundary contribute only their in-month days.

## Status codes

| Code | When |
|---|---|
| 200 | Success |
| 400 | Validation failure, malformed/missing body, bad enum or date |
| 401 | Not authenticated (API) |
| 403 | Authenticated but not authorized (wrong role, not your resource, self-review) |
| 404 | Resource not found / not visible |
| 409 | State-machine or uniqueness conflict (duplicate week, double approval, open session exists) |
