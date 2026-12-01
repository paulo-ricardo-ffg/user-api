# 002 — Contas de acesso e autenticação (Fase 3): verificação

- **Data:** 01/12/2026
- **Commit verificado:** `86ca021` (branch `feat/fase-3-seguranca`), árvore limpa em `src/`.
- **Comando executado:** `.\mvnw.cmd -q clean verify`, no PowerShell 5.1, com o Docker Desktop ligado (`$env:PATH` com `...\DockerDesktop\resources\bin` só no comando); PostgreSQL 17 real via Testcontainers.
- **Resultado:** código de saída **0**.
  - Surefire (unitários, web e ArchUnit): **1225 testes em 86 classes, 0 falhas, 0 erros, 0 ignorados** (soma de `target/surefire-reports/TEST-*.xml`).
  - Failsafe (`*IT`): **420 testes em 19 classes, 0 falhas, 0 erros, 0 ignorados** (soma de `target/failsafe-reports/TEST-*.xml`).
  - ArchUnit: 17 regras, todas verdes; `webSecurityDoesNotDependOnOutboundAdapters` sem `allowEmptyShould` (pendência da T04 resolvida na T16).
  - Cobertura de linhas (`target/site/jacoco/jacoco.csv`, unitários + `*IT`, metas da spec 005 verificadas no mesmo `verify`): `domain` **97,61%** (530/543); `application` **99,53%** (634/637); `adapter` 97,91% (701/716); `infrastructure` 97,62% (164/168); total **98,21%** (2030/2067).
  - Log do `verify` (7013 linhas): nenhuma ocorrência de `BEGIN PRIVATE KEY` nem de prefixo BCrypt (`$2a$`, `$2b$`, `$2y$`).
- **Migrations commitadas inalteradas** (`git diff --quiet --exit-code <commit> -- <arquivo>`, código 0 em todas; cada arquivo tem um único commit no histórico):
  - `V1__create_departments_and_employees.sql` desde `07728c8`: 0.
  - `V2__create_accounts_and_sessions.sql` desde `06577f6`: 0.
  - `V3__fix_accounts_employee_link_check.sql` desde `865e3c0`: 0.
- **Segredos no repositório:** busca por `BEGIN (RSA |EC )?PRIVATE KEY` fora de `target/`: só `StartupFailureIT.java`, que monta um PEM a partir de chave fraca gerada no próprio teste. `.env.example` só com marcadores (`<cole-aqui-a-chave-privada-rsa-pkcs8-em-base64>`, `<defina-uma-senha-de-12-a-64-caracteres>`). `application.yaml`: `private-key: ${APP_SECURITY_JWT_PRIVATE_KEY}` sem valor padrão; `initial-password: ${APP_SECURITY_ADMIN_INITIAL_PASSWORD:}` (vazio). `docker-compose.yml`: chave obrigatória com `:?`.
- **Fumaça e documentação (T26–T27, 30/11/2026, registro em `docs/memory/current-state.md`):** fumaça `userapi-smoke-f3-2`: **103 OK, 0 falhas**; Insomnia: **34/34** requisições contra o Compose; exemplos do README executados. Depois, com a spec 003, a fumaça `userapi-smoke-003-2` deu **163 OK, 0 falhas** e o Insomnia **44/44** (ver `003/verification.md`). Importação no aplicativo Insomnia não conferida (aplicativo não instalado).

Legenda: ✅ passou (teste automatizado no `verify` acima); 🔎 conferido por inspeção, fumaça ou revisão (registro indicado).

