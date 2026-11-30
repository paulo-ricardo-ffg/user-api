-- Contas de acesso, sessões e refresh tokens (spec 002). Nenhum INSERT: a migration não cria contas nem copia
-- funcionários; registros já existentes ficam sem conta.

CREATE TABLE accounts (
    id                        VARCHAR(9)   NOT NULL,
    type                      VARCHAR(20)  NOT NULL,
    employee_id               VARCHAR(9),
    password_hash             VARCHAR(60),
    password_change_required  BOOLEAN      NOT NULL,
    failed_attempts           INTEGER      NOT NULL DEFAULT 0,
    locked_until              TIMESTAMPTZ,
    created_at                TIMESTAMPTZ  NOT NULL,
    updated_at                TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_accounts PRIMARY KEY (id),
    CONSTRAINT fk_accounts_employee FOREIGN KEY (employee_id) REFERENCES employees (id),
    CONSTRAINT ck_accounts_id_format CHECK (id ~ '^[1-9][0-9]{8}$'),
    CONSTRAINT ck_accounts_type CHECK (type IN ('EMPLOYEE', 'ADMIN')),
    CONSTRAINT ck_accounts_employee_link CHECK (
        (type = 'EMPLOYEE' AND employee_id = id) OR (type = 'ADMIN' AND employee_id IS NULL)),
    CONSTRAINT ck_accounts_password_hash_length CHECK (password_hash IS NULL OR char_length(password_hash) = 60),
    CONSTRAINT ck_accounts_no_password_requires_change CHECK (password_hash IS NOT NULL OR password_change_required),
    CONSTRAINT ck_accounts_failed_attempts CHECK (failed_attempts BETWEEN 0 AND 4)
);

CREATE TABLE sessions (
    id                 UUID         NOT NULL,
    account_id         VARCHAR(9)   NOT NULL,
    started_at         TIMESTAMPTZ  NOT NULL,
    expires_at         TIMESTAMPTZ  NOT NULL,
    revoked_at         TIMESTAMPTZ,
    revocation_reason  VARCHAR(30),
    CONSTRAINT pk_sessions PRIMARY KEY (id),
    CONSTRAINT fk_sessions_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT ck_sessions_expiry CHECK (expires_at > started_at),
    CONSTRAINT ck_sessions_revocation CHECK ((revoked_at IS NULL) = (revocation_reason IS NULL)),
    CONSTRAINT ck_sessions_revocation_reason CHECK (revocation_reason IS NULL OR revocation_reason IN
        ('LOGOUT', 'PASSWORD_CHANGED', 'REFRESH_REUSE', 'ACCOUNT_LOCKED', 'EMPLOYEE_DEACTIVATED'))
);

-- Atende à revogação de todas as sessões ativas de uma conta.
CREATE INDEX ix_sessions_account_active ON sessions (account_id) WHERE revoked_at IS NULL;

CREATE TABLE refresh_tokens (
    token_hash  VARCHAR(64)  NOT NULL,
    session_id  UUID         NOT NULL,
    issued_at   TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ,
    CONSTRAINT pk_refresh_tokens PRIMARY KEY (token_hash),
    CONSTRAINT fk_refresh_tokens_session FOREIGN KEY (session_id) REFERENCES sessions (id),
    CONSTRAINT ck_refresh_tokens_hash_format CHECK (token_hash ~ '^[0-9a-f]{64}$')
);

-- No máximo um refresh token não usado por sessão (R002-13 CA-03).
CREATE UNIQUE INDEX ux_refresh_tokens_one_current ON refresh_tokens (session_id) WHERE used_at IS NULL;
