# 005 — Qualidade e integração contínua (Fase 4): verificação

> **Atualizado em 01/12/2026, à noite.** A T15 (demonstração de falha no CI) foi concluída, veja "Demonstração de falha (T15)". Falta só a T16 (pull request para a `main`), e a linha que depende dela continua como **pendente**.

- **Data:** 01/12/2026
- **Commit verificado:** `86ca021` (branch `feat/fase-3-seguranca`), árvore limpa em `src/`.
- **Comando executado:** `.\mvnw.cmd -q clean verify`, no PowerShell 5.1, com o Docker Desktop ligado; PostgreSQL 17 real via Testcontainers.
- **Resultado:** código de saída **0**.
  - Surefire: **1225 testes, 0 falhas, 0 erros, 0 ignorados**. Failsafe: **420 testes, 0 falhas, 0 erros, 0 ignorados**.
  - As três regras do JaCoCo (`check-total`, `check-domain`, `check-application`) rodaram no mesmo `verify`; o código 0 indica que nenhuma foi violada.
  - Cobertura de linhas (`target/site/jacoco/jacoco.csv`, unitários + `*IT`):

    | Camada | Cobertura | Linhas | Meta |
    |---|---|---|---|
    | `domain` | **97,61%** | 530/543 | ≥ 90% |
    | `application` | **99,53%** | 634/637 | ≥ 90% |
    | total | **98,21%** | 2030/2067 | ≥ 80% |
    | `adapter` (informativo) | 97,91% | 701/716 | — |
    | `infrastructure` (informativo) | 97,62% | 164/168 | — |

  - Relatórios gerados: `target/site/jacoco/`, `target/site/jacoco-domain/` e `target/site/jacoco-application/`.
  - `target/site/jacoco/jacoco-sessions.html` lista **duas sessões**, uma da JVM do Surefire e outra da do Failsafe.
  - Saída do `verify` gravada em arquivo (7013 linhas): **0** ocorrências de "loaded dynamically" ou "self-attaching" (aviso do agente dinâmico); **0** de `BEGIN PRIVATE KEY` e de prefixo BCrypt.
- **Lote 1 (registro em `docs/memory/current-state.md`):** `verify` com as três metas atendidas e números no agente de `domain` 98,15%, `application` 99,47% e total 97,94%. Não houve déficit de cobertura na T03.

## Execuções do CI (GitHub Actions, `paulo-ricardo-ffg/user-api`, privado)
Conferidas com `gh run list` e `gh run view --json` (passos e artefatos) em 01/12/2026. Workflow `CI`, evento `push`, branch `ci-test` (só de testes; nunca mesclada na `main`).

