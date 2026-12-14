<#
  開発用の PostgreSQL を起動・停止する（Windows）。
  インストール済みの PostgreSQL のプログラムを使い、専用のデータフォルダーに別のサーバーを作る。
  既存の PostgreSQL サービスやその postgres ユーザーのパスワードには触れない。

  使い方（PowerShell）:
    powershell -ExecutionPolicy Bypass -File scripts\dev-db.ps1 start    # 初回は作成してから起動
    powershell -ExecutionPolicy Bypass -File scripts\dev-db.ps1 stop
    powershell -ExecutionPolicy Bypass -File scripts\dev-db.ps1 status
    powershell -ExecutionPolicy Bypass -File scripts\dev-db.ps1 reset    # データを消して作り直す

  接続先: jdbc:postgresql://localhost:5433/attendance（ユーザー attendance、パスワードなし）
  ※ localhost だけで待ち受け、パスワードを使わない設定（trust）のため、開発専用。本番（VM）では使わない。
#>
param(
    [ValidateSet('start', 'stop', 'status', 'reset')]
    [string]$Command = 'start',
    [int]$Port = 5433,
    [string]$DataDir = (Join-Path $env:LOCALAPPDATA 'attendance-devdb'),
    [string]$PgBin = ''
)

$ErrorActionPreference = 'Stop'

function Find-PgBin {
    if ($PgBin -and (Test-Path (Join-Path $PgBin 'pg_ctl.exe'))) { return $PgBin }
    $candidates = Get-ChildItem 'C:\Program Files\PostgreSQL' -Directory -ErrorAction SilentlyContinue |
        Sort-Object { [int]($_.Name -replace '\D', '0') } -Descending
    foreach ($c in $candidates) {
        $bin = Join-Path $c.FullName 'bin'
        if (Test-Path (Join-Path $bin 'pg_ctl.exe')) { return $bin }
    }
    throw 'PostgreSQL のプログラム（pg_ctl.exe）が見つかりません。-PgBin で bin フォルダーを指定してください。'
}

$bin = Find-PgBin
$pgCtl = Join-Path $bin 'pg_ctl.exe'
$initdb = Join-Path $bin 'initdb.exe'
$psql = Join-Path $bin 'psql.exe'
$logFile = Join-Path $DataDir 'server.log'

function Test-Running {
    & $pgCtl status -D $DataDir *> $null
    return $LASTEXITCODE -eq 0
}

function Initialize-Cluster {
    Write-Host "データフォルダーを作成します: $DataDir"
    & $initdb -D $DataDir -U postgres -A trust -E UTF8 --locale=C | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'initdb に失敗しました' }
}

function Start-Cluster {
    if (-not (Test-Path (Join-Path $DataDir 'PG_VERSION'))) { Initialize-Cluster }
    if (Test-Running) { Write-Host "起動済みです（ポート $Port）"; return }
    # pg_ctl の出力をパイプで受けると、起動したサーバーがパイプを持ち続けて終わらなくなるため、
    # Start-Process で起動し、pg_ctl 自身の終了だけを待つ
    $pgArgs = @('start', '-D', "`"$DataDir`"", '-l', "`"$logFile`"", '-w',
                '-o', "`"-p $Port -c listen_addresses=localhost -c timezone=Asia/Tokyo`"")
    $proc = Start-Process -FilePath $pgCtl -ArgumentList $pgArgs -NoNewWindow -PassThru
    $proc.WaitForExit()
    if (-not (Test-Running)) { throw "起動に失敗しました。$logFile を確認してください" }
    $exists = & $psql -h localhost -p $Port -U postgres -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='attendance'"
    if ($exists -ne '1') {
        & $psql -h localhost -p $Port -U postgres -d postgres -qc "CREATE ROLE attendance LOGIN" | Out-Null
        & $psql -h localhost -p $Port -U postgres -d postgres -qc "CREATE DATABASE attendance OWNER attendance ENCODING 'UTF8'" | Out-Null
        Write-Host 'データベース attendance を作成しました'
    }
    Write-Host "起動しました: jdbc:postgresql://localhost:$Port/attendance（ユーザー attendance）"
}

switch ($Command) {
    'start' { Start-Cluster }
    'stop' {
        if (Test-Running) { & $pgCtl stop -D $DataDir -m fast -w | Out-Null; Write-Host '停止しました' }
        else { Write-Host '起動していません' }
    }
    'status' {
        if (Test-Running) { Write-Host "起動中（ポート $Port、データ: $DataDir）" } else { Write-Host '停止中' }
    }
    'reset' {
        if (Test-Running) { & $pgCtl stop -D $DataDir -m fast -w | Out-Null }
        if (Test-Path $DataDir) { Remove-Item -Recurse -Force $DataDir }
        Start-Cluster
    }
}
