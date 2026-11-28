# Hook PreToolUse (Bash|PowerShell): bloqueia comandos destrutivos ou irreversiveis.
# Compativel com Windows PowerShell 5.1. Exit 2 = bloqueia (motivo no stderr).
# Configurado com onFailure=block: se este script falhar, o comando tambem e bloqueado.
$ErrorActionPreference = 'Stop'
trap { [Console]::Error.WriteLine("Hook de comandos destrutivos falhou (falha segura): $_"); exit 2 }
[Console]::InputEncoding = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

function Block([string]$reason) {
    [Console]::Error.WriteLine("BLOQUEADO pelo hook de comandos destrutivos: $reason. Peca aprovacao ao usuario e uma alternativa segura.")
    exit 2
}

$raw = [Console]::In.ReadToEnd()
if ([string]::IsNullOrWhiteSpace($raw)) { Block 'entrada vazia (falha segura)' }
$data = $raw | ConvertFrom-Json
$cmd = [string]$data.tool_input.command
if ([string]::IsNullOrWhiteSpace($cmd)) { exit 0 }

$rules = @(
    @{ n = 'push forcado';                       r = '(?i)\bgit\b.*\bpush\b.*(\s--force(-with-lease)?\b|\s-[a-z]*f[a-z]*\b|\s\+\S)' },
    @{ n = 'remocao de branch/tag remota';       r = '(?i)\bgit\b.*\bpush\b.*(\s--delete\b|\s-d\b|\s:\S)' },
    @{ n = 'git reset --hard';                   r = '(?i)\bgit\b.*\breset\b.*--hard' },
    @{ n = 'git clean -f';                       r = '(?i)\bgit\b.*\bclean\b.*(\s-[a-z]*f|--force)' },
    @{ n = 'descarte de alteracoes locais';      r = '(?i)\bgit\b.*\b(checkout|restore)\b\s+(--\s+)?\.(\s|$)' },
    @{ n = 'remocao forcada de branch';          r = '(?i)\bgit\b.*\bbranch\b.*\s-D\b' },
    @{ n = 'reescrita de historico';             r = '(?i)\bgit\b.*\b(filter-branch|filter-repo)\b|\bgit\b.*\breflog\b.*\bexpire\b' },
    @{ n = '--no-verify (pula hooks)';           r = '(?i)--no-verify\b|\bgit\b.*\bcommit\b.*\s-[a-z]*n[a-z]*\b' },
    @{ n = 'remocao recursiva (rm -r)';          r = '(?i)\brm\s+(.*\s)?(-[a-z]*r[a-z]*|--recursive)\b' },
    @{ n = 'remocao recursiva (Remove-Item)';    r = '(?i)\b(Remove-Item|ri|rm|rmdir|rd|del|erase)\b.*\s-r(e(c(u(r(s(e)?)?)?)?)?)?\b' },
    @{ n = 'remocao recursiva (cmd)';            r = '(?i)\b(rmdir|rd|del|erase)\b.*\s/s\b' },
    @{ n = 'docker compose down -v';             r = '(?i)\bdocker(-compose|\s+compose)\b.*\bdown\b.*(\s-v\b|--volumes\b)' },
    @{ n = 'remocao de volumes/sistema Docker';  r = '(?i)\bdocker\b.*\b(volume\s+(rm|prune)|system\s+prune)\b' },
    @{ n = 'formatacao de disco';                r = '(?i)\b(Format-Volume|Clear-Disk|diskpart|mkfs)\b' }
)
foreach ($rule in $rules) {
    if ($cmd -match $rule.r) { Block $rule.n }
}
exit 0
