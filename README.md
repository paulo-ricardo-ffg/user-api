# user-api: gestão de colaboradores

API REST interna de um banco **fictício** para cadastrar, listar e desativar colaboradores (funcionários). Solução de desafio técnico, feita com DDD, arquitetura hexagonal e desenvolvimento guiado por especificação (SDD).

- **Versão atual:** Fase 2 (spec `docs/sdd/specs/001-cadastro-funcionarios/`).
- **Atualizado em:** 29/11/2026.
- Todos os nomes, e-mails e senhas deste documento são **fictícios**.

> [!WARNING]
> **Esta versão NÃO tem autenticação nem autorização.** Qualquer cliente que alcance a API pode listar (inclusive inativos, com `status=INACTIVE`), cadastrar e desativar funcionários. Autenticação, contas e permissões entram na **Fase 3**.
>
> Por isso, nesta fase, o `docker-compose.yml` publica as portas da aplicação e do banco **somente em `127.0.0.1`** (não ficam acessíveis pela rede). Não altere isso para expor a API sem autenticação.

## Sumário
1. [Tecnologias](#tecnologias)
2. [Pré-requisitos (Windows)](#pré-requisitos-windows)
3. [Executar com Docker Compose (clone limpo)](#executar-com-docker-compose-clone-limpo)
4. [Executar localmente (banco no Docker)](#executar-localmente-banco-no-docker)
5. [Variáveis de ambiente](#variáveis-de-ambiente)
6. [Testes e cobertura](#testes-e-cobertura)
7. [Teste de fumaça](#teste-de-fumaça)
8. [Swagger UI e OpenAPI](#swagger-ui-e-openapi)
9. [Exemplos de chamada](#exemplos-de-chamada)
10. [Diferenças em relação ao enunciado](#diferenças-em-relação-ao-enunciado)
11. [Arquitetura](#arquitetura)
12. [Decisões registradas](#decisões-registradas)
13. [Limitações conhecidas](#limitações-conhecidas)
14. [Uso de IA](#uso-de-ia)

## Tecnologias
| Item | Versão | Onde está definido |
|---|---|---|
| Java | 21 | `pom.xml` (`java.version`), `Dockerfile` (`eclipse-temurin:21-*`) |
| Spring Boot | 3.5.16 | `pom.xml` (parent); ver [ADR 0001](docs/adr/0001-spring-boot-3-5-16.md) |
| PostgreSQL | 17 (`postgres:17-alpine`) | `docker-compose.yml` |
| Flyway | versão gerenciada pelo Boot | `pom.xml` |
| springdoc-openapi (Swagger UI) | 2.8.17 | `pom.xml` |
| ArchUnit | 1.5.1 | `pom.xml` |
| JaCoCo | 0.8.16 | `pom.xml` |
| Testcontainers | versão gerenciada pelo Boot | `pom.xml` |
| Maven | via Maven Wrapper (`mvnw.cmd`) | `.mvn/` |

## Pré-requisitos (Windows)
- **JDK 21** no `PATH` (ou `JAVA_HOME` apontando para a pasta do JDK, não para a `bin`). Necessário para compilar e testar fora do Docker.
- **Docker Desktop** em execução. Necessário para o Docker Compose, para o banco da execução local, para o `.\mvnw.cmd verify` (Testcontainers) e para o teste de fumaça.
- **Git**.
- Não é preciso instalar o Maven: o projeto usa o Maven Wrapper (`.\mvnw.cmd`).
- Os comandos abaixo foram escritos para o **Windows PowerShell 5.1**. Use `curl.exe` (e não `curl`, que no PowerShell 5.1 é um apelido de `Invoke-WebRequest`).

## Executar com Docker Compose (clone limpo)
Sobe o PostgreSQL e a aplicação. O build da imagem é feito em dois estágios (JDK para compilar, JRE para executar) e a aplicação roda com um usuário sem root (`app`).

```powershell
git clone <url-do-repositorio> user-api   # URL a confirmar na publicação
cd user-api

# 1. Crie o .env a partir do modelo (o .env é ignorado pelo Git)
Copy-Item .env.example .env

# 2. Abra o .env e troque os marcadores <defina-um-usuario> e <defina-uma-senha>
#    por valores fictícios seus (por exemplo, usuário userapi_local).
notepad .env

# 3. Suba tudo
docker compose up --build
```

- O Compose para com erro se `POSTGRES_USER` ou `POSTGRES_PASSWORD` não estiverem definidos (`${VAR:?...}` no `docker-compose.yml`).
- A aplicação só sobe depois que o banco passa no healthcheck (`pg_isready`).
- Na primeira subida, o Flyway cria as tabelas e os 4 departamentos (`src/main/resources/db/migration/V1__create_departments_and_employees.sql`); o Hibernate apenas valida o schema (`ddl-auto: validate`).
- Endereço da API: `http://localhost:8080` (ou a porta definida em `APP_PORT`).
- Para parar: `Ctrl+C` e depois `docker compose down`. O comando `docker compose down` **sem** `-v` preserva o volume `db-data` com os dados. Usar `-v` apaga o volume e todos os dados.

## Executar localmente (banco no Docker)
Útil para desenvolver: só o PostgreSQL roda no Docker e a aplicação roda no seu JDK.

```powershell
# 1. Suba apenas o banco (precisa do .env preenchido, como na seção anterior)
docker compose up -d db

# 2. Na mesma sessão do PowerShell, informe as credenciais do banco para a aplicação.
#    Use os MESMOS valores fictícios que você colocou em POSTGRES_USER e POSTGRES_PASSWORD no .env.
$env:DB_USERNAME = 'userapi_local'
$env:DB_PASSWORD = 'local-fake-pass-123'

# Opcional: só se você mudou DB_HOST_PORT ou POSTGRES_DB no .env
# $env:DB_URL = 'jdbc:postgresql://localhost:5432/user_api'

# 3. Rode a aplicação
.\mvnw.cmd spring-boot:run
```

Alternativa, gerando o JAR:

```powershell
.\mvnw.cmd package
java -jar target\user-api-0.0.1-SNAPSHOT.jar
```

- O `package` roda os testes unitários, web e ArchUnit (sem Docker). Os testes de integração (`*IT`) só rodam no `verify`.
- Sem `DB_URL`, a aplicação usa `jdbc:postgresql://localhost:5432/user_api` (padrão do `application.yaml`), que corresponde ao banco do Compose com os valores padrão do `.env.example`.

## Variáveis de ambiente
Nenhuma senha tem valor padrão no código. O `.env.example` contém apenas marcadores.

**Lidas pelo Docker Compose** (arquivo `.env` ou variáveis da sessão):

| Variável | Obrigatória | Padrão | Uso |
|---|---|---|---|
| `POSTGRES_USER` | sim | — | Usuário do banco; repassado à aplicação como `DB_USERNAME` |
| `POSTGRES_PASSWORD` | sim | — | Senha do banco; repassada à aplicação como `DB_PASSWORD` |
| `POSTGRES_DB` | não | `user_api` | Nome do banco; usado para montar o `DB_URL` da aplicação |
| `APP_EMPLOYEE_EMAIL_DOMAIN` | não | `itau-unibanco.com.br` | Domínio de e-mail aceito no cadastro |
| `APP_PORT` | não | `8080` | Porta da aplicação no host (sempre em `127.0.0.1` nesta fase) |
| `DB_HOST_PORT` | não | `5432` | Porta do banco no host (sempre em `127.0.0.1`) |

**Lidas pela aplicação** (`src/main/resources/application.yaml`). No Compose elas já são preenchidas a partir das variáveis acima; defina-as você mesmo apenas na execução local:

| Variável | Obrigatória | Padrão | Propriedade |
|---|---|---|---|
| `DB_URL` | não | `jdbc:postgresql://localhost:5432/user_api` | `spring.datasource.url` |
| `DB_USERNAME` | sim | — | `spring.datasource.username` |
| `DB_PASSWORD` | sim | — | `spring.datasource.password` |
| `APP_EMPLOYEE_EMAIL_DOMAIN` | não | `itau-unibanco.com.br` | `app.employee.email-domain` |

## Testes e cobertura
```powershell
# Testes unitários (domínio, casos de uso, adaptadores), testes web (MockMvc) e ArchUnit.
# Não precisa de banco nem de Docker.
.\mvnw.cmd test

# Tudo acima + testes de integração (*IT) com PostgreSQL real via Testcontainers + relatório JaCoCo.
# EXIGE o Docker Desktop em execução. Sem Docker, os *IT falham (não são pulados).
.\mvnw.cmd verify
```

- Os testes unitários não sobem o Spring.
- O ArchUnit (`src/test/java/com/user/userapi/ArchitectureTest.java`) verifica as regras de camadas no build.
- Os testes de integração usam a mesma linha do PostgreSQL do Compose (17).
- **Relatório de cobertura:** depois do `.\mvnw.cmd verify`, abra `target\site\jacoco\index.html`:

  ```powershell
  Start-Process .\target\site\jacoco\index.html
  ```

  Nesta fase a cobertura é medida e informada, mas **não bloqueia** o build. A meta mínima (verificação do JaCoCo) entra na Fase 4.

## Teste de fumaça
O script `scripts/smoke-test.ps1` sobe a aplicação completa com o Docker Compose, executa chamadas reais (cadastro, 45 registros, paginação, filtros, ordenação, exclusão lógica, e-mail duplicado e cadastros simultâneos, OpenAPI, 404 e 405), confere o banco com `psql`, verifica que o container não roda como root, que as portas estão só em `127.0.0.1` e que os logs não contêm e-mails nem a senha.

Requisitos e comportamento:
- Exige o **Docker Desktop** em execução.
- Exige `POSTGRES_USER` e `POSTGRES_PASSWORD` **no ambiente da sessão** (o script não lê nem cria o `.env`). Sem elas, termina com código 2.
- Exige um ambiente do zero: se o volume `<projeto>_db-data` já existir, o script para sem alterar nada. Use outro `-ProjectName` a cada execução.
- No fim, executa `docker compose -p <projeto> down` **sem** `-v` (o volume é preservado), a menos que você passe `-KeepRunning`.
- Código de saída: `0` sem falhas, `1` com falhas.

Exemplo (valores fictícios; portas alternativas para não conflitar com um Compose já em execução):

```powershell
$env:POSTGRES_USER = 'smoke_user'
$env:POSTGRES_PASSWORD = 'smoke-fake-pass-123'
$env:APP_PORT = '18080'
$env:DB_HOST_PORT = '15432'
.\scripts\smoke-test.ps1 -ProjectName userapi-smoke-exemplo
```

Parâmetros: `-ProjectName` (padrão `userapi-smoke`), `-StartupTimeoutSeconds` (padrão 180) e `-KeepRunning`.

Se a política de execução do PowerShell bloquear o script, rode-o só nesta execução com `powershell -ExecutionPolicy Bypass -File .\scripts\smoke-test.ps1 -ProjectName userapi-smoke-exemplo` (não altera a configuração do sistema).

## Swagger UI e OpenAPI
Com a aplicação no ar (porta padrão 8080):
- **Swagger UI:** <http://localhost:8080/swagger-ui.html>
- **OpenAPI (JSON):** <http://localhost:8080/v3/api-docs>

A descrição da API no Swagger também avisa que esta versão não tem segurança.

## Exemplos de chamada
Exemplos para o PowerShell 5.1, com a aplicação em `http://localhost:8080` e o domínio de e-mail padrão.

**Coleção do Insomnia:** `docs/api/user-api.insomnia.json` (formato Insomnia JSON v4, aceito na importação pelas versões atuais) traz todas as requisições desta fase, organizadas em pastas, com os casos de sucesso e de erro. Depois de importar, ajuste no ambiente `base_url` (padrão `http://localhost:8080`; há um subambiente para a porta 18080) e `employee_id` (copie o `id` devolvido pelo cadastro). O cadastro usa um e-mail fixo: na segunda execução a resposta é 409, que é o comportamento esperado.

### Regras de entrada
| Campo | Regra |
|---|---|
| `name` | Obrigatório, 2 a 100 caracteres, espaços nas pontas removidos, sem caracteres de controle |
| `email` | Obrigatório, normalizado (sem espaços nas pontas, minúsculas), domínio **exatamente** igual ao configurado; subdomínios e domínios parecidos são recusados; único entre todos os funcionários, inclusive inativos |
| `department` | Obrigatório, exatamente um destes: `Arquitetura`, `E-commerce`, `Tecnologia`, `Recursos Humanos` |
| `role` | Obrigatório: `TEAM_MEMBER`, `COORD` ou `MANAGER` |
| Outros campos | Recusados com 400 (inclusive `id` e `status`). A funcional (`id`, 9 dígitos) é gerada pelo sistema |

### POST /employees (cadastrar)
```powershell
$body = @{
  name       = 'Ana Souza'
  email      = 'ana.souza@itau-unibanco.com.br'
  department = 'Tecnologia'
  role       = 'TEAM_MEMBER'
} | ConvertTo-Json

# Bytes em UTF-8: evita problemas de acentuação no PowerShell 5.1
$resp = Invoke-WebRequest -UseBasicParsing -Method Post -Uri 'http://localhost:8080/employees' `
  -ContentType 'application/json; charset=utf-8' `
  -Body ([System.Text.Encoding]::UTF8.GetBytes($body))

$resp.StatusCode            # esperado: 201
$resp.Headers['Location']   # exemplo: /employees/123456789
$employee = $resp.Content | ConvertFrom-Json
$employee
```

Resposta esperada (o `id` varia):

```json
{ "id": "123456789", "name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia", "role": "TEAM_MEMBER", "status": "ACTIVE" }
```

Se preferir só o corpo, use `Invoke-RestMethod` com os mesmos parâmetros (sem `-UseBasicParsing`).

### GET /employees (listar, com filtros e paginação)
Parâmetros (todos opcionais):

| Parâmetro | Comportamento |
|---|---|
| `name` | Nome **contém** o texto, sem diferenciar maiúsculas e minúsculas (até 100 caracteres) |
| `email` | E-mail **contém** o texto, sem diferenciar maiúsculas e minúsculas (até 254 caracteres) |
| `department` | Igual a um dos 4 departamentos |
| `role` | `TEAM_MEMBER`, `COORD` ou `MANAGER` |
| `status` | `ACTIVE` (padrão) ou `INACTIVE` |
| `page` | Página, começando em **0** (padrão 0) |
| `size` | Itens por página, de 1 a 100 (padrão 20) |

Filtros combinados se somam (E). A ordem é sempre por nome e, no empate, pela funcional. O corpo é um **array** simples (pode ser `[]`).

Cabeçalhos da resposta:
- `X-Total-Count`: total de registros que atendem aos filtros.
- `X-Page` e `X-Page-Size`: página e tamanho pedidos.
- `Link`: links relativos `first`, `prev`, `next` e `last` (RFC 8288), preservando os filtros.

```powershell
# Corpo como objetos do PowerShell
Invoke-RestMethod -Uri 'http://localhost:8080/employees?name=sou&role=TEAM_MEMBER'

# Corpo e cabeçalhos de paginação
$r = Invoke-WebRequest -UseBasicParsing -Uri 'http://localhost:8080/employees?department=Tecnologia&page=0&size=2'
$r.Headers['X-Total-Count']
$r.Headers['X-Page']
$r.Headers['X-Page-Size']
$r.Headers['Link']
$r.Content | ConvertFrom-Json

# Consulta com curl.exe (-i mostra os cabeçalhos). Espaço no valor vira %20.
curl.exe -i "http://localhost:8080/employees?department=Recursos%20Humanos&page=0&size=2"

# Inativos
curl.exe -i "http://localhost:8080/employees?status=INACTIVE"
```

Exemplo de cabeçalho `Link` para 45 registros, `page=1&size=20`:

```
</employees?page=0&size=20>; rel="first", </employees?page=0&size=20>; rel="prev", </employees?page=2&size=20>; rel="next", </employees?page=2&size=20>; rel="last"
```

### DELETE /employees/{id} (exclusão lógica)
A situação passa a `INACTIVE`; o registro **não** é apagado do banco e a funcional nunca é reutilizada.

```powershell
# Usa o id do cadastro acima
Invoke-RestMethod -Method Delete -Uri "http://localhost:8080/employees/$($employee.id)"

# Com curl.exe (esperado: 204 sem corpo); troque pelo id real
curl.exe -i -X DELETE "http://localhost:8080/employees/123456789"
```

Respostas: `204` desativado; `404` funcional inexistente, já inativa ou com formato inválido; `409` alteração simultânea do mesmo registro.

### Erros
Todos os erros seguem Problem Details (`Content-Type: application/problem+json`), com `status`, `title` e `detail`, sem stack trace nem detalhes internos. Erros de validação trazem a propriedade `errors`, com a lista de campos e mensagens.

| Status | Quando |
|---|---|
| 400 | Validação, JSON malformado, campo não permitido, parâmetro inválido |
| 404 | Funcionário inexistente ou inativo no DELETE; rota inexistente |
| 405 | Método não aceito pela rota (por exemplo, `GET /employees/{id}`), com cabeçalho `Allow` |
| 409 | E-mail já cadastrado; alteração simultânea |
| 500 | Erro interno, com mensagem genérica |

```powershell
# 400: size acima de 100
curl.exe -i "http://localhost:8080/employees?size=101"

# 405: GET por id ainda não existe nesta fase (Allow: DELETE)
curl.exe -i "http://localhost:8080/employees/123456789"
```

No PowerShell 5.1, `Invoke-RestMethod` e `Invoke-WebRequest` lançam exceção em respostas 4xx e 5xx; para ver o corpo do erro, prefira `curl.exe -i`.

## Diferenças em relação ao enunciado
- **Campos extras na resposta:** o exemplo do enunciado traz `name`, `email` e `department`. A resposta desta API continua sendo um **array**, mas cada item também tem `id` (funcional de 9 dígitos), `role` e `status`.
- **Domínio do e-mail:** o exemplo do enunciado usa outro domínio. Aqui o domínio é **configurável** (`APP_EMPLOYEE_EMAIL_DOMAIN`, padrão `itau-unibanco.com.br`) e a comparação é exata.
- **Paginação:** a listagem é paginada (`page` a partir de 0, `size` de 1 a 100, padrão 20). Para manter o corpo como array, os metadados vão nos cabeçalhos `X-Total-Count`, `X-Page`, `X-Page-Size` e `Link`.
- **Exclusão lógica:** o `DELETE` não apaga o registro; ele passa a `INACTIVE`. A listagem mostra só ativos, a menos que se peça `status=INACTIVE`.
- **`Location` do POST:** aponta para `/employees/{id}`. O `GET /employees/{id}` só existe a partir da Fase 3; até lá, essa rota aceita apenas `DELETE` e um `GET` nela responde **405 Método não permitido**, com `Allow: DELETE`.
- **Autenticação:** nesta versão, como no exemplo do enunciado, as chamadas não usam autenticação. A partir da Fase 3 a API passará a exigir autenticação, e os exemplos deste README serão atualizados.

## Arquitetura
Arquitetura hexagonal (portas e adaptadores) com DDD, em um único módulo Maven. Pacote base: `com.user.userapi`.

| Pacote | Responsabilidade |
|---|---|
| `domain.employee` | Java puro: agregado `Employee` (com métodos de intenção, como `deactivate`, sem setters genéricos), objetos de valor (`EmployeeId`, `Email`, `Department`), enums `Role` e `EmployeeStatus`, exceções de domínio |
| `application.employee` | Casos de uso (`port.in`), portas de saída (`port.out`: repositórios e gerador de funcional) e serviços (`service`). Depende só de `domain`, sem anotações do Spring |
| `adapter.in.web` | `EmployeeController`, DTOs, validadores (`@CorporateEmail`, `@KnownDepartment`), cabeçalhos de paginação e `ApiExceptionHandler` (Problem Details) |
| `adapter.out.persistence` | Entidades JPA, repositórios Spring Data, mapeador e adaptadores que implementam as portas de saída |
| `infrastructure` | Configuração: criação dos beans dos casos de uso, `Clock`, gerador de funcional (`SecureRandom`), propriedades e OpenAPI |

As regras de dependência (por exemplo, `domain` sem Spring, JPA, Servlet, Jackson e Bean Validation; `application` só com `domain`) são verificadas pelo ArchUnit no build.

Fluxo de um `POST /employees`:

```
HTTP -> EmployeeController (adapter.in.web)
          | Bean Validation no DTO: todos os erros de campo num único 400
          v
        RegisterEmployeeUseCase (porta de entrada) -> RegisterEmployeeService (application)
          | verifica departamento e e-mail duplicado; gera a funcional (até 10 tentativas)
          | Employee.register(...) aplica as invariantes (domain)
          v
        EmployeeRepository (porta de saída) -> EmployeePersistenceAdapter (adapter.out.persistence)
          | JPA -> PostgreSQL (restrições únicas e versão para concorrência otimista)
          v
        201 + Location + corpo JSON
Erros em qualquer ponto -> ApiExceptionHandler -> application/problem+json
```

## Decisões registradas
- **Spring Boot 3.5.16** ([ADR 0001](docs/adr/0001-spring-boot-3-5-16.md)): o desafio exige Spring Boot 3.x, e a 3.5.16 é a versão mais recente dessa linha. Risco: o suporte open source da linha 3.5 terminou em 30/06/2026, então novas falhas de segurança podem ficar sem correção open source. O ADR descreve o caminho de migração para a 4.x, que fica concentrado nos adaptadores e na infraestrutura.
- **PostgreSQL 17:** o Flyway incluído no Spring Boot 3.5.16 suporta o PostgreSQL até a versão 17; por isso o Compose e os testes de integração usam `postgres:17-alpine`.
- Specs, design e tarefas: `docs/sdd/specs/001-cadastro-funcionarios/`. Princípios do projeto: `docs/sdd/constitution.md`.

## Limitações conhecidas
- **Sem autenticação nem autorização** nesta versão (Fase 3). Qualquer cliente pode cadastrar, desativar e listar inativos. Por isso as portas ficam só em `127.0.0.1`.
- **Sem `GET /employees/{id}`, `PATCH` nem reativação** (Fase 3). O `Location` do POST aponta para uma rota que, por enquanto, responde 405 ao `GET`.
- **Spring Boot 3.5 sem suporte open source** desde 30/06/2026 (ver ADR 0001). Para uso real, a recomendação é migrar para a 4.x ou contratar suporte estendido.
- **Sem CI** (GitHub Actions entra na Fase 4) e **sem meta de cobertura** no build (o JaCoCo só gera o relatório nesta fase).
- **Sem Actuator nem healthcheck da aplicação** no Compose (o Actuator entra na Fase 5, protegido). O Compose só espera o healthcheck do banco.
- **Usuário do banco:** a aplicação se conecta com o usuário criado pela imagem do PostgreSQL (`POSTGRES_USER`), que é superusuário. Um usuário dedicado, sem superusuário, fica para a Fase 4.
- **Tamanho do corpo da requisição:** não há limite próprio configurado além dos padrões do servidor embutido (Fase 4).
- **Chave JSON duplicada:** um corpo com a mesma chave repetida não é recusado explicitamente (Fase 4).
- **Checksum do Maven Wrapper:** o download do Maven pelo wrapper não é verificado por checksum (Fase 4).
- **Ordem das validações:** no caso de uso, nome e cargo são validados depois das consultas de departamento e e-mail ao banco (na entrada HTTP, o Bean Validation já recusa esses casos antes).
- **Log de colisões de unicidade:** em cadastros simultâneos com o mesmo e-mail, o Hibernate registra uma linha `ERROR` com o nome da restrição (`uk_employees_email`). Ela foi mantida para dar visibilidade a erros SQL reais e não contém o e-mail (o driver está com `logServerErrorDetail=false`).
- **Volumes locais antigos:** um nome com caractere de controle gravado por uma versão anterior às correções de 29/11/2026 deixa de ser lido. Se isso acontecer num ambiente local, recrie o volume do banco (`docker compose down -v` apaga todos os dados).
- **Respostas 406 e 415:** ainda usam o texto padrão do Spring, em inglês (padronização na Fase 4).
- **Buscas "contém"** (`name`, `email`) não usam índice; aceitável para o volume esperado.
- **Imagem Docker:** os testes não rodam no build da imagem (`-DskipTests`); eles rodam no `.\mvnw.cmd verify`.

## Uso de IA
Este projeto foi desenvolvido com apoio de IA generativa (Claude Code), com aprovação humana explícita para specs, planos, commits e ações sensíveis. Os commits feitos com auxílio da IA indicam isso na mensagem. O registro detalhado do que a IA fez, do que foi aceito, mudado ou rejeitado e das limitações encontradas está em [`AI_USAGE.md`](AI_USAGE.md).
