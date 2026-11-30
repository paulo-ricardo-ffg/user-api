# 002 — Contas de acesso e autenticação (Fase 3): requisitos

- **Status:** Aprovado em 29/11/2026 (escrito em 29/11/2026; respostas do usuário às Dúvidas 1 a 14 incorporadas e confirmadas ao orquestrador em 29/11/2026; aprovados também: até a 003 só o ADMIN faz login, Dúvida 14 = A, os 2 registros de sandbox ficam sem conta)
- **Fase:** 3 — segurança (spec 1 de 3: `002` contas e autenticação; `003` autorização e operações; `004` auditoria e perfil `demo`)
- **Requisitos do desafio atendidos:** nenhum novo diretamente. Mantém D01–D03 (agora autenticados), D05, D06, D09, D10, D11 e D12. Atende às seções 4.2, 4.3, 6.2, 6.3, 7.1, 7.2 e 7.3 do prompt mestre.

## Contexto
A versão da Fase 2 (spec 001) não tem segurança: qualquer cliente lista, cadastra e exclui funcionários. Esta spec cria a conta de acesso, separada do `Employee`, e a autenticação por funcional e senha, com access token JWT curto, refresh token opaco e rotativo, sessão de 4 horas, regras de senha, bloqueio por tentativas e o primeiro `ADMIN`. A autorização por cargo e departamento fica para a spec 003. Por isso, ao fim desta spec, as rotas `/employees` só exigem autenticação; isso é aceitável porque a `main` só recebe o merge ao fim da Fase 3 (seção 11, "Nunca deixe a branch principal com segurança pela metade").

## Requisitos

| ID | Descrição | Origem (prompt mestre) |
|---|---|---|
| R002-01 | Conta de acesso separada das regras do `Employee`: funcional, hash da senha, indicador de troca obrigatória, tentativas erradas, fim do bloqueio e tipo da conta (`EMPLOYEE` ou `ADMIN`); regras em métodos com intenção, sem setters públicos genéricos | 4.2, 4.1 |
| R002-02 | Todo `Employee` tem conta; o `ADMIN` tem conta, mas não é `Employee` e não aparece em `/employees` | 4.2 |
| R002-03 | A funcional é única entre todas as contas, inclusive `ADMIN`, garantida por restrição no banco, e nunca é reutilizada | 4.3 |
| R002-04 | Tabelas de contas e sessões criadas em migration de schema nova; a `V1` não é editada; não há migração de dados: os registros existentes são de sandbox e não ganham conta (Dúvidas 1 e 12) | 11 (Fase 3), 4.2 |
| R002-05 | `POST /auth/login` com funcional e senha devolve access token e refresh token no corpo da resposta | 6.2, 7.1 |
| R002-06 | Falha de login retorna sempre o mesmo 401, sem indicar se a conta não existe, está inativa ou bloqueada, nem se a senha está errada | 6.3, 7.2 |
| R002-07 | Access token JWT de até 15 minutos, nunca além do fim da sessão, assinado com chave assimétrica (RSA ou EC, Dúvida 2); validação de assinatura, algoritmo, expiração e emissor com o suporte do próprio Spring Security | 7.1 |
| R002-08 | Chave privada de assinatura do JWT (o "segredo" da seção 7.1) em variável de ambiente, sem valor padrão: a aplicação não sobe sem ela | 7.1, 1.4 |
| R002-09 | Refresh token opaco e aleatório; só o hash é salvo | 7.1 |
| R002-10 | `POST /auth/refresh` é rotativo: cada uso devolve novo access token e novo refresh token e invalida o anterior | 6.2, 7.1 |
| R002-11 | A sessão expira 4 horas após o login; a rotação não estende esse prazo | 7.1 |
| R002-12 | Reutilizar um refresh token já trocado revoga a sessão inteira | 7.1 |
| R002-13 | A rotação é segura em requisições simultâneas | 7.1 |
| R002-14 | A cada requisição autenticada, o sistema confere no banco se a conta está ativa e a sessão é válida, e lê o cargo e o departamento atuais; não confia nessas informações dentro do token | 7.1 |
| R002-15 | `POST /auth/logout` revoga a sessão imediatamente, inclusive o access token já emitido | 6.2, 7.1 |
| R002-16 | `POST /auth/change-password` troca a própria senha (exige a senha atual) e revoga imediatamente todas as sessões da conta | 6.2, 7.1, 7.2, 5 (alterar a própria senha) |
| R002-17 | A exclusão de um funcionário (`DELETE /employees/{id}`, já existente) revoga imediatamente todas as sessões da conta dele (ver Dúvida 9) | 7.1 |
| R002-18 | Senhas: hash com BCrypt; de 12 a 64 caracteres, até 72 bytes; a nova senha deve ser diferente da atual | 7.2 |
| R002-19 | Enquanto a troca de senha for obrigatória, o usuário só pode trocar a senha ou sair; as demais rotas protegidas retornam 403, inclusive `POST /auth/refresh` (Dúvida 7) | 7.2 |
| R002-20 | 5 tentativas erradas bloqueiam a conta por 15 minutos; erros de senha atual na troca também contam; um sucesso zera a contagem; o bloqueio revoga todas as sessões da conta (Dúvida 5); não há aviso prévio de bloqueio (Dúvida 13) | 7.2 |
| R002-21 | Primeiro `ADMIN` criado na inicialização somente se não houver `ADMIN`, de forma idempotente, com funcional aleatória, senha inicial em variável de ambiente e troca obrigatória; a funcional vai para o log e a senha nunca | 7.3 |
| R002-22 | API sem sessão HTTP, com Bearer token; `/auth/login` e `/auth/refresh` são públicas; `/employees` exige autenticação válida; o Swagger UI continua público, com Bearer token configurado | 7.1, 10 (README: Swagger UI) |
| R002-23 | Respostas que contêm token ou senha usam `Cache-Control: no-store` | 6.1 (respostas com senha), 7.1 |
| R002-24 | Erros em Problem Details (`ProblemDetail`), sem stack trace nem detalhe interno, inclusive 401 e 403; senha, token e hash nunca aparecem em log nem em resposta de erro | 6.3, 1.4 |
| R002-25 | ADR registra que os tokens vão no corpo da resposta e que o uso de cookies e o CORS serão revistos com o frontend | 7.1 |
| R002-26 | Documentação: OpenAPI com as rotas `/auth` e o esquema Bearer; README explica como obter a funcional do primeiro `ADMIN`, as variáveis de ambiente novas e que a API passou a exigir autenticação | 7.3, 10, 2, D10, D13 |
| R002-27 | Testes dos casos obrigatórios desta spec (acesso após logout e exclusão, reutilização do refresh token, fim das 4 horas, bloqueio, troca obrigatória), com relógio controlável nos testes de tempo | 9 |

