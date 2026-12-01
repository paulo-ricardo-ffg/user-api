-- Corrige ck_accounts_employee_link (V2). Com employee_id nulo, "employee_id = id" resulta em NULL, e um CHECK com
-- resultado NULL é aceito pelo PostgreSQL: uma conta EMPLOYEE sem funcionário passava. Agora o vínculo é exigido.
-- A V2 já estava commitada e não é editada (regra das migrations; decisão do usuário em 30/11/2026).

ALTER TABLE accounts
    DROP CONSTRAINT ck_accounts_employee_link,
    ADD CONSTRAINT ck_accounts_employee_link CHECK (
        (type = 'EMPLOYEE' AND employee_id IS NOT NULL AND employee_id = id)
        OR (type = 'ADMIN' AND employee_id IS NULL));
