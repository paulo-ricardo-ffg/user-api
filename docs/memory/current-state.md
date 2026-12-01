# Estado atual

> Atualize ao fim de cada tarefa relevante. Qualquer sessão nova começa lendo este arquivo.

- **Atualizado em:** 01/12/2026
- **Fase:** 3 — segurança, na branch local `feat/fase-3-seguranca` (merge na `main` só ao fim da fase, com aprovação)

## >>> PROJETO PUBLICADO (01/12/2026, 20h12 UTC) <<<
- Commit `4bb9ab2` (fechamento) com push.
- **PR #1** (`feat/fase-3-seguranca` → `main`) com CI verde no evento `pull_request` (run `46733002164`), o que conclui a 005 T16. **Merge** pelo usuário (`c7afd65`).
- **Repositório `paulo-ricardo-ffg/user-api` PÚBLICO**, com a `main` como branch padrão.
- O CI da `main` depois do merge é o run `46735032652`: **verde** em `c7afd65`, com os dois jobs.
  - Conferido contra falso positivo: todos os passos rodaram. Só foi pulado o relatório que roda após falha.
  - Log com Surefire 1244, Failsafe 442 e Admin 29, todos com 0 falhas e 0 ignorados; 3× "All coverage checks have been met."; as duas imagens construídas.
  - A árvore do `c7afd65` é idêntica à do `4bb9ab2` (`57ca2b1517`).
- Esta atualização da memória vai por uma branch `docs/memoria-final` e um PR novo, cada passo com aprovação.
- O `git fetch` local não funciona por SSH sem a passphrase; para conferir o remoto, usar `gh api`.
- Branches `feat/fase-3-seguranca` e `ci-test` mantidas, assim como as worktrees.
- Se houver ajuste depois disso: branch nova a partir da `main`, PR, e cada passo com aprovação.

## >>> FECHAMENTO (01/12/2026, noite) — histórico <<<
- **Specs 001–006 concluídas.**
  - T20 da 006 em `431503b`.
  - 005 T15 concluída na `ci-test`: `fc7e056` (falha proposital, run `46730823649` vermelho) e `f69a1dd` (revert, run `46731557743` verde, Surefire 1244, Failsafe 442, Admin 29). A branch `ci-test` e a worktree `.claude/worktrees/ci-test-demo` **ficam** (decisão do usuário).
- `AI_USAGE.md` completo (Fases 3, 4 e 5); verification da 005 atualizada; T15 e T17 da 005 marcadas.
- Histórico Git conferido antes da publicação: sem chaves, tokens ou hashes reais. Só há valores fictícios e chaves geradas nos testes.
- **O usuário confirmou de antemão (01/12/2026) os itens 1 a 7:**
  1. revert e push;
  2. (não remover a `ci-test`);
  3. `AI_USAGE.md` e fim de fase;
  4. commit `docs` e push da `feat/fase-3-seguranca`;
  5. PR para a `main`;
  6. merge;
  7. repositório público.
  
  Os comandos de commit, push, PR, merge e `gh repo edit` são rodados pelo usuário.
- **Sequência:**
  1. commit `docs` (fechamento);
  2. push `feat/fase-3-seguranca` → `origin`;
  3. `gh pr create` (corpo em `.review/pr-body.md`);
  4. CI do PR verde (fecha a 005 T16 e o R005-01 CA-02);
  5. `gh pr merge --merge` (sem apagar a branch);
  6. `gh repo edit --visibility public`.
  
  Depois de cada passo, conferir e registrar aqui.

## >>> RETOMADA (histórico; atualizado em 01/12/2026, à tarde) <<<
**Situação:**
- Branch `feat/fase-3-seguranca`, último commit **`4629002`** (E1–E3, gravado em 01/12/2026, ainda sem push). O `86ca021` teve push para a `ci-test`, com CI verde (run `46662881514`).
- **E1–E3 concluídos:** `clean verify` do orquestrador com código 0, Surefire 1228 e Failsafe 421. Gravados em `4629002`. O item 1 abaixo é histórico.
- A verification da 003 já tem a 2ª revisão e o E1, com evidência fraca registrada.
- **Commit `docs` gravado em `a70017e`** (01/12/2026), com o item 2 abaixo, as tasks da 006 e a verification da 003.
- **Push de `a70017e` para a `ci-test` feito pelo usuário** (01/12/2026). O CI run `46712584050` estava em andamento: conferir o resultado com `gh run view 46712584050`.
- **006 lote 1 concluído pelo `java-developer`** na worktree:
  - `clean verify` lá: código 0, Surefire 1239, Failsafe 441; cobertura domain 97,61%, application 99,53% e total 98,26%;
  - `POST /actuator/shutdown` → 404;
  - `build-info.properties` presente no JAR;
  - diff da `SecurityConfiguration` vazio.