## Critérios de aceite

### R002-01 — Conta de acesso
- **CA-01:** Dado o código do domínio, quando inspecionado, então a conta de acesso é um modelo próprio, separado do agregado `Employee`, com funcional, hash da senha, indicador de troca obrigatória, número de tentativas erradas, fim do bloqueio (pode ser vazio) e tipo da conta (`EMPLOYEE` ou `ADMIN`).
- **CA-02:** Dado a conta de acesso, quando inspecionada, então não há setters públicos genéricos; as mudanças ocorrem por métodos com intenção (por exemplo: registrar falha de autenticação, registrar sucesso, trocar a senha).
- **CA-03:** Dado o código do domínio da conta, quando o ArchUnit roda, então ele não depende de Spring, JPA, HTTP, Jackson nem da biblioteca de BCrypt (o hash é calculado por uma porta de saída).

### R002-02 — Employee, ADMIN e conta
- **CA-01:** Dado um banco criado do zero com as migrations desta spec, quando funcionários são cadastrados e consulto funcionários e contas, então todo registro de `employees` tem uma conta do tipo `EMPLOYEE` com a mesma funcional.
- **CA-02:** Dado um `POST /employees` válido, quando o cadastro conclui, então o funcionário e a conta do tipo `EMPLOYEE` são gravados juntos (ou nenhum dos dois). Até a spec 003 (senha temporária no `POST`), essa conta nasce sem senha utilizável e com troca obrigatória: nenhuma senha permite login.
- **CA-03:** Dado o primeiro `ADMIN` criado, quando chamo `GET /employees` com qualquer combinação de filtros (inclusive `status=INACTIVE`), então ele não aparece na lista nem no `X-Total-Count`.
- **CA-04:** Dado a funcional do `ADMIN`, quando envio `DELETE /employees/{funcional do ADMIN}` autenticado, então recebo 404 e a conta do `ADMIN` não muda.

### R002-03 — Unicidade da funcional
- **CA-01:** Dado uma conta `ADMIN` com a funcional `X`, quando o gerador de funcional devolve `X` em um `POST /employees`, então outra funcional é gerada e o cadastro conclui com funcional diferente de `X`.
- **CA-02:** Dado duas contas com a mesma funcional gravadas diretamente no banco (em teste de integração), quando a segunda gravação ocorre, então o banco a recusa por restrição.
- **CA-03:** Dado um funcionário excluído logicamente, quando novos funcionários e contas são criados, então a funcional dele nunca é atribuída a outra conta.

### R002-04 — Migration
- **CA-01:** Dado o repositório, quando comparo `V1__create_departments_and_employees.sql` com a versão do commit `07728c8`, então o arquivo é idêntico.
- **CA-02:** Dado um banco já migrado com a `V1`, quando a aplicação desta spec sobe, então o Flyway aplica só as migrations novas e o Hibernate valida o schema. Nenhuma migration cria contas nem copia dados de funcionários existentes (Dúvidas 1 e 12); bancos de sandbox com funcionários da Fase 2 podem ser recriados, com aprovação própria.
- **CA-03:** Dado um banco vazio, quando a aplicação sobe, então todas as migrations são aplicadas em ordem e o schema é validado (`ddl-auto=validate`).

### R002-05 — Login
- **CA-01:** Dado uma conta ativa, não bloqueada, com senha conhecida, quando envio `POST /auth/login` com a funcional e a senha corretas, então recebo 200 com access token e refresh token no corpo e o cabeçalho `Cache-Control: no-store`.
- **CA-02:** Dado um login bem-sucedido, quando inspeciono a resposta, então não há cabeçalho `Set-Cookie`.
- **CA-03:** Dado um corpo JSON malformado, vazio ou com propriedade desconhecida, quando envio `POST /auth/login`, então recebo 400 em Problem Details, sem informação sobre a conta (ver Dúvida 11).
- **CA-04:** Dado um login bem-sucedido, quando ele ocorre, então uma nova sessão é criada no banco com início igual ao instante do login e a contagem de tentativas erradas da conta volta a 0.

