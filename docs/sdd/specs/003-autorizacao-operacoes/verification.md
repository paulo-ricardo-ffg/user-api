# 003 — Autorização e operações sobre funcionários (Fase 3): verificação

- **Data:** 01/12/2026
- **Commit verificado:** `86ca021` (branch `feat/fase-3-seguranca`), árvore limpa em `src/`.
- **Comando executado:** `.\mvnw.cmd -q clean verify`, no PowerShell 5.1, com o Docker Desktop ligado; PostgreSQL 17 real via Testcontainers.
- **Resultado:** código de saída **0**.
  - Surefire: **1225 testes, 0 falhas, 0 erros, 0 ignorados**. Failsafe: **420 testes, 0 falhas, 0 erros, 0 ignorados**.
  - Execuções parametrizadas da matriz: `EmployeeAccessPolicyMatrixTest` **266** (unitário, sem Spring); `AuthorizationMatrixIT` **220** (HTTP + PostgreSQL). Outros `*IT` desta spec: `ListingScopeIT` 7, `EmployeeOperationsIT` 14.
  - Cobertura de linhas (`target/site/jacoco/jacoco.csv`, unitários + `*IT`): `domain` **97,61%** (530/543); `application` **99,53%** (634/637); total **98,21%** (2030/2067).
- **Migrations commitadas inalteradas** (`git diff --quiet --exit-code <commit> -- <arquivo>`, código 0 em todas):
  - V1 desde `07728c8`: 0.
  - V2 desde `06577f6`: 0.
  - V3 desde `865e3c0`: 0.
  - V4 (`V4__add_password_reset_revocation_reason.sql`, desta spec) desde `02d4575`: 0.
  - Testes que conferem: `MigrationFilesTest#v1IsUnchangedSinceCommit07728c8`, `#v2IsUnchangedSinceCommit06577f6`, `#v3IsUnchangedSince865e3c0`, `#v4IsUnchangedSince02d4575`, `#v4HasNoInsert`.
- **Revisão do `SecurityConfiguration` (R003-01 CA-03):** busca por `hasRole|hasAuthority|hasAnyAuthority|PreAuthorize|Secured|RolesAllowed` em `src/main`. Única regra do Spring Security: `.anyRequest().hasAuthority(AuthenticatedUserToken.PASSWORD_OK)` (linha 67). As outras ocorrências (`Actor#hasRole`) estão na política do domínio.
- **Unitários sem Spring (R003-22 CA-02):** busca por `org.springframework` em `src/test/java/.../domain/**` e `.../application/**`: nenhum arquivo.
- **Fumaça, Insomnia e README (T22–T23, 01/12/2026, registro em `docs/memory/current-state.md`):**
  - Fumaça `userapi-smoke-003-2`: **163 OK, 0 falhas**.
  - Insomnia: **44/44** requisições contra o Compose.
  - README: **26 exemplos** executados, todos OK depois de ajustar o texto sobre a ordem do cabeçalho `Allow`.
  - Volumes preservados: `userapi-smoke-003-2`, `userapi-docs-003-1`, `userapi-readme-003-1`.
- **Decisão do orquestrador (R003-19 CA-02):** os 404 de "não visível" e de "inexistente" têm `status`, `title`, `detail` e cabeçalhos idênticos. Diferem só no `instance`, que é o caminho pedido pelo próprio cliente. O critério compara exatamente esses campos, por isso a diferença é aceita. Teste: `AuthorizationMatrixIT#notVisibleAndMissingReturnIdenticalProblem`.

Legenda: ✅ passou (teste automatizado no `verify` acima); 🔎 conferido por inspeção, fumaça ou revisão (registro indicado).

Tabela de permissões: `EmployeeAccessPolicyMatrixTest` e `AuthorizationMatrixIT` têm os esperados digitados a partir do R003-17 e da seção 5 do prompt mestre (T04 escrita sem consultar a implementação da T03).

