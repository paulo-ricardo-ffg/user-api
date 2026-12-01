<#
.SYNOPSIS
    Teste de fumaça das specs 001 (T22) e 002 (T26) contra a aplicação completa no Docker Compose.

.DESCRIPTION
    Sobe db + app com "docker compose up --build -d", espera a aplicação responder e verifica os
    critérios que dependem do ambiente real.

    Spec 001: Flyway (R001-13), departamentos (R001-06 CA-03), cadastro (R001-08), paginação,
    ordenação e filtros no banco (R001-09, R001-10), exclusão lógica (R001-11), unicidade do e-mail
    inclusive em cadastros simultâneos (R001-05), OpenAPI (R001-14), usuário não root e portas do
    banco e da aplicação só em 127.0.0.1 (R001-15), 404 e 405 em português (R001-12 CA-03) e
    ausência de e-mails nos logs.

    Spec 002: funcional do primeiro ADMIN lida no log (R002-21), login, troca de senha obrigatória
    (403 em /employees antes da troca, R002-19), troca de senha e novo login (R002-16), Bearer em
    todas as chamadas de /employees (R002-22), refresh com rotação e reutilização (R002-10, R002-12),
    logout (R002-15), ausência de Set-Cookie e de senhas, tokens e hashes nos logs (R002-24).

    Credenciais do banco: o script NÃO tem valor embutido. Exige POSTGRES_USER e POSTGRES_PASSWORD no
    ambiente da sessão (valores fictícios). Não lê nem cria o arquivo .env.

    Segredos da autenticação: o script gera a cada execução, só em memória, uma chave RSA de 3072 bits
    (CNG efêmera, nenhum arquivo é gravado) e senhas aleatórias para o ADMIN. Nenhum desses valores é
    impresso. Eles são passados ao Compose por variáveis de ambiente do processo e, no fim, as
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

# ---------------------------------------------------------------- segredos da execução
# Guardados para restaurar no fim: o script não deixa valores próprios na sessão de quem o chamou.
$previousJwtKey = $env:APP_SECURITY_JWT_PRIVATE_KEY
$previousAdminPassword = $env:APP_SECURITY_ADMIN_INITIAL_PASSWORD
$previousIssuer = $env:APP_SECURITY_JWT_ISSUER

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

