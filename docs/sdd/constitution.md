# Constituição do projeto

Princípios que toda spec, todo design e todo código deste projeto respeitam. Em caso de conflito, a ordem de precedência é: requisitos do desafio (D01–D14) > este documento > specs > código.

## 1. Requisitos do desafio vêm primeiro
D01 a D14 (ver `docs/sdd/prompt-mestre.md`, seção 2) nunca são cortados. Diferenciais podem ser cortados, sempre com aprovação e registro nas limitações do README.

## 2. Spec antes de código
- A partir da Fase 2, nenhuma funcionalidade é implementada sem `requirements.md` e `design.md` + `tasks.md` aprovados.
- Código e spec não podem divergir. Se o comportamento mudar, a spec muda primeiro, com aprovação.
- Todo requisito tem ID e critérios de aceite em Dado/Quando/Então.

## 3. Arquitetura hexagonal e DDD
- `domain` não depende de Spring, JPA, HTTP nem Jackson.
- `application` depende só de `domain`.
- Adaptadores dependem de `application` e `domain`, nunca o contrário.
- O ArchUnit verifica essas regras no build.
- Entidades não são anêmicas: as regras ficam em métodos com intenção (renomear, transferir, desativar...). Não há setters públicos genéricos.
- A política de autorização é um componente puro do domínio.

## 4. Simplicidade
- A solução mais simples que cumpre os requisitos e a arquitetura.
- Sem CQRS, event sourcing, mensageria, microsserviços ou abstrações sem uso concreto.
- Toda dependência nova tem justificativa de uma linha no design da spec.

## 5. Testes são a evidência
- Teste escrito a partir do critério de aceite, de preferência antes do código.
- Nenhum teste, verificação ou hook é desativado, apagado ou enfraquecido para obter sucesso.
- Cobertura mínima (meta final): 90% de linhas em `domain` e `application`, 80% no total, sem exclusões artificiais.
- A tabela de permissões dos testes é escrita a partir da seção 5 do prompt mestre, nunca derivada do código.

## 6. Segurança e dados
- Nenhum segredo real no repositório. Configuração sensível vem de variáveis de ambiente.
- Nunca registrar em log senha, token ou hash.
- Apenas pessoas e dados fictícios.
- Autorização é verificada antes de revelar conflitos ou a existência de registros.

## 7. Honestidade
- Nada é declarado "pronto" ou "funcionando" sem execução e evidência (comando + resultado).
- `AI_USAGE.md` registra somente o que realmente aconteceu.
- O histórico do Git não é reescrito para aparentar outro processo.

## 8. Idioma
- Código, endpoints e nomes de tabelas em inglês.
- Comentários e Javadoc no código (principal e de testes) em português do Brasil (decisão do usuário em 29/11/2026). Nomes de classes, métodos e variáveis continuam em inglês.
- Documentação, specs, commits e comunicação com o usuário em português.
- Datas na documentação e nos status das specs no formato **DD/MM/AAAA** (ex.: 28/11/2026). No código e no banco, use os tipos de data padrão (ISO-8601).

## 9. Aprovações
As aprovações da seção 1.1 do prompt mestre são obrigatórias: spec, plano, fim de fase, cada commit, cada push/PR, instalações, configuração global e ações destrutivas. Cada aprovação vale para uma única ação.
