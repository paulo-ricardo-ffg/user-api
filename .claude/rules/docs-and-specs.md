---
paths:
  - "docs/**"
  - "README.md"
  - "AI_USAGE.md"
---

# Regras para documentação e specs

- Escreva em português, com datas em DD/MM/AAAA.
- Specs seguem os templates de `docs/sdd/templates/`. IDs de requisito: `R<spec>-<nn>`; critérios em Dado/Quando/Então.
- Código e spec não divergem: se o comportamento mudar, a spec muda primeiro, com aprovação.
- `AI_USAGE.md` registra somente o que realmente aconteceu. Não invente prompts, iterações, erros ou ferramentas.
- `docs/memory/` não guarda segredos, dados pessoais nem transcrições. Remova informação obsoleta.
