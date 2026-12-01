# 006 — Spring Boot Admin e Actuator protegido (Fase 5): verificação

- **Data:** 01/12/2026
- **Commit verificado:** `4b0570a` (branch `feat/fase-3-seguranca`). A árvore tinha só alterações de documentação (`tasks.md` e memória).
- **Comandos executados** pelo orquestrador, no PowerShell 5.1, com o Docker Desktop ligado e PostgreSQL 17 real via Testcontainers:
  - `.\mvnw.cmd -B -q clean verify` (raiz): **código 0**. Surefire **1244 testes**, Failsafe **442 testes**, 0 falhas, 0 erros, 0 ignorados.
    - Cobertura de linhas (`target/site/jacoco/jacoco.csv`): `domain` **97,61%** (530/543), `application` **99,53%** (634/637), total **98,26%** (2090/2127). As metas do JaCoCo foram verificadas no próprio `verify`.
  - `.\mvnw.cmd -B -q -f admin-server/pom.xml clean verify`: **código 0**. **29 testes**, 0 falhas, 0 erros, 0 ignorados.
  - Depois dos ajustes de Javadoc da revisão (sem mudança de código executável), os dois comandos foram repetidos: ver "Revisões".
- **CI (T18):** run `46724841448` na `ci-test` (commits `50c571a`..`4b0570a`), **verde**.
  - Job `admin-server`: 29 testes, 1m39s. Job `build`: Surefire 1244 e Failsafe 442, 6m49s.
  - Artefatos `relatorios` (2,38 MB) e `relatorios-admin-server` (34 KB).
  - Log de 13205 linhas sem chave privada, prefixo BCrypt, JWT nem "generated security password".
- **Testes existentes sem mudança de asserções (R006-04 CA-04):** `git diff --numstat 4629002 4b0570a -- src/test` mostra **0 linhas removidas**. Os arquivos antigos tocados são `OpenApiDocumentIT` (+14, método novo) e `SensitiveToStringTest` (+10, método novo). As alterações em `ProblemDetailAuthenticationEntryPointTest`, `ReactivateEmployeeServiceTest`, `EmployeeOperationsIT`, `ArchitectureTest` e `DemoConfigFilesTest` vêm do commit `4629002` (correções E1–E3 da revisão da Fase 3, spec 003), não desta spec.
- **Execução real no Compose (T15–T17 e correção do logout):** evidências completas no rascunho de evidências do lote 3 (fora do Git), resumidas abaixo. Os segredos foram gerados em memória e nunca impressos; nenhum `.env` real foi lido ou criado; volumes preservados (`userapi-smoke-006-{1,2}`, `userapi-006-real-{1,2,3}`, `userapi-006-logout-1`).

Legenda: ✅ passou (teste automatizado num dos `verify` acima); 🔎 conferido por inspeção, execução manual ou CI (registro indicado); ⚠️ atendido com evidência fraca ou com estado equivalente (explicado).

## Matriz requisito → critério → evidência

