<#
.SYNOPSIS
    CÔNG CỤ PHỤC HỒI QUẢN TRỊ CỤC BỘ — CHỈ CHẠY TRỰC TIẾP TRÊN MÁY CHỦ CÓ QUYỀN CSDL (KHÔNG QUA MẠNG).
.DESCRIPTION
    Mở khóa tài khoản QUAN_TRI đang BI_KHOA và gỡ kẹt must_change_password.
    - Thông tin DB đọc hoàn toàn từ biến môi trường DB_URL, DB_USER, DB_PASSWORD (KHÔNG nhận qua tham số dòng lệnh).
    - KHÔNG in mật khẩu CSDL hay mật khẩu tạm ra màn hình, lịch sử shell hoặc tệp log.
    - Nếu dùng -ResetPassword, bắt buộc truyền -PasswordOut để ghi mật khẩu tạm vào tệp riêng hạn chế quyền đọc.
    - Không gõ mật khẩu trực tiếp trong lệnh: hãy nạp từ tệp cấu hình server bảo mật hoặc Read-Host -AsSecureString.
.EXAMPLE
    # Nạp DB_URL/DB_USER/DB_PASSWORD từ môi trường máy chủ (không gõ mật khẩu trực tiếp vào lịch sử lệnh)
    .\scripts\admin-recovery.ps1 -Username "admin_prod" -Reason "Mo khoa quan tri ket ep doi mat khau"
#>
param(
    [Parameter(Mandatory = $true)][string]$Username,
    [Parameter(Mandatory = $true)][string]$Reason,
    [switch]$ResetPassword,
    [string]$PasswordOut = "",
    [string]$AuditLog = "logs/admin-recovery.log"
)

if ([string]::IsNullOrWhiteSpace($env:DB_URL) -or [string]::IsNullOrWhiteSpace($env:DB_USER)) {
    [Console]::Error.WriteLine("[ADMIN-RECOVERY ERROR] Thieu bien moi truong DB_URL hoac DB_USER (khong nhan thong tin DB qua tham so dong lenh).")
    exit 1
}
if ($ResetPassword -and [string]::IsNullOrWhiteSpace($PasswordOut)) {
    [Console]::Error.WriteLine("[ADMIN-RECOVERY ERROR] Khi dung -ResetPassword, bat buoc chi dinh -PasswordOut <duong_dan_tep> (khong in mat khau ra man hinh/log).")
    exit 1
}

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
        $cliArgs += "--password-out=$PasswordOut"
    }
    & java @cliArgs
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