| Requisito | Critério | Tarefa | Teste / evidência | Resultado |
|---|---|---|---|---|
| R003-01 | CA-01 | T05 | `ArchitectureTest#authorizationPolicyDependsOnlyOnDomainAndJdk`, `#domainDoesNotDependOnFrameworks` | ✅ |
| R003-01 | CA-02 | T04 | `EmployeeAccessPolicyMatrixTest#viewMatrix`, `#createMatrix`, `#updateMatrix`, `#deactivateMatrix`, `#passwordResetMatrix`, `#reactivateMatrix` (266 execuções, sem Spring) | ✅ |
| R003-01 | CA-03 | T05, T25 | `ArchitectureTest#adaptersAndInfrastructureDoNotReadActorRoleOrDepartment`, `#onlyApplicationUsesAuthorizationPolicy`; revisão do `SecurityConfiguration` acima (só `PASSWORD_OK`) | ✅ 🔎 |
| R003-01 | CA-04 | T06, T19 | `AuthenticatedUserTest#actorUsesRoleAndDepartmentLoadedFromDatabase`, `#adminBecomesAdminActor`; `AuthorizationMatrixIT#roleAndDepartmentChangesApplyToExistingToken` | ✅ |
| R003-02 | CA-01 a CA-03 | T03, T04, T19 | `EmployeeAccessPolicyTest#teamMemberSeesOnlySelf`, `#coordSeesSelfAndOwnDepartmentTeamMembers`, `#managerAndAdminSeeAllActive`; `EmployeeAccessPolicyMatrixTest#viewMatrix`; `AuthorizationMatrixIT#viewCellsEndToEnd` | ✅ |
| R003-02 | CA-04 | T07, T16, T19 | `GetEmployeeServiceTest#sameNotFoundForInvalidMissingInactiveOrInvisible`; `EmployeeControllerGetByIdTest#notFoundIsIdenticalForAnyReason`; `AuthorizationMatrixIT#notVisibleAndMissingReturnIdenticalProblem` (ver decisão sobre `instance`) | ✅ |
| R003-02 | CA-05 | T03, T19, T20 | `EmployeeAccessPolicyTest#inactiveIsNeverVisibleForView`, `#inactiveListingUsesManageableScope`; `EmployeeAccessPolicyMatrixTest` (alvos inativos); `ListingScopeIT#inactiveListingFollowsManagePermission` | ✅ |
| R003-03 | CA-01 | T16 | `EmployeeControllerPatchTest#validationRunsBeforeUseCase`, `#malformedJsonReturns400`; `GetEmployeeServiceTest#invalidFormatTouchesNothing` | ✅ |
| R003-03 | CA-02 | T09, T10, T11 | `UpdateEmployeeServiceTest#notFoundBeforePolicy`; `DeactivateEmployeeServiceTest#invisibleTargetIsNotFound`, `#notFoundRevokesNothing`; `ResetEmployeePasswordServiceTest#inactiveOrInvisibleIsNotFound` | ✅ |
| R003-03 | CA-03 | T09, T11, T19 | `UpdateEmployeeServiceTest#forbiddenBeforeEmailConflict`; `ReactivateEmployeeServiceTest#activeVisibleUnmanageableIsForbidden`, `#selfIsForbidden`; `AuthorizationMatrixIT#forbiddenActionWithConflictReturns403Not409` | ✅ |
| R003-03 | CA-04 | T08, T19 | `RegisterEmployeeServiceTest#forbiddenCreationThrowsBeforeEmailCheck`; `AuthorizationMatrixIT#forbiddenActionWithConflictReturns403Not409` | ✅ |
| R003-03 | CA-05 | T08, T09, T12, T13 | `UpdateEmployeeServiceTest#emailConflictAfterPolicy`; `RegisterEmployeeServiceTest#rejectsEmailAlreadyUsedByActiveOrInactive`; `EmployeePersistenceAdapterTest#updateTranslatesEmailUniqueViolation`; `EmployeePersistenceAdapterIT#updateWithTakenEmailRaisesEmailInUse` | ✅ |
| R003-03 | CA-06 | T09–T11, T19 | `AuthorizationMatrixIT#errorsChangeNothing`; `UpdateEmployeeServiceTest#forbiddenFieldLeavesRecordUnchanged`; `DeactivateEmployeeServiceTest#policyRunsBeforeAnyWrite`; `ReactivateEmployeeServiceTest#missingAccountFailsWithoutWriting`; `ResetEmployeePasswordServiceTest#missingAccountFailsWithoutWriting` | ✅ |
| R003-04 | CA-01 a CA-04 | T07, T20 | `ListEmployeesServiceTest#passesScopeFromPolicyForStatus`, `#inactiveListingUsesManageableScope`; `ListingScopeIT#teamMemberListsOnlySelf`, `#coordListsSelfAndOwnDepartmentTeamMembers`, `#managerAndAdminListAllActive`, `#inactiveListingFollowsManagePermission` | ✅ |
| R003-04 | CA-05 | T13, T20 | `EmployeePersistenceAdapterIT#filtersNeverWidenScope`, `#emptyScopeReturnsNothing`; `ListingScopeIT#filtersNeverWidenScope` | ✅ |
| R003-04 | CA-06 | T13, T20 | `EmployeePersistenceAdapterIT#scopeIsAppliedBeforePagination`; `ListingScopeIT#paginationDoesNotLeakHiddenRecords` | ✅ |
| R003-04 | CA-07 | T12, T13, T20 | `EmployeePersistenceAdapterTest#pageAndShortcutCountUseSameScopedSpecification`; `EmployeePersistenceAdapterIT#hugePageShortcutCountsOnlyScope`; `ListingScopeIT#hugePageKeepsScopedTotalAndLink` | ✅ |
| R003-04 | CA-08 | T12, T13 | `EmployeePersistenceAdapterIT#scopeIsAppliedBeforePagination`, `#hugePageShortcutCountsOnlyScope`; `EmployeePersistenceAdapterTest#pageAndShortcutCountUseSameScopedSpecification`; `ListingScopeTest#includesSelfOrRoleInDepartment` | ✅ |
| R003-05 | CA-01 | T07, T16 | `GetEmployeeServiceTest#returnsVisibleActiveEmployee`; `EmployeeControllerGetByIdTest#returns200WithRecordWithoutAccountData` | ✅ |
| R003-05 | CA-02 | T04, T19 | `EmployeeAccessPolicyMatrixTest#viewMatrix` (alvo `SI`); `AuthorizationMatrixIT#viewCellsEndToEnd` | ✅ |
| R003-05 | CA-03 | T07, T16, T19 | `GetEmployeeServiceTest#sameNotFoundForInvalidMissingInactiveOrInvisible`; `EmployeeControllerGetByIdTest#notFoundIsIdenticalForAnyReason`; `AuthorizationMatrixIT#adminIdIsNotFoundForEveryRoute` | ✅ |
| R003-05 | CA-04 | T17, T21 | `EmployeeOperationsIT#locationOfCreatedEmployeeIsReadable`; `UnknownRouteTest#putOnEmployeeRouteReturnsOurMethodNotAllowed`; `UserApiApplicationIT#putOnEmployeeRouteReturnsOurMethodNotAllowedEndToEnd` (o 405 passou do `GET` para o `PUT`; `Allow` com `GET`, `PATCH`, `DELETE`) | ✅ |
| R003-05 | CA-05 | T17 | `SecurityRulesWebTest#newEmployeeRoutesRequireAuthenticationAndPasswordOk` | ✅ |
| R003-06 | CA-01 a CA-05 | T04, T08, T19 | `EmployeeAccessPolicyMatrixTest#createMatrix`; `RegisterEmployeeServiceTest#coordCreatesTeamMemberOnlyInOwnDepartment`, `#forbiddenOrConflictWritesNoAudit`; `EmployeeControllerPostTest#forbiddenCreationReturns403Problem`; `AuthorizationMatrixIT#createCellsEndToEnd`, `#coordCannotCreateOrPromoteCoord` | ✅ |
| R003-06 | CA-06 | T15 | `EmployeeControllerPostTest#rejectsMissingOrAdminRole`; `UpdateEmployeeRequestTest#roleAdminIsRejected` | ✅ |
| R003-07 | CA-01 | T14, T16 | `EmployeeControllerPostTest#createdResponseHasTemporaryPasswordAndNoStore`; `EmployeeOperationsIT#credentialResponsesUseNoStore` | ✅ |
| R003-07 | CA-02 | T12, T21 | `SecureRandomTemporaryPasswordGeneratorTest#generatesTwentyAlphanumericDistinctValuesWithinPolicy`; `TemporaryPasswordTest#rejectsValueOutsidePasswordPolicyWithoutEchoingIt`; `EmployeeOperationsIT#temporaryPasswordsDifferAndFollowPolicy` | ✅ |
| R003-07 | CA-03 | T21 | `EmployeeOperationsIT#createdEmployeeLogsInWithTemporaryPasswordAndMustChange` | ✅ |
| R003-07 | CA-04 | T21 | `EmployeeOperationsIT#temporaryPasswordNeverShownAgain` | ✅ |
| R003-07 | CA-05 | T02, T08 | `AccountTest#newEmployeeAccountHasTemporaryPasswordAndRequiresChange`; `RegisterEmployeeServiceTest#savesAccountWithTemporaryPasswordHashAndRequiredChange`, `#returnsGeneratedTemporaryPassword`, `#generatesAndHashesOnlyAfterAuthorizationAndEmailCheck`, `#accountInsertFailureRollsBackEmployee` | ✅ |
| R003-08 | CA-01 | T09, T16, T21 | `UpdateEmployeeServiceTest#appliesOnlyChangedFields`; `EmployeeControllerPatchTest#returns200WithUpdatedRecord`, `#singleFieldIsEnough`; `EmployeeOperationsIT#patchContractEndToEnd` | ✅ |
| R003-08 | CA-02 | T15, T16 | `EmployeeControllerPatchTest#unknownIdOrStatusFieldReturns400`, `#nullFieldReturns400`; `UpdateEmployeeRequestTest#jacksonRejectsExplicitNullButAcceptsAbsentField`; `ApiExceptionHandlerTest#nullFieldReturns400OnField` | ✅ |
| R003-08 | CA-03 | T15, T16 | `UpdateEmployeeRequestTest#sameRulesAsCreate`, `#validValuesOfCreateAreValid`, `#blankValuesAreRejected`, `#roleAdminIsRejected`; `EmployeeControllerPatchTest#invalidFieldsListedTogether`, `#blankFieldReturns400` | ✅ |
| R003-08 | CA-04 | T15, T16 | `EmployeeControllerPatchTest#emptyBodyReturns400`; `ApiExceptionHandlerTest#emptyPatchReturns400`; `EmployeeUpdateTest#requiresAtLeastOneField` | ✅ |
| R003-08 | CA-05 | T16 | `EmployeeControllerPatchTest#malformedJsonReturns400` | ✅ |
| R003-08 | CA-06 | T09, T15 | `UpdateEmployeeServiceTest#normalizesEmailBeforeComparing`; `UpdateEmployeeRequestTest#stripsNameAndEmail`; `EmployeeOperationsIT#patchContractEndToEnd` | ✅ |
| R003-08 | CA-07 | T09, T16 | `UpdateEmployeeServiceTest#versionConflictBecomesConcurrentUpdate`; `EmployeeControllerPatchTest#conflictReturns409` | ✅ |
| R003-09 | CA-01 a CA-07 | T03, T04, T19 | `EmployeeAccessPolicyTest#selfUpdateRules`, `#transferRules`, `#roleChangeNeedsPermissionOverCurrentAndNewRole`; `EmployeeAccessPolicyMatrixTest#updateMatrix`; `AuthorizationMatrixIT#updateCellsEndToEnd`, `#managerCannotManageAnotherManager`, `#nobodyChangesOwnRole`, `#coordCannotChangeOwnDepartment` | ✅ |
| R003-10 | CA-01 | T03, T09, T19 | `EmployeeAccessPolicyTest#oneForbiddenFieldForbidsWholeUpdate`; `UpdateEmployeeServiceTest#forbiddenFieldLeavesRecordUnchanged`; `AuthorizationMatrixIT#patchWithOneAllowedAndOneForbiddenFieldChangesNothing` | ✅ |
| R003-10 | CA-02 a CA-04 | T01, T03 | `EmployeeTest#changedFieldsIgnoresEqualValues`, `#changedFieldsComparesStrippedNameAndNormalizedEmail`; `EmployeeAccessPolicyMatrixTest#updateMatrix` | ✅ |
| R003-10 | CA-05 | T03, T09 | `EmployeeAccessPolicyTest#allEqualValuesStillRequireEditPermission`; `UpdateEmployeeServiceTest#noChangesKeepsVersionAndTimestamp`, `#noChangesStillRequiresEditPermission` | ✅ |
| R003-11 | CA-01 | T10, T19 | `DeactivateEmployeeServiceTest#deactivatesActiveEmployee`, `#revokesAllSessionsInSameTransaction`; `AuthorizationMatrixIT#deleteCellsEndToEnd` | ✅ |
| R003-11 | CA-02 | T10, T19 | `DeactivateEmployeeServiceTest#selfDeletionIsForbidden`; `AuthorizationMatrixIT#nobodyDeletesSelf` | ✅ |
| R003-11 | CA-03 | T10, T19 | `DeactivateEmployeeServiceTest#visibleUnmanageableTargetIsForbidden`; `AuthorizationMatrixIT#managerCannotManageAnotherManager` | ✅ |
| R003-11 | CA-04, CA-05 | T10, T19 | `DeactivateEmployeeServiceTest#invisibleTargetIsNotFound`, `#notFoundWhenMissing`, `#notFoundWhenIdFormatInvalid`; `AuthorizationMatrixIT#deleteCellsEndToEnd`, `#coordInOtherDepartmentGets404`, `#adminIdIsNotFoundForEveryRoute` | ✅ |
| R003-12 | CA-01 | T11, T16 | `ReactivateEmployeeServiceTest#reactivatesKeepsIdAndIssuesTemporaryPassword`; `EmployeeControllerCredentialsTest#reactivateReturns200WithTemporaryPasswordAndNoStore` | ✅ |
| R003-12 | CA-02, CA-08 | T21 | `EmployeeOperationsIT#reactivationIssuesNewPasswordAndOldTokensStayRevoked` | ✅ |
| R003-12 | CA-03 | T11, T16 | `ReactivateEmployeeServiceTest#activeManageableTargetIsConflict`; `EmployeeControllerCredentialsTest#reactivateAlreadyActiveReturns409`; `ApiExceptionHandlerTest#alreadyActiveIs409` | ✅ |
| R003-12 | CA-04 | T11 | `ReactivateEmployeeServiceTest#selfIsForbidden` | ✅ |
| R003-12 | CA-05 a CA-07 | T04, T11, T19 | `ReactivateEmployeeServiceTest#activeVisibleUnmanageableIsForbidden`, `#inactiveUnmanageableIsNotFound`, `#missingIsNotFound`; `EmployeeAccessPolicyMatrixTest#reactivateMatrix`; `AuthorizationMatrixIT#reactivateCellsEndToEnd`; `EmployeeControllerCredentialsTest#reactivateForbiddenOrNotFoundHasNoPassword` | ✅ |
| R003-12 | CA-09 | T11, T21 | `ReactivateEmployeeServiceTest#versionConflictBecomesConcurrentUpdate`; `EmployeeOperationsIT#concurrentReactivationYieldsOne200AndOne409` | ✅ |
| R003-13 | CA-01 | T11, T16 | `ResetEmployeePasswordServiceTest#resetsPasswordRequiresChangeAndRevokesAllTargetSessions`; `EmployeeControllerCredentialsTest#passwordResetReturns200WithTemporaryPasswordAndNoStore` | ✅ |
| R003-13 | CA-02, CA-03 | T11, T13, T21 | `EmployeeOperationsIT#passwordResetRevokesTargetSessionsAndKeepsActorSessions`; `SessionPersistenceAdapterIT#passwordResetReasonIsAccepted` | ✅ |
| R003-13 | CA-04 | T11 | `ResetEmployeePasswordServiceTest#selfIsForbidden` | ✅ |
| R003-13 | CA-05 | T04, T11, T19 | `ResetEmployeePasswordServiceTest#unmanageableVisibleIsForbidden`, `#inactiveOrInvisibleIsNotFound`, `#policyDecidesOnLockedTarget`, `#readsTargetWithLockInsideTransaction` (os dois últimos são da correção A1, `cd6fdbf`); `EmployeeAccessPolicyMatrixTest#passwordResetMatrix`; `AuthorizationMatrixIT#passwordResetCellsEndToEnd`; `EmployeeControllerCredentialsTest#passwordResetForbiddenReturns403` | ✅ |
| R003-13 | CA-06 | T02, T11, T21 | `AccountTest#resetPasswordSetsHashRequiresChangeAndClearsLock`; `ResetEmployeePasswordServiceTest#clearsLockAndAttempts`; `EmployeeOperationsIT#passwordResetClearsLock` | ✅ |
| R003-13 | CA-07 | T11, T21 | `ResetEmployeePasswordServiceTest#doesNotTouchActorSessions`; `EmployeeOperationsIT#passwordResetRevokesTargetSessionsAndKeepsActorSessions` | ✅ |
| R003-14 | CA-01 | T21, T22 | `EmployeeOperationsIT#createdEmployeeLogsInWithTemporaryPasswordAndMustChange`, `#reactivationIssuesNewPasswordAndOldTokensStayRevoked`, `#passwordResetRevokesTargetSessionsAndKeepsActorSessions`; fumaça `userapi-smoke-003-2` (login com senha temporária) | ✅ 🔎 |
| R003-14 | CA-02 | T19 | `AuthorizationMatrixIT` (atores com login real, depois da troca de senha) | ✅ |
| R003-14 | CA-03 | T02, T21 | `EmployeeOperationsIT#employeeFromSpec002WithoutPasswordLogsInAfterReset`; `AccountTest#resetPasswordWorksOnAccountWithoutUsablePassword` (fora da fumaça, por decisão registrada na T22) | ✅ |
| R003-15 | CA-01 a CA-03 | T19 | `AuthorizationMatrixIT#roleAndDepartmentChangesApplyToExistingToken` | ✅ |
| R003-15 | CA-04 | T09, T19 | `UpdateEmployeeServiceTest#neverRevokesSessions`; `AuthorizationMatrixIT#roleAndDepartmentChangesApplyToExistingToken` | ✅ |
| R003-16 | CA-01, CA-02 | T07, T19 | `AuthorizationMatrixIT#adminIdIsNotFoundForEveryRoute`; `ActorTest#adminHasNoRoleNorDepartment`; `GetEmployeeServiceTest#sameNotFoundForInvalidMissingInactiveOrInvisible` | ✅ |
| R003-16 | CA-03 | T15 | `UpdateEmployeeRequestTest#roleAdminIsRejected`; `EmployeeControllerPostTest#rejectsMissingOrAdminRole` | ✅ |
| R003-17 | CA-01 | T04 | `EmployeeAccessPolicyMatrixTest` (6 métodos, 266 execuções; esperados digitados do R003-17) | ✅ |
| R003-17 | CA-02 | T19 | `AuthorizationMatrixIT` (`#viewCellsEndToEnd`, `#createCellsEndToEnd`, `#updateCellsEndToEnd`, `#deleteCellsEndToEnd`, `#passwordResetCellsEndToEnd`, `#reactivateCellsEndToEnd`, mais os casos do R003-22; 220 execuções) | ✅ |
| R003-17 | CA-03 | T23 | README, seção "Permissões por cargo", comparada com o R003-17 na T23 | 🔎 |
| R003-18 | CA-01 | T14, T16, T21 | `EmployeeOperationsIT#credentialResponsesUseNoStore`; `EmployeeControllerCredentialsTest#reactivateReturns200WithTemporaryPasswordAndNoStore`, `#passwordResetReturns200WithTemporaryPasswordAndNoStore`; `EmployeeControllerPostTest#createdResponseHasTemporaryPasswordAndNoStore` | ✅ |
| R003-18 | CA-02 | T21 | `EmployeeOperationsIT#logsNeverContainTemporaryPasswordsOrHashes`; busca no log do `verify` (sem prefixo BCrypt) | ✅ 🔎 |
| R003-18 | CA-03 | T06, T14 | `SensitiveToStringTest#temporaryPasswordRecordsAreMasked`, `#temporaryPasswordResponseIsMasked`; `TemporaryPasswordTest#validValueIsKeptAndMasked` | ✅ |
| R003-18 | CA-04 | T21 | `EmployeeOperationsIT#onlyBcryptHashIsStored` | ✅ |
| R003-19 | CA-01 | T14, T16 | `ApiExceptionHandlerTest#policyForbiddenIs403DistinctFromPasswordChange`; `EmployeeControllerPatchTest#forbiddenReturns403Problem`; `AccessDecisionsTest#notVisibleIsNotFoundAndForbiddenIs403` | ✅ |
| R003-19 | CA-02 | T16, T19 | `AuthorizationMatrixIT#notVisibleAndMissingReturnIdenticalProblem`; `EmployeeControllerGetByIdTest#notFoundIsIdenticalForAnyReason` (só o `instance` difere; ver decisão acima) | ✅ |
| R003-19 | CA-03 | T14 | `ApiExceptionHandlerTest#alreadyActiveIs409`, `#conflictIsProblemJson`; `EmployeeControllerPatchTest#conflictReturns409` | ✅ |
| R003-20 | CA-01 | T22 | `docker-compose.yml`: app em `"${APP_PORT:-8080}:8080"` (todas as interfaces); banco em `"127.0.0.1:${DB_HOST_PORT:-5432}:5432"`; fumaça `userapi-smoke-003-2` | 🔎 |
| R003-21 | CA-01 | T18 | `OpenApiDocumentIT#documentsEmployeeOperationsAndTemporaryPassword` | ✅ |
| R003-21 | CA-02 | T23 | README: "Permissões por cargo", "Senha temporária e primeiro acesso"; a autorização não aparece mais como pendente (revisão da T23) | 🔎 |
| R003-22 | CA-01 | T19, T20 | `AuthorizationMatrixIT#coordInOtherDepartmentGets404`, `#coordCannotCreateOrPromoteCoord`, `#managerCannotManageAnotherManager`, `#nobodyChangesOwnRole`, `#nobodyDeletesSelf`, `#coordCannotChangeOwnDepartment`, `#patchWithOneAllowedAndOneForbiddenFieldChangesNothing`, `#roleAndDepartmentChangesApplyToExistingToken`; `ListingScopeIT#paginationDoesNotLeakHiddenRecords` | ✅ |
| R003-22 | CA-02 | T25 | Busca por `org.springframework` nos testes de `domain` e `application`: nenhum arquivo | 🔎 |

