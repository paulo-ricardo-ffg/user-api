# 003 — Autorização e operações sobre funcionários (Fase 3): requisitos

- **Status:** Aprovado pelo usuário em 01/12/2026 (opção A nas 8 dúvidas)
- **Fase:** 3 — segurança (spec 2 de 3: `002` contas e autenticação; `003` autorização e operações; `004` auditoria e perfil `demo`)
- **Requisitos do desafio atendidos:** mantém D01, D02 e D03 (agora com autorização), D04, D05, D06, D09, D10, D11, D12 e D13. Atende às seções 4.2, 5, 6.1, 6.3, 7.1, 7.2 e 9 do prompt mestre.

## Contexto
Ao fim da spec 002, as rotas `/employees` só exigem autenticação: qualquer conta autenticada e sem troca obrigatória lista, cadastra e exclui, e só o `ADMIN` consegue fazer login, porque as contas `EMPLOYEE` nascem sem senha utilizável. Esta spec aplica a política de autorização da seção 5 (componente puro do domínio), o alcance na consulta da listagem e as operações que faltam na seção 6.1: `GET /employees/{id}`, `PATCH`, reativação, redefinição de senha e senha temporária no `POST`. Com isso, os funcionários passam a conseguir login, e a autorização da Fase 3 fica completa (a auditoria e o perfil `demo` ficam na 004).

## Convenções usadas nos critérios
- Departamentos de teste: `Tecnologia` (T) e `Arquitetura` (A).
- Pessoas (todas ativas, salvo indicação): `TM-T`, `TM-A` (TEAM_MEMBER), `COORD-T`, `COORD-A` (COORD), `MGR-T`, `MGR-A` (MANAGER), cada uma com o departamento indicado pela letra, e o `ADMIN`.
- "Vê" = pode consultar (seção 5, linhas "Consultar"). "Gerencia" = criar, alterar, excluir, reativar e redefinir a senha de **outra pessoa** (seção 5, nota *).
- Todos os atores dos critérios já trocaram a senha, salvo indicação (a troca obrigatória continua regida pelo R002-19).

## Requisitos

| ID | Descrição | Origem (prompt mestre) |
|---|---|---|
| R003-01 | Política de autorização como componente puro do domínio, única fonte das decisões de cargo e departamento; o Spring Security só autentica e faz a proteção geral das rotas | 4.2, 4.1, constitution 3 |
| R003-02 | Visibilidade por cargo e departamento conforme a seção 5; registro não visível retorna 404, igual a um inexistente; inativos só são visíveis a quem pode gerenciá-los, e só na listagem e na reativação | 5, 6.1 |
| R003-03 | Ordem de avaliação: validação de formato (400) → carregar o alvo (404 se inexistente, inativo ou não visível) → política (403) → conflitos (409); autorização antes de revelar conflitos ou existência | 5, 6.3, constitution 6 |
| R003-04 | Listagem aplica o alcance na consulta ao banco, antes de paginar; filtros nunca ampliam o alcance; totais e `Link` não revelam registros ocultos | 5, 6.1 |
| R003-05 | `GET /employees/{id}` retorna 200 com o registro visível | 6.1 |
| R003-06 | `POST /employees` respeita a política de criação: COORD só cria `TEAM_MEMBER` no próprio departamento; MANAGER cria `TEAM_MEMBER` e `COORD`; só o `ADMIN` cria `MANAGER` | 5 |
| R003-07 | `POST /employees` cria a conta com senha temporária aleatória e forte e troca obrigatória; a resposta 201 mostra a senha temporária uma única vez | 6.1, 7.2 |
| R003-08 | `PATCH /employees/{id}` parcial para `name`, `email`, `department` e `role`; rejeita campo desconhecido, `id`, `status` e `null`; mesmas validações do cadastro | 6.1, 4.4, D09 |
| R003-09 | Permissões por campo no `PATCH`: gerenciar o alvo, transferir de departamento, mudar cargo (permissão sobre o cargo atual e o novo) e autoedição conforme a tabela; o próprio cargo é sempre proibido | 5, decisão 4 da Fase 0 |
| R003-10 | No `PATCH`, valor igual ao atual não é mudança; um único campo proibido rejeita a requisição inteira, sem alteração parcial | 5 |
| R003-11 | `DELETE /employees/{id}` passa a exigir permissão de gerenciar o alvo; ninguém se exclui | 5, 6.1, D03 |
| R003-12 | `POST /employees/{id}/reactivate` reativa um excluído, mantém a funcional e gera nova senha temporária, mostrada uma vez; registro já ativo retorna 409; ninguém se reativa | 6.1, 5, 7.2 |
| R003-13 | `POST /employees/{id}/password-reset` gera nova senha temporária para outra pessoa, mostrada uma vez, liga a troca obrigatória e revoga imediatamente todas as sessões do alvo; ninguém redefine a própria senha por essa rota | 6.1, 5, 7.1, 7.2 |
| R003-14 | Funcionários passam a conseguir login (fim do "só o ADMIN faz login" da 002) | 7.1, 7.2, R002-02 CA-02 |
| R003-15 | Mudança de cargo ou departamento vale já na próxima requisição, inclusive com access token emitido antes da mudança | 7.1, 9 |
| R003-16 | A API não cria nem gerencia contas `ADMIN`; o `ADMIN` não é alvo de nenhuma rota `/employees` | 4.2, 4.4, 5 |
| R003-17 | Matriz de permissões testável, escrita a partir da seção 5 (nunca derivada do código), com testes parametrizados de cada combinação de ator, operação e alvo | 9, constitution 5 |
| R003-18 | Senha temporária: nunca em log, em Problem Details nem em `toString`; banco só com hash BCrypt; respostas que a contêm usam `Cache-Control: no-store`; nenhuma rota a mostra de novo | 1.4, 6.1, 7.2 |
| R003-19 | Erros 403, 404 e 409 desta spec em Problem Details, sem detalhe interno; o 403 da política é distinto do 403 de troca obrigatória; o 404 de não visível é idêntico ao de inexistente | 6.3, 5 |
| R003-20 | Com a autorização completa, a porta da aplicação no Compose volta a todas as interfaces | R001-15 CA-04, Dúvida 10 da spec 002 |
| R003-21 | Documentação: OpenAPI com as rotas novas e respostas de erro; README com a matriz de permissões, a entrega da senha temporária e as limitações atualizadas | 10, D10, D13, 12 |
| R003-22 | Testes obrigatórios da seção 9 que cabem nesta spec | 9, D12 |