- **Fontes conferidas pelo agente, para a verification da 006:**
  - metadados de `spring-boot-actuator(-autoconfigure)-3.5.16`: `management.endpoints.access.default`, `*.access`, `health.show-details/show-components/roles`, `info.env.enabled`;
  - `javap Access` dá `NONE`, `READ_ONLY` e `UNRESTRICTED`;
  - `javap BasicAuthenticationFilter(AuthenticationManager)` no Security 6.5.11;
  - `springdoc.show-actuator`, padrão `false` (2.8.17).
- **Integrado na pasta principal** (12 arquivos copiados, sem conflito). O `clean verify` do orquestrador foi lançado (log em `%TEMP%\verify-006-lote1.log`).
- **Lote 1 da 006 gravado em `50c571a`** (01/12/2026). `clean verify` do orquestrador: código 0, Surefire 1242, Failsafe 442. Ainda sem push.
- **T09 concluída pelo orquestrador**: conferências nos JARs registradas no fim do design da 006 (commons 4.3.3, padrões do SBA, `starter-web` obrigatório). Design e tasks ainda sem commit.
- **006 lote 2: T10–T13 concluídas pelo `java-developer`**, ainda sem commit.
  - Verify do Admin rodado pelo orquestrador: código 0, 28 testes. Verify da raiz (agente): 1242/442 inalterados.
  - Desvio aceito e registrado no design: `TechnicalCredentialCheck`, porque o marcador sem padrão não derrubava a subida.
