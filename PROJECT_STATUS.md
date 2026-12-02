# CRM System: Build Status Report

Date: 2 December 2026
Source document: `CRM System – Technical Blueprint.pdf` (43 pages, 20 modules, about 131 tables)
Scope you chose: **multi-tenant from day one**, **backend only** (no React frontend in this pass), **git commits**.

The startup and database verification milestone is complete. The module table and remaining work below reflect the continuation on 2 December 2026.

---

## 1. The short version

| Question | Answer |
|---|---|
| Can the app run today? | **Yes.** The backend started against PostgreSQL 16 and Redis 7. Admin login worked by email and phone. |
| Has anything been tested? | **Smoke checks passed.** The automated test suite remains pending. See section 6. |
| Backend modules code-complete | **14 of 20** (small gaps listed per module) |
| Backend modules partly done | **2 of 20** (System & Admin, Support & Compliance) |
| Backend modules not started | **4 of 20** (Reports & MIS, Teleconsultation, Chat & Calls, Assets/Announcements/Policies) |
| Frontend (React) | **Not built.** This was your choice ("Backend only"). |
| Deployment files (Docker, Nginx, coturn, CI, backups) | **Not built.** The folders exist but are empty. |

The backend has 373 Java files, 33 controllers, 26 Flyway migrations, and PDF templates for invoices, quotations and payslips.

"Code-complete" in this file means: written, wired to the database tables from the blueprint, and compiling. It does not mean tested.

---

## 2. Module by module (the 20 modules in the PDF)

Legend: DONE = code written and compiling, with only the small gaps noted. PARTIAL = some of it exists. NOT STARTED = only the database tables exist.

