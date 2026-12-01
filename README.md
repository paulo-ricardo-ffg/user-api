# user-api: gestão de colaboradores

API REST interna de um banco **fictício** para cadastrar, consultar, alterar, desativar e reativar colaboradores (funcionários), com autenticação e permissões por cargo e departamento. Solução de desafio técnico, feita com DDD, arquitetura hexagonal e desenvolvimento guiado por especificação (SDD).

- **Versão atual:** Fases 3 e 4 em andamento: specs `docs/sdd/specs/001-cadastro-funcionarios/` (cadastro), `docs/sdd/specs/002-contas-autenticacao/` (contas e autenticação), `docs/sdd/specs/003-autorizacao-operacoes/` (autorização e operações), `docs/sdd/specs/004-auditoria-demo/` (auditoria e perfil `demo`), `docs/sdd/specs/005-qualidade-ci/` (qualidade e integração contínua) e `docs/sdd/specs/006-spring-boot-admin/` (Actuator protegido e Spring Boot Admin).
- **Atualizado em:** 01/12/2026.
- Todos os nomes, e-mails e senhas deste documento são **fictícios**.

> [!WARNING]
> **A API exige autenticação** (login com funcional e senha, `Authorization: Bearer <access token>`) **e aplica as permissões por cargo e departamento** (ver [Permissões por cargo](#permissões-por-cargo)).
>
> O `docker-compose.yml` publica a porta da aplicação **em todas as interfaces** do computador (acessível pela rede local); a porta do banco continua **só em `127.0.0.1`**. A aplicação fala HTTP puro: tokens e senhas temporárias trafegam no corpo das respostas, então, fora do ambiente local, use-a apenas atrás de um proxy com TLS (HTTPS).

## Sumário
1. [Tecnologias](#tecnologias)
2. [Pré-requisitos (Windows)](#pré-requisitos-windows)
3. [Chave do JWT (desenvolvimento)](#chave-do-jwt-desenvolvimento)
4. [Executar com Docker Compose (clone limpo)](#executar-com-docker-compose-clone-limpo)
5. [Executar localmente (banco no Docker)](#executar-localmente-banco-no-docker)
6. [Variáveis de ambiente](#variáveis-de-ambiente)
7. [Autenticação](#autenticação)
8. [Permissões por cargo](#permissões-por-cargo)
9. [Senha temporária e primeiro acesso](#senha-temporária-e-primeiro-acesso)
10. [Auditoria](#auditoria)
11. [Perfil demo (somente demonstração)](#perfil-demo-somente-demonstração)
12. [Spring Boot Admin e Actuator](#spring-boot-admin-e-actuator)
13. [Testes e cobertura](#testes-e-cobertura)
14. [Integração contínua](#integração-contínua)
15. [Teste de fumaça](#teste-de-fumaça)
16. [Swagger UI e OpenAPI](#swagger-ui-e-openapi)
17. [Exemplos de chamada](#exemplos-de-chamada)
18. [Diferenças em relação ao enunciado](#diferenças-em-relação-ao-enunciado)
19. [Arquitetura](#arquitetura)
20. [Decisões registradas](#decisões-registradas)
21. [Limitações conhecidas](#limitações-conhecidas)
22. [Uso de IA](#uso-de-ia)

## Tecnologias
| Item | Versão | Onde está definido |
|---|---|---|
| Java | 21 | `pom.xml` (`java.version`), `Dockerfile` (`eclipse-temurin:21-*`) |
| Spring Boot | 3.5.16 | `pom.xml` (parent); ver [ADR 0001](docs/adr/0001-spring-boot-3-5-16.md) |
| Spring Security (resource server, JWT) | versão gerenciada pelo Boot | `pom.xml` |
| PostgreSQL | 17 (`postgres:17-alpine`) | `docker-compose.yml` |
| Flyway | versão gerenciada pelo Boot | `pom.xml` |
| springdoc-openapi (Swagger UI) | 2.8.17 | `pom.xml` |
| ArchUnit | 1.5.1 | `pom.xml` |
| JaCoCo | 0.8.16 | `pom.xml` |
| Testcontainers | versão gerenciada pelo Boot | `pom.xml` |
| Spring Boot Actuator | versão gerenciada pelo Boot | `pom.xml` |
| Spring Boot Admin (servidor) | 3.5.11 | `admin-server/pom.xml` |
| Spring Cloud (só `spring-cloud-commons`, registro estático da API no Admin) | 2025.0.3 | `admin-server/pom.xml` |
| Maven | via Maven Wrapper (`mvnw.cmd`) | `.mvn/` |

## Pré-requisitos (Windows)
- **JDK 21** no `PATH` (ou `JAVA_HOME` apontando para a pasta do JDK, não para a `bin`). Necessário para compilar e testar fora do Docker.
- **Docker Desktop** em execução. Necessário para o Docker Compose, para o banco da execução local, para o `.\mvnw.cmd verify` (Testcontainers) e para o teste de fumaça.
- **Git**.
- Não é preciso instalar o Maven: o projeto usa o Maven Wrapper (`.\mvnw.cmd`).
- Os comandos abaixo foram escritos para o **Windows PowerShell 5.1**. Use `curl.exe` (e não `curl`, que no PowerShell 5.1 é um apelido de `Invoke-WebRequest`).

## Chave do JWT (desenvolvimento)
A aplicação assina os access tokens com **RS256** e lê a **chave privada RSA** da variável `APP_SECURITY_JWT_PRIVATE_KEY`: formato **PKCS#8 em base64, numa única linha** (o formato PEM completo também é aceito, mas é frágil no `.env`). O mínimo é 2048 bits; use 3072. A chave pública é derivada da privada, não há segunda variável. Sem a chave, nem o Compose nem a aplicação sobem.

**Nenhuma chave vem no repositório.** Gere a sua, guarde-a **fora da pasta do projeto** e nunca a versione (o `.gitignore` ignora `.env`, `*.pem` e `*.der`, mas o mais seguro é não criar esses arquivos dentro do projeto).

**Opção A: OpenSSL.** O Git for Windows traz o `openssl.exe` (normalmente em `C:\Program Files\Git\usr\bin\`; o caminho depende da instalação):

```powershell
# Pasta fora do repositório
New-Item -ItemType Directory -Force "$env:USERPROFILE\userapi-keys" | Out-Null
& 'C:\Program Files\Git\usr\bin\openssl.exe' genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -outform DER -out "$env:USERPROFILE\userapi-keys\jwt-private.der"

# Valor da variável: PKCS#8 (DER) em base64, numa linha
$key = [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\userapi-keys\jwt-private.der"))
```

**Opção B: só PowerShell 5.1** (sem OpenSSL; a chave é gerada em memória e não grava arquivo):

```powershell
$p = New-Object System.Security.Cryptography.CngKeyCreationParameters
$p.ExportPolicy = [System.Security.Cryptography.CngExportPolicies]::AllowPlaintextExport
$p.Parameters.Add((New-Object System.Security.Cryptography.CngProperty('Length', [BitConverter]::GetBytes(3072), [System.Security.Cryptography.CngPropertyOptions]::None)))
# [NullString]::Value cria uma chave efêmera (com $null, o PowerShell passaria "" e a chave ficaria salva no perfil do Windows)
$k = [System.Security.Cryptography.CngKey]::Create([System.Security.Cryptography.CngAlgorithm]::Rsa, [NullString]::Value, $p)
$key = [Convert]::ToBase64String($k.Export([System.Security.Cryptography.CngKeyBlobFormat]::Pkcs8PrivateBlob))
$k.Dispose()
```

**Onde colocar:** no `.env` (Compose) ou numa variável da sessão (execução local). Para gravar `$key` no `.env` sem exibi-la na tela:

```powershell
# Executar na pasta do projeto, depois de criar o .env (ver a próxima seção)
$lines = Get-Content .env -Encoding UTF8 | ForEach-Object {
  if ($_ -like 'APP_SECURITY_JWT_PRIVATE_KEY=*') { "APP_SECURITY_JWT_PRIVATE_KEY=$key" } else { $_ }
}
[IO.File]::WriteAllLines((Join-Path (Get-Location) '.env'), $lines)   # UTF-8 sem BOM
Remove-Variable key
```

## Executar com Docker Compose (clone limpo)
Sobe o PostgreSQL, a aplicação e o painel do Spring Boot Admin (ver [Spring Boot Admin e Actuator](#spring-boot-admin-e-actuator)). O build das imagens é feito em dois estágios (JDK para compilar, JRE para executar) e os processos rodam com usuários sem root (`app` na API, `admin` no painel).

```powershell
git clone <url-do-repositorio> user-api   # URL a confirmar na publicação
cd user-api

# 1. Crie o .env a partir do modelo (o .env é ignorado pelo Git)
Copy-Item .env.example .env

# 2. Gere a chave do JWT e grave-a no .env (seção "Chave do JWT")

# 3. Abra o .env e troque os outros marcadores por valores fictícios seus:
#    POSTGRES_USER, POSTGRES_PASSWORD e APP_SECURITY_ADMIN_INITIAL_PASSWORD
#    (senha inicial do primeiro ADMIN: 12 a 64 caracteres, até 72 bytes em UTF-8),
#    ADMIN_SERVER_USERNAME e ADMIN_SERVER_PASSWORD (login do painel do Admin) e
#    APP_SECURITY_ACTUATOR_USERNAME e APP_SECURITY_ACTUATOR_PASSWORD (credencial técnica do Actuator).
#    As duas senhas novas: 12 caracteres a 72 bytes; os usuários não podem ter ':'.
notepad .env

# 4. Suba tudo
docker compose up --build
```

- O Compose para com erro se `POSTGRES_USER`, `POSTGRES_PASSWORD`, `APP_SECURITY_JWT_PRIVATE_KEY`, `APP_SECURITY_ACTUATOR_USERNAME`, `APP_SECURITY_ACTUATOR_PASSWORD`, `ADMIN_SERVER_USERNAME` ou `ADMIN_SERVER_PASSWORD` não estiverem definidos (`${VAR:?...}` no `docker-compose.yml`), inclusive no `docker compose down` e no `config`. Exemplo: `required variable ADMIN_SERVER_PASSWORD is missing a value: defina ADMIN_SERVER_PASSWORD no .env`.
- A aplicação só sobe depois que o banco passa no healthcheck (`pg_isready`).
- O build da imagem instala o `unzip` só no estágio de compilação: o Maven Wrapper confere o SHA-256 do `.zip` do Maven (`distributionSha256Sum`) e, sem `unzip`, baixaria o `.tar.gz`, cujo hash é outro. A imagem final não contém o `unzip`.
- Na primeira subida, o Flyway cria as tabelas (`V1` funcionários e departamentos, `V2` e `V3` contas e sessões, `V4` motivo de revogação por redefinição de senha, `V5` auditoria, em `src/main/resources/db/migration/`); o Hibernate apenas valida o schema (`ddl-auto: validate`).
- **Primeiro ADMIN:** se não houver conta `ADMIN` no banco, a aplicação cria uma, com funcional aleatória de 9 dígitos e a senha de `APP_SECURITY_ADMIN_INITIAL_PASSWORD`, com troca de senha obrigatória. A funcional aparece **só no log** (a senha nunca é registrada):

  ```powershell
  docker compose logs app | Select-String "Primeiro ADMIN criado"
  # ... Primeiro ADMIN criado. Funcional: 123456789. Faça login com a senha inicial e troque a senha.
  ```

  Se a variável estiver vazia ou fora das regras e não houver `ADMIN`, a aplicação **não sobe** e o log diz qual regra falhou (sem mostrar o valor). Depois que o `ADMIN` existe, a variável deixa de ser exigida e mudá-la não altera a senha dele.
- Endereço da API: `http://localhost:8080` (ou a porta definida em `APP_PORT`). A porta é publicada em todas as interfaces do computador; o banco e o painel do Admin (`http://127.0.0.1:8081`, ou `ADMIN_PORT`), só em `127.0.0.1`.
- Para parar: `Ctrl+C` e depois `docker compose down`. O comando `docker compose down` **sem** `-v` preserva o volume `db-data` com os dados. Usar `-v` apaga o volume e todos os dados (inclusive a conta `ADMIN`).

## Executar localmente (banco no Docker)
Útil para desenvolver: só o PostgreSQL roda no Docker e a aplicação roda no seu JDK.

```powershell
# 1. Suba apenas o banco (precisa do .env preenchido, como na seção anterior)
docker compose up -d db

# 2. Na mesma sessão do PowerShell, informe as variáveis da aplicação.
#    Use os MESMOS valores fictícios que você colocou em POSTGRES_USER e POSTGRES_PASSWORD no .env.
$env:DB_USERNAME = 'userapi_local'
$env:DB_PASSWORD = 'local-fake-pass-123'

#    Chave do JWT: gere $key como na seção "Chave do JWT" e copie para a variável da sessão
$env:APP_SECURITY_JWT_PRIVATE_KEY = $key

#    Senha inicial do primeiro ADMIN (só é exigida enquanto não houver ADMIN no banco); digitada sem eco
$env:APP_SECURITY_ADMIN_INITIAL_PASSWORD = (Get-Credential -UserName 'admin' -Message 'Senha inicial do ADMIN (12 a 64 caracteres)').GetNetworkCredential().Password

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
- As variáveis `$env:` valem só para a sessão atual do PowerShell; feche a sessão quando terminar.

## Variáveis de ambiente
Nenhuma senha nem chave tem valor padrão no código. O `.env.example` contém apenas marcadores.

**Lidas pelo Docker Compose** (arquivo `.env` ou variáveis da sessão):

| Variável | Obrigatória | Padrão | Uso |
|---|---|---|---|
| `POSTGRES_USER` | sim | — | Usuário do banco; repassado à aplicação como `DB_USERNAME` |
| `POSTGRES_PASSWORD` | sim | — | Senha do banco; repassada à aplicação como `DB_PASSWORD` |
| `POSTGRES_DB` | não | `user_api` | Nome do banco; usado para montar o `DB_URL` da aplicação |
| `APP_EMPLOYEE_EMAIL_DOMAIN` | não | `itau-unibanco.com.br` | Domínio de e-mail aceito no cadastro |
| `APP_SECURITY_JWT_PRIVATE_KEY` | sim | — | Chave privada RSA (≥ 2048 bits) em PKCS#8 base64 numa linha; repassada à aplicação |
| `APP_SECURITY_JWT_ISSUER` | não | `user-api` | Emissor (`iss`) dos tokens; repassado à aplicação |
| `APP_SECURITY_ADMIN_INITIAL_PASSWORD` | só sem `ADMIN` no banco | vazio | Senha inicial do primeiro `ADMIN`; repassada à aplicação |
| `APP_PORT` | não | `8080` | Porta da aplicação no host (todas as interfaces) |
| `DB_HOST_PORT` | não | `5432` | Porta do banco no host (sempre em `127.0.0.1`) |
| `APP_SECURITY_ACTUATOR_USERNAME` | sim | — | Usuário técnico do Actuator; repassado à aplicação **e** ao `admin` (o painel usa-o para consultar a API) |
| `APP_SECURITY_ACTUATOR_PASSWORD` | sim | — | Senha técnica do Actuator (12 caracteres a 72 bytes); repassada à aplicação e ao `admin` |
| `ADMIN_SERVER_USERNAME` | sim | — | Usuário do login do painel do Spring Boot Admin |
| `ADMIN_SERVER_PASSWORD` | sim | — | Senha do login do painel (12 caracteres a 72 bytes) |
| `ADMIN_PORT` | não | `8081` | Porta do painel no host (sempre em `127.0.0.1`) |

Marcadores do `.env.example` para as variáveis de autenticação e do Admin:

```
APP_SECURITY_JWT_PRIVATE_KEY=<cole-aqui-a-chave-privada-rsa-pkcs8-em-base64>
APP_SECURITY_JWT_ISSUER=user-api
APP_SECURITY_ADMIN_INITIAL_PASSWORD=<defina-uma-senha-de-12-a-64-caracteres>
ADMIN_PORT=8081
ADMIN_SERVER_USERNAME=<defina-um-usuario-do-painel>
ADMIN_SERVER_PASSWORD=<defina-uma-senha-de-no-minimo-12-caracteres>
APP_SECURITY_ACTUATOR_USERNAME=<defina-um-usuario-tecnico>
APP_SECURITY_ACTUATOR_PASSWORD=<defina-uma-senha-tecnica-de-no-minimo-12-caracteres>
```

**Lidas pela aplicação** (`src/main/resources/application.yaml`). No Compose elas já são preenchidas a partir das variáveis acima; defina-as você mesmo apenas na execução local:

| Variável | Obrigatória | Padrão | Propriedade |
|---|---|---|---|
| `DB_URL` | não | `jdbc:postgresql://localhost:5432/user_api` | `spring.datasource.url` |
| `DB_USERNAME` | sim | — | `spring.datasource.username` |
| `DB_PASSWORD` | sim | — | `spring.datasource.password` |
| `APP_EMPLOYEE_EMAIL_DOMAIN` | não | `itau-unibanco.com.br` | `app.employee.email-domain` |
| `APP_SECURITY_JWT_PRIVATE_KEY` | sim | — | `app.security.jwt.private-key` |
| `APP_SECURITY_JWT_ISSUER` | não | `user-api` | `app.security.jwt.issuer` |
| `APP_SECURITY_ADMIN_INITIAL_PASSWORD` | só sem `ADMIN` no banco | vazio | `app.security.admin.initial-password` |
| `APP_SECURITY_ACTUATOR_USERNAME` | não (as duas juntas ou nenhuma) | vazio | `app.security.actuator.username` |
| `APP_SECURITY_ACTUATOR_PASSWORD` | não (as duas juntas ou nenhuma) | vazio | `app.security.actuator.password` |

- **Credencial técnica do Actuator na execução local:** sem as duas variáveis, a aplicação sobe normalmente, `GET /actuator/health` continua público (só `status`) e todo o resto de `/actuator` responde 401. Com só uma delas, ou com a senha fora das regras (12 caracteres a 72 bytes; usuário sem `:`), a aplicação **não sobe** e a mensagem cita a variável, sem mostrar o valor. No Compose as duas são obrigatórias.

**Lidas pelo Spring Boot Admin** (`admin-server/src/main/resources/application.yaml`; no Compose, preenchidas pelo serviço `admin`):

| Variável | Obrigatória | Padrão | Uso |
|---|---|---|---|
| `ADMIN_SERVER_USERNAME` | sim | — | Usuário do login do painel; sem ela o Admin não sobe |
| `ADMIN_SERVER_PASSWORD` | sim | — | Senha do login do painel (12 caracteres a 72 bytes); sem ela o Admin não sobe |
| `APP_SECURITY_ACTUATOR_USERNAME` | sim | — | Usuário técnico que o painel envia (HTTP Basic) ao Actuator da API |
| `APP_SECURITY_ACTUATOR_PASSWORD` | sim | — | Senha técnica que o painel envia ao Actuator da API |
| `USER_API_URL` | não | `http://app:8080` | Endereço da API registrado no painel (no Compose, o nome do serviço `app`) |

## Autenticação
| Rota | Acesso | O que faz |
|---|---|---|
| `POST /auth/login` | pública | `{"id": "<funcional>", "password": "..."}` → 200 com os tokens |
| `POST /auth/refresh` | pública | `{"refreshToken": "..."}` → 200 com tokens novos (o refresh anterior deixa de valer) |
| `POST /auth/logout` | Bearer | Encerra a sessão → 204 |
| `POST /auth/change-password` | Bearer | `{"currentPassword": "...", "newPassword": "..."}` → 204; encerra **todas** as sessões da conta |
| `/employees` e subrotas | Bearer + permissões por cargo | Ver [Permissões por cargo](#permissões-por-cargo) |
| Swagger UI e `/v3/api-docs` | públicas | Documentação |

Resposta do login e do refresh (com `Cache-Control: no-store`, sem cookies):

```json
{ "accessToken": "eyJ...", "tokenType": "Bearer", "expiresIn": 900, "refreshToken": "q3Yp...", "sessionExpiresAt": "2026-11-30T14:00:00Z", "passwordChangeRequired": false }
```

Regras:
- **Access token:** JWT RS256, vale até 15 minutos (`expiresIn`, em segundos), nunca além do fim da sessão. Vai no cabeçalho `Authorization: Bearer <accessToken>`.
- **Refresh token:** opaco e rotativo; cada uso devolve um par novo. **Reutilizar** um refresh já trocado encerra a sessão inteira (401 a partir daí).
- **Sessão:** termina 4 horas após o login (`sessionExpiresAt`); o refresh não estende esse prazo.
- A cada requisição, a API confere no banco se a sessão continua válida: logout, troca de senha, redefinição de senha, reutilização de refresh, bloqueio e exclusão do funcionário derrubam os tokens já emitidos na hora. O cargo e o departamento também são relidos do banco: uma promoção, um rebaixamento ou uma transferência valem já na próxima requisição, mesmo com um token emitido antes.
- **Troca obrigatória:** com `passwordChangeRequired = true` (primeiro login do `ADMIN` e de quem recebeu uma senha temporária), só `POST /auth/change-password` e `POST /auth/logout` funcionam; `/employees` e o refresh respondem **403**. Depois da troca, faça login de novo.
- **Senhas:** de 12 a 64 caracteres, até 72 bytes em UTF-8, diferente da atual; armazenadas com BCrypt.
- **Bloqueio:** 5 erros de senha seguidos (no login ou na senha atual da troca) bloqueiam a conta por 15 minutos e encerram as sessões dela. O 401 do login é sempre o mesmo, sem dizer se a funcional existe, se a conta está bloqueada ou se a senha está errada.
- **Quem consegue logar:** o `ADMIN` e todo funcionário ativo que recebeu uma senha temporária (no cadastro, na reativação ou numa redefinição). Ver [Senha temporária e primeiro acesso](#senha-temporária-e-primeiro-acesso).
- Erros em Problem Details (`application/problem+json`), em português. Sem token ou com token inválido, expirado ou de sessão encerrada: **401** com `WWW-Authenticate: Bearer`. Rota inexistente sem token também dá 401 (negação por padrão).

Por que os tokens vão no corpo e não em cookies: [ADR 0002](docs/adr/0002-tokens-no-corpo-da-resposta.md) (cookies e CORS serão decididos com o frontend).

## Permissões por cargo
Cargos: `TEAM_MEMBER` (membro de equipe), `COORD` (coordenador), `MANAGER` (gerente) e o `ADMIN` (administrador do sistema, que não é funcionário). Só o coordenador fica limitado ao **próprio departamento**; o gerente e o `ADMIN` alcançam todos os departamentos.

Em resumo:
- **Membro de equipe:** vê só o próprio registro e não altera nada (nem o próprio nome).
- **Coordenador:** vê a si mesmo e os membros de equipe do **seu** departamento; cadastra, altera nome e e-mail, desativa, reativa e redefine a senha desses membros; altera o próprio nome e e-mail. Não transfere ninguém de departamento, não muda cargos e não vê outros coordenadores.
- **Gerente:** vê todos os funcionários ativos; gerencia membros de equipe e coordenadores de qualquer departamento (inclusive transferir e trocar entre `TEAM_MEMBER` e `COORD`); altera o próprio nome, e-mail e departamento. Não gerencia outro gerente, não cria gerentes e não promove ninguém a gerente.
- **`ADMIN`:** vê e gerencia todos, em qualquer cargo e departamento. A conta do `ADMIN` não aparece nem pode ser alterada por `/employees`.
- **Ninguém** muda o próprio cargo, se exclui, se reativa nem redefine a própria senha por `/employees` (a própria senha muda em `POST /auth/change-password`).

"Vê" = pode consultar. "Gerencia" = criar, alterar, excluir, reativar e redefinir a senha de **outra pessoa**; sobre si mesmo valem só as regras de autoedição. Na tabela, `-T` é alguém do departamento `Tecnologia` e `-A`, de `Arquitetura`; os atores são `TM-T` (membro de equipe), `COORD-T` (coordenador) e `MGR-T` (gerente), todos de `Tecnologia`. Alvos ativos, exceto onde indicado.

| Alvo | `TM-T` | `COORD-T` | `MGR-T` | `ADMIN` |
|---|---|---|---|---|
| Si mesmo | vê; autoedição: nada | vê; autoedição: nome e e-mail | vê; autoedição: nome, e-mail e departamento | não se aplica (404) |
| `TM-T` (outro) | 404 | vê; gerencia; não transfere; não muda cargo | vê; gerencia; transfere; cargo TM↔COORD | vê; gerencia; transfere; qualquer cargo |
| `TM-A` | 404 | 404 | igual a `TM-T` | igual a `TM-T` |
| `COORD-T` (outro) / `COORD-A` | 404 | 404 | vê; gerencia; transfere; cargo TM↔COORD | vê; gerencia; transfere; qualquer cargo |
| `MGR-A` (outro) | 404 | 404 | vê; não gerencia (403) | vê; gerencia; transfere; qualquer cargo |
| Funcional do `ADMIN` | 404 | 404 | 404 | 404 |

**Cadastro (`POST /employees`):**

| Novo registro | `TM-T` | `COORD-T` | `MGR-T` | `ADMIN` |
|---|---|---|---|---|
| `TEAM_MEMBER` em `Tecnologia` | 403 | 201 | 201 | 201 |
| `TEAM_MEMBER` em `Arquitetura` | 403 | 403 | 201 | 201 |
| `COORD` (qualquer departamento) | 403 | 403 | 201 | 201 |
| `MANAGER` (qualquer departamento) | 403 | 403 | 403 | 201 |

**Códigos por operação** (avaliados nesta ordem: formato da requisição → existência e visibilidade → permissão → conflito):

| Operação | Não vê / inexistente | Vê, ação proibida (inclui si mesmo) | Permitida |
|---|---|---|---|
| `GET /employees/{id}` | 404 | — | 200 |
| `PATCH` (cada campo que muda conforme a matriz) | 404 | 403 | 200 |
| `DELETE` | 404 | 403 | 204 |
| `password-reset` | 404 | 403 | 200 |
| `reactivate`, alvo ativo | 404 | 403 | 409 |
| `reactivate`, alvo inativo | 404 se não gerencia | — | 200 se gerencia |

Inativos: `GET`, `PATCH`, `DELETE` e `password-reset` → 404 para todos; na listagem com `status=INACTIVE`, aparecem só para quem os gerencia.

Outras regras:
- **404 em vez de 403** quando a pessoa não pode ver o registro: a resposta é idêntica à de uma funcional inexistente, para não revelar quem existe.
- **Listagem:** cada um recebe só o que pode ver; filtros nunca ampliam esse alcance, e `X-Total-Count` e `Link` contam só os registros visíveis.
- **`PATCH` tudo ou nada:** se um único campo enviado for proibido, nada muda (403). Enviar um valor igual ao atual não conta como mudança (por exemplo, o coordenador reenviar o próprio departamento).
- **Permissão antes de conflito:** uma operação proibida recebe 403 mesmo que também causasse 409 (por exemplo, e-mail já cadastrado).

## Senha temporária e primeiro acesso
- O cadastro (`POST /employees`, 201), a reativação (`POST /employees/{id}/reactivate`, 200) e a redefinição (`POST /employees/{id}/password-reset`, 200) devolvem o registro **e** o campo `temporaryPassword`: uma senha aleatória de 20 letras e dígitos.
- A senha temporária aparece **uma única vez**, só nessa resposta (com `Cache-Control: no-store`). Nenhuma outra rota a mostra de novo, ela não vai para o log e o banco guarda só o hash BCrypt. Quem a recebeu entrega ao funcionário por um canal seguro; se ela se perder, é preciso redefinir a senha de novo.
- No primeiro login com a senha temporária, a resposta traz `passwordChangeRequired: true` e o funcionário só consegue **trocar a senha** (`POST /auth/change-password`) ou sair. Depois da troca, ele faz login de novo com a senha nova.
- A redefinição encerra na hora todas as sessões do funcionário alvo e zera tentativas erradas e bloqueio; as sessões de quem a executou continuam válidas.
- A reativação mantém a funcional, o nome, o e-mail, o departamento e o cargo; a senha anterior à exclusão deixa de valer, e as sessões antigas continuam encerradas.

```json
{ "id": "123456789", "name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia", "role": "TEAM_MEMBER", "status": "ACTIVE", "temporaryPassword": "q3YpX7mK2bN9vR4tL8wZ" }
```

(valor fictício)

## Auditoria
Toda operação de gestão de funcionários **concluída com sucesso** grava exatamente um registro de auditoria:

| Operação | Ação gravada | Campos registrados |
|---|---|---|
| `POST /employees` (cadastro) | `EMPLOYEE_CREATED` | valores iniciais de `NAME`, `EMAIL`, `DEPARTMENT`, `ROLE` e `STATUS` |
| `PATCH /employees/{id}` | `EMPLOYEE_UPDATED` | só os campos que mudaram, com valor anterior e novo |
| `DELETE /employees/{id}` | `EMPLOYEE_DELETED` | `STATUS`: `ACTIVE` → `INACTIVE` |
| `POST /employees/{id}/reactivate` | `EMPLOYEE_REACTIVATED` | `STATUS`: `INACTIVE` → `ACTIVE` (a emissão da senha temporária está implícita na ação) |
| `POST /employees/{id}/password-reset` | `EMPLOYEE_PASSWORD_RESET` | `PASSWORD`, **sem valor** (só indica que a senha foi redefinida) |

- **O que cada registro guarda:** quem fez (funcional e tipo da conta: `EMPLOYEE` ou `ADMIN`), a ação, o alvo (funcional), o instante em UTC e os campos alterados.
- **Sem segredos:** nunca guarda senha (temporária, atual ou nova), hash de senha, access token, refresh token nem hash de token. O banco reforça isso: um item `PASSWORD` com valor é recusado por uma restrição `CHECK`.
- **Mesma transação:** o registro é gravado na mesma transação da operação; ou os dois são gravados, ou nenhum. Se a gravação da auditoria falhar, a operação é desfeita e a resposta é 500 genérico.
- **O que não gera registro:** login, refresh, logout, troca de senha, bloqueio, consultas (`GET`), tentativas recusadas (400, 401, 403, 404, 409), `PATCH` sem mudança efetiva, a criação do primeiro `ADMIN` e a carga do perfil `demo`.
- **Onde fica:** tabelas `audit_records` (um registro por operação) e `audit_record_changes` (os campos), criadas pela migration `V5`. A aplicação só insere; não altera nem apaga registros.
- **Sem endpoint de consulta:** não há rota de auditoria na API (`GET /audit` responde como rota inexistente, e o OpenAPI não lista nada de auditoria). A consulta é feita direto no banco, por quem administra o banco. Exemplo com o Compose (os últimos 20 itens):

  ```powershell
  "SELECT r.id, r.occurred_at, r.actor_id, r.actor_type, r.action, r.target_id, c.field, c.old_value, c.new_value FROM audit_records r JOIN audit_record_changes c ON c.audit_record_id = r.id ORDER BY r.id DESC, c.position LIMIT 20;" |
    docker compose exec -T db sh -c 'psql -U $POSTGRES_USER -d $POSTGRES_DB'
  ```

  O SQL vai pela entrada padrão e o `psql` usa o usuário e o banco do próprio contêiner (sem digitar senha). Com outro nome de projeto, acrescente `-p <projeto>` depois de `docker compose`. No PowerShell 5.1, acentos dos nomes podem aparecer trocados na tela (é só a exibição do console).
- A auditoria contém nomes e e-mails (valores anteriores e novos): ver [Limitações conhecidas](#limitações-conhecidas).

## Perfil demo (somente demonstração)
> [!CAUTION]
> **Não use em produção.** O perfil `demo` cria pessoas fictícias e um `ADMIN` com **senhas públicas** (escritas abaixo e no `src/main/resources/application-demo.yaml`). Ele fica desligado por padrão e só é ativado pela sobreposição `docker-compose.demo.yml`. Ao subir com ele, o log mostra o aviso `Perfil demo ATIVO: ... Não use em produção.`

Como funciona:
- A carga só acontece em banco **vazio** (sem nenhuma conta e sem nenhum funcionário). Em qualquer outro caso ela é ignorada, com o aviso `Carga do perfil demo ignorada: o banco não está vazio.` Reiniciar o ambiente não duplica nada.
- Ela cria seis pessoas e um `ADMIN` de demonstração, todos **sem troca de senha obrigatória**, e substitui a criação do primeiro `ADMIN` (não é preciso definir `APP_SECURITY_ADMIN_INITIAL_PASSWORD`).
- As funcionais são **geradas pelo sistema** (9 dígitos aleatórios) e aparecem no log; as senhas nunca aparecem no log.
- A carga não gera registros de auditoria.
- Com o perfil demo, a API só fica acessível em `127.0.0.1` (na porta `APP_PORT`, padrão 8080), porque as senhas de demonstração são públicas: a sobreposição troca a porta do `app` com a tag `!override`, que exige Docker Compose 2.24 ou mais novo.

| Rótulo | Nome | Departamento | Cargo | Senha |
|---|---|---|---|---|
| `TM-T` | Tiago Moreira | Tecnologia | `TEAM_MEMBER` | `Demo-Pessoas-2026!` |
| `COORD-T` | Carla Teixeira | Tecnologia | `COORD` | `Demo-Pessoas-2026!` |
| `MGR-T` | Marcos Tavares | Tecnologia | `MANAGER` | `Demo-Pessoas-2026!` |
| `TM-A` | Tânia Azevedo | Arquitetura | `TEAM_MEMBER` | `Demo-Pessoas-2026!` |
| `COORD-A` | Caio Almeida | Arquitetura | `COORD` | `Demo-Pessoas-2026!` |
| `MGR-A` | Mariana Assis | Arquitetura | `MANAGER` | `Demo-Pessoas-2026!` |
| `ADMIN` | (conta técnica, sem funcionário) | — | — | `Demo-Admin-2026!` |

Os e-mails são `<nome.sobrenome>@` + o domínio configurado (por exemplo, `tiago.moreira@itau-unibanco.com.br`).

### Subir o ambiente de demonstração
A partir de um clone limpo, prepare o `.env` como em [Executar com Docker Compose](#executar-com-docker-compose-clone-limpo) (`POSTGRES_USER`, `POSTGRES_PASSWORD`, a chave do JWT e as quatro credenciais do Admin e do Actuator; `APP_SECURITY_ADMIN_INITIAL_PASSWORD` pode ficar vazio). O painel do Admin também sobe, só em `127.0.0.1`. Depois:

```powershell
# Nome de projeto próprio (-p userapi-demo): volume próprio (userapi-demo_db-data), banco novo e vazio,
# separado do ambiente normal. As duas sobreposições (-f) ativam o perfil demo.
docker compose -p userapi-demo -f docker-compose.yml -f docker-compose.demo.yml up --build -d

# Aviso do perfil e funcionais geradas (aguarde a aplicação terminar de subir)
docker compose -p userapi-demo logs app | Select-String "Perfil demo|Demo:"
# ... WARN ... Perfil demo ATIVO: cria pessoas e credenciais públicas de demonstração. Não use em produção.
# ... INFO ... Demo: funcional 123456789 | Tiago Moreira | TEAM_MEMBER | Tecnologia
# ... INFO ... Demo: ADMIN de demonstração, funcional 987654321
```

- As portas são as do `docker-compose.yml` (`APP_PORT`, padrão 8080; `DB_HOST_PORT`, padrão 5432). Se o ambiente normal estiver no ar, pare-o antes ou mude as duas portas no `.env`.
- Para parar: `docker compose -p userapi-demo -f docker-compose.yml -f docker-compose.demo.yml down` (**sem** `-v`, preserva o volume). Usar `-v` apaga o volume de demonstração e todos os dados dele.

### Roteiro (PowerShell 5.1 + `curl.exe`)
Execute na mesma sessão, na pasta do projeto. Cada passo mostra o status HTTP obtido; o esperado está no comentário.

```powershell
$base = 'http://localhost:8080'     # ajuste se mudou APP_PORT
$senhaPessoas = 'Demo-Pessoas-2026!' # senhas PÚBLICAS de demonstração
$senhaAdmin   = 'Demo-Admin-2026!'

# 0. Funcionais lidas do log (chave = cargo-departamento)
$f = @{}
docker compose -p userapi-demo logs app | Select-String 'Demo: funcional (\d{9}) \| .+ \| (\w+) \| (\S+)\s*$' |
  ForEach-Object { $m = $_.Matches[0]; $f["$($m.Groups[2].Value)-$($m.Groups[3].Value)"] = $m.Groups[1].Value }
$admin  = (docker compose -p userapi-demo logs app | Select-String 'ADMIN de demonstra\S*, funcional (\d{9})').Matches[0].Groups[1].Value
$tmT    = $f['TEAM_MEMBER-Tecnologia']; $coordT = $f['COORD-Tecnologia'];  $mgrT = $f['MANAGER-Tecnologia']
$tmA    = $f['TEAM_MEMBER-Arquitetura']; $mgrA  = $f['MANAGER-Arquitetura']
"ADMIN=$admin TM-T=$tmT COORD-T=$coordT MGR-T=$mgrT TM-A=$tmA MGR-A=$mgrA"

# Login com curl.exe: mostra o status e devolve o access token
function Get-DemoToken($id, $senha) {
  $out = @{ id = $id; password = $senha } | ConvertTo-Json -Compress |
    curl.exe -s -w "`n%{http_code}" -X POST -H "Content-Type: application/json" --data-binary '@-' "$base/auth/login"
  $json = ($out[0..($out.Count - 2)] -join "`n") | ConvertFrom-Json
  Write-Host "login $id -> $($out[-1]) (passwordChangeRequired: $($json.passwordChangeRequired))"
  $json.accessToken
}

# 1. Login do ADMIN, de COORD-T e de MGR-T                        esperado: 200 (passwordChangeRequired: False) nos três
$tAdmin = Get-DemoToken $admin  $senhaAdmin
$tCoord = Get-DemoToken $coordT $senhaPessoas
$tMgr   = Get-DemoToken $mgrT   $senhaPessoas

# 2. ADMIN lista todos                                            esperado: 200, X-Total-Count: 6
curl.exe -s -o NUL -D - -H "Authorization: Bearer $tAdmin" "$base/employees" | Select-String '^HTTP/|X-Total-Count'

# 3. COORD-T lista: só ele mesmo e o TM-T (próprio departamento)  esperado: 200, X-Total-Count: 2
curl.exe -s -o NUL -D - -H "Authorization: Bearer $tCoord" "$base/employees" | Select-String '^HTTP/|X-Total-Count'
curl.exe -s -H "Authorization: Bearer $tCoord" "$base/employees" | ConvertFrom-Json | Format-Table id, name, role, department

# 4. COORD-T consulta o TEAM_MEMBER de Arquitetura (TM-A)         esperado: 404 (não vê; igual a inexistente)
curl.exe -s -o NUL -w "%{http_code}`n" -H "Authorization: Bearer $tCoord" "$base/employees/$tmA"

# 5. COORD-T tenta cadastrar um COORD                             esperado: 403
@{ name = 'Rafael Costa'; email = 'rafael.costa@itau-unibanco.com.br'; department = 'Tecnologia'; role = 'COORD' } | ConvertTo-Json -Compress |
  curl.exe -s -o NUL -w "%{http_code}`n" -X POST -H "Authorization: Bearer $tCoord" -H "Content-Type: application/json" --data-binary '@-' "$base/employees"

# 6. MGR-T tenta excluir outro gerente (MGR-A)                    esperado: 403 (vê, mas não gerencia gerentes)
curl.exe -s -o NUL -w "%{http_code}`n" -X DELETE -H "Authorization: Bearer $tMgr" "$base/employees/$mgrA"

# 7. MGR-T altera o nome do TM-T (operação permitida)             esperado: 200 com o registro atualizado
@{ name = 'Tiago Moreira Lima' } | ConvertTo-Json -Compress |
  curl.exe -s -w "`n%{http_code}`n" -X PATCH -H "Authorization: Bearer $tMgr" -H "Content-Type: application/json" --data-binary '@-' "$base/employees/$tmT"

# 8. (opcional) Auditoria pelo psql                               esperado: 1 registro EMPLOYEE_UPDATED, ator MGR-T (EMPLOYEE),
#    alvo TM-T, campo NAME de "Tiago Moreira" para "Tiago Moreira Lima"; os passos 4 a 6 não geram registro
"SELECT r.actor_id, r.actor_type, r.action, r.target_id, c.field, c.old_value, c.new_value FROM audit_records r JOIN audit_record_changes c ON c.audit_record_id = r.id ORDER BY r.id, c.position;" |
  docker compose -p userapi-demo exec -T db sh -c 'psql -U $POSTGRES_USER -d $POSTGRES_DB'
```

| Passo | Chamada | Esperado |
|---|---|---|
| 1 | Login do `ADMIN`, de `COORD-T` e de `MGR-T` | 200, sem troca obrigatória |
| 2 | `ADMIN`: `GET /employees` | 200, 6 pessoas |
| 3 | `COORD-T`: `GET /employees` | 200, só `COORD-T` e `TM-T` |
| 4 | `COORD-T`: `GET /employees/{TM-A}` | 404 |
| 5 | `COORD-T`: `POST /employees` com `role = COORD` | 403 |
| 6 | `MGR-T`: `DELETE /employees/{MGR-A}` | 403 |
| 7 | `MGR-T`: `PATCH /employees/{TM-T}` com nome novo | 200 |
| 8 | `psql`: auditoria | 1 registro (`EMPLOYEE_UPDATED`, campo `NAME`) |

- Se o log já não estiver disponível (por exemplo, depois de recriar o contêiner da aplicação), as funcionais também saem do banco: `"SELECT id, role, department FROM employees ORDER BY department, role; SELECT id AS admin_id FROM accounts WHERE type = 'ADMIN';" | docker compose -p userapi-demo exec -T db sh -c 'psql -U $POSTGRES_USER -d $POSTGRES_DB'`.
- Repetir o passo 7 com o mesmo nome devolve 200 sem mudança e não grava auditoria. O access token vale 15 minutos; se o roteiro demorar mais, repita o passo 1.
- Para recomeçar do zero sem apagar nada, use outro nome de projeto (por exemplo, `-p userapi-demo-2`), que cria outro volume.

## Spring Boot Admin e Actuator
A API expõe o **Spring Boot Actuator** em `/actuator` (mesma porta da API) e o Compose sobe um painel do **Spring Boot Admin** (serviço `admin`, projeto `admin-server/`) que monitora a API: estado, health com os componentes e métricas.

**Endpoints expostos do Actuator** (só leitura; nenhum outro existe):

| Rota | Sem credencial | Com a credencial técnica (HTTP Basic) |
|---|---|---|
| `GET /actuator/health` | **pública**: 200 `{"status":"UP"}` (ou 503 `{"status":"DOWN"}`), só o `status`; credencial inválida é ignorada | 200 com os componentes (`db`, `diskSpace`, `ping`, `ssl`) e detalhes |
| `GET /actuator` | 401 | 200, links de `health`, `info` e `metrics` |
| `GET /actuator/info` | 401 | 200, só o bloco `build` (artefato, nome, versão, grupo) |
| `GET /actuator/metrics` e `/actuator/metrics/{nome}` | 401 | 200, JSON de métricas |
| Qualquer outro caminho (`env`, `heapdump`, `shutdown`, `beans`...) | 401 (igual aos demais, não revela se existe) | 404 |

- O 401 é Problem Details em português, com `WWW-Authenticate: Basic realm="actuator"`; usuário inexistente e senha errada dão a mesma resposta.
- A credencial técnica vale **só** no `/actuator`: em `/employees` e `/auth` ela não autentica ninguém (lá só vale o Bearer). E um token Bearer não abre o Actuator.
- O Actuator não cria sessão nem cookie, e não aparece no Swagger.

### Subir o painel
O `docker compose up --build` de [Executar com Docker Compose](#executar-com-docker-compose-clone-limpo) já sobe o `admin`, desde que o `.env` tenha as quatro variáveis (ver [Variáveis de ambiente](#variáveis-de-ambiente)):
- `ADMIN_SERVER_USERNAME` e `ADMIN_SERVER_PASSWORD`: login do painel;
- `APP_SECURITY_ACTUATOR_USERNAME` e `APP_SECURITY_ACTUATOR_PASSWORD`: credencial técnica, a mesma na API e no painel.

```powershell
docker compose up --build -d
docker compose ps --format "table {{.Service}}\t{{.State}}\t{{.Ports}}"
# Saída com as portas padrão (na execução de 01/12/2026 foram 28080, 25432 e 28081):
# SERVICE   STATE     PORTS
# admin     running   127.0.0.1:8081->8080/tcp
# app       running   0.0.0.0:8080->8080/tcp, [::]:8080->8080/tcp
# db        running   127.0.0.1:5432->5432/tcp
```

- **Painel:** <http://127.0.0.1:8081> (ou a porta de `ADMIN_PORT`), **só na interface local** do computador. Sem login, qualquer página leva a `/login`; entre com `ADMIN_SERVER_USERNAME` e `ADMIN_SERVER_PASSWORD`.
- Depois da subida, a instância **`user-api`** aparece como **UP** (na execução de 01/12/2026, cerca de 35 segundos depois do fim do `up`; o critério é até 2 minutos). Nos detalhes dela ficam o health com os componentes, as métricas e o `info`. A senha técnica não aparece no painel (ela não vai nos metadados da instância).
- O painel registra a API de forma estática (endereço `http://app:8080`, sem cliente do Admin na API). A API funciona igual com o painel parado.
- **Banco fora do ar:** o `GET /actuator/health` da API responde 503 `{"status":"DOWN"}`, mas só depois de cerca de 30 segundos (o tempo de espera por uma conexão do pool). O painel desiste da consulta antes disso e mostra a instância como **OFFLINE**. Quando o banco volta, ela retorna a **UP** em poucos segundos (execução de 01/12/2026: 18 segundos).
- O login do painel usa formulário com proteção CSRF; o cookie de sessão é `HttpOnly` e `SameSite=Strict`. O `/actuator/health` do próprio painel também fica atrás do login.

### Testar o Actuator (PowerShell 5.1 + `curl.exe`)
```powershell
$base = 'http://localhost:8080'   # ajuste se mudou APP_PORT

# Público: só o status                                          esperado: {"status":"UP"}
curl.exe -s "$base/actuator/health"

# Sem credencial                                                esperado: 401
curl.exe -s -o NUL -w "%{http_code}`n" "$base/actuator/metrics"

# Credencial técnica: a janela pede o usuário e a senha de APP_SECURITY_ACTUATOR_* (sem exibir a senha)
$cred = Get-Credential -Message 'Credencial técnica do Actuator'
$u = $cred.UserName; $p = $cred.GetNetworkCredential().Password

curl.exe -s -u "${u}:${p}" "$base/actuator/health"                    # 200 com os componentes
curl.exe -s -u "${u}:${p}" "$base/actuator/metrics/jvm.memory.used"   # 200, JSON da métrica
curl.exe -s -u "${u}:${p}" "$base/actuator/info"                      # 200, bloco build
curl.exe -s -o NUL -w "%{http_code}`n" -u "${u}:${p}" "$base/actuator/env"   # 404 (não exposto)
Remove-Variable cred, u, p
```

Saídas obtidas (execução de 01/12/2026, com as portas trocadas para 28080/28081 e valores fictícios; trechos):

```
{"status":"UP"}
401
{"status":"UP","components":{"db":{"status":"UP","details":{"database":"PostgreSQL","validationQuery":"isValid()"}},"diskSpace":{...},"ping":{"status":"UP"},"ssl":{...}}}
{"name":"jvm.memory.used","description":"The amount of used memory","baseUnit":"bytes","measurements":[{"statistic":"VALUE","value":2.2112004E8}],...}
{"build":{"artifact":"user-api","name":"user-api","time":"1980-02-01T00:00:00Z","version":"0.0.1-SNAPSHOT","group":"com.user"}}
404
```

- O `-u` do `curl.exe` passa a senha na linha de comando do processo (visível para outros processos do mesmo usuário enquanto ele roda). Para uso local de teste isso é aceitável; não use a credencial técnica de um ambiente real assim.
- O 401 sem credencial (`curl.exe -s -i "$base/actuator/metrics"`):

  ```
  HTTP/1.1 401
  WWW-Authenticate: Basic realm="actuator"
  Content-Type: application/problem+json;charset=UTF-8

  {"type":"about:blank","title":"Não autenticado","status":401,"detail":"Credencial ausente ou inválida.","instance":"/actuator/metrics"}
  ```

- Painel sem login: `curl.exe -s -o NUL -D - http://127.0.0.1:8081/` → `HTTP/1.1 302` com `Location: http://127.0.0.1:8081/login`.
- Usuário do processo do painel: `docker compose exec admin id -u` → `999` (usuário `admin`, sem root).

### Build e testes do Admin
O `admin-server/` é um projeto Maven separado (o `.\mvnw.cmd verify` da raiz não o compila). Ele usa o mesmo Maven Wrapper da raiz:

```powershell
.\mvnw.cmd -f admin-server/pom.xml verify

# Imagem, sem o Compose (contexto na raiz; exclusões em admin-server/Dockerfile.dockerignore)
docker build -f admin-server/Dockerfile -t user-api-admin:local .
```

## Testes e cobertura
```powershell
# Testes unitários (domínio, casos de uso, adaptadores), testes web (MockMvc) e ArchUnit.
# Não precisa de banco nem de Docker.
.\mvnw.cmd test

# Tudo acima + testes de integração (*IT) com PostgreSQL real via Testcontainers + relatórios
# e metas do JaCoCo. EXIGE o Docker Desktop em execução. Sem Docker, os *IT falham (não são pulados).
.\mvnw.cmd verify
```

- Os testes unitários não sobem o Spring.
- Os testes geram as próprias chaves RSA em memória; nenhuma chave fica gravada no repositório.
- Os testes de tempo (expiração do access token, sessão de 4 horas, bloqueio de 15 minutos) usam relógio controlável, sem `sleep`.
- O ArchUnit (`src/test/java/com/user/userapi/ArchitectureTest.java`) verifica as regras de camadas no build.
- Os testes de integração usam a mesma linha do PostgreSQL do Compose (17).
- **Agente do Mockito:** o `mockito-core` é carregado explicitamente como agente Java no Surefire e no Failsafe (`-javaagent`, junto com o agente do JaCoCo), em vez de se anexar sozinho em tempo de execução, como recomenda o Mockito 5 para o Java 21+.

**Metas de cobertura (linhas), verificadas no `.\mvnw.cmd verify`:**

| Recorte | Meta mínima | Relatório |
|---|---|---|
| `domain` (agregado de `com.user.userapi.domain`) | 90% | `target\site\jacoco-domain\index.html` |
| `application` (agregado de `com.user.userapi.application`) | 90% | `target\site\jacoco-application\index.html` |
| Total do projeto | 80% | `target\site\jacoco\index.html` |

- Se alguma meta não for atingida, o `verify` **falha** e o log do JaCoCo diz qual regra foi violada (`Rule violated for bundle ...: lines covered ratio is X, but expected minimum is Y`).
- A cobertura soma os testes unitários **e** os `*IT` (um único `target\jacoco.exec`).
- **Nenhuma classe é excluída** da medição. Os relatórios por camada só recortam o que a meta de cada camada mede; o relatório completo inclui tudo.
- Para abrir os relatórios depois do `verify`:

  ```powershell
  Start-Process .\target\site\jacoco\index.html
  Start-Process .\target\site\jacoco-domain\index.html
  Start-Process .\target\site\jacoco-application\index.html
  ```

## Integração contínua
O workflow `.github/workflows/ci.yml` (GitHub Actions) roda:
- em todo **push**, em **qualquer branch**;
- em todo **pull request para a `main`** (aberto, atualizado ou reaberto).

O que ele verifica, num executor `ubuntu-latest` com Java 21 (Temurin) e cache do Maven:
1. Download do Maven pelo wrapper, com validação do SHA-256 (`distributionSha256Sum`).
2. `./mvnw verify`: compilação, testes unitários, ArchUnit, `*IT` com PostgreSQL real via Testcontainers e as metas do JaCoCo.
3. Build da imagem Docker a partir do `Dockerfile` (**sem publicação**: nenhum login nem push em registro), só se o `verify` passou.

Um segundo job, **`admin-server`** (*Admin server (verify e imagem)*), roda em paralelo ao da API, no mesmo workflow:
1. `./mvnw -B -ntp -f admin-server/pom.xml verify`: compilação e testes do Spring Boot Admin (login, CSRF, registro da API e subida), com o mesmo Maven Wrapper da raiz.
2. Build da imagem do Admin com `docker build --file admin-server/Dockerfile .` (contexto na raiz; **sem publicação**).

A execução falha se qualquer um dos dois jobs falhar.

**Artefatos:** cada execução publica o artefato `relatorios` (também quando falha), guardado por 14 dias, com `target/surefire-reports/`, `target/failsafe-reports/` e `target/site/` (relatórios do JaCoCo), e o artefato `relatorios-admin-server`, com `admin-server/target/surefire-reports/`.

**Onde ver:** na aba **Actions** do repositório no GitHub (cada execução tem os passos, o log e o artefato para baixar) e na seção de verificações (*checks*) de cada pull request.

**Branch `ci-test`:** antes de levar mudanças à `main`, o CI é testado na branch `ci-test`, que serve **só para isso**: recebe cópias de commits já verificados localmente (`git push origin <branch>:refs/heads/ci-test`) e **nunca é mesclada na `main`**. Os pull requests para a `main` saem sempre da branch de trabalho.

**Segurança:** o workflow tem só permissão de leitura do conteúdo (`contents: read`), não usa `secrets` nem variáveis sensíveis; os testes usam apenas dados fictícios gerados no próprio código (chaves RSA de teste, senhas e banco do Testcontainers).

## Teste de fumaça
O script `scripts/smoke-test.ps1` sobe a aplicação completa com o Docker Compose e executa chamadas reais:
- **Autenticação (spec 002):** lê no log a funcional do primeiro `ADMIN`; confere 401 sem token; faz login com a senha inicial; confere o 403 da troca obrigatória (em `/employees` e no refresh); troca a senha; confere que o token antigo e a senha antiga deixam de valer; faz login de novo; usa **Bearer em todas as chamadas de `/employees`**; testa refresh, reutilização do refresh e logout; confere `Cache-Control: no-store` e a ausência de `Set-Cookie`.
- **Cadastro (spec 001):** cadastro, 45 registros, paginação, filtros, ordenação, exclusão lógica, e-mail duplicado e cadastros simultâneos, OpenAPI (inclusive rotas `/auth` e esquema Bearer), 404, 405 e o 400 de URL com `;`.
- **Autorização e operações (spec 003):** senha temporária no cadastro (formato, `no-store`, conta com hash BCrypt e troca obrigatória); primeiro acesso de um coordenador, de um membro de equipe e de um gerente (login com a senha temporária, 403 até trocar, troca e novo login); `GET /employees/{id}`; alcance da listagem por cargo; 404 e 403 da política para cada um desses cargos; `PATCH` (tudo ou nada, `{}`, `null`, e-mail normalizado, 409); exclusão, reativação (200, 409, 403, 404) e redefinição de senha (sessões do alvo encerradas, as de quem redefiniu mantidas); rebaixamento com token antigo; `ADMIN` fora de `/employees`; OpenAPI com as rotas novas.
- Confere o banco com `psql`, que o container não roda como root, que a porta do banco está só em `127.0.0.1` e a da aplicação em todas as interfaces, e que os logs não contêm e-mails, senhas (inclusive as temporárias), tokens, a chave nem hashes BCrypt. As senhas temporárias lidas das respostas nunca são impressas.

Requisitos e comportamento:
- Exige o **Docker Desktop** em execução.
- Exige `POSTGRES_USER` e `POSTGRES_PASSWORD` **no ambiente da sessão** (o script não lê nem cria o `.env`). Sem elas, termina com código 2.
- **Chave do JWT e senhas:** o script gera uma chave RSA de 3072 bits **só em memória** e senhas aleatórias (do `ADMIN` e as novas senhas dos funcionários) a cada execução, sem gravar arquivo e sem exibir os valores. Também define, só em memória, a credencial técnica do Actuator e o login do painel (`APP_SECURITY_ACTUATOR_*` e `ADMIN_SERVER_*`), que o Compose exige; o serviço `admin` sobe junto, mas a fumaça não o verifica (o roteiro do Admin está em [Spring Boot Admin e Actuator](#spring-boot-admin-e-actuator)). No fim, as variáveis da sessão voltam ao que eram antes.
- Exige um ambiente do zero: se o volume `<projeto>_db-data` já existir, o script para sem alterar nada. Use outro `-ProjectName` a cada execução.
- No fim, executa `docker compose -p <projeto> down` **sem** `-v` (o volume é preservado), a menos que você passe `-KeepRunning`.
- Código de saída: `0` sem falhas, `1` com falhas.

Exemplo (valores fictícios; portas alternativas para não conflitar com um Compose já em execução):

```powershell
$env:POSTGRES_USER = 'smoke_user'
$env:POSTGRES_PASSWORD = 'smoke-fake-pass-123'
$env:APP_PORT = '18080'
$env:DB_HOST_PORT = '15432'
$env:ADMIN_PORT = '18081'
.\scripts\smoke-test.ps1 -ProjectName userapi-smoke-exemplo
```

Parâmetros: `-ProjectName` (padrão `userapi-smoke`), `-StartupTimeoutSeconds` (padrão 180) e `-KeepRunning`.

Se a política de execução do PowerShell bloquear o script, rode-o só nesta execução com `powershell -ExecutionPolicy Bypass -File .\scripts\smoke-test.ps1 -ProjectName userapi-smoke-exemplo` (não altera a configuração do sistema).

## Swagger UI e OpenAPI
Com a aplicação no ar (porta padrão 8080), sem token:
- **Swagger UI:** <http://localhost:8080/swagger-ui.html>
- **OpenAPI (JSON):** <http://localhost:8080/v3/api-docs>

Para chamar `/employees` pelo Swagger UI:
1. Em `POST /auth/login`, clique em **Try it out**, informe a funcional e a senha e execute.
2. Copie o valor de `accessToken` da resposta.
3. Clique em **Authorize** (esquema `bearerAuth`), cole **só o token** (sem a palavra `Bearer`) e confirme.
4. As rotas de `/employees`, `POST /auth/logout` e `POST /auth/change-password` passam a enviar `Authorization: Bearer <token>`. Quando o token expirar (15 minutos), use `POST /auth/refresh` e repita o passo 3.

As respostas com senha temporária (cadastro, reativação e redefinição) aparecem no Swagger UI como qualquer resposta: não use o Swagger UI numa tela compartilhada nesses casos.

## Exemplos de chamada
Exemplos para o PowerShell 5.1, com a aplicação em `http://localhost:8080` e o domínio de e-mail padrão.

**Coleção do Insomnia:** `docs/api/user-api.insomnia.json` (formato Insomnia JSON v4) traz todas as requisições, organizadas em pastas, com os casos de sucesso e de erro: a pasta `0. Autenticação (/auth)` (login, refresh, logout e troca de senha, com 400, 401 e 403), as pastas de `/employees`, todas com Bearer `{{ _.access_token }}`, a pasta `6. Operações por id e permissões (spec 003)` (consulta por id, `PATCH`, reativação, redefinição de senha e exemplos de 403 e 404 da política) e exemplos de 401 (sem token, token inválido) e 403 (troca obrigatória). O ambiente traz **só marcadores**: depois de importar, preencha `admin_id` (funcional do log), `admin_password`, `new_password` e, após cada login ou refresh, `access_token` e `refresh_token`; ajuste `base_url` (há um subambiente para a porta 18080), `employee_id` (copie o `id` devolvido pelo cadastro) e, para os exemplos de permissão, `employee_access_token` (token de um funcionário que já trocou a senha) e `hidden_employee_id` (funcional que esse funcionário não vê). O cadastro usa um e-mail fixo: na segunda execução a resposta é 409, que é o comportamento esperado.

### Fluxo de autenticação (login → Bearer → refresh → logout)
```powershell
$base = 'http://localhost:8080'

# 1. Login. A janela pede a funcional (do log) e a senha, sem exibi-la nem gravá-la no histórico.
$cred = Get-Credential -UserName '123456789' -Message 'Funcional e senha'
$body = @{ id = $cred.GetNetworkCredential().UserName; password = $cred.GetNetworkCredential().Password } | ConvertTo-Json
$login = Invoke-RestMethod -Method Post -Uri "$base/auth/login" `
  -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($body))
$login.passwordChangeRequired   # True no primeiro login do ADMIN
$login.expiresIn                # segundos até o access token expirar (máx. 900)

# 2. Primeiro login do ADMIN: troque a senha (encerra todas as sessões da conta)
$nova = Get-Credential -UserName 'nova-senha' -Message 'Nova senha (12 a 64 caracteres)'
$body = @{ currentPassword = $cred.GetNetworkCredential().Password; newPassword = $nova.GetNetworkCredential().Password } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$base/auth/change-password" -Headers @{ Authorization = "Bearer $($login.accessToken)" } `
  -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($body))

#    Login de novo, agora com a nova senha
$body = @{ id = $cred.GetNetworkCredential().UserName; password = $nova.GetNetworkCredential().Password } | ConvertTo-Json
$login = Invoke-RestMethod -Method Post -Uri "$base/auth/login" `
  -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($body))

# 3. Chamada com Bearer
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
Invoke-RestMethod -Uri "$base/employees" -Headers $headers
curl.exe -i -H "Authorization: Bearer $($login.accessToken)" "$base/employees"

# 4. Refresh (antes de o access token expirar ou depois): devolve um par novo; o refresh antigo deixa de valer
$body = @{ refreshToken = $login.refreshToken } | ConvertTo-Json
$login = Invoke-RestMethod -Method Post -Uri "$base/auth/refresh" -ContentType 'application/json' -Body $body
$headers = @{ Authorization = "Bearer $($login.accessToken)" }

# 5. Logout (esperado: 204). Depois dele, o mesmo token recebe 401.
curl.exe -i -X POST -H "Authorization: Bearer $($login.accessToken)" "$base/auth/logout"
curl.exe -i -H "Authorization: Bearer $($login.accessToken)" "$base/employees"
```

- Os exemplos seguintes usam `$base` e `$headers` (Bearer) do fluxo acima. Se o access token expirar (401), faça o refresh (passo 4) e atualize `$headers`.
- Com `curl.exe`, para enviar um corpo JSON sem brigar com as aspas do PowerShell 5.1, passe o corpo pela entrada padrão: `@{ refreshToken = $login.refreshToken } | ConvertTo-Json -Compress | curl.exe -s -X POST -H "Content-Type: application/json" --data-binary '@-' "$base/auth/refresh"`.
- Não cole tokens em arquivos versionados, issues ou logs.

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
$resp = Invoke-WebRequest -UseBasicParsing -Method Post -Uri "$base/employees" -Headers $headers `
  -ContentType 'application/json; charset=utf-8' `
  -Body ([System.Text.Encoding]::UTF8.GetBytes($body))

$resp.StatusCode                  # esperado: 201
$resp.Headers['Location']         # exemplo: /employees/123456789
$resp.Headers['Cache-Control']    # no-store
$employee = $resp.Content | ConvertFrom-Json
$employee | Select-Object id, name, email, department, role, status   # sem exibir a senha temporária

# Senha temporária: aparece só nesta resposta. Guarde-a numa variável e entregue-a ao funcionário por um canal seguro.
$temporaria = $employee.temporaryPassword
```

Resposta esperada (o `id` e a senha variam; valores fictícios):

```json
{ "id": "123456789", "name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia", "role": "TEAM_MEMBER", "status": "ACTIVE", "temporaryPassword": "q3YpX7mK2bN9vR4tL8wZ" }
```

O cadastro também cria a conta de acesso do funcionário, com a mesma funcional, o hash da senha temporária e a troca de senha obrigatória. Quem pode cadastrar o quê está em [Permissões por cargo](#permissões-por-cargo). Se preferir só o corpo, use `Invoke-RestMethod` com os mesmos parâmetros (sem `-UseBasicParsing`).

### Primeiro acesso do funcionário (senha temporária → troca → novo login)
```powershell
# 1. Login com a funcional e a senha temporária: passwordChangeRequired = True
$body = @{ id = $employee.id; password = $temporaria } | ConvertTo-Json
$func = Invoke-RestMethod -Method Post -Uri "$base/auth/login" -ContentType 'application/json; charset=utf-8' `
  -Body ([System.Text.Encoding]::UTF8.GetBytes($body))
$func.passwordChangeRequired   # True: até trocar, /employees responde 403

# 2. Troca da senha (a janela pede a nova senha, sem exibi-la)
$novaFunc = Get-Credential -UserName 'nova-senha' -Message 'Nova senha do funcionário (12 a 64 caracteres)'
$body = @{ currentPassword = $temporaria; newPassword = $novaFunc.GetNetworkCredential().Password } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$base/auth/change-password" -Headers @{ Authorization = "Bearer $($func.accessToken)" } `
  -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($body))
Remove-Variable temporaria

# 3. Novo login com a senha nova; o funcionário passa a ver o que o cargo dele permite
$body = @{ id = $employee.id; password = $novaFunc.GetNetworkCredential().Password } | ConvertTo-Json
$func = Invoke-RestMethod -Method Post -Uri "$base/auth/login" -ContentType 'application/json; charset=utf-8' `
  -Body ([System.Text.Encoding]::UTF8.GetBytes($body))
Invoke-RestMethod -Uri "$base/employees" -Headers @{ Authorization = "Bearer $($func.accessToken)" }   # TEAM_MEMBER: só ele mesmo
```

### GET /employees/{id} (consultar um funcionário)
```powershell
Invoke-RestMethod -Uri "$base/employees/$($employee.id)" -Headers $headers

# Com curl.exe (esperado: 200); troque pelo id real
curl.exe -i -H "Authorization: Bearer $($login.accessToken)" "$base/employees/123456789"
```

Respostas: `200` com `id`, `name`, `email`, `department`, `role` e `status` (nunca a senha); `404` funcional inexistente, com formato inválido, inativa, que você não pode ver ou do `ADMIN` (sempre a mesma resposta).

### PATCH /employees/{id} (alterar parcialmente)
Envie só os campos que mudam, entre `name`, `email`, `department` e `role`, com as mesmas regras do cadastro. `id`, `status`, campos desconhecidos, `null` e o corpo `{}` dão 400.

```powershell
$body = @{ name = 'Ana Souza Lima'; department = 'Arquitetura' } | ConvertTo-Json
Invoke-RestMethod -Method Patch -Uri "$base/employees/$($employee.id)" -Headers $headers `
  -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($body))

# Com curl.exe, corpo pela entrada padrão (esperado: 200 com o registro atualizado)
@{ name = 'Ana Souza Lima' } | ConvertTo-Json -Compress |
  curl.exe -i -X PATCH -H "Authorization: Bearer $($login.accessToken)" -H "Content-Type: application/json" --data-binary '@-' "$base/employees/$($employee.id)"
```

Respostas: `200` com o registro atualizado; `400` formato ou validação; `403` algum campo que muda não é permitido para você (nada é alterado); `404`; `409` e-mail já cadastrado ou alteração simultânea.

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
Invoke-RestMethod -Uri "$base/employees?name=sou&role=TEAM_MEMBER" -Headers $headers

# Corpo e cabeçalhos de paginação
$r = Invoke-WebRequest -UseBasicParsing -Uri "$base/employees?department=Tecnologia&page=0&size=2" -Headers $headers
$r.Headers['X-Total-Count']
$r.Headers['X-Page']
$r.Headers['X-Page-Size']
$r.Headers['Link']
$r.Content | ConvertFrom-Json

# Consulta com curl.exe (-i mostra os cabeçalhos). Espaço no valor vira %20.
curl.exe -i -H "Authorization: Bearer $($login.accessToken)" "$base/employees?department=Recursos%20Humanos&page=0&size=2"

# Inativos
curl.exe -i -H "Authorization: Bearer $($login.accessToken)" "$base/employees?status=INACTIVE"
```

Exemplo de cabeçalho `Link` para 45 registros, `page=1&size=20`:

```
</employees?page=0&size=20>; rel="first", </employees?page=0&size=20>; rel="prev", </employees?page=2&size=20>; rel="next", </employees?page=2&size=20>; rel="last"
```

### DELETE /employees/{id} (exclusão lógica)
A situação passa a `INACTIVE`; o registro **não** é apagado do banco e a funcional nunca é reutilizada. As sessões da conta do funcionário são encerradas na hora.

```powershell
# Usa o id do cadastro acima
Invoke-RestMethod -Method Delete -Uri "$base/employees/$($employee.id)" -Headers $headers

# Com curl.exe (esperado: 204 sem corpo); troque pelo id real
curl.exe -i -X DELETE -H "Authorization: Bearer $($login.accessToken)" "$base/employees/123456789"
```

Respostas: `204` desativado; `403` você vê o funcionário mas não pode gerenciá-lo (inclui excluir a si mesmo); `404` funcional inexistente, já inativa, com formato inválido ou que você não vê; `409` alteração simultânea do mesmo registro.

### POST /employees/{id}/reactivate (reativar)
Reativa um funcionário desativado, com a mesma funcional e os mesmos dados, e gera uma **nova senha temporária** (mostrada só nesta resposta). Não tem corpo.

```powershell
$reativado = Invoke-RestMethod -Method Post -Uri "$base/employees/$($employee.id)/reactivate" -Headers $headers
$reativado | Select-Object id, name, status        # status: ACTIVE
$temporaria = $reativado.temporaryPassword          # entregue ao funcionário; não exiba nem grave em arquivo
```

Respostas: `200` com o registro e `temporaryPassword` (`Cache-Control: no-store`); `403` alvo ativo que você vê mas não gerencia, ou você mesmo; `404` inativo que você não gerencia, inexistente ou do `ADMIN`; `409` o funcionário já está ativo.

### POST /employees/{id}/password-reset (redefinir a senha de outra pessoa)
Gera uma nova senha temporária, liga a troca obrigatória e encerra na hora todas as sessões do funcionário. Não tem corpo.

```powershell
$redefinido = Invoke-RestMethod -Method Post -Uri "$base/employees/$($employee.id)/password-reset" -Headers $headers
$temporaria = $redefinido.temporaryPassword         # entregue ao funcionário; não exiba nem grave em arquivo

# Com curl.exe, -D - mostra só os cabeçalhos (o corpo, com a senha, vai para $corpo)
$corpo = curl.exe -s -D - -X POST -H "Authorization: Bearer $($login.accessToken)" "$base/employees/$($employee.id)/password-reset"
```

Respostas: `200` com o registro e `temporaryPassword` (`Cache-Control: no-store`); `403` funcionário que você vê mas não gerencia, ou você mesmo (a própria senha muda em `POST /auth/change-password`); `404` inexistente, inativo, que você não vê ou do `ADMIN`.

### Erros
Todos os erros seguem Problem Details (`Content-Type: application/problem+json`), com `status`, `title` e `detail`, sem stack trace nem detalhes internos. Erros de validação trazem a propriedade `errors`, com a lista de campos e mensagens.

| Status | Quando |
|---|---|
| 400 | Validação, JSON malformado (inclusive com a mesma chave repetida), campo não permitido, parâmetro inválido, URL com trechos não permitidos (por exemplo `;`) |
| 401 | Sem token, token inválido, expirado ou de sessão encerrada; login com funcional ou senha inválidos; refresh inválido |
| 403 | Operação proibida para o seu cargo ("Você não tem permissão para esta operação."); troca de senha obrigatória pendente (em `/employees` e no refresh), com outro texto |
| 404 | Funcionário inexistente, inativo, que você não pode ver ou do `ADMIN` (mesma resposta em todos os casos); rota inexistente (com token válido) |
| 405 | Método não aceito pela rota (por exemplo, `PUT /employees/{id}`), com cabeçalho `Allow` |
| 406 | `Accept` que não admite JSON (por exemplo, `application/xml`): "Formato de resposta indisponível" |
| 409 | E-mail já cadastrado; reativação de quem já está ativo; alteração simultânea |
| 415 | Corpo sem `Content-Type` ou com tipo não aceito (só `application/json`): "Tipo de mídia não suportado" |
| 500 | Erro interno, com mensagem genérica |

```powershell
# 401: sem token
curl.exe -i "$base/employees"

# 400: size acima de 100
curl.exe -i -H "Authorization: Bearer $($login.accessToken)" "$base/employees?size=101"

# 404: funcional inexistente (a mesma resposta de quem você não pode ver)
curl.exe -i -H "Authorization: Bearer $($login.accessToken)" "$base/employees/999999999"

# 403: token de um membro de equipe ($func, do primeiro acesso acima) tentando cadastrar
@{ name = 'Bruno Lima'; email = 'bruno.lima@itau-unibanco.com.br'; department = 'Tecnologia'; role = 'TEAM_MEMBER' } | ConvertTo-Json -Compress |
  curl.exe -i -X POST -H "Authorization: Bearer $($func.accessToken)" -H "Content-Type: application/json" --data-binary '@-' "$base/employees"

# 405: PUT não é aceito (cabeçalho Allow com GET, PATCH e DELETE, em qualquer ordem)
curl.exe -i -X PUT -H "Authorization: Bearer $($login.accessToken)" "$base/employees/123456789"
```

No PowerShell 5.1, `Invoke-RestMethod` e `Invoke-WebRequest` lançam exceção em respostas 4xx e 5xx; o corpo do erro fica em `$_.ErrorDetails.Message` dentro do `catch` (nos 401/403 da camada de segurança, o stream da resposta chega vazio ao PowerShell). Para ver status, cabeçalhos e corpo de uma vez, prefira `curl.exe -i`.

## Diferenças em relação ao enunciado
- **Autenticação obrigatória:** o `curl` do enunciado chama a API sem autenticação. Aqui, todas as rotas de `/employees` exigem `Authorization: Bearer <access token>`, obtido em `POST /auth/login` (ver [Autenticação](#autenticação)). O mesmo `curl` do enunciado, sem o cabeçalho, recebe **401**. Equivalente com token: `curl.exe -i -H "Authorization: Bearer $($login.accessToken)" "$base/employees"`.
- **Campos extras na resposta:** o exemplo do enunciado traz `name`, `email` e `department`. A resposta desta API continua sendo um **array**, mas cada item também tem `id` (funcional de 9 dígitos), `role` e `status`.
- **Domínio do e-mail:** o exemplo do enunciado usa outro domínio. Aqui o domínio é **configurável** (`APP_EMPLOYEE_EMAIL_DOMAIN`, padrão `itau-unibanco.com.br`) e a comparação é exata.
- **Paginação:** a listagem é paginada (`page` a partir de 0, `size` de 1 a 100, padrão 20). Para manter o corpo como array, os metadados vão nos cabeçalhos `X-Total-Count`, `X-Page`, `X-Page-Size` e `Link`.
- **Exclusão lógica:** o `DELETE` não apaga o registro; ele passa a `INACTIVE`. A listagem mostra só ativos, a menos que se peça `status=INACTIVE`.
- **`Location` do POST:** aponta para `/employees/{id}`, que responde ao `GET` com o registro.
- **Senha temporária na resposta do POST:** além dos campos do registro, o 201 traz `temporaryPassword` (ver [Senha temporária e primeiro acesso](#senha-temporária-e-primeiro-acesso)).
- **Permissões:** cada pessoa vê e altera só o que o cargo permite; a mesma chamada do enunciado devolve resultados diferentes para um membro de equipe, um coordenador e um gerente.

## Arquitetura
Arquitetura hexagonal (portas e adaptadores) com DDD, em um único módulo Maven. Pacote base: `com.user.userapi`.

| Pacote | Responsabilidade |
|---|---|
| `domain.employee` | Java puro: agregado `Employee` (com métodos de intenção, como `deactivate`, sem setters genéricos), objetos de valor (`EmployeeId`, `Email`, `Department`), enums `Role` e `EmployeeStatus`, exceções de domínio |
| `domain.account` | Java puro: agregados `Account` (senha, troca obrigatória, tentativas, bloqueio) e `Session` (prazo de 4 horas, rotação e revogação do refresh), `PasswordPolicy` e objetos de valor |
| `domain.authorization` | Java puro: `EmployeeAccessPolicy` (única fonte das regras de cargo e departamento), `ListingScope` (alcance da listagem como dado) e `AccessDecision` (permitido, 404 ou 403); ver [ADR 0003](docs/adr/0003-politica-de-autorizacao-e-alcance-na-consulta.md) |
| `domain.audit` | Java puro: `AuditRecord` (registro imutável, uma fábrica por ação, sem campo de segredo) e `FieldChange` |
| `application.employee`, `application.account`, `application.audit`, `application.demo` | Casos de uso (`port.in`), portas de saída (`port.out`: repositórios, gerador de funcional, hash de senha, emissor de token) e serviços (`service`). Dependem só de `domain`, sem anotações do Spring |
| `adapter.in.web` | Controllers (`EmployeeController`, `AuthController`), DTOs, validadores, cabeçalhos de paginação e `ApiExceptionHandler` (Problem Details) |
| `adapter.in.web.security` | Integração com o Spring Security: conversão do JWT no usuário autenticado (lido do banco a cada requisição), respostas 401/403/400 em Problem Details |
| `adapter.out.persistence` | Entidades JPA, repositórios Spring Data, mapeadores e adaptadores que implementam as portas de saída |
| `adapter.out.security` | BCrypt, gerador de refresh token e emissor de JWT |
| `infrastructure` | Configuração: beans dos casos de uso, cadeia de segurança, chave e JWT, `Clock`, criação do primeiro `ADMIN`, propriedades e OpenAPI |

O painel do Spring Boot Admin fica fora desse módulo, em `admin-server/` (projeto Maven separado, com `pom.xml` e `Dockerfile` próprios, sem dependência da API nem da API para ele); ver [Spring Boot Admin e Actuator](#spring-boot-admin-e-actuator).

As regras de dependência (por exemplo, `domain` sem Spring, JPA, Servlet, Jackson e Bean Validation; `application` só com `domain`; a política de autorização usada só pela `application`; controllers e configuração de segurança sem verificação de cargo ou departamento) são verificadas pelo ArchUnit no build.

Fluxo de um `POST /employees`:

```
HTTP -> cadeia do Spring Security
          | Bearer JWT (RS256): assinatura, emissor e expiração; sessão e conta conferidas no banco
          v
        EmployeeController (adapter.in.web)
          | Bean Validation no DTO: todos os erros de campo num único 400; repassa o usuário autenticado
          v
        RegisterEmployeeUseCase (porta de entrada) -> RegisterEmployeeService (application)
          | confere o departamento; EmployeeAccessPolicy.decideCreate (domain), com cargo e departamento
          | atuais do autor -> 403 se proibido; só então o e-mail duplicado (409); gera a funcional (até 10 tentativas)
          | Employee.register(...) aplica as invariantes (domain); cria a conta com o hash da senha temporária
          v
        EmployeeRepository / AccountRepository (portas de saída) -> adaptadores de persistência
          | JPA -> PostgreSQL (restrições únicas e versão para concorrência otimista)
          v
        201 + Location + corpo JSON com temporaryPassword + Cache-Control: no-store
Erros em qualquer ponto -> ApiExceptionHandler ou tratadores de segurança -> application/problem+json
```

## Decisões registradas
- **Spring Boot 3.5.16** ([ADR 0001](docs/adr/0001-spring-boot-3-5-16.md)): o desafio exige Spring Boot 3.x, e a 3.5.16 é a versão mais recente dessa linha. Risco: o suporte open source da linha 3.5 terminou em 30/06/2026, então novas falhas de segurança podem ficar sem correção open source. O ADR descreve o caminho de migração para a 4.x, que fica concentrado nos adaptadores e na infraestrutura.
- **Tokens no corpo da resposta, sem cookies nem CORS** ([ADR 0002](docs/adr/0002-tokens-no-corpo-da-resposta.md)): login e refresh devolvem os tokens no JSON; o access token vai no cabeçalho `Authorization`. Cookies, CORS e o armazenamento dos tokens no cliente serão decididos com o frontend.
- **Política de autorização pura no domínio e alcance da listagem como dado da consulta** ([ADR 0003](docs/adr/0003-politica-de-autorizacao-e-alcance-na-consulta.md)): as decisões sobre um registro e o filtro da listagem no PostgreSQL saem da mesma regra (`ListingScope`), aplicada antes da paginação; o Spring Security só autentica.
- **PostgreSQL 17:** o Flyway incluído no Spring Boot 3.5.16 suporta o PostgreSQL até a versão 17; por isso o Compose e os testes de integração usam `postgres:17-alpine`.
- Specs, design e tarefas: `docs/sdd/specs/`. Princípios do projeto: `docs/sdd/constitution.md`.

## Limitações conhecidas
- **HTTP sem TLS:** a aplicação não termina HTTPS. Com a porta publicada em todas as interfaces, tokens e senhas temporárias trafegam em texto na rede; fora do ambiente local, coloque um proxy com TLS na frente.
- **Entrega da senha temporária:** ela só aparece na resposta para quem cadastrou, reativou ou redefiniu; não há envio por e-mail nem outro canal. Se ela se perder, é preciso redefinir a senha de novo.
- **Auditoria sem expurgo:** os registros de auditoria nunca são apagados nem arquivados (não há política de retenção); a tabela cresce indefinidamente.
- **Auditoria sem bloqueio de alteração no banco:** a aplicação só insere registros, mas o banco não impede `UPDATE` nem `DELETE` nas tabelas de auditoria; quem tem acesso direto ao banco (hoje, um superusuário) pode alterá-las.
- **Dados pessoais na auditoria:** os registros guardam nomes e e-mails (valores anteriores e novos). Aqui os dados são fictícios; em uso real, isso exigiria uma política de privacidade e de acesso ao banco.
- **Perfil `demo` dentro da imagem:** o `application-demo.yaml` (com as senhas públicas) vai no JAR. Ativá-lo por engano num banco novo criaria as contas de demonstração; o aviso no log e a regra "só em banco vazio" reduzem o risco, mas não o eliminam.
- **Sessões e refresh tokens não são apagados:** os registros de sessões encerradas ou expiradas ficam no banco (não há limpeza agendada).
- **Sem limite de taxa** (rate limiting) no login e no refresh, e agora com a porta da aplicação publicada em todas as interfaces: qualquer máquina da rede pode tentar senhas. A proteção é o bloqueio da conta após 5 erros (que também permite bloquear de propósito a conta de outra pessoa por 15 minutos).
- **Enumeração de e-mail pelo 409:** quem tem permissão de cadastrar ou de alterar o e-mail de alguém recebe 409 quando o e-mail já existe, inclusive de funcionários que essa pessoa não vê (ou inativos). A política é verificada antes, então só quem já pode cadastrar ou editar consegue fazer essa pergunta.
- **Swagger UI e `/v3/api-docs` públicos:** a documentação da API é acessível sem token (permitido pela R002-22); ela descreve as rotas, mas não expõe dados.
- **Funcionários da Fase 2 sem conta:** bancos criados antes da spec 002 mantêm os funcionários antigos, mas eles não ganham conta (não há migração de dados); a reativação e a redefinição de senha deles respondem 500 (erro genérico, nada é gravado). Recrie o volume se precisar de um ambiente coerente (apaga todos os dados).
- **Funcionários cadastrados durante a spec 002:** a conta deles nasceu sem senha; o login responde 401 até que alguém com permissão redefina a senha (`POST /employees/{id}/password-reset`).
- **Spring Boot 3.5 sem suporte open source** desde 30/06/2026 (ver ADR 0001). Para uso real, a recomendação é migrar para a 4.x ou contratar suporte estendido.
- **Sem CD:** o CI só verifica e constrói a imagem; não há implantação nem publicação de imagem em registro.
- **Actions fixadas pela tag maior** (`actions/checkout@v7`, `actions/setup-java@v6`, `actions/upload-artifact@v7`), não pelo SHA do commit: uma nova versão dentro da mesma tag maior é usada automaticamente, sem revisão.
- **Sem verificação automática de vulnerabilidades** nas dependências (nem no CI).
- **Sem healthcheck do `app` no Compose:** o Compose só espera o healthcheck do banco; o `admin` depende do `app` apenas pela ordem de criação (a imagem JRE não traz `curl` nem `wget`). Enquanto a API sobe, o painel mostra a instância fora do ar e atualiza sozinho.
- **Actuator e painel sem bloqueio por tentativas nem limite de taxa:** a credencial técnica do Actuator e o login do painel do Spring Boot Admin aceitam tentativas ilimitadas. O painel fica só em `127.0.0.1`; a porta da API (e, com ela, o `/actuator`) fica em todas as interfaces.
- **Actuator e painel sem TLS:** a credencial técnica (HTTP Basic) e o login do painel trafegam em HTTP puro; fora do ambiente local, use um proxy com HTTPS.
- **Um único usuário no painel do Admin**, definido por variáveis de ambiente, sem perfis e sem integração com as contas da API.
- **Redirecionamento depois do login do painel não é restrito ao próprio painel:** o login aceita o parâmetro `redirectTo`, usado pela interface do Spring Boot Admin, com qualquer endereço. Um link preparado (`http://127.0.0.1:8081/login?redirectTo=<site externo>`) pode levar quem faz login de verdade a uma página falsa. O risco é baixo, porque o painel só escuta em `127.0.0.1`. Revisão de segurança da spec 006; não corrigido por decisão do usuário (01/12/2026).
- **Registro manual de instâncias pelo painel não foi bloqueado:** quem está logado no painel pode registrar uma instância com o nome `user-api` (`POST /instances` da API do Admin), e o Admin passa a enviar a credencial técnica e a fazer requisições para o endereço informado. A API usa só o registro estático, mas o caminho manual continua aberto. Quem tem o login do painel normalmente também tem o `.env`. Revisão de segurança da spec 006; não corrigido por decisão do usuário (01/12/2026).
- **Custo do `/actuator/health` público:** qualquer `Authorization: Basic` enviado ao health público executa um BCrypt, mesmo quando a credencial é ignorada. Com o banco fora do ar, cada chamada fica presa cerca de 30 segundos (espera do pool de conexões). Sem limite de taxa, poucas requisições bastam para gastar CPU ou ocupar as threads do servidor.
- **Sem meta do JaCoCo no `admin-server`:** ele só tem configuração (segurança e registro da API), sem regra de negócio; os testes de login, CSRF e subida rodam no `verify` do Admin, mas sem meta de cobertura.
- **Spring Boot Admin 3.5.11 e Spring Cloud 2025.0.3 na mesma janela de suporte do Boot 3.5:** a linha 2025.0 do Spring Cloud já aparece como fora de suporte na página oficial (continua compatível com o Boot 3.5). Migrar para o Boot 4.x exige migrar também o Admin (linha 4.x) e o Spring Cloud.
- **Usuário do banco:** a aplicação se conecta com o usuário criado pela imagem do PostgreSQL (`POSTGRES_USER`), que é superusuário. Um usuário dedicado, com privilégios mínimos, não foi feito (mudaria a inicialização do banco e exigiria recriar os volumes).
- **Tamanho do corpo da requisição:** não há limite próprio configurado além dos padrões do servidor embutido.
- **Caracteres invisíveis no nome:** caracteres de formatação (`\p{Cf}`) e os separadores U+2028/U+2029 são aceitos no `name`, e o banco não tem `CHECK` para o nome (os caracteres de controle continuam recusados).
- **Ordem das validações:** no caso de uso, nome e cargo são validados depois das consultas de departamento e e-mail ao banco (na entrada HTTP, o Bean Validation já recusa esses casos antes).
- **Log de colisões de unicidade:** em cadastros simultâneos com o mesmo e-mail, o Hibernate registra uma linha `ERROR` com o nome da restrição (`uk_employees_email`). Ela foi mantida para dar visibilidade a erros SQL reais e não contém o e-mail (o driver está com `logServerErrorDetail=false`).
- **Volumes locais antigos:** um nome com caractere de controle gravado por uma versão anterior às correções de 29/11/2026 deixa de ser lido. Se isso acontecer num ambiente local, recrie o volume do banco (`docker compose down -v` apaga todos os dados).
- **Buscas "contém"** (`name`, `email`) não usam índice; aceitável para o volume esperado.
- **Imagem Docker:** os testes não rodam no build da imagem (`-DskipTests`); eles rodam no `.\mvnw.cmd verify`.

## Uso de IA
Este projeto foi desenvolvido com apoio de IA generativa (Claude Code), com aprovação humana explícita para specs, planos, commits e ações sensíveis. Os commits feitos com auxílio da IA indicam isso na mensagem. O registro detalhado do que a IA fez, do que foi aceito, mudado ou rejeitado e das limitações encontradas está em [`AI_USAGE.md`](AI_USAGE.md).