### Testes existentes alterados (tabela de impacto do design; sem remover asserções)
- `AccountTest#newEmployeeAccountHasAllFieldsAndNoUsablePassword` → `#newEmployeeAccountHasTemporaryPasswordAndRequiresChange`. O caso "sem senha utilizável" passou a usar `Account.restore`.
- `EmployeeAccountIT#everyCreatedEmployeeHasEmployeeAccountWithoutUsablePassword` → `#everyCreatedEmployeeHasEmployeeAccountWithTemporaryPassword`, que confere o hash BCrypt e a troca obrigatória.
- `EmployeeAccountIT`: `password_hash` nulo trocado por hash BCrypt; `failedAttempts` conferido depois do login.
- `UserApiApplicationIT#createListAndDeactivateEndToEnd`: `password_hash` nulo trocado por hash BCrypt.
- `UnknownRouteTest` e `UserApiApplicationIT`: o 405 passou de `GET` para `PUT`. Métodos renomeados para `UnknownRouteTest#putOnEmployeeRouteReturnsOurMethodNotAllowed` e `UserApiApplicationIT#putOnEmployeeRouteReturnsOurMethodNotAllowedEndToEnd`.
- Sete `@WebMvcTest` ganharam mocks dos casos de uso novos; o `POST` passou a esperar `temporaryPassword` e `no-store`.
- `EmployeePersistenceAdapterTest` e `EmployeePersistenceAdapterIT` buscam com o alcance do `ADMIN`.
- `MigrationUpgradeIT` passou a fixar o alvo do Flyway (`target("1")` e depois `target("3")`, aplicando V2 e V3 sobre a V1). Depois disso, confere que a aplicação completa chega às versões 1 a 5.
- `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate`: versões 1 a 4 na 003 (1 a 5 depois da 004).
- `SessionTest#revocationReasonsOfThisSpec` ganhou `PASSWORD_RESET`.
- Testes de adaptador e de application que usavam a fábrica antiga passaram a `Account.restore` sem senha, com as mesmas asserções.
- `UpdateEmployeeRequest` virou classe (record + `Nulls.FAIL`); o design foi ajustado.

