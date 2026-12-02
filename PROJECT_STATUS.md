# CRM backend status

Date: 2 December 2026

Source: `CRM System – Technical Blueprint.pdf`. Scope: multi-tenant Spring Boot backend.

## 1. Current state

All 20 blueprint modules have backend implementations. The blueprint audit identified additional workflows and access checks. Frontend implementation is gated on closing the required backend gaps.

## 2. Module status

| # | Module | Status | Backend workflows | Remaining work |
|---|---|---|---|---|
| 1 | Auth & Access Control | Implemented | Initial administrator setup, login, JWT and refresh sessions, RBAC, lockout, 2FA, password reset, and configurable SMTP reset email | Live email provider verification |
| 2 | Organization | Implemented | Branches, departments, designations, teams, team members, team leader, hierarchy endpoint | Broader regression coverage |
| 3 | Lead Management | Partial | Lead management, imports, assignment, history, conversion, personal saved views and scope-aware duplicate detection | Duplicate review list and merge / keep-both workflow for LD-13 and LD-14 |
| 4 | Telecaller | Implemented | Today's call list, manual call logging, consent-checked upload, audited playback, and transparent archival of recordings after 90 days by default. Campaigns assign batches of leads to telecallers who call using their phones. Follow-up reminders and missed follow-ups run every minute. | Verify recording access for tenant-configured QA roles |
| 5 | Sales Executive | Implemented | Customers and contacts, pipeline with stages and a kanban board endpoint, deals with value / probability / stage history, product catalog, quotations with items, tax, discount, revision and PDF, field visits with GPS check-in / check-out, meetings, targets with leaderboard. Target refresh and quotation expiry are scheduled daily. | Broader regression coverage |
| 6 | HR | Implemented | Clock in / out with optional IP restriction, geofence and selfie, breaks, late mark, half day, overtime, shifts and shift assignment, leave types, balances, apply / approve / reject / withdraw, holiday calendar, employee profile and documents, salary structure, payroll run, payslip PDF. Attendance backfill is scheduled daily for the previous tenant-local date. | Broader regression coverage |
| 7 | Task Management | Implemented | Tasks with priority and due date, status, comments, attachments, daily work report (DSR) with review, recurring tasks, reminders, workload view. Task reminders and recurring-task generation are scheduled. | Broader regression coverage |
| 8 | Communication | Implemented | Message templates with `wa.me` link rendering (no API), manual message log, in-app notifications with WebSocket push, unread count, mark read | Broader regression coverage |
| 9 | Reports & Dashboard (MIS) | Implemented | Daily MIS with five-minute Redis cache, immutable snapshots, seven operational reports, role dashboards and Excel/PDF exports. Saved reports support private, role, and team access and owner defaults | Performance and full matrix of role and filter checks |
| 10 | System & Admin | Implemented | Tenant settings, audit search, patient access log, administrative file download, Docker setup, and encrypted PostgreSQL and file backups with a 30-day default retention | Schedule backups and verify the restore procedure with the production operator |
| 11 | Patient Profile | Partial | Patient creation, addresses, family, protected health data, consent and a combined order/prescription history | Complete patient ownership checks and sensitive-read audit coverage across clinical APIs |
| 12 | Prescription & Pharmacist Verification | Partial | Encrypted photo/PDF storage with legacy backfill, audited reviewer downloads, e-prescriptions issued by the linked verified doctor, pharmacist queue, status history and validity, Schedule H / H1 order gate and daily expiry | Complete record-level access checks and sensitive-read auditing for the clinical APIs |
| 13 | Medicine Catalog & Inventory | Implemented | Medicine catalog, purchases, stock, FEFO, stock movements, alerts and stock summary in Excel and PDF | Full concurrency and stock rule test coverage |
| 14 | Orders & Billing | Implemented | Order workflow, stock reservation, invoices, payments, refunds, credit notes and coupon management with redemption rules | Full billing and concurrent redemption test coverage |
| 15 | Delivery & Logistics | Implemented | Delivery agents, courier name and tracking number typed by hand, shipment status flow with history (when, who), failed reason and re-attempt (max 3), delivery proof (photo / signature), return pickup and warehouse inspection with restock, cold-chain flag, COD cash settlement | Broader regression coverage |
| 16 | Refill & Adherence | Implemented | Refill schedules (7 / 15 / 30 / 45 / 60 / 90 day cycles), task for the telecaller 3 days before due (job method written), reminder log with outcomes, one-click repeat order through the normal order path (Rx gate still applies), adherence notes (encrypted), reminder campaigns, schedule moves to the next cycle automatically when an order is delivered. Reminder generation and missed-cycle handling are scheduled daily. | Broader regression coverage |
| 17 | Teleconsultation (optional) | Implemented | Doctor availability, booking, single-use patient join links, isolated guest and doctor signaling, encrypted notes, e-prescription links and payout tracking | Live patient-to-doctor media and relay test |
| 18 | Support & Compliance | Partial | Tickets, assignment, escalation, comments, SLA alerts, adverse event review, licences and expiry alerts. Schedule H1 entries are written during dispatch and are append-only. | Data-deletion request and breach-response process from page 24, business acceptance |
| 19 | Internal Chat & Voice / Video | Implemented | Direct, group, team and context chat, attachments, replies, typing, presence, editing, read receipts, search, retention and admin export. Authenticated WebSockets close when the access token expires. WebRTC signaling, ICE credentials and persisted call states | Live browser media, two-network TURN and load tests. Optional call recording remains pending |
| 20 | Assets, Announcements & Celebrations | Implemented | Asset register and employee holdings, assignment, return, acknowledgement, targeted announcements and named read receipts, versioned policies and pending acknowledgements, monthly celebrations and an HR toggle for automatic announcements | Full role matrix and business acceptance |

