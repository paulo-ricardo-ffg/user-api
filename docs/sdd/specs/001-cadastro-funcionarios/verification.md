# 001 — Cadastro de funcionários (Fase 2): verificação

- **Data:** 29/11/2026
- **Comando executado:** `.\mvnw.cmd clean verify -B` (Docker Desktop ligado; PostgreSQL 17 real via Testcontainers)
- **Resultado:** `BUILD SUCCESS`.
  - Surefire (unitários, web e ArchUnit): **360 testes, 0 falhas, 0 erros, 0 ignorados**.
  - Failsafe (`*IT`): **36 testes, 0 falhas** (14 em `EmployeePersistenceAdapterIT`, 22 em `UserApiApplicationIT`).
  - ArchUnit: 9 regras estritas (sem `allowEmptyShould`).
  - Cobertura de linhas (relatório JaCoCo do `verify`, `target/site/jacoco/`; informada, sem meta nesta fase): total **96,7%** (444/459); `domain` 97,2% (103/106); `application` 98,7% (74/75); `adapter` 96,4% (244/253); `infrastructure` 100% (22/22). O relatório não separa a contribuição dos unitários e dos `*IT`.
- **Fumaça no Compose** (`scripts/smoke-test.ps1`, T22): **61 OK, 0 falhas**, em duas execuções do zero: `userapi-smoke-r5` (após a T28) e `userapi-smoke-r6` (após a correção do bloqueante de segurança). Volume preservado (`down` sem `-v`).
- **Exemplos do README** executados contra a aplicação no ar (`userapi-smoke-r6`, porta 18080): POST 201 com `Location`; GET com `X-Total-Count`, `X-Page`, `X-Page-Size` e `Link`; `curl.exe` 200; DELETE 204 e, de novo no mesmo id, 404; `size=101` → 400; `GET /employees/123456789` → 405 com `Allow: DELETE` e título "Método não permitido".

Legenda: ✅ passou (teste automatizado no `verify`); 🔎 conferido por fumaça, inspeção ou revisão (comando/registro indicado).