# ---------------------------------------------------------------- execução
$exitCode = 0
$composeStarted = $false
$rounds = 5
try {
    Write-Host "Fumaça specs 001 (T22) e 002 (T26) - projeto Compose: $ProjectName"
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
    $flywayLine = ([regex]::Match($startupLog, '[^\n]*Migrating schema[^\n]*"3 - [^\n]*')).Value
    $allVersions = ($startupLog -match 'Migrating schema "public" to version "1 - create departments and employees"') -and ($startupLog -match 'Migrating schema "public" to version "2 - create accounts and sessions"') -and ($startupLog -match 'Migrating schema "public" to version "3 - fix accounts employee link check"')
    Write-Check '2.' 'Flyway migra o schema para V1, V2 e V3' $allVersions $flywayLine.Trim()
    $appliedLine = ([regex]::Match($startupLog, '[^\n]*Successfully applied[^\n]*')).Value
    Write-Check '2.' 'Flyway aplicou exatamente 3 migrations' ($startupLog -match 'Successfully applied 3 migrations') $appliedLine.Trim()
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
    if ($post.Status -eq 201) { $emp = $post.Body | ConvertFrom-Json }
    $loc = $post.Headers['Location']
    Write-Check '4.' 'Location = /employees/{id}' (($null -ne $emp) -and ($loc -eq "/employees/$($emp.id)")) "Location: $loc"
    Write-Host "         corpo: $($post.Body)"
    if ($null -ne $emp) {
        Write-Check '4.' 'id com 9 dígitos (100000000-999999999)' ($emp.id -match '^[1-9][0-9]{8}$') "id: $($emp.id)"
        $expectedEmail = "smoke.e00.bruno.almeida@$Domain"
        $bodyOk = ($emp.name -ceq 'Bruno Almeida') -and ($emp.email -ceq $expectedEmail) -and ($emp.department -ceq 'Tecnologia') -and ($emp.role -ceq 'TEAM_MEMBER') -and ($emp.status -ceq 'ACTIVE')
        Write-Check '4.' 'corpo com name, email normalizado, department, role e status ACTIVE' $bodyOk "email: $($emp.email)"
        $props = @($emp.PSObject.Properties.Name)
        $forbidden = @($props | Where-Object { @('version', 'createdAt', 'updatedAt') -contains $_ })
        Write-Check '4.' 'resposta sem version, createdAt e updatedAt' ($forbidden.Count -eq 0) ("propriedades: " + ($props -join ', '))
        $created.Add([pscustomobject]@{ id = $emp.id; name = $emp.name; email = $emp.email; department = $emp.department; role = $emp.role })
        $acc = Invoke-Psql -Sql "SELECT type || '|' || coalesce(employee_id, '-') || '|' || (password_hash IS NULL) FROM accounts WHERE id = '$($emp.id)'"
        Write-Check '4.' 'cadastro cria a conta EMPLOYEE com a mesma funcional e sem senha (psql, R002-02)' (($acc.Count -eq 1) -and ($acc[0] -eq "EMPLOYEE|$($emp.id)|true")) ("psql: " + ($acc -join ' '))
    }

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
            $e = $r.Body | ConvertFrom-Json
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

    # ---- 10. OpenAPI
    Write-Section '10. OpenAPI e Swagger UI (R001-14 CA-01, R002-22 CA-03, R002-26 CA-01)'
    $docs = Invoke-SmokeHttp -Method GET -Path '/v3/api-docs' -NoAuth
    Write-Check '10.' '/v3/api-docs responde 200 sem token' ($docs.Status -eq 200) "status $($docs.Status)"
    if ($docs.Status -eq 200) {
        $api = $docs.Body | ConvertFrom-Json
        $coll = $api.paths.'/employees'
        $item = $api.paths.'/employees/{id}'
        $ops = @()
        if ($null -ne $coll) { $ops += @($coll.PSObject.Properties.Name | ForEach-Object { "$($_.ToUpper()) /employees" }) }
        if ($null -ne $item) { $ops += @($item.PSObject.Properties.Name | ForEach-Object { "$($_.ToUpper()) /employees/{id}" }) }
        $opsOk = ($null -ne $coll.post) -and ($null -ne $coll.get) -and ($null -ne $item.delete) -and ($ops.Count -eq 3)
        Write-Check '10.' '3 operações: POST e GET /employees, DELETE /employees/{id}' $opsOk ("operações: " + ($ops -join ', '))
        $postResp = @(); $getResp = @(); $delResp = @()
        if ($null -ne $coll.post) { $postResp = @($coll.post.responses.PSObject.Properties.Name) }
        if ($null -ne $coll.get) { $getResp = @($coll.get.responses.PSObject.Properties.Name) }
        if ($null -ne $item.delete) { $delResp = @($item.delete.responses.PSObject.Properties.Name) }
        $errOk = (($postResp -contains '400') -and ($postResp -contains '409') -and ($getResp -contains '400') -and ($delResp -contains '404') -and ($delResp -contains '409'))
        Write-Check '10.' 'respostas de erro documentadas (POST 400/409, GET 400, DELETE 404/409)' $errOk ("POST: " + ($postResp -join ',') + " | GET: " + ($getResp -join ',') + " | DELETE: " + ($delResp -join ','))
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

    # ---- 12b. Porta da aplicação (T28 da spec 001, item 4; continua até o fim da spec 003)
    Write-Section '12b. Porta da aplicação publicada só em 127.0.0.1 até a spec 003 (R001-15 CA-04)'
    $appPort = (@(Invoke-Compose -Arguments @('port', 'app', '8080')) | ForEach-Object { "$_" }) -join ' '
    Write-Check '12b.' 'docker compose port app 8080 em 127.0.0.1' ($appPort -match "^127\.0\.0\.1:$($env:APP_PORT)$") "port: $appPort"
    $appBindingsJson = (& docker inspect --format '{{json .HostConfig.PortBindings}}' $appContainer) -join ''
    $appBindings = $appBindingsJson | ConvertFrom-Json
    $appHostIps = @()
    foreach ($p in $appBindings.PSObject.Properties) { foreach ($b in @($p.Value)) { $appHostIps += "$($p.Name)->$($b.HostIp):$($b.HostPort)" } }
    $appAllLocal = ($appHostIps.Count -gt 0) -and (@($appHostIps | Where-Object { $_ -notmatch '->127\.0\.0\.1:' }).Count -eq 0)
    Write-Check '12b.' 'docker inspect PortBindings da aplicação só com HostIp 127.0.0.1' $appAllLocal ("bindings: " + ($appHostIps -join ', '))

    # ---- 12c. Rota inexistente, método não aceito e URL recusada
    Write-Section '12c. 404, 405, 401 por padrão e 400 do firewall (R001-12 CA-03, R002-22)'
    $nf = Invoke-SmokeHttp -Method GET -Path '/inexistente'
    Write-Check '12c.' 'GET /inexistente com Bearer -> 404 problem+json "Recurso não encontrado"' (($nf.Status -eq 404) -and ($nf.Headers['Content-Type'] -like 'application/problem+json*') -and ($nf.Body -match 'Recurso não encontrado')) "status $($nf.Status), corpo $($nf.Body)"
    $nfNoAuth = Invoke-SmokeHttp -Method GET -Path '/inexistente' -NoAuth
    Write-Check '12c.' 'GET /inexistente sem token -> 401 (negação por padrão, Dúvida 1 do design)' (Test-Problem $nfNoAuth 401) (Get-ProblemSummary $nfNoAuth)
    $na = Invoke-SmokeHttp -Method GET -Path '/employees/123456789'
    Write-Check '12c.' 'GET /employees/{id} com Bearer -> 405 problem+json "Método não permitido" com Allow: DELETE' (($na.Status -eq 405) -and ($na.Headers['Content-Type'] -like 'application/problem+json*') -and ($na.Body -match 'Método não permitido') -and ($na.Headers['Allow'] -match 'DELETE') -and ($na.Headers['Allow'] -notmatch 'GET')) "status $($na.Status), Allow $($na.Headers['Allow']), corpo $($na.Body)"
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
    $smokeHits = [regex]::Matches($finalLog, 'smoke\.(e\d{2}|paralelo|troca)', 'IgnoreCase').Count
    Write-Check '13.' 'logs não contêm a parte local dos e-mails cadastrados' ($smokeHits -eq 0) "ocorrências: $smokeHits"
    $pwdHit = $finalLog.Contains($env:POSTGRES_PASSWORD)
    Write-Check '13.' 'logs não contêm a senha do banco (valor não exibido)' (-not $pwdHit) "encontrada: $pwdHit"
    $secretHits = @($script:Secrets | Where-Object { -not [string]::IsNullOrEmpty($_) -and $finalLog.Contains($_) }).Count
    Write-Check '13.' "logs não contêm senhas do ADMIN, tokens nem a chave do JWT ($($script:Secrets.Count) valores conferidos, não exibidos)" ($secretHits -eq 0) "encontrados: $secretHits"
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
        Write-Host 'para parar, use docker compose -p <projeto> down (com as mesmas variáveis definidas, por causa do :? da chave).'
    }
    # Restaura as variáveis da sessão: nenhum segredo desta execução fica no ambiente de quem chamou.
    $env:APP_SECURITY_JWT_PRIVATE_KEY = $previousJwtKey
    $env:APP_SECURITY_ADMIN_INITIAL_PASSWORD = $previousAdminPassword
    $env:APP_SECURITY_JWT_ISSUER = $previousIssuer
    $script:Secrets.Clear()
    $initialPassword = $null; $newPassword = $null; $wrongPassword = $null; $jwtKey = $null; $script:Auth = $null
    Write-Host ''
    Write-Host '=== Resumo ==='
    Write-Host "OK: $($script:Ok)"
    Write-Host "FALHAS: $($script:Fail)"
    foreach ($f in $script:Failures) { Write-Host " - $f" }
}

if ($script:Fail -gt 0) { $exitCode = 1 }
exit $exitCode
