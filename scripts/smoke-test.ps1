<#
.SYNOPSIS
    Teste de fumaça das specs 001 (T22), 002 (T26) e 003 (T22) contra a aplicação completa no Docker Compose.

.DESCRIPTION
    Sobe db + app com "docker compose up --build -d", espera a aplicação responder e verifica os
    critérios que dependem do ambiente real.

    Spec 001: Flyway (R001-13), departamentos (R001-06 CA-03), cadastro (R001-08), paginação,
    ordenação e filtros no banco (R001-09, R001-10), exclusão lógica (R001-11), unicidade do e-mail
    inclusive em cadastros simultâneos (R001-05), OpenAPI (R001-14), usuário não root e porta do
    banco só em 127.0.0.1 (R001-15), 404 e 405 em português (R001-12 CA-03) e ausência de e-mails
    nos logs.

    Spec 002: funcional do primeiro ADMIN lida no log (R002-21), login, troca de senha obrigatória
    (403 em /employees antes da troca, R002-19), troca de senha e novo login (R002-16), Bearer em
    todas as chamadas de /employees (R002-22), refresh com rotação e reutilização (R002-10, R002-12),
    logout (R002-15), ausência de Set-Cookie e de senhas, tokens e hashes nos logs (R002-24).

    Spec 003: senha temporária no POST (R003-07, uma única vez, Cache-Control: no-store), login de
    funcionários com troca obrigatória (R003-14), GET por id (R003-05), alcance da listagem
    (R003-04), 404/403 da política para COORD, TEAM_MEMBER e MANAGER (R003-02, R003-06, R003-09 a
    R003-11, R003-19), PATCH (R003-08, R003-10), reativação (R003-12), redefinição de senha com
    revogação das sessões do alvo (R003-13), mudança de cargo com token antigo (R003-15), ADMIN fora
    de /employees (R003-16) e porta da aplicação em todas as interfaces (R003-20).
    As senhas temporárias lidas das respostas nunca são impressas; entram na busca nos logs.

    Credenciais do banco: o script NÃO tem valor embutido. Exige POSTGRES_USER e POSTGRES_PASSWORD no
    ambiente da sessão (valores fictícios). Não lê nem cria o arquivo .env.

    Segredos da autenticação: o script gera a cada execução, só em memória, uma chave RSA de 3072 bits
    (CNG efêmera, nenhum arquivo é gravado), senhas aleatórias para o ADMIN e, por exigência do Compose
    (spec 006), a credencial técnica do Actuator e o login do painel do Spring Boot Admin (o serviço admin
    também sobe; a fumaça não o verifica). Nenhum desses valores é impresso. Eles são passados ao Compose por variáveis de ambiente do processo e, no fim, as
    variáveis voltam aos valores anteriores à execução.

    Exige um ambiente do zero: se o volume "<projeto>_db-data" já existir, o script para sem
    apagar nada (apagar volume é ação destrutiva e exige aprovação).

    No fim, executa "docker compose -p <projeto> down" SEM -v (o volume é preservado), a menos que
    -KeepRunning seja informado.

.EXAMPLE
    $env:POSTGRES_USER='smoke_user'; $env:POSTGRES_PASSWORD='smoke-fake-pass-123'
    $env:APP_PORT='18080'; $env:DB_HOST_PORT='15432'
    .\scripts\smoke-test.ps1 -ProjectName userapi-smoke
#>
[CmdletBinding()]
param(
    [string]$ProjectName = 'userapi-smoke',
    [int]$StartupTimeoutSeconds = 180,
    [switch]$KeepRunning
)

$ErrorActionPreference = 'Continue'
$ProgressPreference = 'SilentlyContinue'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

# ---------------------------------------------------------------- configuração
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$ComposeFile = Join-Path $RepoRoot 'docker-compose.yml'

if ([string]::IsNullOrWhiteSpace($env:POSTGRES_USER) -or [string]::IsNullOrWhiteSpace($env:POSTGRES_PASSWORD)) {
    Write-Host 'ERRO: defina POSTGRES_USER e POSTGRES_PASSWORD no ambiente da sessão (valores fictícios).'
    exit 2
}
# Valores não sensíveis: padrão explícito no processo para não depender de um .env eventual.
if ([string]::IsNullOrWhiteSpace($env:POSTGRES_DB)) { $env:POSTGRES_DB = 'user_api' }
if ([string]::IsNullOrWhiteSpace($env:APP_EMPLOYEE_EMAIL_DOMAIN)) { $env:APP_EMPLOYEE_EMAIL_DOMAIN = 'itau-unibanco.com.br' }
if ([string]::IsNullOrWhiteSpace($env:APP_PORT)) { $env:APP_PORT = '8080' }
if ([string]::IsNullOrWhiteSpace($env:DB_HOST_PORT)) { $env:DB_HOST_PORT = '5432' }
if ([string]::IsNullOrWhiteSpace($env:ADMIN_PORT)) { $env:ADMIN_PORT = '8081' }

$Domain = $env:APP_EMPLOYEE_EMAIL_DOMAIN
$BaseUrl = "http://localhost:$($env:APP_PORT)"
$VolumeName = "${ProjectName}_db-data"

Add-Type -AssemblyName System.Net.Http

# ---------------------------------------------------------------- utilitários
$script:Ok = 0
$script:Fail = 0
$script:Failures = New-Object System.Collections.Generic.List[string]
# Valores que nunca podem aparecer nos logs (senhas, tokens, chave). Nunca são impressos.
$script:Secrets = New-Object System.Collections.Generic.List[string]
# Sessão atual usada nas chamadas de /employees: Access, Refresh, ExpiresAt.
$script:Auth = $null
$script:SetCookieSeen = New-Object System.Collections.Generic.List[string]
$script:ResponseCount = 0

function Write-Check {
    param([string]$Item, [string]$Description, [bool]$Passed, [string]$Detail)
    if ($Passed) {
        $script:Ok++
        Write-Host ("[OK]     {0} {1} -> {2}" -f $Item, $Description, $Detail)
    } else {
        $script:Fail++
        $script:Failures.Add("$Item $Description -> $Detail")
        Write-Host ("[FALHA]  {0} {1} -> {2}" -f $Item, $Description, $Detail)
    }
}

function Write-Section {
    param([string]$Title)
    Write-Host ''
    Write-Host "=== $Title ==="
}

function Invoke-Compose {
    param([string[]]$Arguments)
    & docker compose -p $ProjectName -f $ComposeFile --project-directory $RepoRoot @Arguments
}

function Invoke-Psql {
    param([string]$Sql, [switch]$Formatted)
    # -At (sem alinhamento, só tuplas) para consultas; -Formatted mantém rodapés como "Indexes:" do \d.
    $modeArgs = if ($Formatted) { @('-P', 'pager=off') } else { @('-At') }
    $out = Invoke-Compose -Arguments (@('exec', '-T', 'db', 'psql', '-U', $env:POSTGRES_USER, '-d', $env:POSTGRES_DB) + $modeArgs + @('-c', $Sql))
    # Vírgula: impede que o PowerShell desenrole um array de um elemento em escalar.
    return , @($out | ForEach-Object { "$_" })
}

function Read-StreamUtf8 {
    param([System.IO.Stream]$Stream)
    if ($null -eq $Stream) { return '' }
    $reader = New-Object System.IO.StreamReader($Stream, [System.Text.Encoding]::UTF8)
    try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
}

function New-RandomSecret {
    # Senha fictícia aleatória (letras e dígitos, ASCII): dentro das regras do R002-18 (12 a 64 caracteres).
    param([int]$Length = 24)
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
    $bytes = New-Object byte[] $Length
    $rng = New-Object System.Security.Cryptography.RNGCryptoServiceProvider
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $chars = foreach ($b in $bytes) { $alphabet[$b % $alphabet.Length] }
    return (-join $chars)
}

function New-EphemeralRsaPkcs8Base64 {
    # Chave RSA só em memória (CNG efêmera: nome nulo; [NullString] evita que o PowerShell troque $null por "",
    # o que criaria uma chave persistida no perfil do usuário).
    param([int]$Bits = 3072)
    $p = New-Object System.Security.Cryptography.CngKeyCreationParameters
    $p.ExportPolicy = [System.Security.Cryptography.CngExportPolicies]::AllowPlaintextExport
    $p.Parameters.Add((New-Object System.Security.Cryptography.CngProperty('Length', [BitConverter]::GetBytes($Bits), [System.Security.Cryptography.CngPropertyOptions]::None)))
    $key = [System.Security.Cryptography.CngKey]::Create([System.Security.Cryptography.CngAlgorithm]::Rsa, [NullString]::Value, $p)
    try {
        return [pscustomobject]@{
            Base64    = [Convert]::ToBase64String($key.Export([System.Security.Cryptography.CngKeyBlobFormat]::Pkcs8PrivateBlob))
            Ephemeral = $key.IsEphemeral
            Bits      = $key.KeySize
        }
    } finally { $key.Dispose() }
}

function Invoke-SmokeHttp {
    param(
        [string]$Method,
        [string]$Path,
        [object]$JsonBody = $null,
        # Sem Authorization (rotas públicas e casos de 401).
        [switch]$NoAuth,
        # Token explícito (por exemplo, um token antigo que deve ser recusado).
        [string]$BearerToken = $null
    )
    $uri = if ($Path -match '^https?://') { $Path } else { "$BaseUrl$Path" }
    $headers = @{ Accept = 'application/json, application/problem+json' }
    if (-not [string]::IsNullOrEmpty($BearerToken)) {
        $headers.Authorization = "Bearer $BearerToken"
    } elseif (-not $NoAuth -and $null -ne $script:Auth) {
        Update-AccessTokenIfNeeded
        $headers.Authorization = "Bearer $($script:Auth.Access)"
    }
    $params = @{ Uri = $uri; Method = $Method; UseBasicParsing = $true; Headers = $headers }
    if ($null -ne $JsonBody) {
        $json = if ($JsonBody -is [string]) { $JsonBody } else { $JsonBody | ConvertTo-Json -Compress }
        $params.Body = [System.Text.Encoding]::UTF8.GetBytes($json)
        $params.ContentType = 'application/json; charset=utf-8'
    }
    $result = [ordered]@{ Status = 0; Headers = @{}; Body = ''; FinalUri = $uri }
    try {
        $resp = Invoke-WebRequest @params
        $result.Status = [int]$resp.StatusCode
        foreach ($k in $resp.Headers.Keys) { $result.Headers[$k] = [string]$resp.Headers[$k] }
        $result.Body = [System.Text.Encoding]::UTF8.GetString($resp.RawContentStream.ToArray())
        if ($null -ne $resp.BaseResponse -and $null -ne $resp.BaseResponse.ResponseUri) {
            $result.FinalUri = $resp.BaseResponse.ResponseUri.AbsoluteUri
        }
    } catch [System.Net.WebException] {
        $errResp = $_.Exception.Response
        if ($null -eq $errResp) {
            $result.Status = -1
            $result.Body = $_.Exception.Message
        } else {
            $result.Status = [int]$errResp.StatusCode
            foreach ($k in $errResp.Headers.AllKeys) { $result.Headers[$k] = [string]$errResp.Headers[$k] }
            $result.Body = Read-StreamUtf8 -Stream $errResp.GetResponseStream()
            # O PowerShell 5.1 às vezes já consumiu o stream de erro (respostas com Content-Length, como os
            # 401/403 da cadeia de segurança) e guardou o corpo em ErrorDetails.Message.
            if ([string]::IsNullOrEmpty($result.Body) -and $null -ne $_.ErrorDetails -and -not [string]::IsNullOrEmpty($_.ErrorDetails.Message)) {
                $result.Body = $_.ErrorDetails.Message
            }
        }
    } catch {
        $result.Status = -1
        $result.Body = $_.Exception.Message
    }
    if ($result.Status -gt 0) {
        $script:ResponseCount++
        if ($result.Headers.ContainsKey('Set-Cookie')) { $script:SetCookieSeen.Add("$Method $Path") }
    }
    return [pscustomobject]$result
}

function Get-ProblemSummary {
    # Resumo seguro de uma resposta (nunca imprime tokens): status, Content-Type, title e detail.
    param([object]$Response)
    $title = ''; $detail = ''
    if ($Response.Headers['Content-Type'] -like 'application/problem+json*') {
        try { $p = $Response.Body | ConvertFrom-Json; $title = $p.title; $detail = $p.detail } catch { }
    }
    return "status $($Response.Status), Content-Type $($Response.Headers['Content-Type']), title '$title', detail '$detail'"
}

function Test-Problem {
    param([object]$Response, [int]$Status)
    return ($Response.Status -eq $Status) -and ($Response.Headers['Content-Type'] -like 'application/problem+json*')
}

function Read-TokenResponse {
    # Converte o corpo de um 200 de login/refresh e registra os tokens como segredos (para a busca nos logs).
    param([object]$Response)
    $t = $Response.Body | ConvertFrom-Json
    if ($t.accessToken) { $script:Secrets.Add([string]$t.accessToken) }
    if ($t.refreshToken) { $script:Secrets.Add([string]$t.refreshToken) }
    return $t
}

function Set-CurrentAuth {
    param([object]$Token)
    $script:Auth = [pscustomobject]@{
        Access    = [string]$Token.accessToken
        Refresh   = [string]$Token.refreshToken
        ExpiresAt = (Get-Date).AddSeconds([int]$Token.expiresIn)
    }
}

