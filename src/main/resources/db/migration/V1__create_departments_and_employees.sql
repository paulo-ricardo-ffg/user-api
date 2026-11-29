CREATE TABLE departments (
    name VARCHAR(50) NOT NULL,
    CONSTRAINT pk_departments PRIMARY KEY (name)
);

INSERT INTO departments (name) VALUES
    ('Arquitetura'), ('E-commerce'), ('Tecnologia'), ('Recursos Humanos');

CREATE TABLE employees (
    id          VARCHAR(9)   NOT NULL,
    name        VARCHAR(100) NOT NULL,
    email       VARCHAR(254) NOT NULL,
    department  VARCHAR(50)  NOT NULL,
    role        VARCHAR(20)  NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    version     BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_employees PRIMARY KEY (id),
    CONSTRAINT uk_employees_email UNIQUE (email),
    CONSTRAINT fk_employees_department FOREIGN KEY (department) REFERENCES departments (name),
    CONSTRAINT ck_employees_id_format CHECK (id ~ '^[1-9][0-9]{8}$'),
    CONSTRAINT ck_employees_name_length CHECK (char_length(name) BETWEEN 2 AND 100),
    CONSTRAINT ck_employees_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT ck_employees_role CHECK (role IN ('TEAM_MEMBER', 'COORD', 'MANAGER')),
    CONSTRAINT ck_employees_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX ix_employees_status_name_id ON employees (status, name, id);