| Requisito | Critério | Tarefa | Teste / evidência | Resultado |
|---|---|---|---|---|
| R001-01 | CA-01 | T03 | `EmployeeTest#registerCreatesActiveEmployeeWithDates`, `RegisterEmployeeServiceTest#registersActiveEmployeeWithClockTime` | ✅ |
| R001-01 | CA-02 | T03 | `EmployeeTest#deactivateSetsInactiveAndUpdatesTimestamp` | ✅ |
| R001-01 | CA-03 | T03 | `EmployeeTest#deactivateInactiveIsRejected` | ✅ |
| R001-01 | CA-04 | T15 | `ArchitectureTest` (`domainDoesNotDependOnFrameworks` e demais regras); `EmployeeTest#hasNoPublicSetters` | ✅ |
| R001-02 | CA-01 | T10 | `SecureRandomEmployeeIdGeneratorTest#generatesNineDigitsInRange`, `#coversLowerAndUpperBounds`; `EmployeeIdTest#acceptsNineDigitsWithinRange` | ✅ |
| R001-02 | CA-02 | T07, T13, T23 | `RegisterEmployeeServiceTest#retriesWhenGeneratedIdExists`, `#retriesWhenSaveReportsIdConflict`; `EmployeePersistenceAdapterTest#primaryKeyViolationBecomesIdAlreadyExists`; `EmployeePersistenceAdapterIT#primaryKeyCollisionIsReported` | ✅ |
| R001-02 | CA-03 | T07, T17 | `RegisterEmployeeServiceTest#failsAfterTenCollisionsWithoutSaving`, `#failsAfterTenMixedCollisions`; `EmployeeControllerPostTest#idGenerationFailureReturnsGeneric500` | ✅ |
| R001-02 | CA-04 | T17 | `EmployeeControllerPostTest#rejectsIdInBody` | ✅ |
| R001-03 | CA-01 | T03, T17 | `EmployeeControllerPostTest#rejectsInvalidName`; `EmployeeTest#rejectsNameOutsideTwoToHundred` | ✅ |
| R001-03 | CA-02 | T03, T16, T17 | `CreateEmployeeRequestTest#strippedNameIsWhatValidationSees`; `EmployeeControllerPostTest#acceptsNameWithTwoOrHundredCharacters`; `EmployeeTest#acceptsNameWithTwoToHundredCharacters`; `RegisterEmployeeServiceTest#rejectsInvalidNameWithoutSaving` | ✅ |
| R001-03 | CA-03 | T03, T16 | `EmployeeTest#registerStripsName`; `CreateEmployeeRequestTest#stripsNameAndEmail`; `EmployeeControllerPostTest#createsAndReturns201WithLocation` | ✅ |
| R001-03 | CA-04 | T28 | `EmployeeControllerPostTest#rejectsNameWithControlCharacter`; `EmployeeTest#rejectsNameWithControlCharacter`, `#restoreRejectsNameWithControlCharacter`; `UserApiApplicationIT#nameWithControlCharacterReturns400EndToEnd` (antes da correção: NUL → 500, quebra de linha gravada) | ✅ |
| R001-04 | CA-01 | T04, T17 | `EmployeeControllerPostTest#rejectsInvalidEmailSubdomainAndLookalike` | ✅ |
| R001-04 | CA-02 | T04, T16 | `EmailTest#normalizesTrimAndLowercase`; `CorporateEmailValidatorTest#acceptsCorporateEmail`; `CreateEmployeeRequestTest#stripsNameAndEmail` | ✅ |
| R001-04 | CA-03 | T04, T07 | `EmailTest` (domínio exato); `EmployeeControllerPostTest#rejectsInvalidEmailSubdomainAndLookalike`; `RegisterEmployeeServiceTest#rejectsEmailFromSubdomainWithoutTouchingPorts` | ✅ |
| R001-04 | CA-04 | T16, T17 | `EmployeeControllerConfiguredDomainTest#acceptsEmailOfConfiguredDomain`, `#rejectsDefaultDomainWhenAnotherIsConfigured`; `EmailTest#acceptsConfiguredDomain`; `CorporateEmailValidatorTest#acceptsConfiguredDomain`; `RegisterEmployeeServiceTest#acceptsEmailFromConfiguredDomain` | ✅ |
| R001-05 | CA-01 | T07, T17, T23 | `EmployeeControllerPostTest#duplicateEmailReturns409`; `RegisterEmployeeServiceTest#rejectsEmailAlreadyUsedByActiveOrInactive`; `EmployeePersistenceAdapterIT#duplicateEmailOfActiveIsRejected`; `UserApiApplicationIT#duplicateEmailReturns409EndToEnd` | ✅ |
| R001-05 | CA-02 | T07, T23 | `EmployeePersistenceAdapterIT#duplicateEmailOfInactiveIsRejected`; `RegisterEmployeeServiceTest#rejectsEmailAlreadyUsedByActiveOrInactive` | ✅ |
| R001-05 | CA-03 | T11, T13, T23, T22 | `EmployeePersistenceAdapterIT#concurrentSameEmailSavesOnlyOne`; `EmployeePersistenceAdapterTest#emailUniqueViolationBecomesEmailAlreadyInUse`; fumaça item 9 (POST paralelos: um 201 e um 409) | ✅ 🔎 |
| R001-06 | CA-01 | T05, T16, T17 | `DepartmentTest#keepsNameExactly`; `KnownDepartmentValidatorTest#knownDepartmentIsValid`; `EmployeeControllerPostTest#acceptsEachKnownDepartment` | ✅ |
| R001-06 | CA-02 | T05, T07, T16, T17 | `EmployeeControllerPostTest#rejectsUnknownOrMisspelledDepartment`; `KnownDepartmentValidatorTest#unknownOrMisspelledDepartmentIsInvalid`, `#controlCharacterIsInvalidWithoutQuerying`; `RegisterEmployeeServiceTest#rejectsUnknownDepartment`; `DepartmentTest#rejectsMissingOrBlank`; `UserApiApplicationIT#departmentWithControlCharacterReturns400EndToEnd`, `#departmentFilterWithControlCharacterReturns400EndToEnd` (antes da correção: 500) | ✅ |
| R001-06 | CA-03 | T11, T23, T22 | `EmployeePersistenceAdapterIT#departmentsHaveExactlyFourItems`; fumaça item 3 (`psql`) | ✅ 🔎 |
| R001-06 | CA-04 | T28 | `KnownDepartmentValidatorTest#moreThanFiftyCharactersIsInvalidWithoutQuerying`, `#fiftyCharactersIsStillAskedToThePort`; `EmployeeControllerPostTest#rejectsDepartmentLongerThanFiftyWithoutQueryingDatabase`; `EmployeeControllerListTest#rejectsDepartmentFilterLongerThanFiftyWithoutQueryingDatabase` | ✅ |
| R001-07 | CA-01 | T06, T17 | `EmployeeControllerPostTest#acceptsEachRole`; `RoleTest#hasOnlyTeamMemberCoordAndManager` | ✅ |
| R001-07 | CA-02 | T06, T17 | `EmployeeControllerPostTest#rejectsMissingOrAdminRole`; `RoleTest#rejectsUnknownNames`; `CreateEmployeeRequestTest#rolePatternMatchesRoleValues` | ✅ |
| R001-08 | CA-01 | T17, T23 | `EmployeeControllerPostTest#createsAndReturns201WithLocation`; `UserApiApplicationIT#createListAndDeactivateEndToEnd`; `EmployeePersistenceAdapterIT#savesAndFindsEmployee` | ✅ |
| R001-08 | CA-02 | T17, T23 | `EmployeeControllerPostTest#rejectsStatusAndUnknownProperty`; `UserApiApplicationIT#unknownPropertyIsRejectedEndToEnd` | ✅ |
| R001-08 | CA-03 | T19 | `ApiExceptionHandlerTest#malformedJsonIsGeneric400` | ✅ |
| R001-08 | CA-04 | T17 | `EmployeeControllerPostTest#listsAllFieldErrorsInSingle400`, `#emptyBodyListsAllRequiredFields` | ✅ |
| R001-09 | CA-01 | T08, T18, T23 | `EmployeeControllerListTest#returnsArrayWithDefaultPageAndHeaders`; `ListEmployeesServiceTest#defaultsStatusToActive`; `EmployeeSearchCriteriaTest#defaultsToActiveAndIgnoresBlankText`; `UserApiApplicationIT#createListAndDeactivateEndToEnd` | ✅ |
| R001-09 | CA-02 | T18 | `EmployeeControllerListTest#returnsEmptyArray`; `EmployeePersistenceAdapterTest#searchWithoutMatchesReturnsEmptyResult` | ✅ |
| R001-09 | CA-03 | T12, T23, T22 | `EmployeePersistenceAdapterIT#containsFiltersIgnoreCase`; `EmployeeControllerListTest#passesFiltersToUseCase`; fumaça item 7 | ✅ 🔎 |
| R001-09 | CA-04 | T12, T23, T22 | `EmployeePersistenceAdapterIT#containsFiltersIgnoreCase`; fumaça item 7 | ✅ 🔎 |
| R001-09 | CA-05 | T12, T23, T22 | `EmployeePersistenceAdapterIT#filtersCombineAndCountOnlyFiltered`; fumaça item 7 | ✅ 🔎 |
| R001-09 | CA-06 | T12, T23 | `EmployeePersistenceAdapterIT#filtersCombineAndCountOnlyFiltered`; `UserApiApplicationIT#createListAndDeactivateEndToEnd` | ✅ |
| R001-09 | CA-07 | T18 | `EmployeeControllerListTest#rejectsInvalidRoleStatusOrDepartment` | ✅ |
| R001-09 | CA-08 | T28 | `EmployeeControllerListTest#rejectsTextFilterWithControlCharacter`; `UserApiApplicationIT#filterWithControlCharacterReturns400EndToEnd` (antes da correção: NUL → 500) | ✅ |
| R001-10 | CA-01 | T09, T18 | `EmployeeControllerListTest#returnsArrayWithDefaultPageAndHeaders`; `PageQueryTest#acceptsValidPageAndSize` | ✅ |
| R001-10 | CA-02 | T14, T18, T22 | `PaginationHeadersTest#matchesDesignExampleForFortyFiveItems`, `#buildsFirstPrevNextLastPreservingFilters`; `EmployeeControllerListTest#linkHeaderHasAllRelationsAndKeepsFilters`; fumaça (45 cadastros) | ✅ 🔎 |
| R001-10 | CA-03 | T09, T18 | `EmployeeControllerListTest#rejectsSizeAbove100BelowOneAndNegativePage`, `#rejectsNonNumericPaging`, `#acceptsSizeOfOneHundred`; `PageQueryTest#rejectsNegativePageAndSizeOutsideOneToHundred` | ✅ |
| R001-10 | CA-04 | T12, T23 | `EmployeePersistenceAdapterIT#sortsByNameThenIdWithRepeatedNames`; `EmployeePersistenceAdapterTest#searchSortsByNameThenId` | ✅ |
| R001-10 | CA-05 | T12, T23 | `EmployeePersistenceAdapterIT#filtersCombineAndCountOnlyFiltered`; `ListEmployeesServiceTest#passesFiltersAndPageToRepository` | ✅ |
| R001-10 | CA-06 | T28 | `EmployeePersistenceAdapterIT#hugePageReturnsEmptyResultWithRealTotal`, `#pageBeyondLastReturnsEmptyResultWithRealTotal`; `PaginationHeadersTest#hugePageKeepsPrevAndLastOnRealLastPage`, `#pageBeyondLastKeepsRealLastPage`; `EmployeeControllerListTest#hugePageReturnsEmptyArrayWithCoherentLinks`; `UserApiApplicationIT#hugePageReturnsEmptyArrayEndToEnd`, `#hugePageWithoutFiltersReturns200EndToEnd` | ✅ |
| R001-11 | CA-01 | T08, T19, T23 | `DeactivateEmployeeServiceTest#deactivatesActiveEmployee`; `EmployeeControllerDeleteTest#returns204`; `UserApiApplicationIT#createListAndDeactivateEndToEnd` | ✅ |
| R001-11 | CA-02 | T08, T19 | `DeactivateEmployeeServiceTest#notFoundWhenMissing`, `#notFoundWhenAlreadyInactive`; `EmployeeControllerDeleteTest#returns404WhenMissing`, `#returns404WhenDomainReportsAlreadyInactive` | ✅ |
| R001-11 | CA-03 | T08, T19 | `DeactivateEmployeeServiceTest#notFoundWhenIdFormatInvalid`; `EmployeeControllerDeleteTest#returns404ForInvalidFormat`; `UserApiApplicationIT#deleteWithInvalidFormatReturns404EndToEnd` | ✅ |
| R001-11 | CA-04 | T13, T23, T22 | `EmployeePersistenceAdapterIT#deactivateKeepsRow`; `EmployeePersistenceAdapterTest#updateNeverDeletes`; fumaça item 8 (`psql`) | ✅ 🔎 |
| R001-11 | CA-05 | T08, T13, T19, T23 | `EmployeePersistenceAdapterIT#staleVersionUpdateIsRejected`; `EmployeePersistenceAdapterTest#optimisticLockBecomesConcurrentUpdate`; `DeactivateEmployeeServiceTest#propagatesConcurrentUpdate`; `EmployeeControllerDeleteTest#returns409OnConcurrentUpdate` | ✅ |
| R001-12 | CA-01 | T19, T28 | `ApiExceptionHandlerTest#unexpectedErrorReturnsGeneric500WithoutInternals`, `#unexpectedErrorOnPostReturnsGeneric500`, `#notFoundIsProblemJson`, `#conflictIsProblemJson`, `#malformedJsonIsGeneric400`; `UserApiApplicationIT#errorEndpointDoesNotExposeInternals`; 405 em `UnknownRouteTest` | ✅ |
| R001-12 | CA-02 | T19 | `EmployeeControllerPostTest#listsAllFieldErrorsInSingle400` | ✅ |
| R001-12 | CA-03 | T28 | `UnknownRouteTest#unknownRouteReturnsOurNotFoundProblem`, `#getOnDeleteOnlyRouteReturnsOurMethodNotAllowedProblem`; `UserApiApplicationIT#unknownRouteReturnsOurNotFoundEndToEnd`, `#getOnDeleteOnlyRouteReturnsOurMethodNotAllowedEndToEnd`; fumaça item 12c | ✅ 🔎 |
| R001-13 | CA-01 | T11, T23, T22 | `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate`; fumaça (subida do zero no Compose) | ✅ 🔎 |
| R001-13 | CA-02 | T01 | Inspeção: `Select-String pom.xml -Pattern h2` → 0 ocorrências | 🔎 |
| R001-14 | CA-01 | T20, T22 | Fumaça item 10: `/v3/api-docs` com as 3 operações e respostas 400/404/409 com `ProblemDetail`; `/swagger-ui.html` → 200 | 🔎 |
| R001-15 | CA-01 | T21, T22 | Fumaça itens 1 e 4: `docker compose up --build -d` do zero, `GET /employees` 200 | 🔎 |
| R001-15 | CA-02 | T21, T22 | Fumaça item 11: `docker inspect` `Config.User = app`; `id` no container ≠ 0; `Dockerfile` multiestágio | 🔎 |
| R001-15 | CA-03 | T21 | Inspeção: `.env.example` só com marcadores; Compose com `${VAR:?}` sem padrão para credenciais; hook de segredos ativo | 🔎 |
| R001-15 | CA-04 | T28, T22 | Fumaça itens 12 e 12b: `PortBindings` do banco e da aplicação só em `127.0.0.1` | 🔎 |
| R001-16 | CA-01 | todas | `.\mvnw.cmd clean verify` acima: 360 + 36 testes, 0 falhas | ✅ |
| R001-16 | CA-02 | T03–T10 | Testes de domínio e de casos de uso com JUnit/AssertJ/Mockito, sem `@SpringBootTest` | ✅ |
| R001-16 | CA-03 | T23 | Failsafe com Testcontainers (PostgreSQL 17): 36 `*IT`, 0 falhas; `.\mvnw.cmd test` roda sem Docker | ✅ |
| R001-17 | CA-01 | T25 | Revisão item a item do `README.md` contra o CA-01 (compilar/executar, testes, Compose, exemplos executados, Swagger, variáveis, uso de IA, aviso sem segurança, diferenças do enunciado) | 🔎 |
| R001-17 | CA-02 | T26 | `AI_USAGE.md` atualizado com a Fase 2 | 🔎 |
| R001-18 | CA-01 | T24 | `docs/adr/0001-spring-boot-3-5-16.md`; README, seção "Decisões registradas" | 🔎 |

