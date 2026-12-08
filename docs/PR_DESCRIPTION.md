# Pull Request: Nâng cấp `QLDanhGiaQuaTrinhHocTap` lên chuẩn sản phẩm vận hành thật (`upgrade/quality`)

> **Phạm vi:** Từ GĐ4 trở đi chỉ thực hiện trên **Swing Client + Unified TLS Socket Gateway (`9443`) + Store/DAO/Flyway/Docker**. Không sửa `server/src/main/resources/static/**`, `@RestController`, `SecurityHeadersFilter`, cookie `QLTT_SESSION` sau GĐ3 (`3f6ce5f`). Không xóa kênh cũ (`REST`, `RMI`, `9090`, `9091`) hay bất kỳ tài liệu báo cáo nào.

---

## 1. Tóm tắt thay đổi theo giai đoạn

| Giai đoạn | Thay đổi chính |
|---|---|
| **GĐ0 — Baseline** | Ghi nhận hiện trạng thật tại [docs/BASELINE.md](BASELINE.md) (`server:test` = 0 test, 2 smoke lỗi). |
| **GĐ1 — Test & CI** | Sửa `rmiSmoke`, đặt env `INTERNSHIP_PASS_THRESHOLD=5.0` cho `workflowSlideSmoke`, sửa script đo thoát thật `scripts/run-smokes.ps1`, thêm JUnit 5 + AssertJ + JaCoCo + GitHub Actions CI + OWASP weekly workflow. |
| **GĐ2 — MySQL 8 & Flyway** | Chuyển 8 file `database/*.sql` thành Flyway schema-only `V1..V8` (+ `V9__session_store.sql`), tách dữ liệu mẫu sang `db/demo/V100__demo_seed.sql`, thêm Testcontainers MySQL 8.0.40 (`MysqlIntegrationTest`), sửa lệch phân biệt hoa/thường `byUsername` giữa Demo và MySQL. |
| **GĐ3 — Bảo mật** | Rate limit 3 kênh (khóa theo `username+IP`, bỏ qua `X-Forwarded-For` không tin cậy), hardening `OtpPasswordResetService` (thông báo trung tính, SHA-256 + salt, constant-time), xóa 100% email cá nhân hard-code, `SessionStore` 256-bit (`InMemorySessionStore` + `JdbcSessionStore`), `ProductionSafetyGuard` fail-closed. |
| **GĐ4 — Contract Test & Tách lớp** | Bộ contract test dùng chung DemoStore vs MySQL 8 (`StoreContractTestBase` — 12 test), sửa 4 lỗi lệch thật; tách `MysqlTrackingDao` (1210 → 467 dòng, 3 DAO), `MysqlStore` (1525 → 1019 dòng, 2 DAO), `DemoStore` (910 → 754 dòng, 1 Store) sau khi đạt ≥ 86% coverage. |
| **GĐ5 — Vận hành (Socket 9443)** | Multi-stage non-root `Dockerfile` (`UnifiedServerMain`, chỉ mở `9443`), `docker-compose.yml` (`app` + `mysql:8.0.40`), `SocketHealthCheck` (`PING`), log JSON cấu trúc có `requestId` + che mật khẩu/token, `MysqlBackupRestoreTest` (`mysqldump`/restore thật), `docs/BACKUP_ROLLBACK.md`, `README.md` gọn + `docs/README.md` + `docs/TASK_CATALOG.md`. |
| **Hoàn thiện A–F** | Kiểm chứng phạm vi `controller/` & `static/`, chạy thử Docker Compose thật (TLS `9443` + `SocketHealthCheck` + đăng nhập thật), chuyển `GradeClientMain` (`9091`) & `DocumentClientMain` (`9090`) sang `9443` + gắn `@Deprecated` cho cổng cũ, truyền minh chứng theo mảnh (`EVIDENCE_UPLOAD_*`/`DOWNLOAD_*` có SHA-256, tối đa 20 MB, chống path traversal) cho `WorkflowWindow`, nâng coverage cả 5 lớp vùng socket lên **73.0%–94.0%**. |

---

## 2. Cách nâng cấp database cũ (đã tạo bằng 8 file `database/*.sql`)

Xem hướng dẫn chi tiết từng bước tại **[docs/FLYWAY_UPGRADE.md](FLYWAY_UPGRADE.md)**:
1. Chụp backup MySQL trước bằng `mysqldump --single-transaction` (xem [docs/BACKUP_ROLLBACK.md](BACKUP_ROLLBACK.md)).
2. Chạy lần đầu với biến môi trường `FLYWAY_BASELINE_ON_MIGRATE=true` và `FLYWAY_BASELINE_VERSION=8` để Flyway đánh dấu schema hiện có là `V8` rồi tự động chạy tiếp `V9__session_store.sql` (tạo bảng `phien_dang_nhap`).
3. Sau lần đầu thành công, đặt lại `FLYWAY_BASELINE_ON_MIGRATE=false`.

---

## 3. Cách chạy kiểm thử

