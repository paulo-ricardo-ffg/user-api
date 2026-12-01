-- Auditoria das operações de gestão de funcionários (spec 004). A aplicação só insere; não há consulta pela API.
-- Ator e alvo guardados pela funcional, sem chave estrangeira: o ADMIN não é funcionário e o registro não depende
-- do ciclo de vida do alvo.
CREATE TABLE audit_records (
    id           BIGINT       GENERATED ALWAYS AS IDENTITY,
    occurred_at  TIMESTAMPTZ  NOT NULL,
    actor_id     VARCHAR(9)   NOT NULL,
    actor_type   VARCHAR(20)  NOT NULL,
    action       VARCHAR(40)  NOT NULL,
    target_id    VARCHAR(9)   NOT NULL,
    CONSTRAINT pk_audit_records PRIMARY KEY (id),
    CONSTRAINT ck_audit_records_actor_id_format CHECK (actor_id ~ '^[1-9][0-9]{8}$'),
    CONSTRAINT ck_audit_records_target_id_format CHECK (target_id ~ '^[1-9][0-9]{8}$'),
    CONSTRAINT ck_audit_records_actor_type CHECK (actor_type IN ('EMPLOYEE', 'ADMIN')),
    CONSTRAINT ck_audit_records_action CHECK (action IN ('EMPLOYEE_CREATED', 'EMPLOYEE_UPDATED',
        'EMPLOYEE_DELETED', 'EMPLOYEE_REACTIVATED', 'EMPLOYEE_PASSWORD_RESET'))
);

-- Consulta direta por alvo, feita por quem administra o banco.
CREATE INDEX ix_audit_records_target ON audit_records (target_id, occurred_at);

CREATE TABLE audit_record_changes (
    audit_record_id  BIGINT        NOT NULL,
    position         INTEGER       NOT NULL,
    field            VARCHAR(20)   NOT NULL,
    old_value        VARCHAR(254),
    new_value        VARCHAR(254),
    CONSTRAINT pk_audit_record_changes PRIMARY KEY (audit_record_id, position),
    CONSTRAINT fk_audit_record_changes_record FOREIGN KEY (audit_record_id) REFERENCES audit_records (id),
    CONSTRAINT ck_audit_record_changes_field CHECK (field IN ('NAME', 'EMAIL', 'DEPARTMENT', 'ROLE', 'STATUS',
        'PASSWORD')),
    -- A redefinição de senha nunca guarda valor (R004-04).
    CONSTRAINT ck_audit_record_changes_password_without_values CHECK (
        field <> 'PASSWORD' OR (old_value IS NULL AND new_value IS NULL)),
    CONSTRAINT ck_audit_record_changes_new_value CHECK (field = 'PASSWORD' OR new_value IS NOT NULL)
);
