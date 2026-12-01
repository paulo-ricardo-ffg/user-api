-- Spec 003 (R003-13): a redefinição de senha revoga as sessões do alvo com o motivo PASSWORD_RESET.
-- Recria ck_sessions_revocation_reason (V2) com o novo valor. A V2 já está commitada e não é editada
-- (regra das migrations). Nenhum dado é inserido ou alterado.

ALTER TABLE sessions
    DROP CONSTRAINT ck_sessions_revocation_reason,
    ADD CONSTRAINT ck_sessions_revocation_reason CHECK (revocation_reason IS NULL OR revocation_reason IN
        ('LOGOUT', 'PASSWORD_CHANGED', 'REFRESH_REUSE', 'ACCOUNT_LOCKED', 'EMPLOYEE_DEACTIVATED', 'PASSWORD_RESET'));