- **CI do `a70017e` verde** (run `46712584050`).
- **T14 concluída pelo `devops-docs`:** `docker build` com código 0, contexto de 51,56 kB, `id -u` = 999 (conferido pelo orquestrador). Imagem `user-api-admin:local`. O `Dockerfile` e o `.dockerignore` da raiz ficaram sem diff.
- **Lote 2 da 006 gravado em `ddcc98f`** (01/12/2026). Sem push: `50c571a` e `ddcc98f` vão juntos ao fim do lote 3, porque a T18 precisa do push.
- **LOTE 3 CONCLUÍDO PELO `devops-docs` (01/12/2026), sem commit.** O aviso de encerramento logo abaixo é histórico.
  - Evidências em `.review/006-lote3-evidencias.md`.
  - `clean verify` (agente): Surefire 1244, Failsafe 442.
  - Fumaça `userapi-smoke-006-2`: 163 OK, 0 falhas.
  - T17 em `userapi-006-real-2`: UP em 34 s; `SameSite=Strict` confirmado; logs limpos.
  - Volumes novos preservados: `userapi-smoke-006-{1,2}`, `userapi-006-real-{1,2,3}`.
  - **Decisões do orquestrador:**
    - banco parado → o painel mostra OFFLINE, que é o "estado equivalente" que o R006-08 CA-05 admite; registrar na verification;
    - fumaça com o Flyway V1–V5, correção do valor esperado.
  - **Pergunta aberta ao usuário: logout do painel dá 403 no uso real** (o `XSRF-TOKEN` não é reemitido depois do login; o teste passava com `with(csrf())`). Isso viola o R006-07 CA-04. Opções:
    - A) filtro que carrega o token CSRF a cada requisição, com teste antes (recomendada);
    - B) registrar como limitação.
  - **O usuário escolheu A** (01/12/2026), já registrado no design ("Ajustes da execução real"). A correção foi delegada ao `java-developer` (só `AdminSecurityConfiguration` e `AdminSecurityTest`, com teste antes).
  - **Correção do logout concluída:** `CsrfCookieFilter`, porque o `csrf.spa()` não existe no 6.5.11. O teste falhou antes da correção.
  - `verify` do orquestrador: Admin com código 0 e 29 testes; raiz com código 0, 1244 e 442.
  - **Logout provado no Compose real** `userapi-006-logout-1`, com a imagem posterior à correção. Evidência em `.review/006-lote3-evidencias.md`; volume preservado.
  - T15, T16, T17 e T19 concluídas; T18 em andamento (falta o CI).
  - **Lote 3 gravado em `4b0570a`.** O usuário fez o push de `50c571a`..`4b0570a` para a `ci-test`.
  - **CI run `46724841448` verde (T18 concluída; o `tasks.md` foi marcado sem commit):**
    - job `admin-server` com 29 testes (1m39s);
    - job `build` com Surefire 1244 e Failsafe 442 (6m49s);
    - artefatos `relatorios` (2,38 MB) e `relatorios-admin-server` (34 KB);
    - log de 13205 linhas sem chave privada, BCrypt, JWT ou "generated security password".
  - **T20 EM ANDAMENTO (sessão nova de 01/12/2026, noite):**
    - diff `.review/spec006.diff` regenerado (`86ca021..4b0570a`, sem `docs/sdd` e `docs/memory`; 43 arquivos, inclui o E1–E3);
    - `code-reviewer` e `security-reviewer` disparados em paralelo sobre esse diff;
    - `clean verify` da raiz e do Admin rodando em sequência (logs em `%TEMP%\verify-t20-raiz.log` e `%TEMP%\verify-t20-admin.log`).
    - **Resultados (commit `4b0570a`):**
      - `clean verify` da raiz: código 0, Surefire 1244 e Failsafe 442, 0 falhas; cobertura domain 97,61% (530/543), application 99,53% (634/637) e total 98,26% (2090/2127).
      - Admin: código 0, 29 testes, 0 falhas.
    - **Revisões: 0 bloqueantes.**
      - security-reviewer:
        - S1: `redirectTo` no login do painel aceita URL externa. Conferido no JAR: o formulário do SBA é `method=post` sem `action`, então a query vai junto no envio.
        - S2: `POST`/`DELETE /instances` permite registrar uma instância falsa `user-api`, que passaria a receber a credencial técnica.
        - S3: Javadoc da linha 35.
        - Riscos para o README: BCrypt no health público e health preso cerca de 30 s com o banco fora.
      - code-reviewer:
        - S1: 403 com texto de troca de senha na cadeia do Actuator;
        - S2: ramo de 500 sem uso e duplicado;
        - S3 a S6: Javadocs;
        - S7: ArchUnit amarrado à assinatura;
        - S8: teste do erro genérico fraco;
        - S9: `doesNotContain("Authorization")` sujeito a falso positivo;
        - S10: ADR 0004 desatualizado;
        - S11: citar o `ReactivateEmployeeServiceTest#readsTargetWithLockInsideTransaction` como prova do E1.
    - **Usuário escolheu B (01/12/2026):** S1 e S2 da segurança ficam como limitação no README e no ADR 0004; só ajustes de texto. Aplicados:
      - Javadoc em `AdminSecurityConfiguration`, `SecurityConfiguration` e `EmployeeRepository`;
      - ADR 0004 e cabeçalho do design.
      - Os ajustes de teste (S7, S8, S9) e as sugestões S1, S2 e S11 do código ficam só registrados na verification.
    - `clean verify` depois dos ajustes: raiz com código 0 (1244/442); Admin com código 0 (29).
    - **T20 concluída:** `verification.md` da 006 escrita, `AI_USAGE.md` com as entradas da 006 (as specs 002–005 ainda faltam no `AI_USAGE.md`) e `tasks.md` com a T20 marcada.
    - **Commit da T20 gravado em `431503b`** (01/12/2026), ainda sem push.
    - **005 T15 EM ANDAMENTO:**
      - worktree `.claude/worktrees/ci-test-demo`, com a branch local `ci-test` criada a partir do `431503b`;
      - falha proposital no `EmailTest#normalizesTrimAndLowercase`, já no stage; a falha local foi confirmada (1 de 30);
      - mensagem em `<worktree>/.review/commit-msg.txt`.
      - Roteiro:
        1. o usuário faz o commit na worktree;
        2. o usuário faz o push com `git push origin ci-test:refs/heads/ci-test`, que é avanço rápido e já leva o `431503b`;
        3. conferir o run vermelho;
        4. `git revert --no-edit HEAD` (commit com aprovação);
        5. push;
        6. conferir o run verde;
        7. remover a worktree e a branch local `ci-test` (com aprovação).
      - Depois, registrar na verification da 005.
      - **Feito:**
        - commit `fc7e056` gravado; push do usuário;
        - **run `46730823649` VERMELHO**: o job `Verify e imagem` falhou no passo Verify (Surefire 1244 com 1 falha, `EmailTest.normalizesTrimAndLowercase`, `but was: "ana.souza@..."`, BUILD FAILURE); o job do Admin passou; artefatos `relatorios` (1,18 MB) e `relatorios-admin-server` (34 KB) presentes;
        - revert aplicado com `--no-commit`, árvore igual à do `431503b`, mensagem pronta; aguarda a aprovação do commit.
    - **Antes era:** commit `docs` da T20, aguardando aprovação. Depois, seguir a fila: 005 T15 (falha demonstrada), `AI_USAGE.md` das specs 002–005, fim de fase, PR, merge e repositório público.
    - Depois: escrever a `verification.md` da 006 (as evidências do lote 3 estão em `.review/006-lote3-evidencias.md`), atualizar o `AI_USAGE.md` e propor o commit `docs` (que inclui o `tasks.md` com a T18 marcada).
    - Worktrees antigas (`agent-acd3…` = 005 lote 1/`56ca534`, `agent-aad7…` = 004 lote 1/`3f3843a`, `agent-a8b4…` = 005 T09–T12/`b612848`, `agent-a957…` = 006 lote 1/`50c571a`), todas já integradas: **o usuário decidiu deixar como estão (01/12/2026)**. Não propor a remoção de novo.
  - **Próximo: T20** (verification da 006, revisões `code-reviewer` + `security-reviewer` sobre `86ca021..4b0570a`, `AI_USAGE.md`). Depois: push de `50c571a` + `ddcc98f` + lote 3 para a `ci-test`, link do CI com os 2 jobs (fecha a T18) e T20 (verification e revisões).