## Revisões
| Revisor | Bloqueantes | Sugestões | Situação |
|---|---|---|---|
| code-reviewer (revisão de 29/11/2026, antes da T28) | Itens 1 a 8 da T28 | — | Resolvidos na T28 (commit `2616e95`) |
| security-reviewer (revisão de 29/11/2026, antes da T28) | Itens da T28 | — | Resolvidos na T28 (commit `2616e95`) |
| code-reviewer (diff `67af979..2616e95`) | 0 | 5 | Ver destino abaixo |
| security-reviewer (diff `67af979..2616e95`) | 1: NUL no `department` gerava 500 | 4 | Bloqueante resolvido: teste de ponta a ponta confirmou o 500, `KnownDepartmentValidator` passou a recusar caractere de controle sem consultar o banco; `verify` e fumaça verdes depois |

### Destino das sugestões
| Origem | Sugestão | Destino |
|---|---|---|
| code-reviewer 1 | `Employee.restore` recusa nome com caractere de controle gravado antes da T28 (vira 400 enganoso) | Registrado no design e nas limitações do README. Só afeta volumes locais anteriores à T28; recriar o volume resolve. `CHECK` no banco avaliado na Fase 4 |
| code-reviewer 2 | DTO depende de constante do controller (`NO_CONTROL_CHARACTERS`) | Fase 3: mover para `adapter.in.web.validation` quando surgirem os novos DTOs (edição) |
| code-reviewer 3 | `department` acima de 50 gera dois erros no mesmo campo | Mantido: cumpre o CA-04 (400 no campo, sem consulta ao banco). Registrado |
| code-reviewer 4 | `strip()` remove `\n`/`\t` das pontas antes da checagem de controle | Registrado no design: o CA-04 vale para o nome já aparado (CA-03). Teste específico fica para a Fase 4 |
| code-reviewer 5 | `serverErrorPropertiesAreLockedDown` só relê a configuração | Mantido como proteção contra remoção; não é contado como evidência (a evidência do R001-12 CA-01 é `errorEndpointDoesNotExposeInternals`) |
| security-reviewer 2 | 415/406 com `detail` padrão do Spring, em inglês, ecoando o `Content-Type` | Fase 4 (padronizar todo 4xx sem tratamento próprio). Fora dos códigos do R001-12 CA-01 |
| security-reviewer 3 | `instance` repete o caminho da requisição | Sem ação: é o caminho enviado pelo próprio cliente |
| security-reviewer 4 | `name` aceita caracteres invisíveis (`\p{Cf}`, U+2028/2029) | Fase 4: avaliar CA novo, com aprovação |
| security-reviewer 5 | `server.error.include-path` | Sem ação: o caminho não é sensível |
| security-reviewer, dúvida 2 | Resposta do Tomcat para requisição recusada antes do Spring (ex.: `%00` no caminho) pode mostrar versão | Fase 4: conferir na fumaça |
| security-reviewer (Fase 3) | Porta da aplicação só volta a todas as interfaces com autenticação ativa; ordem 404/403; alcance dentro da `Specification` (inclusive no atalho de página enorme) | Entradas obrigatórias da spec da Fase 3 |

## Pendências
- Nenhuma bloqueante para a Fase 2.
- `README.md`: URL do clone marcada "a confirmar na publicação" (D14).