### Nomes do design que diferem do código
| Design / tasks | Código | Observação |
|---|---|---|
| `UserApiApplicationIT#getOnDeleteOnlyRouteReturnsOurMethodNotAllowedEndToEnd` | `#putOnEmployeeRouteReturnsOurMethodNotAllowedEndToEnd` | Renomeação prevista no próprio design |
| `MigrationFilesTest#v3IsUnchangedSince<commit da V3>` (T12) | `#v3IsUnchangedSince865e3c0` | Marcador preenchido com o commit real |
| `EmployeeAccessPolicyTest#listingScopeAgreesWithViewAndManage` "todas as combinações" | Mesmo nome (1 método) | Sem divergência de nome |

## Revisões
| Revisor | Bloqueantes | Sugestões | Situação |
|---|---|---|---|
| code-reviewer (`.review/fase3-main.diff`, `221f0c0..3f3843a`: `src/main`, Docker, CI e `pom.xml`) | 0 | Ver destino abaixo | Concluída em 01/12/2026 |
| security-reviewer (mesmo diff) | 0 | S1, S2 e riscos residuais | S1 corrigida em `cd6fdbf` (decisão do usuário: A1), com teste antes |
| code-reviewer + security-reviewer (2ª revisão, delta `3f3843a..86ca021`) | 0 | E1 (deadlock entre reativação e redefinição), E2 (demo em todas as interfaces), E3 (log do 500 sem pilha, constantes duplicadas, Javadoc, regra do ArchUnit do demo) | Corrigidas em `4629002` (decisão do usuário em 01/12/2026). O E3.4 (`catch` do conversor) foi mantido por decisão do usuário |

