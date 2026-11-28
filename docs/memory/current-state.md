# Estado atual

> Atualize ao fim de cada tarefa relevante. Qualquer sessão nova começa lendo este arquivo.

- **Atualizado em:** 28/11/2026
- **Fase:** 1 — estrutura mínima (aprovada em 28/11/2026)
- **Tarefa atual:** commit de fechamento da Fase 1 (memória e `AI_USAGE.md`).

## Concluído
- Fase 0 (diagnóstico) aprovada em 28/11/2026.
- Fase 1 (estrutura mínima) aprovada em 28/11/2026. Testes dos hooks rodados de novo antes da aprovação: 56 casos, 0 falhas.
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
- Commit de fechamento da Fase 1 (exige aprovação; executado pelo usuário com `!`).

## Bloqueios
- Nenhum.

## Próximo passo
Fazer o commit de fechamento da Fase 1. Depois: Fase 2, começando pela spec `001` (skill `sdd-feature`).

## Cronograma
| Até | Meta |
|---|---|
| Sáb 28/11, 22h | Fase 1 |
| Dom 29/11, noite | Fase 2 |
| Seg 30/11, tarde | Fase 3 (3 specs) |
| Seg 30/11, noite | Fase 4 e, se houver tempo, Fase 5 |
| Ter 01/12, 10h | Somente correções, verificação final e publicação |
