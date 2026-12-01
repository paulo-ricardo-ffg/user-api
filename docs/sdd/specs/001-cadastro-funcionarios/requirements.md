# 001 — Cadastro de funcionários (Fase 2): requisitos

- **Status:** aprovado em 28/11/2026; ajuste T00 (Testcontainers antecipado, R001-16 CA-03) aprovado em 28/11/2026; ajustes da revisão (R001-03 CA-04, R001-06 CA-04, R001-09 CA-08, R001-10 CA-06, R001-12 CA-03, R001-15 CA-04) aprovados em 29/11/2026
- **Fase:** 2 — requisitos obrigatórios (primeira versão entregável)
- **Requisitos do desafio atendidos:** D01, D02, D03, D04, D05, D06, D07, D08, D09, D10, D11, D12, D13 (D14 na publicação)

## Contexto
Esta é a primeira versão entregável da API: listar, cadastrar e remover (exclusão lógica) funcionários, com domínio rico, PostgreSQL + Flyway, validação, Problem Details, Swagger e Docker. Autenticação, permissões e senha temporária entram na Fase 3. Por isso, **nesta versão a API não tem segurança**, e o README precisa dizer isso claramente.

## Requisitos

| ID | Descrição | Origem (prompt mestre) |
|---|---|---|
| R001-01 | `Employee` é raiz de agregado com funcional (id), nome, e-mail, departamento, cargo, situação, datas de criação/atualização e versão; sem setters públicos genéricos | 4.2, D04, D06 |
| R001-02 | A funcional é gerada pelo sistema: 9 dígitos aleatórios (`100000000`–`999999999`), texto, `SecureRandom`, única por restrição no banco, nova tentativa em colisão com limite | 4.3 |
| R001-03 | `name` é obrigatório, sem espaços nas pontas, com tamanho de 2 a 100 caracteres | 4.4 |
| R001-04 | `email` é obrigatório, normalizado (sem espaços nas pontas, minúsculas), com o domínio **exato** configurável (padrão `itau-unibanco.com.br`); subdomínios e domínios parecidos são rejeitados | 4.4 |
| R001-05 | `email` é único entre todos os funcionários, inclusive inativos | 4.4 |
| R001-06 | `department` é texto que corresponde exatamente a um item da lista fixa criada por migration: `Arquitetura`, `E-commerce`, `Tecnologia`, `Recursos Humanos` | 4.4 |
| R001-07 | `role` aceita só `TEAM_MEMBER`, `COORD` ou `MANAGER`; `ADMIN` não é cargo | 4.4 |
| R001-08 | `POST /employees` cadastra um funcionário ativo e retorna 201 com `Location` | 6.1, D02 |
| R001-09 | `GET /employees` retorna um array simples, com filtros `name`, `email`, `department`, `role` e `status` (padrão `ACTIVE`) | 6.1, D01 |
| R001-10 | A listagem é paginada por `page` e `size`, com tamanho máximo, ordenação estável e cabeçalhos `X-Total-Count`, `X-Page`, `X-Page-Size` e `Link` | 6.1 |
| R001-11 | `DELETE /employees/{id}` faz exclusão lógica (situação `INACTIVE`) e retorna 204 | 6.1, D03 |
| R001-12 | Erros seguem Problem Details (`ProblemDetail`), sem stack trace nem detalhe interno: 400, 404, 405, 409 (e 500 genérico) | 6.3 |
| R001-13 | Persistência em PostgreSQL com Flyway; o Hibernate só valida o schema; sem H2 | 3, D08 |
| R001-14 | Documentação OpenAPI com Swagger UI | 3, D10 |
| R001-15 | Execução via Docker (build em múltiplos estágios, usuário sem root) e Docker Compose (aplicação + PostgreSQL); configuração sensível por variáveis de ambiente | 3, 1.4, D11 |
| R001-16 | Testes unitários (JUnit 5 + Mockito) de domínio e casos de uso, testes web dos contratos, testes de arquitetura (ArchUnit) e testes de integração com PostgreSQL real via Testcontainers (adaptador de persistência e contexto da aplicação) | 9, D05, D12 |
| R001-17 | `README.md` cobre D13, avisa que a versão está **sem segurança** e explica as diferenças em relação ao exemplo do enunciado; `AI_USAGE.md` atualizado | 2, 10, 11, D13 |
| R001-18 | ADR registra a escolha do Spring Boot 3.5.16 (fim do suporte open source da linha 3.5), o risco e o caminho de migração para 4.x | 3 |

## Critérios de aceite

