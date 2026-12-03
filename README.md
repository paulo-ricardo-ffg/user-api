# user-api

API REST para cadastro e gestão de colaboradores, com autenticação JWT, autorização por cargo/departamento, auditoria e painel Spring Boot Admin.

> Projeto de desafio técnico. Os dados e credenciais deste documento são fictícios. A aplicação usa HTTP sem TLS; para qualquer ambiente fora do desenvolvimento local, coloque-a atrás de um proxy HTTPS.

## Início rápido com Docker

### Pré-requisitos

- Docker Desktop em execução;
- Git;
- JDK 21 apenas para executar a aplicação fora do Docker ou rodar comandos Maven localmente.

O projeto inclui o Maven Wrapper (`mvnw.cmd`), portanto não é necessário instalar Maven. Os exemplos abaixo usam PowerShell 5.1; nesse ambiente, use `curl.exe` em vez de `curl`.

### 1. Configurar o ambiente

```powershell
git clone <url-do-repositorio> user-api
Set-Location user-api
Copy-Item .env.example .env
notepad .env
```

No `.env`, defina pelo menos:

- `DB_USERNAME` e `DB_PASSWORD` (usuário e senha do PostgreSQL, usados pelo banco e pela API);
- `APP_SECURITY_JWT_PRIVATE_KEY`;
- `APP_SECURITY_ADMIN_INITIAL_PASSWORD`;
- `ADMIN_SERVER_USERNAME` e `ADMIN_SERVER_PASSWORD`;
- `APP_SECURITY_ACTUATOR_USERNAME` e `APP_SECURITY_ACTUATOR_PASSWORD`.

As senhas devem ter de 12 a 64 caracteres e no máximo 72 bytes em UTF-8. Usuários não podem conter `::`. O `.env` é ignorado pelo Git: nunca o versione.

### 2. Gerar a chave JWT

A aplicação exige uma chave RSA privada PKCS#8, em base64 e em uma única linha. O exemplo abaixo usa o OpenSSL do Git for Windows e grava a chave fora do projeto:

```powershell
$keyDir = Join-Path $env:USERPROFILE 'userapi-keys'
New-Item -ItemType Directory -Force $keyDir | Out-Null
$openssl = 'C:\Program Files\Git\usr\bin\openssl.exe'
& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -outform DER -out (Join-Path $keyDir 'jwt-private.der')
$key = [Convert]::ToBase64String([IO.File]::ReadAllBytes((Join-Path $keyDir 'jwt-private.der')))

$lines = Get-Content .env -Encoding UTF8 | ForEach-Object {
  if ($_ -like 'APP_SECURITY_JWT_PRIVATE_KEY=*') { "APP_SECURITY_JWT_PRIVATE_KEY=$key" } else { $_ }
}
[IO.File]::WriteAllLines((Join-Path (Get-Location) '.env'), $lines)
Remove-Variable key
```

Se o OpenSSL não estiver nesse caminho, use o `openssl.exe` disponível no seu Git for Windows ou gere a chave com outra ferramenta compatível.

### 3. Subir a aplicação

```powershell
docker compose up --build
```

Serviços disponíveis:

| Serviço | Endereço padrão | Observação |
|---|---|---|
| API | http://localhost:8080 | Porta configurável por `APP_PORT`; publicada em todas as interfaces |
| Swagger UI | http://localhost:8080/swagger-ui/index.html | Documentação OpenAPI pública |
| Admin | http://127.0.0.1:8081 | Login próprio; porta configurável por `ADMIN_PORT` |
| PostgreSQL | `127.0.0.1:5432` | Porta configurável por `DB_HOST_PORT` |

Na primeira inicialização, o Flyway cria o schema e a aplicação cria um `ADMIN` com funcional aleatória. Consulte o funcional no log:

```powershell
docker compose logs app | Select-String 'Primeiro ADMIN criado'
```

Faça login em `POST /auth/login` usando esse funcional e `APP_SECURITY_ADMIN_INITIAL_PASSWORD`. Como a senha inicial é temporária, troque-a em `POST /auth/change-password` e faça login novamente.

Para parar sem apagar dados:

```powershell
docker compose down
```

`docker compose down -v` remove o volume do PostgreSQL e apaga todos os dados. Use-o somente para recriar um ambiente limpo.

## Executar localmente com PostgreSQL no Docker

Essa opção roda apenas o banco em container e a API no JDK local.

```powershell
docker compose up -d db

# Use os mesmos valores de DB_USERNAME e DB_PASSWORD do .env.
$env:DB_USERNAME = 'userapi_local'
$env:DB_PASSWORD = 'local-fake-pass-123'
$keyFile = Join-Path $env:USERPROFILE 'userapi-keys\jwt-private.der'
$env:APP_SECURITY_JWT_PRIVATE_KEY = [Convert]::ToBase64String([IO.File]::ReadAllBytes($keyFile))
$env:APP_SECURITY_ADMIN_INITIAL_PASSWORD = (Get-Credential -UserName 'admin' -Message 'Senha inicial do ADMIN').GetNetworkCredential().Password

.\mvnw.cmd spring-boot:run
```

O `DB_URL` padrão é `jdbc:postgresql://localhost:5432/user_api`. Se você alterou `DB_HOST_PORT` ou `POSTGRES_DB`, defina também `$env:DB_URL`.

As variáveis `$env:` valem apenas para a sessão atual do PowerShell.

## Configuração

Os valores padrão e os marcadores estão em [`.env.example`](.env.example). As principais variáveis são:

