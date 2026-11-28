# Lições aprendidas

Registre apenas lições reais, com data (DD/MM/AAAA), contexto e o que muda no processo. Remova as que ficarem obsoletas.

- **28/11/2026 — variáveis de ambiente e sessão do Claude Code:** alterações em `JAVA_HOME` e `PATH` não chegam a uma sessão já aberta. Recarregue o PATH do registro no comando ou reinicie o Claude Code antes de concluir que algo não está instalado.
- **28/11/2026 — "ask" não exibe confirmação neste ambiente:** regra `permissions.ask` e `permissionDecision: "ask"` do hook deixaram `git commit --dry-run` rodar sem janela, mesmo em manual mode (contraria a documentação; causa não identificada). Bloqueio (exit 2) funciona sempre. Para ações que exigem aprovação, use bloqueio + execução pelo usuário com `!`, e teste ao vivo qualquer proteção nova.
- **28/11/2026 — Docker Desktop instalado por usuário:** a pasta `%LOCALAPPDATA%\Programs\DockerDesktop\resources\bin` não entrou no PATH automaticamente; foi adicionada ao PATH do usuário.