| Requisito | Critério | Tarefa | Teste / evidência | Resultado |
|---|---|---|---|---|
| R006-01 | CA-01 | T01, T04, T05 | `ActuatorSecurityIT#indexListsOnlyHealthInfoAndMetrics`. Chaves exatas no Compose real (T17): `self, health, health-path, info, metrics-requiredMetricName, metrics`; os links com modelo pertencem aos mesmos endpoints (decisão interna do design) | ✅ |
| R006-01 | CA-02 | T01, T04, T05 | `ActuatorSecurityIT#sensitiveEndpointsAreNotFoundEvenWithCredential` (8 caminhos, inclusive `POST /actuator/shutdown` → 404); T17: `GET /actuator/env` com credencial → 404 | ✅ |
| R006-01 | CA-03 | T05 | `ActuatorSecurityIT#metricsRespondWithCredential`; T17: 92 métricas | ✅ |
| R006-01 | CA-04 | T01, T05 | `ActuatorSecurityIT#infoHasOnlyBuildData` (`info` só com o bloco `build`) | ✅ |
| R006-02 | CA-01 | T04, T05 | `ActuatorSecurityIT#publicHealthHasOnlyStatus`; T17: 200 `{"status":"UP"}` | ✅ |
| R006-02 | CA-02 | T06 | `ActuatorDatabaseDownIT#publicHealthIsDownWithOnlyStatus`; T17 complementar (`userapi-006-real-3`): 503 `{"status":"DOWN"}` em cerca de 30 s | ✅ |
| R006-02 | CA-03 | T04, T05 | `ActuatorSecurityIT#invalidCredentialsDoNotChangePublicHealth`; T17: Basic errado → 200 `{"status":"UP"}` | ✅ |
| R006-02 | CA-04 | T05 | `ActuatorSecurityIT#healthWithCredentialShowsComponents`; T17: componentes `db, diskSpace, ping, ssl` | ✅ |
| R006-03 | CA-01 | T03, T04, T05 | `ActuatorSecurityIT#protectedPathsWithoutCredentialReturnSame401`; `ActuatorAuthenticationEntryPointTest#writesProblem401WithBasicChallenge`, `#neverUsesExceptionMessage` | ✅ |
| R006-03 | CA-02 | T04, T05 | `ActuatorSecurityIT#protectedPathsWithoutCredentialReturnSame401` (inclui `env`, `heapdump` e caminho inexistente) | ✅ |
| R006-03 | CA-03 | T05 | `ActuatorSecurityIT#wrongPasswordAndUnknownUserGiveSame401`; T17: corpo idêntico com senha errada | ✅ |
| R006-03 | CA-04 | T05 | `ActuatorSecurityIT#noSessionCookieAndNothingRemembered`; T17: 0 `Set-Cookie` | ✅ |
| R006-03 | CA-05 | T05 | `ActuatorSecurityIT#noSessionCookieAndNothingRemembered` | ✅ |
| R006-04 | CA-01 | T05 | `ActuatorSecurityIT#adminBearerDoesNotOpenActuator` | ✅ |
| R006-04 | CA-02 | T05 | `ActuatorSecurityIT#technicalBasicDoesNotOpenEmployees` | ✅ |
| R006-04 | CA-03 | T05 | `ActuatorSecurityIT#technicalCredentialIsNotALogin` | ✅ |
| R006-04 | CA-04 | T08 | `verify` da raiz com código 0; nenhuma asserção removida nos testes existentes (ver cabeçalho); `SecurityConfiguration` sem mudança de código nesta spec (só Javadoc, depois da revisão) | ✅ 🔎 |
| R006-04 | CA-05 | T08 | `OpenApiDocumentIT#documentsNoActuatorPath` | ✅ |
| R006-05 | CA-01 | T02, T15 | `ActuatorConfigFilesTest#noDefaultTechnicalCredential` (falhou numa mutação temporária do Compose e voltou a passar); `.env.example` só com marcadores (inspeção, T15) | ✅ 🔎 |
| R006-05 | CA-02 | T07 | `ActuatorStartupIT#startsWithoutCredentialAndOnlyStatusIsPublic`; `ActuatorSecurityPropertiesTest#absentCredentialsMeanNoUser`, `#blankValuesCountAsAbsent` | ✅ |
| R006-05 | CA-03 | T02, T07 | `ActuatorStartupIT#partialConfigurationFailsNamingTheVariable`; `ActuatorSecurityPropertiesTest#onlyUsernameFailsNamingPasswordVariable`, `#onlyPasswordFailsNamingUsernameVariable`, `#messagesNeverContainValues` | ✅ |
| R006-05 | CA-04 | T02, T07 | `ActuatorStartupIT#shortPasswordFailsNamingTheVariable`; `ActuatorSecurityPropertiesTest#passwordShorterThan12Fails` (extras: `#passwordLongerThan72BytesFails`, `#usernameWithColonOrControlCharacterFails`) | ✅ |
| R006-05 | CA-05 | T02, T05, T07 | `ActuatorSecurityIT#logsNeverContainTechnicalPasswordOrAuthorization`; `ActuatorStartupIT#failureLogNeverContainsValues`; `SensitiveToStringTest#actuatorSecurityPropertiesIsMasked`; `ActuatorSecurityPropertiesTest#toStringMasksPassword`; `ActuatorAuthenticationEntryPointTest#logHasCauseWithStackAndUriWithoutCredential` | ✅ |
| R006-06 | CA-01 | T09, T10 | Inspeção: `admin-server/pom.xml` com parent 3.5.16 e SBA **3.5.11** (conferido, ver "Fontes"); o `pom.xml` da raiz não tem `<modules>` | 🔎 |
| R006-06 | CA-02 | T10–T13 | `.\mvnw.cmd -B -q -f admin-server/pom.xml clean verify`: código 0, 29 testes | ✅ |
| R006-06 | CA-03 | T10 | `verify` da raiz não compila o `admin-server` (sem módulo); CI com jobs separados | 🔎 |
| R006-06 | CA-04 | T14, T17 | `docker build -f admin-server/Dockerfile .`: código 0, dois estágios; `docker compose exec admin id -u` → **999** (`id -un` → `admin`) | 🔎 |
| R006-07 | CA-01 | T11 | `AdminSecurityTest#rootRedirectsToLogin`; T17: `GET /` → 302 `/login` | ✅ |
| R006-07 | CA-02 | T11 | `AdminSecurityTest#instancesApiRequiresLogin`; T17: `GET /instances` → 302 `/login` | ✅ |
| R006-07 | CA-03 | T11 | `AdminSecurityTest#wrongCredentialsShowGenericError`, `#unknownUserAndWrongPasswordLookTheSame`; T17: senha errada e usuário inexistente → 302 `/login?error`. **Evidência fraca** da "mensagem genérica": a página é estática e o texto vem do JavaScript do SBA (chave `login.error.invalid_username_or_password`, conferida no JAR no lote 2). O teste prova o redirecionamento e a igualdade entre os dois casos, não o texto exibido (code-reviewer, S8) | ✅ ⚠️ |
| R006-07 | CA-04 | T11 | `AdminSecurityTest#validLoginGrantsAccess`, `#logoutRequiresLoginAgain`, `#logoutWorksWithTokenReadFromCookie` (escrito antes da correção do logout, falhou antes); Compose real `userapi-006-logout-1`: logout pela UI → 302 `/login?logout` e depois `GET /` → 302 `/login` | ✅ 🔎 |
| R006-07 | CA-05 | T12 | `AdminStartupTest#failsWithoutCredentialsNamingTheVariable`, `#failsWithOnlyOneCredential`, `#failsWithShortPassword`; `AdminSecurityPropertiesTest#bothRequired`, `#messagesNeverContainValues` | ✅ |
| R006-07 | CA-06 | T11 | `AdminSecurityTest#loginWithoutCsrfIsRejected`, `#logoutWithoutCsrfIsRejected` (403 no MockMvc). No Compose real, o login sem `_csrf` dá 302 para `/login` (o 403 é encaminhado à página de erro e ao login); as duas formas recusam o login | ✅ 🔎 |
| R006-08 | CA-01 | T13, T17 | `AdminDiscoveryTest#registersApiFromStaticConfiguration`; T17: instância `user-api` **UP** cerca de 15 s depois do login (cerca de 34 s depois do `up`) | ✅ 🔎 |
| R006-08 | CA-02 | T13, T17 | `AdminDiscoveryTest#sendsBasicHeaderToApi`; T17: detalhes `ssl, db, diskSpace, ping` e, pelo proxy do painel, metrics 200 (92), info 200. Sem teste automatizado das métricas pelo proxy (prevista como manual na matriz do design) | ✅ 🔎 |
| R006-08 | CA-03 | T17 | T17: Admin recriado com senha técnica errada → instância UP sem detalhes; pelo painel health 200 só com `status`, metrics 404 e info 404. Só evidência manual | 🔎 |
| R006-08 | CA-04 | T08, T17 | Os testes da API não dependem do Admin (`verify` da raiz sem o `admin-server`); T17: `stop admin` → `GET /employees` sem token → 401, health → 200 | ✅ 🔎 |
| R006-08 | CA-05 | T17 | ⚠️ **Estado equivalente:** com o `db` parado, o painel mostra **OFFLINE**, não `DOWN`. O SBA desiste em 9 s, e a API leva cerca de 30 s (espera do pool) para responder 503. Volta a **UP** em 6 a 18 s depois do `start db`. O critério admite "estado equivalente do Admin" (decisão do orquestrador, registrada no design, "Ajustes da execução real") | 🔎 ⚠️ |
| R006-09 | CA-01 | T15 | `ActuatorConfigFilesTest#adminPortBoundToLoopbackOnly`; `docker compose config`: `host_ip: 127.0.0.1`, `published: "8081"` (padrão de `ADMIN_PORT`) | ✅ 🔎 |
| R006-09 | CA-02 | T15 | `docker compose config` sem cada uma das quatro variáveis: código 1 e mensagem `required variable <NOME> is missing a value: defina <NOME> no .env` | 🔎 |
| R006-09 | CA-03 | T15 | Inspeção do `.env.example`: quatro variáveis comentadas, só com marcadores, e `ADMIN_PORT` | 🔎 |
| R006-09 | CA-04 | T16, T17 | Fumaça `userapi-smoke-006-2`: **163 OK, 0 falhas** (serviços `admin, app, db`); T17 `userapi-006-real-2`: os três sobem, health `UP` e `GET /login` do painel → 200 | 🔎 |
| R006-09 | CA-05 | T15 | `docker compose config`: `APP_SECURITY_ACTUATOR_*` no `app` e no `admin`; `ADMIN_SERVER_*` só no `admin`; demais variáveis e portas do `app` e do `db` inalteradas | 🔎 |
| R006-10 | CA-01 | T18 | CI run `46724841448`: job `admin-server` (verify + `docker build`), separado do job `build`; a falha de qualquer passo derruba o job | 🔎 |
| R006-10 | CA-02 | T18 | Inspeção do `ci.yml`: `secrets.` 0, `env:` sensível 0, `docker login`/`push` 0; `permissions: contents: read` | 🔎 |
| R006-10 | CA-03 | T18 | Artefatos `relatorios` e `relatorios-admin-server` no run `46724841448` | 🔎 |
| R006-10 | CA-04 | T18 | `git diff -U0` do `ci.yml`: um único bloco acrescentado, 0 linhas removidas (job `build` intacto, com `./mvnw -B -ntp verify` e metas do JaCoCo) | 🔎 |
| R006-11 | CA-01 | T07, T12, T17 | `ActuatorStartupIT#noGeneratedSecurityPassword`; `AdminStartupTest#noGeneratedSecurityPasswordAndNoSecretsInLog`; T17: 0 ocorrências no `app` e no `admin` | ✅ 🔎 |
| R006-11 | CA-02 | T05, T12, T17 | `ActuatorSecurityIT#logsNeverContainTechnicalPasswordOrAuthorization`; `AdminStartupTest#noGeneratedSecurityPasswordAndNoSecretsInLog`; T17: segredos da execução (13 valores) 0/0, `eyJ` 0/0, `$2a$`/`$2b$` 0/0, `Authorization:` 0 linhas. As 12 ocorrências da palavra "Authorization" no log do `app` são nomes de classe na pilha (`AuthorizationFilter`) | ✅ 🔎 |
| R006-11 | CA-03 | T13, T17 | `AdminDiscoveryTest#technicalCredentialIsNotInMetadata`; T17: metadados `[]` e `/instances` sem nenhum segredo da execução | ✅ 🔎 |
| R006-12 | CA-01 | T19 | README, seção "Spring Boot Admin e Actuator": exemplos `curl.exe` executados contra o Compose (saídas no README); `verify` do Admin e `docker build` executados conforme o README | 🔎 |
| R006-12 | CA-02 | T19 | README, "Limitações conhecidas": frase "Sem Actuator nem healthcheck da aplicação" removida; limitações desta spec acrescentadas, mais os riscos aceitos na revisão (ver abaixo) | 🔎 |
| R006-12 | CA-03 | T20 | `AI_USAGE.md`, entrada da spec 006 | 🔎 |