- (histórico) **SESSÃO ENCERRADA PELO USUÁRIO com o lote 3 em andamento (01/12/2026).**
  - O agente do lote 3 não entregou o relatório.
  - Na pasta principal, sem commit: `.env.example`, `.github/workflows/ci.yml`, `README.md`, `docker-compose.yml`, `scripts/smoke-test.ps1` e o novo `src/test/.../infrastructure/ActuatorConfigFilesTest.java`.
  - Nenhum projeto do Compose estava de pé no encerramento (`docker compose ls` vazio).
  - Numa sessão nova:
    1. ler `.review/006-lote3-evidencias.md`, se existir, e o `git diff` desses arquivos;
    2. delegar a um `devops-docs` novo **terminar e revisar** as T15–T19 a partir do que existe, com as mesmas regras (variáveis só em memória, nenhum `.env`, volumes nunca apagados, projetos do Compose com nomes novos, sem commit);
    3. refazer o que não tiver evidência: fumaça, roteiro da T17 e comandos do README;
    4. rodar o `clean verify` do orquestrador e propor o commit;
    5. propor o push de `50c571a` + `ddcc98f` + o lote 3 para a `ci-test`.
- **Lote 3 (T15, T16, T18, T17 e T19) delegado ao `devops-docs`.** As variáveis ficam só em memória: o hook de segredos bloqueia qualquer acesso a `.env`. O rascunho das evidências fica em `.review/006-lote3-evidencias.md`.
- **Actuator dentro do Admin: o usuário escolheu A** (manter, atrás do login) em 01/12/2026. Registrado no design.
- No GitHub, `paulo-ricardo-ffg/user-api` é **privado**; a `main` (`221f0c0`, fim da Fase 2) está lá e é a branch padrão.
- Specs 001–004 implementadas; 005 sem a T15 (falha demonstrada) e sem a T16 (PR).

**Na pasta principal, sem commit** (conferir com `git status`):
1. **Correções E1–E3 da 2ª revisão** (aprovadas pelo usuário):
   - `ReactivateEmployeeService` com `findByIdForUpdate`;
   - `docker-compose.demo.yml` com `!override` em `127.0.0.1`;
   - log com pilha e constantes públicas do 500 no entry point;
   - Javadoc; regra do ArchUnit `demoAccountFactoryOnlyUsedByDemoSeed`;
   - frase no README.

   O E3.4 não foi aplicado (decisão: manter). O agente obteve Surefire 1228 e Failsafe 421. **Próximo passo: rodar o `.\mvnw.cmd -B -q clean verify` do orquestrador e, se der código 0, propor o commit `fix(review): ...`** com esses arquivos e com `docs/sdd/specs/003-autorizacao-operacoes/design.md` (nota do E1).
2. **Documentação para um commit `docs`:**
   - as 4 `verification.md` (002, 003, 004 e 005 parcial);
   - `docs/sdd/specs/006-spring-boot-admin/{requirements,design,tasks}.md`, aprovados;
   - `docs/adr/0004-*.md`, aceito;
   - `docs/sdd/specs/005-qualidade-ci/tasks.md` (T07/T08);
   - esta memória.

   Acrescentar à verification da 003: E1, um IT de regressão que não falhou antes da correção.

**Worktree pendente:** `.claude/worktrees/agent-a9579063c3c048e3f` (base `86ca021`) tem o **lote 1 da 006 (Actuator, T01–T08)**. Às 15h06 de 01/12 havia 12 arquivos: pom, yaml, `ActuatorSecurityConfiguration`, `ActuatorSecurityProperties`, `ActuatorAuthenticationEntryPoint` e 5 testes. O agente foi **retomado às 15h06**, já sabendo da linha 156. O `verify` do E1–E3 foi relançado na pasta principal. **A sessão foi encerrada pelo usuário logo depois.** Numa sessão nova:
1. Rodar de novo o `clean verify` da pasta principal (E1–E3).
2. Conferir o `git -C .claude/worktrees/agent-a9579063c3c048e3f status`.
3. Delegar a um `java-developer` novo a conclusão do lote 1 da 006 **nessa worktree**: trabalhar no diretório dela, revisar o que existe contra o `tasks.md` da 006 (T01–T08) e a linha 156 do design, e rodar o `verify` lá. Depois, integrar copiando os arquivos para a pasta principal.
- Numa sessão nova: `git -C .claude/worktrees/agent-a9579063c3c048e3f status`, ler o que existe e delegar ao `java-developer` para terminar o lote **nessa mesma worktree**, depois integrar copiando os arquivos.
- Avisar o agente que a linha 156 do design da 006 mudou: o log do 500 do Actuator registra a pilha e usa as constantes públicas do `ApiExceptionHandler`.