```powershell
# Toàn bộ build + 51 test JUnit 5 (gồm MySQL 8.0.40 Testcontainers, contract test, backup/restore, socket ops) + JaCoCo
.\gradlew.bat clean build --console=plain

# Kiểm thử riêng vùng socket & truyền minh chứng theo mảnh
.\gradlew.bat :server:test --tests "*Socket*" --tests "*UnifiedGradeAndDocumentMigrationTest*" --console=plain

# Kiểm thử 2 đường legacy 9090 / 9091 vẫn tương thích
.\gradlew.bat :server:nhapDiemSmoke :server:vanbanSmoke --console=plain

# Kiểm thử Swing UI 15 vai trò & phân hệ học vụ qua Socket 9443 (không cần HTTP server)
.\gradlew.bat :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain
```

---

## 4. Cách chạy bằng Docker (chỉ Socket TLS `9443`)

```bash
cp .env.example .env
# Điền mật khẩu DB, mật khẩu keystore trong .env và đặt ./certs/server-keystore.p12
docker compose build
docker compose up -d
docker compose ps   # Chờ mysql và app đều báo (healthy)
```
Dừng và dọn container/volume của dự án: `docker compose down -v`.

---

## 5. Thay đổi ảnh hưởng đồng đội (Session & Flyway)

- **Flyway tự động chạy khi khởi động `UnifiedServerMain` (`INTERNSHIP_MODE=mysql`):**
  - Database mới tinh sẽ tự tạo đủ bảng `V1..V9` với **0 tài khoản demo** (an toàn production).
  - Nếu chạy môi trường DEV/TEST cần tài khoản mẫu `Demo@12345`, bật `FLYWAY_DEMO_SEED=true` với `APP_ENV=DEVELOPMENT` hoặc `TEST` (hệ thống tự chặn nếu `APP_ENV=PRODUCTION`).
  - Database cũ đã tạo tay bằng 8 file SQL cần `FLYWAY_BASELINE_ON_MIGRATE=true` ở lần khởi chạy đầu tiên.
- **SessionStore (`V9__session_store.sql` — bảng `phien_dang_nhap`):**
  - Token phiên chuyển sang 256-bit `SecureRandom`, lưu dưới dạng SHA-256 hash trong DB (`JdbcSessionStore`) khi chạy MySQL; phiên cũ trước khi nâng cấp sẽ cần đăng nhập lại.
- **Cổng mặc định của `GradeClientMain` và `DocumentClientMain`:**
  - Mặc định kết nối `9443` (`UnifiedServerMain`) thay vì `9091`/`9090`. Vẫn giữ `GradeServerMain` (`9091`) và `DocumentServerMain` (`9090`) ở trạng thái `@Deprecated` để tương thích ngược.

---

## 6. Rủi ro đã biết

- `WorkflowWindow` giữ nhánh fallback `HttpClient` chỉ khi khởi tạo với `socket == null` (phục vụ `WorkflowWindowSmoke` cũ); khi chạy ứng dụng Swing thật (`socket != null`) mọi thao tác kể cả tải minh chứng đều đi qua Socket `9443`.
- Workflow OWASP `dependency-check.yml` cần cấu hình GitHub Secret `NVD_API_KEY` để quét CVE hàng tuần (nếu thiếu sẽ tự bỏ qua có thông báo).
- `MysqlStore.java` còn 1019 dòng không trống (phần luồng hồ sơ); đã có 86.5% coverage, có thể tách tiếp `MysqlDossierWorkflowDao` ở PR tiếp theo.

---

## 7. Danh sách kiểm tra tay trước khi merge

- [ ] Mở `UnifiedServerMain` + `client:run`, đăng nhập thử đủ các vai trò chính (`demo01`, `demo_gv`, `demo_giaovu`, `demo_pdt`, `demo_truongkhoa`, `demo_admin`).
- [ ] Trong `WorkflowWindow`, tải lên 1 tệp minh chứng PDF/PNG > 1 MB và kiểm tra hiển thị phiên bản mới.
- [ ] Mở `GradeClientMain` và `DocumentClientMain` kết nối cổng `9443`, kiểm tra nhập điểm (0 vs ô trống, tổng 7.60) và ký đề cương 3 bên.
- [ ] Chạy thử nâng cấp 1 bản sao database MySQL cũ bằng `FLYWAY_BASELINE_ON_MIGRATE=true` theo `docs/FLYWAY_UPGRADE.md`.
- [ ] Kiểm tra `APP_ENV=PRODUCTION` với `TLS_ENABLED=false` bị chặn khởi động đúng kỳ vọng (`ProductionSafetyGuard`).


---

## Bổ sung Giai đoạn 2 – 5 (2026-12-08)

