# Instala e abre o app de debug no emulador ou na TV.
#   .\scripts\install-android.ps1                    → aparelho já conectado (emulador)
#   .\scripts\install-android.ps1 -Tv 192.168.0.50   → TV pela rede (depuração de rede ativada)
param([string]$Tv)
# Sem ErrorActionPreference=Stop: no PowerShell 5.1 qualquer aviso no stderr do Gradle viraria erro fatal.
# Os comandos nativos são checados por $LASTEXITCODE.
$root = Split-Path $PSScriptRoot -Parent
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if ($Tv) {
    $target = if ($Tv -match ':') { $Tv } else { "${Tv}:5555" }
    & $adb connect $target
    $env:ANDROID_SERIAL = $target
}
Push-Location $root
try {
    & .\gradlew.bat :apps:android-tv:installDebug
    if ($LASTEXITCODE -ne 0) { throw "Instalação falhou." }
    & $adb shell am start -n app.meuiptv.tv.debug/app.meuiptv.tv.MainActivity
    # Emulador: a tela "Enviar lista" fica acessível no PC em http://localhost:8080.
    if (-not $Tv) { & $adb forward tcp:8080 tcp:8080 | Out-Null }
} finally { Pop-Location }
