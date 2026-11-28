# Glossário

| Termo | Significado |
|---|---|
| **Funcional** | Identificador do colaborador: 9 dígitos aleatórios (100000000–999999999), texto, gerado com `SecureRandom`. É a chave primária e o `{id}` das URLs. Única entre todas as contas, inclusive ADMIN. Nunca reutilizada. |
| **Employee** | Raiz de agregado: funcional, nome, e-mail, departamento, cargo, situação, datas e versão. |
| **Conta de acesso** | Credenciais separadas das regras do Employee: funcional, hash da senha, troca obrigatória, tentativas erradas, fim do bloqueio, tipo da conta. |
| **Cargo (role)** | `TEAM_MEMBER` < `COORD` < `MANAGER`. Mesma grafia no código, banco e JSON. |
| **ADMIN** | Conta técnica com acesso total aos funcionários. Não é cargo, não é Employee e não aparece em `/employees`. |
| **Situação (status)** | `ACTIVE` ou `INACTIVE`. Exclusão é lógica (vira `INACTIVE`). |
| **Departamento** | Texto que corresponde exatamente a um item fixo criado por migration: `Arquitetura`, `E-commerce`, `Tecnologia`, `Recursos Humanos`. |
| **Gerenciar** | Criar, alterar, excluir, reativar e redefinir a senha de **outras pessoas**. Autoedição não é "gerenciar". |
| **Alcance (escopo)** | Conjunto de registros que um usuário pode consultar. Por departamento só para COORD. Aplicado na consulta ao banco, antes da paginação. |
| **Senha temporária** | Senha aleatória gerada na criação, reativação ou redefinição; mostrada uma única vez; exige troca. |
| **Sessão** | Começa no login e expira 4 horas depois; o refresh token rotativo não estende esse prazo. |
| **SDD** | Spec-Driven Development: requisitos → design e tarefas → implementação → revisão → verificação. |
| **ADR** | Architecture Decision Record, em `docs/adr/`. |
