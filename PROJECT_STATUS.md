# CRM project status

Date: 2 December 2026

Source: `CRM System – Technical Blueprint.pdf`. Scope: multi-tenant Spring Boot backend.

## 1. Current state

All 20 blueprint modules have backend implementations. The React frontend and remaining backend work are now progressing together. The current checkout is a working partial implementation of the blueprint.

## 2. Module status

| # | Module | Status | Backend workflows | Remaining work |
|---|---|---|---|---|
| 1 | Auth & Access Control | Implemented | Initial administrator setup, login, JWT and refresh sessions, RBAC, lockout, 2FA, password reset, configurable SMTP reset email and bulk activation or deactivation with per-user results | Live email provider verification |
| 2 | Organization | Implemented | Branches, departments, designations, teams, team members, team leader, hierarchy endpoint | Broader regression coverage |
| 3 | Lead Management | Implemented | Lead management, scope-aware duplicate review, merge and keep-both, import validation preview and error workbook, configurable CSV/XLSX export, assignment, history, conversion and saved views | Dedicated management screens and full acceptance coverage |
| 4 | Telecaller | Implemented | Today's call list, manual call logging, consent-checked upload, audited playback, transparent 90-day recording archival, script revision history, campaigns, callbacks and follow-up jobs | Verify recording access for tenant-configured QA roles and finish the full script editing UX |
| 5 | Sales Executive | Implemented | Customers and contacts, pipeline with stages and a kanban board endpoint, deals with value / probability / stage history, product catalog, quotations with items, tax, discount, revision and PDF, field visits with GPS check-in / check-out, meetings, targets with leaderboard. Target refresh and quotation expiry are scheduled daily. | Broader regression coverage |
| 6 | HR | Implemented | Attendance, breaks, late mark, half day, overtime, shifts, leave balances and bulk decisions, policy and holidays, scoped employee document downloads, salary structure, payroll and payslip PDF | Broader regression coverage and dedicated HR screens |
| 7 | Task Management | Implemented | Tasks, comments, scoped attachment downloads and activity history, daily work report, recurrence, reminders and workload view | Broader regression coverage and dedicated task screens |
| 8 | Communication | Implemented | Message templates with `wa.me` link rendering (no API), manual message log, in-app notifications with WebSocket push, unread count, mark read | Broader regression coverage |
| 9 | Reports & Dashboard (MIS) | Implemented | Daily MIS with five-minute Redis cache, immutable snapshots, seven operational reports, role dashboards and Excel/PDF exports. Saved reports support private, role, and team access and owner defaults | Performance and full matrix of role and filter checks |
| 10 | System & Admin | Implemented | Tenant settings, audit search, patient access log, administrative file download, Docker setup, and encrypted PostgreSQL and file backups with a 30-day default retention | Schedule backups and verify the restore procedure with the production operator |
| 11 | Patient Profile | Partial | Patient creation, addresses, family, protected health data, consent and combined order/prescription history. Patient subresources and order history enforce record access. A verified doctor's confirmed, active or completed consultation grants access to that patient. | Complete the clinical access matrix and patient detail UI |
| 12 | Prescription & Pharmacist Verification | Partial | Encrypted photo/PDF storage, single-use patient upload links, audited reviewer downloads, doctor-only e-prescriptions, scoped listings and history, pharmacist queue, Schedule H / H1 order gate and daily expiry | Complete staff prescription entry UI and run the full acceptance matrix |
| 13 | Medicine Catalog & Inventory | Implemented | Medicine catalog, purchases, stock, FEFO, stock movements, alerts and stock summary in Excel and PDF | Full concurrency and stock rule test coverage |
| 14 | Orders & Billing | Partial | Order workflow, stock reservation, invoices, payments, refunds, credit notes and coupon management. New refunds restock the quantities recorded against that refund. Legacy refunds with no item quantities leave stock for manual reconciliation. | Linked replacement-order workflow and full billing and concurrency acceptance |
| 15 | Delivery & Logistics | Implemented | Delivery agents, courier name and tracking number typed by hand, shipment status flow with history (when, who), failed reason and re-attempt (max 3), delivery proof (photo / signature), return pickup and warehouse inspection with restock, cold-chain flag, COD cash settlement | Broader regression coverage |
| 16 | Refill & Adherence | Implemented | Refill schedules (7 / 15 / 30 / 45 / 60 / 90 day cycles), task for the telecaller 3 days before due (job method written), reminder log with outcomes, one-click repeat order through the normal order path (Rx gate still applies), adherence notes (encrypted), reminder campaigns, schedule moves to the next cycle automatically when an order is delivered. Reminder generation and missed-cycle handling are scheduled daily. | Broader regression coverage |
| 17 | Teleconsultation (optional) | Implemented | Doctor availability, booking, single-use patient join links, isolated guest and doctor signaling, encrypted notes, e-prescription links and payout tracking | Live patient-to-doctor media and relay test |
| 18 | Support & Compliance | Partial | Tickets, assignment, escalation, comments, SLA alerts, adverse event review, licences and expiry alerts. Schedule H1 entries are written during dispatch and are append-only. | Data-deletion request and breach-response process from page 24, business acceptance |
| 19 | Internal Chat & Voice / Video | Partial | Direct, group, team and context chat, attachments, replies, typing, presence, editing, read receipts, search, retention and admin export. Admin-only deletion and context-read auditing. WebRTC signaling, ICE credentials and persisted call states | Complete chat screen actions, browser media across two networks with TURN, Redis fan-out and load tests. Optional call recording remains pending |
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
- The latest backend build passed all 14 tests on a fresh database through V34. The suite also checked scoped clinical access and two sequential partial refunds that each restocked only their own returned quantity.
- A browser smoke test against a local backend with synthetic data verified forced password change, sign-in, live dashboard data, dark mode, lead creation, manual call logging, and mobile navigation.
- A two-session browser smoke test verified direct messages, incoming video calls, two-way media with simulated devices, mute and hang-up on one machine.
- The latest backend build passed 20 tests against PostgreSQL and Redis through V37. The new coverage includes lead dry-run, import, export and duplicate resolution with preserved notes, versioned call scripts, bulk user results, scoped task attachments and activity, and single-use patient upload with encrypted storage.

## 5. Remaining work

- Complete the remaining dedicated screens, including lead and sales boards, script editing, staff prescription entry, linked replacement orders and the full dashboard variants. Use the React screen index to track available, partial and pending screens.
- Verify all clinical read, write, and audit paths for the full role matrix.
- Define the organisation's deletion-request and breach-response process, including ownership, approvals and the handling of records subject to retention.
- Public HTTPS deployment and real SMTP delivery with the organisation's credentials.
- Browser-to-browser media on two networks using a configured TURN server, plus optional call recording if required.
- Full blueprint test coverage, role-by-role access verification, security scan, load targets and user acceptance.
- The React workspace includes sign-in, role-aware navigation, overview, lists and detail drawers across modules, daily MIS, staff chat and calling, and connected lead, telecaller, campaign, attendance, prescription review and order entry workflows. The screen index records coverage of the 136 screen IDs supplied in the PDF. Dedicated module workflows, detailed dashboard variants, and visual and end-to-end acceptance remain incomplete.
- The supplied PDF ends after UI Prompt 7. It refers to Prompts 8–18 and a final audit, but does not provide those pages.
