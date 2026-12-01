# 004 — Auditoria e perfil `demo` (Fase 3): verificação

- **Data:** 01/12/2026
- **Commit verificado:** `86ca021` (branch `feat/fase-3-seguranca`), árvore limpa em `src/`.
- **Comando executado:** `.\mvnw.cmd -q clean verify`, no PowerShell 5.1, com o Docker Desktop ligado; PostgreSQL 17 real via Testcontainers.
- **Resultado:** código de saída **0**.
  - Surefire: **1225 testes, 0 falhas, 0 erros, 0 ignorados**. Failsafe: **420 testes, 0 falhas, 0 erros, 0 ignorados**.
  - `*IT` desta spec: `AuditTrailIT` 15, `AuditTransactionIT` 3, `AuditTrailPersistenceAdapterIT` 3, `DemoProfileIT` 10. `SeedDemoDataServiceTest`: 16 métodos, 27 execuções.
  - Cobertura de linhas (`target/site/jacoco/jacoco.csv`, unitários + `*IT`): `domain` **97,61%** (530/543); `application` **99,53%** (634/637); total **98,21%** (2030/2067).
- **Migrations commitadas inalteradas** (`git diff --quiet --exit-code <commit> -- <arquivo>`, código 0 em todas):
  - V1 desde `07728c8`: 0.
  - V2 desde `06577f6`: 0.
  - V3 desde `865e3c0`: 0.
  - V4 desde `02d4575`: 0.
  - V5 (`V5__create_audit_records.sql`, desta spec) desde `3f3843a`: 0.
- **Segredos na auditoria e nos logs:**
  - `AuditTrailIT#auditNeverContainsTemporaryPasswordOrHash` e `#logsNeverContainSecrets`, `DemoProfileIT#logsShowIdsAndNeverPasswordsOrHashes` e `DemoDataInitializerTest#neverLogsPasswords`: todos verdes.
  - Log completo do `verify` (7013 linhas): sem `BEGIN PRIVATE KEY` e sem prefixo BCrypt.
- **Compose (T16, 01/12/2026, registro em `docs/memory/current-state.md`):** `docker compose config` conferido sem e com a sobreposição.
  - Sem a sobreposição, sem perfil.
  - Com `docker-compose.demo.yml`, que só define `SPRING_PROFILES_ACTIVE: demo` e traz o comentário de aviso: perfil `demo`.
- **Roteiro do README (T18, 01/12/2026):** **8 de 8 passos** com os status iguais aos escritos, num ambiente novo do Compose (`userapi-demo-t18-1`, volume preservado).
  - A imagem usada já tinha as correções A1/B1, que ainda não estavam commitadas e depois entraram em `cd6fdbf`.
  - O roteiro não foi repetido sobre o commit `86ca021`.

Legenda: ✅ passou (teste automatizado no `verify` acima); 🔎 conferido por inspeção, execução manual ou revisão (registro indicado).

