# Roda todos os testes unitários e de regressão do app.
$ErrorActionPreference = "Stop"
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
Set-Location (Join-Path $PSScriptRoot "..")
.\gradlew.bat testDebugUnitTest --console=plain