function Update-AccessTokenIfNeeded {
    # O access token dura no máximo 15 minutos; se faltar pouco, renova pelo refresh (rotação).
    if ($null -eq $script:Auth) { return }
    if (($script:Auth.ExpiresAt - (Get-Date)).TotalSeconds -gt 90) { return }
    $r = Invoke-SmokeHttp -Method POST -Path '/auth/refresh' -JsonBody @{ refreshToken = $script:Auth.Refresh } -NoAuth
    if ($r.Status -eq 200) {
        Set-CurrentAuth (Read-TokenResponse $r)
        Write-Host '         (access token perto de expirar: renovado por POST /auth/refresh)'
    } else {
        Write-Host "         renovação automática do access token falhou: $(Get-ProblemSummary $r)"
    }
}

function ConvertFrom-JsonArray {
    param([string]$Json)
    if ([string]::IsNullOrWhiteSpace($Json)) { return , @() }
    $parsed = $Json | ConvertFrom-Json
    # Vírgula: impede que o PowerShell desenrole um array de um elemento em escalar.
    return , @($parsed | ForEach-Object { $_ })
}

function Get-LinkMap {
    param([string]$LinkHeader)
    $map = @{}
    if ($null -eq $LinkHeader) { return $map }
    foreach ($m in [regex]::Matches($LinkHeader, '<([^>]*)>\s*;\s*rel="([^"]+)"')) {
        $map[$m.Groups[2].Value] = $m.Groups[1].Value
    }
    return $map
}

function Test-SortedByNameThenId {
    param([object[]]$Items)
    for ($i = 1; $i -lt $Items.Count; $i++) {
        $a = $Items[$i - 1]; $b = $Items[$i]
        $c = [string]::CompareOrdinal($a.name.ToLowerInvariant(), $b.name.ToLowerInvariant())
        if ($c -gt 0) { return "fora de ordem na posição $i ('$($a.name)' > '$($b.name)')" }
        if ($c -eq 0 -and [string]::CompareOrdinal($a.id, $b.id) -ge 0) {
            return "desempate por funcional falhou na posição $i ($($a.name): $($a.id) >= $($b.id))"
        }
    }
    return $null
}

function New-EmployeeBody {
    param([string]$Name, [string]$Email, [string]$Department, [string]$Role)
    return [ordered]@{ name = $Name; email = $Email; department = $Department; role = $Role }
}

function Read-EmployeeWithPassword {
    # Converte o corpo de um 201/200 com senha temporária (spec 003) e registra a senha como segredo.
    # Devolve o registro e a senha separados; a senha nunca é impressa.
    param([object]$Response)
    $e = $Response.Body | ConvertFrom-Json
    $temporary = [string]$e.temporaryPassword
    if (-not [string]::IsNullOrEmpty($temporary)) { $script:Secrets.Add($temporary) }
    return [pscustomobject]@{
        id = [string]$e.id; name = $e.name; email = $e.email; department = $e.department; role = $e.role; status = $e.status
        TemporaryPassword = $temporary
        Fields = @($e.PSObject.Properties.Name)
    }
}

function Format-EmployeeSafe {
    # Resumo do registro para o log do script, sem a senha temporária.
    param([object]$Employee)
    return "id $($Employee.id), $($Employee.role), $($Employee.department), $($Employee.status)"
}

function Test-TemporaryPasswordFormat {
    # Decisão interna da spec 003: 20 caracteres alfanuméricos ASCII (dentro do R002-18).
    param([string]$Password)
    return (-not [string]::IsNullOrEmpty($Password)) -and ($Password -cmatch '^[A-Za-z0-9]{20}$')
}

function New-EmployeeSession {
    # Primeiro acesso de um funcionário (R003-07 CA-03, R003-14): login com a senha temporária -> 200 com troca
    # obrigatória -> 403 em /employees -> troca de senha -> novo login sem troca. Devolve os tokens finais.
    param([string]$Item, [string]$Label, [string]$Id, [string]$TemporaryPassword)
    $first = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $Id; password = $TemporaryPassword } -NoAuth
    $ft = $null
    if ($first.Status -eq 200) { $ft = Read-TokenResponse $first }
    Write-Check $Item "$Label faz login com a senha temporária -> 200 e passwordChangeRequired=true (R003-07 CA-03, R003-14 CA-01)" (($null -ne $ft) -and ($ft.passwordChangeRequired -eq $true)) $(if ($ft) { "status 200, passwordChangeRequired $($ft.passwordChangeRequired) (tokens não exibidos)" } else { Get-ProblemSummary $first })
    if ($null -eq $ft) { return $null }
    $selfForced = Invoke-SmokeHttp -Method GET -Path "/employees/$Id" -BearerToken $ft.accessToken
    Write-Check $Item "$Label com troca pendente: GET da própria funcional -> 403 de troca obrigatória (R003-05 CA-05)" ((Test-Problem $selfForced 403) -and ($selfForced.Body -match 'troca de senha')) (Get-ProblemSummary $selfForced)
    $chosen = New-RandomSecret -Length 22
    $script:Secrets.Add($chosen)
    $ch = Invoke-SmokeHttp -Method POST -Path '/auth/change-password' -BearerToken $ft.accessToken -JsonBody @{ currentPassword = $TemporaryPassword; newPassword = $chosen }
    $second = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $Id; password = $chosen } -NoAuth
    $st = $null
    if ($second.Status -eq 200) { $st = Read-TokenResponse $second }
    Write-Check $Item "$Label troca a senha (204) e entra de novo sem troca pendente (R003-14 CA-02)" (($ch.Status -eq 204) -and ($null -ne $st) -and ($st.passwordChangeRequired -eq $false)) "troca: status $($ch.Status); novo login: status $($second.Status)"
    return $st
}

# ---------------------------------------------------------------- segredos da execução
# Guardados para restaurar no fim: o script não deixa valores próprios na sessão de quem o chamou.
$previousJwtKey = $env:APP_SECURITY_JWT_PRIVATE_KEY
$previousAdminPassword = $env:APP_SECURITY_ADMIN_INITIAL_PASSWORD
$previousIssuer = $env:APP_SECURITY_JWT_ISSUER
# Spec 006 (Dúvida D4 = A): o Compose exige as credenciais do Actuator e do painel do Admin (:?). O script as define
# só em memória, com valores fictícios desta execução, e as restaura no fim; nenhuma verificação nova.
$previousActuatorUser = $env:APP_SECURITY_ACTUATOR_USERNAME
$previousActuatorSecret = $env:APP_SECURITY_ACTUATOR_PASSWORD
$previousAdminUiUser = $env:ADMIN_SERVER_USERNAME
$previousAdminUiSecret = $env:ADMIN_SERVER_PASSWORD

$jwtKey = New-EphemeralRsaPkcs8Base64 -Bits 3072
$initialPassword = New-RandomSecret -Length 24
$newPassword = New-RandomSecret -Length 28
# Senha errada para os casos de falha: aleatória e diferente das outras duas.
$wrongPassword = New-RandomSecret -Length 20
$script:Secrets.Add($jwtKey.Base64)
$script:Secrets.Add($initialPassword)
$script:Secrets.Add($newPassword)
$script:Secrets.Add($wrongPassword)
$env:APP_SECURITY_JWT_PRIVATE_KEY = $jwtKey.Base64
$env:APP_SECURITY_ADMIN_INITIAL_PASSWORD = $initialPassword
$env:APP_SECURITY_JWT_ISSUER = 'user-api'
$actuatorSecret = New-RandomSecret -Length 24
$adminUiSecret = New-RandomSecret -Length 24
$script:Secrets.Add($actuatorSecret)
$script:Secrets.Add($adminUiSecret)
$env:APP_SECURITY_ACTUATOR_USERNAME = 'smoke-actuator'
$env:APP_SECURITY_ACTUATOR_PASSWORD = $actuatorSecret
$env:ADMIN_SERVER_USERNAME = 'smoke-painel'
$env:ADMIN_SERVER_PASSWORD = $adminUiSecret

