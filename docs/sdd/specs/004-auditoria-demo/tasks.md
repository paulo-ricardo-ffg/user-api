# 004 — Auditoria e perfil `demo` (Fase 3): tarefas

- **Status:** Aprovado pelo usuário em 01/12/2026

Tarefas pequenas, cada uma ligada a requisitos e verificável por teste. Pacote base `com.user.userapi` (abreviado `…`). Testes em `src/test/java/com/user/userapi/…`, espelhando o pacote da classe testada.

Regras de execução:
- **3 lotes**, cada um delegável de uma vez e encerrado com `.\mvnw.cmd verify` verde (Docker no PATH), com comando e resultado registrados.
- **Dependências da spec 003:** o lote 1 só começa depois do **lote 2 da 003** concluído (serviços, V4, `UseCaseConfiguration`); as tarefas T07 e T08 exigem também o **lote 3 da 003** (rotas `PATCH`, `reactivate` e `password-reset`). O lote 2 desta spec não depende das rotas da 003 e pode correr depois de T01–T06, se o lote 3 da 003 ainda não tiver terminado (não alteram os mesmos arquivos, exceto `UseCaseConfiguration`/`FirstAdminInitializer`, que ficam em tarefas sequenciais).
- Nenhum teste existente é apagado ou enfraquecido. As únicas mudanças em testes existentes são as da tabela "Impacto no código e nos testes existentes" do design, registradas na `verification.md`.
- Itens marcados "conferir" no design são confirmados na documentação oficial antes do uso; "a confirmar" é obtido pelo orquestrador no repositório.
- As respostas das 11 dúvidas do requirements e das 3 do design são as recomendações (ver design). Se o usuário escolher outra opção, as tarefas afetadas mudam antes da implementação.

## Lote 1 — Auditoria (T01–T08)

