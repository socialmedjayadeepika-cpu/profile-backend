-- The first phase stores only account identity, pending invitations and sessions.
CREATE TABLE app_users (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE CHECK (email = lower(email)),
    display_name VARCHAR(120) NOT NULL,
    role VARCHAR(10) NOT NULL CHECK (role IN ('ADMIN', 'CLIENT')),
    password_hash VARCHAR(100),
    invite_hash CHAR(64) UNIQUE,
    invite_expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    activated_at TIMESTAMPTZ,
    CONSTRAINT account_state CHECK (
        (password_hash IS NOT NULL AND activated_at IS NOT NULL AND invite_hash IS NULL AND invite_expires_at IS NULL)
        OR (role = 'CLIENT' AND password_hash IS NULL AND activated_at IS NULL AND invite_hash IS NOT NULL AND invite_expires_at IS NOT NULL)
    )
);
-- One owner-admin during phase 1. Add managed staff roles in a later migration.
CREATE UNIQUE INDEX one_owner_admin ON app_users (role) WHERE role = 'ADMIN';
CREATE INDEX clients_by_creation ON app_users (created_at DESC, id) WHERE role = 'CLIENT';

-- Shared Spring Session JDBC storage (PostgreSQL).
CREATE TABLE SPRING_SESSION (
    PRIMARY_ID CHAR(36) NOT NULL PRIMARY KEY,
    SESSION_ID CHAR(36) NOT NULL,
    CREATION_TIME BIGINT NOT NULL,
    LAST_ACCESS_TIME BIGINT NOT NULL,
    MAX_INACTIVE_INTERVAL INT NOT NULL,
    EXPIRY_TIME BIGINT NOT NULL,
    PRINCIPAL_NAME VARCHAR(254)
);
CREATE UNIQUE INDEX SPRING_SESSION_IX1 ON SPRING_SESSION (SESSION_ID);
CREATE INDEX SPRING_SESSION_IX2 ON SPRING_SESSION (EXPIRY_TIME);
CREATE INDEX SPRING_SESSION_IX3 ON SPRING_SESSION (PRINCIPAL_NAME);
CREATE TABLE SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36) NOT NULL REFERENCES SPRING_SESSION(PRIMARY_ID) ON DELETE CASCADE,
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES BYTEA NOT NULL,
    PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME)
);

-- Shared, bounded-window authentication throttles. Keys are hashed.
CREATE TABLE auth_throttle (
    scope_key CHAR(64) PRIMARY KEY,
    attempts INTEGER NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX auth_throttle_expiry ON auth_throttle(expires_at);