### R002-06 — Falha de login uniforme
- **CA-01:** Dado cada um dos casos (funcional inexistente; funcional com formato inválido; conta de funcionário inativo; conta bloqueada com a senha correta; conta bloqueada com senha errada; senha errada; senha com mais de 72 bytes), quando envio `POST /auth/login`, então recebo 401 com o mesmo `status`, `title` e `detail` em Problem Details, sem tokens.
- **CA-02:** Dado os casos do CA-01, quando comparo as respostas, então os cabeçalhos relevantes e o corpo são idênticos entre si.
- **CA-03:** Dado uma funcional inexistente, quando o login é tentado, então o servidor também executa uma verificação de hash BCrypt (contra um hash fictício), para não revelar a inexistência pelo tempo de resposta.
- **CA-04:** Dado uma senha com menos de 12 ou mais de 64 caracteres no login, quando envio, então recebo o mesmo 401 do CA-01 (as regras de formação de senha valem para a troca, não para o login).

### R002-07 — Access token
- **CA-01:** Dado um login às 10:00:00 (relógio controlável), quando inspeciono o access token, então ele é um JWT assinado com algoritmo assimétrico (RSA ou EC, definido no design), com emissor configurado e expiração em até 15 minutos.
- **CA-02:** Dado uma sessão iniciada às 10:00:00 e um refresh às 13:50:00, quando inspeciono o novo access token, então a expiração é no máximo 14:00:00 (fim da sessão), e não 14:05:00.
- **CA-03:** Dado um access token expirado, quando chamo `GET /employees`, então recebo 401 em Problem Details.
- **CA-04:** Dado um access token com assinatura adulterada, assinado com outra chave, com algoritmo diferente do configurado (inclusive `none` e algoritmos HMAC usando a chave pública como segredo) ou com emissor diferente, quando chamo `GET /employees`, então recebo 401 em Problem Details.
- **CA-05:** Dado um valor qualquer que não seja JWT no cabeçalho `Authorization: Bearer`, quando chamo `GET /employees`, então recebo 401 em Problem Details.

### R002-08 — Chave de assinatura do JWT
- **CA-01:** Dado a variável de ambiente da chave privada ausente ou vazia, quando a aplicação sobe, então a inicialização falha com mensagem clara no log que indica a variável (sem imprimir valor algum).
- **CA-02:** Dado o repositório (`application.yaml`, `.env.example`, `docker-compose.yml`, recursos de teste fora do escopo de teste), quando inspecionado, então não há chave privada real nem valor padrão; o `.env.example` tem só um marcador. Chaves usadas em testes são geradas no próprio teste ou claramente fictícias.
- **CA-03:** Dado um valor que não é uma chave privada RSA ou EC válida, ou uma chave abaixo do tamanho mínimo definido no design, quando a aplicação sobe, então a inicialização falha com mensagem clara, sem imprimir a chave.
- **CA-04:** Dado o README, quando lido, então ele explica como gerar um par de chaves de desenvolvimento e onde colocá-lo, sem trazer chave alguma.

### R002-09 — Refresh token opaco
- **CA-01:** Dado um login, quando inspeciono o refresh token, então ele é um valor aleatório e opaco (não é JWT nem contém funcional, data ou cargo legíveis).
- **CA-02:** Dado um login, quando consulto o banco, então só o hash do refresh token está gravado; o valor recebido pelo cliente não aparece em nenhuma coluna.

### R002-10 — Rotação do refresh
- **CA-01:** Dado um refresh token válido, quando envio `POST /auth/refresh` com ele, então recebo 200 com novo access token e novo refresh token, diferentes dos anteriores, e `Cache-Control: no-store`.
- **CA-02:** Dado um refresh token inexistente, malformado, de sessão revogada ou de sessão expirada, quando envio `POST /auth/refresh`, então recebo 401 em Problem Details, sem tokens.
- **CA-03:** Dado um refresh token válido de uma conta que ficou inativa, quando envio `POST /auth/refresh`, então recebo 401.
- **CA-04:** Dado uma rotação concluída, quando uso o novo refresh token, então a rotação funciona de novo, dentro do prazo da sessão.

### R002-11 — Prazo da sessão
- **CA-01:** Dado um login às 10:00:00 e rotações a cada 10 minutos, quando envio `POST /auth/refresh` às 14:00:00 ou depois, então recebo 401 (a rotação não estendeu o prazo).
- **CA-02:** Dado um login às 10:00:00, quando envio `POST /auth/refresh` às 13:59:59 com um refresh válido, então recebo 200.
- **CA-03:** Dado uma sessão que passou de 4 horas, quando uso um access token dela ainda não expirado pelo próprio prazo, então recebo 401 (consequência do R002-07 CA-02 e da verificação no banco do R002-14).

### R002-12 — Reutilização do refresh
- **CA-01:** Dado um refresh token `R1` já trocado por `R2`, quando envio `POST /auth/refresh` com `R1`, então recebo 401 e a sessão inteira é revogada.
- **CA-02:** Dado a sessão revogada pelo CA-01, quando envio `POST /auth/refresh` com `R2`, então recebo 401.
- **CA-03:** Dado a sessão revogada pelo CA-01, quando uso o access token emitido junto com `R2`, então recebo 401 em `GET /employees`.
- **CA-04:** Dado outra sessão da mesma conta, aberta em outro login, quando ocorre a reutilização do CA-01, então essa outra sessão continua válida.