- **Tính năng sản phẩm trên Swing + Socket 9443:** Xuất báo cáo PDF (tiếng Việt) & Excel (`REPORT_EXPORT`), màn hình Audit Log (`AUDIT_LOG_LIST` + `AuditLogWindow`), thông báo Email bất đồng bộ (`AsyncEmailNotificationService` tắt mặc định, test GreenMail), Dashboard Lãnh đạo & Khoa (`EXECUTIVE_DASHBOARD` + `ExecutiveDashboardWindow`), nhập Excel hàng loạt (`IMPORT_STUDENTS_EXCEL` / `IMPORT_GRADES_EXCEL`), quản lý phiên đăng nhập không lộ token (`SESSIONS_LIST` / `SESSION_REVOKE` / `SESSION_REVOKE_ALL` + `SessionManagementWindow`).
- **Vận hành & đo tải:** Đóng gói `jpackage` (`scripts/build-client-installer.ps1`), handshake tương thích phiên bản client (`HANDSHAKE`), chỉ số vận hành `OPS_METRICS` (admin-only JSON qua socket), script sao lưu định kỳ Windows/Linux (`scripts/scheduled-backup.*`), đo tải thực tế trên Docker Compose (`mysql:8.0.40` + TLS `9443`) ở 10/50/100 kết nối đồng thời (`0.00%` lỗi, `docs/LOAD_TEST_REPORT.md`).
- **Kiến trúc & kiểm chứng cuối:** Tách `MysqlDossierWorkflowDao` khỏi `MysqlStore` (`521` dòng không trống, DAO mới `92.1%` LINE coverage); `clean build` + 2 Swing UI smokes **62/62 JUnit PASSED** + **2/2 Swing UI smokes PASSED** (`64.4%` server LINE coverage); `controller/` và `static/` **0 file thay đổi** kể từ `3f6ce5f`. Xem chi tiết tại `docs/MORNING_REPORT.md`.


---

## Bổ sung Tối ưu hiệu năng & Rà bảo mật (Bước 1 – 5, 2026-12-08)

- **Đo tải tách kịch bản & sửa đúng 3 nút thắt (`docs/LOAD_TEST_REPORT.md`):** Thêm HikariCP `5.1.0` (`DbConnectionPool`), sửa lỗi kẹt 32 client persistent trong `UnifiedSocketServer` (`SynchronousQueue`), và thêm giới hạn đồng thời `LOGIN` giữ nguyên `BCRYPT_COST = 12`. Trên Docker Compose MySQL 8.0.40 + TLS `9443`: 100 client persistent đạt **0.00% lỗi**, ĐỌC tăng **~14×** (`617–688 rps`, p50 `89–93 ms`), GHI tăng **~12×** (`1,436–1,683 rps`, p50 `31–44 ms`), RAM container `app` giảm **74%** (`1.161 GiB → 305.8 MiB`).
- **Rà bảo mật các tính năng mới (`NewFeaturesSecurityAuditTest` 6/6 PASS):** Chống zip-bomb/XXE và giới hạn sheet/cột/ô khi nhập Excel; kiểm phạm vi server khi xuất báo cáo; kiểm chủ sở hữu & ghi audit log khi admin thu hồi phiên; chống CR/LF header injection & che bí mật email; che bí mật JSON lồng nhau trong Audit Log; giới hạn tần suất `HANDSHAKE`/`PING`; xác nhận `OPS_METRICS` chỉ `QUAN_TRI` và 0 PII.
- **Kiểm chứng cuối:** `clean build` + 2 Swing UI smokes **69/69 JUnit PASSED** + **2/2 Swing UI smokes PASSED** (`64.7%` server LINE coverage), `docker compose build/up/healthcheck/down` **exit 0**, `controller/` và `static/` **0 file thay đổi**. Xem `docs/MORNING_REPORT.md`.


---

## Bổ sung Đợt Hardening kết nối, XXE & đo tải có kiểm soát (2026-12-08)

- **DB Pool & ngân sách (`docs/DB_CONNECTIONS.md`, `DbConnectionPoolTest`):** 100% 13 lớp truy cập DB đi qua 1 pool HikariCP dùng chung (`32 << 151` MySQL `max_connections`), kiểm chứng trả kết nối khi giao dịch ném ngoại lệ trên MySQL 8.0.40 thật.
- **Chống cạn kiệt kết nối (`UnifiedSocketServer`, `SocketConnectionHardeningTest`):** Pre-auth timeout (`10s`), giới hạn kết nối/IP trực tiếp (`120/IP`), từ chối gọn `RATE_LIMITED`, test 250 kết nối im lặng không rò luồng và test hồi quy 100 client persistent.
- **XXE UTF-8/UTF-16 & NAT Handshake:** `BulkExcelImportService` kiểm tra nội dung XML đã giải nén với `SAXParserFactory` tắt `DOCTYPE`/`ENTITY` (UTF-8/UTF-16LE/BE); ngưỡng `HANDSHAKE`/`PING` = `300/phút/IP` + `UnifiedSocketClient.handshakeWithBackoff`.
- **Kiểm chứng cuối:** **73/73 JUnit PASSED** + **2/2 Swing UI smokes PASSED** (`65.0%` JaCoCo `:server` LINE), `docker compose build/up/healthcheck/down` (`-Xms256m -Xmx512m`) **exit 0**, `controller/` và `static/` **0 file thay đổi**.
