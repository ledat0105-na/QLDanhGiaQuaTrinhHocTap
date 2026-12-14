<#
.SYNOPSIS
    Công cụ phục hồi khẩn cấp tài khoản QUAN_TRI chạy trực tiếp trên máy chủ (cần quyền truy cập DB).
.DESCRIPTION
    Mở khóa tài khoản QUAN_TRI đang BI_KHOA và tắt cờ must_change_password khi quản trị bị kẹt.
    Ghi nhật ký kiểm toán JSON có cấu trúc (không ghi mật khẩu). Không mở qua mạng.
.EXAMPLE
    $env:DB_URL="jdbc:mysql://127.0.0.1:3306/ql_thuctap?sslMode=REQUIRED"
    $env:DB_USER="qltt_app"
    $env:DB_PASSWORD="..."
    .\scripts\admin-recovery.ps1 -Username "admin_prod" -Reason "Mo khoa quan tri ket ep doi mat khau"
#>
param(
    [Parameter(Mandatory = $true)][string]$Username,
    [Parameter(Mandatory = $true)][string]$Reason,
    [switch]$ResetPassword,
    [string]$AuditLog = "logs/admin-recovery.log"
)

$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot
try {
    if (-not (Test-Path "server/build/runtime-libs")) {
        & .\gradlew.bat :server:jar :server:copyRuntimeLibs -x test --console=plain
        if ($LASTEXITCODE -ne 0) { throw "Build server artifacts failed ($LASTEXITCODE)" }
    }
    $cp = "server/build/classes/java/main;common/build/classes/java/main;server/build/runtime-libs/*"
    $cliArgs = @(
        "-cp", $cp,
        "vn.quanlythuctap.server.AdminRecoveryMain",
        "--username=$Username",
        "--reason=$Reason",
        "--audit-log=$AuditLog"
    )
    if ($ResetPassword) {
        $cliArgs += "--reset-password=true"
    }
    & java @cliArgs
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