### R002-13 — Rotação concorrente
- **CA-01:** Dado um refresh token válido, quando duas ou mais requisições `POST /auth/refresh` com ele chegam ao mesmo tempo, então no máximo uma recebe 200 com novos tokens; as demais recebem 401.
- **CA-02:** Dado o cenário do CA-01, quando a perdedora é processada, então ela é tratada como reutilização (Dúvida 3): a sessão inteira é revogada, e os tokens entregues à vencedora também passam a receber 401.
- **CA-03:** Dado o cenário do CA-01, quando consulto o banco, então nunca existem dois refresh tokens válidos para a mesma sessão.

### R002-14 — Verificação no banco a cada requisição
- **CA-01:** Dado um access token válido de um funcionário, quando o funcionário é excluído (`DELETE /employees/{id}`) e o mesmo token é usado em seguida, então recebo 401.
- **CA-02:** Dado um access token válido de uma sessão revogada (logout, troca de senha ou reutilização de refresh), quando o token é usado antes da expiração, então recebo 401.
- **CA-03:** Dado um access token válido, quando o cargo ou o departamento do funcionário muda no banco e o mesmo token é usado em seguida, então o usuário autenticado entregue à aplicação traz o cargo e o departamento novos (verificado em teste do componente de autenticação).
- **CA-04:** Dado um access token cujo conteúdo diga outro cargo ou departamento (token forjado com a chave privada de teste), quando é usado, então o usuário autenticado traz os valores do banco, não os do token.

### R002-15 — Logout
- **CA-01:** Dado uma sessão válida, quando envio `POST /auth/logout` com o access token dela, então recebo 204 (ver Dúvida 11).
- **CA-02:** Dado o logout do CA-01, quando uso o mesmo access token em `GET /employees` ou em `POST /auth/change-password`, então recebo 401.
- **CA-03:** Dado o logout do CA-01, quando envio `POST /auth/refresh` com o refresh token daquela sessão, então recebo 401.
- **CA-04:** Dado outra sessão da mesma conta, quando ocorre o logout do CA-01, então essa outra sessão continua válida.
- **CA-05:** Dado nenhum token, token inválido ou de sessão já revogada, quando envio `POST /auth/logout`, então recebo 401.
- **CA-06:** Dado uma conta com troca de senha obrigatória, quando envio `POST /auth/logout`, então o logout funciona (204).

### R002-16 — Troca de senha
- **CA-01:** Dado uma sessão válida, quando envio `POST /auth/change-password` com a senha atual correta e uma nova senha válida, então recebo 204 (ver Dúvida 11), o hash da senha muda e o indicador de troca obrigatória fica desligado.
- **CA-02:** Dado a troca do CA-01, quando uso o access token ou o refresh token de qualquer sessão da conta (inclusive a usada na troca), então recebo 401.
- **CA-03:** Dado a troca do CA-01, quando faço login com a senha antiga, então recebo 401; com a nova, recebo 200.
- **CA-04:** Dado a senha atual errada (sem chegar ao bloqueio), quando envio a troca, então recebo 400 em Problem Details com erro no campo da senha atual (Dúvida 6), nada muda na senha e a tentativa conta para o bloqueio (R002-20).
- **CA-05:** Dado a nova senha fora das regras do R002-18, quando envio a troca, então recebo 400 indicando o campo, e a senha não muda.
- **CA-06:** Dado a troca feita por uma conta `ADMIN`, quando envio com dados válidos, então ela funciona como no CA-01.
- **CA-07:** Dado nenhum token ou token inválido, quando envio `POST /auth/change-password`, então recebo 401.
- **CA-08:** Dado um funcionário excluído cuja sessão ainda não foi revogada (corrida entre a exclusão e a troca), quando envia `POST /auth/change-password`, então recebe 401, a senha não muda e nenhuma tentativa é contada (decisão do usuário em 30/11/2026).

### R002-17 — Exclusão revoga sessões
- **CA-01:** Dado um funcionário com duas sessões abertas, quando ele é excluído por `DELETE /employees/{id}`, então todas as sessões da conta dele ficam revogadas: os access tokens e os refresh tokens delas recebem 401.
- **CA-02:** Dado o funcionário excluído, quando tenta `POST /auth/login` com a senha correta, então recebe o 401 uniforme do R002-06.

### R002-18 — Regras de senha
- **CA-01:** Dado uma nova senha com 11 caracteres ou com 65 caracteres, quando envio a troca, então recebo 400 indicando o campo da nova senha.
- **CA-02:** Dado uma nova senha com 12 caracteres e outra com 64 caracteres (ASCII), quando envio a troca, então ela é aceita.
- **CA-03:** Dado uma nova senha com até 64 caracteres, mas com mais de 72 bytes em UTF-8 (por exemplo, caracteres acentuados ou emojis), quando envio a troca, então recebo 400 indicando o campo.
- **CA-04:** Dado uma nova senha igual à atual, quando envio a troca com a senha atual correta, então recebo 400 indicando o campo da nova senha, e a senha não muda.
- **CA-05:** Dado uma senha gravada, quando consulto o banco, então a coluna guarda um hash BCrypt, nunca a senha em texto.