### R001-01 — Modelo
- **CA-01:** Dado dados válidos, quando o domínio cria um `Employee`, então ele nasce com situação `ACTIVE`, funcional gerada e datas preenchidas.
- **CA-02:** Dado um `Employee` ativo, quando ele é desativado, então a situação passa a `INACTIVE` e a data de atualização muda.
- **CA-03:** Dado um `Employee` já inativo, quando se tenta desativá-lo, então o domínio rejeita a operação.
- **CA-04:** Dado o código do domínio, quando o ArchUnit roda, então `domain` não depende de Spring, JPA, HTTP nem Jackson.

### R001-02 — Funcional
- **CA-01:** Dado o gerador de funcional, quando gera um valor, então ele tem exatamente 9 dígitos e está entre `100000000` e `999999999`.
- **CA-02:** Dado que a funcional gerada já existe, quando o cadastro é feito, então outra é gerada e o cadastro conclui.
- **CA-03:** Dado que todas as tentativas colidem até o limite, quando o cadastro é feito, então ele falha com erro genérico (500, Problem Details sem detalhe interno) e nada é gravado.
- **CA-04:** Dado um `POST` com o campo `id` no corpo, quando enviado, então recebo 400 (o cliente nunca informa a funcional).

### R001-03 — Nome
- **CA-01:** Dado `name` ausente, vazio ou só com espaços, quando envio `POST /employees`, então recebo 400 indicando o campo `name`.
- **CA-02:** Dado `name` com 1 ou mais de 100 caracteres (após remover espaços das pontas), quando envio, então recebo 400.
- **CA-03:** Dado `"  Ana Souza  "`, quando cadastro, então o nome salvo e retornado é `"Ana Souza"`.
- **CA-04:** Dado `name` com caractere de controle (por exemplo, NUL `\u0000` ou quebra de linha), quando envio, então recebo 400 indicando o campo `name`, e não 500. (Revisão de 29/11/2026; mantido porque o teste de ponta a ponta confirmou, no código do commit `67af979`, que NUL gerava 500 e que a quebra de linha era gravada.)

### R001-04 — E-mail
- **CA-01:** Dado `email` ausente, vazio ou em formato inválido, quando envio `POST /employees`, então recebo 400 indicando o campo `email`.
- **CA-02:** Dado `" Ana.Souza@ITAU-UNIBANCO.COM.BR "`, quando cadastro, então o e-mail salvo e retornado é `"ana.souza@itau-unibanco.com.br"`.
- **CA-03:** Dado um e-mail de subdomínio (`ana@rh.itau-unibanco.com.br`) ou de domínio parecido (`ana@itau-unibanco.com.br.evil.com`, `ana@itauunibanco.com.br`), quando envio, então recebo 400.
- **CA-04:** Dado o domínio configurado com outro valor, quando cadastro um e-mail desse domínio, então o cadastro é aceito.

### R001-05 — Unicidade do e-mail
- **CA-01:** Dado um funcionário ativo com `ana@itau-unibanco.com.br`, quando cadastro outro com `ANA@itau-unibanco.com.br`, então recebo 409.
- **CA-02:** Dado um funcionário **inativo** com esse e-mail, quando cadastro outro com o mesmo e-mail, então recebo 409.
- **CA-03:** Dado dois cadastros simultâneos com o mesmo e-mail, quando ambos chegam ao banco, então só um é gravado e o outro recebe 409 (restrição única no banco).

### R001-06 — Departamento
- **CA-01:** Dado `department` igual a um dos quatro itens, quando cadastro, então o cadastro é aceito e o texto é retornado igual.
- **CA-02:** Dado `department` ausente, vazio, fora da lista ou com grafia diferente (`tecnologia`, `Ecommerce`), quando envio, então recebo 400 indicando o campo `department`.
- **CA-03:** Dado o banco recém-migrado, quando consulto a tabela de departamentos, então ela contém exatamente os quatro itens.
- **CA-04:** Dado `department` com mais de 50 caracteres no `POST` ou no filtro do `GET`, quando envio, então recebo 400 indicando o campo, sem consulta ao banco. (Revisão de 29/11/2026.)

### R001-07 — Cargo
- **CA-01:** Dado `role` igual a `TEAM_MEMBER`, `COORD` ou `MANAGER`, quando cadastro, então o cargo é salvo e retornado com a mesma grafia.
- **CA-02:** Dado `role` ausente, `ADMIN` ou valor desconhecido, quando envio, então recebo 400 indicando o campo `role`.

### R001-08 — Cadastro
- **CA-01:** Dado um corpo válido, quando envio `POST /employees`, então recebo 201, cabeçalho `Location: /employees/{id}` e corpo com `id`, `name`, `email`, `department`, `role` e `status` = `ACTIVE`.
- **CA-02:** Dado um corpo com campo desconhecido ou com `status`, quando envio, então recebo 400.
- **CA-03:** Dado um corpo JSON malformado, quando envio, então recebo 400 em Problem Details.
- **CA-04:** Dado vários campos inválidos, quando envio, então recebo um único 400 listando todos os campos com erro.