**Sessão nova de 01/12/2026 (noite):**
- `clean verify` do E1–E3 relançado na pasta principal (log em `%TEMP%\verify-e1e3.log`).
- Worktree conferida: 12 arquivos, como descrito acima.
- `java-developer` novo delegado para concluir T01–T08 na worktree. Primeiro ele copia, sem editar, os 3 arquivos do E3 (`ApiExceptionHandler`, `ProblemDetailAuthenticationEntryPoint` e o teste deste).
- `tasks.md` da 006, T03: texto alinhado ao design (log com a pilha, constantes públicas). O teste passou a se chamar `#logHasCauseWithStackAndUriWithoutCredential`.
- Esse ajuste do `tasks.md` vai no commit `docs`.

**Fila depois disso:**
1. 006 lote 2 (`admin-server`; a T09 confere `spring.cloud.discovery.client.simple.instances.*` no JAR `spring-cloud-commons` 2025.0.3).
2. 006 lote 3 (Compose, CI, README, execução real).
3. 006 lote 4 (verification e revisões).
4. 005 T15 (falha demonstrada na `ci-test`: commit + revert, cada um com aprovação).
5. `AI_USAGE.md`.
6. Fim de fase (aprovação).
7. 005 T16 (PR de `feat/fase-3-seguranca` para a `main`).
8. Merge.
9. Repositório público (aprovação).

**Regras práticas desta sessão:**
- **Push:** o usuário roda numa janela própria do PowerShell, porque a chave SSH tem passphrase.
- **Commit:** o usuário roda `!git commit -F .review/commit-msg.txt`, com primeira linha de no máximo 120 bytes.
- **Alterações no remoto (`gh repo edit` etc.):** o usuário roda com `! "/c/Program Files/GitHub CLI/gh.exe" ...`.
- **Ferramentas:**
  - o `gh` fica em `C:\Program Files\GitHub CLI\gh.exe`;
  - o Docker exige o PATH `C:\Users\Administrator\AppData\Local\Programs\DockerDesktop\resources\bin`;
  - o hook `block-destructive` dá falso positivo com alguns comandos encadeados: separe-os.
- **Limite de uso:** a memória é atualizada a cada passo. O usuário pode trocar de sessão a qualquer momento.

