# 0003 — Política de autorização pura no domínio e alcance da listagem como dado da consulta

- **Status:** Aceito (01/12/2026, junto com o design da spec 003)
- **Data:** 30/11/2026
- **Requisitos relacionados:** R003-01, R003-02, R003-04, R003-17 (prompt mestre, seções 4.1, 4.2 e 5; constitution, seção 3)

## Contexto
- A seção 4.2 do prompt mestre e a constitution exigem que a política de autorização ("quem pode fazer o quê sobre quem") seja um componente **puro do domínio**, testável sem Spring, e que o Spring Security só autentique e faça a proteção geral das rotas.
- A seção 5 define visibilidade e gestão por cargo e departamento (o departamento só limita o COORD), regras por campo no `PATCH` e exige que a listagem aplique o alcance **na consulta ao banco, antes de paginar**, sem que filtros ampliem o alcance nem que os totais revelem registros ocultos.
- Há, portanto, dois usos da mesma regra: decidir sobre **um** alvo já carregado (GET por id, PATCH, DELETE, reativação, redefinição, criação) e filtrar **muitos** registros no PostgreSQL (listagem). Se as duas formas forem escritas separadamente (uma em Java, outra em SQL), podem divergir.
- O cargo e o departamento do usuário já são relidos do banco a cada requisição (spec 002, R002-14).

## Decisão
1. A política fica em `domain.authorization.EmployeeAccessPolicy`, Java puro (depende só de `domain.employee` e da JDK), sem estado, com decisões em três valores: `ALLOWED`, `NOT_VISIBLE` (404) e `FORBIDDEN` (403).
2. As regras partem de dois alcances base por ator: **visível** (consultar ativos) e **gerenciável** (gerenciar outras pessoas). Cada alcance é um dado puro, `ListingScope` (`self`, conjunto de cargos, departamento opcional), com o significado `id = self OU (cargo ∈ cargos E departamento = d)`.
3. As decisões sobre um alvo existente (GET por id, PATCH, DELETE, reativação, redefinição) usam `ListingScope#includes` em memória; a listagem entrega o mesmo `ListingScope` ao repositório, e o adaptador de persistência o traduz para a `Specification` JPA, combinada com `AND` aos filtros e usada tanto na página quanto na contagem. A criação não tem alvo carregado: a política decide pelo cargo e pelo departamento do novo registro, sem `includes` (nunca resulta em 404).
4. A application converte `AccessDecision` em exceções (404/403) num único auxiliar; controllers e configuração do Spring Security não leem cargo nem departamento (verificado por ArchUnit).

## Alternativas consideradas
- **Regras no Spring Security** (`hasRole`, `@PreAuthorize`, expressões com departamento): mistura regra de negócio com framework, contraria a seção 4.2 e não resolve o alcance da listagem.
- **Política com predicados JPA/SQL próprios no domínio**: o domínio dependeria de JPA, o que é proibido.
- **Filtrar a listagem em memória depois da consulta**: viola "antes de paginar" e vaza nos totais.
- **Escrever o alcance da listagem separado, direto no adaptador**: duas fontes da mesma regra, com risco de divergência entre o GET por id e a listagem.

## Consequências
- Uma única fonte de verdade para visibilidade e gestão; um teste unitário confere que `listingScope` concorda com as decisões de ver e gerenciar para todas as combinações ator × alvo.
- A matriz do R003-17 é testada sem Spring sobre a política, e por amostragem ponta a ponta.
- O adaptador de persistência passa a conhecer `ListingScope` (um tipo do domínio), o que é permitido pela direção das dependências.
- Regras novas de cargo exigem mudar só a política (e a tradução, se o formato do alcance mudar).

## Riscos
- O formato `self OU (cargos E departamento)` cobre exatamente a seção 5; uma regra futura que não caiba nele (por exemplo, alcance por vários departamentos) exige ampliar o `ListingScope` e a tradução para SQL.
- A tradução para SQL precisa espelhar `includes`; o risco é coberto pelos testes de integração da listagem com PostgreSQL real e pelo teste de concordância.