| ID | Tarefa | Requisitos | Responsável | Teste que comprova | Status |
|---|---|---|---|---|---|
| T01 | `domain.audit`: `AuditAction`, `AuditActor`, `AuditedField`, `FieldChange` (fábricas `of`, `initial`, `passwordReset`), `EmployeeSnapshot.of(Employee)`, `AuditRecord` (cinco fábricas, invariantes, lista imutável não vazia, `toString` só com ação, ator e alvo), `InvalidAuditRecordException` | R004-02, R004-04 (CA-03), R004-06 (CA-03) | java-developer (testes: test-engineer) | `AuditRecordTest#creationRecordsInitialValuesOfFiveFields`, `#updateRecordsOnlyDifferingFieldsWithOldAndNew`, `#updateWithoutDifferenceIsRejected`, `#updateWithDifferentIdsIsRejected`, `#deletionRecordsStatusActiveToInactive`, `#reactivationRecordsStatusInactiveToActive`, `#passwordResetRecordsIndicatorWithoutValues`, `#requiresActorActionTargetAndInstant`, `#changesAreImmutableCopy`, `#hasNoSecretFields`, `#toStringShowsOnlyActionActorAndTarget`; `FieldChangeTest#passwordChangeCarriesNoValues`, `#otherFieldsRequireNewValueDifferentFromOld`, `#valuesLongerThan254AreRejected`; `EmployeeSnapshotTest#copiesCurrentValuesAndIgnoresLaterChanges` | concluída (01/12/2026) |
| T02 | Porta `application.audit.port.out.AuditTrail` (só `append`); `AuthenticatedUser#auditActor()`; dublê `support/RecordingAuditTrail` (guarda os registros e anota `audit@tx`/`audit@no-tx` no `RecordingTransactionRunner`) | R004-02 (CA-06), R004-05 (CA-02) | java-developer (testes: test-engineer) | `AuthenticatedUserTest#auditActorKeepsIdAndAccountType` (ADMIN e EMPLOYEE) | concluída (01/12/2026) |
| T03 | Cinco serviços da 003 recebem `AuditTrail` e gravam como último passo da transação (tabela "Como cada serviço grava" do design); ajustar construtores nos testes existentes sem remover asserções | R004-01, R004-02, R004-03, R004-06 | java-developer (testes: test-engineer) | `RegisterEmployeeServiceTest#auditsCreationInsideTransactionAfterInserts`, `#forbiddenOrConflictWritesNoAudit`, `#idCollisionAttemptWritesNoAudit`; `UpdateEmployeeServiceTest#auditsChangedFieldsInsideTransactionAfterUpdate`, `#noChangesWritesNoAudit`, `#deniedOrConflictWritesNoAudit`, `#versionConflictWritesNoAudit`; `DeactivateEmployeeServiceTest#auditsDeletionAfterWrites`, `#deniedWritesNoAudit`; `ReactivateEmployeeServiceTest#auditsReactivationAfterWrites`, `#alreadyActiveWritesNoAudit`, `#missingAccountWritesNoAudit`; `ResetEmployeePasswordServiceTest#auditsPasswordResetAfterRevocation`, `#adminActorIsRecordedAsAdmin`, `#deniedWritesNoAudit`; testes existentes dos cinco serviços verdes | concluída (01/12/2026) |
| T04 | `V5__create_audit_records.sql` (SQL do design); `AuditRecordJpaEntity`, `FieldChangeEmbeddable`, `AuditRecordJpaRepository`, `AuditRecordJpaMapper`, `AuditTrailPersistenceAdapter` (`MANDATORY`, `saveAndFlush`); conferir `@ElementCollection` + `@OrderColumn` com `validate` | R004-03, R004-05 (CA-01) | java-developer (testes: test-engineer) | `MigrationFilesTest#v4IsUnchangedSince<commit da V4>` (hash a confirmar com `git log -- src/main/resources/db/migration/V4__add_password_reset_revocation_reason.sql`), `#v5HasNoInsert`; `AuditRecordJpaMapperTest#mapsAllFieldsAndKeepsChangeOrder` | concluída (01/12/2026) |
| T05 | Composição e arquitetura: `UseCaseConfiguration` passa o `AuditTrail` aos cinco serviços; regra ArchUnit da porta | R004-05 (CA-02), R004-14 (CA-03) | java-developer (testes: test-engineer) | `ArchitectureTest#auditTrailOnlyAppends`; regras existentes verdes (domínio puro inclui `domain.audit`) | concluída (01/12/2026) |
| T06 | Integração de persistência da auditoria | R004-03, R004-05 (CA-01) | test-engineer | `AuditTrailPersistenceAdapterIT#persistsRecordWithChangesInOrder`, `#failsWithoutTransaction`, `#databaseRejectsPasswordChangeWithValues`; `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate` (versões 1 a 5); `MigrationUpgradeIT` verde | concluída (01/12/2026) |
| T07 | `AuditTrailIT` (HTTP + PostgreSQL, atores com login real, `MutableClock`, log capturado) — **exige o lote 3 da 003** | R004-01, R004-02, R004-04 (CA-01, CA-02), R004-05 (CA-03), R004-06 | test-engineer | `AuditTrailIT#eachAuditableOperationWritesExactlyOneRecord`, `#coordCreationRecordsActorAndReturnedId`, `#authenticationAndQueriesWriteNoRecord`, `#recordHasActorTypeTargetAndUtcInstant`, `#patchRecordsOnlyChangedFieldsWithOldAndNew`, `#creationRecordsInitialValues`, `#deleteAndReactivateRecordStatusChange`, `#passwordResetRecordsIndicatorWithoutValues`, `#adminActorIsRecordedAsAdmin`, `#deniedAndInvalidRequestsWriteNoRecord`, `#reactivatingActiveWritesNoRecord`, `#patchWithoutChangesWritesNoRecord`, `#auditNeverContainsTemporaryPasswordOrHash`, `#logsNeverContainSecrets`, `#auditRouteDoesNotExist`; `OpenApiDocumentIT#documentsNoAuditRoute` | concluída (01/12/2026) |
| T08 | `AuditTransactionIT`: falha forçada por gatilho PL/pgSQL `BEFORE INSERT ON audit_records` (criado e removido pelo teste) e colisão de e-mail na gravação via `@MockitoSpyBean` no `EmployeeRepository` (conferir) — **exige o lote 3 da 003** | R004-03, R004-14 (CA-01) | test-engineer | `AuditTransactionIT#auditFailureRollsBackPatch`, `#auditFailureRollsBackPasswordReset` (senha anterior ainda faz login; sessões do alvo continuam válidas), `#emailCollisionOnWriteLeavesNoRecord`; `.\mvnw.cmd verify` verde (fim do lote 1) | concluída (01/12/2026) |