## Critérios de aceite

### R003-01 — Política pura no domínio
- **CA-01:** Dado o código, quando o ArchUnit roda, então a política de autorização está em `domain` e não depende de Spring, JPA, HTTP nem Jackson.
- **CA-02:** Dado os testes unitários da política, quando executados, então não sobem o Spring e cobrem todas as células da matriz do R003-17.
- **CA-03:** Dado os controllers e a configuração do Spring Security, quando inspecionados (por teste de arquitetura ou revisão, definido no design), então não contêm verificação de cargo ou departamento; o Spring Security continua exigindo só autenticação e troca de senha concluída (R002-19).
- **CA-04:** Dado um ator autenticado, quando a política decide, então usa o cargo e o departamento atuais lidos do banco (R002-14), nunca os do token.

### R003-02 — Visibilidade
- **CA-01:** Dado `TM-T`, quando consulta, então vê somente a si mesmo.
- **CA-02:** Dado `COORD-T`, quando consulta, então vê a si mesmo e os `TEAM_MEMBER` de `Tecnologia`; não vê outro COORD (nem de `Tecnologia`), `TEAM_MEMBER` de outro departamento nem MANAGER.
- **CA-03:** Dado `MGR-T` ou o `ADMIN`, quando consulta, então vê todos os funcionários ativos, de todos os cargos e departamentos.
- **CA-04:** Dado um alvo que o ator não vê, quando ele chama qualquer rota `/employees/{id}`, então recebe 404 com corpo e cabeçalhos idênticos aos de uma funcional inexistente.
- **CA-05:** Dado um funcionário inativo, quando qualquer ator (inclusive o `ADMIN`) chama `GET`, `PATCH`, `DELETE` ou `password-reset` sobre ele, então recebe 404; ele só aparece na listagem com `status=INACTIVE` e na reativação, e somente para quem pode gerenciá-lo (ex.: inativo `MGR-A` não aparece para `MGR-T`).

### R003-03 — Ordem de avaliação
- **CA-01:** Dado corpo JSON malformado, campo inválido ou parâmetro inválido, quando envio a requisição sobre qualquer alvo (visível ou não), então recebo 400, sem consulta ao alvo e sem diferença entre alvos (Dúvida 2).
- **CA-02:** Dado um alvo inexistente, inativo (exceto na reativação) ou não visível, quando envio a requisição, então recebo 404 antes de qualquer verificação de permissão ou conflito.
- **CA-03:** Dado um alvo visível e uma ação proibida que também causaria 409 (e-mail já cadastrado no `PATCH`, reativação de registro ativo), quando envio, então recebo 403, não 409.
- **CA-04:** Dado uma criação proibida (ex.: `COORD-T` criando `COORD`) com e-mail já cadastrado, quando envio `POST /employees`, então recebo 403, não 409.
- **CA-05:** Dado uma criação ou alteração permitida com e-mail já usado por outro funcionário (inclusive inativo), quando envio, então recebo 409.
- **CA-06:** Dado qualquer resposta 400, 403, 404 ou 409, quando ocorre, então nada muda no banco (funcionário, conta e sessões).

