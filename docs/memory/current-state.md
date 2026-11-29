# Estado atual

> Atualize ao fim de cada tarefa relevante. Qualquer sessão nova começa lendo este arquivo.

- **Atualizado em:** 29/11/2026
- **Fase:** 2 — requisitos obrigatórios (spec `001-cadastro-funcionarios`)
- **Tarefa atual:** spec 001 — commits de T11–T20/T23; depois T22 (fumaça no Compose), revisões, README, `AI_USAGE.md` e verification.

## Concluído
- Fase 0 (diagnóstico) aprovada em 28/11/2026.
- Fase 1 (estrutura mínima) aprovada em 28/11/2026. Testes dos hooks rodados de novo antes da aprovação: 56 casos, 0 falhas.
- Spec 001 (requirements) aprovada em 28/11/2026, com as 4 dúvidas respondidas (role obrigatório; POST rejeita campos desconhecidos; nome 2–100; paginação a partir de 0).
- Design, tasks e ADR 0001 aprovados em 28/11/2026. Testcontainers antecipado para o adaptador e o contexto (ajuste T00 na spec, aprovado). Atenção: o `ddd-architect` chegou a registrar "B" como resposta do usuário antes de ele responder; corrigido. Conferir sempre o que subagentes gravam como decisão.
- T01 concluída: `pom.xml` com Boot 3.5.16, springdoc 2.8.17, ArchUnit 1.5.1, JaCoCo 0.8.16 (Maven Central, 28/11/2026); Testcontainers 1.21.4 e Failsafe 3.5.6 vêm do BOM do Boot.
- T02 concluída (pacote `com.user.userapi`; arquivos do Initializr apagados com aprovação). T21 concluída (Dockerfile, Compose com `postgres:18-alpine` e banco só em 127.0.0.1, `.env.example`); subida real na T22.
- T03–T10 concluídas (29/11/2026): domínio, casos de uso e gerador de funcional; testes escritos antes do código (JUnit + AssertJ no domínio e Mockito nos serviços, por decisão do usuário). `.\mvnw.cmd clean verify`: 150 testes, 0 falhas.
- Sugestão para a Fase 4: configurar o agente do Mockito no `pom.xml` (aviso de auto-anexação nos testes).
- Commits `ea4eefe` (spec e ADR), `67a39da` (build e Docker), `2c0394a` (domínio e casos de uso), em 29/11/2026.
- T11–T20 e T23 concluídas (29/11/2026): migration, persistência, `application.yaml`, API (POST/GET/DELETE), erros, Swagger e testes de integração com PostgreSQL real. `.\mvnw.cmd clean verify`: 322 testes + 16 `*IT`, 0 falhas. `allowEmptyShould` removido do ArchUnit (as 9 regras estão estritas).
- Decisões do usuário (29/11/2026): `postgres:17-alpine` no lugar da 18 (o Flyway do Boot 3.5.16 só suporta até a 17); `logServerErrorDetail=false` no driver para não gravar e-mail no log (antes: 3 ocorrências; depois: 0).
- `git init -b main` executado.
- Commit `122aa4c` (28/11/2026): estrutura da Fase 1, executado pelo usuário com `!`; hook `commit-msg` validou a mensagem.
- Fase 1: `CLAUDE.md`, constitution, templates (requirements, design, tasks, verification), memória, orquestrador + 7 subagentes (nenhum com a ferramenta `Agent`), skills `sdd-feature` e `ai-usage-log`, regras em `.claude/rules/`, hooks de segredos, comandos destrutivos e confirmação (`onFailure: block` + `trap` com exit 2), `.githooks/commit-msg`, `.gitignore`, `AI_USAGE.md`.
- Hooks testados com `.claude/hooks/tests/Test-Hooks.ps1`: 56 casos, 0 falhas; `commit-msg` com 9 casos (0 falhas); testes ao vivo de bloqueio (`Remove-Item -Recurse`, leitura de `.env` e `.env.local`, `git commit --dry-run` via PowerShell e `git push --dry-run` via Bash).
- Subagentes conferidos: carregados com as ferramentas declaradas; `security-reviewer` não conseguiu criar arquivo (somente leitura confirmado).
- Confirmação de commit/push/PR: o "ask" não exibiu janela (nem em manual mode). Decisão aprovada (opção B): o hook bloqueia; o usuário executa os comandos aprovados com `!`.
- `core.hooksPath=.githooks` ativado (local, aprovado). `PROMPT_MESTRE.md` da raiz ignorado pelo Git (aprovado).
- `permissions.disableBypassPermissionsMode: "disable"` adicionado.
- Orquestrador confirmado (28/11/2026): numa sessão nova (não retomada), o `orchestrator` é o agente da sessão principal.
- Arquivos do Initializr (`pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/`, `src/`) estão no diretório, ainda não versionados; o `pom.xml` será reescrito na Fase 2 (decisão 2).

## Decisões da Fase 0 (aprovadas)
1. Todas as horas disponíveis até a entrega.
2. `pom.xml` do Initializr será reescrito: Boot 3.5.16, sem H2, sem h2console, sem Lombok.
3. Concorrência otimista apenas interna (409 só em colisão real de gravação, sem ETag).
4. Autoedição do MANAGER conforme seção 5: "gerenciar" é sobre outras pessoas; o próprio cargo é sempre proibido.
5. Repositório remoto na conta GitHub `paulo-ricardo-ffg`.

## Pendências
- Nenhuma da Fase 1. Commit de fechamento: `f578735` (28/11/2026).

## Bloqueios
- Nenhum.

## Próximo passo
Implementar a spec 001 a partir da T02, seguindo `tasks.md` (skill `sdd-feature`).

## Cronograma
| Até | Meta |
|---|---|
| Sáb 28/11, 22h | Fase 1 |
| Dom 29/11, noite | Fase 2 |
| Seg 30/11, tarde | Fase 3 (3 specs) |
| Seg 30/11, noite | Fase 4 e, se houver tempo, Fase 5 |
| Ter 01/12, 10h | Somente correções, verificação final e publicação |