## Fontes conferidas (itens "conferir" do design), 01/12/2026
- **SBA 3.5.11** e **Spring Cloud 2025.0.3**: `maven-metadata.xml` do Maven Central e tabela de compatibilidade em https://spring.io/projects/spring-cloud ("2025.0.x aka Northfields | 3.5.x", linha marcada como EOL). Registrado no design, em "Conferências do orquestrador".
- **`spring.boot.admin.instance-auth.*`**: https://docs.spring-boot-admin.com/3.5.0/docs/server/server-properties e `/security`; metadado do JAR 3.5.11.
- **JARs conferidos (T09 e lote 2):**
  - `spring-cloud-commons` 4.3.3: `SimpleDiscoveryProperties#instances`, autoconfiguração e verificador de compatibilidade ligado;
  - `spring-boot-admin-server` 3.5.11: `metadata-keys-to-sanitize`, `InstanceProxyProperties#ignoredHeaders` (`Cookie`, `Set-Cookie`, `Authorization`), `starter-web` opcional no pom do SBA;
  - `DefaultServiceInstanceConverter`, com `/actuator` como padrão;
  - `BasicAuthHttpHeaderProvider`, `InstancesController` e `ApplicationsController`;
  - `login.html` e a mensagem genérica do SBA.
- **Actuator (lote 1):**
  - metadados de `spring-boot-actuator(-autoconfigure)` 3.5.16: `management.endpoints.access.default`, `*.access`, `health.show-details`/`show-components`/`roles`, `info.env.enabled`;
  - `javap Access`: `NONE`, `READ_ONLY`, `UNRESTRICTED`;
  - `javap BasicAuthenticationFilter(AuthenticationManager)` no Security 6.5.11;
  - `springdoc.show-actuator` com padrão `false` (2.8.17).