### R003-04 — Alcance na listagem
- **CA-01:** Dado `TM-T`, quando chamo `GET /employees` sem filtros, então recebo um array só com ele e `X-Total-Count: 1`.
- **CA-02:** Dado `COORD-T`, quando listo sem filtros, então recebo ele e os `TEAM_MEMBER` ativos de `Tecnologia`, e `X-Total-Count` conta só esses.
- **CA-03:** Dado `MGR-T` ou o `ADMIN`, quando listo sem filtros, então recebo todos os funcionários ativos (o `ADMIN` nunca aparece, R002-02 CA-03).
- **CA-04:** Dado `status=INACTIVE`, quando listo, então: `TM-T` recebe `[]` com `X-Total-Count: 0`; `COORD-T` recebe só os `TEAM_MEMBER` inativos de `Tecnologia`; `MGR-T` recebe os `TEAM_MEMBER` e `COORD` inativos, sem MANAGER; o `ADMIN` recebe todos os inativos.
- **CA-05:** Dado `COORD-T` com filtros que apontam para fora do alcance (`department=Arquitetura`, `role=MANAGER`, `email` ou `name` de um registro oculto), quando listo, então recebo `[]` e `X-Total-Count: 0`; com `role=COORD`, recebo só ele mesmo.
- **CA-06:** Dado 30 registros fora do alcance de `COORD-T` e 5 dentro, quando listo com `size=2`, então `X-Total-Count: 5`, as páginas 0 e 1 vêm com 2 itens e a página 2 com 1, sem lacunas, e o `Link` aponta `last` para a página 2.
- **CA-07:** Dado o cenário do CA-06, quando listo com página enorme (ex.: `page=21474837&size=100`, atalho do R001-10 CA-06), então recebo `[]`, `X-Total-Count: 5` e `Link` com `last` na última página real do alcance.
- **CA-08:** Dado qualquer listagem, quando inspeciono a consulta (teste de integração com PostgreSQL), então o alcance é aplicado na própria consulta ao banco, antes da paginação, e não por filtro em memória.

### R003-05 — Consulta por id
- **CA-01:** Dado um alvo ativo visível, quando chamo `GET /employees/{id}`, então recebo 200 com `id`, `name`, `email`, `department`, `role` e `status`, sem senha nem dado da conta.
- **CA-02:** Dado `TM-T`, `COORD-T` e `MGR-T`, quando cada um consulta a própria funcional, então recebe 200.
- **CA-03:** Dado uma funcional inexistente, com formato inválido, de inativo, não visível ou do `ADMIN`, quando chamo, então recebo o mesmo 404.
- **CA-04:** Dado um `POST /employees` bem-sucedido, quando o criador chama a URL do `Location`, então recebe 200 se vê o novo registro (sempre, pelas regras do R003-06); `GET /employees/{id}` deixa de responder 405 (revisão do R001-12 CA-03, já prevista).
- **CA-05:** Dado um ator com troca de senha obrigatória, quando chama `GET /employees/{id}`, então recebe o 403 de troca obrigatória (R002-19), inclusive para a própria funcional.

### R003-06 — Autorização da criação
- **CA-01:** Dado `TM-T`, quando envia `POST /employees` válido com qualquer cargo e departamento, então recebe 403 e nada é gravado.
- **CA-02:** Dado `COORD-T`, quando cria `TEAM_MEMBER` em `Tecnologia`, então recebe 201.
- **CA-03:** Dado `COORD-T`, quando cria `TEAM_MEMBER` em `Arquitetura`, ou `COORD`, ou `MANAGER` (em qualquer departamento), então recebe 403 e nada é gravado.
- **CA-04:** Dado `MGR-T`, quando cria `TEAM_MEMBER` ou `COORD` em qualquer departamento, então recebe 201; quando cria `MANAGER`, recebe 403.
- **CA-05:** Dado o `ADMIN`, quando cria `TEAM_MEMBER`, `COORD` ou `MANAGER` em qualquer departamento, então recebe 201.
- **CA-06:** Dado `role=ADMIN` no corpo, quando qualquer ator envia, então recebe 400 (R001-07 CA-02, mantido).