| Requisito | Critério | Tarefa | Teste / evidência | Resultado |
|---|---|---|---|---|
| R002-01 | CA-01 | T02, T13 | `AccountTest#newEmployeeAccountHasTemporaryPasswordAndRequiresChange` (substituiu `#newEmployeeAccountHasAllFieldsAndNoUsablePassword` na 003), `#newAdminRequiresPasswordChange`, `#restoreKeepsState`; `AccountJpaMapperTest#roundTripKeepsAllFields`, `#roundTripWithoutPasswordOrLock` | ✅ |
| R002-01 | CA-02 | T02 | `AccountTest#hasNoPublicSetters`, `#instanceFieldsArePrivate` (equivalentes de `#stateChangesOnlyThroughIntentMethods`, citado no design) | ✅ |
| R002-01 | CA-03 | T04 | `ArchitectureTest#domainDoesNotDependOnFrameworks`, `#domainDoesNotDependOnSecurityOrJwtLibraries`, `#applicationDoesNotDependOnSecurityOrJwtLibraries` | ✅ |
| R002-02 | CA-01 | T23 | `EmployeeAccountIT#everyCreatedEmployeeHasEmployeeAccountWithTemporaryPassword` (renomeado na 003; antes `#...WithoutUsablePassword`) | ✅ |
| R002-02 | CA-02 | T11, T23 | `RegisterEmployeeServiceTest#savesEmployeeAndAccountInSameTransaction`, `#accountInsertFailureRollsBackEmployee`. A parte "sem senha utilizável" foi substituída pelo R003-07 (senha temporária); a conta sem senha da 002 continua coberta por `AccountTest#resetPasswordWorksOnAccountWithoutUsablePassword` e `EmployeeOperationsIT#employeeFromSpec002WithoutPasswordLogsInAfterReset` | ✅ |
| R002-02 | CA-03 | T23 | `EmployeeAccountIT#adminIsNeverListed` | ✅ |
| R002-02 | CA-04 | T23 | `EmployeeAccountIT#deleteWithAdminIdReturns404AndKeepsAdmin` | ✅ |
| R002-03 | CA-01 | T11, T23 | `RegisterEmployeeServiceTest#retriesWhenGeneratedIdBelongsToAnyAccount`; `EmployeeAccountIT#generatorReturningAdminIdGetsAnotherId` | ✅ |
| R002-03 | CA-02 | T13, T14 | `AccountPersistenceAdapterIT#duplicateIdIsRejectedByPrimaryKey`, `#duplicateIdInsertedDirectlyViolatesPkAccounts`; `AccountPersistenceAdapterTest#primaryKeyViolationBecomesAccountIdAlreadyExists` | ✅ |
| R002-03 | CA-03 | T11 | `RegisterEmployeeServiceTest#retriesWhenGeneratedIdExists`, `#retriesWhenGeneratedIdBelongsToAnyAccount`, `#retriesWhenAccountPrimaryKeyCollides`, `#failsAfterTenAccountPrimaryKeyCollisions` | ✅ |
| R002-04 | CA-01 | T12, T29 | `MigrationFilesTest#v1IsUnchangedSinceCommit07728c8`; `git diff --exit-code 07728c8 -- .../V1__create_departments_and_employees.sql` → 0 | ✅ 🔎 |
| R002-04 | CA-02 | T12, T14 | `MigrationUpgradeIT#appliesOnlyV2OverExistingV1AndCreatesNoAccounts` (desde a 003, com alvo fixo `"3"`: sobre a V1 aplica só as V2 e V3, de esquema, sem criar contas); `MigrationFilesTest#v2HasNoInsert`, `#v3HasNoInsert`, `#noMigrationInsertsEmployeesOrAccounts` | ✅ |
| R002-04 | CA-03 | T23 | `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate` (hoje com as versões 1 a 5) | ✅ |
| R002-05 | CA-01 | T17, T19 | `AuthControllerTest#loginReturnsTokensWithNoStoreAndNoCookie`; `AuthenticationFlowIT#loginReturnsTokensAndCreatesSession` | ✅ |
| R002-05 | CA-02 | T17, T19 | `AuthControllerTest#loginReturnsTokensWithNoStoreAndNoCookie`; `AuthenticationFlowIT#noSessionCookieIsEverSet` | ✅ |
| R002-05 | CA-03 | T17 | `AuthControllerTest#invalidLoginBodyReturns400`, `#missingLoginFieldsAreReportedByName`; `DuplicateJsonKeyWebTest#duplicatePasswordOnLoginIs400WithoutAttemptOrEcho` (005) | ✅ |
| R002-05 | CA-04 | T06, T19 | `LoginServiceTest#successOpensSessionAndResetsAttempts`; `AuthenticationFlowIT#loginReturnsTokensAndCreatesSession` | ✅ |
| R002-06 | CA-01, CA-02 | T06, T17, T19 | `LoginServiceTest#everyFailureCaseThrowsSameException`; `AuthControllerTest#loginFailuresAreIdentical`; `AuthenticationFlowIT#loginFailuresAreIdenticalEndToEnd` | ✅ |
| R002-06 | CA-03 | T06, T15 | `LoginServiceTest#unknownOrInvalidIdRunsDummyVerification`, `#lockedInactiveOrPasswordlessRunsDummyVerification`; `BCryptPasswordHasherTest#dummyVerificationNeverMatches` | ✅ |
| R002-06 | CA-04 | T06 | `LoginServiceTest#passwordOutsidePolicyCountsAsWrong`, `#everyFailureCaseThrowsSameException` | ✅ |
| R002-07 | CA-01 | T06, T15 | `JwtAccessTokenIssuerTest#issuesRs256WithIssuerSubjectSessionAndExpiry`, `#hasNoRoleOrDepartmentClaims`; `LoginServiceTest#accessTokenExpiryComesFromSession` | ✅ |
| R002-07 | CA-02 | T03, T07, T19 | `SessionTest#accessTokenExpiryNeverExceedsSessionEnd`; `RefreshSessionServiceTest#newAccessTokenNeverExceedsSessionEnd`; `AuthenticationFlowIT#refreshNearSessionEndCapsAccessTokenExpiry` | ✅ |
| R002-07 | CA-03 | T15, T19 | `JwtDecoderTest#rejectsExpiredTamperedOtherKeyNoneHmacAndOtherIssuer`, `#usesInjectedClockWithoutSkew`; `AuthenticationFlowIT#expiredAccessTokenReturns401` | ✅ |
| R002-07 | CA-04 | T15, T16 | `JwtDecoderTest#rejectsExpiredTamperedOtherKeyNoneHmacAndOtherIssuer`; `SecurityRulesWebTest#invalidOrNonJwtBearerReturns401Problem` | ✅ |
| R002-07 | CA-05 | T16 | `SecurityRulesWebTest#invalidOrNonJwtBearerReturns401Problem` | ✅ |
| R002-08 | CA-01 | T15, T22 | `RsaPrivateKeyLoaderTest#blankFailsNamingVariable`; `StartupFailureIT#failsWithoutJwtPrivateKeyNamingTheVariable` (texto "não contém uma chave privada RSA PKCS#8 válida", cita a variável e não o valor; decisão do usuário em 30/11/2026) | ✅ |
| R002-08 | CA-02 | T18, T25, T29 | Inspeção acima: `application.yaml` sem valor padrão, `.env.example` com marcador, Compose com `:?`; busca por marcadores de chave privada só acha o PEM gerado em `StartupFailureIT`; chaves de teste geradas por `TestJwtKeys` (`KeyPairGenerator`) | 🔎 |
| R002-08 | CA-03 | T15, T22 | `RsaPrivateKeyLoaderTest#garbageOrEcKeyFailsWithoutEchoingInput`, `#keyBelow2048BitsFails`; `StartupFailureIT#failsWithWeakOrInvalidKeyWithoutPrintingIt` | ✅ |
| R002-08 | CA-04 | T27 | README, seção "Chave do JWT (desenvolvimento)": gera o par em pasta fora do repositório, sem trazer chave | 🔎 |
| R002-09 | CA-01 | T15, T19 | `SecureRandomRefreshTokenGeneratorTest#generates43CharBase64UrlDistinctValues`; `AuthenticationFlowIT#refreshTokenIsOpaqueAndOnlyItsHashIsStored` | ✅ |
| R002-09 | CA-02 | T03, T19 | `RefreshTokenHashTest#matchesKnownSha256Vector`, `#isSixtyFourLowercaseHex`; `AuthenticationFlowIT#refreshTokenIsOpaqueAndOnlyItsHashIsStored` | ✅ |
| R002-10 | CA-01 | T07, T17, T19 | `RefreshSessionServiceTest#rotatesAndMarksOldTokenUsed`; `AuthControllerTest#refreshReturnsNewTokensWithNoStore`; `AuthenticationFlowIT#refreshRotatesTokens` | ✅ |
| R002-10 | CA-02 | T07, T17, T19 | `RefreshSessionServiceTest#unknownTokenIsInvalid`, `#expiredOrRevokedSessionIsInvalid`; `AuthControllerTest#refreshInvalidReturns401`, `#invalidRefreshBodyReturns400`; `AuthenticationFlowIT#refreshRejectsUnknownRevokedOrExpired` | ✅ |
| R002-10 | CA-03 | T07, T19 | `RefreshSessionServiceTest#inactiveAccountIsInvalid`; `AuthenticationFlowIT#refreshRejectedForInactiveAccount` | ✅ |
| R002-10 | CA-04 | T19 | `AuthenticationFlowIT#refreshRotatesTokens`, `#rotationDoesNotExtendSession` | ✅ |
| R002-11 | CA-01 | T03, T19 | `SessionTest#expiresFourHoursAfterLogin`, `#activeAt135959AndNotAt140000`; `AuthenticationFlowIT#rotationDoesNotExtendSession` | ✅ |
| R002-11 | CA-02 | T19 | `AuthenticationFlowIT#refreshOneSecondBeforeEndSucceeds` | ✅ |
| R002-11 | CA-03 | T08, T19 | `AuthenticationFlowIT#accessTokenOfExpiredSessionIsRejected`; `LoadAuthenticatedUserServiceTest#emptyForRevokedOrExpiredSession` | ✅ |
| R002-12 | CA-01 a CA-04 | T07, T19 | `RefreshSessionServiceTest#reusedTokenRevokesSession`, `#revocationIsPersistedBeforeException`; `AuthenticationFlowIT#reusedRefreshRevokesOnlyThatSession` (R1 revoga a sessão; R2 e o access token dela → 401; outra sessão da conta continua válida) | ✅ |
| R002-13 | CA-01 | T14, T21 | `RefreshConcurrencyIT#concurrentRefreshYieldsAtMostOneSuccessAndRevokesSession` (5 execuções); `SessionPersistenceAdapterIT#markUsedSucceedsOnlyOnceAcrossConcurrentTransactions`, `#markUsedBurstHasExactlyOneWinner`. O teste confere "no máximo um 200"; não registra quantas rodadas tiveram vencedora | ✅ |
| R002-13 | CA-02 | T07, T21 | `RefreshSessionServiceTest#losingConcurrentRotationRevokesSession`; `RefreshConcurrencyIT#concurrentRefreshYieldsAtMostOneSuccessAndRevokesSession` (tokens da vencedora recebem 401) | ✅ |
| R002-13 | CA-03 | T14, T21 | `SessionPersistenceAdapterIT#secondCurrentTokenForSessionIsRejected`; `RefreshConcurrencyIT#concurrentRefreshYieldsAtMostOneSuccessAndRevokesSession` | ✅ |
| R002-14 | CA-01 | T08, T19 | `LoadAuthenticatedUserServiceTest#emptyForInactiveOrMissingEmployee`; `AuthenticationFlowIT#deletedEmployeeTokenIsRejected` | ✅ |
| R002-14 | CA-02 | T08, T16, T19, T20 | `LoadAuthenticatedUserServiceTest#emptyForRevokedOrExpiredSession`, `#emptyForSessionOfAnotherAccount`; `SecurityRulesWebTest#tokenOfRevokedSessionReturns401`; `AuthenticationFlowIT#logoutRevokesOnlyThatSession`, `#reusedRefreshRevokesOnlyThatSession`; `PasswordAndLockoutIT#changePasswordRevokesAllSessions` | ✅ |
| R002-14 | CA-03 | T08, T19 | `LoadAuthenticatedUserServiceTest#readsRoleAndDepartmentFromEmployee`, `#adminHasNoRoleNorDepartment`; `AuthenticationFlowIT#roleAndDepartmentAreReadFromDatabase` | ✅ |
| R002-14 | CA-04 | T16, T19 | `AuthenticatedUserJwtConverterTest#ignoresRoleAndDepartmentClaims`; `AuthenticationFlowIT#forgedClaimsAreIgnored` | ✅ |
| R002-15 | CA-01 | T08, T17 | `LogoutServiceTest#revokesOnlyCurrentSession`; `AuthControllerTest#logoutReturns204`, `#logoutIgnoresBody` | ✅ |
| R002-15 | CA-02, CA-03 | T19 | `AuthenticationFlowIT#logoutRevokesOnlyThatSession` | ✅ |
| R002-15 | CA-04 | T08, T19 | `LogoutServiceTest#revokesOnlyCurrentSession`; `AuthenticationFlowIT#logoutRevokesOnlyThatSession` | ✅ |
| R002-15 | CA-05 | T16 | `SecurityRulesWebTest#logoutWithoutValidTokenReturns401`, `#tokenOfRevokedSessionReturns401`; `LogoutServiceTest#rejectsNullUser` | ✅ |
| R002-15 | CA-06 | T08, T16 | `SecurityRulesWebTest#passwordChangeRequiredCanLogoutAndChangePassword`; `LogoutServiceTest#worksWithPasswordChangeRequired` | ✅ |
| R002-16 | CA-01 | T09, T17, T20 | `ChangePasswordServiceTest#changesHashClearsFlagAndRevokesAllSessions`; `AuthControllerTest#changePasswordReturns204`; `PasswordAndLockoutIT#changePasswordRevokesAllSessions` | ✅ |
| R002-16 | CA-02 | T09, T20 | `ChangePasswordServiceTest#changesHashClearsFlagAndRevokesAllSessions`; `PasswordAndLockoutIT#changePasswordRevokesAllSessions` | ✅ |
| R002-16 | CA-03 | T20 | `PasswordAndLockoutIT#oldPasswordFailsNewPasswordWorks` | ✅ |
| R002-16 | CA-04 | T09, T17, T20 | `ChangePasswordServiceTest#wrongCurrentPasswordCountsAndCanLock`, `#currentPasswordOutsidePolicyCountsWithoutRealVerification`; `AuthControllerTest#changePasswordWrongCurrentReturns400OnCurrentPassword`; `PasswordAndLockoutIT#changePasswordErrorsCountTowardsLock` | ✅ |
| R002-16 | CA-05 | T09, T17, T20 | `ChangePasswordServiceTest#rejectsNewPasswordOutsidePolicy`; `AuthControllerTest#changePasswordInvalidNewReturns400OnNewPassword`; `PasswordAndLockoutIT#passwordRulesEndToEnd` | ✅ |
| R002-16 | CA-06 | T09, T20 | `ChangePasswordServiceTest#worksForAdmin`; `PasswordAndLockoutIT#adminChangesPassword` | ✅ |
| R002-16 | CA-07 | T09, T17 | `AuthControllerTest#changePasswordWithoutTokenReturns401`, `#changePasswordWithSessionNoLongerValidReturns401`; `ChangePasswordServiceTest#invalidSessionIsRejected`, `#lockedOrPasswordlessAccountIsRejectedAsInvalidSession` | ✅ |
| R002-16 | CA-08 | T09 | `ChangePasswordServiceTest#deletedEmployeeIsRejectedAsInvalidSession`, `#adminSkipsEmployeeCheck` | ✅ |
| R002-17 | CA-01 | T11, T19 | `DeactivateEmployeeServiceTest#revokesAllSessionsInSameTransaction`; `AuthenticationFlowIT#deletingEmployeeRevokesAllSessionsAndBlocksLogin` | ✅ |
| R002-17 | CA-02 | T19 | `AuthenticationFlowIT#deletingEmployeeRevokesAllSessionsAndBlocksLogin` | ✅ |
| R002-18 | CA-01 | T01, T17, T20 | `PasswordPolicyTest#rejectsElevenAndSixtyFiveCodePoints`; `ValidPasswordValidatorTest#rejectsElevenCharacters`, `#rejectsSixtyFiveCharacters`; `PasswordAndLockoutIT#passwordRulesEndToEnd` | ✅ |
| R002-18 | CA-02 | T01, T17 | `PasswordPolicyTest#acceptsTwelveAndSixtyFourAscii`; `ValidPasswordValidatorTest#acceptsLengthsWithinRules`; `AuthControllerTest#changePasswordAcceptsBoundaryLengths` | ✅ |
| R002-18 | CA-03 | T01, T17 | `PasswordPolicyTest#rejectsMoreThanSeventyTwoBytesWithinSixtyFourChars`, `#countsEmojiAsOneCharacter`; `ValidPasswordValidatorTest#rejectsMoreThanSeventyTwoBytes`, `#acceptsExactlySeventyTwoBytesAndCountsCodePoints` | ✅ |
| R002-18 | CA-04 | T09, T17 | `ChangePasswordServiceTest#rejectsNewPasswordEqualToCurrent`; `AuthControllerTest#changePasswordSameAsCurrentReturns400OnNewPassword` | ✅ |
| R002-18 | CA-05 | T15, T20 | `BCryptPasswordHasherTest#producesBcryptHashOfSixtyChars`; `PasswordAndLockoutIT#storedPasswordIsBcryptHash` | ✅ |
| R002-19 | CA-01 | T16, T20 | `SecurityRulesWebTest#passwordChangeRequiredGets403OnEmployeeRoutes`, `#newEmployeeRoutesRequireAuthenticationAndPasswordOk` (rotas da 003); `PasswordAndLockoutIT#mandatoryChangeFlow` | ✅ |
| R002-19 | CA-02 | T16 | `SecurityRulesWebTest#passwordChangeRequiredCanLogoutAndChangePassword` | ✅ |
| R002-19 | CA-03 | T20 | `PasswordAndLockoutIT#mandatoryChangeFlow` | ✅ |
| R002-19 | CA-04 | T07, T17 | `RefreshSessionServiceTest#refreshWithRequiredChangeIsForbiddenWithoutRotation`; `AuthControllerTest#refreshDuringRequiredChangeReturns403` | ✅ |
| R002-19 | CA-05 | T17, T20 | `PasswordAndLockoutIT#mandatoryChangeFlow`; `AuthControllerTest#loginInformsPasswordChangeRequired` | ✅ |
| R002-20 | CA-01 | T02, T06, T20 | `AccountTest#fifthFailureLocksForFifteenMinutesAndResetsCount`; `LoginServiceTest#fifthFailureLocksAndRevokesAllSessions`, `#failureIsPersistedBeforeException`; `PasswordAndLockoutIT#lockoutLifecycle` | ✅ |
| R002-20 | CA-02 | T02, T06, T20 | `AccountTest#lockedAccountIsNotEligible`; `LoginServiceTest#lockedAccountIsNotVerifiedNorCounted`; `PasswordAndLockoutIT#lockoutLifecycle` | ✅ |
| R002-20 | CA-03 | T02, T20 | `AccountTest#lockEndsAtFifteenMinutes`; `PasswordAndLockoutIT#lockoutLifecycle` (login às 10:15:00) | ✅ |
| R002-20 | CA-04 | T09, T20 | `ChangePasswordServiceTest#wrongCurrentPasswordCountsAndCanLock`; `PasswordAndLockoutIT#changePasswordErrorsCountTowardsLock` | ✅ |
| R002-20 | CA-05 | T02, T06, T20 | `AccountTest#successResetsCount`, `#changePasswordClearsFlagCountAndLock`; `LoginServiceTest#successOpensSessionAndResetsAttempts`; `PasswordAndLockoutIT#successfulChangeResetsAttempts` (teste extra, fora da matriz do design) | ✅ |
| R002-20 | CA-06 | T14, T20 | `PasswordAndLockoutIT#concurrentWrongAttemptsAreAllCounted`; `AccountPersistenceAdapterIT#forUpdateSerializesConcurrentTransactions` | ✅ |
| R002-20 | CA-07 | T06, T20 | `LoginServiceTest#lockedAccountIsNotVerifiedNorCounted`; `PasswordAndLockoutIT#lockoutLifecycle` (10:05:00 e 10:10:00 sem contar) | ✅ |
| R002-20 | CA-08 | T02, T20 | `AccountTest#fifthFailureLocksForFifteenMinutesAndResetsCount`; `PasswordAndLockoutIT#lockoutLifecycle`, `#fourErrorsAfterLockEndDoNotLockAgain` (teste extra, fora da matriz do design) | ✅ |
| R002-20 | CA-09 | T06, T09, T20 | `LoginServiceTest#fifthFailureLocksAndRevokesAllSessions`; `ChangePasswordServiceTest#lockFromChangeRevokesAllSessions`; `PasswordAndLockoutIT#lockRevokesAllSessions` | ✅ |
| R002-20 | CA-10 | T20 | `PasswordAndLockoutIT#responsesHaveNoLockWarning` | ✅ |
| R002-21 | CA-01 | T10, T22 | `CreateFirstAdminServiceTest#createsAdminWithChangeRequired`, `#skipsIdsUsedByAccountsOrEmployees`, `#failsAfterTenCollisions`; `FirstAdminBootstrapIT#adminCreatedOnStartupCanLoginAndMustChangePassword`; `UserApiApplicationIT#firstAdminIsCreatedOnStartup` | ✅ |
| R002-21 | CA-02 | T18, T22 | `FirstAdminInitializerTest#logsIdNeverPassword`; `FirstAdminBootstrapIT#logShowsIdNeverPasswordOrHash` | ✅ |
| R002-21 | CA-03 | T10, T18, T22 | `CreateFirstAdminServiceTest#doesNothingWhenAdminExists`; `FirstAdminInitializerTest#logsNothingWhenAdminExists`; `FirstAdminBootstrapIT#restartKeepsExistingAdmin` | ✅ |
| R002-21 | CA-04 | T10, T14, T22 | `CreateFirstAdminServiceTest#acquiresLockBeforeChecking`; `AccountPersistenceAdapterIT#advisoryLockSerializesBootstrap`; `FirstAdminBootstrapIT#concurrentBootstrapCreatesSingleAdmin` | ✅ |
| R002-21 | CA-05 | T22, T26 | `FirstAdminBootstrapIT#adminCreatedOnStartupCanLoginAndMustChangePassword`; fumaça `userapi-smoke-f3-2` (login do `ADMIN` com a senha inicial, troca obrigatória) | ✅ 🔎 |
| R002-21 | CA-06 | T10, T22 | `CreateFirstAdminServiceTest#missingOrBlankPasswordFailsNamingVariable`, `#invalidPasswordFailsNamingRuleWithoutValue`; `StartupFailureIT#failsWithoutInitialPasswordWhenNoAdmin`, `#failsWithInvalidInitialPasswordNamingTheRule` | ✅ |
| R002-21 | CA-07 | T25, T29 | Inspeção do `.env.example` (`APP_SECURITY_ADMIN_INITIAL_PASSWORD=<defina-uma-senha-de-12-a-64-caracteres>`) e do `application.yaml` (padrão vazio) | 🔎 |
| R002-21 | CA-08 | T10 | `CreateFirstAdminServiceTest#retriesInNewTransactionWhenAccountIdCollides`, `#failsAfterThreeCollidingTransactions`, `#retryReturnsEmptyWhenAnotherInstanceCreatedAdmin`, `#otherFailuresAreNotRetried` | ✅ |
| R002-22 | CA-01 | T16, T23 | `SecurityRulesWebTest#employeeRoutesWithoutTokenReturn401Problem`, `#unknownRouteWithoutTokenReturns401`; `UserApiApplicationIT#employeeRoutesWithoutTokenReturn401EndToEnd`, `#unknownRouteAndWrongMethodWithoutTokenReturn401EndToEnd` (os dois `*EndToEnd` foram acrescentados na T23, fora da matriz do design) | ✅ |
| R002-22 | CA-02 | T16 | `SecurityRulesWebTest#loginAndRefreshArePublicEvenWithExpiredAuthorizationHeader`; `PublicAuthRoutesBearerTokenResolverTest#ignoresHeaderOnPublicPostRoutes` | ✅ |
| R002-22 | CA-03 | T16, T24 | `OpenApiDocumentIT#swaggerAndApiDocsArePublic`, `#swaggerUiEntryPointIsPublic`; `SecurityRulesWebTest#swaggerRoutesAreNotBlockedByTheChain` | ✅ |
| R002-22 | CA-04 | T16, T19 | `SecurityRulesWebTest#noSessionOrCookieIsCreated`; `AuthenticationFlowIT#noSessionCookieIsEverSet` | ✅ |
| R002-22 | CA-05 | T16, T23 | `SecurityRulesWebTest#validTokenWithoutRequiredChangeReachesEmployeeRoutes`; `UserApiApplicationIT#createListAndDeactivateEndToEnd` (com `ADMIN`). Desde a 003, contas `EMPLOYEE` seguem a matriz do R003-17 | ✅ |
| R002-23 | CA-01 | T17, T19 | `AuthControllerTest#loginAndRefreshUseNoStore`, `#refreshReturnsNewTokensWithNoStore`; `AuthenticationFlowIT#loginReturnsTokensAndCreatesSession` | ✅ |
| R002-24 | CA-01 | T16, T17 | `SecurityRulesWebTest#authErrorsAreProblemJsonWithoutInternals`, `#firewallRejectionIsBadRequestProblem`, `#infrastructureFailureDuringAuthenticationReturns500Problem` (correção B1, `cd6fdbf`); `ProblemDetailAuthenticationEntryPointTest#authenticationServiceExceptionReturns500Problem`, `#credentialFailureStillReturns401`; `AuthenticatedUserJwtConverterTest#infrastructureFailureBecomesAuthenticationServiceException`; testes de erro do `AuthControllerTest` | ✅ |
| R002-24 | CA-02 | T19, T20, T22 | `AuthenticationFlowIT#logsNeverContainSecrets` (inclui ausência de "Using generated security password"); `PasswordAndLockoutIT#logsNeverContainSecrets`; `FirstAdminBootstrapIT#logShowsIdNeverPasswordOrHash`; busca no log do `verify` acima | ✅ 🔎 |
| R002-24 | CA-03 | T05, T15, T17, T18 | `SensitiveToStringTest#applicationRecordsMaskPasswordsAndTokens`, `#propertiesMaskSecrets`, `#webRecordsMaskSecrets`, `#adminPropertiesMaskPassword`; `PasswordHashTest#toStringIsMasked`; `RefreshTokenHashTest#toStringIsMasked`; `AccountTest#toStringHidesHash`; `AccountJpaMapperTest#entityToStringHidesHash` | ✅ |
| R002-25 | CA-01 | T28 | `docs/adr/0002-tokens-no-corpo-da-resposta.md` (aceito em 29/11/2026) | 🔎 |
| R002-26 | CA-01 | T24 | `OpenApiDocumentIT#documentsAuthRoutesAndBearerScheme` | ✅ |
| R002-26 | CA-02 | T27 | README: "Chave do JWT", "Variáveis de ambiente", "Autenticação", "Fluxo de autenticação (login → Bearer → refresh → logout)", "Diferenças em relação ao enunciado"; exemplos executados contra o Compose (T27) | 🔎 |
| R002-27 | CA-01 | T19–T22 | Acesso após logout (`AuthenticationFlowIT#logoutRevokesOnlyThatSession`), após exclusão (`#deletedEmployeeTokenIsRejected`), reutilização do refresh (`#reusedRefreshRevokesOnlyThatSession`), fim das 4 horas (`#rotationDoesNotExtendSession`, `#accessTokenOfExpiredSessionIsRejected`), bloqueio e fim dos 15 minutos (`PasswordAndLockoutIT#lockoutLifecycle`), troca obrigatória (`#mandatoryChangeFlow`): todos verdes no `verify` acima | ✅ |
| R002-27 | CA-02 | T19, T20 | Testes de tempo com `MutableClock` (`MutableClockTestConfiguration`). Busca por `Thread.sleep` em `src/test`: só em `FirstAdminBootstrapIT`, `DemoProfileIT` e `support/PostgresLockProbe`, como intervalo de consulta enquanto esperam um lock do banco, não para medir prazos | ✅ 🔎 |
| R002-27 | CA-03 | T01–T11 | Busca por `org.springframework` em `src/test/java/.../domain/**` e `.../application/**`: nenhum arquivo | ✅ 🔎 |

