# Team Jayadeepika — Backend

Java 21 / Spring Boot 3.5 / Maven foundation. This is phase one, not a live admin platform yet.

## Run and test

Prerequisites: JDK 21 and Maven 3.9+.

```bash
mvn test
mvn spring-boot:run
```

The service uses port 8080 by default (override with the PORT environment variable).

| Endpoint | Purpose |
| --- | --- |
| GET /api/v1/status | Basic JSON API status |
| GET /actuator/health | Application health |

## Project structure

- `src/main/java/com/teamjayadeepika/profile`: application entry point
- `api`: REST API controllers
- `src/main/resources`: configuration
- `src/test/java`: integration tests

## Planned next phase

- Secure admin authentication and role-based authorization with Spring Security.
- Persistent data using PostgreSQL and database migrations.
- Meeting scheduling and public meeting listings.
- Admin-managed PDF uploads, validation, storage and controlled download access.
- Admin dashboard in the separate React frontend.

No database, admin account, default password, file storage, or scheduling flow is configured yet. The current API exposes only health/status and does not collect personal data. When admin features are implemented, configure secrets through the hosting environment, restrict CORS to trusted origins and require authorization on all admin operations.

Frontend repository: https://github.com/socialmedjayadeepika-cpu/profile-frontend