### R003-07 — Senha temporária no cadastro
- **CA-01:** Dado um cadastro permitido, quando envio `POST /employees`, então recebo 201 com `Location`, os campos do registro, a senha temporária em campo próprio (nome no design) e `Cache-Control: no-store`.
- **CA-02:** Dado dois cadastros, quando comparo as senhas temporárias, então são diferentes, geradas por gerador criptográfico e dentro das regras do R002-18 (12 a 64 caracteres, até 72 bytes).
- **CA-03:** Dado o novo funcionário, quando faz `POST /auth/login` com a funcional e a senha temporária, então recebe 200 e fica sujeito à troca obrigatória (R002-19) até trocar a senha.
- **CA-04:** Dado o funcionário cadastrado, quando consulto `GET /employees/{id}`, `GET /employees` ou qualquer outra rota, então a senha temporária não aparece de novo.
- **CA-05:** Dado o cadastro, quando ele conclui, então o funcionário e a conta (hash BCrypt da senha temporária e troca obrigatória ligada) são gravados juntos, ou nenhum dos dois.

### R003-08 — Contrato do PATCH
- **CA-01:** Dado um alvo visível e uma alteração permitida e válida, quando envio `PATCH /employees/{id}`, então recebo 200 com o registro atualizado (Dúvida 1), e só os campos enviados mudam.
- **CA-02:** Dado um corpo com campo desconhecido, `id`, `status` ou qualquer campo com `null`, quando envio, então recebo 400 e nada muda.
- **CA-03:** Dado `name`, `email`, `department` ou `role` inválidos pelas mesmas regras do cadastro (R001-03 a R001-07, inclusive caractere de controle no nome e `role=ADMIN`), quando envio, então recebo um único 400 listando todos os campos com erro.
- **CA-04:** Dado o corpo `{}`, quando envio, então recebo a resposta definida na Dúvida 3 (recomendação: 400).
- **CA-05:** Dado um corpo JSON malformado, quando envio, então recebo 400 em Problem Details.
- **CA-06:** Dado `" Ana.Nova@ITAU-UNIBANCO.COM.BR "`, quando a alteração de e-mail é permitida, então o e-mail salvo e retornado é `"ana.nova@itau-unibanco.com.br"`.
- **CA-07:** Dado duas alterações simultâneas no mesmo registro, quando a segunda colide com a versão, então recebe 409.

### R003-09 — Permissões por campo no PATCH
- **CA-01:** Dado o alvo de outra pessoa, quando altero `name` ou `email`, então é permitido se o ator gerencia o alvo (`COORD-T` sobre `TEAM_MEMBER` de `Tecnologia`; `MGR-T` sobre `TEAM_MEMBER` e `COORD`; `ADMIN` sobre todos); sobre alvo visível que ele não gerencia (ex.: `MGR-T` sobre `MGR-A`), recebo 403.
- **CA-02:** Dado o alvo de outra pessoa, quando altero `department`, então é permitido para `MGR-T` sobre `TEAM_MEMBER` e `COORD` e para o `ADMIN` sobre todos; `COORD-T` recebe 403 mesmo sobre `TM-T`; `MGR-T` recebe 403 sobre `MGR-A`.
- **CA-03:** Dado o alvo de outra pessoa, quando altero `role` entre `TEAM_MEMBER` e `COORD`, então é permitido para `MGR-T` e o `ADMIN`; `COORD-T` recebe 403 (ex.: promover `TM-T` a `COORD`).
- **CA-04:** Dado o alvo de outra pessoa, quando a mudança de `role` envolve `MANAGER` como cargo atual ou novo (promover a `MANAGER` ou rebaixar um `MANAGER`), então só o `ADMIN` consegue; `MGR-T` recebe 403 ao promover `COORD-T` a `MANAGER`.
- **CA-05:** Dado o próprio registro, quando o ator altera `name` ou `email`, então `COORD-T` e `MGR-T` conseguem e `TM-T` recebe 403.
- **CA-06:** Dado o próprio registro, quando o ator altera `department`, então só `MGR-T` consegue; `TM-T` e `COORD-T` recebem 403.
- **CA-07:** Dado o próprio registro, quando qualquer ator (inclusive `MGR-T`) envia `role` diferente do atual, então recebe 403.