## Lote 2 — Perfil `demo`, Compose e README (T09–T18)

| ID | Tarefa | Requisitos | Responsável | Teste que comprova | Status |
|---|---|---|---|---|---|
| T09 | `Account.newDemoAccount(id, type, hash, now)` (sem troca obrigatória); `AccountRepository#existsAny()` e `EmployeeRepository#existsAny()` com implementação nos adaptadores | R004-08 (CA-02), R004-09 | java-developer (testes: test-engineer) | `AccountTest#newDemoAccountDoesNotRequirePasswordChange`, `#newDemoAccountRequiresHash`; `AccountPersistenceAdapterIT#existsAnyReflectsAnyAccount`; `EmployeePersistenceAdapterIT#existsAnyReflectsAnyEmployee` | concluída (01/12/2026) |
| T10 | `application.demo`: `DemoPerson`, `DemoSeedCommand` (`toString` mascarado), `DemoSeedResult` (`Seeded`, `Skipped`), `SeededEmployee`, `DemoConfigurationException`, porta `SeedDemoDataUseCase` | R004-08, R004-11 (CA-02) | java-developer (testes: test-engineer) | `SensitiveToStringTest#demoSeedCommandIsMasked` | concluída (01/12/2026) |
| T11 | `SeedDemoDataService` (passos do design: validação sem eco, hash fora da transação, lock consultivo, vazio = sem contas e sem funcionários, funcionais livres e distintas, contas sem troca, `ADMIN` de demonstração, até 3 transações em colisão, sem auditoria) | R004-08 (CA-01 a CA-04), R004-09 (CA-01 a CA-04) | java-developer (testes: test-engineer) | `SeedDemoDataServiceTest#seedsPeopleAndAdminInOneTransaction`, `#checksEmptinessInsideAdminLock`, `#skipsWhenDatabaseIsNotEmpty` (conta existente; funcionário existente), `#accountsDoNotRequirePasswordChange`, `#emailsUseConfiguredDomain`, `#idsAreFreeInBothTablesAndDistinct`, `#hashesEachPasswordOnceOutsideTransaction`, `#rejectsPasswordOutsidePolicyWithoutEchoingIt`, `#rejectsUnknownDepartment`, `#retriesWholeTransactionOnKeyCollision`, `#writesNoAudit` | concluída (01/12/2026) |
| T12 | `application-demo.yaml` (seis pessoas da tabela do design; duas senhas fictícias com prefixo `Demo-`, conforme R002-18); `DemoProperties` (sem Bean Validation nas senhas, `toString` mascarado; conferir vínculo de lista de records); `DemoConfiguration` com `@Profile("demo")` montando o serviço e o inicializador | R004-07 (CA-01, CA-03), R004-08, R004-10, R004-11 (CA-02) | java-developer (testes: test-engineer) | `DemoPropertiesTest#toStringMasksPasswords`; `DemoConfigurationTest#isRestrictedToDemoProfile` | concluída (01/12/2026) |
| T13 | `DemoDataInitializer` (`Ordered`, ordem 0; WARN sempre; WARN de carga ignorada; INFO por pessoa e do `ADMIN`); `FirstAdminInitializer` implementa `Ordered` (`ORDER = 100`); conferir a ordenação dos `ApplicationRunner` | R004-09 (CA-01, CA-03), R004-10 (CA-02), R004-11 | java-developer (testes: test-engineer) | `DemoDataInitializerTest#warnsThatDemoProfileIsActive`, `#warnsWhenSeedIsSkipped`, `#logsIdRoleAndDepartmentOfEachPerson`, `#logsDemoAdminId`, `#neverLogsPasswords`, `#runsBeforeFirstAdminInitializer` | concluída (01/12/2026) |
| T14 | Testes de arquivos: configuração padrão sem `demo` e sem senha de demonstração; nenhuma migration com dados de funcionário ou conta | R004-07 (CA-02), R004-10 (CA-01, CA-03) | test-engineer | `DemoConfigFilesTest#defaultConfigurationDoesNotActivateDemo` (`application.yaml`, `docker-compose.yml`, `.env.example`), `#defaultConfigurationHasNoDemoPassword`; `MigrationFilesTest#noMigrationInsertsEmployeesOrAccounts` | concluída (01/12/2026) |
| T15 | `DemoProfileIT` (`ProgrammaticStartup`, banco novo por teste, log capturado) | R004-07, R004-08, R004-09, R004-10 (CA-02), R004-11, R004-14 (CA-02) | test-engineer | `DemoProfileIT#defaultStartupCreatesNoDemoData`, `#demoOnEmptyDatabaseSeedsPeopleAndAdmin` (sem `APP_SECURITY_ADMIN_INITIAL_PASSWORD`; nenhum primeiro ADMIN extra), `#seededDataMatchesScenario` (cargos, departamentos, domínio do e-mail, hash BCrypt), `#everyDemoAccountLogsInWithoutRequiredChange`, `#restartDoesNotDuplicate`, `#nonEmptyDatabaseSkipsWithWarning`, `#concurrentStartupsSeedOnce`, `#warnsThatProfileIsActive`, `#logsShowIdsAndNeverPasswordsOrHashes`, `#seedWritesNoAudit`; `.\mvnw.cmd verify` verde | concluída (01/12/2026) |
| T16 | `docker-compose.demo.yml` (só `SPRING_PROFILES_ACTIVE: demo`, comentário de aviso) | R004-07 (CA-02, CA-03), R004-10 (CA-03) | devops-docs | `docker compose config` sem a sobreposição (sem perfil) e com ela (perfil `demo`), saída na verification | concluída (01/12/2026) |
| T17 | README: seção "Perfil demo" (aviso, subida com `-p userapi-demo`, credenciais, funcionais pelo log ou `psql`, roteiro com status esperado) e seção "Auditoria" (o que grava, sem segredos, mesma transação, sem endpoint, consulta `psql`); "Limitações" (sem expurgo; sem bloqueio no banco; dados pessoais na auditoria) | R004-12 (CA-01, CA-02), R004-13 | devops-docs | Revisão item a item contra R004-12 CA-01/CA-02 e R004-13 CA-01 | concluída (01/12/2026) |
| T18 | Execução do roteiro do README do início ao fim num ambiente novo do Compose com o perfil `demo` (nome de projeto novo; nenhum volume existente é apagado) | R004-12 (CA-03) | orquestrador + devops-docs | Status obtidos iguais aos escritos; saída na verification; `.\mvnw.cmd verify` verde (fim do lote 2) | concluída (01/12/2026) |