| # | Module | Status | What is built | What is missing |
|---|---|---|---|---|
| 1 | Auth & Access Control | **DONE** | Login by email or phone, logout, refresh token (rotating, stored in Redis, sent as HttpOnly cookie), forgot / reset / change password, roles and permissions (RBAC), data scope (own / team / branch / all), optional 2FA with an authenticator app plus backup codes, session and device list, force logout, login attempt history, lock after 5 wrong passwords for 15 minutes, rate limiting. Initial admin bootstrap is available for the configured default tenant (section 5). | Reset-link delivery by email: there is no mail sender, so the reset token is only returned in dev builds. |
| 2 | Organization | **DONE** | Branches, departments, designations, teams, team members, team leader, hierarchy endpoint | None found |
| 3 | Lead Management | **DONE, one gap** | Add, edit, soft delete and restore, Excel/CSV import with an error report, duplicate check on phone and email (error includes link to the existing lead), assign, reassign, bulk assign, round-robin auto-assign, status, source, tags, custom fields, notes, full activity timeline, filters, search, Excel export, kanban counts, call queue, stale leads | **Saved views** (named filter sets) are not built |
| 4 | Telecaller | **DONE** | Today's call list, manual call log, recording upload (mp3 / m4a / wav only, content checked, not just the file extension), recording playback with an audit entry, dispositions, follow-ups and callbacks, call scripts with a compliance note, campaigns (batch of leads given to a telecaller, no auto-dial). Follow-up reminders and missed follow-ups run every minute. | None recorded |
| 5 | Sales Executive | **DONE** | Customers and contacts, pipeline with stages and a kanban board endpoint, deals with value / probability / stage history, product catalog, quotations with items, tax, discount, revision and PDF, field visits with GPS check-in / check-out, meetings, targets with leaderboard. Target refresh and quotation expiry are scheduled daily. | None recorded |
| 6 | HR | **DONE** | Clock in / out with optional IP restriction, geofence and selfie, breaks, late mark, half day, overtime, shifts and shift assignment, leave types, balances, apply / approve / reject / withdraw, holiday calendar, employee profile and documents, salary structure, payroll run, payslip PDF. Attendance backfill is scheduled daily for the previous tenant-local date. | None recorded |
| 7 | Task Management | **DONE** | Tasks with priority and due date, status, comments, attachments, daily work report (DSR) with review, recurring tasks, reminders, workload view. Task reminders and recurring-task generation are scheduled. | None recorded |
| 8 | Communication | **DONE** | Message templates with `wa.me` link rendering (no API), manual message log, in-app notifications with WebSocket push, unread count, mark read | None found |
| 9 | Reports & Dashboard (MIS) | **NOT STARTED** | Only the two tables exist (`daily_mis_snapshots`, `saved_reports`). A few module-level counts exist inside other modules (inventory overview, delivery dashboard, refill dashboard, lead kanban counts, call totals) | Daily MIS page, nightly snapshot job, 5-minute Redis cache, saved reports (personal / role / team sharing, default report), the individual reports (lead conversion, telecaller performance, sales target, attendance, task completion, GST summary, sales register), role-wise dashboards, Excel and PDF export. Stock summary Excel export does exist |
| 10 | System & Admin | **PARTIAL** | Settings service, audit service (writes who changed what), local-disk file service with size, type and content checks, tenant resolution by header / subdomain / default | REST endpoints for settings, audit-log search, patient data-access trail, and file download are **not written**. Backup scripts (daily `pg_dump` + file copy, retention) are not written. Tenant admin API remains pending |
| 11 | Patient Profile | **DONE** | Patient record (created from a lead), multiple addresses, family members, chronic conditions and allergies (encrypted), consent record and consent withdrawal, orders per patient | A single "orders + prescriptions in one place" view is not built (they are separate endpoints). The patient data-access log has a service method but no endpoint |
| 12 | Prescription & Pharmacist Verification | **DONE** | Upload (photo / PDF), doctor details, medicine-wise items, verification queue (claim, approve, reject, ask for clarification), status history, validity date, Schedule H / H1 gate used by order creation. Prescription expiry is scheduled daily. | None recorded |
| 13 | Medicine Catalog & Inventory | **DONE** | Medicine master (brand, salt, strength, form, MRP, GST, HSN, schedule type), generic alternatives, batch-wise stock, **FEFO with row locking**, stock summary (total, value, low, out, near-expiry, expired), suppliers, purchase orders, GRN, manual adjustment with reason, batch recall, movement log, warehouses, Excel export. Expiry write-off, low-stock and near-expiry alerts are scheduled. | PDF export of stock summary. |
| 14 | Orders & Billing | **DONE, one gap** | Order creation (lead → patient → order), items, discount, coupon use, delivery charge, status flow with validation, reserve on confirm / deduct on dispatch / release on cancel, **GST invoice PDF** (CGST + SGST or IGST, batch and expiry, gap-free numbering per financial year), payments (cash, UPI, card, COD, bank; partial and due), refund, credit note, replacement | **Coupon management** (create / edit / list coupons) has no endpoints. Coupons can be used on an order but cannot be created through the API |
| 15 | Delivery & Logistics | **DONE** | Delivery agents, courier name and tracking number typed by hand, shipment status flow with history (when, who), failed reason and re-attempt (max 3), delivery proof (photo / signature), return pickup and warehouse inspection with restock, cold-chain flag, COD cash settlement | None found |
| 16 | Refill & Adherence | **DONE (packages)** | Refill schedules (7 / 15 / 30 / 45 / 60 / 90 day cycles), task for the telecaller 3 days before due (job method written), reminder log with outcomes, one-click repeat order through the normal order path (Rx gate still applies), adherence notes (encrypted), reminder campaigns, schedule moves to the next cycle automatically when an order is delivered. Reminder generation and missed-cycle handling are scheduled daily. | None recorded |
| 17 | Teleconsultation (optional) | **NOT STARTED** | Only the 3 tables exist | Doctor availability slots, appointment booking, one-time join link, consultation notes (encrypted), e-prescription link, doctor fee and payout tracking |
| 18 | Support & Compliance | **PARTIAL** | 5 entity classes written: support ticket, ticket comment, adverse event report, controlled drug register entry, drug licence. Consent withdrawal is in the Patient module. Flyway V25 protects the controlled drug register against updates, deletes, and truncation | Repositories, services, controllers, ticket SLA and breach alerts, Schedule H1 register auto-entry at dispatch, and licence expiry alerts |
| 19 | Internal Chat & Voice / Video | **NOT STARTED** | Six tables and the shared STOMP setup. JWT authentication and a tenant-scoped membership check are in place | Chat rooms, messages, typing, read receipts, presence, file and voice notes, edit / delete, search, context chat, retention and admin export. WebRTC signalling, ICE server endpoint with short-lived TURN credentials, call history, call endpoints |
| 20 | Assets, Announcements & Celebrations | **NOT STARTED** | Only the 8 tables exist, plus birthday / anniversary queries on the employee repository | Asset register and assign / return (one open assignment per asset), announcements with read tracking, versioned policies with acknowledgement, celebrations endpoints and the daily job |