### R003-10 — PATCH sem alteração parcial
- **CA-01:** Dado `COORD-T` enviando para si mesmo `name` novo e `department` novo, quando envio, então recebo 403, e nem o nome nem o departamento mudam (data de atualização e versão também não).
- **CA-02:** Dado `COORD-T` enviando para si mesmo `name` novo e `department` igual ao atual, quando envio, então recebo 200 e só o nome muda.
- **CA-03:** Dado um e-mail igual ao atual depois da normalização (ex.: só muda a caixa), quando envio, então não conta como mudança de e-mail.
- **CA-04:** Dado `MGR-T` enviando para si mesmo `role=MANAGER`, quando envio, então não é mudança de cargo e não gera 403 por esse campo.
- **CA-05:** Dado um corpo em que todos os valores são iguais aos atuais, quando envio, então recebo a resposta definida na Dúvida 4 (recomendação: 200 sem alterar data de atualização nem versão, se o ator puder alterar o alvo; senão, 403).

### R003-11 — Exclusão com autorização
- **CA-01:** Dado um alvo que o ator gerencia, quando envio `DELETE /employees/{id}`, então recebo 204, e as sessões do alvo são revogadas (R002-17, mantido).
- **CA-02:** Dado `TM-T`, `COORD-T` ou `MGR-T` excluindo a si mesmo, quando envio, então recebo 403 e nada muda.
- **CA-03:** Dado `MGR-T` excluindo `MGR-A`, quando envio, então recebo 403.
- **CA-04:** Dado `COORD-T` excluindo `TM-A`, `COORD-A` ou outro COORD de `Tecnologia`, quando envio, então recebo 404.
- **CA-05:** Dado uma funcional inexistente, com formato inválido, de inativo ou do `ADMIN`, quando envio, então recebo 404 (R001-11 CA-02 e CA-03 mantidos).

### R003-12 — Reativação
- **CA-01:** Dado um inativo que o ator gerencia, quando envio `POST /employees/{id}/reactivate`, então recebo 200 (Dúvida 1) com o registro em `status=ACTIVE`, a mesma funcional, os mesmos nome, e-mail, departamento e cargo, a nova senha temporária e `Cache-Control: no-store`.
- **CA-02:** Dado a reativação do CA-01, quando o funcionário faz login com a nova senha temporária, então recebe 200 e fica sujeito à troca obrigatória; com a senha anterior à exclusão, recebe 401.
- **CA-03:** Dado um alvo ativo que o ator gerencia, quando envio, então recebo 409 e nada muda.
- **CA-04:** Dado qualquer ator chamando a reativação da própria funcional, quando envio, então recebo 403 (não 409).
- **CA-05:** Dado um alvo ativo visível que o ator não gerencia (ex.: `MGR-T` sobre `MGR-A`), quando envio, então recebo 403; alvo ativo não visível, 404.
- **CA-06:** Dado um inativo que o ator não gerencia (`COORD-T` sobre `TEAM_MEMBER` inativo de `Arquitetura`; `MGR-T` sobre `MANAGER` inativo; `TM-T` sobre qualquer um), quando envio, então recebo 404.
- **CA-07:** Dado uma funcional inexistente, com formato inválido ou do `ADMIN`, quando envio, então recebo 404.
- **CA-08:** Dado tokens de sessões anteriores à exclusão, quando usados depois da reativação, então recebem 401 (as sessões continuam revogadas).
- **CA-09:** Dado duas reativações simultâneas do mesmo inativo, quando processadas, então só uma recebe 200 e a outra recebe 409.

### R003-13 — Redefinição de senha
- **CA-01:** Dado um alvo ativo que o ator gerencia, quando envio `POST /employees/{id}/password-reset`, então recebo 200 (Dúvida 1) com a nova senha temporária e `Cache-Control: no-store`.
- **CA-02:** Dado a redefinição do CA-01, quando o alvo faz login com a senha temporária, então recebe 200 e fica sujeito à troca obrigatória; com a senha anterior, recebe 401.
- **CA-03:** Dado o alvo com duas sessões abertas, quando a redefinição conclui, então os access tokens e refresh tokens dessas sessões recebem 401 imediatamente.
- **CA-04:** Dado qualquer funcionário chamando a rota sobre a própria funcional, quando envia, então recebe 403 (a própria senha só muda por `POST /auth/change-password`).
- **CA-05:** Dado um alvo visível que o ator não gerencia, quando envio, então recebo 403; não visível, inativo, inexistente, com formato inválido ou do `ADMIN`, 404.
- **CA-06:** Dado um alvo com tentativas erradas ou bloqueado, quando a redefinição conclui, então a contagem e o bloqueio seguem a Dúvida 6 (recomendação: zerados).
- **CA-07:** Dado a redefinição, quando ela conclui, então as sessões do ator que a executou continuam válidas.