| Requisito | Critério | Tarefa | Teste / evidência | Resultado |
|---|---|---|---|---|
| R004-01 | CA-01 | T03, T07 | `AuditTrailIT#eachAuditableOperationWritesExactlyOneRecord`. Gravação dentro da transação, depois das escritas: `RegisterEmployeeServiceTest#auditsCreationInsideTransactionAfterInserts`, `UpdateEmployeeServiceTest#auditsChangedFieldsInsideTransactionAfterUpdate`, `DeactivateEmployeeServiceTest#auditsDeletionAfterWrites`, `ReactivateEmployeeServiceTest#auditsReactivationAfterWrites`, `ResetEmployeePasswordServiceTest#auditsPasswordResetAfterRevocation` | ✅ |
| R004-01 | CA-02 | T07 | `AuditTrailIT#coordCreationRecordsActorAndReturnedId` | ✅ |
| R004-01 | CA-03 | T07 | `AuditTrailIT#authenticationAndQueriesWriteNoRecord` | ✅ |
| R004-02 | CA-01 | T01, T02, T07 | `AuditTrailIT#recordHasActorTypeTargetAndUtcInstant`; `AuditRecordTest#requiresActorActionTargetAndInstant`; `AuthenticatedUserTest#auditActorKeepsIdAndAccountType` | ✅ |
| R004-02 | CA-02 | T01, T07 | `AuditTrailIT#patchRecordsOnlyChangedFieldsWithOldAndNew`; `AuditRecordTest#updateRecordsOnlyDifferingFieldsWithOldAndNew`; `FieldChangeTest#otherFieldsRequireNewValueDifferentFromOld`; `EmployeeSnapshotTest#copiesCurrentValuesAndIgnoresLaterChanges` | ✅ |
| R004-02 | CA-03 | T01, T07 | `AuditTrailIT#creationRecordsInitialValues`; `AuditRecordTest#creationRecordsInitialValuesOfFiveFields` | ✅ |
| R004-02 | CA-04 | T01, T07 | `AuditTrailIT#deleteAndReactivateRecordStatusChange`; `AuditRecordTest#deletionRecordsStatusActiveToInactive`, `#reactivationRecordsStatusInactiveToActive` | ✅ |
| R004-02 | CA-05 | T01, T06, T07 | `AuditTrailIT#passwordResetRecordsIndicatorWithoutValues`; `AuditRecordTest#passwordResetRecordsIndicatorWithoutValues`; `FieldChangeTest#passwordChangeCarriesNoValues`; `AuditTrailPersistenceAdapterIT#databaseRejectsPasswordChangeWithValues` | ✅ |
| R004-02 | CA-06 | T02, T03, T07 | `AuditTrailIT#adminActorIsRecordedAsAdmin`; `ResetEmployeePasswordServiceTest#adminActorIsRecordedAsAdmin` | ✅ |
| R004-03 | CA-01 | T08 | `AuditTransactionIT#auditFailureRollsBackPatch` (falha forçada por gatilho PL/pgSQL `BEFORE INSERT ON audit_records`) | ✅ |
| R004-03 | CA-02 | T08 | `AuditTransactionIT#auditFailureRollsBackPasswordReset` (senha anterior ainda faz login; sessões do alvo continuam válidas) | ✅ |
| R004-03 | CA-03 | T03, T06, T08 | `AuditTransactionIT#emailCollisionOnWriteLeavesNoRecord`; `AuditTrailPersistenceAdapterIT#failsWithoutTransaction`; `UpdateEmployeeServiceTest#versionConflictWritesNoAudit`; `RegisterEmployeeServiceTest#idCollisionAttemptWritesNoAudit` | ✅ |
| R004-04 | CA-01 | T07 | `AuditTrailIT#auditNeverContainsTemporaryPasswordOrHash` | ✅ |
| R004-04 | CA-02 | T07 | `AuditTrailIT#auditNeverContainsTemporaryPasswordOrHash`, `#logsNeverContainSecrets` | ✅ |
| R004-04 | CA-03 | T01 | `AuditRecordTest#hasNoSecretFields`, `#toStringShowsOnlyActionActorAndTarget` | ✅ |
| R004-05 | CA-01 | T04, T06 | `MigrationFilesTest#v4IsUnchangedSince02d4575`, `#v5HasNoInsert`; `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate` (versões 1 a 5); `AuditTrailPersistenceAdapterIT#persistsRecordWithChangesInOrder`; `AuditRecordJpaMapperTest#mapsAllFieldsAndKeepsChangeOrder`; `git diff --exit-code` das V1–V4 acima | ✅ 🔎 |
| R004-05 | CA-02 | T02, T05 | `ArchitectureTest#auditTrailOnlyAppends`, `#auditJpaRepositoryUsedOnlyByAuditAdapter` (regra extra, decisão interna do lote 1) | ✅ |
| R004-05 | CA-03 | T07 | `AuditTrailIT#auditRouteDoesNotExist`; `OpenApiDocumentIT#documentsNoAuditRoute` | ✅ |
| R004-06 | CA-01 | T03, T07 | `AuditTrailIT#deniedAndInvalidRequestsWriteNoRecord`; `RegisterEmployeeServiceTest#forbiddenOrConflictWritesNoAudit`; `UpdateEmployeeServiceTest#deniedOrConflictWritesNoAudit`; `DeactivateEmployeeServiceTest#deniedWritesNoAudit`; `ResetEmployeePasswordServiceTest#deniedWritesNoAudit` | ✅ |
| R004-06 | CA-02 | T03, T07 | `AuditTrailIT#reactivatingActiveWritesNoRecord`; `ReactivateEmployeeServiceTest#alreadyActiveWritesNoAudit`, `#missingAccountWritesNoAudit` | ✅ |
| R004-06 | CA-03 | T01, T03, T07 | `AuditTrailIT#patchWithoutChangesWritesNoRecord`; `UpdateEmployeeServiceTest#noChangesWritesNoAudit`; `AuditRecordTest#updateWithoutDifferenceIsRejected` | ✅ |
| R004-07 | CA-01 | T15 | `DemoProfileIT#defaultStartupCreatesNoDemoData` | ✅ |
| R004-07 | CA-02 | T14, T16 | `DemoConfigFilesTest#defaultConfigurationDoesNotActivateDemo` (`application.yaml`, `docker-compose.yml`, `.env.example`); `docker compose config` sem a sobreposição (T16) | ✅ 🔎 |
| R004-07 | CA-03 | T12, T15, T16 | `DemoProfileIT#demoOnEmptyDatabaseSeedsPeopleAndAdmin`; `DemoConfigurationTest#isRestrictedToDemoProfile`; `docker compose config` com `docker-compose.demo.yml` (T16) | ✅ 🔎 |
| R004-08 | CA-01 | T11, T12, T15 | `DemoProfileIT#seededDataMatchesScenario`; `DemoPropertiesTest#demoYamlBindsSixPeopleOfTheScenario` (extra); `SeedDemoDataServiceTest#seedsPeopleAndAdminInOneTransaction`; roteiro T18, passo 2 (`X-Total-Count: 6`) | ✅ 🔎 |
| R004-08 | CA-02 | T09, T11, T15 | `AccountTest#newDemoAccountDoesNotRequirePasswordChange`, `#newDemoAccountRequiresHash`; `SeedDemoDataServiceTest#accountsDoNotRequirePasswordChange`; `DemoProfileIT#everyDemoAccountLogsInWithoutRequiredChange` | ✅ |
| R004-08 | CA-03 | T11, T15 | `DemoProfileIT#seededDataMatchesScenario` (cargos, departamentos, domínio do e-mail, hash BCrypt); `SeedDemoDataServiceTest#emailsUseConfiguredDomain`, `#idsAreFreeInBothTablesAndDistinct`, `#hashesEachPasswordOnceOutsideTransaction`, `#rejectsPasswordOutsidePolicyWithoutEchoingIt`, `#rejectsMissingPasswordNamingProperty`, `#rejectsUnknownDepartment`, `#rejectsInvalidPeople`, `#failsWhenNoFreeIdIsFound` | ✅ |
| R004-08 | CA-04 | T11, T15 | `SeedDemoDataServiceTest#writesNoAudit`; `DemoProfileIT#seedWritesNoAudit` | ✅ |
| R004-09 | CA-01 | T13, T15 | `DemoProfileIT#demoOnEmptyDatabaseSeedsPeopleAndAdmin` (sem `APP_SECURITY_ADMIN_INITIAL_PASSWORD`; nenhum primeiro `ADMIN` extra); `DemoDataInitializerTest#runsBeforeFirstAdminInitializer` | ✅ |
| R004-09 | CA-02 | T15 | `DemoProfileIT#restartDoesNotDuplicate` | ✅ |
| R004-09 | CA-03 | T09, T11, T13, T15 | `SeedDemoDataServiceTest#skipsWhenDatabaseIsNotEmpty`; `DemoDataInitializerTest#warnsWhenSeedIsSkipped`; `DemoProfileIT#nonEmptyDatabaseSkipsWithWarning`; `AccountPersistenceAdapterIT#existsAnyReflectsAnyAccount`; `EmployeePersistenceAdapterIT#existsAnyReflectsAnyEmployee` | ✅ |
| R004-09 | CA-04 | T11, T15 | `SeedDemoDataServiceTest#checksEmptinessInsideAdminLock`, `#retriesWholeTransactionOnKeyCollision`, `#failsAfterThreeCollidingTransactions`, `#otherFailuresAreNotRetried`; `DemoProfileIT#concurrentStartupsSeedOnce` | ✅ |
| R004-10 | CA-01 | T14 | `MigrationFilesTest#noMigrationInsertsEmployeesOrAccounts`, `#v5HasNoInsert` | ✅ |
| R004-10 | CA-02 | T13, T15 | `DemoDataInitializerTest#warnsThatDemoProfileIsActive`, `#warnsEvenWhenSeedFails` (extra); `DemoProfileIT#warnsThatProfileIsActive` | ✅ |
| R004-10 | CA-03 | T14 | `DemoConfigFilesTest#defaultConfigurationDoesNotActivateDemo`, `#defaultConfigurationHasNoDemoPassword` | ✅ |
| R004-11 | CA-01 | T13, T15 | `DemoDataInitializerTest#logsIdRoleAndDepartmentOfEachPerson`, `#logsDemoAdminId`; `DemoProfileIT#logsShowIdsAndNeverPasswordsOrHashes` | ✅ |
| R004-11 | CA-02 | T10, T12, T13, T15 | `DemoDataInitializerTest#neverLogsPasswords`; `DemoPropertiesTest#toStringMasksPasswords`, `#toCommandCopiesPeopleAndPasswords` (extra); `SensitiveToStringTest#demoSeedCommandIsMasked`, `#demoPropertiesAreMasked` (extra); `DemoProfileIT#logsShowIdsAndNeverPasswordsOrHashes` | ✅ |
| R004-12 | CA-01 | T17 | README, seção "Perfil demo (somente demonstração)": aviso, subida com `-p userapi-demo` e as duas sobreposições, credenciais, funcionais pelo log | 🔎 |
| R004-12 | CA-02 | T17 | README, "Roteiro (PowerShell 5.1 + `curl.exe`)": passos 1 a 8 com o status esperado ao lado de cada comando (200, só o próprio departamento, 404, 403, 403, 200) | 🔎 |
| R004-12 | CA-03 | T18 | Roteiro executado em `userapi-demo-t18-1`: 8 de 8 passos iguais ao README | 🔎 |
| R004-13 | CA-01 | T17 | README, seção "Auditoria"; "Limitações conhecidas" com: sem expurgo, sem bloqueio de alteração no banco, dados pessoais na auditoria | 🔎 |
| R004-14 | CA-01 | T06–T08 | `AuditTrailIT`, `AuditTransactionIT`, `AuditTrailPersistenceAdapterIT` verdes no `verify` (PostgreSQL via Testcontainers) | ✅ |
| R004-14 | CA-02 | T15 | `DemoProfileIT#defaultStartupCreatesNoDemoData`, `#demoOnEmptyDatabaseSeedsPeopleAndAdmin`, `#everyDemoAccountLogsInWithoutRequiredChange`, `#restartDoesNotDuplicate`, `#nonEmptyDatabaseSkipsWithWarning` | ✅ |
| R004-14 | CA-03 | T05 | `ArchitectureTest` (17 regras, inclusive `domainDoesNotDependOnFrameworks` sobre `domain.audit`); unitários verdes | ✅ |

