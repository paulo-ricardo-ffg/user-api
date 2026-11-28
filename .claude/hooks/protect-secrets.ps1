# Hook PreToolUse: bloqueia leitura/escrita de segredos reais e conteudo com cara de segredo.
# Permite .env.example, dados ficticios de testes (src/test/) e do perfil demo.
# Compativel com Windows PowerShell 5.1. Exit 2 = bloqueia (motivo no stderr).
# Configurado com onFailure=block: se este script falhar, a acao tambem e bloqueada.
$ErrorActionPreference = 'Stop'
trap { [Console]::Error.WriteLine("Hook de segredos falhou (falha segura): $_"); exit 2 }
[Console]::InputEncoding = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

function Block([string]$reason) {
    [Console]::Error.WriteLine("BLOQUEADO pelo hook de segredos: $reason")
    exit 2
}

$raw = [Console]::In.ReadToEnd()
if ([string]::IsNullOrWhiteSpace($raw)) { Block 'entrada vazia (falha segura).' }
$data = $raw | ConvertFrom-Json
$tool = [string]$data.tool_name
$ti = $data.tool_input

# Arquivo sensivel pelo nome. Retorna $true se for segredo real.
function Test-SecretPath([string]$path) {
    if ([string]::IsNullOrWhiteSpace($path)) { return $false }
    $name = [System.IO.Path]::GetFileName(($path -replace '/', '\'))
    if ($name -ieq '.env.example') { return $false }
    if ($name -ieq '.env' -or $name -like '.env.*') { return $true }
    if ($name -match '(?i)\.(pem|key|p12|pfx|jks|keystore)$') { return $true }
    if ($name -match '(?i)^id_(rsa|dsa|ecdsa|ed25519)$') { return $true }
    return $false
}

# Caminhos onde dados ficticios sao permitidos (testes e perfil demo).
function Test-FictitiousPath([string]$path) {
    if ([string]::IsNullOrWhiteSpace($path)) { return $false }
    $p = ($path -replace '\\', '/').ToLowerInvariant()
    if ($p -match '(^|/)src/test/') { return $true }
    if ($p -match 'demo') { return $true }
    if ($p.EndsWith('/.env.example') -or $p -eq '.env.example') { return $true }
    return $false
}

# Conteudo com cara de segredo real.
function Get-SecretFinding([string]$text) {
    if ([string]::IsNullOrEmpty($text)) { return $null }
    $patterns = @(
        @{ n = 'chave privada';           r = '-----BEGIN [A-Z ]*PRIVATE KEY-----' },
        @{ n = 'chave de acesso AWS';     r = '\bAKIA[0-9A-Z]{16}\b' },
        @{ n = 'token do GitHub';         r = '\b(ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{36}\b|\bgithub_pat_[A-Za-z0-9_]{40,}' },
        @{ n = 'chave de API Anthropic';  r = '\bsk-ant-[A-Za-z0-9_\-]{20,}' },
        @{ n = 'chave de API';            r = '\bsk-[A-Za-z0-9]{32,}\b' },
        @{ n = 'token do Slack';          r = '\bxox[abprs]-[A-Za-z0-9-]{10,}' }
    )
    foreach ($p in $patterns) { if ($text -cmatch $p.r) { return $p.n } }

    # Atribuicao direta de segredo com valor literal (nao marcador nem variavel).
    # Limites por letra (nao \b), para pegar DB_PASSWORD=... e ignorar passwordEncoder.
    $assign = '(?im)(?<![a-z])(password|passwd|secret|api[_-]?key|access[_-]?token|private[_-]?key|jwt[_-]?secret|client[_-]?secret)(?![a-z])["'']?\s*[:=]\s*["'']?([^\s"'',;}{]{12,})'
    foreach ($m in [regex]::Matches($text, $assign)) {
        $val = $m.Groups[2].Value
        # Ignora marcadores, variaveis e chamadas de codigo (ex.: request.password()).
        if ($val -match '^\$|^%|^@|<|\$\{|\(|\)|changeme|change-me|example|placeholder|dummy|fake|test|demo|xxx|\*\*\*|your[_-]') { continue }
        return "atribuicao literal em '$($m.Groups[1].Value)'"
    }
    return $null
}

switch -Regex ($tool) {
    '^(Read|Edit|Write|MultiEdit|NotebookEdit)$' {
        $path = [string]$ti.file_path
        if (-not $path) { $path = [string]$ti.notebook_path }
        if (Test-SecretPath $path) { Block "acesso a arquivo de segredo real ('$path'). Use .env.example com marcadores." }
        if ($tool -ne 'Read' -and -not (Test-FictitiousPath $path)) {
            $text = @([string]$ti.content, [string]$ti.new_string, [string]$ti.new_source) -join "`n"
            if ($ti.edits) { foreach ($e in $ti.edits) { $text += "`n" + [string]$e.new_string } }
            $f = Get-SecretFinding $text
            if ($f) { Block "conteudo com cara de segredo ($f) em '$path'. Use variavel de ambiente." }
        }
    }
    '^(Bash|PowerShell)$' {
        $cmd = [string]$ti.command
        # Referencia a .env real (nao .env.example), chaves privadas ou keystores.
        if ($cmd -match '(?i)(^|[\s''"/\\=<>|:(])\.env(\.(?!example\b)[\w-]+)?(?![\w.-])') { Block 'comando acessa arquivo .env real.' }
        if ($cmd -match '(?i)\bid_(rsa|dsa|ecdsa|ed25519)\b(?!\.pub)') { Block 'comando acessa chave SSH privada.' }
        if ($cmd -match '(?i)[\w-]+\.(pem|p12|pfx|jks|keystore)\b') { Block 'comando acessa arquivo de chave/certificado.' }
        $f = Get-SecretFinding $cmd
        if ($f) { Block "comando contem algo com cara de segredo ($f)." }
    }
}
exit 0