### R003-14 — Login dos funcionários
- **CA-01:** Dado um funcionário criado nesta spec (R003-07), reativado (R003-12) ou com senha redefinida (R003-13), quando faz login com a senha temporária, então recebe 200.
- **CA-02:** Dado o funcionário do CA-01 depois de trocar a senha, quando faz login de novo e chama as rotas `/employees`, então recebe as respostas da matriz do R003-17 para o seu cargo.
- **CA-03:** Dado uma conta `EMPLOYEE` criada durante a spec 002 (sem senha utilizável), quando o funcionário tenta login, então recebe o 401 uniforme até que alguém com permissão redefina a senha dele (R003-13).

### R003-15 — Mudanças valem na próxima requisição
- **CA-01:** Dado `COORD-T` com um access token válido, quando `MGR-T` o transfere para `Arquitetura` e ele usa o mesmo token em `GET /employees`, então recebe os `TEAM_MEMBER` de `Arquitetura`, e não os de `Tecnologia`.
- **CA-02:** Dado `COORD-T` com um access token válido, quando é rebaixado a `TEAM_MEMBER` e usa o mesmo token, então `GET /employees/{id de TM-T}` retorna 404 e `POST /employees` retorna 403.
- **CA-03:** Dado `TM-T` com um access token válido, quando é promovido a `COORD` e usa o mesmo token, então passa a ver os `TEAM_MEMBER` de `Tecnologia`.
- **CA-04:** Dado as mudanças dos CA-01 a CA-03, quando ocorrem, então as sessões da pessoa alterada seguem a Dúvida 5 (recomendação: continuam válidas).

### R003-16 — ADMIN fora de `/employees`
- **CA-01:** Dado a funcional do `ADMIN`, quando qualquer ator chama `GET`, `PATCH`, `DELETE`, `reactivate` ou `password-reset` sobre ela, então recebe 404 e a conta do `ADMIN` não muda.
- **CA-02:** Dado o `ADMIN` consultando a própria funcional em `GET /employees/{id}`, quando chama, então recebe 404 ("Não se aplica" na seção 5).
- **CA-03:** Dado `role=ADMIN` em `POST` ou `PATCH`, quando qualquer ator envia, então recebe 400.

### R003-17 — Matriz de permissões
- **CA-01:** Dado a matriz abaixo, quando a suíte roda, então há testes parametrizados da política para cada célula (ator × alvo × operação), com valores esperados copiados desta tabela, e não derivados do código.
- **CA-02:** Dado a matriz, quando a suíte roda, então um subconjunto ponta a ponta (HTTP + PostgreSQL real) cobre ao menos uma célula de cada código de resposta por operação e todos os casos obrigatórios do R003-22.
- **CA-03:** Dado o README, quando comparo sua matriz de permissões com esta, então coincidem.

**Matriz esperada (escrita a partir da seção 5).** Alvos ativos, exceto onde indicado. "Gerencia" vale para outra pessoa; sobre si mesmo só valem as linhas de autoedição.

| Alvo | `TM-T` | `COORD-T` | `MGR-T` | `ADMIN` |
|---|---|---|---|---|
| Si mesmo | vê; autoedição: nada | vê; autoedição: nome e e-mail | vê; autoedição: nome, e-mail e departamento | não se aplica (404) |
| `TM-T` (outro) | 404 | vê; gerencia; não transfere; não muda cargo | vê; gerencia; transfere; cargo TM↔COORD | vê; gerencia; transfere; qualquer cargo |
| `TM-A` | 404 | 404 | igual a `TM-T` | igual a `TM-T` |
| `COORD-T` (outro) / `COORD-A` | 404 | 404 | vê; gerencia; transfere; cargo TM↔COORD | vê; gerencia; transfere; qualquer cargo |
| `MGR-A` (outro) | 404 | 404 | vê; não gerencia (403) | vê; gerencia; transfere; qualquer cargo |
| Funcional do `ADMIN` | 404 | 404 | 404 | 404 |

**Criação (`POST /employees`):**

| Novo registro | `TM-T` | `COORD-T` | `MGR-T` | `ADMIN` |
|---|---|---|---|---|
| `TEAM_MEMBER` em `Tecnologia` | 403 | 201 | 201 | 201 |
| `TEAM_MEMBER` em `Arquitetura` | 403 | 403 | 201 | 201 |
| `COORD` (qualquer departamento) | 403 | 403 | 201 | 201 |
| `MANAGER` (qualquer departamento) | 403 | 403 | 403 | 201 |