### Testes existentes alterados (tabela de impacto do design; sem remover asserções)
- `RegisterEmployeeServiceTest`, `UpdateEmployeeServiceTest`, `DeactivateEmployeeServiceTest`, `ReactivateEmployeeServiceTest`, `ResetEmployeePasswordServiceTest`: construtores com `@Mock AuditTrail` ou `RecordingAuditTrail`, mais os testes novos de auditoria.
- `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate`: versões 1 a 5.
- `MigrationUpgradeIT`: a aplicação completa chega a 5 migrations (`hasSize(5)`, versões 1 a 5); o alvo fixo da 003 foi mantido.
- `MigrationFilesTest`: três métodos novos (`#v4IsUnchangedSince02d4575`, `#v5HasNoInsert`, `#noMigrationInsertsEmployeesOrAccounts`).
- Observação: o total 1166 de um `verify` intermediário incluía um relatório velho (`TmpMatrixDiagnosticTest`); a base limpa era 1165. O `clean verify` acima não tem esse resíduo.

### Testes extras (fora da matriz do design)
- `SensitiveToStringTest#demoPropertiesAreMasked`.
- `DemoPropertiesTest#demoYamlBindsSixPeopleOfTheScenario`, `#toCommandCopiesPeopleAndPasswords`.
- `DemoDataInitializerTest#warnsEvenWhenSeedFails`.
- `ArchitectureTest#auditJpaRepositoryUsedOnlyByAuditAdapter`.

