# Roda todos os testes do app.
#   .\scripts\testes.ps1             -> testes unitários + regressão (JVM, não precisa de celular)
#   .\scripts\testes.ps1 -Aparelho   -> também os testes de interface no celular conectado (adb)
#
# Os testes no aparelho são instalados e executados com "am instrument" em vez de
# "gradlew connectedAndroidTest", porque este último DESINSTALA o app no fim (apagaria a conta
# SIP e as configurações do celular).
param([switch]$Aparelho)

$ErrorActionPreference = "Stop"
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
Set-Location (Join-Path $PSScriptRoot "..")

.\gradlew.bat testDebugUnitTest --console=plain
if ($LASTEXITCODE -ne 0) { Write-Host "FALHA nos testes unitários" -ForegroundColor Red; exit 1 }
Write-Host "Testes unitários: OK" -ForegroundColor Green

if ($Aparelho) {
    .\gradlew.bat installDebug installDebugAndroidTest --console=plain
    if ($LASTEXITCODE -ne 0) { exit 1 }
    $saida = adb shell am instrument -w com.fortlink.callrouter.test/androidx.test.runner.AndroidJUnitRunner
    $saida | Write-Host
    if (($saida -join "`n") -notmatch "OK \(\d+ tests?\)") {
        Write-Host "FALHA nos testes do aparelho" -ForegroundColor Red; exit 1
    }
    Write-Host "Testes no aparelho: OK" -ForegroundColor Green
}
