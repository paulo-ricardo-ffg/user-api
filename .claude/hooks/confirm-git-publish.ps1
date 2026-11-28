# Hook PreToolUse (Bash|PowerShell): BLOQUEIA commit, push, pull request, criacao de
# repositorio remoto e alteracao de configuracao global do Git feitos pela IA.
#
# Por que bloquear em vez de pedir confirmacao ("ask")?
# Em 28/11/2026 o "ask" (regra de permissions e permissionDecision do hook) nao exibiu
# janela de confirmacao neste ambiente, mesmo em manual mode. O bloqueio (exit 2)
# funcionou em todos os testes. Fluxo aprovado: a IA mostra o comando e pede o "sim";
# o usuario executa o comando ele mesmo com "! <comando>" no prompt do Claude Code.
#
# Compativel com Windows PowerShell 5.1. Exit 2 = bloqueia (motivo no stderr).
$ErrorActionPreference = 'Stop'
trap { [Console]::Error.WriteLine("Hook de publicacao falhou (falha segura): $_"); exit 2 }
[Console]::InputEncoding = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$raw = [Console]::In.ReadToEnd()
if ([string]::IsNullOrWhiteSpace($raw)) {
    [Console]::Error.WriteLine('Hook de publicacao: entrada vazia (falha segura).')
    exit 2
}
$data = $raw | ConvertFrom-Json
$cmd = [string]$data.tool_input.command
if ([string]::IsNullOrWhiteSpace($cmd)) { exit 0 }

$checks = @(
    # Amplo de proposito: bloquear a mais e seguro; a menos, nao.
    @{ n = 'commit';                         r = '(?i)\bgit\b.*\scommit\b' },
    @{ n = 'push';                           r = '(?i)\bgit\b.*\spush\b' },
    @{ n = 'pull request';                   r = '(?i)\bgh\s+pr\s+(create|merge)\b' },
    @{ n = 'criacao/alteracao de repositorio remoto'; r = '(?i)\bgh\s+repo\s+(create|edit)\b' },
    @{ n = 'configuracao global do Git';     r = '(?i)\bgit\b.*\bconfig\b.*--(global|system)\b' }
)
foreach ($c in $checks) {
    if ($cmd -match $c.r) {
        [Console]::Error.WriteLine("BLOQUEADO pelo hook de publicacao: $($c.n) exige aprovacao explicita. Mostre ao usuario os arquivos, o resumo do diff, o resultado dos testes e o comando exato; apos o 'sim', o usuario executa com '! <comando>'.")
        exit 2
    }
}
exit 0