# ---------------------------------------------------------------- execução
$exitCode = 0
$composeStarted = $false
$rounds = 5
try {
    Write-Host "Fumaça specs 001 (T22), 002 (T26) e 003 (T22) - projeto Compose: $ProjectName"
    Write-Host "Aplicação: $BaseUrl | banco no host: 127.0.0.1:$($env:DB_HOST_PORT) | domínio: $Domain"
    Write-Host "Credenciais do banco: lidas do ambiente da sessão (valores não exibidos)."
    Write-Host "Chave do JWT e senhas do ADMIN: geradas em memória nesta execução (valores não exibidos)."

    # ---- Pré-condição: ambiente do zero
    Write-Section 'Pré-condição'
    & docker volume inspect $VolumeName *> $null
    $volumeExists = ($LASTEXITCODE -eq 0)
    Write-Check '0.' "volume $VolumeName não existe antes da subida (banco do zero)" (-not $volumeExists) $(if ($volumeExists) { 'volume já existe; remova-o com aprovação ou use outro -ProjectName' } else { 'inexistente' })
    if ($volumeExists) { throw 'Ambiente não está do zero; nada foi alterado.' }
    Write-Check '0.' 'chave RSA do JWT gerada só em memória (CNG efêmera, sem arquivo)' (($jwtKey.Ephemeral) -and ($jwtKey.Bits -eq 3072)) "efêmera: $($jwtKey.Ephemeral), bits: $($jwtKey.Bits)"

    # ---- 1. Subida
    Write-Section '1. docker compose up --build -d'
    Write-Host "Comando: docker compose -p $ProjectName up --build -d"
    $composeStarted = $true
    Invoke-Compose -Arguments @('up', '--build', '-d')
    $upExit = $LASTEXITCODE
    Write-Check '1.' 'docker compose up --build -d terminou com código 0' ($upExit -eq 0) "código $upExit"
    if ($upExit -ne 0) { throw 'Falha na subida do Compose.' }

    $running = @(Invoke-Compose -Arguments @('ps', '--status', 'running', '--services'))
    Write-Check '1.' 'serviços db e app em execução' (($running -contains 'db') -and ($running -contains 'app')) ("em execução: " + ($running -join ', '))

    # Pronta = GET /employees sem token responde 401 E o log já traz a criação do primeiro ADMIN
    # (o ApplicationRunner roda depois que o Tomcat já aceita conexões).
    $deadline = (Get-Date).AddSeconds($StartupTimeoutSeconds)
    $ready = $null
    $adminId = $null
    $started = Get-Date
    while ((Get-Date) -lt $deadline) {
        $probe = Invoke-SmokeHttp -Method GET -Path '/employees' -NoAuth
        if ($probe.Status -eq 401) {
            $logNow = (Invoke-Compose -Arguments @('logs', '--no-color', 'app')) -join "`n"
            $m = [regex]::Match($logNow, 'Primeiro ADMIN criado\. Funcional: ([0-9]{9})\.')
            if ($m.Success) { $ready = $probe; $adminId = $m.Groups[1].Value; break }
        }
        Start-Sleep -Seconds 2
    }
    $elapsed = [int]((Get-Date) - $started).TotalSeconds
    Write-Check '1.' "GET /employees sem token responde 401 e o primeiro ADMIN é criado em até ${StartupTimeoutSeconds}s (R001-15 CA-01, R002-22 CA-01)" ($null -ne $ready) $(if ($ready) { "401 após ~${elapsed}s" } else { 'tempo esgotado' })
    if ($null -eq $ready) { throw 'Aplicação não respondeu ou o ADMIN não foi criado.' }

    # ---- 2. Flyway e schema
    Write-Section '2. Logs de subida: Flyway e validação do schema (R001-13 CA-01, R002-04 CA-03)'
    $startupLog = (Invoke-Compose -Arguments @('logs', '--no-color', 'app')) -join "`n"
    # V5 (auditoria) veio com a spec 004; a contagem esperada acompanha as migrations versionadas.
    $flywayLine = ([regex]::Match($startupLog, '[^\n]*Migrating schema[^\n]*"5 - [^\n]*')).Value
    $allVersions = ($startupLog -match 'Migrating schema "public" to version "1 - create departments and employees"') -and ($startupLog -match 'Migrating schema "public" to version "2 - create accounts and sessions"') -and ($startupLog -match 'Migrating schema "public" to version "3 - fix accounts employee link check"') -and ($startupLog -match 'Migrating schema "public" to version "4 - add password reset revocation reason"') -and ($startupLog -match 'Migrating schema "public" to version "5 - create audit records"')
    Write-Check '2.' 'Flyway migra o schema para V1, V2, V3, V4 e V5' $allVersions $flywayLine.Trim()
    $appliedLine = ([regex]::Match($startupLog, '[^\n]*Successfully applied[^\n]*')).Value
    Write-Check '2.' 'Flyway aplicou exatamente 5 migrations' ($startupLog -match 'Successfully applied 5 migrations') $appliedLine.Trim()
    $schemaErrors = [regex]::Matches($startupLog, '[^\n]*(Schema-validation|SchemaManagementException|FlywayException|Migration .* failed)[^\n]*')
    Write-Check '2.' 'nenhum erro de schema/validação nos logs' ($schemaErrors.Count -eq 0) "ocorrências: $($schemaErrors.Count)"
    $errorLines = [regex]::Matches($startupLog, '[^\n]*\sERROR\s[^\n]*')
    Write-Check '2.' 'nenhuma linha ERROR na subida' ($errorLines.Count -eq 0) "ocorrências: $($errorLines.Count)"
    $startedLine = ([regex]::Match($startupLog, '[^\n]*Started UserApiApplication[^\n]*')).Value
    Write-Check '2.' 'aplicação iniciada (Hibernate validou o schema)' (-not [string]::IsNullOrEmpty($startedLine)) $startedLine.Trim()
    Write-Check '2.' "log sem 'Using generated security password' (nenhum usuário em memória)" (-not ($startupLog -match 'Using generated security password')) 'ausente'

    # ---- 2b. Primeiro ADMIN, login e troca obrigatória
    Write-Section '2b. Primeiro ADMIN e troca de senha obrigatória (R002-21, R002-05, R002-06, R002-19, R002-16)'
    $adminLines = [regex]::Matches($startupLog, 'Primeiro ADMIN criado\. Funcional: [0-9]{9}\.').Count
    Write-Check '2b.' 'log traz a funcional do primeiro ADMIN, uma única vez (R002-21 CA-01, CA-02)' (($adminId -match '^[1-9][0-9]{8}$') -and ($adminLines -eq 1)) "funcional: $adminId, ocorrências: $adminLines"
    $pwdInLog = $startupLog.Contains($initialPassword)
    Write-Check '2b.' 'log da subida não contém a senha inicial (valor não exibido)' (-not $pwdInLog) "encontrada: $pwdInLog"
    $adminRow = Invoke-Psql -Sql "SELECT type || '|' || password_change_required || '|' || left(password_hash, 4) FROM accounts WHERE id = '$adminId'"
    Write-Check '2b.' 'conta ADMIN no banco com troca obrigatória e hash BCrypt (psql, só o prefixo do hash)' (($adminRow.Count -eq 1) -and ($adminRow[0] -match '^ADMIN\|true\|\$2[aby]\$')) ("psql: tipo|troca|prefixo = " + ($adminRow -join ' '))

    $noAuth = Invoke-SmokeHttp -Method GET -Path '/employees' -NoAuth
    $wwwAuth = $noAuth.Headers['WWW-Authenticate']
    Write-Check '2b.' 'GET /employees sem token -> 401 problem+json com WWW-Authenticate: Bearer (R002-22 CA-01)' ((Test-Problem $noAuth 401) -and ($noAuth.Body -match 'Autenticação ausente, inválida ou expirada') -and ($wwwAuth -match '^Bearer') -and ($wwwAuth -notmatch 'error_description')) "$(Get-ProblemSummary $noAuth), WWW-Authenticate '$wwwAuth'"
    $junk = Invoke-SmokeHttp -Method GET -Path '/employees' -BearerToken 'nao-e-um-jwt'
    Write-Check '2b.' 'GET /employees com Bearer que não é JWT -> 401 (R002-07 CA-05)' (Test-Problem $junk 401) (Get-ProblemSummary $junk)

    $wrongPwd = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $adminId; password = $wrongPassword } -NoAuth
    $unknownId = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = '000000000'; password = $wrongPassword } -NoAuth
    Write-Check '2b.' 'login com senha errada -> 401 "Funcional ou senha inválidos."' ((Test-Problem $wrongPwd 401) -and ($wrongPwd.Body -match 'Funcional ou senha inv')) (Get-ProblemSummary $wrongPwd)
    Write-Check '2b.' 'login com funcional inexistente -> 401 com corpo idêntico ao da senha errada (R002-06 CA-02)' ((Test-Problem $unknownId 401) -and ($unknownId.Body -ceq $wrongPwd.Body)) "corpos iguais: $($unknownId.Body -ceq $wrongPwd.Body)"
    $badLogin = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody '{"id":"123456789","password":"x","extra":1}' -NoAuth
    Write-Check '2b.' 'login com propriedade desconhecida -> 400 problem+json (R002-05 CA-03)' (Test-Problem $badLogin 400) (Get-ProblemSummary $badLogin)

    $login1 = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $adminId; password = $initialPassword } -NoAuth
    $t1 = $null
    if ($login1.Status -eq 200) { $t1 = Read-TokenResponse $login1 }
    $login1Ok = ($null -ne $t1) -and ($t1.tokenType -ceq 'Bearer') -and ($t1.passwordChangeRequired -eq $true) -and ([int]$t1.expiresIn -gt 0) -and ([int]$t1.expiresIn -le 900) -and ($t1.accessToken -match '^[^.]+\.[^.]+\.[^.]+$') -and (-not [string]::IsNullOrEmpty($t1.refreshToken)) -and (-not [string]::IsNullOrEmpty($t1.sessionExpiresAt))
    Write-Check '2b.' 'login do ADMIN com a senha inicial -> 200, Bearer, JWT, refresh, passwordChangeRequired=true (R002-21 CA-05)' $login1Ok $(if ($t1) { "status 200, tokenType $($t1.tokenType), expiresIn $($t1.expiresIn), passwordChangeRequired $($t1.passwordChangeRequired) (tokens não exibidos)" } else { Get-ProblemSummary $login1 })
    Write-Check '2b.' 'login com Cache-Control: no-store e sem Set-Cookie (R002-23, R002-05 CA-02)' (($login1.Headers['Cache-Control'] -match 'no-store') -and (-not $login1.Headers.ContainsKey('Set-Cookie'))) "Cache-Control '$($login1.Headers['Cache-Control'])'"
    if ($null -eq $t1) { throw 'Login do ADMIN falhou; o restante depende dele.' }

    $forced = Invoke-SmokeHttp -Method GET -Path '/employees' -BearerToken $t1.accessToken
    Write-Check '2b.' 'GET /employees com troca obrigatória -> 403 problem+json (R002-19 CA-01)' ((Test-Problem $forced 403) -and ($forced.Body -match 'troca de senha') -and ($forced.Body -match 'obrigat')) (Get-ProblemSummary $forced)
    $forcedPost = Invoke-SmokeHttp -Method POST -Path '/employees' -BearerToken $t1.accessToken -JsonBody (New-EmployeeBody -Name 'Bloqueio Troca' -Email "smoke.troca@$Domain" -Department 'Tecnologia' -Role 'COORD')
    Write-Check '2b.' 'POST /employees com troca obrigatória -> 403 (R002-19 CA-01)' (Test-Problem $forcedPost 403) (Get-ProblemSummary $forcedPost)
    $forcedRefresh = Invoke-SmokeHttp -Method POST -Path '/auth/refresh' -JsonBody @{ refreshToken = $t1.refreshToken } -NoAuth
    Write-Check '2b.' 'refresh com troca obrigatória -> 403 problem+json, sem tokens (R002-19 CA-04)' ((Test-Problem $forcedRefresh 403) -and ($forcedRefresh.Body -notmatch 'accessToken')) (Get-ProblemSummary $forcedRefresh)

    $wrongCurrent = Invoke-SmokeHttp -Method POST -Path '/auth/change-password' -BearerToken $t1.accessToken -JsonBody @{ currentPassword = $wrongPassword; newPassword = $newPassword }
    Write-Check '2b.' 'troca com senha atual errada -> 400 no campo currentPassword (R002-16 CA-04)' ((Test-Problem $wrongCurrent 400) -and ($wrongCurrent.Body -match 'currentPassword')) (Get-ProblemSummary $wrongCurrent)
    $shortNew = Invoke-SmokeHttp -Method POST -Path '/auth/change-password' -BearerToken $t1.accessToken -JsonBody @{ currentPassword = $initialPassword; newPassword = 'curta-11chr' }
    Write-Check '2b.' 'troca com nova senha de 11 caracteres -> 400 no campo newPassword (R002-18 CA-01)' ((Test-Problem $shortNew 400) -and ($shortNew.Body -match 'newPassword')) (Get-ProblemSummary $shortNew)
    $changed = Invoke-SmokeHttp -Method POST -Path '/auth/change-password' -BearerToken $t1.accessToken -JsonBody @{ currentPassword = $initialPassword; newPassword = $newPassword }
    Write-Check '2b.' 'troca de senha válida -> 204 (R002-16 CA-01, CA-06)' (($changed.Status -eq 204) -and [string]::IsNullOrEmpty($changed.Body)) "status $($changed.Status)"
    $afterChange = Invoke-SmokeHttp -Method GET -Path '/employees' -BearerToken $t1.accessToken
    Write-Check '2b.' 'access token da sessão usada na troca deixa de valer -> 401 (R002-16 CA-02)' (Test-Problem $afterChange 401) (Get-ProblemSummary $afterChange)
    $oldPwdLogin = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $adminId; password = $initialPassword } -NoAuth
    Write-Check '2b.' 'login com a senha antiga -> 401 (R002-16 CA-03)' (Test-Problem $oldPwdLogin 401) (Get-ProblemSummary $oldPwdLogin)

    $login2 = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $adminId; password = $newPassword } -NoAuth
    $t2 = $null
    if ($login2.Status -eq 200) { $t2 = Read-TokenResponse $login2 }
    Write-Check '2b.' 'novo login com a nova senha -> 200 e passwordChangeRequired=false (R002-16 CA-03, R002-19 CA-03)' (($null -ne $t2) -and ($t2.passwordChangeRequired -eq $false)) $(if ($t2) { "status 200, passwordChangeRequired $($t2.passwordChangeRequired) (tokens não exibidos)" } else { Get-ProblemSummary $login2 })
    if ($null -eq $t2) { throw 'Novo login do ADMIN falhou; os checks de /employees dependem dele.' }
    Set-CurrentAuth $t2
    $authOk = Invoke-SmokeHttp -Method GET -Path '/employees'
    Write-Check '2b.' 'GET /employees com Bearer válido -> 200 [] (R002-22 CA-05)' (($authOk.Status -eq 200) -and ($authOk.Body.Trim() -eq '[]')) "status $($authOk.Status), corpo $($authOk.Body)"
    Write-Host '         Daqui em diante, todas as chamadas de /employees levam Authorization: Bearer <access token> (valor não exibido).'

    # ---- 3. Banco: departamentos e tabela employees
    Write-Section '3. Banco via psql (R001-06 CA-03, migration)'
    $depts = Invoke-Psql -Sql 'SELECT name FROM departments ORDER BY name'
    $expectedDepts = @('Arquitetura', 'E-commerce', 'Recursos Humanos', 'Tecnologia')
    $deptsMatch = ($depts.Count -eq 4) -and (@(Compare-Object ($depts | Sort-Object) ($expectedDepts | Sort-Object) -CaseSensitive).Count -eq 0)
    Write-Check '3.' 'departments contém exatamente os 4 departamentos' $deptsMatch ("[" + ($depts -join ' | ') + "]")
    $describe = (Invoke-Psql -Sql '\d employees' -Formatted) -join "`n"
    Write-Check '3.' '\d employees mostra a restrição uk_employees_email' ($describe -match 'uk_employees_email') (([regex]::Match($describe, '[^\n]*uk_employees_email[^\n]*')).Value.Trim())
    $versionLine = ([regex]::Match($describe, '(?m)^\s*version\s*\|[^\n]*')).Value
    Write-Check '3.' '\d employees mostra a coluna version' (-not [string]::IsNullOrEmpty($versionLine)) $versionLine.Trim()

    # ---- 4. POST válido
    Write-Section '4. POST /employees válido (R001-08 CA-01, R001-04 CA-02)'
    $created = New-Object System.Collections.Generic.List[object]
    $firstBody = New-EmployeeBody -Name 'Bruno Almeida' -Email " Smoke.E00.Bruno.Almeida@$($Domain.ToUpperInvariant()) " -Department 'Tecnologia' -Role 'TEAM_MEMBER'
    $post = Invoke-SmokeHttp -Method POST -Path '/employees' -JsonBody $firstBody
    Write-Check '4.' 'status 201' ($post.Status -eq 201) "status $($post.Status)"
    $emp = $null
    if ($post.Status -eq 201) { $emp = Read-EmployeeWithPassword $post }
    $loc = $post.Headers['Location']
    Write-Check '4.' 'Location = /employees/{id}' (($null -ne $emp) -and ($loc -eq "/employees/$($emp.id)")) "Location: $loc"
    if ($null -ne $emp) {
        Write-Host "         corpo (sem a senha temporária): id $($emp.id), name $($emp.name), email $($emp.email), department $($emp.department), role $($emp.role), status $($emp.status)"
        Write-Check '4.' 'corpo traz temporaryPassword com 20 caracteres alfanuméricos e Cache-Control: no-store (R003-07 CA-01, R003-18 CA-01; valor não exibido)' ((Test-TemporaryPasswordFormat $emp.TemporaryPassword) -and ($post.Headers['Cache-Control'] -match 'no-store')) "formato válido: $(Test-TemporaryPasswordFormat $emp.TemporaryPassword), Cache-Control '$($post.Headers['Cache-Control'])'"
    }
    if ($null -ne $emp) {
        Write-Check '4.' 'id com 9 dígitos (100000000-999999999)' ($emp.id -match '^[1-9][0-9]{8}$') "id: $($emp.id)"
        $expectedEmail = "smoke.e00.bruno.almeida@$Domain"
        $bodyOk = ($emp.name -ceq 'Bruno Almeida') -and ($emp.email -ceq $expectedEmail) -and ($emp.department -ceq 'Tecnologia') -and ($emp.role -ceq 'TEAM_MEMBER') -and ($emp.status -ceq 'ACTIVE')
        Write-Check '4.' 'corpo com name, email normalizado, department, role e status ACTIVE' $bodyOk "email: $($emp.email)"
        $props = @($emp.Fields)
        $forbidden = @($props | Where-Object { @('version', 'createdAt', 'updatedAt') -contains $_ })
        Write-Check '4.' 'resposta sem version, createdAt e updatedAt' ($forbidden.Count -eq 0) ("propriedades: " + ($props -join ', '))
        $created.Add([pscustomobject]@{ id = $emp.id; name = $emp.name; email = $emp.email; department = $emp.department; role = $emp.role })
        # Spec 003 (R003-07 CA-05, R003-18 CA-04): a conta nasce com o hash BCrypt da senha temporária e troca obrigatória.
        $acc = Invoke-Psql -Sql "SELECT type || '|' || coalesce(employee_id, '-') || '|' || password_change_required || '|' || left(password_hash, 4) FROM accounts WHERE id = '$($emp.id)'"
        Write-Check '4.' 'cadastro cria a conta EMPLOYEE com a mesma funcional, hash BCrypt e troca obrigatória (psql, só o prefixo do hash; R002-02, R003-07 CA-05)' (($acc.Count -eq 1) -and ($acc[0] -match "^EMPLOYEE\|$($emp.id)\|true\|\`$2[aby]\`$")) ("psql: tipo|funcional|troca|prefixo = " + ($acc -join ' '))    }

    # ---- 5. 45 cadastros e paginação
    Write-Section '5. 45 funcionários ativos e GET ?page=1&size=20 (R001-10 CA-01, CA-02)'
    $people = @(
        'Ana Souza', 'Carla Lima', 'Diego Costa', 'Elisa Rocha', 'Fabio Pereira', 'Gabriela Martins',
        'Heitor Lima', 'Iris Costa', 'Joana Rocha', 'Lucas Costa', 'Marina Rocha', 'Nuno Pereira',
        'Otavio Martins', 'Paula Souza', 'Renato Lima', 'Sofia Costa', 'Tiago Rocha', 'Vera Pereira',
        'Ana Souza', 'Lucas Costa', 'Marina Rocha', 'Ana Souza', 'Carla Martins', 'Diego Pereira',
        'Elisa Souza', 'Fabio Costa', 'Gabriela Rocha', 'Heitor Martins', 'Iris Pereira', 'Joana Souza',
        'Lucas Martins', 'Marina Lima', 'Nuno Souza', 'Otavio Costa', 'Paula Rocha', 'Renato Pereira',
        'Sofia Martins', 'Tiago Lima', 'Vera Souza', 'Carla Pereira', 'Diego Lima', 'Elisa Martins',
        'Fabio Rocha', 'Gabriela Lima'
    )
    $departments = @('Arquitetura', 'E-commerce', 'Tecnologia', 'Recursos Humanos')
    $roles = @('TEAM_MEMBER', 'COORD', 'MANAGER')
    $postFailures = 0
    for ($i = 0; $i -lt $people.Count; $i++) {
        $n = $people[$i]
        $local = ('smoke.e{0:D2}.' -f ($i + 1)) + ($n.ToLowerInvariant() -replace ' ', '.')
        $body = New-EmployeeBody -Name $n -Email "$local@$Domain" -Department $departments[$i % 4] -Role $roles[$i % 3]
        $r = Invoke-SmokeHttp -Method POST -Path '/employees' -JsonBody $body
        if ($r.Status -eq 201) {
            $e = Read-EmployeeWithPassword $r
            $created.Add([pscustomobject]@{ id = $e.id; name = $e.name; email = $e.email; department = $e.department; role = $e.role })
        } else {
            $postFailures++
            Write-Host "         POST de '$n' retornou $($r.Status): $($r.Body)"
        }
    }
    $repeated = @($people | Group-Object | Where-Object { $_.Count -gt 1 } | ForEach-Object { "$($_.Name) x$($_.Count)" })
    Write-Check '5.' "44 cadastros adicionais com 201 (nomes repetidos: $($repeated -join ', '))" ($postFailures -eq 0) "falhas: $postFailures; total criado: $($created.Count)"

    $default = Invoke-SmokeHttp -Method GET -Path '/employees'
    $defaultItems = ConvertFrom-JsonArray $default.Body
    Write-Check '5.' 'GET sem parâmetros: 20 itens, X-Page 0, X-Page-Size 20, X-Total-Count 45' (($default.Status -eq 200) -and ($defaultItems.Count -eq 20) -and ($default.Headers['X-Page'] -eq '0') -and ($default.Headers['X-Page-Size'] -eq '20') -and ($default.Headers['X-Total-Count'] -eq '45')) "status $($default.Status), itens $($defaultItems.Count), X-Page $($default.Headers['X-Page']), X-Page-Size $($default.Headers['X-Page-Size']), X-Total-Count $($default.Headers['X-Total-Count'])"

    $page1 = Invoke-SmokeHttp -Method GET -Path '/employees?page=1&size=20'
    $page1Items = ConvertFrom-JsonArray $page1.Body
    Write-Check '5.' 'page=1&size=20: status 200 e 20 itens' (($page1.Status -eq 200) -and ($page1Items.Count -eq 20)) "status $($page1.Status), itens $($page1Items.Count)"
    Write-Check '5.' 'X-Total-Count: 45' ($page1.Headers['X-Total-Count'] -eq '45') "X-Total-Count: $($page1.Headers['X-Total-Count'])"
    Write-Check '5.' 'X-Page: 1 e X-Page-Size: 20' (($page1.Headers['X-Page'] -eq '1') -and ($page1.Headers['X-Page-Size'] -eq '20')) "X-Page: $($page1.Headers['X-Page']), X-Page-Size: $($page1.Headers['X-Page-Size'])"
    $links = Get-LinkMap $page1.Headers['Link']
    $expectedLinks = @{ first = '/employees?page=0&size=20'; prev = '/employees?page=0&size=20'; next = '/employees?page=2&size=20'; last = '/employees?page=2&size=20' }
    $linksOk = $true
    foreach ($rel in $expectedLinks.Keys) { if ($links[$rel] -ne $expectedLinks[$rel]) { $linksOk = $false } }
    Write-Check '5.' 'Link com first, prev, next e last corretos' $linksOk "Link: $($page1.Headers['Link'])"

    $filteredPage = Invoke-SmokeHttp -Method GET -Path ('/employees?department=' + [uri]::EscapeDataString('Recursos Humanos') + '&role=COORD&page=1&size=1')
    $flinks = Get-LinkMap $filteredPage.Headers['Link']
    $preserved = ($flinks.Count -ge 3)
    foreach ($href in $flinks.Values) { if (($href -notmatch 'department=Recursos(%20|\+)Humanos') -or ($href -notmatch 'role=COORD')) { $preserved = $false } }
    Write-Check '5.' 'Link preserva os filtros (department com espaço e role)' $preserved "Link: $($filteredPage.Headers['Link'])"

    # ---- 6. Ordenação estável
    Write-Section '6. Ordenação por nome e funcional, estável com nomes repetidos (R001-10 CA-04)'
    $full1 = ConvertFrom-JsonArray (Invoke-SmokeHttp -Method GET -Path '/employees?size=100').Body
    $full2 = ConvertFrom-JsonArray (Invoke-SmokeHttp -Method GET -Path '/employees?size=100').Body
    $ids1 = ($full1 | ForEach-Object { $_.id }) -join ','
    $ids2 = ($full2 | ForEach-Object { $_.id }) -join ','
    Write-Check '6.' 'duas chamadas retornam a mesma ordem (45 itens)' (($full1.Count -eq 45) -and ($ids1 -eq $ids2)) "itens: $($full1.Count) e $($full2.Count); iguais: $($ids1 -eq $ids2)"
    $sortProblem = Test-SortedByNameThenId -Items $full1
    Write-Check '6.' 'ordem crescente por nome e, no empate, por funcional' ($null -eq $sortProblem) $(if ($sortProblem) { $sortProblem } else { 'ordem correta' })
    # Chaves pré-calculadas: Sort-Object com chave em scriptblock falha no PS 5.1 sobre List[object].
    $sortable = foreach ($c in $created) { [pscustomobject]@{ k1 = $c.name.ToLowerInvariant(); k2 = [string]$c.id } }
    $expectedOrder = (@($sortable) | Sort-Object -Property k1, k2 | ForEach-Object { $_.k2 }) -join ','
    Write-Check '6.' 'ordem igual à esperada a partir dos cadastros' ($ids1 -eq $expectedOrder) 'comparação dos 45 ids'
    $page1Ids = ($page1Items | ForEach-Object { $_.id }) -join ','
    $slice = (@($full1)[20..39] | ForEach-Object { $_.id }) -join ','
    Write-Check '6.' 'página 1 (size 20) = posições 20 a 39 da lista completa' ($page1Ids -eq $slice) 'comparação dos ids'
    $anas = @($full1 | Where-Object { $_.name -ceq 'Ana Souza' } | ForEach-Object { $_.id })
    Write-Check '6.' "nome repetido 'Ana Souza' (3x) em ordem de funcional" (($anas.Count -eq 3) -and (($anas -join ',') -eq (($anas | Sort-Object) -join ','))) ("ids: " + ($anas -join ', '))

    # ---- 7. Filtros
    Write-Section '7. Filtros e contagem filtrada (R001-09 CA-03 a CA-06, R001-10 CA-05)'
    $exp = @($created | Where-Object { $_.department -ceq 'Tecnologia' -and $_.role -ceq 'COORD' })
    $r = Invoke-SmokeHttp -Method GET -Path '/employees?department=Tecnologia&role=COORD&size=100'
    $items = ConvertFrom-JsonArray $r.Body
    $okSet = (@($items | Where-Object { $_.department -cne 'Tecnologia' -or $_.role -cne 'COORD' }).Count -eq 0) -and ((($items.id | Sort-Object) -join ',') -eq (($exp.id | Sort-Object) -join ','))
    Write-Check '7.' 'department=Tecnologia&role=COORD: itens e X-Total-Count corretos' (($r.Status -eq 200) -and $okSet -and ($r.Headers['X-Total-Count'] -eq [string]$exp.Count)) "esperado $($exp.Count), itens $($items.Count), X-Total-Count $($r.Headers['X-Total-Count'])"

    $exp = @($created | Where-Object { $_.name -like '*sou*' })
    $r = Invoke-SmokeHttp -Method GET -Path '/employees?name=SOU&size=100'
    $items = ConvertFrom-JsonArray $r.Body
    $okSet = ((($items.id | Sort-Object) -join ',') -eq (($exp.id | Sort-Object) -join ','))
    Write-Check '7.' 'name=SOU (contém, sem caixa): itens e X-Total-Count corretos' (($r.Status -eq 200) -and $okSet -and ($r.Headers['X-Total-Count'] -eq [string]$exp.Count)) "esperado $($exp.Count), itens $($items.Count), X-Total-Count $($r.Headers['X-Total-Count'])"

    # Pela distribuição cíclica dos departamentos, há 3 "Souza" em E-commerce: com size=2 a página
    # traz 2 itens e o X-Total-Count precisa ser o total filtrado (3), não o total geral nem o da página.
    $exp = @($created | Where-Object { $_.name -like '*souza*' -and $_.department -ceq 'E-commerce' })
    $r = Invoke-SmokeHttp -Method GET -Path '/employees?name=sOuZa&department=E-commerce&size=2'
    $items = ConvertFrom-JsonArray $r.Body
    $expectedPageCount = [Math]::Min(2, $exp.Count)
    $pageOk = (@($items | Where-Object { $_.department -cne 'E-commerce' -or $_.name -notlike '*souza*' }).Count -eq 0)
    Write-Check '7.' 'name=sOuZa + department=E-commerce, size=2: página parcial e X-Total-Count filtrado' (($exp.Count -gt 2) -and ($r.Status -eq 200) -and $pageOk -and ($items.Count -eq $expectedPageCount) -and ($r.Headers['X-Total-Count'] -eq [string]$exp.Count)) "esperado total $($exp.Count) e $expectedPageCount na página, itens $($items.Count), X-Total-Count $($r.Headers['X-Total-Count'])"

    $exp = @($created | Where-Object { $_.email -like '*ana.souza*' })
    $r = Invoke-SmokeHttp -Method GET -Path '/employees?email=ANA.SOUZA&size=100'
    $items = ConvertFrom-JsonArray $r.Body
    $okSet = ((($items.id | Sort-Object) -join ',') -eq (($exp.id | Sort-Object) -join ','))
    Write-Check '7.' 'email=ANA.SOUZA (contém, sem caixa): itens e X-Total-Count corretos' (($r.Status -eq 200) -and $okSet -and ($r.Headers['X-Total-Count'] -eq [string]$exp.Count)) "esperado $($exp.Count), itens $($items.Count), X-Total-Count $($r.Headers['X-Total-Count'])"

    $r = Invoke-SmokeHttp -Method GET -Path '/employees?name=inexistente-xyz'
    Write-Check '7.' 'filtro sem resultado retorna 200 e []' (($r.Status -eq 200) -and ($r.Body.Trim() -eq '[]') -and ($r.Headers['X-Total-Count'] -eq '0')) "status $($r.Status), corpo $($r.Body), X-Total-Count $($r.Headers['X-Total-Count'])"

    # ---- 8. Exclusão lógica
    Write-Section '8. DELETE e exclusão lógica (R001-11 CA-01, CA-02, CA-04)'
    $target = $created[0]
    $dNoAuth = Invoke-SmokeHttp -Method DELETE -Path "/employees/$($target.id)" -NoAuth
    Write-Check '8.' 'DELETE sem token -> 401 (R002-22 CA-01)' (Test-Problem $dNoAuth 401) (Get-ProblemSummary $dNoAuth)
    $d1 = Invoke-SmokeHttp -Method DELETE -Path "/employees/$($target.id)"
    Write-Check '8.' "DELETE /employees/$($target.id) retorna 204 sem corpo" (($d1.Status -eq 204) -and [string]::IsNullOrEmpty($d1.Body)) "status $($d1.Status)"
    $r = Invoke-SmokeHttp -Method GET -Path '/employees?size=100'
    $items = ConvertFrom-JsonArray $r.Body
    Write-Check '8.' 'registro some da listagem padrão (X-Total-Count 44)' ((@($items | Where-Object { $_.id -eq $target.id }).Count -eq 0) -and ($r.Headers['X-Total-Count'] -eq '44')) "X-Total-Count $($r.Headers['X-Total-Count'])"
    $r = Invoke-SmokeHttp -Method GET -Path '/employees?status=INACTIVE'
    $items = ConvertFrom-JsonArray $r.Body
    Write-Check '8.' 'status=INACTIVE lista só o desativado, com status INACTIVE (R001-09 CA-06)' (($items.Count -eq 1) -and ($items[0].id -eq $target.id) -and ($items[0].status -ceq 'INACTIVE') -and ($r.Headers['X-Total-Count'] -eq '1')) "corpo: $($r.Body)"
    $d2 = Invoke-SmokeHttp -Method DELETE -Path "/employees/$($target.id)"
    Write-Check '8.' 'segundo DELETE retorna 404 em problem+json' (($d2.Status -eq 404) -and ($d2.Headers['Content-Type'] -like 'application/problem+json*')) "status $($d2.Status), Content-Type $($d2.Headers['Content-Type']), corpo $($d2.Body)"
    $row = Invoke-Psql -Sql "SELECT id || '|' || status || '|' || version FROM employees WHERE id = '$($target.id)'"
    Write-Check '8.' 'linha continua no banco com status INACTIVE (psql)' (($row.Count -eq 1) -and ($row[0] -like "$($target.id)|INACTIVE|*")) ("psql: " + ($row -join ' '))

    # ---- 9. Unicidade do e-mail
    Write-Section '9. E-mail duplicado e cadastros simultâneos (R001-05 CA-01 a CA-03)'
    $active = $created[1]
    $dup = Invoke-SmokeHttp -Method POST -Path '/employees' -JsonBody (New-EmployeeBody -Name 'Outra Pessoa' -Email $active.email.ToUpperInvariant() -Department 'Arquitetura' -Role 'TEAM_MEMBER')
    Write-Check '9.' 'e-mail de funcionário ativo (em maiúsculas) retorna 409' (($dup.Status -eq 409) -and ($dup.Headers['Content-Type'] -like 'application/problem+json*')) "status $($dup.Status), corpo $($dup.Body)"
    $dupInactive = Invoke-SmokeHttp -Method POST -Path '/employees' -JsonBody (New-EmployeeBody -Name 'Outra Pessoa' -Email $target.email -Department 'Arquitetura' -Role 'TEAM_MEMBER')
    Write-Check '9.' 'e-mail de funcionário inativo retorna 409' ($dupInactive.Status -eq 409) "status $($dupInactive.Status)"

    [System.Net.ServicePointManager]::DefaultConnectionLimit = 20
    Update-AccessTokenIfNeeded
    $client = New-Object System.Net.Http.HttpClient
    $client.Timeout = [TimeSpan]::FromSeconds(30)
    $client.DefaultRequestHeaders.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue('Bearer', $script:Auth.Access)
    $roundResults = @()
    $parallelEmails = @()
    for ($k = 1; $k -le $rounds; $k++) {
        $email = "smoke.paralelo.$k@$Domain"
        $parallelEmails += $email
        $json1 = (New-EmployeeBody -Name "Paralelo Um $k" -Email $email -Department 'E-commerce' -Role 'TEAM_MEMBER') | ConvertTo-Json -Compress
        $json2 = (New-EmployeeBody -Name "Paralelo Dois $k" -Email $email -Department 'Tecnologia' -Role 'COORD') | ConvertTo-Json -Compress
        $c1 = New-Object System.Net.Http.StringContent($json1, [System.Text.Encoding]::UTF8, 'application/json')
        $c2 = New-Object System.Net.Http.StringContent($json2, [System.Text.Encoding]::UTF8, 'application/json')
        $t1p = $client.PostAsync("$BaseUrl/employees", $c1)
        $t2p = $client.PostAsync("$BaseUrl/employees", $c2)
        try {
            [System.Threading.Tasks.Task]::WaitAll([System.Threading.Tasks.Task[]]@($t1p, $t2p))
            $codes = @([int]$t1p.Result.StatusCode, [int]$t2p.Result.StatusCode) | Sort-Object
            # A resposta 201 traz a senha temporária: entra na busca nos logs, sem ser impressa.
            foreach ($tp in @($t1p, $t2p)) {
                if ([int]$tp.Result.StatusCode -eq 201) {
                    $won = $tp.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json
                    if ($won.temporaryPassword) { $script:Secrets.Add([string]$won.temporaryPassword) }
                }
            }
        } catch {
            $codes = @(-1, -1)
        }
        $roundResults += ($codes -join '/')
    }
    $client.Dispose()
    $allRoundsOk = (@($roundResults | Where-Object { $_ -ne '201/409' }).Count -eq 0)
    Write-Check '9.' "$rounds rodadas de 2 POST simultâneos (com Bearer): exatamente um 201 e um 409 em cada" $allRoundsOk ("rodadas: " + ($roundResults -join ', '))
    $inList = ($parallelEmails | ForEach-Object { "'$_'" }) -join ','
    $counts = Invoke-Psql -Sql "SELECT count(*) || '/' || count(DISTINCT email) FROM employees WHERE email IN ($inList)"
    Write-Check '9.' "banco tem exatamente 1 linha por e-mail disputado (psql)" ($counts[0] -eq "$rounds/$rounds") "linhas/e-mails distintos: $($counts -join ' ')"
    # Informativo (depende do agendamento): rodadas em que os dois POST passaram da checagem prévia
    # e o 409 veio da restrição única do banco (R001-05 CA-03).
    $raceLog = (Invoke-Compose -Arguments @('logs', '--no-color', 'app')) -join "`n"
    $constraintHits = [regex]::Matches($raceLog, 'duplicate key value violates unique constraint "uk_employees_email"').Count
    Write-Host "         informativo: rodadas resolvidas pela restrição uk_employees_email no banco: $constraintHits de $rounds"

    # ---- 9b. Spec 003: senha temporária, login de funcionários, política e operações novas
    Write-Section '9b. Autorização e operações da spec 003 (R003-02 a R003-16)'
    $s3 = @{}
    $s3Specs = [ordered]@{
        'COORD-T' = @('Coord Tecnologia S3', 'COORD', 'Tecnologia')
        'TM-T'    = @('Membro Tecnologia S3', 'TEAM_MEMBER', 'Tecnologia')
        'TM-A'    = @('Membro Arquitetura S3', 'TEAM_MEMBER', 'Arquitetura')
        'MGR-T'   = @('Gerente Tecnologia S3', 'MANAGER', 'Tecnologia')
        'MGR-A'   = @('Gerente Arquitetura S3', 'MANAGER', 'Arquitetura')
    }
    $s3Failures = 0
    foreach ($label in $s3Specs.Keys) {
        $spec = $s3Specs[$label]
        $local = 'smoke.s3.' + ($label.ToLowerInvariant() -replace '[^a-z]', '')
        $r = Invoke-SmokeHttp -Method POST -Path '/employees' -JsonBody (New-EmployeeBody -Name $spec[0] -Email "$local@$Domain" -Department $spec[2] -Role $spec[1])
        if (($r.Status -eq 201) -and ($r.Headers['Cache-Control'] -match 'no-store')) {
            $s3[$label] = Read-EmployeeWithPassword $r
        } else {
            $s3Failures++
            Write-Host "         POST de $label retornou $(Get-ProblemSummary $r)"
        }
    }
    Write-Check '9b.' 'ADMIN cadastra COORD-T, TM-T, TM-A, MGR-T e MGR-A -> 201 com no-store (R003-06 CA-05, R003-18 CA-01)' ($s3Failures -eq 0) ('criados: ' + (($s3.Keys | ForEach-Object { "$_ $($s3[$_].id)" }) -join ', '))
    if ($s3Failures -gt 0) { throw 'Cadastro dos atores da spec 003 falhou; o restante da seção depende deles.' }
    $tempValues = @($s3.Values | ForEach-Object { $_.TemporaryPassword })
    $allFormatted = (@($tempValues | Where-Object { -not (Test-TemporaryPasswordFormat $_) }).Count -eq 0)
    $distinct = (@($tempValues | Sort-Object -Unique -CaseSensitive).Count -eq $tempValues.Count)
    Write-Check '9b.' 'senhas temporárias com 20 caracteres alfanuméricos e todas diferentes (R003-07 CA-02; valores não exibidos)' ($allFormatted -and $distinct) "formato: $allFormatted, distintas: $distinct ($($tempValues.Count) senhas)"

    $coordT = $s3['COORD-T']; $tmT = $s3['TM-T']; $tmA = $s3['TM-A']; $mgrT = $s3['MGR-T']; $mgrA = $s3['MGR-A']
    $getOne = Invoke-SmokeHttp -Method GET -Path "/employees/$($coordT.id)"
    $getObj = $null
    if ($getOne.Status -eq 200) { $getObj = $getOne.Body | ConvertFrom-Json }
    Write-Check '9b.' 'GET /employees/{id} (URL do Location) pelo ADMIN -> 200, sem temporaryPassword (R003-05 CA-01, CA-04; R003-07 CA-04)' (($null -ne $getObj) -and ($getObj.id -eq $coordT.id) -and ($getObj.status -ceq 'ACTIVE') -and (@($getObj.PSObject.Properties.Name) -notcontains 'temporaryPassword')) $(if ($getObj) { "status 200, propriedades: " + (@($getObj.PSObject.Properties.Name) -join ', ') } else { Get-ProblemSummary $getOne })
    $nf404 = Invoke-SmokeHttp -Method GET -Path '/employees/999999998'
    $adminTarget = Invoke-SmokeHttp -Method GET -Path "/employees/$adminId"
    $badFormat = Invoke-SmokeHttp -Method GET -Path '/employees/abc'
    $same404 = (Test-Problem $nf404 404) -and ((Get-ProblemSummary $adminTarget) -ceq (Get-ProblemSummary $nf404)) -and ((Get-ProblemSummary $badFormat) -ceq (Get-ProblemSummary $nf404))
    Write-Check '9b.' 'GET de funcional inexistente, com formato inválido e do próprio ADMIN -> o mesmo 404 (R003-05 CA-03, R003-16 CA-02)' $same404 (Get-ProblemSummary $nf404)
    $adminPatch = Invoke-SmokeHttp -Method PATCH -Path "/employees/$adminId" -JsonBody @{ name = 'Admin Renomeado' }
    Write-Check '9b.' 'PATCH na funcional do ADMIN -> 404 (R003-16 CA-01)' (Test-Problem $adminPatch 404) (Get-ProblemSummary $adminPatch)

    # Primeiro acesso de três atores (troca obrigatória e novo login)
    $sCoord = New-EmployeeSession -Item '9b.' -Label 'COORD-T' -Id $coordT.id -TemporaryPassword $coordT.TemporaryPassword
    $sTm = New-EmployeeSession -Item '9b.' -Label 'TM-T' -Id $tmT.id -TemporaryPassword $tmT.TemporaryPassword
    $sMgr = New-EmployeeSession -Item '9b.' -Label 'MGR-T' -Id $mgrT.id -TemporaryPassword $mgrT.TemporaryPassword
    if (($null -eq $sCoord) -or ($null -eq $sTm) -or ($null -eq $sMgr)) { throw 'Login dos funcionários falhou; o restante da seção depende dele.' }

    # TEAM_MEMBER (R003-02 CA-01, R003-04 CA-01 e CA-04, R003-06 CA-01, R003-09 CA-05)
    $tmList = Invoke-SmokeHttp -Method GET -Path '/employees' -BearerToken $sTm.accessToken
    $tmItems = ConvertFrom-JsonArray $tmList.Body
    Write-Check '9b.' 'TM-T lista só a si mesmo, X-Total-Count 1 (R003-04 CA-01)' (($tmList.Status -eq 200) -and ($tmItems.Count -eq 1) -and ($tmItems[0].id -eq $tmT.id) -and ($tmList.Headers['X-Total-Count'] -eq '1')) "status $($tmList.Status), itens $($tmItems.Count), X-Total-Count $($tmList.Headers['X-Total-Count'])"
    $tmInactive = Invoke-SmokeHttp -Method GET -Path '/employees?status=INACTIVE' -BearerToken $sTm.accessToken
    Write-Check '9b.' 'TM-T com status=INACTIVE -> [] e X-Total-Count 0 (R003-04 CA-04)' (($tmInactive.Status -eq 200) -and ($tmInactive.Body.Trim() -eq '[]') -and ($tmInactive.Headers['X-Total-Count'] -eq '0')) "status $($tmInactive.Status), corpo $($tmInactive.Body)"
    $tmSelf = Invoke-SmokeHttp -Method GET -Path "/employees/$($tmT.id)" -BearerToken $sTm.accessToken
    Write-Check '9b.' 'TM-T consulta a própria funcional -> 200 (R003-05 CA-02)' ($tmSelf.Status -eq 200) "status $($tmSelf.Status)"
    $tmSeesCoord = Invoke-SmokeHttp -Method GET -Path "/employees/$($coordT.id)" -BearerToken $sTm.accessToken
    Write-Check '9b.' 'TM-T consulta o COORD do próprio departamento -> 404 idêntico ao de inexistente (R003-02 CA-01, CA-04)' ((Test-Problem $tmSeesCoord 404) -and ((Get-ProblemSummary $tmSeesCoord) -ceq (Get-ProblemSummary $nf404))) (Get-ProblemSummary $tmSeesCoord)
    $tmPatchSelf = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($tmT.id)" -BearerToken $sTm.accessToken -JsonBody @{ name = 'Membro Renomeado S3' }
    Write-Check '9b.' 'TM-T altera o próprio nome -> 403 "Você não tem permissão para esta operação." (R003-09 CA-05, R003-19 CA-01)' ((Test-Problem $tmPatchSelf 403) -and ($tmPatchSelf.Body -match 'Você não tem permissão para esta operação') -and ($tmPatchSelf.Body -notmatch 'troca de senha')) (Get-ProblemSummary $tmPatchSelf)
    $tmPost = Invoke-SmokeHttp -Method POST -Path '/employees' -BearerToken $sTm.accessToken -JsonBody (New-EmployeeBody -Name 'Proibido TM' -Email "smoke.s3.proibidotm@$Domain" -Department 'Tecnologia' -Role 'TEAM_MEMBER')
    Write-Check '9b.' 'TM-T cadastra TEAM_MEMBER -> 403 (R003-06 CA-01)' (Test-Problem $tmPost 403) (Get-ProblemSummary $tmPost)
    $tmDelSelf = Invoke-SmokeHttp -Method DELETE -Path "/employees/$($tmT.id)" -BearerToken $sTm.accessToken
    Write-Check '9b.' 'TM-T exclui a si mesmo -> 403 (R003-11 CA-02)' (Test-Problem $tmDelSelf 403) (Get-ProblemSummary $tmDelSelf)

    # COORD (R003-02 CA-02, R003-04 CA-02 e CA-05, R003-06, R003-09, R003-10, R003-13)
    $coordList = Invoke-SmokeHttp -Method GET -Path '/employees?size=100' -BearerToken $sCoord.accessToken
    $coordItems = ConvertFrom-JsonArray $coordList.Body
    $outOfScope = @($coordItems | Where-Object { ($_.id -ne $coordT.id) -and (($_.role -cne 'TEAM_MEMBER') -or ($_.department -cne 'Tecnologia')) })
    $expectedCoord = 1 + @($created | Where-Object { $_.role -ceq 'TEAM_MEMBER' -and $_.department -ceq 'Tecnologia' -and $_.id -ne $target.id }).Count + 1
    Write-Check '9b.' "COORD-T lista ele e os TEAM_MEMBER ativos de Tecnologia; X-Total-Count só do alcance (R003-04 CA-02)" (($coordList.Status -eq 200) -and ($outOfScope.Count -eq 0) -and ($coordItems.Count -eq $expectedCoord) -and ($coordList.Headers['X-Total-Count'] -eq [string]$expectedCoord)) "esperado $expectedCoord, itens $($coordItems.Count), fora do alcance $($outOfScope.Count), X-Total-Count $($coordList.Headers['X-Total-Count'])"
    $coordFilter = Invoke-SmokeHttp -Method GET -Path '/employees?department=Arquitetura' -BearerToken $sCoord.accessToken
    Write-Check '9b.' 'COORD-T com department=Arquitetura -> [] e X-Total-Count 0: filtro não amplia o alcance (R003-04 CA-05)' (($coordFilter.Status -eq 200) -and ($coordFilter.Body.Trim() -eq '[]') -and ($coordFilter.Headers['X-Total-Count'] -eq '0')) "status $($coordFilter.Status), X-Total-Count $($coordFilter.Headers['X-Total-Count'])"
    $coordSeesTmA = Invoke-SmokeHttp -Method GET -Path "/employees/$($tmA.id)" -BearerToken $sCoord.accessToken
    Write-Check '9b.' 'COORD-T consulta TM-A (outro departamento) -> 404 idêntico ao de inexistente (R003-02 CA-02, CA-04)' ((Test-Problem $coordSeesTmA 404) -and ((Get-ProblemSummary $coordSeesTmA) -ceq (Get-ProblemSummary $nf404))) (Get-ProblemSummary $coordSeesTmA)
    $coordDelTmA = Invoke-SmokeHttp -Method DELETE -Path "/employees/$($tmA.id)" -BearerToken $sCoord.accessToken
    Write-Check '9b.' 'COORD-T exclui TM-A -> 404 (R003-11 CA-04)' (Test-Problem $coordDelTmA 404) (Get-ProblemSummary $coordDelTmA)
    $coordSeesTmT = Invoke-SmokeHttp -Method GET -Path "/employees/$($tmT.id)" -BearerToken $sCoord.accessToken
    Write-Check '9b.' 'COORD-T consulta TM-T -> 200 (R003-02 CA-02)' ($coordSeesTmT.Status -eq 200) "status $($coordSeesTmT.Status)"
    $coordPostCoord = Invoke-SmokeHttp -Method POST -Path '/employees' -BearerToken $sCoord.accessToken -JsonBody (New-EmployeeBody -Name 'Outro Coord S3' -Email "smoke.s3.outrocoord@$Domain" -Department 'Tecnologia' -Role 'COORD')
    Write-Check '9b.' 'COORD-T cadastra COORD -> 403 (R003-06 CA-03)' (Test-Problem $coordPostCoord 403) (Get-ProblemSummary $coordPostCoord)
    $coordPostDup = Invoke-SmokeHttp -Method POST -Path '/employees' -BearerToken $sCoord.accessToken -JsonBody (New-EmployeeBody -Name 'Duplicado S3' -Email $tmA.email -Department 'Arquitetura' -Role 'TEAM_MEMBER')
    Write-Check '9b.' 'COORD-T cadastra em Arquitetura com e-mail já usado -> 403, não 409 (R003-03 CA-04)' (Test-Problem $coordPostDup 403) (Get-ProblemSummary $coordPostDup)
    $coordPostOk = Invoke-SmokeHttp -Method POST -Path '/employees' -BearerToken $sCoord.accessToken -JsonBody (New-EmployeeBody -Name 'Membro Novo S3' -Email "smoke.s3.membronovo@$Domain" -Department 'Tecnologia' -Role 'TEAM_MEMBER')
    $tmNew = $null
    if ($coordPostOk.Status -eq 201) { $tmNew = Read-EmployeeWithPassword $coordPostOk }
    Write-Check '9b.' 'COORD-T cadastra TEAM_MEMBER em Tecnologia -> 201 com senha temporária (R003-06 CA-02)' (($null -ne $tmNew) -and (Test-TemporaryPasswordFormat $tmNew.TemporaryPassword)) $(if ($tmNew) { Format-EmployeeSafe $tmNew } else { Get-ProblemSummary $coordPostOk })
    $coordPromote = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($tmT.id)" -BearerToken $sCoord.accessToken -JsonBody @{ role = 'COORD' }
    Write-Check '9b.' 'COORD-T promove TM-T a COORD -> 403 (R003-09 CA-03)' (Test-Problem $coordPromote 403) (Get-ProblemSummary $coordPromote)
    $coordSelfMixed = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($coordT.id)" -BearerToken $sCoord.accessToken -JsonBody ([ordered]@{ name = 'Coord Misto S3'; department = 'Arquitetura' })
    $coordAfterMixed = (Invoke-SmokeHttp -Method GET -Path "/employees/$($coordT.id)").Body | ConvertFrom-Json
    Write-Check '9b.' 'COORD-T muda o próprio nome e departamento juntos -> 403 e nada muda (R003-10 CA-01)' ((Test-Problem $coordSelfMixed 403) -and ($coordAfterMixed.name -ceq $coordT.name) -and ($coordAfterMixed.department -ceq 'Tecnologia')) "$(Get-ProblemSummary $coordSelfMixed); depois: name '$($coordAfterMixed.name)', department $($coordAfterMixed.department)"
    $coordSelfName = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($coordT.id)" -BearerToken $sCoord.accessToken -JsonBody ([ordered]@{ name = 'Coord Renomeado S3'; department = 'Tecnologia' })
    $csn = $null
    if ($coordSelfName.Status -eq 200) { $csn = $coordSelfName.Body | ConvertFrom-Json }
    Write-Check '9b.' 'COORD-T muda o próprio nome com departamento igual ao atual -> 200 com o registro (R003-09 CA-05, R003-10 CA-02)' (($null -ne $csn) -and ($csn.name -ceq 'Coord Renomeado S3') -and ($csn.department -ceq 'Tecnologia')) $(if ($csn) { "status 200, name '$($csn.name)'" } else { Get-ProblemSummary $coordSelfName })
    $coordDelSelf = Invoke-SmokeHttp -Method DELETE -Path "/employees/$($coordT.id)" -BearerToken $sCoord.accessToken
    Write-Check '9b.' 'COORD-T exclui a si mesmo -> 403 (R003-11 CA-02)' (Test-Problem $coordDelSelf 403) (Get-ProblemSummary $coordDelSelf)
    $coordResetSelf = Invoke-SmokeHttp -Method POST -Path "/employees/$($coordT.id)/password-reset" -BearerToken $sCoord.accessToken
    Write-Check '9b.' 'COORD-T redefine a própria senha pela rota de redefinição -> 403 (R003-13 CA-04)' (Test-Problem $coordResetSelf 403) (Get-ProblemSummary $coordResetSelf)

    if ($null -ne $tmNew) {
        $tmNewLogin = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $tmNew.id; password = $tmNew.TemporaryPassword } -NoAuth
        $tmNewToken = $null
        if ($tmNewLogin.Status -eq 200) { $tmNewToken = Read-TokenResponse $tmNewLogin }
        $reset = Invoke-SmokeHttp -Method POST -Path "/employees/$($tmNew.id)/password-reset" -BearerToken $sCoord.accessToken
        $resetObj = $null
        if ($reset.Status -eq 200) { $resetObj = Read-EmployeeWithPassword $reset }
        Write-Check '9b.' 'COORD-T redefine a senha do TEAM_MEMBER que cadastrou -> 200 com nova senha temporária e no-store (R003-13 CA-01)' (($null -ne $resetObj) -and (Test-TemporaryPasswordFormat $resetObj.TemporaryPassword) -and ($resetObj.TemporaryPassword -cne $tmNew.TemporaryPassword) -and ($reset.Headers['Cache-Control'] -match 'no-store')) $(if ($resetObj) { "status 200, $(Format-EmployeeSafe $resetObj), Cache-Control '$($reset.Headers['Cache-Control'])'" } else { Get-ProblemSummary $reset })
        if ($null -ne $tmNewToken) {
            $revoked = Invoke-SmokeHttp -Method POST -Path '/auth/logout' -BearerToken $tmNewToken.accessToken
            $revokedRefresh = Invoke-SmokeHttp -Method POST -Path '/auth/refresh' -JsonBody @{ refreshToken = $tmNewToken.refreshToken } -NoAuth
            Write-Check '9b.' 'sessão do alvo aberta antes da redefinição: access e refresh -> 401 (R003-13 CA-03)' ((Test-Problem $revoked 401) -and (Test-Problem $revokedRefresh 401)) "access: $($revoked.Status), refresh: $($revokedRefresh.Status)"
        }
        $coordStill = Invoke-SmokeHttp -Method GET -Path '/employees?size=1' -BearerToken $sCoord.accessToken
        Write-Check '9b.' 'sessão de quem redefiniu continua válida (R003-13 CA-07)' ($coordStill.Status -eq 200) "status $($coordStill.Status)"
        $oldTemp = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $tmNew.id; password = $tmNew.TemporaryPassword } -NoAuth
        Write-Check '9b.' 'login com a senha anterior à redefinição -> 401 (R003-13 CA-02)' (Test-Problem $oldTemp 401) (Get-ProblemSummary $oldTemp)
        if ($null -ne $resetObj) {
            $newTemp = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $tmNew.id; password = $resetObj.TemporaryPassword } -NoAuth
            $nt = $null
            if ($newTemp.Status -eq 200) { $nt = Read-TokenResponse $newTemp }
            Write-Check '9b.' 'login com a nova senha temporária -> 200 com troca obrigatória (R003-13 CA-02, R003-14 CA-01)' (($null -ne $nt) -and ($nt.passwordChangeRequired -eq $true)) "status $($newTemp.Status)"
        }
    }

    # MANAGER (R003-09 CA-01 a CA-04, R003-11 CA-03, R003-12, R003-08)
    $mgrSeesMgrA = Invoke-SmokeHttp -Method GET -Path "/employees/$($mgrA.id)" -BearerToken $sMgr.accessToken
    Write-Check '9b.' 'MGR-T consulta MGR-A -> 200 (vê todos os ativos, R003-02 CA-03)' ($mgrSeesMgrA.Status -eq 200) "status $($mgrSeesMgrA.Status)"
    $mgrDelMgrA = Invoke-SmokeHttp -Method DELETE -Path "/employees/$($mgrA.id)" -BearerToken $sMgr.accessToken
    Write-Check '9b.' 'MGR-T exclui MGR-A -> 403 (R003-11 CA-03)' (Test-Problem $mgrDelMgrA 403) (Get-ProblemSummary $mgrDelMgrA)
    $mgrPatchMgrA = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($mgrA.id)" -BearerToken $sMgr.accessToken -JsonBody @{ name = 'Gerente Alterado S3' }
    Write-Check '9b.' 'MGR-T altera o nome de MGR-A -> 403 (R003-09 CA-01)' (Test-Problem $mgrPatchMgrA 403) (Get-ProblemSummary $mgrPatchMgrA)
    $mgrPromote = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($coordT.id)" -BearerToken $sMgr.accessToken -JsonBody @{ role = 'MANAGER' }
    Write-Check '9b.' 'MGR-T promove COORD-T a MANAGER -> 403 (R003-09 CA-04)' (Test-Problem $mgrPromote 403) (Get-ProblemSummary $mgrPromote)
    $mgrPostMgr = Invoke-SmokeHttp -Method POST -Path '/employees' -BearerToken $sMgr.accessToken -JsonBody (New-EmployeeBody -Name 'Outro Gerente S3' -Email "smoke.s3.outrogerente@$Domain" -Department 'Tecnologia' -Role 'MANAGER')
    Write-Check '9b.' 'MGR-T cadastra MANAGER -> 403 (R003-06 CA-04)' (Test-Problem $mgrPostMgr 403) (Get-ProblemSummary $mgrPostMgr)
    $mgrSelfRole = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($mgrT.id)" -BearerToken $sMgr.accessToken -JsonBody @{ role = 'COORD' }
    Write-Check '9b.' 'MGR-T muda o próprio cargo -> 403 (R003-09 CA-07)' (Test-Problem $mgrSelfRole 403) (Get-ProblemSummary $mgrSelfRole)
    $mgrEmpty = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($tmA.id)" -BearerToken $sMgr.accessToken -JsonBody '{}'
    Write-Check '9b.' 'PATCH com {} -> 400 "Informe ao menos um dos campos" (R003-08 CA-04)' ((Test-Problem $mgrEmpty 400) -and ($mgrEmpty.Body -match 'Informe ao menos um dos campos')) (Get-ProblemSummary $mgrEmpty)
    $mgrNull = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($tmA.id)" -BearerToken $sMgr.accessToken -JsonBody '{"name":null}'
    $mgrStatus = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($tmA.id)" -BearerToken $sMgr.accessToken -JsonBody '{"status":"INACTIVE"}'
    Write-Check '9b.' 'PATCH com null ou com status -> 400 (R003-08 CA-02)' ((Test-Problem $mgrNull 400) -and (Test-Problem $mgrStatus 400)) "null: $($mgrNull.Status), status: $($mgrStatus.Status)"
    $mgrDupEmail = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($tmA.id)" -BearerToken $sMgr.accessToken -JsonBody @{ email = $tmT.email.ToUpperInvariant() }
    Write-Check '9b.' 'MGR-T muda o e-mail de TM-A para um já usado -> 409 (R003-03 CA-05)' (Test-Problem $mgrDupEmail 409) (Get-ProblemSummary $mgrDupEmail)
    $mgrTransfer = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($tmA.id)" -BearerToken $sMgr.accessToken -JsonBody ([ordered]@{ department = 'E-commerce'; email = " Smoke.S3.TMA.Nova@$($Domain.ToUpperInvariant()) " })
    $mt = $null
    if ($mgrTransfer.Status -eq 200) { $mt = $mgrTransfer.Body | ConvertFrom-Json }
    Write-Check '9b.' 'MGR-T transfere TM-A e troca o e-mail -> 200, e-mail normalizado (R003-09 CA-02, R003-08 CA-01 e CA-06)' (($null -ne $mt) -and ($mt.department -ceq 'E-commerce') -and ($mt.email -ceq "smoke.s3.tma.nova@$Domain") -and ($mt.name -ceq $tmA.name)) $(if ($mt) { "status 200, department $($mt.department), email $($mt.email)" } else { Get-ProblemSummary $mgrTransfer })
    $mgrDelTmA = Invoke-SmokeHttp -Method DELETE -Path "/employees/$($tmA.id)" -BearerToken $sMgr.accessToken
    Write-Check '9b.' 'MGR-T exclui TM-A -> 204 (R003-11 CA-01)' ($mgrDelTmA.Status -eq 204) "status $($mgrDelTmA.Status)"
    $getInactive = Invoke-SmokeHttp -Method GET -Path "/employees/$($tmA.id)"
    Write-Check '9b.' 'GET de inativo, mesmo pelo ADMIN -> 404 (R003-02 CA-05)' (Test-Problem $getInactive 404) (Get-ProblemSummary $getInactive)
    $tmReact = Invoke-SmokeHttp -Method POST -Path "/employees/$($tmA.id)/reactivate" -BearerToken $sTm.accessToken
    Write-Check '9b.' 'TM-T reativa TM-A -> 404 (R003-12 CA-06)' (Test-Problem $tmReact 404) (Get-ProblemSummary $tmReact)
    $react = Invoke-SmokeHttp -Method POST -Path "/employees/$($tmA.id)/reactivate" -BearerToken $sMgr.accessToken
    $ro = $null
    if ($react.Status -eq 200) { $ro = Read-EmployeeWithPassword $react }
    Write-Check '9b.' 'MGR-T reativa TM-A -> 200, mesma funcional, ACTIVE, nova senha temporária e no-store (R003-12 CA-01)' (($null -ne $ro) -and ($ro.id -eq $tmA.id) -and ($ro.status -ceq 'ACTIVE') -and ($ro.department -ceq 'E-commerce') -and (Test-TemporaryPasswordFormat $ro.TemporaryPassword) -and ($react.Headers['Cache-Control'] -match 'no-store')) $(if ($ro) { "status 200, $(Format-EmployeeSafe $ro), Cache-Control '$($react.Headers['Cache-Control'])'" } else { Get-ProblemSummary $react })
    $reactAgain = Invoke-SmokeHttp -Method POST -Path "/employees/$($tmA.id)/reactivate" -BearerToken $sMgr.accessToken
    Write-Check '9b.' 'reativar de novo (já ativo) -> 409 "O funcionário já está ativo." (R003-12 CA-03)' ((Test-Problem $reactAgain 409) -and ($reactAgain.Body -match 'já está ativo')) (Get-ProblemSummary $reactAgain)
    $reactSelf = Invoke-SmokeHttp -Method POST -Path "/employees/$($mgrT.id)/reactivate" -BearerToken $sMgr.accessToken
    Write-Check '9b.' 'MGR-T reativa a si mesmo -> 403, não 409 (R003-12 CA-04)' (Test-Problem $reactSelf 403) (Get-ProblemSummary $reactSelf)
    if ($null -ne $ro) {
        $oldLogin = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $tmA.id; password = $tmA.TemporaryPassword } -NoAuth
        $newLogin = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $tmA.id; password = $ro.TemporaryPassword } -NoAuth
        $nl = $null
        if ($newLogin.Status -eq 200) { $nl = Read-TokenResponse $newLogin }
        Write-Check '9b.' 'reativado: senha anterior -> 401; nova senha temporária -> 200 com troca obrigatória (R003-12 CA-02)' ((Test-Problem $oldLogin 401) -and ($null -ne $nl) -and ($nl.passwordChangeRequired -eq $true)) "anterior: $($oldLogin.Status), nova: $($newLogin.Status)"
    }

    # R003-15: rebaixar COORD-T vale na próxima requisição, com o mesmo access token
    $demote = Invoke-SmokeHttp -Method PATCH -Path "/employees/$($coordT.id)" -JsonBody @{ role = 'TEAM_MEMBER' }
    Write-Check '9b.' 'ADMIN rebaixa COORD-T a TEAM_MEMBER -> 200 (R003-09 CA-04)' ($demote.Status -eq 200) "status $($demote.Status)"
    $oldTokenGet = Invoke-SmokeHttp -Method GET -Path "/employees/$($tmT.id)" -BearerToken $sCoord.accessToken
    $oldTokenPost = Invoke-SmokeHttp -Method POST -Path '/employees' -BearerToken $sCoord.accessToken -JsonBody (New-EmployeeBody -Name 'Depois Rebaixado S3' -Email "smoke.s3.depoisrebaixado@$Domain" -Department 'Tecnologia' -Role 'TEAM_MEMBER')
    Write-Check '9b.' 'com o token antigo, o ex-COORD recebe 404 no GET de TM-T e 403 no POST (R003-15 CA-02, Dúvida 5: sessão continua)' ((Test-Problem $oldTokenGet 404) -and (Test-Problem $oldTokenPost 403)) "GET: $($oldTokenGet.Status), POST: $($oldTokenPost.Status)"

    # ---- 10. OpenAPI
    Write-Section '10. OpenAPI e Swagger UI (R001-14 CA-01, R002-22 CA-03, R002-26 CA-01, R003-21 CA-01)'
    $docs = Invoke-SmokeHttp -Method GET -Path '/v3/api-docs' -NoAuth
    Write-Check '10.' '/v3/api-docs responde 200 sem token' ($docs.Status -eq 200) "status $($docs.Status)"
    if ($docs.Status -eq 200) {
        $api = $docs.Body | ConvertFrom-Json
        $employeePaths = @('/employees', '/employees/{id}', '/employees/{id}/reactivate', '/employees/{id}/password-reset')
        $ops = @()
        foreach ($ep in $employeePaths) {
            $node = $api.paths.$ep
            if ($null -ne $node) { $ops += @($node.PSObject.Properties.Name | Where-Object { @('get', 'post', 'put', 'patch', 'delete') -contains $_ } | ForEach-Object { "$($_.ToUpper()) $ep" }) }
        }
        $expectedOps = @('POST /employees', 'GET /employees', 'GET /employees/{id}', 'PATCH /employees/{id}', 'DELETE /employees/{id}', 'POST /employees/{id}/reactivate', 'POST /employees/{id}/password-reset')
        $opsOk = ($ops.Count -eq $expectedOps.Count) -and (@($expectedOps | Where-Object { $ops -notcontains $_ }).Count -eq 0)
        Write-Check '10.' '7 operações de /employees: POST, GET; GET, PATCH e DELETE por id; reativação; redefinição (R003-21 CA-01)' $opsOk ("operações: " + ($ops -join ', '))
        function Get-ResponseCodes { param([object]$Operation) if ($null -eq $Operation) { return @() } return @($Operation.responses.PSObject.Properties.Name) }
        $coll = $api.paths.'/employees'
        $item = $api.paths.'/employees/{id}'
        $postResp = Get-ResponseCodes $coll.post
        $getResp = Get-ResponseCodes $coll.get
        $getIdResp = Get-ResponseCodes $item.get
        $patchResp = Get-ResponseCodes $item.patch
        $delResp = Get-ResponseCodes $item.delete
        $reactResp = Get-ResponseCodes $api.paths.'/employees/{id}/reactivate'.post
        $resetResp = Get-ResponseCodes $api.paths.'/employees/{id}/password-reset'.post
        function Test-Codes { param([string[]]$Have, [string[]]$Need) return (@($Need | Where-Object { $Have -notcontains $_ }).Count -eq 0) }
        $errOk = (Test-Codes $postResp @('201', '400', '401', '403', '409')) -and (Test-Codes $getResp @('400', '401')) -and (Test-Codes $getIdResp @('200', '401', '404')) -and (Test-Codes $patchResp @('200', '400', '401', '403', '404', '409')) -and (Test-Codes $delResp @('204', '401', '403', '404', '409')) -and (Test-Codes $reactResp @('200', '401', '403', '404', '409')) -and (Test-Codes $resetResp @('200', '401', '403', '404'))
        Write-Check '10.' 'respostas documentadas: POST 201/400/401/403/409; GET 400/401; GET id 200/401/404; PATCH 200/400/401/403/404/409; DELETE 204/401/403/404/409; reativação 200/401/403/404/409; redefinição 200/401/403/404' $errOk ("POST: " + ($postResp -join ',') + " | GET: " + ($getResp -join ',') + " | GET id: " + ($getIdResp -join ',') + " | PATCH: " + ($patchResp -join ',') + " | DELETE: " + ($delResp -join ',') + " | reativação: " + ($reactResp -join ',') + " | redefinição: " + ($resetResp -join ','))
        $tempDoc = $docs.Body -match '"temporaryPassword"'
        Write-Check '10.' 'esquema com temporaryPassword documentado (R003-21 CA-01)' $tempDoc "temporaryPassword no documento: $tempDoc"
        $problemRef = $docs.Body -match '"#/components/schemas/ProblemDetail"'
        Write-Check '10.' 'erros referenciam o esquema ProblemDetail' $problemRef "ProblemDetail referenciado: $problemRef"
        $authPaths = @('/auth/login', '/auth/refresh', '/auth/logout', '/auth/change-password')
        $authFound = @($authPaths | Where-Object { $null -ne $api.paths.$_.post })
        Write-Check '10.' 'quatro rotas POST /auth documentadas (R002-26 CA-01)' ($authFound.Count -eq 4) ("encontradas: " + ($authFound -join ', '))
        $schemes = $api.components.securitySchemes
        $bearer = @()
        if ($null -ne $schemes) { $bearer = @($schemes.PSObject.Properties | Where-Object { $_.Value.type -eq 'http' -and $_.Value.scheme -eq 'bearer' } | ForEach-Object { $_.Name }) }
        Write-Check '10.' 'esquema de segurança HTTP bearer no OpenAPI (Bearer no Swagger UI)' ($bearer.Count -ge 1) ("esquemas bearer: " + ($bearer -join ', '))
    }
    $ui = Invoke-SmokeHttp -Method GET -Path '/swagger-ui.html' -NoAuth
    Write-Check '10.' '/swagger-ui.html responde 200 sem token (após redirecionamento)' (($ui.Status -eq 200) -and ($ui.Body -match 'swagger-ui')) "status $($ui.Status), URL final $($ui.FinalUri)"

    # ---- 11. Usuário não root
    Write-Section '11. Container da aplicação sem root (R001-15 CA-02)'
    $appContainer = (@(Invoke-Compose -Arguments @('ps', '-q', 'app')) | Select-Object -First 1)
    $configUser = (& docker inspect --format '{{.Config.User}}' $appContainer) -join ''
    Write-Check '11.' 'docker inspect Config.User = app ou app:app' (@('app', 'app:app') -contains $configUser) "Config.User: '$configUser'"
    $uid = (Invoke-Compose -Arguments @('exec', '-T', 'app', 'id')) -join ''
    Write-Check '11.' 'id dentro do container não é 0' (($uid -match 'uid=(\d+)') -and ([int]$Matches[1] -ne 0)) "id: $uid"

    # ---- 12. Porta do banco
    Write-Section '12. Porta do banco publicada só em 127.0.0.1'
    $dbPort = (@(Invoke-Compose -Arguments @('port', 'db', '5432')) | ForEach-Object { "$_" }) -join ' '
    Write-Check '12.' 'docker compose port db 5432 em 127.0.0.1' ($dbPort -match "^127\.0\.0\.1:$($env:DB_HOST_PORT)$") "port: $dbPort"
    $dbContainer = (@(Invoke-Compose -Arguments @('ps', '-q', 'db')) | Select-Object -First 1)
    $bindingsJson = (& docker inspect --format '{{json .HostConfig.PortBindings}}' $dbContainer) -join ''
    $bindings = $bindingsJson | ConvertFrom-Json
    $hostIps = @()
    foreach ($p in $bindings.PSObject.Properties) { foreach ($b in @($p.Value)) { $hostIps += "$($p.Name)->$($b.HostIp):$($b.HostPort)" } }
    $allLocal = ($hostIps.Count -gt 0) -and (@($hostIps | Where-Object { $_ -notmatch '->127\.0\.0\.1:' }).Count -eq 0)
    Write-Check '12.' 'docker inspect PortBindings só com HostIp 127.0.0.1' $allLocal ("bindings: " + ($hostIps -join ', '))

    # ---- 12b. Porta da aplicação: todas as interfaces a partir da spec 003 (R003-20; antes, R001-15 CA-04)
    Write-Section '12b. Porta da aplicação publicada em todas as interfaces (R003-20 CA-01)'
    $appBindingsJson = (& docker inspect --format '{{json .HostConfig.PortBindings}}' $appContainer) -join ''
    $appBindings = $appBindingsJson | ConvertFrom-Json
    $appHostIps = @()
    foreach ($p in $appBindings.PSObject.Properties) { foreach ($b in @($p.Value)) { $appHostIps += "$($p.Name)->$($b.HostIp):$($b.HostPort)" } }
    # HostIp vazio (ou 0.0.0.0/::) = todas as interfaces; nenhuma publicação restrita a 127.0.0.1.
    $appAllInterfaces = ($appHostIps.Count -gt 0) -and (@($appHostIps | Where-Object { $_ -notmatch "->(|0\.0\.0\.0|::):$($env:APP_PORT)$" }).Count -eq 0)
    Write-Check '12b.' 'docker inspect PortBindings da aplicação sem HostIp (todas as interfaces)' $appAllInterfaces ("bindings: " + ($appHostIps -join ', '))

    # ---- 12c. Rota inexistente, método não aceito e URL recusada
    Write-Section '12c. 404, 405, 401 por padrão e 400 do firewall (R001-12 CA-03, R002-22)'
    $nf = Invoke-SmokeHttp -Method GET -Path '/inexistente'
    Write-Check '12c.' 'GET /inexistente com Bearer -> 404 problem+json "Recurso não encontrado"' (($nf.Status -eq 404) -and ($nf.Headers['Content-Type'] -like 'application/problem+json*') -and ($nf.Body -match 'Recurso não encontrado')) "status $($nf.Status), corpo $($nf.Body)"
    $nfNoAuth = Invoke-SmokeHttp -Method GET -Path '/inexistente' -NoAuth
    Write-Check '12c.' 'GET /inexistente sem token -> 401 (negação por padrão, Dúvida 1 do design)' (Test-Problem $nfNoAuth 401) (Get-ProblemSummary $nfNoAuth)
    # Spec 003: GET /employees/{id} passou a existir (R003-05 CA-04); o 405 agora vale para PUT.
    $na = Invoke-SmokeHttp -Method PUT -Path '/employees/123456789' -JsonBody @{ name = 'Qualquer' }
    Write-Check '12c.' 'PUT /employees/{id} com Bearer -> 405 problem+json "Método não permitido" com Allow: GET, PATCH, DELETE' (($na.Status -eq 405) -and ($na.Headers['Content-Type'] -like 'application/problem+json*') -and ($na.Body -match 'Método não permitido') -and ($na.Headers['Allow'] -match 'GET') -and ($na.Headers['Allow'] -match 'PATCH') -and ($na.Headers['Allow'] -match 'DELETE')) "status $($na.Status), Allow $($na.Headers['Allow']), corpo $($na.Body)"
    $gid = Invoke-SmokeHttp -Method GET -Path '/employees/123456789'
    Write-Check '12c.' 'GET /employees/{id} inexistente -> 404 "Funcionário não encontrado." (não mais 405; R003-05 CA-04)' ((Test-Problem $gid 404) -and ($gid.Body -match 'Funcionário não encontrado')) (Get-ProblemSummary $gid)
    $semi = Invoke-SmokeHttp -Method GET -Path '/employees;x=1'
    Write-Check '12c.' "';' na URL -> 400 problem+json do firewall, sem ecoar a URI" ((Test-Problem $semi 400) -and ($semi.Body -notmatch 'x=1')) (Get-ProblemSummary $semi)

    # ---- 12d. Refresh, reutilização e logout
    Write-Section '12d. Refresh, reutilização do refresh e logout (R002-10, R002-12, R002-15)'
    $r1 = $script:Auth.Refresh
    $a1 = $script:Auth.Access
    $rf = Invoke-SmokeHttp -Method POST -Path '/auth/refresh' -JsonBody @{ refreshToken = $r1 } -NoAuth
    $tr = $null
    if ($rf.Status -eq 200) { $tr = Read-TokenResponse $rf }
    $rotOk = ($null -ne $tr) -and ($tr.refreshToken -cne $r1) -and ($tr.accessToken -cne $a1) -and ($rf.Headers['Cache-Control'] -match 'no-store') -and (-not $rf.Headers.ContainsKey('Set-Cookie'))
    Write-Check '12d.' 'refresh -> 200 com tokens novos e diferentes, Cache-Control: no-store (R002-10 CA-01)' $rotOk $(if ($tr) { "status 200, Cache-Control '$($rf.Headers['Cache-Control'])' (tokens não exibidos)" } else { Get-ProblemSummary $rf })
    if ($null -ne $tr) {
        Set-CurrentAuth $tr
        $useNew = Invoke-SmokeHttp -Method GET -Path '/employees?size=1'
        Write-Check '12d.' 'novo access token funciona em GET /employees -> 200' ($useNew.Status -eq 200) "status $($useNew.Status)"
        $reuse = Invoke-SmokeHttp -Method POST -Path '/auth/refresh' -JsonBody @{ refreshToken = $r1 } -NoAuth
        Write-Check '12d.' 'reutilizar o refresh antigo -> 401 (R002-12 CA-01)' (Test-Problem $reuse 401) (Get-ProblemSummary $reuse)
        $afterReuse = Invoke-SmokeHttp -Method GET -Path '/employees?size=1' -BearerToken $tr.accessToken
        Write-Check '12d.' 'após a reutilização, o access token novo também é recusado -> 401 (R002-12 CA-03)' (Test-Problem $afterReuse 401) (Get-ProblemSummary $afterReuse)
        $r2 = Invoke-SmokeHttp -Method POST -Path '/auth/refresh' -JsonBody @{ refreshToken = $tr.refreshToken } -NoAuth
        Write-Check '12d.' 'após a reutilização, o refresh novo é recusado -> 401 (R002-12 CA-02)' (Test-Problem $r2 401) (Get-ProblemSummary $r2)
    }

    $login3 = Invoke-SmokeHttp -Method POST -Path '/auth/login' -JsonBody @{ id = $adminId; password = $newPassword } -NoAuth
    $t3 = $null
    if ($login3.Status -eq 200) { $t3 = Read-TokenResponse $login3 }
    Write-Check '12d.' 'novo login para testar o logout -> 200' ($null -ne $t3) "status $($login3.Status)"
    if ($null -ne $t3) {
        Set-CurrentAuth $t3
        $lo = Invoke-SmokeHttp -Method POST -Path '/auth/logout'
        Write-Check '12d.' 'POST /auth/logout com Bearer -> 204 (R002-15 CA-01)' (($lo.Status -eq 204) -and [string]::IsNullOrEmpty($lo.Body)) "status $($lo.Status)"
        $afterLogout = Invoke-SmokeHttp -Method GET -Path '/employees' -BearerToken $t3.accessToken
        Write-Check '12d.' 'access token após o logout -> 401 em GET /employees (R002-15 CA-02)' (Test-Problem $afterLogout 401) (Get-ProblemSummary $afterLogout)
        $refreshAfterLogout = Invoke-SmokeHttp -Method POST -Path '/auth/refresh' -JsonBody @{ refreshToken = $t3.refreshToken } -NoAuth
        Write-Check '12d.' 'refresh da sessão encerrada -> 401 (R002-15 CA-03)' (Test-Problem $refreshAfterLogout 401) (Get-ProblemSummary $refreshAfterLogout)
        $logoutAgain = Invoke-SmokeHttp -Method POST -Path '/auth/logout' -BearerToken $t3.accessToken
        Write-Check '12d.' 'segundo logout com o mesmo token -> 401 (R002-15 CA-05)' (Test-Problem $logoutAgain 401) (Get-ProblemSummary $logoutAgain)
        $script:Auth = $null
    }
    $logoutNoAuth = Invoke-SmokeHttp -Method POST -Path '/auth/logout' -NoAuth
    Write-Check '12d.' 'logout sem token -> 401 (R002-15 CA-05)' (Test-Problem $logoutNoAuth 401) (Get-ProblemSummary $logoutNoAuth)
    Write-Check '12d.' "nenhuma resposta trouxe Set-Cookie (R002-22 CA-04; $($script:ResponseCount) respostas)" ($script:SetCookieSeen.Count -eq 0) $(if ($script:SetCookieSeen.Count -eq 0) { 'nenhum Set-Cookie' } else { 'em: ' + ($script:SetCookieSeen -join ', ') })

    # ---- 13. Logs sem e-mails, senhas, tokens nem hashes
    Write-Section '13. Logs da aplicação sem dados pessoais nem segredos (R002-24 CA-02)'
    $finalLog = (Invoke-Compose -Arguments @('logs', '--no-color', 'app')) -join "`n"
    $emailHits = [regex]::Matches($finalLog, [regex]::Escape("@$Domain"), 'IgnoreCase').Count
    Write-Check '13.' "logs não contêm '@$Domain'" ($emailHits -eq 0) "ocorrências: $emailHits"
    $smokeHits = [regex]::Matches($finalLog, 'smoke\.(e\d{2}|paralelo|troca|s3)', 'IgnoreCase').Count
    Write-Check '13.' 'logs não contêm a parte local dos e-mails cadastrados' ($smokeHits -eq 0) "ocorrências: $smokeHits"
    $pwdHit = $finalLog.Contains($env:POSTGRES_PASSWORD)
    Write-Check '13.' 'logs não contêm a senha do banco (valor não exibido)' (-not $pwdHit) "encontrada: $pwdHit"
    $secretHits = @($script:Secrets | Where-Object { -not [string]::IsNullOrEmpty($_) -and $finalLog.Contains($_) }).Count
    Write-Check '13.' "logs não contêm senhas do ADMIN e dos funcionários, senhas temporárias, tokens nem a chave do JWT ($($script:Secrets.Count) valores conferidos, não exibidos; R003-18 CA-02)" ($secretHits -eq 0) "encontrados: $secretHits"
    $hashHits = [regex]::Matches($finalLog, '\$2[aby]\$\d{2}\$').Count
    Write-Check '13.' 'logs sem hash BCrypt' ($hashHits -eq 0) "ocorrências: $hashHits"
    $detailHits = [regex]::Matches($finalLog, 'Key \(').Count
    Write-Check '13.' "logs sem o detalhe 'Key (...)=(...)' do PostgreSQL (logServerErrorDetail=false)" ($detailHits -eq 0) "ocorrências: $detailHits"
    $errLines = @([regex]::Matches($finalLog, '[^\n]*\sERROR\s[^\n]*') | ForEach-Object { $_.Value.Trim() })
    $unexpected = @($errLines | Where-Object { $_ -notmatch 'SqlExceptionHelper\s+: ERROR: duplicate key value violates unique constraint "uk_employees_email"' })
    Write-Host "         linhas ERROR nos logs: $($errLines.Count)"
    foreach ($l in $errLines) { Write-Host "           $l" }
    Write-Check '13.' "linhas ERROR (se houver) são só a violação de uk_employees_email das corridas do item 9 (máx. $rounds)" (($unexpected.Count -eq 0) -and ($errLines.Count -le $rounds)) "ERROR: $($errLines.Count); inesperadas: $($unexpected.Count)"
} catch {
    Write-Host ''
    Write-Host "Execução interrompida: $($_.Exception.Message)"
    $script:Fail++
    $script:Failures.Add("interrupção: $($_.Exception.Message)")
} finally {
    if ($composeStarted -and -not $KeepRunning) {
        Write-Section 'Descida'
        Write-Host "Comando: docker compose -p $ProjectName down (sem -v; o volume é preservado)"
        Invoke-Compose -Arguments @('down')
        Write-Host "Código de saída do down: $LASTEXITCODE"
        $remaining = (& docker volume ls --filter "name=$VolumeName" --format '{{.Name}}') -join ', '
        Write-Host "Volume preservado: $remaining"
    }
    if ($KeepRunning -and $composeStarted) {
        Write-Host ''
        Write-Host '-KeepRunning: o ambiente continua no ar. As senhas do ADMIN desta execução não são exibidas;'
        Write-Host 'para parar, use docker compose -p <projeto> down (com as mesmas variáveis definidas, por causa do :? da chave e das credenciais da spec 006).'
    }
    # Restaura as variáveis da sessão: nenhum segredo desta execução fica no ambiente de quem chamou.
    $env:APP_SECURITY_JWT_PRIVATE_KEY = $previousJwtKey
    $env:APP_SECURITY_ADMIN_INITIAL_PASSWORD = $previousAdminPassword
    $env:APP_SECURITY_JWT_ISSUER = $previousIssuer
    $env:APP_SECURITY_ACTUATOR_USERNAME = $previousActuatorUser
    $env:APP_SECURITY_ACTUATOR_PASSWORD = $previousActuatorSecret
    $env:ADMIN_SERVER_USERNAME = $previousAdminUiUser
    $env:ADMIN_SERVER_PASSWORD = $previousAdminUiSecret
    $script:Secrets.Clear()
    $initialPassword = $null; $newPassword = $null; $wrongPassword = $null; $jwtKey = $null; $script:Auth = $null
    $actuatorSecret = $null; $adminUiSecret = $null
    Write-Host ''
    Write-Host '=== Resumo ==='
    Write-Host "OK: $($script:Ok)"
    Write-Host "FALHAS: $($script:Fail)"
    foreach ($f in $script:Failures) { Write-Host " - $f" }
}

if ($script:Fail -gt 0) { $exitCode = 1 }
exit $exitCode
