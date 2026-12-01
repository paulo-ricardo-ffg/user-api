# Estado atual

> Atualize ao fim de cada tarefa relevante. Qualquer sessão nova começa lendo este arquivo.

- **Atualizado em:** 01/12/2026
- **Fase:** 3 — segurança, na branch local `feat/fase-3-seguranca` (merge na `main` só ao fim da fase, com aprovação)
- **Tarefa atual:** spec `002` (contas e autenticação). T01–T27 concluídas em 30/11/2026 (falta só a T29, que roda junto com o fim da 003 ou antes do merge). `b6462c8` (T22–T23). Commits: `719a179` (T01–T04, domínio + ArchUnit), `f274914` (T05–T07, portas, `LoginService`, `RefreshSessionService`) `425ec5a` (T08–T10: `LogoutService`, `LoadAuthenticatedUserService`, `ChangePasswordService`, `CreateFirstAdminService` + ajuste da spec). `06577f6` (T12–T13: migration V2, adaptadores de conta e sessão). `865e3c0` (T14: ITs de persistência + V3 que corrige `ck_accounts_employee_link`). `825416b` (T11: cadastro cria conta, exclusão revoga sessões, `SpringTransactionRunner`). `70f24e0` (T15–T16: Spring Security, JWT RS256, BCrypt, cadeia de filtros, `ProblemDetailRequestRejectedHandler`). `9f16a02` (T17–T18: `AuthController`, DTOs, `@ValidPassword`, handlers, serviços de conta, `FirstAdminInitializer`).
  - T19–T21 concluídas (`AuthenticationFlowIT` 19, `PasswordAndLockoutIT` 14, `RefreshConcurrencyIT` 5; apoio em `support/`: `AuthFixtures` (contas por SQL, BCrypt custo 4), `AuthHttp`, `MutableClockTestConfiguration`, `TestSecurityProperties`, reaproveitáveis na T22–T23). Nenhum defeito no código principal. Gravadas em `8f558d3`.
  - T22–T23 concluídas (`FirstAdminBootstrapIT` 4, `StartupFailureIT` 4, `EmployeeAccountIT` 4, `UserApiApplicationIT` +2 testes de 401 sem token, a registrar na verification; `support/ProgrammaticStartup`). `verify` do orquestrador: código 0, Surefire 687, Failsafe 127. Decisão do usuário (30/11/2026): mensagem da chave JWT ausente fica como está ("não contém uma chave privada RSA PKCS#8 válida", cita a variável, sem valor). Lotes um por vez: dois `verify` ao mesmo tempo disputam o `target/`.
  - T24–T27 concluídas (30/11/2026), em paralelo: `java-developer` (T24, `OpenApiDocumentIT` 5 testes; segurança global no OpenAPI anulada em login/refresh) e `devops-docs` (T25–T27). `verify` do orquestrador: código 0, Surefire 687, Failsafe 132. Fumaça `userapi-smoke-f3-2`: 103 OK, 0 falhas; Insomnia 34/34 requisições contra o Compose; exemplos do README executados. Volumes de teste preservados (`userapi-smoke-f3-1/2`, `userapi-insomnia-f3-1`, `userapi-readme-f3-1`; apagar exige aprovação). Escolhas internas aceitas: chave da fumaça só em memória; corpo dos 401/403 no `Invoke-WebRequest` do PS 5.1 lido por `ErrorDetails.Message` (documentado). Importação no aplicativo Insomnia não conferida (não instalado).
  - **Spec 003 aprovada pelo usuário em 01/12/2026:** requirements (22 requisitos), design + tasks (T01–T25, 4 lotes) e ADR 0003; opção A nas 11 dúvidas. Implementação: lote 1 (T01–T05) → lote 2 (T06–T14) → lote 3 (T15–T18) → lote 4 (T19–T25). Docs commitados em `418b28e`; T24–T27 da 002 em `d887914`.
  - Lote 1 da 003 (T01–T05) concluído em 01/12/2026: `verify` do orquestrador código 0, Surefire 997, Failsafe 132. Para a verification: `SessionTest#revocationReasonsOfThisSpec` ganhou `PASSWORD_RESET`; testes de adaptador/application que usavam a fábrica antiga passaram a `Account.restore` sem senha (mesmas asserções); `RegisterEmployeeService` usa `restore` provisório até a T08. Regras novas do ArchUnit não foram testadas contra violação real.
  - Spec 005 (Fase 4: CI e qualidade): requirements em rascunho (10 requisitos, 29 critérios). Requirements, design e tasks (T01–T17) **aprovados pelo usuário em 01/12/2026**, com a recomendação em todas as dúvidas. O CI dispara em push (qualquer branch) e em PR para a `main`. Antes da `main`, o CI é testado na branch **`ci-test`**, que serve só para testes e **nunca é mesclada na `main`**; o envio é `git push origin <branch>:refs/heads/ci-test`, com aprovação. Actions na tag maior, registrada como limitação: `checkout@v7`, `setup-java@v6`, `upload-artifact@v7` (decisão do usuário em 01/12/2026, substitui o `@v4`). Demonstração de falha (commit + revert na `ci-test`) aprovada para o fim. O CI é comprovado no próprio PR da fase para a `main`.
  - **Remoto criado em 01/12/2026 (aprovado):** `paulo-ricardo-ffg/user-api`, **privado** até a entrega; `origin` = `git@github.com:paulo-ricardo-ffg/user-api.git` (SSH). O `gh` fica em `C:\Program Files\GitHub CLI\gh.exe`, fora do PATH do Bash; o token não tem o escopo `workflow`, mas o push é por SSH. O `mvnw` estava com modo `100644` (a T06 da 005 corrige).
  - Lote 2 da 003 (T06–T14) concluído em 01/12/2026: `verify` do orquestrador código 0, Surefire 1060, Failsafe 138. Para a verification (impacto do R003-07 fora da tabela): `UserApiApplicationIT#createListAndDeactivateEndToEnd` e `EmployeeAccountIT` trocaram `password_hash` nulo por hash BCrypt; `failedAttempts` no `EmployeeAccountIT` passou para depois do login; `EmployeePersistenceAdapterTest` com alcance do ADMIN; `MigrationUpgradeIT` com alvo `"3"` e versões 1–4. Gravado em `02d4575`.
  - Lote 3 da 003 (T15–T18) concluído em 01/12/2026: Surefire 1130, Failsafe 139 (agente). `UpdateEmployeeRequest` virou classe (record + `Nulls.FAIL` recusa campo ausente; design ajustado). Para a verification: `UnknownRouteTest` e `UserApiApplicationIT` trocaram o 405 de GET para PUT (R003-05 CA-04); 7 `@WebMvcTest` ganharam mocks dos casos de uso novos. Pendências: título do 415 ainda em inglês (Fase 4, T09 da 005); `TestRestTemplate` padrão pode não enviar PATCH (T19–T21). Próximo: lote 4 (T19–T25).
  - Spec 004 (auditoria e perfil `demo`): requirements em rascunho (14 requisitos, 44 critérios); usuário respondeu "recomendação" nas 11 dúvidas (01/12/2026). **Requirements, design e tasks (T01–T19) aprovados em 01/12/2026**, com a recomendação nas 3 dúvidas novas do design ("banco vazio" = sem contas e sem funcionários, R004-09 ajustado; reativação grava só `STATUS`; roteiro provado à mão). Auditoria = V5. Lote 1 (auditoria) começa depois do lote 3 da 003. Commit da V4: `02d4575`. Lote 2 da 003 gravado em `02d4575`.
  - Lote 1 da 005 (T01–T06) concluído e integrado em 01/12/2026: `verify` do orquestrador (código 0, Surefire 1130, Failsafe 139) com as 3 metas do JaCoCo atendidas (no agente: domain 98,15%, application 99,47%, total 97,94%). Checksum SHA-256 calculado após validar o SHA-512 oficial; cache do setup-java guarda o wrapper (a prova do checksum no CI vem da 1ª execução). Lote 3 da 003 gravado em `cf55fec`. Lote 1 da 004 (auditoria) delegado numa worktree a partir de `cf55fec`.
  - (histórico) Lote 1 da 005 (T01–T06) delegado ao `devops-docs` numa worktree isolada (build separado do lote 2 da 003); depois, integrar na `feat/fase-3-seguranca` e rodar o `verify` de novo, porque a cobertura muda com o lote 2.
  - **Prazo (usuário, 30/11/2026): agilizar a Fase 3.** Diferenciais: PostgreSQL/migrations, Testcontainers e Compose feitos; JaCoCo só relatório (metas na Fase 4); CI/CD e Spring Boot Admin faltam. Kafka não entra (regra de simplicidade).
  - Para a verification (T29): incluir os extras `PasswordAndLockoutIT#fourErrorsAfterLockEndDoNotLockAgain` e `#successfulChangeResetsAttempts` na matriz; a T21 confere "no máximo um 200" (não registra quantas rodadas tiveram vencedora).
  - Evidência T08–T10: `.\mvnw.cmd -q verify` (orquestrador) com código 0; Surefire 536, Failsafe 36, 0 falhas/erros/ignorados.
  - Mudança de spec aprovada pelo usuário em 30/11/2026: R002-16 CA-08 (troca de senha com funcionário excluído → 401 sem contar tentativa; `ChangePasswordService` recebe `EmployeeRepository`) e R002-21 CA-08 (colisão de PK na gravação do primeiro ADMIN repete a transação inteira até 3 vezes). Na T18, passar o `EmployeeRepository` ao construtor do `ChangePasswordService`.
  - Ordem reordenada (decisão do usuário em 30/11/2026, opção A): T12 → T13 → T14 → T11 → T15 em diante; a T11 antecipa `SpringTransactionRunner` e os construtores no `UseCaseConfiguration`. T12–T13 delegadas ao `java-developer`; T14 ao `test-engineer` em seguida.
  - Pedido do usuário (30/11/2026): atualizar a coleção do Insomnia (`docs/api/user-api.insomnia.json`) com os endpoints novos. Registrado na T27 (depois da T17/T24, quando as rotas `/auth` existirem).
  - Itens "conferir" já checados na documentação oficial: id atribuído → `Persistable#isNew`; `JdbcTemplate` participa da transação do `JpaTransactionManager`. `@Modifying` com `int`, lock consultivo na transação JPA e `@Lock(PESSIMISTIC_WRITE)` confirmados pelos `*IT` da T14 (o Hibernate gera `FOR NO KEY UPDATE`; design ajustado).
  - Subagentes: o usuário às vezes responde direto a eles (confirmado em 30/11/2026 para a opção A do `;`). Uma resposta "5 a" relatada antes não valeu (o usuário escolheu B). Sempre confirmar com o usuário decisões atribuídas a ele por subagentes.
  - Decisão interna T17 (orquestrador): rotas `/auth` com `consumes = application/json` como `/employees` (sem `Content-Type` → 415); entra na padronização de 406/415 da Fase 4. T25 precisa declarar `APP_SECURITY_ADMIN_INITIAL_PASSWORD` no Compose e no `.env.example` (sem isso o `compose up` sem ADMIN falha).
  - Decisão do usuário (30/11/2026): `;` na URI → 400 Problem Details pelo firewall do Spring Security (`ProblemDetailRequestRejectedHandler`); altera a correção 5 da spec 001 (design 001 atualizado).
  - Pendências do lote T15–T16: exceção não de autenticação no conversor JWT (banco fora) cai no `/error` do Boot (avaliar na revisão de segurança/T19); chave ausente gera "não contém uma chave RSA válida" em vez de "ausente" (decidir na T22); conferir ausência de "Using generated security password" no log (T19).
  - Evidência T05–T07: `.\mvnw.cmd verify` (orquestrador) com código 0; Surefire 486, Failsafe 36, 0 falhas.
  - Decisões internas T05–T07 (orquestrador): log de bloqueio com `System.Logger` da JDK na application, emitido após o commit; resultado transacional por `sealed interface` privada; texto "A nova senha deve ser diferente da atual."; `SensitiveToStringTest` no pacote raiz (T15 e T17 acrescentam métodos); `support/RecordingTransactionRunner` reaproveitável na T09–T11.
  - Evidência T01–T04: `.\mvnw.cmd verify` (orquestrador) com código 0; relatórios: Surefire 448 testes, Failsafe 36, 0 falhas/erros/ignorados.
  - Decisões internas e reversíveis do `java-developer`, aceitas pelo orquestrador e informadas ao usuário: `passwordHash()`/`lockedUntil()` em `Optional`; falha registrada em conta bloqueada é rejeitada; ADMIN sempre ativo na elegibilidade; `InvalidAccountDataException` estende `DomainException` e também cobre invariantes de `Session`; `SessionId.parse` só aceita UUID canônico; `toString` de `RefreshTokenHash` mascarado.
  - Pendente: remover `allowEmptyShould(true)` de `webSecurityDoesNotDependOnOutboundAdapters` na T16. A matriz do design cita `AccountTest#stateChangesOnlyThroughIntentMethods`, coberto por `#hasNoPublicSetters` e `#instanceFieldsArePrivate` (ajustar o nome na verification).