---

## 3. Cross-cutting requirements from the PDF

| Requirement (PDF section) | Status |
|---|---|
| Multi-tenant, `tenant_id` on every table (section 14) | **Built.** Hibernate tenant filter, tenant resolved from header / subdomain / token. Views and native queries filter by tenant by hand. Not tested for leaks |
| Database design, 131 tables (section 5) | **Built.** 26 migrations applied on a fresh PostgreSQL 16 database. The schema includes the permission catalog, 11 default roles, and reference data |
| Security: JWT, refresh, blacklist, BCrypt 12, lockout, 2FA, RBAC, data scope, rate limit, CORS, security headers (7.1–7.3) | **Built** |
| Data security: AES-256-GCM on PAN, Aadhaar, bank, health data (7.4) | **Built** (encryption converter used on those columns) |
| File security: type whitelist, size limit, content check, private disk (7.5) | **Built** |
| Audit trail (7.6) | **Built** as a service; no endpoint to read it yet |
| Healthcare compliance: Rx gate enforced in backend, FEFO, expired batch blocked, consent, call recording notice (7.8) | **Built** for Rx gate, FEFO, expiry, consent. H1 register is **not** built yet |
| Chat and call security (7.9) | The WebSocket interceptor has a database-backed tenant and room membership check. The chat and call workflows and TURN credentials remain pending |
| Validation: Bean Validation plus database CHECK constraints (section 8) | **Built** |
| API under `/api/v1`, pagination, uniform error shape, OpenAPI docs (section 9) | **Built.** Swagger is configured; I have not opened it |
| Background jobs with `@Scheduled` (section 2) | **Wired** for follow-ups, tasks, sales targets, attendance, refills, stock, prescriptions, quotations, sessions and files. MIS, compliance and celebration jobs remain pending |
| Frontend in React (section 10) | **Not built** (your choice) |
| Unit, integration, E2E, security, performance tests (section 12) | **Not started.** `backend/src/test` is empty |
| Docker Compose, Nginx, Let's Encrypt, coturn, GitHub Actions, daily backup (section 12) | **Not started.** `infra/` and `.github/workflows/` are empty folders |
| Docs and README | **Not started.** `docs/` is empty |

---

## 4. The PDF's "must-pass" test scenarios

The table records implementation status. Selected smoke results are recorded in section 6.

