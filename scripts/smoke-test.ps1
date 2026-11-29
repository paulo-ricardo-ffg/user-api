<#
.SYNOPSIS
    Teste de fumaça da spec 001 (T22) contra a aplicação completa no Docker Compose.

.DESCRIPTION
    Sobe db + app com "docker compose up --build -d", espera a aplicação responder e verifica os
    critérios que dependem do ambiente real: Flyway (R001-13), departamentos (R001-06 CA-03),
    cadastro (R001-08), paginação/ordenação/filtros no banco (R001-09, R001-10), exclusão lógica
    (R001-11), unicidade do e-mail inclusive em cadastros simultâneos (R001-05), OpenAPI (R001-14),
    usuário não root e portas do banco e da aplicação só em 127.0.0.1 (R001-15), 404 e 405 em
    português (R001-12 CA-03) e ausência de e-mails nos logs.

    Credenciais: o script NÃO tem valor embutido. Exige POSTGRES_USER e POSTGRES_PASSWORD no
    ambiente da sessão (valores fictícios). Não lê nem cria o arquivo .env.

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

function Invoke-SmokeHttp {
    param(
        [string]$Method,
        [string]$Path,
        [object]$JsonBody = $null
    )
    $uri = if ($Path -match '^https?://') { $Path } else { "$BaseUrl$Path" }
    $params = @{ Uri = $uri; Method = $Method; UseBasicParsing = $true; Headers = @{ Accept = 'application/json, application/problem+json' } }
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
        }
    } catch {
        $result.Status = -1
        $result.Body = $_.Exception.Message
    }
    return [pscustomobject]$result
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