### Testes existentes alterados (sem remover asserções)
- T11: `RegisterEmployeeServiceTest` e `DeactivateEmployeeServiceTest` com os construtores novos.
- T16: os `@WebMvcTest` da spec 001 importam a configuração de segurança de teste e enviam Bearer válido.
- T23: `UserApiApplicationIT` autentica com conta de teste e ganhou 2 testes de 401 sem token (`#employeeRoutesWithoutTokenReturn401EndToEnd`, `#unknownRouteAndWrongMethodWithoutTokenReturn401EndToEnd`).
- Na 003 (exigido pelo R003-07): `AccountTest#newEmployeeAccountHasAllFieldsAndNoUsablePassword` → `#newEmployeeAccountHasTemporaryPasswordAndRequiresChange`; `EmployeeAccountIT#everyCreatedEmployeeHasEmployeeAccountWithoutUsablePassword` → `#everyCreatedEmployeeHasEmployeeAccountWithTemporaryPassword`; `password_hash` nulo trocado por hash BCrypt em `EmployeeAccountIT` e `UserApiApplicationIT#createListAndDeactivateEndToEnd`; `failedAttempts` no `EmployeeAccountIT` passou para depois do login; `SessionTest#revocationReasonsOfThisSpec` ganhou `PASSWORD_RESET`; `MigrationUpgradeIT` com alvo fixo `"3"`.