| Variável | Obrigatória | Padrão | Finalidade |
|---|---:|---|---|
| `DB_USERNAME` | Sim | — | Usuário do PostgreSQL (banco e API) |
| `DB_PASSWORD` | Sim | — | Senha do PostgreSQL (banco e API) |
| `POSTGRES_DB` | Não | `user_api` | Nome do banco |
| `APP_SECURITY_JWT_PRIVATE_KEY` | Sim | — | Chave RSA privada PKCS#8 em base64 |
| `APP_SECURITY_ADMIN_INITIAL_PASSWORD` | Sem ADMIN | — | Senha inicial do primeiro administrador |
| `APP_PORT` | Não | `8080` | Porta da API no host |
| `DB_HOST_PORT` | Não | `5432` | Porta do banco no host |
| `APP_EMPLOYEE_EMAIL_DOMAIN` | Não | `itau-unibanco.com.br` | Domínio aceito nos e-mails |
| `ADMIN_SERVER_USERNAME/PASSWORD` | Sim no Compose | — | Login do painel Admin |
| `APP_SECURITY_ACTUATOR_USERNAME/PASSWORD` | Sim no Compose | — | Credencial técnica usada pelo painel |
| `ADMIN_PORT` | Não | `8081` | Porta do painel no host |

## API

Todas as rotas de `/employees` exigem `Authorization: Bearer <accessToken>`. O Swagger e os endpoints de autenticação são públicos.

### Autenticação

| Método | Rota | Acesso | Descrição |
|---|---|---|---|
| `POST` | `/auth/login` | Público | Obtém access token e refresh token |
| `POST` | `/auth/refresh` | Público | Rotaciona o refresh token |
| `POST` | `/auth/logout` | Bearer | Encerra a sessão |
| `POST` | `/auth/change-password` | Bearer | Troca a senha e encerra as sessões |

Exemplo de login:

```powershell
$base = 'http://localhost:8080'
$body = @{ id = '123456789'; password = 'senha-de-desenvolvimento' } | ConvertTo-Json
$login = Invoke-RestMethod "$base/auth/login" -Method Post -ContentType 'application/json' -Body $body
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
Invoke-RestMethod "$base/employees" -Headers $headers
```

Access tokens duram 15 minutos; a sessão dura 4 horas e o refresh token é rotativo. A conta é bloqueada por 15 minutos após cinco falhas consecutivas de senha.

### Colaboradores

| Método | Rota | Descrição |
|---|---|---|
| `GET` | `/employees` | Lista colaboradores ativos, com filtros e paginação |
| `POST` | `/employees` | Cadastra colaborador e retorna senha temporária |
| `GET` | `/employees/{id}` | Consulta um colaborador |
| `PATCH` | `/employees/{id}` | Altera parcialmente um colaborador |
| `DELETE` | `/employees/{id}` | Exclusão lógica (`INACTIVE`) |
| `POST` | `/employees/{id}/reactivate` | Reativa colaborador e gera senha temporária |
| `POST` | `/employees/{id}/password-reset` | Redefine a senha e gera senha temporária |

A senha temporária aparece somente na resposta da operação que a gera. Entregue-a por canal seguro e obrigue o primeiro acesso a trocar a senha.

### Permissões resumidas

- `TEAM_MEMBER`: consulta somente o próprio registro.
- `COORD`: consulta e gerencia membros de equipe do próprio departamento.
- `MANAGER`: gerencia membros e coordenadores de qualquer departamento, mas não outros gerentes.
- `ADMIN`: acesso administrativo completo aos colaboradores.

As operações não autorizadas retornam `403`; recursos fora do escopo de visualização retornam `404` para evitar enumeração. Respostas de erro usam `application/problem+json`.

## Desenvolvimento e qualidade

```powershell
# Testes unitários, web e ArchUnit; não exige Docker
.\mvnw.cmd test

# Build completo, testes de integração com Testcontainers e cobertura JaCoCo
# Exige Docker Desktop em execução
.\mvnw.cmd verify

# Empacotar e executar o JAR
.\mvnw.cmd package
java -jar target\user-api-0.0.1-SNAPSHOT.jar
```

Os relatórios de testes ficam em `target/surefire-reports` e `target/failsafe-reports`; o relatório HTML de cobertura fica em `target/site/jacoco`. O CI está em [`.github/workflows/ci.yml`](.github/workflows/ci.yml).

## Demo e monitoramento

O perfil demo cria dados e credenciais públicas de demonstração em um banco separado. Não o use em produção:

```powershell
docker compose -p userapi-demo -f docker-compose.yml -f docker-compose.demo.yml up --build -d
docker compose -p userapi-demo logs app | Select-String 'Demo:'
```

O Spring Boot Admin monitora a API em `http://127.0.0.1:8081`. O endpoint público `/actuator/health` informa o status; os demais endpoints do Actuator exigem a credencial técnica configurada no `.env`.

## Estrutura e documentação detalhada

O projeto usa DDD e arquitetura hexagonal em um único módulo Maven. O domínio não depende do Spring; adaptadores web, persistência e segurança ficam separados das regras de negócio.

- [`docs/sdd/`](docs/sdd/): especificações e requisitos;
- [`docs/adr/`](docs/adr/): decisões arquiteturais;
- [`HELP.md`](HELP.md): referências do Spring Initializr;
- [`AI_USAGE.md`](AI_USAGE.md): registro do uso de IA no desenvolvimento;
- [`admin-server/`](admin-server/): projeto separado do Spring Boot Admin.

Limitações de segurança, operação e manutenção devem ser tratadas como documentação técnica em `docs/`, acompanhando a decisão ou a especificação correspondente, em vez de crescerem neste guia de entrada.
