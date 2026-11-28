# Bateria de testes dos hooks do Claude Code (dados falsos; nenhum comando e executado).
# Uso: powershell.exe -NoProfile -ExecutionPolicy Bypass -File .claude\hooks\tests\Test-Hooks.ps1
# Valores com cara de segredo sao montados por concatenacao para nao disparar o proprio hook.
$OutputEncoding = [System.Text.Encoding]::UTF8
$HooksDir = Split-Path -Parent $PSScriptRoot
$script:fail = 0
$script:total = 0

function Invoke-Hook([string]$script, [string]$stdin) {
    $tmpIn = [System.IO.Path]::GetTempFileName(); $tmpOut = [System.IO.Path]::GetTempFileName(); $tmpErr = [System.IO.Path]::GetTempFileName()
    [System.IO.File]::WriteAllText($tmpIn, $stdin, (New-Object System.Text.UTF8Encoding($false)))
    $p = Start-Process -FilePath powershell.exe -ArgumentList @('-NoProfile','-ExecutionPolicy','Bypass','-File',"`"$HooksDir\$script`"") -RedirectStandardInput $tmpIn -RedirectStandardOutput $tmpOut -RedirectStandardError $tmpErr -NoNewWindow -Wait -PassThru
    $r = @{ code = $p.ExitCode; out = [System.IO.File]::ReadAllText($tmpOut); err = [System.IO.File]::ReadAllText($tmpErr) }
    Remove-Item $tmpIn, $tmpOut, $tmpErr
    return $r
}

function Test-Case([string]$script, [string]$label, [hashtable]$payload, [string]$expect) {
    $r = Invoke-Hook $script ($payload | ConvertTo-Json -Depth 6 -Compress)
    $actual = if ($r.code -eq 2) { 'block' } elseif ($r.code -eq 0) { 'pass' } else { "erro($($r.code))" }
    $script:total++
    $ok = ($actual -eq $expect)
    if (-not $ok) { $script:fail++ }
    $mark = if ($ok) { 'OK    ' } else { 'FALHOU' }
    $msg = ($r.err.Trim() -split "`n")[0]
    "{0} [{1}] esperado={2} obtido={3} :: {4}{5}" -f $mark, $script, $expect, $actual, $label, $(if ($msg) { " -> $msg" } else { '' })
}

function Cmd([string]$tool, [string]$c) { @{ tool_name = $tool; tool_input = @{ command = $c } } }
function FileOp([string]$tool, [string]$path, [string]$content) {
    $ti = @{ file_path = $path }
    if ($tool -eq 'Write') { $ti.content = $content } elseif ($tool -eq 'Edit') { $ti.old_string = 'a'; $ti.new_string = $content }
    @{ tool_name = $tool; tool_input = $ti }
}

$s = 'protect-secrets.ps1'
Test-Case $s 'Read .env real'                 (FileOp 'Read' 'C:\proj\.env' '') 'block'
Test-Case $s 'Read .env.local'                (FileOp 'Read' 'C:\proj\.env.local' '') 'block'
Test-Case $s 'Read .env.example'              (FileOp 'Read' 'C:\proj\.env.example' '') 'pass'
Test-Case $s 'Read pasta com espacos/acentos' (FileOp 'Read' 'C:\Meus Projetos\Gestão de Funcionários\README.md' '') 'pass'
Test-Case $s 'Read chave privada .pem'        (FileOp 'Read' 'C:\proj\certs\server.pem' '') 'block'
Test-Case $s 'Write chave AWS no codigo'      (FileOp 'Write' 'C:\proj\src\main\resources\application.yaml' ('aws: ' + 'AKIA' + 'ABCDEFGHIJKLMNOP')) 'block'
Test-Case $s 'Write DB_PASSWORD literal'      (FileOp 'Write' 'C:\proj\docker-compose.yml' ('DB_' + 'PASSWORD=' + 'SuperSegredo2026!')) 'block'
Test-Case $s 'Write senha via variavel'       (FileOp 'Write' 'C:\proj\src\main\resources\application.yaml' 'password: ${DB_PASSWORD}') 'pass'
Test-Case $s 'Edit codigo Java com password'  (FileOp 'Edit' 'C:\proj\src\main\java\X.java' 'String password = request.password(); var passwordEncoder = new BCrypt();') 'pass'
Test-Case $s 'Write senha ficticia em teste'  (FileOp 'Write' 'C:\proj\src\test\java\LoginTest.java' ('String pass' + 'word = "' + 'SenhaFicticia@2026";')) 'pass'
Test-Case $s 'Write dado do perfil demo'      (FileOp 'Write' 'C:\proj\src\main\resources\application-demo.yaml' ('admin-pass' + 'word: ' + 'DemoSenha@12345')) 'pass'
Test-Case $s 'Write texto acentuado normal'   (FileOp 'Write' 'C:\proj\docs\notas.md' 'Configuração e senha temporária: troca obrigatória.') 'pass'
Test-Case $s 'PowerShell Get-Content .env'    (Cmd 'PowerShell' ('Get-Content ' + '.env')) 'block'
Test-Case $s 'Bash cat .env'                  (Cmd 'Bash' ('cat ./' + '.env | grep JWT')) 'block'
Test-Case $s 'PowerShell .env.example'        (Cmd 'PowerShell' 'Copy-Item .env.example .env.example.bak') 'pass'
Test-Case $s 'PowerShell $env:Path'           (Cmd 'PowerShell' '$env:Path -split ";"') 'pass'
Test-Case $s 'Bash chave SSH privada'         (Cmd 'Bash' ('cat ~/.ssh/' + 'id_ed25519')) 'block'
Test-Case $s 'Bash chave SSH publica'         (Cmd 'Bash' 'cat ~/.ssh/id_ed25519.pub') 'pass'
Test-Case $s 'Bash mvnw verify'               (Cmd 'Bash' './mvnw verify') 'pass'

$s = 'block-destructive.ps1'
Test-Case $s 'git push --force'               (Cmd 'Bash' 'git push --force origin main') 'block'
Test-Case $s 'git push -f'                    (Cmd 'PowerShell' 'git push -f') 'block'
Test-Case $s 'git push normal'                (Cmd 'PowerShell' 'git push -u origin main') 'pass'
Test-Case $s 'git reset --hard'               (Cmd 'Bash' 'git reset --hard HEAD~1') 'block'
Test-Case $s 'git reset suave'                (Cmd 'Bash' 'git reset HEAD arquivo.txt') 'pass'
Test-Case $s 'git clean -fd'                  (Cmd 'PowerShell' 'git clean -fd') 'block'
Test-Case $s 'git commit --no-verify'         (Cmd 'Bash' 'git commit --no-verify -m "x"') 'block'
Test-Case $s 'git commit normal acentuado'    (Cmd 'PowerShell' 'git commit -m "feat(employee): adiciona cadastro de funcionário"') 'pass'
Test-Case $s 'rm -rf'                         (Cmd 'Bash' 'rm -rf target') 'block'
Test-Case $s 'rm arquivo simples'             (Cmd 'Bash' 'rm .review/001.diff') 'pass'
Test-Case $s 'Remove-Item -Recurse'           (Cmd 'PowerShell' 'Remove-Item -Recurse -Force "C:\Meus Projetos\x"') 'block'
Test-Case $s 'Remove-Item -r abreviado'       (Cmd 'PowerShell' 'ri target -r') 'block'
Test-Case $s 'Remove-Item arquivo'            (Cmd 'PowerShell' 'Remove-Item .review\001.diff') 'pass'
Test-Case $s 'rmdir /s'                       (Cmd 'PowerShell' 'cmd /c rmdir /s /q target') 'block'
Test-Case $s 'docker compose down -v'         (Cmd 'PowerShell' 'docker compose down -v') 'block'
Test-Case $s 'docker compose down'            (Cmd 'PowerShell' 'docker compose down') 'pass'
Test-Case $s 'docker volume prune'            (Cmd 'Bash' 'docker volume prune -f') 'block'
Test-Case $s 'git checkout -- .'              (Cmd 'Bash' 'git checkout -- .') 'block'
Test-Case $s 'git checkout -b branch'         (Cmd 'Bash' 'git checkout -b feat/fase-2') 'pass'

$s = 'confirm-git-publish.ps1'
Test-Case $s 'git commit'                     (Cmd 'PowerShell' 'git commit -m "docs: estrutura"') 'block'
Test-Case $s 'git commit --dry-run'           (Cmd 'PowerShell' 'git commit --dry-run -m "test: x"') 'block'
Test-Case $s 'git -C pasta commit'            (Cmd 'Bash' 'git -C "C:/Meus Projetos/x" commit -m "x"') 'block'
Test-Case $s 'git push'                       (Cmd 'Bash' 'git push origin main') 'block'
Test-Case $s 'gh pr create'                   (Cmd 'Bash' 'gh pr create --title x') 'block'
Test-Case $s 'gh repo create'                 (Cmd 'PowerShell' 'gh repo create user-api --public') 'block'
Test-Case $s 'git config --global'            (Cmd 'PowerShell' 'git config --global core.autocrlf true') 'block'
Test-Case $s 'git status'                     (Cmd 'PowerShell' 'git status') 'pass'
Test-Case $s 'git log'                        (Cmd 'Bash' 'git log --oneline') 'pass'
Test-Case $s 'git add'                        (Cmd 'PowerShell' 'git add .claude docs') 'pass'
Test-Case $s 'git diff'                       (Cmd 'PowerShell' 'git diff --cached --stat') 'pass'
Test-Case $s 'git config local'               (Cmd 'PowerShell' 'git config core.hooksPath .githooks') 'pass'

''
'--- falha segura ---'
foreach ($sc in 'protect-secrets.ps1', 'block-destructive.ps1', 'confirm-git-publish.ps1') {
    foreach ($case in @(@{ l = 'entrada vazia'; v = '' }, @{ l = 'JSON invalido'; v = '{nao e json' })) {
        $r = Invoke-Hook $sc $case.v
        $script:total++
        if ($r.code -eq 2) { "OK     [$sc] $($case.l) -> exit 2" } else { $script:fail++; "FALHOU [$sc] $($case.l) -> exit $($r.code)" }
    }
}

''
"TOTAL: $script:total casos, $script:fail falhas"
if ($script:fail -gt 0) { exit 1 } else { exit 0 }