### Nomes do design que diferem do código
| Design / tasks | Código | Observação |
|---|---|---|
| `AccountTest#newEmployeeAccountHasAllFieldsAndNoUsablePassword` | `#newEmployeeAccountHasTemporaryPasswordAndRequiresChange` | Substituído na 003 (R003-07) |
| `AccountTest#stateChangesOnlyThroughIntentMethods` | `#hasNoPublicSetters`, `#instanceFieldsArePrivate` | Equivalentes (já anotado na memória) |
| `EmployeeAccountIT#everyCreatedEmployeeHasEmployeeAccountWithoutUsablePassword` | `#everyCreatedEmployeeHasEmployeeAccountWithTemporaryPassword` | Renomeado na 003 |
| `AuthControllerTest#changePassword*` | 9 métodos `changePassword...` | Curinga do design, sem divergência |

## Revisões
| Revisor | Bloqueantes | Sugestões | Situação |
|---|---|---|---|
| code-reviewer (diff da Fase 3, `.review/fase3-main.diff`, `221f0c0..3f3843a`: `src/main`, Docker, CI e `pom.xml`) | 0 | Ver destino abaixo | Concluída em 01/12/2026 |
| security-reviewer (mesmo diff) | 0 | S1, S2 e riscos residuais | S2 corrigida em `cd6fdbf` (decisão do usuário: B1), com teste antes |