| Scenario from the PDF | Rule in code? |
|---|---|
| 5 wrong passwords lock the account for 15 min | Smoke check confirmed five rejections and a subsequent 423 Locked |
| Old token after logout gives 401 | Built (blacklist in Redis) |
| Telecaller opening someone else's lead gives 403 | Built (data scope check) |
| Duplicate phone gives an error plus a link to the existing lead | Built |
| mp3 recording plays, .exe is rejected | Built |
| Two clock-ins in one day rejected | Built |
| Leave above balance rejected | Built |
| Rx-only medicine without an approved prescription blocks the order | Built |
| Two orders for the last stock: one succeeds, stock never negative | Built (row lock) |
| Expired batch is never allocated | Built |
| GST total (CGST + SGST) correct, invoice numbers with no gap | Built (database sequence with advisory lock) |
| Stock summary total equals sum of batches | Smoke check passed with two active and two expired batches |
| Daily MIS matches source tables, old snapshot never changes | Not built (module 9) |
| Saved report only visible if shared | Not built (module 9) |
| An asset cannot be assigned to two people at once | Table has the unique rule; the application code is not built |
| New policy version makes old acknowledgement pending | Not built |
| Birthday job does not notify twice in a day | De-duplication helper built; job not built or scheduled |
| Chat: message to online user under 1 s, no cross-room leak, no-token WebSocket rejected | Token and room-membership checks are implemented. End-to-end chat verification is pending |
| Call works across two networks via TURN, missed / rejected calls saved | Not built |
| k6 load test with 300 WebSocket connections, 200 users with p95 under 300 ms | Not started |
| OWASP ZAP scan, unauthorized API test per role | Not started |

---

## 5. Initial startup configuration

Set `CRM_BOOTSTRAP_ADMIN_EMAIL`, `CRM_BOOTSTRAP_ADMIN_PHONE`, and `CRM_BOOTSTRAP_ADMIN_PASSWORD` before the first sign-in. The runner creates the system administrator for the configured default tenant when that tenant has no administrator. It stores a BCrypt hash and marks the account for a password change. Subsequent startups preserve the existing administrator.

Jobs run for active and trial tenants. The cron time zone defaults to Asia/Kolkata and can be configured through `CRM_JOBS_ZONE`. Date-based jobs resolve the tenant's local date. `CRM_JOBS_ENABLED=false` disables the job scheduler.

---

## 6. Build and verification record

| Check | Result |
|---|---|
| Maven package on Java 21 | Passed, including the refill module, delivery event, and support entities |
| Flyway and Hibernate | All 26 migrations applied on a fresh PostgreSQL 16 database. An existing v24 database upgraded to v26. Hibernate schema validation passed on both |
| Spring Boot, PostgreSQL, and Redis | Started in isolated Docker containers. Actuator health returned `UP` |
| Admin bootstrap and authentication | Admin login succeeded by email and phone. Login returned an access token and the password-change flag. A restart with different bootstrap settings preserved the original admin and password |
| Login lockout | Five failed sign-ins returned 401. The following request returned 423 Locked |
| Stock summary and register protection | Mixed active and expired batches produced the expected totals. The controlled drug register accepted an insert and rejected update, delete, and truncate |
| Scheduled inventory operations | A due batch was written off. Low-stock and near-expiry alerts were each created once across repeated runs |
| Automated test suite | Pending |

---

## 7. What is left, in the order I recommend

1. **Complete.** Backend startup, initial admin bootstrap, chat membership bean and scheduling for implemented jobs.
2. **Complete.** Verified startup against PostgreSQL and Redis in Docker.
3. Finish Support & Compliance (tickets with SLA, adverse events, Schedule H1 entries on dispatch, licence alerts). The append-only register trigger is in place.
4. System & Admin endpoints (settings, audit log search, file download, backup info) and coupon management.
5. Reports & Daily MIS (module 9).
6. Assets, Announcements, Policies, Celebrations (module 20).
7. Chat and WebRTC (module 19), then Teleconsultation (module 17, optional).
8. Tests: unit tests for the business rules, then Testcontainers integration tests for the must-pass scenarios in section 4.
9. Docker Compose, Nginx, coturn, backup script, GitHub Actions, README and docs.
10. Final full compile, startup check, and an honest report.

Support & Compliance is the next implementation milestone. Reports, assets, chat, optional teleconsultation, the automated test suite and deployment work follow.

The React frontend from sections 10 and 11 of the PDF is a separate piece of work. The PDF itself plans roughly 2 frontend developers for it.
