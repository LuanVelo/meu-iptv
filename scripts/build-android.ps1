# Build do app Android TV.
#   .\scripts\build-android.ps1            → APK de debug
#   .\scripts\build-android.ps1 -Release   → APK de release (R8; assinado se existir keystore.properties)
param([switch]$Release)
# Sem ErrorActionPreference=Stop: no PowerShell 5.1 qualquer aviso no stderr do Gradle viraria erro fatal.
# Os comandos nativos são checados por $LASTEXITCODE.
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    & .\gradlew.bat :packages:core:test
    if ($LASTEXITCODE -ne 0) { throw "Testes do core falharam." }
    $task = if ($Release) { 'assembleRelease' } else { 'assembleDebug' }
    & .\gradlew.bat ":apps:android-tv:$task"
    if ($LASTEXITCODE -ne 0) { throw "Build falhou." }
    Get-ChildItem apps\android-tv\build\outputs\apk -Recurse -Filter *.apk | ForEach-Object { $_.FullName }
} finally { Pop-Location }