**Tradução em códigos por operação** (ordem do R003-03):

| Operação | Não vê / inexistente | Vê, ação proibida (inclui si mesmo) | Permitida |
|---|---|---|---|
| `GET /employees/{id}` | 404 | — | 200 |
| `PATCH` (cada campo que muda conforme a matriz) | 404 | 403 | 200 |
| `DELETE` | 404 | 403 | 204 |
| `password-reset` | 404 | 403 | 200 |
| `reactivate`, alvo ativo | 404 | 403 | 409 |
| `reactivate`, alvo inativo | 404 se não gerencia | — | 200 se gerencia |

Inativos: `GET`, `PATCH`, `DELETE` e `password-reset` → 404 para todos; na listagem com `status=INACTIVE`, aparecem só para quem os gerencia.

### R003-18 — Proteção da senha temporária
- **CA-01:** Dado as respostas de sucesso de `POST /employees`, `reactivate` e `password-reset`, quando inspecionadas, então trazem `Cache-Control: no-store`.
- **CA-02:** Dado a execução dos testes desta spec, quando procuro no log as senhas temporárias e seus hashes, então nenhum aparece.
- **CA-03:** Dado records ou objetos que carregam a senha temporária, quando o `toString()` é chamado, então o valor aparece mascarado.
- **CA-04:** Dado uma senha temporária gerada, quando consulto o banco, então só existe o hash BCrypt dela.

### R003-19 — Erros
- **CA-01:** Dado um 403 da política, quando ocorre, então a resposta é Problem Details (`application/problem+json`) com `title` e `detail` em português, texto distinto do 403 de troca obrigatória, sem dados do alvo nem detalhe interno da regra (nível de detalhe conforme a Dúvida 7).
- **CA-02:** Dado um 404 por não visível e um 404 por inexistente, quando comparo, então `status`, `title`, `detail` e cabeçalhos relevantes são idênticos.
- **CA-03:** Dado os 409 desta spec (e-mail já cadastrado, reativação de registro ativo, conflito de versão), quando ocorrem, então são Problem Details com textos em português que não revelam dados de outros registros.

### R003-20 — Porta no Compose
- **CA-01:** Dado o `docker-compose.yml` ao fim desta spec, quando inspecionado, então a porta da aplicação é publicada em todas as interfaces; a porta do banco continua só em `127.0.0.1`.

### R003-21 — Documentação
- **CA-01:** Dado o Swagger UI, quando acesso, então vejo `GET /employees/{id}`, `PATCH /employees/{id}`, `POST /employees/{id}/reactivate`, `POST /employees/{id}/password-reset` e a senha temporária na resposta do `POST /employees`, com as respostas 400, 401, 403, 404 e 409 aplicáveis.
- **CA-02:** Dado o README, quando lido, então traz a matriz de permissões (igual à do R003-17), explica que a senha temporária aparece uma única vez na resposta e exige troca no primeiro acesso, e não declara mais a autorização como pendente.

### R003-22 — Testes obrigatórios
- **CA-01:** Dado a suíte, quando executo `.\mvnw.cmd verify`, então há testes, e eles passam, para: COORD em outro departamento; COORD tentando criar ou promover a COORD; MANAGER tentando gerenciar outro MANAGER; alteração do próprio cargo; autoexclusão; COORD mudando o próprio departamento; PATCH com um campo permitido e outro proibido; mudança de cargo ou departamento com token antigo; paginação sem vazamento.
- **CA-02:** Dado os testes unitários da política e dos casos de uso desta spec, quando executados, então não sobem o Spring.

## Entradas herdadas para o design
Pendências registradas na memória e no design da 002 que esta spec resolve (detalhes no design, sem mudar comportamento além do descrito acima):
- ordem carregar → 404 → 403 (R003-03);
- alcance dentro da `Specification`, inclusive no atalho de página enorme (R003-04 CA-07 e CA-08);
- unicidade e existência só depois da política (R003-03 CA-03 a CA-05);
- mover `NO_CONTROL_CHARACTERS` para `adapter.in.web.validation` (usado pelo `PATCH`, R003-08 CA-03);
- `GET /employees/{id}` passa a existir (R003-05 CA-04);
- porta da aplicação em todas as interfaces (R003-20);
- `RevocationReason.PASSWORD_RESET` (design da 002) para a revogação do R003-13.

## Decisões internas propostas (reversíveis)
- Senha temporária: 20 caracteres alfanuméricos ASCII (cerca de 119 bits) gerados com `SecureRandom`; sem símbolos, para facilitar o uso em `curl` no Windows. Cumpre o R002-18.
- Texto do 403 da política: "Você não tem permissão para esta operação." (ajustável pela Dúvida 7).

