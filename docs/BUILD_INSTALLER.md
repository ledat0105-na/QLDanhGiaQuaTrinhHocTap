# Đóng gói ứng dụng Swing Client (`jpackage`)

## Yêu cầu
- JDK 17+ có sẵn công cụ `jpackage` (đã kiểm chứng trên Eclipse Adoptium JDK `17.0.21.1`).
- Để tạo bộ cài `.msi` hoặc `.exe` trên Windows: cần cài thêm **WiX Toolset 3.x** trong `PATH`.
- Nếu chưa cài WiX Toolset: dùng chế độ mặc định `-Type app-image` để tạo thư mục chạy độc lập kèm runtime JRE rút gọn (`QLThucTapClient.exe`).

## Lệnh đóng gói
```powershell
# Tạo thư mục chạy độc lập (không cần WiX)
.\scripts\build-client-installer.ps1 -Type app-image -AppVersion 1.0.0

# Tạo bộ cài Windows .msi (cần WiX Toolset 3.x)
.\scripts\build-client-installer.ps1 -Type msi -AppVersion 1.0.0
```
Kết quả xuất vào `client\build\jpackage\QLThucTapClient\` (thư mục `build/` đã nằm trong `.gitignore`, không commit file nhị phân lên Git).

## Cấu hình kết nối ngoài (KHÔNG nhúng bí mật vào bộ cài)
Ứng dụng client **không** đóng gói mật khẩu, keystore, hay IP production cố định. Khi triển khai cho người dùng cuối, cấu hình kết nối đến Unified Socket Gateway (`9443`) qua biến môi trường hoặc tham số JVM ngoài:
- `SERVER_HOST`: địa chỉ máy chủ (mặc định `127.0.0.1`)
- `SERVER_PORT`: cổng Unified Socket (mặc định `9443`)
- `TLS_ENABLED`: `true` khi chạy production
- `TLS_TRUSTSTORE` / `TLS_TRUSTSTORE_PASSWORD`: đường dẫn truststore chứng chỉ CA/server (nếu dùng chứng chỉ nội bộ)
