# Team Jayadeepika — Consultancy backend

The public marketing site and existing Calendly–Zoom booking flow remain in the separate React repository. This phase adds the secure private portal foundation only. See [architecture and roadmap](docs/architecture.md) before merging or deploying.

## Phase 1

- Java 21, Spring Boot 4.0, PostgreSQL, JDBC and Flyway migrations.
- Spring Security, BCrypt (cost 12), shared PostgreSQL-backed sessions, CSRF, origin allowlist and database-backed authentication throttles.
- Owner-admin and invitation-only client identities; one owner account, no public registration or default production password.
- Admin overview, paginated client directory, single-use client activation links (24 hours).
- Client profile endpoint and logout. No booking sync, payments, cohorts or training data yet.

## Deployment (Railway — only after review and merge)

Create a PostgreSQL service and backend service from this repo's main branch. Use the Dockerfile and set health check to /actuator/health. Set environment variables via Railway, **never commit secrets**.

| Variable | Setting |
| --- | --- |
| JDBC_DATABASE_URL | jdbc:postgresql://<private PostgreSQL host>:<port>/<database> |
| DB_USERNAME | PostgreSQL user |
| DB_PASSWORD | PostgreSQL password |
| APP_ALLOWED_ORIGINS | https://teamjayadeepika.com,https://www.teamjayadeepika.com (exact trusted HTTPS origins) |
| APP_SECURE_COOKIE | true (default, never disable in production) |
| BOOTSTRAP_ADMIN_EMAIL | Your owner email on first launch |
| BOOTSTRAP_ADMIN_PASSWORD | Unique password, at least 14 characters, at most 72 UTF-8 bytes |
| BOOTSTRAP_ADMIN_NAME | Owner display name (optional) |

Use Railway private networking/reference variables, for example the Postgres service's PGHOST, PGPORT, PGDATABASE, PGUSER and PGPASSWORD. The JDBC URL must start with jdbc:postgresql:// (not postgres://). Use restricted DB access and backups. Flyway creates schema at startup; session tables are also migrated. No production database credentials are included.

Configure the backend's HTTPS custom domain **api.teamjayadeepika.com** and point the frontend's REACT_APP_API_BASE_URL to https://api.teamjayadeepika.com. The cookie is host-only, Secure, HttpOnly and SameSite=Lax; a same-site domain avoids cross-site cookie blocking. Do not use the Railway default hostname as the production browser API. Keep Vercel preview builds disabled. No deployment configuration was changed by this PR.

After first successful login, remove BOOTSTRAP_ADMIN_PASSWORD and BOOTSTRAP_ADMIN_EMAIL from service variables. Bootstrap never overwrites an existing owner. Account recovery, MFA, password change, staff roles, and session revocation for disabled accounts are not yet implemented. Before admitting paying clients, complete a recovery/MFA/security review, configure ingress rate limiting and monitoring, and enable DB backups. No customer payments or sensitive onboarding details in phase 1.

## API contract

All unsafe requests (including login, activation, logout) require a fresh CSRF token from GET /api/v1/auth/csrf, sent in the returned header name. Use credentials: include and avoid caching API responses. Login uses application/x-www-form-urlencoded with username (email) and password. Successful login/logout/activation return 204. Fetch CSRF again after login/logout because Spring Security rotates or clears the token.

| Endpoint | Access |
| --- | --- |
| GET /api/v1/status, /actuator/health | Public |
| GET /api/v1/auth/csrf | Public |
| POST /api/v1/auth/login | Public, CSRF + throttling |
| POST /api/v1/auth/activate | Public, one-time token + password, CSRF + throttling |
| GET /api/v1/auth/me | Signed in |
| POST /api/v1/auth/logout | Signed in, CSRF |
| GET /api/v1/admin/overview | ADMIN |
| GET /api/v1/admin/clients?page=0 | ADMIN (25 records per page) |
| POST /api/v1/admin/clients | ADMIN, creates pending account + returns activation token once |
| POST /api/v1/admin/clients/{id}/invite | ADMIN, replaces pending invitation |
| GET /api/v1/client/profile | CLIENT, identity from authenticated session |

Invitation tokens are random, stored as digests, expire in 24 hours and may only be redeemed once. Send the invitation privately to the intended recipient; no email delivery service is wired. Reissue a pending invite if it is lost or expired; previous link stops working. A pending account isn't a paying/enrolled client yet. Never store or log plaintext passwords, invitation links, or cookies.

## Local development and tests

Use JDK 21 and Maven 3.9+, PostgreSQL 16+. Set JDBC_DATABASE_URL, DB_USERNAME, DB_PASSWORD and APP_ALLOWED_ORIGINS=http://localhost:3000; APP_SECURE_COOKIE=false is only for local HTTP. Run mvn spring-boot:run.

Integration tests intentionally require an isolated test PostgreSQL instance: TEST_JDBC_DATABASE_URL, TEST_DB_USERNAME, TEST_DB_PASSWORD. Run mvn verify. The PR-only GitHub Actions workflow creates a disposable PostgreSQL 17 service and runs tests; it does not deploy. Do not use a production DB for tests.