### R002-19 — Troca obrigatória
- **CA-01:** Dado uma conta com troca obrigatória e um login bem-sucedido, quando chamo `GET /employees`, `POST /employees` ou `DELETE /employees/{id}` com o access token, então recebo 403 em Problem Details, que informa que a troca de senha é obrigatória.
- **CA-02:** Dado a mesma conta, quando chamo `POST /auth/change-password` ou `POST /auth/logout`, então a rota funciona normalmente.
- **CA-03:** Dado a troca concluída e um novo login, quando chamo `GET /employees`, então recebo 200.
- **CA-04:** Dado a mesma conta, quando envio `POST /auth/refresh` com um refresh válido, então recebo 403 em Problem Details, sem tokens, com texto que orienta a fazer login de novo e trocar a senha (Dúvida 7).
- **CA-05:** Dado o access token da mesma conta expirado, quando a pessoa faz `POST /auth/login` de novo com a senha correta, então recebe 200 e continua sujeita a este requisito até trocar a senha.

### R002-20 — Bloqueio
- **CA-01:** Dado uma conta com 4 tentativas erradas, quando erro a senha pela 5ª vez no login, então recebo 401 e a conta fica bloqueada por 15 minutos a partir desse instante.
- **CA-02:** Dado uma conta bloqueada, quando envio a senha correta antes do fim do bloqueio, então recebo o 401 uniforme e nenhuma sessão é criada.
- **CA-03:** Dado uma conta bloqueada às 10:00:00 (relógio controlável), quando envio a senha correta às 10:15:00 ou depois, então recebo 200.
- **CA-04:** Dado erros de senha atual em `POST /auth/change-password`, quando somados a erros de login chegam a 5, então a conta fica bloqueada da mesma forma.
- **CA-05:** Dado uma conta com 3 tentativas erradas, quando faço login (ou troca de senha) com sucesso, então a contagem volta a 0, e 4 novos erros não bloqueiam.
- **CA-06:** Dado tentativas erradas simultâneas na mesma conta, quando processadas, então nenhuma deixa de ser contada.
- **CA-07:** Dado uma conta bloqueada às 10:00:00, quando envio senhas (certas ou erradas) às 10:05:00 e às 10:10:00, então recebo o 401 uniforme, a senha não é verificada, as tentativas não contam e o bloqueio continua terminando às 10:15:00 (Dúvida 14).
- **CA-08:** Dado o fim do bloqueio do CA-07, quando erro a senha 4 vezes, então a conta não é bloqueada de novo (a contagem voltou a 0 no momento do bloqueio); a 5ª falha bloqueia outra vez.
- **CA-09:** Dado uma conta com duas sessões abertas, quando ela é bloqueada (por erros de login ou de troca de senha), então todas as sessões são revogadas na hora: access tokens e refresh tokens delas recebem 401 (Dúvida 5).
- **CA-10:** Dado uma conta com 4 tentativas erradas, quando a resposta de login (401) ou de troca de senha (400) é gerada, então ela não traz aviso de bloqueio iminente nem o número de tentativas restantes (Dúvida 13).

### R002-21 — Primeiro ADMIN
- **CA-01:** Dado um banco sem conta `ADMIN` e a variável da senha inicial definida com uma senha válida, quando a aplicação sobe, então é criada uma conta `ADMIN` com funcional aleatória de 9 dígitos (única entre todas as contas), hash BCrypt da senha e troca obrigatória ligada.
- **CA-02:** Dado a criação do CA-01, quando leio o log, então a funcional do `ADMIN` aparece e a senha (e o hash) não aparece em nenhum nível de log.
- **CA-03:** Dado um banco que já tem conta `ADMIN`, quando a aplicação sobe de novo (com ou sem a variável), então nenhuma conta nova é criada e a senha do `ADMIN` existente não muda.
- **CA-04:** Dado duas instâncias subindo ao mesmo tempo contra um banco sem `ADMIN`, quando ambas tentam criá-lo, então existe só um `ADMIN` ao final.
- **CA-05:** Dado o `ADMIN` recém-criado, quando faz login com a senha inicial, então recebe 200 e fica sujeito ao R002-19 até trocar a senha.
- **CA-06:** Dado um banco sem `ADMIN` e a variável da senha inicial ausente, vazia ou fora das regras do R002-18, quando a aplicação sobe, então a inicialização falha (Dúvida 8) com mensagem clara no log que diz qual variável falta ou qual regra foi violada (por exemplo, "menos de 12 caracteres" ou "mais de 72 bytes"), sem imprimir o valor.
- **CA-07:** Dado o repositório, quando inspecionado, então não há senha inicial real; o `.env.example` tem só um marcador.
- **CA-08:** Dado que, durante a criação do primeiro `ADMIN`, um cadastro de funcionário grava uma conta com a mesma funcional sorteada, quando a gravação do `ADMIN` colide, então a criação é repetida do início em uma nova transação (lock, verificação de `ADMIN` existente e novo sorteio); a subida só falha se 3 tentativas seguidas colidirem, com mensagem clara e sem a senha (decisão do usuário em 30/11/2026).

### R002-22 — Proteção geral das rotas
- **CA-01:** Dado nenhum cabeçalho `Authorization`, quando chamo `GET /employees`, `POST /employees` ou `DELETE /employees/{id}`, então recebo 401 em Problem Details.
- **CA-02:** Dado nenhum token, quando chamo `POST /auth/login` ou `POST /auth/refresh`, então a rota é processada (não há 401 por falta de Bearer).
- **CA-03:** Dado nenhum token, quando acesso o Swagger UI e a especificação OpenAPI, então recebo 200.
- **CA-04:** Dado qualquer requisição, quando a resposta é gerada, então não há sessão HTTP criada nem cookie de sessão (`Set-Cookie`).
- **CA-05:** Dado um access token válido de conta sem troca obrigatória, quando chamo `GET /employees`, então recebo 200, sem regras de cargo nesta spec (autorização na spec 003).