- **`csrf.spa()`**: não existe no Spring Security 6.5.11 (`javap` de `CsrfConfigurer`).
- **`<Dockerfile>.dockerignore`**: respeitado pelo BuildKit no `docker build` e no Compose (T14 e T17: contexto de 51,56 kB com o `admin-server/target/` presente).
- **`SameSite=Strict`** no cookie de sessão real: confirmado na T17 (`Set-Cookie: JSESSIONID=<omitido>; Path=/; HttpOnly; SameSite=Strict`).
- **Formulário de login do SBA 3.5.11** (revisão, 01/12/2026): `login-*.js` com `method:"post"` e sem `action`; o `redirectTo` vem do `sba-*.js` (`login?redirectTo=...&error=401`). Base da limitação S1 abaixo.

## Revisões
Diff `.review/spec006.diff` (`86ca021..4b0570a`, sem `docs/sdd` e `docs/memory`; 43 arquivos), que inclui as correções E1–E3 (`4629002`).

| Revisor | Bloqueantes | Sugestões | Situação |
|---|---|---|---|
| code-reviewer | 0 | 11 | Javadocs e ADR corrigidos; demais registradas abaixo |
| security-reviewer | 0 | 3 + 3 riscos residuais | S3 corrigida; S1 e S2 registradas como limitação (decisão do usuário, opção B, 01/12/2026); riscos no README |