- **Plano da Fase 3 (decisão do usuário em 29/11/2026):** 3 specs: `002` contas e autenticação (login, JWT, refresh rotativo, senhas, bloqueio, primeiro ADMIN); `003` autorização e operações (política, alcance na consulta, GET por id, PATCH, reativação, redefinição, senha temporária no POST); `004` auditoria e perfil `demo` (roteiro no README).
- **Fase 2 aprovada em 29/11/2026.** Commits de fechamento: `3091665` (tradução dos comentários) e `221f0c0` (finalização).

## Concluído
- Fase 0 (diagnóstico) aprovada em 28/11/2026.
- Fase 1 (estrutura mínima) aprovada em 28/11/2026. Commits `122aa4c` e `f578735`.
- Spec 001: requirements, design, tasks e ADR 0001 aprovados em 28/11/2026; ajustes da revisão (T28) aprovados em 29/11/2026; 405 em `GET /employees/{id}` decidido pelo usuário em 29/11/2026.
- Spec 001, todas as tarefas (T01–T28) concluídas em 29/11/2026. Evidência em `docs/sdd/specs/001-cadastro-funcionarios/verification.md`:
  - `.\mvnw.cmd clean verify`: 360 testes (Surefire) + 36 `*IT` (PostgreSQL 17 real), 0 falhas; cobertura de linhas 96,7%.
  - Fumaça no Compose (`scripts/smoke-test.ps1`): 61 OK, 0 falhas (`userapi-smoke-r5`, `userapi-smoke-r6`; volumes preservados).
  - Revisões do diff da T28: code-reviewer sem bloqueantes; security-reviewer com 1 bloqueante (NUL no `department` → 500), corrigido com teste antes.
  - README criado e exemplos executados; `AI_USAGE.md` atualizado.