### Destino das sugestões
| Origem | Sugestão | Destino |
|---|---|---|
| security-reviewer S1 | Corrida na redefinição de senha: alvo lido sem trava, decisão da política podia valer sobre estado velho (PATCH ou exclusão simultâneos) | Corrigida em `cd6fdbf` (A1). `EmployeeRepository#findByIdForUpdate` (`PESSIMISTIC_WRITE`) dentro da transação do `ResetEmployeePasswordService`, e a política é checada de novo com o alvo travado. Testes: `ResetEmployeePasswordServiceTest#readsTargetWithLockInsideTransaction`, `#policyDecidesOnLockedTarget`; `EmployeePersistenceAdapterIT#findByIdForUpdateLocksRow`, `#findByIdForUpdateRequiresTransaction`, `#findByIdForUpdateOfUnknownIsEmpty`. Os testes de A1 e B1, escritos antes da correção, deram 7 falhas no total |
| 2ª revisão E1 | A reativação travava conta → funcionário e a redefinição (A1), funcionário → conta: deadlock raro possível, com 500 | Corrigida em `4629002`: a reativação usa primeiro o `findByIdForUpdate` do funcionário (design atualizado). Testes: `ReactivateEmployeeServiceTest#readsTargetWithLockInsideTransaction` e `EmployeeOperationsIT#concurrentReactivationAndPasswordResetNeverReturn500`. **Evidência fraca:** esse IT **não falhou antes da correção** (o deadlock não se reproduziu no teste) e serve só como regressão. A correção se apoia na análise da ordem das travas |
| security-reviewer S2 | Banco fora no conversor JWT | Corrigida em `cd6fdbf` (B1); ver `002/verification.md` |
| code-reviewer | Ciclo entre `application.account` e `application.employee` | Melhoria futura |
| code-reviewer | `DomainException` em `domain.employee` (usada por outros subdomínios) | Melhoria futura |
| code-reviewer | `isHolderActive` duplicado | Melhoria futura |
| code-reviewer | Textos do 401 duplicados | Melhoria futura |
| code-reviewer | `Session#revoke` e `ListingScope#isEmpty` sem uso no código principal | Melhoria futura |
| code-reviewer | Anotações redundantes em `UpdateEmployeeRequest` | Melhoria futura |
| code-reviewer | Javadoc longo | Melhoria futura |
| code-reviewer | Mapeamento repetido em `EmployeeWithTemporaryPasswordResponse` | Melhoria futura |
| security-reviewer | Riscos residuais: enumeração de e-mail pelo 409; login sem limite de taxa; actions fixadas pela tag; Swagger público | Registrados em "Limitações conhecidas" do README (conferido) |

## Pendências
- `AI_USAGE.md` da T25 fica com o orquestrador.
- As correções A1/B1 (`cd6fdbf`) passaram pela 2ª revisão (delta `3f3843a..86ca021`), sem bloqueantes. Os achados E1–E3 foram corrigidos em `4629002`, que ainda não teve revisão formal nem CI.
- Limitação mantida no README: reativação ou redefinição de funcionário sem conta (bancos anteriores à 002) responde 500, sem gravar nada (`EmployeeOperationsIT#employeeWithoutAccountFailsWithoutChanges`).
- Regras novas do ArchUnit (`authorizationPolicyDependsOnlyOnDomainAndJdk`, `adaptersAndInfrastructureDoNotReadActorRoleOrDepartment`, `onlyApplicationUsesAuthorizationPolicy`) não foram testadas contra uma violação real (registro do lote 1).
- CI de `86ca021` verde (run `46662881514`). Push de `4629002` pendente.