---
## Histórico detalhado da sessão de 01/12/2026
- **Último commit (registro antigo):** `56ca534` (CI, JaCoCo e checksum; lote 1 da 005). `verify`: código 0, Surefire 1130, Failsafe 139, metas do JaCoCo atendidas.
- **1º push feito em 01/12/2026** (`56ca534` → `ci-test`), pelo usuário numa janela própria do PowerShell. A chave SSH tem passphrase, e o `!` do Claude Code não consegue pedi-la (dá "Permission denied"). **Todo push é rodado pelo usuário fora do Claude Code.** CI run `46625602369` (005 T08) **falhou só no `docker build`**. O `verify` passou no CI, e o wrapper validou o SHA-256 no runner. Causa: a imagem `eclipse-temurin` não tem `unzip`, então o `mvnw` baixa o `.tar.gz`, cujo hash difere do `.zip`. A correção (instalar `unzip` só no estágio de build do `Dockerfile`) já foi feita pelo `devops-docs` durante a fumaça da 003 e ainda não está commitada; ela entra no commit do lote 4 da 003. Depois disso, um novo push (pelo usuário) deve deixar o CI verde.
- **Em andamento (subagentes, sessão de 01/12/2026; numa sessão nova, conferir o `git status` e a worktree antes de redelegar):**
  - `test-engineer`: 003 T19–T21 **CONCLUÍDAS** (`AuthorizationMatrixIT` 220, `ListingScopeIT` 7, `EmployeeOperationsIT` 14; apoio em `support/EmployeeHttp`, `PermissionScenario` e `AuthFixtures` ampliado). Nenhum defeito no código principal. Decisão do orquestrador: os 404 de "não visível" e "inexistente" diferem só no `instance` (é o caminho pedido pelo cliente), o que é aceito pelo R003-19 CA-02; registrar na verification.
  - **Lote 4 da 003 (T19–T24) integrado:** `verify` do orquestrador com código 0, Surefire 1130 e Failsafe 380. T19–T24 marcadas no `tasks.md`. Gravado em `cef8f9c`; push para a `ci-test` feito (CI `46628578508`). Falta a T25 (verification e revisões) junto com a T29 da 002.
  - `devops-docs`: 003 T22–T24 **CONCLUÍDAS** (sem commit). Fumaça `userapi-smoke-003-2`: 163 OK, 0 falhas. Insomnia: 44/44 requisições contra o Compose. README: 26 exemplos executados, todos OK depois de ajustar o texto sobre a ordem do cabeçalho `Allow`. ADR 0003 conferido (uma frase corrigida). Compose: app em todas as interfaces e banco em `127.0.0.1` (R003-20). `Dockerfile`: `unzip` instalado só no estágio de build (correção do CI). Decisão do orquestrador: manter, porque é interna, reversível e necessária para a validação aprovada na 005. Volumes preservados: `userapi-smoke-003-2`, `userapi-docs-003-1`, `userapi-readme-003-1`. Pendências: a linha "Sem CI" do README fica para a 005 T14; R003-14 CA-03 não entra na fumaça (coberto pelo `EmployeeOperationsIT`).
  - `java-developer`: 004 lote 1 (auditoria, V5) **CONCLUÍDO** na worktree `.claude/worktrees/agent-aad749740a4c41c93` (branch `worktree-agent-aad749740a4c41c93`, base `cf55fec`), sem commit. Na worktree: `verify` com código 0, Surefire 1165, Failsafe 161. **Integrado na branch principal em 01/12/2026** (40 arquivos copiados): `verify` do orquestrador com código 0, Surefire 1166 e Failsafe 402. T01–T08 marcadas. **Gravado em `3f3843a`**; push para a `ci-test` feito em 01/12/2026. A worktree pode ser removida, com aprovação. Para a verification: `MigrationUpgradeIT` (hasSize 5, versões 1–5), `UserApiApplicationIT` (versões 1–5), `*ServiceTest` com `@Mock AuditTrail`. Decisão interna: regra extra do ArchUnit `auditJpaRepositoryUsedOnlyByAuditAdapter`.
- **Delegados em 01/12/2026, depois do `3f3843a`:**
  - `java-developer`: 004 T09–T15 (perfil `demo`) na branch principal, só `src/**`.
  - `java-developer`: 005 T09–T12 **CONCLUÍDAS** na worktree `.claude/worktrees/agent-a8b4ebe145d85c586`, ainda sem integrar e sem commit.
    - Arquivos: 6 (`ApiExceptionHandler`, `application.yaml`, `UserApiApplicationIT`, `ApiExceptionHandlerTest` e os novos `ContentNegotiationWebTest` e `DuplicateJsonKeyWebTest`).
    - `verify` na worktree: código 0, Surefire 1173, Failsafe 405.
    - Dúvida 5 = A (propriedade conferida com `javap`). Dúvida 11 = A (406 em `problem+json`).
    - T12 não aplicável: `%00` dá 400 HTML do Tomcat sem versão e sem stack trace.
    - **Integrado em 01/12/2026.**
  - `java-developer`: 004 T09–T15 (perfil `demo`) **CONCLUÍDAS**.
    - Senhas fictícias `Demo-Pessoas-2026!` e `Demo-Admin-2026!` no `application-demo.yaml`; o README da T17 usa as mesmas.
    - Testes extras a registrar na verification: `SeedDemoDataServiceTest` com 27 execuções; `demoPropertiesAreMasked`, `demoYamlBindsSixPeopleOfTheScenario`, `toCommandCopiesPeopleAndPasswords` e `warnsEvenWhenSeedFails`.
    - O 1166 anterior incluía um relatório velho (`TmpMatrixDiagnosticTest`); a base limpa era 1165.
  - **`clean verify` do orquestrador com 004 lote 2 e 005 lote 2 integrados: código 0, Surefire 1218, Failsafe 417.** **Gravados: `12e81ca` (004 lote 2) e `b612848` (005 T09–T12)**; push para a `ci-test` feito em 01/12/2026. 005 T13 **concluída**: run `46656345703` verde (7m05s), cache do Maven e do wrapper restaurado, Surefire 1218 e Failsafe 417 iguais ao local, log de 7890 linhas sem chave privada, hash BCrypt ou JWT. CI do `3f3843a` verde (run `46653055447`, 12m37s). Designs da 002 e da 003 já atualizados com A1/B1, sem commit, para irem junto da correção.
  - `security-reviewer` e `code-reviewer`: revisão do diff `.review/fase3-main.diff` (`221f0c0..3f3843a`, só `src/main`, Docker, CI e pom).
  - Numa sessão nova, conferir o `git status` e as worktrees em `.claude/worktrees/` antes de redelegar.