- Commits da Fase 2: `ea4eefe` (spec e ADR), `67a39da` (build e Docker), `2c0394a` (domínio), `07728c8` (persistência), `67af979` (API), `2616e95` (correções T28).
- Regra nova (29/11/2026, usuário): comentários e Javadoc em português do Brasil (constitution, seção 8).

## Pendências
- Para a Fase 3 (entradas obrigatórias da spec 002): porta da aplicação volta a todas as interfaces só com autenticação ativa; ordem carregar → 404 → 403; alcance dentro da `Specification` (inclusive no atalho de página enorme); unicidade e existência só depois da política; mover `NO_CONTROL_CHARACTERS` para `adapter.in.web.validation`; `GET /employees/{id}` passa a existir (o 405 deixa de valer).
- Para a Fase 4: configurar o agente do Mockito no `pom.xml`; padronizar 406/415; avaliar `\p{Cf}` no nome e `CHECK` no banco; resposta do Tomcat para `%00` no caminho; limite de corpo, chave JSON duplicada, checksum do wrapper, usuário do banco sem superusuário; meta de cobertura e CI.

## Bloqueios
- Nenhum.

## Notas de ambiente
- O cliente `docker` não está no PATH: usar `C:\Users\Administrator\AppData\Local\Programs\DockerDesktop\resources\bin` prefixado ao `$env:PATH` só no comando.
- No PowerShell 5.1, `>` grava em UTF-16; para diffs de revisão, usar `git diff --output=.review/<nome>.diff`.
- Conferir sempre o que subagentes gravam como decisão do usuário (incidente do `ddd-architect` em 28/11/2026).