### Destino das sugestões (as que tocam esta spec)
| Origem | Sugestão | Destino |
|---|---|---|
| security-reviewer S2 | Com o banco fora, o conversor JWT caía no `/error` do Boot | Corrigida em `cd6fdbf` (B1): exceção que não é de autenticação vira `AuthenticationServiceException` e o entry point responde 500 em Problem Details, sem `WWW-Authenticate`. Testes: `AuthenticatedUserJwtConverterTest#infrastructureFailureBecomesAuthenticationServiceException`, `ProblemDetailAuthenticationEntryPointTest` (2), `SecurityRulesWebTest#infrastructureFailureDuringAuthenticationReturns500Problem`. Desvio aceito: a `SecurityConfiguration` desliga o relançamento de `AuthenticationServiceException` no `BearerTokenAuthenticationFilter` (registrado no design) |
| security-reviewer S1 | Corrida na redefinição de senha | Spec 003 (ver `003/verification.md`) |
| code-reviewer | Ciclo entre `application.account` e `application.employee`; `isHolderActive` duplicado; textos do 401 duplicados; `Session#revoke` sem uso | Melhorias futuras, sem mudança agora |
| security-reviewer | Riscos residuais: login sem limite de taxa; Swagger público | Registrados em "Limitações conhecidas" do README |

## Pendências
- `AI_USAGE.md`: atualização da T29 fica com o orquestrador.
- O diff revisado vai até `3f3843a`. As correções A1/B1 (`cd6fdbf`) entraram com teste antes, mas não passaram por nova revisão formal.
- Importação da coleção no aplicativo Insomnia não conferida (aplicativo não instalado); as requisições equivalentes foram executadas contra o Compose.
- Push de `cd6fdbf` e `86ca021` ainda não feito: o CI desses dois commits não rodou (o `verify` local acima cobre os dois).