| Execução | Commit | Resultado | Duração | Observações |
|---|---|---|---|---|
| [46625602369](https://github.com/paulo-ricardo-ffg/user-api/actions/runs/46625602369) | `56ca534` | **falhou** | 3m13s | Checkout, Java 21, wrapper (SHA-256 validado) e `verify` verdes; log com Surefire 1129 e Failsafe 139, 0 falhas. Falhou só "Imagem Docker": a `eclipse-temurin` não tem `unzip`, então o `mvnw` baixava o `.tar.gz`, cujo hash difere do `.zip`. Corrigido em `cef8f9c` (`unzip` só no estágio de build do `Dockerfile`). Artefato `relatorios` publicado mesmo com a falha |
| [46628578508](https://github.com/paulo-ricardo-ffg/user-api/actions/runs/46628578508) | `cef8f9c` | verde | 4m46s | Todos os passos verdes, inclusive a imagem; artefato `relatorios` |
| [46653055447](https://github.com/paulo-ricardo-ffg/user-api/actions/runs/46653055447) | `3f3843a` | verde | 12m41s | Todos os passos verdes; artefato `relatorios` |
| [46656345703](https://github.com/paulo-ricardo-ffg/user-api/actions/runs/46656345703) | `b612848` | verde | 7m8s | Cache restaurado ("cache restored" no log); Surefire **1218** e Failsafe **417**, 0 falhas, 0 ignorados, iguais ao `clean verify` local do mesmo conteúdo; log de 7890 linhas sem `eyJ`, sem prefixo BCrypt, sem `PRIVATE KEY` e sem as senhas de demonstração (busca refeita nesta verificação) |

Execuções seguintes, depois do registro acima: `86ca021` (run `46662881514`, verde), `a70017e` (run `46712584050`, verde) e `4b0570a` (run `46724841448`, verde, já com o job do Admin da spec 006).

### Demonstração de falha (T15, 01/12/2026)
Feita numa worktree temporária com a branch local `ci-test`. Os 2 commits e os 2 pushes tiveram aprovação do usuário. Nenhum `--force`, e nada foi mesclado.

| Execução | Commit | Resultado | Observações |
|---|---|---|---|
| [46730823649](https://github.com/paulo-ricardo-ffg/user-api/actions/runs/46730823649) | `fc7e056` (falha proposital no `EmailTest#normalizesTrimAndLowercase`, em cima do `431503b`) | **falhou** | Job `Verify e imagem` vermelho no passo Verify: `Tests run: 1244, Failures: 1`, `EmailTest.normalizesTrimAndLowercase <<< FAILURE!`, `but was: "ana.souza@itau-unibanco.com.br"`, `BUILD FAILURE`. O job `Admin server` ficou verde, porque não depende do teste. Artefatos `relatorios` (1,18 MB) e `relatorios-admin-server` (34 KB) publicados mesmo com a falha |
| [46731557743](https://github.com/paulo-ricardo-ffg/user-api/actions/runs/46731557743) | `f69a1dd` (revert do `fc7e056`) | **verde** | Job `Verify e imagem` (5m11s): Surefire 1244 e Failsafe 442, 0 falhas. Job `Admin server` (1m42s): 29 testes, 0 falhas. Artefatos `relatorios` (2,38 MB) e `relatorios-admin-server` (34 KB) |

- Falha confirmada localmente antes do push: `.\mvnw.cmd -B -q test -Dtest=EmailTest` → 1 falha em 30.
- A árvore do `f69a1dd` é idêntica à do `431503b`, que é o último commit da branch de trabalho (`git diff --quiet 431503b f69a1dd`, código 0).

Observação sobre a execução `46625602369`: o log mostra **Surefire 1129**, e a memória registra 1130 no `verify` local daquele lote. Aquele `verify` local não era `clean`, e um relatório velho pode ter inflado a contagem, como já aconteceu com o 1166/1165 da spec 004. Não reproduzi a causa. O Failsafe (139) coincide. Na execução `46656345703`, com `clean verify` local, os números coincidem exatamente.

Legenda: ✅ passou (teste automatizado no `verify`); 🔎 conferido por inspeção, execução do CI ou registro; ⏳ pendente.

| Requisito | Critério | Tarefa | Teste / evidência | Resultado |
|---|---|---|---|---|
| R005-01 | CA-01 | T06, T08 | `.github/workflows/ci.yml`: `on: push` sem filtro de branch; `runs-on: ubuntu-latest`; `actions/setup-java@v6` com Temurin `'21'`; passo `./mvnw -B -ntp verify`. Execuções acima, todas disparadas por `push` na `ci-test` | 🔎 |
| R005-01 | CA-02 | T06, T16 | `pull_request` com `branches: [main]` no workflow (inspeção). Execução em pull request: **pendente (T16)** | ⏳ |
| R005-01 | CA-03 | T08, T13 | Execuções `46628578508`, `46653055447` e `46656345703`: passo `Verify` verde; `46656345703` com Failsafe 417 igual ao local, 0 falhas, 0 ignorados | 🔎 |
| R005-01 | CA-04 | T15 | Run `46730823649` (commit `fc7e056`, com um teste quebrado de propósito): execução **falhou** no passo Verify. Depois do revert, o run seguinte ficou verde (ver "Demonstração de falha") | 🔎 |
| R005-02 | CA-01 | T06, T08 | Passo "Imagem Docker (somente build, sem push)" (`docker build --tag user-api:ci .`) verde em `46628578508`, `46653055447` e `46656345703`; falhou em `46625602369` (causa e correção acima) | 🔎 |
| R005-02 | CA-02 | T06 | Inspeção do workflow: nenhum `docker push`, `docker login` nem action de registro | 🔎 |
| R005-03 | CA-01 | T06 | Inspeção do workflow: nenhum `secrets.`, `permissions: contents: read`, sem `env:` sensível. Chaves e senhas de teste geradas no próprio teste (`TestJwtKeys`, `AuthFixtures`) | 🔎 |
| R005-03 | CA-02 | T13 | `46656345703`: log do `setup-java` com o cache do Maven restaurado (4 ocorrências de "cache restored"), sem mudança no `pom.xml` desde o envio anterior | 🔎 |
| R005-03 | CA-03 | T08, T13, T15 | Artefato `relatorios` (`target/surefire-reports/`, `target/failsafe-reports/`, `target/site/`; `if: always()`) presente nas quatro execuções, inclusive na que falhou (falha no passo de imagem). Com o **`verify` vermelho**, no run `46730823649`, os artefatos `relatorios` (1,18 MB) e `relatorios-admin-server` também foram publicados | 🔎 |
| R005-03 | CA-04 | T08, T13 | Busca nos logs de `46625602369` (5865 linhas) e `46656345703` (7890 linhas): 0 ocorrências de `eyJ`, de `$2a$`/`$2b$`/`$2y$`, de `PRIVATE KEY` e das senhas de demonstração | 🔎 |
| R005-04 | CA-01 | T02, T03 | `clean verify` acima: código 0, com as três execuções `check` na fase `verify`, depois do Failsafe; domain 97,61%, application 99,53%, total 98,21% | ✅ |
| R005-04 | CA-02 | T04 | Demonstração local com o `minimum` de `check-domain` elevado temporariamente e restaurado, sem commit: **concluída**, segundo o `tasks.md`. A saída com "Rule violated ..." não foi guardada em arquivo nem copiada para a memória, e não reexecutei (exigiria alterar o `pom.xml`) | 🔎 |
| R005-04 | CA-03 | T02 | Busca por `<exclude`/`<excludes` no `pom.xml`: 0 ocorrências. As execuções `report-domain`/`check-domain` e `report-application`/`check-application` usam só `includes` (recorte da meta) | 🔎 |
| R005-04 | CA-04 | T02 | `target/site/jacoco/index.html`, `jacoco-domain/index.html` e `jacoco-application/index.html` gerados pelo `verify` a partir do mesmo `jacoco.exec`; os números acima vêm do `jacoco.csv` desse relatório | 🔎 |
| R005-05 | CA-01 | T01 | `pom.xml`: Surefire e Failsafe com `<argLine>@{argLine} -javaagent:${org.mockito:mockito-core:jar}</argLine>`. Saída do `clean verify`: 0 ocorrências de "loaded dynamically" e de "self-attaching"; todos os testes passaram | ✅ 🔎 |
| R005-05 | CA-02 | T01, T02 | `jacoco-sessions.html` com duas sessões (Surefire e Failsafe); relatório e metas gerados com o agente do Mockito ativo | 🔎 |
| R005-06 | CA-01 | T09, T11 | `ContentNegotiationWebTest#textPlainOnCreateEmployeeReturns415ProblemWithoutEcho`; `ApiExceptionHandlerTest#unsupportedMediaTypeUsesFixedPortugueseText`; `UserApiApplicationIT#unsupportedMediaTypeReturns415ProblemEndToEnd`; `EmployeeControllerPostTest#rejectsNonJsonContentType`; `EmployeeControllerPatchTest#nonJsonContentTypeReturns415` | ✅ |
| R005-06 | CA-02 | T09 | `ContentNegotiationWebTest#missingContentTypeOnLoginReturns415Problem` | ✅ |
| R005-06 | CA-03 | T09 | `ContentNegotiationWebTest#unacceptableAcceptReturns406Problem`; `ApiExceptionHandlerTest#notAcceptableUsesFixedPortugueseText`. **Dúvida 11 = A aplicada:** 406 em `application/problem+json` | ✅ |
| R005-07 | CA-01 | T10, T11 | `DuplicateJsonKeyWebTest#duplicateEmailOnCreateIs400AndUseCaseNotCalled`; `UserApiApplicationIT#duplicateKeyReturns400AndCreatesNothingEndToEnd`. **Dúvida 5 = A aplicada:** `spring.jackson.parser.strict-duplicate-detection: true` no `application.yaml` (propriedade conferida com `javap`) | ✅ |
| R005-07 | CA-02 | T10 | `DuplicateJsonKeyWebTest#duplicateNameOnPatchIs400AndUseCaseNotCalled` | ✅ |
| R005-07 | CA-03 | T10 | `DuplicateJsonKeyWebTest#duplicatePasswordOnLoginIs400WithoutAttemptOrEcho` (porta de login não chamada; resposta e log sem o valor) | ✅ |
| R005-08 | CA-01 | T11, T12 | `UserApiApplicationIT#encodedNulInPathDoesNotRevealServerInternals` (servidor real; `GET /employees/%00` → 400 HTML do Tomcat sem versão e sem stack trace). T12 não aplicável, porque o teste passou sem correção | ✅ |
| R005-09 | CA-01 | T05 | `.mvn/wrapper/maven-wrapper.properties`: `distributionType=only-script`; `distributionUrl=.../apache-maven-3.10.2-bin.zip`; `distributionSha256Sum=7d69999d218e025cf1c14691ba748a09706e47999bd505009403cef9d757c2df`. O SHA-256 foi calculado depois de validar o zip contra o SHA-512 oficial (memória). As URLs e os valores do SHA-512 não foram registrados por escrito (pendência) | 🔎 |
| R005-09 | CA-02 | T05, T08 | Passo "Maven Wrapper (baixa e valida o SHA-256 da distribuição)" (`./mvnw -B -v`) verde nas quatro execuções; em `46625602369`, primeira execução e sem cache, o wrapper validou o download no executor | 🔎 |
| R005-09 | CA-03 | T05 | Demonstração local com valor errado (`MAVEN_USER_HOME` temporário, sem commit): **concluída**, segundo o `tasks.md`. A saída do erro de validação não foi guardada em arquivo | 🔎 |
| R005-10 | CA-01 | T14 | README: "Integração contínua" (gatilhos, `ci-test`, o que verifica, artefatos) e "Testes e cobertura" (metas, relatórios por camada, unitários + `*IT`) | 🔎 |
| R005-10 | CA-02 | T14 | README, "Limitações conhecidas": "Sem CD"; actions fixadas pela tag maior; sem verificação de vulnerabilidades; usuário do banco superusuário (Dúvida 10); sem limite de corpo (Dúvida 9); `\p{Cf}` e sem `CHECK` no nome (Dúvida 8) | 🔎 |
| R005-10 | CA-03 | T14, T17 | `AI_USAGE.md`: entradas da Fase 4 (spec 005), escritas em 01/12/2026 | 🔎 |

### Testes novos desta spec
- `ApiExceptionHandlerTest#unsupportedMediaTypeUsesFixedPortugueseText`, `#notAcceptableUsesFixedPortugueseText`.
- `ContentNegotiationWebTest` (3).
- `DuplicateJsonKeyWebTest` (3).
- `UserApiApplicationIT#unsupportedMediaTypeReturns415ProblemEndToEnd`, `#duplicateKeyReturns400AndCreatesNothingEndToEnd`, `#encodedNulInPathDoesNotRevealServerInternals`.

### Nomes do `tasks.md` que diferem do código
| Tasks | Código | Observação |
|---|---|---|
| `ContentNegotiationWebTest#unacceptableAcceptReturns406WithoutBody` (alternativa B da Dúvida 11) | `#unacceptableAcceptReturns406Problem` | A alternativa A funcionou; o nome B não foi usado |

### Observações
- T07 (remoto `paulo-ricardo-ffg/user-api`, privado, `origin` por SSH) e T08 (primeiro envio de `56ca534`, run `46625602369`): concluídas em 01/12/2026, já marcadas no `tasks.md`.
- O modo do `mvnw` no índice é `100755` (`git ls-files -s mvnw`), corrigido na T06.

## Revisões
| Revisor | Bloqueantes | Sugestões | Situação |
|---|---|---|---|
| code-reviewer (`.review/fase3-main.diff`, `221f0c0..3f3843a`, inclui o lote 1 desta spec: CI, `pom.xml`, wrapper) | 0 | Gerais da Fase 3 | Concluída em 01/12/2026 |
| security-reviewer (mesmo diff) | 0 | Risco residual: actions fixadas pela tag maior | Registrado no README |
| code-reviewer e security-reviewer sobre o intervalo `3f3843a..86ca021` (inclui o lote 2 desta spec, `b612848`: 406/415, chave JSON duplicada e `application.yaml`), em 01/12/2026 | 0 | Achados gerais (deadlock E1, demo em `127.0.0.1`, pilha no log do 500), corrigidos em `4629002` | Concluída. Com a revisão de `221f0c0..3f3843a`, cobre o diff completo desta spec (T17) |

## Pendências
- **T16:** pull request da branch de trabalho para a `main`, com o workflow visível e verde (R005-01 CA-02).
- Evidência fraca: as saídas das demonstrações locais da T04 (meta violada) e da T05 (checksum errado) e o SHA-512 oficial da T05 não foram guardados.