- **CI verde em `cef8f9c`** (run `46628578508`, 4m44s, inclusive a imagem Docker), em 01/12/2026.
- **Revisões da Fase 3 concluídas (01/12/2026), sem bloqueantes.** Questões levadas ao usuário:
  - S1: corrida na redefinição de senha. Proposta: trava `PESSIMISTIC_WRITE` no alvo, a aplicar depois do lote 2 da 004 (mexe no `EmployeeRepository`).
  - S2: conversor JWT com banco fora cai no `/error`. Proposta: 500 em Problem Details.
  - Swagger público: manter e registrar no README.
  - Sugestões de código (ciclo `application.account` ↔ `application.employee`, `DomainException` em `domain.employee`, `isHolderActive` duplicado, textos do 401 duplicados, `Session#revoke`/`ListingScope#isEmpty` sem uso, anotações redundantes em `UpdateEmployeeRequest`): registrar na verification.
  - Riscos residuais para o README: enumeração de e-mail pelo 409, login sem limite de taxa, actions por tag.
  - **Decisão do usuário (01/12/2026): A1 e B1.**
    - A1: `EmployeeRepository#findByIdForUpdate` (`PESSIMISTIC_WRITE`) dentro da transação do `ResetEmployeePasswordService`; a re-checagem da política fecha a corrida com o PATCH e a exclusão.
    - B1: o conversor JWT relança uma exceção que não é de autenticação como `AuthenticationServiceException`, e o entry point responde 500 em Problem Details, sem `WWW-Authenticate`.
    - Primeiro atualizar o design da 003 e da 002 (registrar a decisão), depois implementar com teste antes. **Fazer depois do lote 2 da 004**, que também mexe no `EmployeeRepository`.
    - C (Swagger público) e D (sugestões de organização) ficaram sem resposta. O orquestrador segue a recomendação (manter o Swagger e registrar; só registrar as sugestões), salvo objeção do usuário.
- **Delegados depois do `b612848` (01/12/2026):**
  - `java-developer`: correções A1 e B1 **CONCLUÍDAS**, com teste antes (7 falhas vistas antes da correção).
    - Desvio aceito: a `SecurityConfiguration` desliga o relançamento de `AuthenticationServiceException` no `BearerTokenAuthenticationFilter`; registrado no design da 002.
    - `clean verify` do orquestrador: código 0, Surefire 1225, Failsafe 420.
    - A1/B1 gravados em `cd6fdbf`. Depois vem o commit `docs` (README, `docker-compose.demo.yml`, tasks e memória; mensagem em `.review/commit-msg-docs.txt`).
  - `devops-docs`: 004 T16–T18 e 005 T14 **CONCLUÍDAS** (sem commit).
    - `docker compose config` conferido com e sem a sobreposição.
    - Roteiro do demo com 8 de 8 passos iguais ao README (`userapi-demo-t18-1`, volume preservado). A imagem incluía as mudanças A1/B1 ainda não commitadas: registrar na verification.
    - README com seções novas (Auditoria, Perfil demo, Integração contínua) e limitações atualizadas.
    - O `AI_USAGE.md` fica com o orquestrador.
    - Dúvidas respondidas pelo orquestrador: a limitação "reativação/redefinição sem conta → 500" continua valendo (A1 não muda isso); o texto da enumeração de e-mail está correto (unicidade global, conforme a revisão de segurança S3).
- **`86ca021` (docs: README, `docker-compose.demo.yml`) gravado em 01/12/2026.** Push de `cd6fdbf` + `86ca021` feito (CI run `46662881514`).
- **Delegados depois do `86ca021`:**
  - `spec-analyst`: requirements da spec 006 (Spring Boot Admin) **escrito** em rascunho (12 requisitos, 53 critérios, 11 dúvidas com recomendação). **Requirements aprovados pelo usuário em 01/12/2026**: recomendação em todas, com a 1B mantida sem troca automática para A (se o Spring Cloud não for compatível, parar e perguntar). Design e tasks delegados ao `ddd-architect`. Recomendações: 1B (registro estático, API sem dependência nova; volta para A se o Spring Cloud não for compatível), 2A, 3A, 4A, 5A, 6A, 7A, 8A, 9A, 10A, 11A.
  - `test-engineer`: as **4 verifications foram escritas** (002, 003, 004 e 005 parcial), ainda sem commit.
    - `clean verify` em `86ca021`: Surefire 1225, Failsafe 420, cobertura domain 97,61%, application 99,53% e total 98,21%. Migrations V1–V5 inalteradas.
    - Nomes divergentes entre design e código ficaram listados nas verifications.
    - Evidência fraca: R005-04 CA-02 e R005-09 CA-03 (a saída não foi guardada).