## 3. Operational setup

Docker Compose defines PostgreSQL, Redis, the backend and optional Nginx and coturn profiles. The repository includes a Java 21 Dockerfile, a daily backup script and a GitHub Actions verification workflow.

To start locally, configure the documented environment variables and run `docker compose up --build -d`. See [README.md](README.md) for the first administrator, SMTP, TURN and backup settings.

## 4. Verification

- Earlier startup checks verified PostgreSQL and Redis health, admin sign-in, password-change enforcement and account lockout. Flyway upgraded a v24 database to v26.
- Docker smoke checks exercised support ticket creation, comments, assignment, SLA breaches, adverse event review, licence expiry and register export.
- Docker smoke checks verified system settings, audit search, coupon creation, current MIS, frozen snapshots, Excel/PDF, seven operational reports, dashboards and saved report defaults.
- Docker smoke checks verified asset double-assignment protection, return and acknowledgement, announcement reads, new policy version acknowledgement and celebration notification deduplication.
- Maven integration checks verified STOMP authentication, message delivery, room isolation, message idempotency, saved report visibility, asset double-assignment protection, Schedule H1 dispatch and internal call decline.
- The release build passed all nine Maven tests against PostgreSQL and Redis. These included consultation booking, overlapping appointment rejection, a single-use patient link, guest signaling, encrypted notes and doctor-only note access. Flyway applied all 31 migrations in a fresh test database.
- The packaged backend started from a clean Docker Compose build, and Actuator reported PostgreSQL and Redis healthy. Compose configuration validation also passed with the optional Nginx and coturn profiles enabled.
- The packaged backend upgraded an existing v26 database to v31 and preserved its administrator. The backup script passed Bash syntax validation.
- An isolated restore test decrypted and restored both a synthetic PostgreSQL database and the uploaded-file archive. Expired encrypted backups were pruned and an older plaintext fixture was preserved.
- The current build passed 14 Maven tests against PostgreSQL and Redis on a fresh database with Flyway migrations through V33. Integration tests verified recording archival and unchanged playback, duplicate lead response scoping, WebSocket expiry, prescription upload encryption and legacy backfill, authorized downloads, rejection of tampered ciphertext, doctor-only e-prescription issuance, and the HR announcement switch with duplicate prevention.

## 5. Remaining work

- Implement the lead duplicate review list and merge / keep-both actions. The current unique primary-phone constraint needs to be reconciled with keep-both, and a merge must preserve linked activity and order history.
- Apply patient ownership checks and sensitive-access auditing consistently to prescription listings and history, patient health subresources, and patient order history.
- Define the organisation's deletion-request and breach-response process, including ownership, approvals and the handling of records subject to retention.
- Public HTTPS deployment and real SMTP delivery with the organisation's credentials.
- Browser-to-browser media on two networks using a configured TURN server, plus optional call recording if required.
- Full blueprint test coverage, role-by-role access verification, security scan, load targets and user acceptance.
- React frontend has not started. The blueprint's UI sequence begins with the design system, reusable components, role-aware shell and screen index.