### R001-09 — Listagem e filtros
- **CA-01:** Dado funcionários cadastrados, quando chamo `GET /employees` sem parâmetros, então recebo 200 com um **array** só dos ativos, cada item com `id`, `name`, `email`, `department`, `role` e `status`.
- **CA-02:** Dado nenhum funcionário que atenda aos filtros, quando listo, então recebo 200 com `[]`.
- **CA-03:** Dado `name=sou`, quando listo, então recebo os funcionários cujo nome **contém** "sou", sem diferenciar maiúsculas e minúsculas.
- **CA-04:** Dado `email=ANA`, quando listo, então recebo os funcionários cujo e-mail contém "ana" (sem diferenciar maiúsculas e minúsculas).
- **CA-05:** Dado `department=Tecnologia` e/ou `role=COORD`, quando listo, então recebo só os que correspondem **exatamente**; filtros combinados se somam (E).
- **CA-06:** Dado `status=INACTIVE`, quando listo, então recebo só os inativos.
- **CA-07:** Dado `role`, `status` ou `department` com valor inválido, quando listo, então recebo 400.
- **CA-08:** Dado filtro `name` ou `email` com caractere de controle, quando listo, então recebo 400 indicando o parâmetro, e não 500. (Revisão de 29/11/2026; mantido porque o teste de ponta a ponta confirmou, no código do commit `67af979`, que NUL no filtro gerava 500.)

### R001-10 — Paginação
- **CA-01:** Dado nenhum `page`/`size`, quando listo, então recebo a página `0` com até `20` itens e `X-Page: 0`, `X-Page-Size: 20`.
- **CA-02:** Dado 45 funcionários ativos e `page=1&size=20`, quando listo, então recebo 20 itens, `X-Total-Count: 45` e `Link` com `first`, `prev`, `next` e `last`, preservando os filtros.
- **CA-03:** Dado `size` maior que `100`, `size` menor que `1` ou `page` negativo, quando listo, então recebo 400.
- **CA-04:** Dado nomes repetidos, quando listo várias vezes, então a ordem é sempre a mesma (nome e depois funcional, ascendentes).
- **CA-05:** Dado filtros aplicados, quando listo, então `X-Total-Count` conta só os registros filtrados (filtro e paginação na consulta ao banco).
- **CA-06:** Dado `page` além da última página, inclusive um valor muito grande (ex.: `page=21474837&size=100`), quando listo, então recebo 200 com `[]`, `X-Total-Count` correto e `Link` com `last` na última página real e `prev` sem passar dela; nunca 500. (Revisão de 29/11/2026.)

### R001-11 — Exclusão lógica
- **CA-01:** Dado um funcionário ativo, quando envio `DELETE /employees/{id}`, então recebo 204, ele some da listagem padrão e aparece com `status=INACTIVE`.
- **CA-02:** Dado um id inexistente ou já inativo, quando envio `DELETE`, então recebo 404.
- **CA-03:** Dado um id com formato inválido (não tem 9 dígitos), quando envio `DELETE`, então recebo 404.
- **CA-04:** Dado um funcionário excluído, quando consulto o banco, então a linha continua existindo (a funcional nunca é reutilizada).
- **CA-05:** Dado duas gravações simultâneas no mesmo registro, quando a segunda colide com a versão, então recebe 409.

### R001-12 — Erros
- **CA-01:** Dado qualquer erro 400, 404, 405, 409 ou 500, quando ocorre, então a resposta tem `Content-Type: application/problem+json`, `status`, `title` e `detail`, sem stack trace, nome de classe, SQL ou mensagem interna.
- **CA-02:** Dado um erro de validação, quando ocorre, então o Problem Details traz a lista de campos e mensagens.
- **CA-03:** Dado uma requisição com autenticação válida (a partir da spec 002; sem token, a resposta é 401) e uma rota inexistente (por exemplo, `GET /inexistente` ou `GET /employees/123456789/extra`), quando chamo, então recebo 404 em Problem Details com título e texto nossos, em português, sem mencionar recurso estático. Dado uma rota que existe, mas não aceita o método (por exemplo, `GET /employees/123456789`, para onde aponta o `Location` até a Fase 3, que só aceita `DELETE`), quando chamo, então recebo 405 em Problem Details com título e texto nossos, em português, e o cabeçalho `Allow` com os métodos aceitos (`DELETE`). (Revisão de 29/11/2026; 405 ajustado pelo usuário em 29/11/2026; condição "com autenticação válida" aprovada pelo usuário em 29/11/2026, Dúvida 1 do design da spec 002.)

### R001-13 — Persistência
- **CA-01:** Dado um banco vazio, quando a aplicação sobe, então o Flyway cria o schema e o Hibernate apenas o valida (`ddl-auto=validate`).
- **CA-02:** Dado o `pom.xml`, quando inspecionado, então não há H2.

