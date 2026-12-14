# Trạng thái bị chặn (BLOCKED) — BƯỚC 4 Giai đoạn 5 trên `upgrade/quality`

**Ngày ghi nhận:** 2026-12-14  
**Nhánh:** `upgrade/quality` (CHƯA `git push` theo quy tắc "Chỉ push khi `gradlew clean build` xanh").

## 1. Nguyên nhân bị chặn (môi trường, không phải lỗi mã nguồn)

Docker Desktop Linux Engine không chạy trên máy host:
```text
failed to connect to the docker API at npipe:////./pipe/dockerDesktopLinuxEngine;
check if the path is correct and if the daemon is running:
open //./pipe/dockerDesktopLinuxEngine: The system cannot find the file specified.
```

Hệ quả khi chạy `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain`:
- **Toàn bộ 69/69 bài test không phụ thuộc Docker đều PASSED** (gồm `:client:test` `FriendlyErrorUiSmokeTest` 1/1 PASS, `DemoStoreContractTest` **13/13 PASS** với đủ 7 bài test mới của Giai đoạn 5, `Phase5EndToEndSocketSmokeTest` **1/1 PASS** qua TCP Socket `9443`, và 2/2 Swing UI smokes `:client:academicWindowsUiSmoke` & `:client:roleUiRbacSmoke` **PASS**).
- **18 bài test MySQL 8 (Testcontainers `@Testcontainers(disabledWithoutDocker = true)`) bị SKIPPED**: `MysqlStoreContractTest` (13), `MysqlIntegrationTest` (2), `MysqlBackupRestoreTest` (1), `AuditLogServiceTest` (2).
- **2 bài test MySQL 8 không có `disabledWithoutDocker` bị FAILED** (`IllegalStateException: Could not find a valid Docker environment`):
  - `DbConnectionPoolTest.connectionsAreReturnedToHikariPoolWhenTransactionsThrowExceptions()`
  - `SessionManagementTest.mysqlJdbcSessionStoreListsAndRevokesByShortId()`
- **`docker compose build / up / healthcheck / down`** không thể thực thi khi Docker Engine tắt.

## 2. Cách gỡ chặn (khi mở Docker Desktop)

1. Khởi động **Docker Desktop** và chờ `docker info` trả về thành công.
2. Chạy lại kiểm chứng cuối trên `upgrade/quality` (toàn bộ 7 contract test mới đã nằm sẵn trong `StoreContractTestBase` nên sẽ tự chạy trên cả `DemoStore` và `MySQL 8.0.40` thật):
   ```powershell
   cd C:\test\QLDanhGiaQuaTrinhHocTap
   .\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain
   ```
3. Chạy kiểm chứng Docker Compose (`build` → `up -d` → `SocketHealthCheck` → `down -v`, không đụng container sẵn có).
4. Khi `clean build` xanh hoàn toàn (0 failed, 0 skipped), xóa `docs/BLOCKED.md`, cập nhật `docs/PROGRESS.md` & `docs/MORNING_REPORT.md`, rồi `git push origin upgrade/quality`.
