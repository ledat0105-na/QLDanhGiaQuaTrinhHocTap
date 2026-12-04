<#
.SYNOPSIS
  Initialize an ISOLATED MySQL test database (e.g. qltt_e2e_test) safely without touching quan_ly_thuc_tap.
  Resolves AUDIT-14 by replacing hardcoded USE quan_ly_thuc_tap in-memory only.
.EXAMPLE
  $env:DB_USER='root'; $env:DB_PASSWORD='***'; .\scripts\init-test-mysql.ps1 -TestDb qltt_e2e_test
#>
param(
    [Parameter(Mandatory = $false)]
    [string]$TestDb = "qltt_e2e_test",
    [Parameter(Mandatory = $false)]
    [string]$DbHost = "127.0.0.1",
    [Parameter(Mandatory = $false)]
    [int]$DbPort = 3306
)

$ErrorActionPreference = "Stop"

if ($TestDb -notmatch '^[A-Za-z0-9_]{3,50}$') {
    throw "Ten database thu nghiem khong hop le: $TestDb"
}
if ($TestDb.ToLowerInvariant() -eq "quan_ly_thuc_tap") {
    throw "TU CHOI: Khong duoc chay script khoi tao DB thu nghiem tren database chinh quan_ly_thuc_tap."
}
if (-not $env:DB_USER -or -not $env:DB_PASSWORD) {
    throw "Vui long dat bien moi truong DB_USER va DB_PASSWORD trong phien hien tai (khong luu trong source code)."
}

$sqlFiles = @(
    "database\csdl_quan_ly_thuc_tap_sv.sql",
    "database\lop_hoc_phan.sql",
    "database\duyet_cong_bo.sql",
    "database\luong_ban_giao.sql",
    "database\nhap_diem.sql",
    "database\vb_documents.sql"
)

$root = Split-Path -Parent $PSScriptRoot
$tmpCnf = [System.IO.Path]::GetTempFileName()
try {
    Set-Content -Path $tmpCnf -Encoding ASCII -Value @(
        "[client]",
        "user=$($env:DB_USER)",
        "password=$($env:DB_PASSWORD)",
        "host=$DbHost",
        "port=$DbPort",
        "default-character-set=utf8mb4"
    )

    Write-Host "Khoi tao database thu nghiem doc lap: $TestDb tai ${DbHost}:${DbPort}"
    "CREATE DATABASE IF NOT EXISTS ``$TestDb`` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;" |
        & mysql "--defaults-extra-file=$tmpCnf"
    if ($LASTEXITCODE -ne 0) { throw "Khong tao duoc database $TestDb." }

    foreach ($rel in $sqlFiles) {
        $fullPath = Join-Path $root $rel
        if (-not (Test-Path $fullPath)) { throw "Khong tim thay tep SQL: $fullPath" }
        Write-Host " -> Nap $rel vao $TestDb ..."
        $sql = Get-Content -Path $fullPath -Raw -Encoding UTF8
        $rewritten = $sql -replace '\bquan_ly_thuc_tap\b', $TestDb
        $rewritten | & mysql "--defaults-extra-file=$tmpCnf" $TestDb
        if ($LASTEXITCODE -ne 0) { throw "Loi khi nap $rel vao $TestDb." }
    }
    Write-Host "HOAN TAT: Da khoi tao xong database thu nghiem $TestDb (khong thay doi quan_ly_thuc_tap)."
} finally {
    if (Test-Path $tmpCnf) { Remove-Item -Force $tmpCnf }
}
