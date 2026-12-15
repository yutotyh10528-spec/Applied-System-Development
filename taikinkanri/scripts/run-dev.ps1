<#
  開発用にアプリを起動する（Windows）。http://localhost:8080
  .env（なければ .env.example）の値を環境変数にして起動する。

  使い方（PowerShell。先に scripts\dev-db.ps1 start で DB を起動しておく）:
    powershell -ExecutionPolicy Bypass -File scripts\run-dev.ps1          # mvnw spring-boot:run
    powershell -ExecutionPolicy Bypass -File scripts\run-dev.ps1 -Demo    # 各部署50名のデモデータ付き
    powershell -ExecutionPolicy Bypass -File scripts\run-dev.ps1 -Jar     # target\attendance.jar を起動
#>
param(
    [switch]$Demo,
    [switch]$Jar
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root '.env'
if (-not (Test-Path $envFile)) {
    $envFile = Join-Path $root '.env.example'
    Write-Host '.env がないため .env.example の値を使います'
}

foreach ($raw in Get-Content $envFile -Encoding UTF8) {
    $line = $raw.Trim()
    if ($line -eq '' -or $line.StartsWith('#')) { continue }
    $i = $line.IndexOf('=')
    if ($i -lt 1) { continue }
    $name = $line.Substring(0, $i).Trim()
    $value = $line.Substring($i + 1).Trim()
    [Environment]::SetEnvironmentVariable($name, $value, 'Process')
}

Push-Location $root
try {
    if ($Jar) {
        if (-not (Test-Path 'target\attendance.jar')) {
            throw 'target\attendance.jar がありません。先に .\mvnw.cmd -DskipTests package を実行してください'
        }
        $javaArgs = @('-jar', 'target\attendance.jar')
        if ($Demo) { $javaArgs += '--spring.profiles.active=demo' }
        & java @javaArgs
    } else {
        $mvnArgs = @('spring-boot:run')
        if ($Demo) { $mvnArgs += '-Dspring-boot.run.profiles=demo' }
        & .\mvnw.cmd @mvnArgs
    }
} finally {
    Pop-Location
}
