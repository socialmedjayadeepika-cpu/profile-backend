# Expert to Coach — architecture decision and delivery roadmap

## Repository review

- Frontend: existing Create React App app in teamjayadeepika/, deployed via Vercel. Public responsive landing page, TJ logo, original Calendly inline embed and Zoom event intentionally untouched.
- Backend: Java 21 Spring Boot starter, health/status endpoints only, no persistent business records. Existing Spring Boot 3.5 line is no longer OSS supported; phase 1 moves to the supported 4.0 line.
- Railway and PostgreSQL still require provisioning. No deployment is initiated by these PRs.

## Decisions

Keep a modular monolith: React public site plus private portal, one REST API and one PostgreSQL database. Use JDBC/Flyway to make constraints and migrations explicit. Do not add microservices, Redis, JWT/browser token storage, or a second calendar. Backend enforces role authorization; frontend routing is not security. Sessions are stored in PostgreSQL so replicas can share sessions. All protected requests use TLS, exact CORS, HttpOnly cookie and CSRF. The custom API hostname must be same-site with the frontend. Production secrets belong in Railway. Payments and personal data are private by default.

Phase 1 tables: app_users (single owner ADMIN; invite-only CLIENT, unique normalized email, bcrypt hash, expiration and token digest), spring_session + attributes, auth_throttle. No plaintext credentials or token stored; fixed-window limiter provides coarse abuse protection, not a perimeter WAF. Use UUIDs and UTC timestamps. Add ownership/relationship constraints as later migrations; clients must never read other clients' records.

## Delivery stages (small PRs; no deployment before owner merge)

| Phase | Scope | Acceptance gate |
| --- | --- | --- |
| 1 — Foundation | Secure role login, PostgreSQL, admin dashboard, invite and activation, client account view | Auth tests, deny client admin access, CSRF/logout, no default secrets, verify production cookie/HTTPS, establish recovery/MFA and edge rate limiting before real onboarding |
| 2 — Discovery and CRM | Calendly webhook + API reconciliation; booking/application answers; sales pipeline, notes, follow-ups, owner-controlled lead stages | Verify webhook signatures and timestamp; replay/idempotency, cancelled/rescheduled mapping, dedupe by provider event ID, no changes to public Calendly/Zoom integration |
| 3 — Enrolment and payments | Convert lead to client enrolment, structured onboarding questionnaire, payment ledger and downloadable receipts | Admin-only conversion; secure client-owned records, amount in integer paise and INR, receipt numbers and adjustments immutable/audited, payment provider reconciliation if added; never store card data |
| 4 — Cohort and resources | Cohorts, enrolled members, 16-week schedule, approved resources/recording links and private PDF/object storage | Enrolment gates, short-lived authorized file links, safe upload validation, separate public/private resources, permissions tests |
| 5 — Learning and progress | Weekly assignments, submissions, individual feedback, milestones and client progress | Per-enrolment ownership, week constraints 1–16, feedback history, transparent progress derived from submissions |
| 6 — Operational hardening | Owner recovery/MFA, staff permissions, audit trails, retention/export, backup restoration, monitoring and load testing | Review and test before broad client access; alert on auth abuse; validate data retention and least privilege |

Some phase 6 controls (MFA, recovery and perimeter rate limiting) are launch gates, not optional. Add them before accepting real production client data.

## Future entities (not yet created)

lead, booking, lead_activity, enrolment, onboarding_response, payment, receipt, cohort, cohort_membership, training_resource, assignment, submission, feedback, progress_event, audit_event. Retain provider IDs for external events and use unique constraints for idempotency. Keep permissions based on authenticated user plus enrolment. Keep payment tracking separate from payment processing; do not represent recorded amounts as confirmed without reconciliation. Zoom remains managed by Calendly for discovery calls; never publish private training/recording links publicly.

## Operational decisions required before later phases

Confirm CRM stages and application fields, admin/staff access, payment workflow and receipt business details, cohort naming/time zones, approved storage provider, and Calendly API/webhook entitlement. Configure secrets outside source control. Verify backups and restoration, MFA/recovery, and CORS/CSRF/session behavior against the actual production origins. No fake records, fake metrics, automated outbound invites or receipt messages are sent.