## Lote 3 — Verificação e revisões (T19)

| ID | Tarefa | Requisitos | Responsável | Teste que comprova | Status |
|---|---|---|---|---|---|
| T19 | `verification.md`: `.\mvnw.cmd clean verify` (números e cobertura), `git diff --exit-code` das migrations V1–V4, mudanças de testes existentes da tabela de impacto, busca de segredos na auditoria e nos logs dos ITs, evidências de T16 e T18; revisões **code-reviewer** e **security-reviewer** sobre o diff completo da spec, com bloqueantes corrigidos (teste antes); `AI_USAGE.md` com o que realmente aconteceu | R004-01 a R004-14 | orquestrador + test-engineer | `.\mvnw.cmd clean verify` verde e tabela da verification preenchida | pendente |

Status possíveis: `pendente`, `em andamento`, `concluída`, `bloqueada (motivo)`.

## Arquivos previstos por tarefa
| ID | Arquivos |
|---|---|
| T01 | `…/domain/audit/{AuditRecord,AuditAction,AuditActor,AuditedField,FieldChange,EmployeeSnapshot,InvalidAuditRecordException}.java` + `AuditRecordTest`, `FieldChangeTest`, `EmployeeSnapshotTest` |
| T02 | `…/application/audit/port/out/AuditTrail.java`; `…/application/account/AuthenticatedUser.java`; `support/RecordingAuditTrail.java`; `AuthenticatedUserTest` |
| T03 | `…/application/employee/service/{Register,Update,Deactivate,Reactivate,ResetEmployeePassword}*Service.java` + testes |
| T04 | `src/main/resources/db/migration/V5__create_audit_records.sql`; `…/adapter/out/persistence/{AuditRecordJpaEntity,FieldChangeEmbeddable,AuditRecordJpaRepository,AuditRecordJpaMapper,AuditTrailPersistenceAdapter}.java`; `MigrationFilesTest`, `AuditRecordJpaMapperTest` |
| T05 | `…/infrastructure/UseCaseConfiguration.java`; `ArchitectureTest` |
| T06 | `AuditTrailPersistenceAdapterIT`, `UserApiApplicationIT`, `MigrationUpgradeIT` |
| T07 | `src/test/java/com/user/userapi/AuditTrailIT.java`; `OpenApiDocumentIT` |
| T08 | `src/test/java/com/user/userapi/AuditTransactionIT.java` |
| T09 | `…/domain/account/Account.java`; `…/application/account/port/out/AccountRepository.java`; `…/application/employee/port/out/EmployeeRepository.java`; `…/adapter/out/persistence/{Account,Employee}PersistenceAdapter.java` (e repositórios JPA, se preciso) + testes |
| T10 | `…/application/demo/{DemoPerson,DemoSeedCommand,DemoSeedResult,SeededEmployee,DemoConfigurationException}.java`, `…/application/demo/port/in/SeedDemoDataUseCase.java`; `SensitiveToStringTest` |
| T11 | `…/application/demo/service/SeedDemoDataService.java` + `SeedDemoDataServiceTest` |
| T12 | `src/main/resources/application-demo.yaml`; `…/infrastructure/{DemoProperties,DemoConfiguration}.java` + testes |
| T13 | `…/infrastructure/{DemoDataInitializer,FirstAdminInitializer}.java` + `DemoDataInitializerTest` |
| T14 | `DemoConfigFilesTest`, `MigrationFilesTest` |
| T15 | `src/test/java/com/user/userapi/DemoProfileIT.java` |
| T16 | `docker-compose.demo.yml` |
| T17 | `README.md` |
| T18 | `docs/sdd/specs/004-auditoria-demo/verification.md` (evidência do roteiro) |
| T19 | `docs/sdd/specs/004-auditoria-demo/verification.md`, `AI_USAGE.md` |

