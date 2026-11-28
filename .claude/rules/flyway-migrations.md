---
paths:
  - "src/main/resources/db/migration/**"
---

# Regras para migrations Flyway

- **Nunca edite uma migration já compartilhada** (commitada). Crie uma nova versão `V<n>__<descricao>.sql`.
- Nomes de tabelas e colunas em inglês, `snake_case`.
- O Hibernate só valida o schema (`ddl-auto: validate`); o schema nasce apenas das migrations.
- Dados do perfil `demo` nunca entram em migrations que rodam em produção.
- Restrições importantes ficam no banco: chave primária, unicidade de e-mail e de funcional, chaves estrangeiras.