# ---------------------------------------------------------------- execução
$exitCode = 0
$composeStarted = $false
try {
    Write-Host "Fumaça spec 001 (T22) - projeto Compose: $ProjectName"
    Write-Host "Aplicação: $BaseUrl | banco no host: 127.0.0.1:$($env:DB_HOST_PORT) | domínio: $Domain"
    Write-Host "Credenciais do banco: lidas do ambiente da sessão (valores não exibidos)."

    # ---- Pré-condição: ambiente do zero
    Write-Section 'Pré-condição'
    & docker volume inspect $VolumeName *> $null
    $volumeExists = ($LASTEXITCODE -eq 0)
    Write-Check '0.' "volume $VolumeName não existe antes da subida (banco do zero)" (-not $volumeExists) $(if ($volumeExists) { 'volume já existe; remova-o com aprovação ou use outro -ProjectName' } else { 'inexistente' })
    if ($volumeExists) { throw 'Ambiente não está do zero; nada foi alterado.' }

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

    $deadline = (Get-Date).AddSeconds($StartupTimeoutSeconds)
    $ready = $null
    $started = Get-Date
    while ((Get-Date) -lt $deadline) {
        $probe = Invoke-SmokeHttp -Method GET -Path '/employees'
        if ($probe.Status -eq 200) { $ready = $probe; break }
        Start-Sleep -Seconds 2
    }
    $elapsed = [int]((Get-Date) - $started).TotalSeconds
    Write-Check '1.' "GET /employees responde 200 em até ${StartupTimeoutSeconds}s (R001-15 CA-01)" ($null -ne $ready) $(if ($ready) { "200 após ~${elapsed}s, corpo: $($ready.Body)" } else { 'tempo esgotado' })
    if ($null -eq $ready) { throw 'Aplicação não respondeu.' }

    # ---- 2. Flyway e schema
    Write-Section '2. Logs de subida: Flyway e validação do schema (R001-13 CA-01)'
    $startupLog = (Invoke-Compose -Arguments @('logs', '--no-color', 'app')) -join "`n"
    $flywayLine = ([regex]::Match($startupLog, '[^\n]*Migrating schema[^\n]*')).Value
    Write-Check '2.' 'Flyway migra o schema para a V1' ($startupLog -match 'Migrating schema "public" to version "1 - create departments and employees"') $flywayLine.Trim()
    $appliedLine = ([regex]::Match($startupLog, '[^\n]*Successfully applied[^\n]*')).Value
    Write-Check '2.' 'Flyway aplicou exatamente 1 migration' ($startupLog -match 'Successfully applied 1 migration') $appliedLine.Trim()
    $schemaErrors = [regex]::Matches($startupLog, '[^\n]*(Schema-validation|SchemaManagementException|FlywayException|Migration .* failed)[^\n]*')
    Write-Check '2.' 'nenhum erro de schema/validação nos logs' ($schemaErrors.Count -eq 0) "ocorrências: $($schemaErrors.Count)"
    $errorLines = [regex]::Matches($startupLog, '[^\n]*\sERROR\s[^\n]*')
    Write-Check '2.' 'nenhuma linha ERROR na subida' ($errorLines.Count -eq 0) "ocorrências: $($errorLines.Count)"
    $startedLine = ([regex]::Match($startupLog, '[^\n]*Started UserApiApplication[^\n]*')).Value
    Write-Check '2.' 'aplicação iniciada (Hibernate validou o schema)' (-not [string]::IsNullOrEmpty($startedLine)) $startedLine.Trim()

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
    $client = New-Object System.Net.Http.HttpClient
    $client.Timeout = [TimeSpan]::FromSeconds(30)
    $rounds = 5
    $roundResults = @()
    $parallelEmails = @()
    for ($k = 1; $k -le $rounds; $k++) {
        $email = "smoke.paralelo.$k@$Domain"
        $parallelEmails += $email
        $json1 = (New-EmployeeBody -Name "Paralelo Um $k" -Email $email -Department 'E-commerce' -Role 'TEAM_MEMBER') | ConvertTo-Json -Compress
        $json2 = (New-EmployeeBody -Name "Paralelo Dois $k" -Email $email -Department 'Tecnologia' -Role 'COORD') | ConvertTo-Json -Compress
        $c1 = New-Object System.Net.Http.StringContent($json1, [System.Text.Encoding]::UTF8, 'application/json')
        $c2 = New-Object System.Net.Http.StringContent($json2, [System.Text.Encoding]::UTF8, 'application/json')
        $t1 = $client.PostAsync("$BaseUrl/employees", $c1)
        $t2 = $client.PostAsync("$BaseUrl/employees", $c2)
        try {
            [System.Threading.Tasks.Task]::WaitAll([System.Threading.Tasks.Task[]]@($t1, $t2))
            $codes = @([int]$t1.Result.StatusCode, [int]$t2.Result.StatusCode) | Sort-Object
        } catch {
            $codes = @(-1, -1)
        }
        $roundResults += ($codes -join '/')
    }
    $client.Dispose()
    $allRoundsOk = (@($roundResults | Where-Object { $_ -ne '201/409' }).Count -eq 0)
    Write-Check '9.' "$rounds rodadas de 2 POST simultâneos: exatamente um 201 e um 409 em cada" $allRoundsOk ("rodadas: " + ($roundResults -join ', '))
    $inList = ($parallelEmails | ForEach-Object { "'$_'" }) -join ','
    $counts = Invoke-Psql -Sql "SELECT count(*) || '/' || count(DISTINCT email) FROM employees WHERE email IN ($inList)"
    Write-Check '9.' "banco tem exatamente 1 linha por e-mail disputado (psql)" ($counts[0] -eq "$rounds/$rounds") "linhas/e-mails distintos: $($counts -join ' ')"
    # Informativo (depende do agendamento): rodadas em que os dois POST passaram da checagem prévia
    # e o 409 veio da restrição única do banco (R001-05 CA-03).
    $raceLog = (Invoke-Compose -Arguments @('logs', '--no-color', 'app')) -join "`n"
    $constraintHits = [regex]::Matches($raceLog, 'duplicate key value violates unique constraint "uk_employees_email"').Count
    Write-Host "         informativo: rodadas resolvidas pela restrição uk_employees_email no banco: $constraintHits de $rounds"

    # ---- 10. OpenAPI
    Write-Section '10. OpenAPI e Swagger UI (R001-14 CA-01)'
    $docs = Invoke-SmokeHttp -Method GET -Path '/v3/api-docs'
    Write-Check '10.' '/v3/api-docs responde 200' ($docs.Status -eq 200) "status $($docs.Status)"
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
    }
    $ui = Invoke-SmokeHttp -Method GET -Path '/swagger-ui.html'
    Write-Check '10.' '/swagger-ui.html responde 200 (após redirecionamento)' (($ui.Status -eq 200) -and ($ui.Body -match 'swagger-ui')) "status $($ui.Status), URL final $($ui.FinalUri)"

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

    # ---- 12b. Porta da aplicação (T28, item 4)
    Write-Section '12b. Porta da aplicação publicada só em 127.0.0.1 nesta fase (R001-15 CA-04)'
    $appPort = (@(Invoke-Compose -Arguments @('port', 'app', '8080')) | ForEach-Object { "$_" }) -join ' '
    Write-Check '12b.' 'docker compose port app 8080 em 127.0.0.1' ($appPort -match "^127\.0\.0\.1:$($env:APP_PORT)$") "port: $appPort"
    $appBindingsJson = (& docker inspect --format '{{json .HostConfig.PortBindings}}' $appContainer) -join ''
    $appBindings = $appBindingsJson | ConvertFrom-Json
    $appHostIps = @()
    foreach ($p in $appBindings.PSObject.Properties) { foreach ($b in @($p.Value)) { $appHostIps += "$($p.Name)->$($b.HostIp):$($b.HostPort)" } }
    $appAllLocal = ($appHostIps.Count -gt 0) -and (@($appHostIps | Where-Object { $_ -notmatch '->127\.0\.0\.1:' }).Count -eq 0)
    Write-Check '12b.' 'docker inspect PortBindings da aplicação só com HostIp 127.0.0.1' $appAllLocal ("bindings: " + ($appHostIps -join ', '))

    # ---- 12c. Rota inexistente e método não aceito (T28, item 2)
    Write-Section '12c. 404 e 405 em português (R001-12 CA-03)'
    $nf = Invoke-SmokeHttp -Method GET -Path '/inexistente'
    Write-Check '12c.' 'GET /inexistente -> 404 problem+json "Recurso não encontrado"' (($nf.Status -eq 404) -and ($nf.Headers['Content-Type'] -like 'application/problem+json*') -and ($nf.Body -match 'Recurso não encontrado')) "status $($nf.Status), corpo $($nf.Body)"
    $na = Invoke-SmokeHttp -Method GET -Path '/employees/123456789'
    Write-Check '12c.' 'GET /employees/{id} -> 405 problem+json "Método não permitido" com Allow: DELETE' (($na.Status -eq 405) -and ($na.Headers['Content-Type'] -like 'application/problem+json*') -and ($na.Body -match 'Método não permitido') -and ($na.Headers['Allow'] -match 'DELETE') -and ($na.Headers['Allow'] -notmatch 'GET')) "status $($na.Status), Allow $($na.Headers['Allow']), corpo $($na.Body)"

    # ---- 13. Logs sem e-mails nem senha
    Write-Section '13. Logs da aplicação sem dados pessoais'
    $finalLog = (Invoke-Compose -Arguments @('logs', '--no-color', 'app')) -join "`n"
    $emailHits = [regex]::Matches($finalLog, [regex]::Escape("@$Domain"), 'IgnoreCase').Count
    Write-Check '13.' "logs não contêm '@$Domain'" ($emailHits -eq 0) "ocorrências: $emailHits"
    $smokeHits = [regex]::Matches($finalLog, 'smoke\.(e\d{2}|paralelo)', 'IgnoreCase').Count
    Write-Check '13.' 'logs não contêm a parte local dos e-mails cadastrados' ($smokeHits -eq 0) "ocorrências: $smokeHits"
    $pwdHit = $finalLog.Contains($env:POSTGRES_PASSWORD)
    Write-Check '13.' 'logs não contêm a senha do banco (valor não exibido)' (-not $pwdHit) "encontrada: $pwdHit"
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
    Write-Host ''
    Write-Host '=== Resumo ==='
    Write-Host "OK: $($script:Ok)"
    Write-Host "FALHAS: $($script:Fail)"
    foreach ($f in $script:Failures) { Write-Host " - $f" }
}

if ($script:Fail -gt 0) { $exitCode = 1 }
exit $exitCode
