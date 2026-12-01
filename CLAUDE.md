# user-api: API de gestão de colaboradores

API REST interna (banco fictício) para gerenciar colaboradores, com DDD, arquitetura hexagonal e SDD. Solução de desafio técnico. Prazo: 02/12/2026, 10h (alterado pelo usuário em 30/11/2026; antes 01/12, 12h).

## Regras essenciais
- Converse em **português**. Código, endpoints e tabelas em inglês. Datas na documentação em **DD/MM/AAAA**.
- **Aprovações obrigatórias** (um "sim" explícito por ação): spec, plano, fim de fase, cada commit, cada push/PR, instalações, configuração global e ações destrutivas.
- Nunca diga que algo funciona sem executar. Mostre comando e resultado.
- Nunca desative ou enfraqueça teste, verificação ou hook.
- Nenhum segredo real no repositório; nunca registre senha, token ou hash em log; só dados fictícios.
- Não invente versões, APIs ou campos de configuração: confira na documentação oficial.
- Fonte de verdade completa: `docs/sdd/prompt-mestre.md`. Fluxo de trabalho: skill `sdd-feature`.

## Comandos
```powershell
.\mvnw.cmd verify          # compila, testa, ArchUnit e cobertura
.\mvnw.cmd test            # só testes
docker compose up --build  # aplicação completa (a partir da Fase 2)
```

## Estrutura
- `docs/sdd/specs/NNN-nome/`: requirements, design, tasks, verification.
- `docs/adr/`: decisões de arquitetura. `docs/memory/`: contexto, glossário, estado, lições.
- `.claude/agents/`: orquestrador (sessão principal) e subagentes. `.claude/hooks/`: hooks PowerShell.

## Contexto importado
@docs/sdd/constitution.md
@docs/memory/current-state.md