### R002-23 — Cache
- **CA-01:** Dado respostas de sucesso de `POST /auth/login` e `POST /auth/refresh`, quando inspecionadas, então trazem `Cache-Control: no-store`.

### R002-24 — Erros e logs
- **CA-01:** Dado qualquer 400, 401 ou 403 das rotas `/auth` e dos 401 e 403 em `/employees`, quando ocorre, então a resposta tem `Content-Type: application/problem+json`, `status`, `title` e `detail` em português, sem stack trace, nome de classe, SQL, mensagem da biblioteca de JWT ou motivo interno da falha.
- **CA-02:** Dado a execução dos testes desta spec (login, refresh, logout, troca, falhas e criação do `ADMIN`), quando procuro no log as senhas, os tokens e os hashes usados, então nenhum aparece.
- **CA-03:** Dado records ou objetos que carregam senha ou token, quando o `toString()` é chamado, então o valor sensível aparece mascarado.

### R002-25 — ADR de tokens
- **CA-01:** Dado `docs/adr/`, quando lido, então existe um ADR que registra que os tokens vão no corpo da resposta e que cookies e CORS serão revistos com o frontend.

### R002-26 — Documentação
- **CA-01:** Dado o Swagger UI, quando acesso, então vejo as quatro rotas `/auth` com corpos e respostas de erro e posso informar um Bearer token para chamar `/employees`.
- **CA-02:** Dado o README, quando lido, então explica como obter a funcional do primeiro `ADMIN` (no log), as variáveis de ambiente novas (chave privada do JWT e senha inicial do `ADMIN`, só com marcadores), o fluxo login → chamada com Bearer → refresh → logout, e que a API passou a exigir autenticação, ao contrário do `curl` do enunciado.

### R002-27 — Testes obrigatórios
- **CA-01:** Dado a suíte, quando executo `.\mvnw.cmd verify`, então há testes, e eles passam, para: acesso após logout; acesso após exclusão; reutilização do refresh token; fim das 4 horas; bloqueio (inclusive o fim dos 15 minutos); troca obrigatória.
- **CA-02:** Dado os testes de tempo (expiração do access token, sessão de 4 horas, bloqueio de 15 minutos), quando executados, então usam relógio controlável, sem `sleep`.
- **CA-03:** Dado os testes unitários da conta e dos casos de uso de autenticação, quando executados, então não sobem o Spring.

