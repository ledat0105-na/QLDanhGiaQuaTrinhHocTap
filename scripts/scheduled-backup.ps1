<#
.SYNOPSIS
    Sao lưu tự động MySQL 8 từ Docker Compose (--single-transaction, xoay vòng retention, ghi log JSON).
    KHÔNG in mật khẩu ra stdout/log. Đọc MYSQL_ROOT_PASSWORD và MYSQL_DATABASE từ biến môi trường.
#>
[CmdletBinding()]
param(
    [string]$BackupDir = "backups",
    [int]$RetentionDays = 14,
    [string]$ComposeFile = "docker-compose.yml",
    [string]$ServiceName = "mysql"
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$TargetDir = if ([IO.Path]::IsPathRooted($BackupDir)) { $BackupDir } else { Join-Path $RepoRoot $BackupDir }
New-Item -ItemType Directory -Path $TargetDir -Force | Out-Null

$LogFile = Join-Path $TargetDir "backup-history.jsonl"
$DbName = if ($env:MYSQL_DATABASE) { $env:MYSQL_DATABASE } else { "quan_ly_thuc_tap" }
$RootPwd = $env:MYSQL_ROOT_PASSWORD
if ([string]::IsNullOrWhiteSpace($RootPwd)) {
    $entry = @{ ts = (Get-Date).ToUniversalTime().ToString("o"); status = "FAILED"; reason = "Missing MYSQL_ROOT_PASSWORD env var" } | ConvertTo-Json -Compress
    Add-Content -Path $LogFile -Value $entry
    throw "Thiếu biến môi trường MYSQL_ROOT_PASSWORD."
}

$Ts = Get-Date -Format "yyyyMMdd_HHmmss"
$OutFile = Join-Path $TargetDir "${DbName}_${Ts}.sql"
$ZipFile = "${OutFile}.zip"

try {
    & docker compose -f (Join-Path $RepoRoot $ComposeFile) exec -T -e "MYSQL_PWD=$RootPwd" $ServiceName `
        mysqldump -u root --single-transaction --routines --triggers --hex-blob $DbName | Out-File -FilePath $OutFile -Encoding utf8
    if ($LASTEXITCODE -ne 0) {
        throw "mysqldump thất bại (exit $LASTEXITCODE)."
    }

    $size = (Get-Item $OutFile).Length
    if ($size -lt 512) {
        throw "File backup quá nhỏ ($size bytes), nghi ngờ dump lỗi."
    }

    Compress-Archive -Path $OutFile -DestinationPath $ZipFile -Force
    Remove-Item -Path $OutFile -Force

    # Xoay vòng giữ lại RetentionDays ngày gần nhất
    $Cutoff = (Get-Date).AddDays(-$RetentionDays)
    Get-ChildItem -Path $TargetDir -Filter "${DbName}_*.sql.zip" | Where-Object { $_.LastWriteTime -lt $Cutoff } | Remove-Item -Force

    $zipSize = (Get-Item $ZipFile).Length
    $entry = @{ ts = (Get-Date).ToUniversalTime().ToString("o"); status = "OK"; file = (Split-Path $ZipFile -Leaf); bytes = $zipSize } | ConvertTo-Json -Compress
    Add-Content -Path $LogFile -Value $entry
    Write-Host "Backup thành công: $ZipFile ($zipSize bytes)"
} catch {
    if (Test-Path $OutFile) { Remove-Item -Path $OutFile -Force -ErrorAction SilentlyContinue }
    $entry = @{ ts = (Get-Date).ToUniversalTime().ToString("o"); status = "FAILED"; reason = $_.Exception.Message } | ConvertTo-Json -Compress
    Add-Content -Path $LogFile -Value $entry
    Write-Error "BACKUP FAILED: $($_.Exception.Message)"
    exit 1
}
