# Publica uma versão nova no GitHub (Releases). O app encontra a versão em
# Ajustes -> Atualizações -> "Buscar atualizações".
#
#   .\scripts\publicar.ps1 -Versao 0.2.1 -Notas "O que mudou nesta versão"
#
# Passos: confere chave e git -> muda a versão em app/build.gradle.kts -> roda os testes ->
# gera o APK assinado -> copia para a raiz -> commit + tag vX.Y.Z + push -> cria a Release
# com o arquivo RoteadorChamadas.apk (nome fixo que o app procura).
param(
    [Parameter(Mandatory = $true)][string]$Versao,
    [string]$Notas = ""
)

$ErrorActionPreference = "Stop"
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
$raiz = Resolve-Path (Join-Path $PSScriptRoot "..")
Set-Location $raiz

function Parar($msg) { Write-Host $msg -ForegroundColor Red; exit 1 }

if ($Versao -notmatch '^\d+\.\d+\.\d+$') { Parar "Versão inválida: use o formato 1.2.3" }
if (-not (Test-Path "keystore.properties")) {
    Parar "Falta keystore.properties (chave de assinatura). Sem ela a atualização não instala por cima."
}
$gh = (Get-Command gh -ErrorAction SilentlyContinue).Source
if (-not $gh) { $gh = "C:\Program Files\GitHub CLI\gh.exe" }
if (-not (Test-Path $gh)) { Parar "GitHub CLI (gh) não encontrado." }
& $gh auth status *> $null
if ($LASTEXITCODE -ne 0) { Parar "Faça login no GitHub CLI antes: gh auth login" }
if (git status --porcelain) { Parar "Há alterações sem commit. Faça o commit antes de publicar." }
if (git tag --list "v$Versao") { Parar "A tag v$Versao já existe." }

# 1) versão no build.gradle.kts (UTF-8 sem BOM)
$gradle = Join-Path $raiz "app\build.gradle.kts"
$texto = [IO.File]::ReadAllText($gradle)
$novo = [regex]::Replace($texto, 'val appVersion = "[^"]+"', "val appVersion = `"$Versao`"")
[IO.File]::WriteAllText($gradle, $novo, (New-Object Text.UTF8Encoding($false)))

# 2) testes
& (Join-Path $PSScriptRoot "testes.ps1")
if ($LASTEXITCODE -ne 0) { git checkout -- $gradle; Parar "Testes falharam: nada foi publicado." }

# 3) APK assinado
.\gradlew.bat assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) { git checkout -- $gradle; Parar "Falha ao gerar o APK." }
$apk = "app\build\outputs\apk\release\app-release.apk"
Copy-Item $apk "RoteadorChamadas-$Versao.apk" -Force
$tmp = Join-Path $env:TEMP "callrouter-release"
New-Item -ItemType Directory -Force $tmp | Out-Null
$asset = Join-Path $tmp "RoteadorChamadas.apk"
Copy-Item $apk $asset -Force

# Daqui em diante o git escreve avisos no stderr (fim de linha, progresso do push); com "Stop" o
# PowerShell 5.1 trataria isso como erro. Falhas são conferidas pelo código de saída.
$ErrorActionPreference = "Continue"

# 4) git — mensagens via arquivo: o PowerShell 5.1 quebra argumentos com aspas e acentos
if (-not $Notas) { $Notas = "Versão $Versao" }
$utf8 = New-Object Text.UTF8Encoding($false)
$msgCommit = Join-Path $tmp "commit.txt"
$msgNotas = Join-Path $tmp "notas.txt"
[IO.File]::WriteAllText($msgCommit, "Versão $Versao`n`n$Notas`n", $utf8)
[IO.File]::WriteAllText($msgNotas, $Notas, $utf8)
if (git diff --name-only -- $gradle 2>$null) {
    git add $gradle 2>&1 | Out-Null
    git commit -q -F $msgCommit 2>&1 | Out-Host
    if ($LASTEXITCODE -ne 0) { Parar "Falha no commit da versão." }
}
git tag -a "v$Versao" -F $msgCommit
if ($LASTEXITCODE -ne 0) { Parar "Falha ao criar a tag v$Versao." }
git push origin HEAD --tags 2>&1 | Out-Host
if ($LASTEXITCODE -ne 0) { Parar "Falha no push (a Release não foi criada)." }

# 5) Release com o APK
& $gh release create "v$Versao" $asset --repo WesllenSF/call_router --title "Versão $Versao" --notes-file $msgNotas
if ($LASTEXITCODE -ne 0) { Parar "Falha ao criar a Release no GitHub." }
Remove-Item $tmp -Recurse -Force
Write-Host "Versão $Versao publicada. APK local: RoteadorChamadas-$Versao.apk" -ForegroundColor Green