## Decisões da Fase 0 (aprovadas)
1. Todas as horas disponíveis até a entrega.
2. `pom.xml` reescrito: Boot 3.5.16, sem H2, sem h2console, sem Lombok.
3. Concorrência otimista apenas interna (409 só em colisão real de gravação, sem ETag).
4. Autoedição do MANAGER conforme seção 5: "gerenciar" é sobre outras pessoas; o próprio cargo é sempre proibido.
5. Repositório remoto na conta GitHub `paulo-ricardo-ffg`.

## Próximo passo
Spec `002`: seguir em lotes pelo `tasks.md`: T11 (cadastro cria conta; exclusão revoga sessões), T12–T14 (migration V2, persistência, `*IT`), T15+T16 juntas (Spring Security; o build só volta a ficar verde no fim da T16), T17–T18, T19–T23 (testes ponta a ponta), T24–T27 (OpenAPI, Compose, fumaça, README), T29 (verification, revisões `code-reviewer` + `security-reviewer` sobre o diff completo da spec, `AI_USAGE.md`). Conferir na documentação oficial os itens marcados "conferir" no design antes de usá-los.
- **Rotina por lote (funcionou em T01–T07):** delegar ao `java-developer` com objetivo, contexto dos commits anteriores, trechos da spec, o que pode e o que não pode alterar (sem `pom.xml`/specs/memória/commit), critérios (métodos de teste do `tasks.md` + `verify`) e formato do retorno; ao voltar, conferir o `git status`, rodar `.\mvnw.cmd -q verify` com o Docker no PATH e somar `target/{surefire,failsafe}-reports/TEST-*.xml`; marcar o `tasks.md`, atualizar a memória, preparar `.review/commit-msg.txt` + `git add` e pedir o commit ao usuário (`! git commit -F .review/commit-msg.txt`).
- Contagem de testes após T23: Surefire 687, Failsafe 127 (`verify` do orquestrador, código 0).
- Design, tasks (T01–T29) e ADR 0002 aprovados em 29/11/2026. Dúvida 1 do design = A (negação por padrão: rota inexistente sem token → 401); R001-12 CA-03 ajustado com "com autenticação válida".
- Requirements da 002 aprovados em 29/11/2026: 27 requisitos, 107 critérios, 14 dúvidas respondidas pelo usuário (respondidas direto ao `spec-analyst` e confirmadas ao orquestrador). Destaques: JWT com chave assimétrica (RSA/EC, privada em variável de ambiente); sem migração de dados (os 2 registros de sandbox ficam sem conta); qualquer bloqueio revoga todas as sessões; refresh durante troca obrigatória dá 403; até a 003 só o ADMIN faz login.
- Recriar o volume do Compose (sandbox) é ação destrutiva: pedir aprovação na hora.
- Documentação da 002 commitada em `a58b123` (29/11/2026); ajuste de R002-16/R002-21 CA-08 vai no commit de T08–T10.
- Hook de commit: primeira linha da mensagem com no máximo 120 bytes (acentos contam 2). Medir antes de pedir o commit.
- Em 30/11/2026 houve recusas de permissão em lotes de edição; o usuário pediu para aplicar ("aplique", "continue"). Se acontecer de novo, informe o que entrou e o que não entrou e pergunte.

## Cronograma
| Até | Meta |
|---|---|
| Sáb 28/11, 22h | Fase 1 |
| Dom 29/11, noite | Fase 2 |
| Seg 30/11, noite | Spec 002 fechada (T24–T27, T29) |
| Ter 01/12, manhã | Spec 003: documentos (aprovação num único momento, se o usuário aceitar) |
| Ter 01/12, tarde | Spec 003: implementação; Fase 4 (CI + metas do JaCoCo) em paralelo |
| Ter 01/12, noite | Spec 004 (auditoria e perfil `demo`) e Fase 5 (Spring Boot Admin) |
| Qua 02/12, até 8h | Somente correções, verificação final, publicação e envio |

**Prazo alterado pelo usuário em 30/11/2026:** quarta-feira, 02/12/2026, às 10h (antes: 01/12, 12h); atualizado no `CLAUDE.md` e no `prompt-mestre.md`. Meta do usuário: terminar na madrugada. Escopo mantido inteiro, sem cortes (specs 003 e 004, CI, JaCoCo e Spring Boot Admin). Spec 003: requirements, design e tasks apresentados para aprovação num único momento (dois "sim": spec e plano) — decisão do usuário em 30/11/2026.