- **CI verde em `86ca021`** (run `46662881514`, 7m02s). A 005 T07/T08 foi marcada como concluída.
- **Revisões do delta `3f3843a..86ca021` concluídas: nenhum bloqueante.**
  - As duas revisões acharam o mesmo problema: a reativação trava conta → funcionário e a redefinição (A1) trava funcionário → conta, o que permite um deadlock raro e um 500. Proposta: a reativação também usa `findByIdForUpdate` primeiro (muda o design da 003).
  - Outros achados de segurança:
    - S1: o Compose do demo publica a porta em todas as interfaces com credenciais públicas. Proposta: `!override` para `127.0.0.1` (Compose local v5.7.1).
    - S3: o entry point não registra a pilha da causa.
    - S4: falta uma regra do ArchUnit restringindo `newDemoAccount` a `application.demo`.
  - Achados de código: constantes do 500 duplicadas; Javadoc "FOR UPDATE" impreciso; `catch` inalcançável no conversor; `Employee` descartável na validação do demo (registrar).
- **Spec 006, design e tasks escritos** (T01–T20 em 4 lotes; ADR 0004 "Proposto").
  - Versões conferidas pelo orquestrador (anexadas ao design): SBA **3.5.11**; Spring Cloud **2025.0.3** compatível com o Boot 3.5.x (EOL); propriedades `instance-auth.service-map` do SBA conferidas. A D1 está confirmada.
  - **Plano aprovado pelo usuário em 01/12/2026 ("sim para tudo")**: D2, D3 e D4 = A; ADR 0004 "Aceito".
  - Também aprovados: E1, E2 e E3, além de enviar a `main` e torná-la a branch padrão no GitHub. O design da 003 foi atualizado para o E1 (reativação trava o funcionário primeiro).
  - **E1–E3 concluídos na branch principal, sem commit.**
    - O agente rodou `clean verify`: código 0, Surefire 1228, Failsafe 421. O orquestrador ainda precisa rodar o próprio `verify`.
    - O IT do E1 não falhou antes da correção (o READ COMMITTED evitou o deadlock no teste); ficou só como regressão.
    - **O E3.4 não foi aplicado**: o `catch` é coberto por `#authenticationExceptionFromUseCaseIsNotWrapped`. O usuário respondeu "perfeito" à recomendação A: **manter**.
    - A linha 156 do design da 006 foi alinhada ao E3.1 (log com a pilha). Isso vale também para o agente do Actuator quando ele for retomado.
  - **006 lote 1 (Actuator)**: o agente parou pelo limite de uso (reset às 15h, America/Sao_Paulo) na worktree `.claude/worktrees/agent-a9579063c3c048e3f`, quando esperava o `verify`. Retomar com SendMessage depois do reset; numa sessão nova, conferir o `git -C <worktree> status` e redelegar a partir dele.
  - **`main` (`221f0c0`) no GitHub e definida como branch padrão em 01/12/2026**, pelo usuário: o hook exige que o próprio usuário altere o remoto. Repositório ainda `PRIVATE`. A `main` ainda não tem o workflow, que chega pelo PR.
  - Docs ainda sem commit: as 4 verifications, o design e as tasks da 006, o ADR 0004, o design da 003 (E1) e as tasks da 005 (T07/T08).
- **Fila depois disso:** 003 T25 + 002 T29 (verification e revisões `code-reviewer` + `security-reviewer`, `AI_USAGE.md`) → 004 lote 2 (perfil `demo`) e T19 → 005 lote 2 (T09–T14: 406/415 em português, chave JSON duplicada, `%00`, 2º push, README), T15 (falha demonstrada na `ci-test`), T16 (PR para a `main`), T17 → Fase 5 (Spring Boot Admin, falta a spec) → fim de fase, merge e repositório público (cada passo com aprovação).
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
  - Lote 1 da 005 (T01–T06) concluído e integrado em 01/12/2026: `verify` do orquestrador (código 0, Surefire 1130, Failsafe 139) com as 3 metas do JaCoCo atendidas (no agente: domain 98,15%, application 99,47%, total 97,94%). Checksum SHA-256 calculado após validar o SHA-512 oficial; cache do setup-java guarda o wrapper (a prova do checksum no CI vem da 1ª execução). Lote 3 da 003 gravado em `cf55fec`. Lote 1 da 004 (auditoria) delegado numa worktree a partir de `cf55fec`. **Lote 1 da 005 gravado em `56ca534` (01/12/2026).**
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
