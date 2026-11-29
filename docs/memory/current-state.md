# Estado atual

> Atualize ao fim de cada tarefa relevante. Qualquer sessão nova começa lendo este arquivo.

- **Atualizado em:** 29/11/2026
- **Fase:** 2 — requisitos obrigatórios (spec `001-cadastro-funcionarios`), **aguardando aprovação de fim de fase**
- **Tarefa atual:** aprovação da Fase 2 e commits de fechamento; depois, início da Fase 3 (spec 002, requirements).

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
- Commit da tradução dos comentários (no stage, aguardando "sim").
- Commit de fechamento da Fase 2 (correção do `department`, `scripts/`, README, verification, AI_USAGE, tasks, design, memória), depois da aprovação da fase.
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
Após a aprovação da Fase 2 e os commits: iniciar a Fase 3 com a skill `sdd-feature` (spec `002`, requirements pelo `spec-analyst`, a partir das seções 5 e 6 do prompt mestre), e parar para aprovação.

## Cronograma
| Até | Meta |
|---|---|
| Sáb 28/11, 22h | Fase 1 |
| Dom 29/11, noite | Fase 2 |
| Seg 30/11, tarde | Fase 3 (3 specs) |
| Seg 30/11, noite | Fase 4 e, se houver tempo, Fase 5 |
| Ter 01/12, 10h | Somente correções, verificação final e publicação |