## Fora de escopo
- **Spec 003:** política de autorização por cargo e departamento (seção 5), alcance na consulta da listagem, `GET /employees/{id}`, `PATCH /employees/{id}`, `POST /employees/{id}/reactivate`, `POST /employees/{id}/password-reset`, senha temporária na resposta do `POST /employees` e os testes de permissões. A revogação de sessões por redefinição de senha (7.1) entra com a própria redefinição, na 003.
- **Spec 004:** auditoria (7.5) e perfil `demo` (7.4), inclusive o `ADMIN` de demonstração e a interação dele com a criação do primeiro `ADMIN`.
- **Ao fim desta spec,** as rotas `/employees` só exigem autenticação, sem regras de cargo ou departamento: qualquer conta autenticada e sem troca obrigatória lista, cadastra e exclui. Isso é aceitável porque a `main` só recebe o merge ao fim da Fase 3.
- Spring Boot Admin e Actuator protegido (7.6, Fase 5).
- Cookies, CORS e frontend (registrados no ADR do R002-25).
- Endpoint de consulta do próprio cadastro ("quem sou eu") e de listagem de sessões: não previstos no prompt mestre.
- Criação ou gestão de outras contas `ADMIN` pela API (seção 5).
- Itens da Fase 4 já listados em `docs/memory/current-state.md` (agente do Mockito, 406/415, limite de corpo, chave JSON duplicada etc.).

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | **Funcionários sem conta.** A `V1` já existe e não pode ser editada, e os funcionários da Fase 2 (e os criados por `POST /employees` antes da spec 003) não têm conta. Pela seção 4.2, todo `Employee` tem conta. Como eles ganham conta e acesso? | A) Migration `V2` cria uma conta `EMPLOYEE` para cada funcionário existente, **sem senha utilizável** (nenhuma senha permite login) e com troca obrigatória; o `POST /employees` passa a criar a conta no mesmo formato; só a redefinição de senha da 003 (e a senha temporária do `POST`, também na 003) dá acesso. Prós: cumpre "todo Employee tem conta" desde a 002; permite a restrição de unicidade da funcional entre todas as contas (seção 4.3) e uma chave estrangeira de `employees` para as contas; nenhuma senha é gerada nem exibida; não toca na `V1`. Contras: até a 003, só o `ADMIN` (e contas criadas nos testes) consegue logar. B) Na inicialização, a aplicação cria contas com senha temporária para quem não tem. Prós: acesso imediato. Contras: a senha temporária precisaria ser mostrada em algum lugar, e o log é proibido para senhas (seção 1.4 e 7.3); mistura migração de dados com inicialização. C) Deixar sem conta até a 003. Prós: nada a fazer agora. Contras: viola a seção 4.2 durante a fase; impede a restrição de unicidade da funcional entre contas e funcionários; a 003 teria de resolver o mesmo problema mais tarde. | **A.** É a única que cumpre 4.2 e 4.3 sem expor senha; o acesso desses funcionários passa a existir com a redefinição da 003, que o `ADMIN` executa. | 29/11/2026, usuário: "Todos os funcionários são de testes, pode excluir." Complemento na Dúvida 12: sem migração de dados |
| 2 | **Força mínima do segredo do JWT.** A seção 7.1 pede "segredo forte", mas não define o mínimo. | A) Recusar a subida com segredo menor que 256 bits (32 bytes), o mínimo para HMAC-SHA256 pela RFC 7518; B) só exigir que exista (não vazio); C) usar par de chaves assimétricas em vez de segredo. | **A.** Torna "forte" verificável, com algoritmo HMAC-SHA256 (algoritmo exato e forma de codificação do segredo registrados no design). C é mais complexo sem ganho real com um único serviço. | 29/11/2026, usuário: C, com RSA ou EC. A escolha entre RSA e EC, o algoritmo exato, o tamanho mínimo da chave e a forma de fornecer a chave pública ficam para o design |
| 3 | **Requisições perdedoras na rotação concorrente.** Quando duas requisições usam o mesmo refresh ao mesmo tempo, a perdedora usou um token que a vencedora acabou de trocar. Isso é "reutilização" (revoga a sessão)? | A) Sim: a perdedora recebe 401 e a sessão inteira é revogada (mais seguro; um cliente legítimo com corrida perde a sessão e faz login de novo); B) Não: a perdedora recebe 401, mas a sessão continua com o token da vencedora; C) janela de tolerância curta em que a perdedora recebe os mesmos tokens da vencedora. | **A.** Aplica a regra da seção 7.1 ao pé da letra e é a mais simples de provar em teste. C exige guardar tokens recém-emitidos, o que contraria "só o hash é salvo". | 29/11/2026, usuário: A |
| 4 | **Tentativas durante o bloqueio e contagem ao fim dele.** | A) Durante o bloqueio, as tentativas não são verificadas, não contam e não prolongam o bloqueio; ao aplicar o bloqueio, a contagem volta a 0 (depois dos 15 minutos, há de novo 5 tentativas); B) tentativas durante o bloqueio prolongam o prazo; C) a contagem continua em 5 ao fim do bloqueio (um novo erro bloqueia de novo). | **A.** Evita que um atacante mantenha a conta bloqueada indefinidamente com poucas requisições e não verifica senha durante o bloqueio. | 29/11/2026, usuário: "Passou de 4 tentativas, informe um alerta de que a conta será bloqueada caso errar novamente, deixando claro para o usuário, e para o usuário entrar em contato com o administrador antes de bloquear a conta." Depois, na Dúvida 13, o usuário desconsiderou esta resposta: não há aviso. A pergunta original foi respondida na Dúvida 14 |
| 5 | **Efeito do bloqueio nas sessões abertas.** A seção 7.2 diz que o bloqueio "bloqueia a conta", sem dizer se as sessões abertas continuam. | A) O bloqueio só impede login e troca de senha; sessões abertas continuam; B) qualquer bloqueio revoga todas as sessões; C) só o bloqueio provocado por erros na troca de senha (feitos com sessão válida) revoga todas as sessões; o provocado por erros de login não. | **C.** Quem tem um token roubado e tenta adivinhar a senha atual perde o acesso; já um atacante externo que erra o login de propósito não derruba as sessões do dono da conta. B permitiria derrubar qualquer usuário conhecendo só a funcional. | 29/11/2026, usuário: B. Risco aceito e registrado: quem conhece uma funcional pode, com 5 logins errados, derrubar as sessões do dono da conta |
| 6 | **Resposta para senha atual errada na troca.** O prompt não define o código. | A) 400 com erro no campo da senha atual; B) 401 (o cliente pode entender como token inválido e tentar refresh); C) 403. | **A.** O cliente está autenticado; o erro é de dado enviado. | 29/11/2026, usuário: A |
| 7 | **Refresh durante a troca obrigatória.** A seção 7.2 diz que o usuário "só pode trocar a senha ou sair". O `POST /auth/refresh` é permitido? | A) Permitido: só renova os tokens, e os novos continuam sujeitos ao 403 das demais rotas; B) proibido (403): ao expirar o access token, o usuário faz login de novo. | **A.** Não concede acesso a nada além de trocar a senha ou sair e evita login repetido; o prazo de 4 horas continua valendo. | 29/11/2026, usuário: B, "coloque ele para fazer o login de novo": o refresh recebe 403 com orientação para fazer login de novo (R002-19 CA-04) |
| 8 | **Primeiro ADMIN sem senha inicial válida.** Se não houver `ADMIN` e a variável da senha inicial estiver ausente, vazia ou fora das regras (12 a 64 caracteres, até 72 bytes)? | A) A aplicação não sobe, com mensagem clara no log (sem o valor); B) sobe sem criar o `ADMIN` e registra um aviso; C) sobe e gera uma senha aleatória. | **A.** Mesmo princípio do segredo do JWT (seção 7.1); B deixa a API sem nenhuma conta capaz de logar; C exigiria mostrar a senha, o que o log não pode fazer. Com `ADMIN` já existente, a variável não é exigida. | 29/11/2026, usuário: A, "mas deixe claro no erro": a mensagem diz qual variável falta ou qual regra foi violada, sem o valor (R002-21 CA-06) |
| 9 | **Exclusão revogando sessões já nesta spec.** A seção 7.1 diz que a exclusão revoga todas as sessões da conta. O `DELETE /employees/{id}` já existe (spec 001), mas a delegação desta spec não o citou. | A) Incluir na 002 (R002-17): o `DELETE` revoga as sessões na mesma operação; B) deixar para a 003, contando só com a checagem de conta ativa (R002-14). | **A.** Sem revogação, uma reativação na 003 poderia reviver sessões antigas ainda dentro das 4 horas; a 002 já cria as sessões. | 29/11/2026, usuário: A |
| 10 | **Porta da aplicação no Compose.** O R001-15 CA-04 diz que, "na Fase 3, com autenticação", a porta volta a todas as interfaces. Ao fim da 002 há autenticação, mas não autorização. | A) Voltar a todas as interfaces só ao fim da 003 (com autorização completa); B) voltar já ao fim da 002. | **A.** Ao fim da 002 qualquer conta autenticada pode cadastrar e excluir; manter `127.0.0.1` até a 003 não custa nada. | 29/11/2026, usuário: A |
| 11 | **Contrato das rotas `/auth`.** O prompt não define códigos de sucesso nem o tratamento de corpo malformado no login. | A) Login e refresh: 200 com os tokens; logout e troca de senha: 204 sem corpo (após a troca, o cliente faz login de novo, porque todas as sessões foram revogadas); corpo malformado, vazio ou com propriedade desconhecida no login: 400; credencial bem formada que falha (inclusive funcional com formato inválido): 401 uniforme. Nomes dos campos definidos no design. B) Igual a A, mas a troca de senha devolve novos tokens (abre sessão nova). C) Todo problema no login, inclusive corpo malformado, vira o 401 uniforme. | **A.** B contradiz "troca revoga todas as sessões" sem ganho real; em A, o 400 por corpo malformado não revela nada sobre a conta. | 29/11/2026, usuário: A |
| 12 | **Migration e acesso inicial das contas, depois da Dúvida 1.** Os funcionários atuais podem ser descartados, mas a `V2` roda também em bancos que ainda os têm (volume local do Compose, clones antigos), e a resposta à Dúvida 1 não disse como ficam as contas criadas por `POST /employees` até a spec 003. | A) A `V2` cria uma conta sem senha utilizável para cada funcionário que ainda existir (não exclui nada), e o `POST` cria a conta no mesmo formato até a 003. O banco local pode ser recriado à parte, com aprovação. B) A `V2` exclui os funcionários existentes antes de criar as tabelas, e o `POST` cria a conta sem senha utilizável até a 003. C) A `V2` falha se houver funcionários, obrigando a recriar o banco; o `POST` segue como em A. | **A.** A migration não apaga dados (ação irreversível dentro de uma migration que roda em qualquer ambiente), não falha em clones antigos e permite a chave estrangeira e a unicidade da funcional. O descarte dos dados de teste vira uma ação separada (recriar o volume ou usar um nome de projeto novo no Compose), com aprovação própria. | 29/11/2026, usuário: "Não vai rodar nenhuma migration; as únicas 2 contas que existem no banco são sandbox; não se preocupe em migrar para o sistema de login com o Spring Security." Aplicado como: nenhuma migração de dados (as tabelas novas continuam vindo de migration de schema, porque o Flyway é a única fonte do schema, seção 3); os registros de sandbox não ganham conta |
| 13 | **Aviso antes do bloqueio no login, em conflito com a seção 6.3.** A resposta à Dúvida 4 pede avisar, depois de 4 erros, que o próximo bloqueia a conta. No login, esse aviso só aparece para contas que existem, e a seção 6.3 exige "sempre o mesmo 401, sem indicar se a conta não existe, está inativa ou bloqueada". Quem testar funcionais aleatórias descobriria quais existem. | A) Aviso fixo em **todo** 401 de login, igual para todos os casos: "Após 5 tentativas erradas, a conta é bloqueada por 15 minutos. Se não lembra a senha, procure o administrador." Na troca de senha (usuário autenticado), aviso específico na 4ª falha (R002-20 CA-09). B) Aviso específico no login depois da 4ª falha (exige mudar a seção 6.3 do prompt mestre e aceitar a enumeração de contas). C) Aviso só na troca de senha. | **A.** Cumpre o pedido (o usuário sabe da regra e de que deve procurar o administrador antes do bloqueio) sem revelar a existência de contas. O aviso específico fica onde o usuário já está autenticado. | 29/11/2026, usuário: "Você está correto, desconsidere minha resposta anterior, mantenha sem aviso." Sem aviso de bloqueio iminente no login nem na troca (R002-20 CA-10) |
| 14 | **Tentativas durante o bloqueio e contagem ao fim dele** (pergunta original da Dúvida 4, não respondida). | A) Durante o bloqueio, as tentativas não são verificadas, não contam e não prolongam o bloqueio; ao bloquear, a contagem volta a 0. B) Tentativas durante o bloqueio prolongam o prazo. C) A contagem continua em 5 ao fim do bloqueio (um novo erro bloqueia de novo). | **A.** Com a Dúvida 5 = B (bloqueio revoga sessões), B e C facilitariam derrubar uma conta de forma contínua. | 29/11/2026, usuário: "mesma coisa que a 13", entendido como aceite da recomendação (A) |
