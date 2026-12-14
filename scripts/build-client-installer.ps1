<#
.SYNOPSIS
    Đóng gói ứng dụng Swing Client bằng jpackage (JDK 17+).
    Mặc định tạo app-image (không cần WiX). Truyền -Type msi hoặc -Type exe khi máy đã cài WiX Toolset.
    KHÔNG nhúng mật khẩu, keystore hay địa chỉ server production vào bộ cài.
#>
[CmdletBinding()]
param(
    [ValidateSet("app-image", "msi", "exe")]
    [string]$Type = "app-image",
    [string]$AppVersion = "1.0.0",
    [string]$OutputDir = "client\build\jpackage"
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
Set-Location $RepoRoot

Write-Host "[1/3] Build :client:installDist..."
& .\gradlew.bat :client:installDist --console=plain
if ($LASTEXITCODE -ne 0) {
    throw "Gradle :client:installDist thất bại (exit $LASTEXITCODE)."
}

$InputLib = Join-Path $RepoRoot "client\build\install\client\lib"
if (-not (Test-Path $InputLib)) {
    throw "Không tìm thấy thư mục lib: $InputLib"
}
$forbiddenArtifacts = Get-ChildItem -Path (Join-Path $RepoRoot "client\build\install") -Recurse -File |
    Where-Object { $_.Name -match 'admin-recovery|AdminRecovery|^server.*\.jar$' }
if ($forbiddenArtifacts) {
    throw "Phát hiện thành phần quản trị/server không được phép đóng gói vào bộ cài client: $($forbiddenArtifacts.Name -join ', ')"
}

$MainJar = Get-ChildItem -Path $InputLib -Filter "client-*.jar" | Select-Object -First 1
if (-not $MainJar) {
    $MainJar = Get-ChildItem -Path $InputLib -Filter "client.jar" | Select-Object -First 1
}
if (-not $MainJar) {
    throw "Không tìm thấy file client jar trong $InputLib"
}

$Dest = Join-Path $RepoRoot $OutputDir
if (Test-Path $Dest) {
    Remove-Item -Recurse -Force $Dest
}
New-Item -ItemType Directory -Path $Dest | Out-Null

Write-Host "[2/3] Kiểm tra jpackage..."
$jpVersion = & jpackage --version 2>&1
if ($LASTEXITCODE -ne 0) {
    throw "Không tìm thấy jpackage trong PATH. Hãy dùng JDK 17+."
}
Write-Host "jpackage version: $jpVersion"

Write-Host "[3/3] Chạy jpackage (--type $Type)..."
$jpackageArgs = @(
    "--type", $Type,
    "--name", "QLThucTapClient",
    "--app-version", $AppVersion,
    "--vendor", "QLDanhGiaQuaTrinhHocTap",
    "--description", "Ung dung Swing Quan ly va Danh gia Qua trinh Thuc tap",
    "--input", $InputLib,
    "--main-jar", $MainJar.Name,
    "--main-class", "vn.quanlythuctap.client.UnifiedClientMain",
    "--dest", $Dest,
    "--java-options", "-Dfile.encoding=UTF-8",
    "--java-options", "-Dswing.aatext=true"
)

if ($Type -in @("msi", "exe")) {
    $jpackageArgs += @("--win-dir-chooser", "--win-menu", "--win-shortcut")
}

& jpackage @jpackageArgs
if ($LASTEXITCODE -ne 0) {
    throw "jpackage thất bại (exit $LASTEXITCODE). Với -Type msi/exe cần cài thêm WiX Toolset 3.x."
}

Write-Host "HOÀN TẤT đóng gói ($Type) tại: $Dest"
Get-ChildItem -Path $Dest