**Aplicadas (só texto, sem mudança de comportamento):**
- `AdminSecurityConfiguration`: o Javadoc agora diz que o `/actuator/health` do Admin fica atrás do login (code S3, segurança S3) e que o `csrf.spa()` não existe no 6.5.11, conferido com `javap` (code S4).
- `SecurityConfiguration`: o Javadoc fala em "cadeia das rotas de negócio" e aponta para a cadeia do Actuator (code S5).
- `EmployeeRepository#findByIdForUpdate`: o Javadoc cita a reativação (E1) e a ordem obrigatória das travas, funcionário antes da conta (code S6).
- ADR 0004: data duplicada removida, risco de compatibilidade marcado como resolvido, BuildKit conferido e riscos aceitos registrados (code S10). Cabeçalho do design: ADR "Aceito".
- README, "Limitações conhecidas": redirecionamento do login do painel (segurança S1), registro manual de instâncias (segurança S2) e custo do health público (BCrypt e cerca de 30 s com o banco fora; riscos residuais da segurança).
- Depois desses ajustes, `clean verify` da raiz e do Admin repetidos: ver a nota no fim desta seção.

**Não aplicadas (decisão do usuário: opção B, só registrar):**
- Segurança S1: `redirectTo` aceita URL externa depois do login do painel. Painel só em `127.0.0.1`. Correção possível: aceitar só caminhos relativos ou remover o `setTargetUrlParameter`, com teste antes.
- Segurança S2: `POST`/`DELETE /instances` abertos para quem está logado. Uma instância falsa `user-api` passaria a receber a credencial técnica (e permitiria SSRF pelo proxy). Correção possível: `denyAll()` nesses dois caminhos, com teste.
- Code S1: a cadeia do Actuator reaproveita o `ProblemDetailAccessDeniedHandler`, cujo `detail` fala de troca de senha. Hoje o caminho não é alcançável (o único usuário tem `ROLE_ACTUATOR`); o design pede esse handler.
- Code S2: o ramo de 500 do `ActuatorAuthenticationEntryPoint` é defensivo e não é alcançável com o `InMemoryUserDetailsManager`; o bloco se repete no `ProblemDetailAuthenticationEntryPoint`, e o título "Não autenticado" aparece em três classes. O design 006 (linha 156) exige o ramo.
- Code S7: a regra do ArchUnit `demoAccountFactoryOnlyUsedByDemoSeed` amarra a assinatura exata de `newDemoAccount` e não foi testada contra uma violação real.
- Code S8: ver R006-07 CA-03 (evidência fraca).
- Code S9: `ActuatorSecurityIT#logsNeverContainTechnicalPasswordOrAuthorization` usa `doesNotContain("Authorization")`, que falharia com uma pilha contendo `AuthorizationFilter` (falso positivo, não falso negativo).
- Code S11: a prova do E1 (ordem de travas) é `ReactivateEmployeeServiceTest#readsTargetWithLockInsideTransaction`. O `EmployeeOperationsIT#concurrentReactivationAndPasswordResetNeverReturn500` passava antes da correção e fica só como regressão (já registrado na verification da 003).

**`verify` depois dos ajustes (orquestrador, 01/12/2026):**
- `.\mvnw.cmd -B -q clean verify`: código 0, Surefire 1244 e Failsafe 442, 0 falhas; cobertura total 2090/2127 linhas, igual à anterior.
- `.\mvnw.cmd -B -q -f admin-server/pom.xml clean verify`: código 0, 29 testes, 0 falhas.

## Pendências
- R006-08 CA-02 e CA-03: só evidência manual (T17), como previsto na matriz do design.
- R006-08 CA-05: OFFLINE no lugar de DOWN (estado equivalente).
- Sugestões não aplicadas: lista acima.