### Nomes do design que diferem do código
| Design / tasks | Código | Observação |
|---|---|---|
| "unitários `#auditIsLastStepInsideTransaction`" (matriz, R004-03) | `RegisterEmployeeServiceTest#auditsCreationInsideTransactionAfterInserts`, `UpdateEmployeeServiceTest#auditsChangedFieldsInsideTransactionAfterUpdate`, `DeactivateEmployeeServiceTest#auditsDeletionAfterWrites`, `ReactivateEmployeeServiceTest#auditsReactivationAfterWrites`, `ResetEmployeePasswordServiceTest#auditsPasswordResetAfterRevocation` | Não existe método com esse nome; os cinco equivalentes conferem `audit@tx` depois das escritas |
| `#audits…InsideTransaction` (matriz, R004-01) | Os mesmos cinco acima | Curinga do design |
| `MigrationFilesTest#v4IsUnchangedSince<commit da V4>` (T04) | `#v4IsUnchangedSince02d4575` | Marcador preenchido com o commit real |

## Revisões
| Revisor | Bloqueantes | Sugestões | Situação |
|---|---|---|---|
| code-reviewer (`.review/fase3-main.diff`, `221f0c0..3f3843a`; inclui o lote 1, auditoria) | 0 | Gerais da Fase 3 (ver `003/verification.md`) | Concluída em 01/12/2026 |
| security-reviewer (mesmo diff) | 0 | S1, S2 e riscos residuais (ver `002/` e `003/verification.md`) | S1/S2 corrigidas em `cd6fdbf` |
| code-reviewer / security-reviewer sobre o lote 2 (perfil `demo`, `12e81ca`) | — | — | **Pendente**: o diff revisado termina em `3f3843a` |

## Pendências
- Revisões `code-reviewer` e `security-reviewer` do lote 2 da spec (`12e81ca`: perfil `demo`, `SeedDemoDataService`, `DemoDataInitializer`, `docker-compose.demo.yml`), exigidas pela T19.
- `AI_USAGE.md` da T19 fica com o orquestrador.
- O roteiro do `demo` (T18) rodou com uma imagem que tinha A1/B1 ainda não commitados. O conteúdo é o mesmo de `cd6fdbf`, mas o roteiro não foi repetido sobre o commit final.
- Limitações declaradas no README: auditoria sem expurgo, sem bloqueio de `UPDATE`/`DELETE` no banco, dados pessoais na auditoria, `application-demo.yaml` dentro da imagem.