## Fora de escopo
- **Spec 004:** auditoria (7.5) das operações desta spec e perfil `demo` (7.4) com o roteiro do README.
- Revogação de sessões por mudança de cargo ou departamento (se a Dúvida 5 for A): a seção 7.1 já garante que a próxima requisição usa os valores atuais.
- Endpoint "quem sou eu", listagem de sessões e entrega da senha temporária por outro canal (e-mail etc.): não previstos no prompt mestre.
- Criação, consulta ou gestão de contas `ADMIN` pela API (seção 5).
- Endpoints de departamento (seção 4.4).
- ETag e concorrência exposta ao cliente (decisão 3 da Fase 0).
- Itens da Fase 4 já listados na memória (406/415, limite de corpo, chave JSON duplicada, metas de cobertura e CI etc.).
- Spring Boot Admin e Actuator (Fase 5). Frontend.

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | **Contrato das respostas de sucesso.** A seção 6.1 dá rotas e o 201 do `POST`, mas não os códigos e corpos de `PATCH`, reativação e redefinição. | A) `PATCH`: 200 com o registro. `POST` (201), reativação (200) e redefinição (200): corpo com o registro + campo da senha temporária, sempre no mesmo formato. B) Igual a A, mas a redefinição devolve só a senha temporária (sem o registro). C) `PATCH` 204 sem corpo. | **A.** Um único formato para "registro + senha temporária" simplifica cliente, OpenAPI e testes; o 200 com registro no `PATCH` evita um `GET` extra. Nome do campo no design. | |
| 2 | **400 de formato antes de 404/403?** Um `TEAM_MEMBER` que envia `PATCH` com corpo inválido sobre alvo que não vê recebe 400 ou 404? | A) 400 de formato primeiro (independe do alvo, não revela nada), depois 404 → 403 → 409. B) Carregar e autorizar antes de validar o corpo (404/403 primeiro). | **A.** É o fluxo natural do Spring (validação no adaptador), e o 400 é igual para qualquer alvo, então não vaza existência. | |
| 3 | **`PATCH` com corpo `{}`.** | A) 400 ("informe ao menos um campo"). B) 200 com o registro, sem mudança. | **A.** Requisição sem efeito costuma ser erro do cliente; mensagem clara. | |
| 4 | **`PATCH` em que todos os valores são iguais aos atuais.** Exige permissão para alterar o alvo? | A) Exige: se o ator não pode alterar o alvo de forma alguma (ex.: `TM-T` sobre si, `MGR-T` sobre `MGR-A`), 403; senão, 200 sem mudar data nem versão. B) Sempre 200, sem verificar permissão (não há mudança). | **A.** "Valor igual não é mudança" afasta o 403 **por campo**, mas a operação continua sendo "alterar" o alvo; evita respostas 200 para quem nunca poderia editar. | |
| 5 | **Sessões ao mudar cargo ou departamento.** | A) Não revoga: a seção 7.1 já lê cargo e departamento do banco a cada requisição (R003-15). B) Revoga todas as sessões da pessoa alterada. | **A.** A seção 7.1 lista quem revoga (logout, exclusão, redefinição, troca) e não inclui esta mudança; o efeito já é imediato. | |
| 6 | **Redefinição e reativação versus bloqueio.** O alvo pode estar bloqueado ou com tentativas erradas. | A) Zerar a contagem e remover o bloqueio (é o caminho de quem "procura o administrador"). B) Manter o bloqueio até os 15 minutos. | **A.** Sem isso, a redefinição feita para destravar alguém não resolve até o fim do prazo. | |
| 7 | **Detalhe do 403 no `PATCH`.** | A) Texto genérico ("Você não tem permissão para esta operação."). B) Texto genérico + lista dos campos proibidos (sem valores). | **A.** Mais simples e não expõe a regra; o cliente já sabe o que enviou. B ajuda o cliente, sem vazamento (o alvo é visível). | |
| 8 | **Funcionários sem conta.** Os 2 registros de sandbox da Fase 2 não têm conta (decisão da 002). Redefinição, reativação ou login sobre eles não têm conta para atualizar. | A) Recriar o volume do sandbox antes da fumaça desta spec (ação destrutiva, com aprovação própria) e tratar ausência de conta como inconsistência (500 genérico, nada gravado). B) A redefinição e a reativação criam a conta que faltar. | **A.** Mantém a invariante "todo `Employee` tem conta" (4.2) sem código só para dados de teste. | |