## Rastreabilidade
| Requisito | Tarefas | Evidência principal |
|---|---|---|
| R004-01 | T03, T05, T07 | `AuditTrailIT#eachAuditableOperationWritesExactlyOneRecord` |
| R004-02 | T01, T02, T03, T07 | `AuditRecordTest`, `AuditTrailIT#patchRecordsOnlyChangedFieldsWithOldAndNew` |
| R004-03 | T03, T04, T06, T08 | `AuditTransactionIT`, `AuditTrailPersistenceAdapterIT#failsWithoutTransaction` |
| R004-04 | T01, T07 | `AuditRecordTest#hasNoSecretFields`, `AuditTrailIT#auditNeverContainsTemporaryPasswordOrHash` |
| R004-05 | T02, T04, T05, T06, T07 | `ArchitectureTest#auditTrailOnlyAppends`, `MigrationFilesTest#v5HasNoInsert`, `AuditTrailIT#auditRouteDoesNotExist` |
| R004-06 | T01, T03, T07 | `AuditTrailIT#deniedAndInvalidRequestsWriteNoRecord`, `#patchWithoutChangesWritesNoRecord` |
| R004-07 | T12, T14, T15, T16 | `DemoProfileIT#defaultStartupCreatesNoDemoData`, `DemoConfigFilesTest`, `docker compose config` |
| R004-08 | T09, T10, T11, T12, T15 | `SeedDemoDataServiceTest`, `DemoProfileIT#everyDemoAccountLogsInWithoutRequiredChange` |
| R004-09 | T09, T11, T13, T15 | `DemoProfileIT#restartDoesNotDuplicate`, `#nonEmptyDatabaseSkipsWithWarning`, `#concurrentStartupsSeedOnce` |
| R004-10 | T12, T13, T14, T15, T16 | `MigrationFilesTest#noMigrationInsertsEmployeesOrAccounts`, `DemoDataInitializerTest#warnsThatDemoProfileIsActive` |
| R004-11 | T10, T12, T13, T15 | `DemoProfileIT#logsShowIdsAndNeverPasswordsOrHashes` |
| R004-12 | T17, T18 | README revisado; roteiro executado (verification) |
| R004-13 | T17 | README revisado |
| R004-14 | T06, T07, T08, T15, T19 | `.\mvnw.cmd verify` com os `*IT` |