### R001-14 — OpenAPI
- **CA-01:** Dado a aplicação no ar, quando acesso o Swagger UI, então vejo os três endpoints com corpos, parâmetros e respostas de erro documentados.

### R001-15 — Docker
- **CA-01:** Dado um clone limpo e um `.env` criado a partir do `.env.example`, quando executo `docker compose up --build`, então o PostgreSQL e a aplicação sobem e `GET /employees` responde 200.
- **CA-02:** Dado a imagem da aplicação, quando inspecionada, então ela roda com usuário sem root e foi gerada em build de múltiplos estágios.
- **CA-03:** Dado o repositório, quando inspecionado, então não há senha real; as credenciais do banco vêm de variáveis de ambiente.
- **CA-04:** Dado o Compose desta fase (API sem autenticação), quando inspecionado, então as portas da aplicação e do banco são publicadas só em `127.0.0.1`. Na Fase 3, com autenticação, a porta da aplicação volta a todas as interfaces. (Revisão de 29/11/2026.)

### R001-16 — Testes
- **CA-01:** Dado o código, quando executo `.\mvnw.cmd verify`, então compilação, testes unitários, testes web e ArchUnit passam.
- **CA-02:** Dado os testes unitários, quando executados, então não sobem o Spring.
- **CA-03:** Dado o Docker em execução, quando executo `.\mvnw.cmd verify`, então os testes de integração (`*IT`) rodam contra PostgreSQL real (Testcontainers) e passam; `.\mvnw.cmd test` continua rodando sem banco nem Docker.

### R001-17 — Documentação
- **CA-01:** Dado o README, quando lido, então ele traz: compilar e executar localmente (banco no Docker), testar, rodar com Docker Compose, exemplos de chamada, link do Swagger UI, variáveis de ambiente, uso de IA, aviso de **API sem segurança nesta versão** e as diferenças em relação ao enunciado (campos extras, domínio do e-mail, paginação).
- **CA-02:** Dado o `AI_USAGE.md`, quando lido, então ele registra o uso real de IA na Fase 2.

### R001-18 — ADR do Spring Boot
- **CA-01:** Dado `docs/adr/`, quando lido, então existe um ADR com a escolha do Boot 3.5.16, o risco do fim do suporte open source e o caminho para 4.x; o README menciona isso.

## Decisões internas (reversíveis, registradas aqui)
- Tamanho máximo do e-mail: 254 caracteres.
- Limite de tentativas para gerar a funcional: 10.
- Paginação começa em `page=0` (padrão do Spring Data); `size` padrão 20, máximo 100.
- Ordenação: `name` e depois `id`, ascendentes.
- Domínio do e-mail na propriedade `app.employee.email-domain` (variável de ambiente opcional, padrão `itau-unibanco.com.br`).
- Nesta fase, sem autenticação, os inativos aparecem na lista para qualquer um com `status=INACTIVE`. Na Fase 3, isso ficará restrito a quem pode gerenciá-los.
- Concorrência otimista só interna (versão no banco, sem ETag), conforme decisão 3 da Fase 0.

## Fora de escopo (Fases 3 a 5)
- Autenticação, contas, senhas (inclusive a senha temporária na resposta do POST), permissões, ADMIN, perfil `demo` e auditoria.
- `GET /employees/{id}`, `PATCH`, reativação e redefinição de senha, e os métodos de domínio que só eles usam (renomear, transferir, mudar cargo, reativar).
- GitHub Actions e metas de cobertura do JaCoCo (Fase 4). Nesta fase, a cobertura é medida e informada, mas não bloqueia o build.
- Testcontainers além do adaptador de persistência e do teste de contexto (o restante fica para a Fase 4). A antecipação desses dois foi decidida em 28/11/2026 (design, Dúvida 1 = B).
- Spring Boot Admin e Actuator protegido (Fase 5).
- Frontend.

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | Sem login nesta fase, o `role` é obrigatório no `POST`? | A) obrigatório; B) opcional, com padrão `TEAM_MEMBER` | A: evita cargo implícito e prepara a regra da Fase 3 (COORD só cria `TEAM_MEMBER`) | A (28/11/2026) |
| 2 | O `POST` rejeita campos desconhecidos (`id`, `status`, outros)? | A) rejeita com 400; B) ignora | A: mesmo comportamento que o PATCH terá, e deixa claro que o cliente não define a funcional | A (28/11/2026) |
| 3 | Limites do nome | A) 2 a 100; B) outro intervalo | A | A (28/11/2026) |
| 4 | Paginação começa em 0 ou 1? | A) 0 (padrão do Spring); B) 1 | A: menos conversão, padrão conhecido | A (28/11/2026) |
