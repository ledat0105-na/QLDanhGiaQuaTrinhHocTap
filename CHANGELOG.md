# Changelog

Mọi thay đổi quan trọng trên nhánh nâng cấp chuẩn sản phẩm `upgrade/quality` được ghi nhận theo từng giai đoạn.

---

## Giai đoạn 5 & Hoàn thiện (Bước A–F — Vận hành Socket 9443 & Chuẩn bị PR)

### Added
- `Dockerfile` multi-stage chạy non-root `UnifiedServerMain` (chỉ mở cổng `9443`), `docker-compose.yml` (`app` + `mysql:8.0.40`), `.env.example`, `.dockerignore`.
- `SocketHealthCheck`: kiểm tra sức khỏe thực bằng khung `PING` length-prefixed (hỗ trợ TCP & TLS).
- Log JSON cấu trúc (NDJSON) trong `MonitoringEngine` kèm tương quan `requestId` (`DbMonitor` + SLF4J `MDC` tùy chọn) và tự động che `password`/`token`/`Bearer`.
- `MysqlBackupRestoreTest`: kiểm thử tự động `mysqldump --single-transaction` và khôi phục sang database sạch trên MySQL 8.0.40 thật + tài liệu [docs/BACKUP_ROLLBACK.md](docs/BACKUP_ROLLBACK.md).
- `UnifiedGradeClient` & `UnifiedDocumentClient`: chuyển `GradeClientMain` (`9091`) và `DocumentClientMain` (`9090`) sang cổng `9443` kèm test nghiệm thu HAI và ký ba bên (`UnifiedGradeAndDocumentMigrationTest`).
- Truyền minh chứng nhị phân theo mảnh qua Socket `9443` (`SocketEvidenceTransferService`, `UnifiedEvidenceClient`, 6 action `EVIDENCE_UPLOAD_*`/`DOWNLOAD_*`): khung 1 MB, tối đa 20 MB, xác minh SHA-256 toàn tệp, chống path traversal, giới hạn đuôi tệp cấu hình được, kiểm tra lại quyền theo hồ sơ khi tải xuống (`SocketEvidenceTransferTest`), áp dụng cho `WorkflowWindow.upload()`.
- `SocketErrorAndRbacBranchTest`: nâng coverage LINE cả 5 lớp vùng socket lên **73.0%–94.0%**.
- Tài liệu: `README.md` rút gọn, `docs/README.md`, `docs/TASK_CATALOG.md`, `docs/PR_DESCRIPTION.md`, `CHANGELOG.md`.

### Changed / Fixed
- `UnifiedServerMain`: tự chạy Flyway migration khi `INTERNSHIP_MODE=mysql` (chặn `FLYWAY_DEMO_SEED=true` ở `PRODUCTION`).
- `Dockerfile`: xử lý CRLF cho `gradlew` trên Linux và khớp `*-plain.jar`.
- Gắn `@Deprecated` + log cảnh báo cho `GradeServerMain`, `DocumentServerMain`, `GradeSocketClient`, `DocumentSocketClient` (không xóa, giữ tương thích ngược).

---

## Giai đoạn 4 — Kiến trúc, Contract Test & Tách lớp

### Added
- Bộ contract test dùng chung `StoreContractTestBase` (`DemoStoreContractTest` + `MysqlStoreContractTest` trên MySQL 8.0.40 thật — 12 test).
- Tách bounded-context DAO: `MysqlTrackingIncidentDao`, `MysqlTrackingScheduleLogDao`, `MysqlTrackingEvaluationDao`, `MysqlCreditNotificationDao`, `MysqlAccountStudentOrgDao`, `DemoCreditNotificationStore`.
- Kiểm kê kênh client [docs/CLIENT_CHANNEL_INVENTORY.md](docs/CLIENT_CHANNEL_INVENTORY.md) và lộ trình hợp nhất [docs/CHANNEL_CONSOLIDATION.md](docs/CHANNEL_CONSOLIDATION.md).

### Fixed
- `MysqlStore.updateManagedAccount`: tránh vi phạm ràng buộc `CHECK (hieu_luc_den >= hieu_luc_tu)` trên MySQL 8 khi sửa tài khoản tạo cùng ngày.
- `MysqlStore.listStudentCredits`: sửa `NullPointerException` auto-unboxing khi ngưỡng môi trường `null`.
- `WorkflowSocketHandlers`: loại bỏ trường `"id"` trước khi map sang `AccountDraft`/`StudentDraft`.
- `DemoStore.saveEligibility`: tra cứu `studentId` qua `studentProfiles` đồng nhất với `MysqlStore`.

---

## Giai đoạn 3 — Bảo mật

### Added / Changed
- Rate limit đăng nhập cho cả 3 kênh (REST, RMI, Socket), khóa theo cặp `username+IP`, bỏ qua `X-Forwarded-For` không tin cậy (`LoginRateLimiterTest`).
- Hardening `OtpPasswordResetService`: thông báo trung tính, giới hạn tần suất & tối đa 5 lần sai, lưu OTP dạng SHA-256 + salt, so sánh constant-time, tra cứu tài khoản theo index.
- Xóa 100% email cá nhân hard-code khỏi mã nguồn và tài liệu.
- `SessionStore` 256-bit `SecureRandom` (`InMemorySessionStore` + `JdbcSessionStore` với Flyway `V9__session_store.sql`).
- `ProductionSafetyGuard` fail-closed ở `PRODUCTION` (chặn tắt TLS, chặn `demo`, chặn `useSSL=false`/`allowPublicKeyRetrieval=true`, chặn tài khoản mật khẩu mẫu `Demo@12345`).
- `SecurityHeadersFilter` và cookie `QLTT_SESSION` (`HttpOnly`, `SameSite=Strict`, giữ tương thích Bearer).

---

## Giai đoạn 2 — MySQL 8 thật & Flyway

### Added / Fixed
- Thay 8 file SQL rời bằng Flyway `V1..V8` (schema-only) + `db/demo/V100__demo_seed.sql` riêng cho profile `demo` + hướng dẫn nâng cấp [docs/FLYWAY_UPGRADE.md](docs/FLYWAY_UPGRADE.md). Giữ nguyên 8 file gốc trong `database/`.
- `MysqlIntegrationTest` chạy trên Testcontainers MySQL 8.0.40 thật.
- Sửa lệch phân biệt hoa/thường `ten_dang_nhap` trong `MysqlStore.account(...)` do collation `utf8mb4_unicode_ci`.

---

## Giai đoạn 0 & 1 — Baseline, JUnit 5 & CI

### Added / Fixed
- Báo cáo baseline [docs/BASELINE.md](docs/BASELINE.md) và tiến độ [docs/PROGRESS.md](docs/PROGRESS.md).
- Sửa `RmiSmoke`, đặt `INTERNSHIP_PASS_THRESHOLD=5.0` cho task `workflowSlideSmoke`, thêm `scripts/run-smokes.ps1` đọc mã thoát Gradle thật.
- Thêm JUnit 5, AssertJ, JaCoCo, bộ unit/smoke test lõi và GitHub Actions CI + OWASP weekly check.


### Giai đoạn 2 – 4 (Bổ sung hoàn thiện Swing + Unified Socket 9443 + Vận hành)
- **Báo cáo PDF/Excel (`REPORT_EXPORT`):** Xuất báo cáo hồ sơ, bảng điểm, bàn giao ra PDF (nhúng font tiếng Việt) và Excel `.xlsx` (chống formula injection) tích hợp trong `WorkflowWindow`.
- **Audit Log (`AUDIT_LOG_LIST`):** Màn hình `AuditLogWindow` dành riêng `QUAN_TRI` truy vấn `lich_su_xu_ly` trên MySQL 8 và bộ đệm `MonitoringEngine`, có lọc, phân trang và che bí mật.
- **Email bất đồng bộ:** `AsyncEmailNotificationService` (tắt mặc định `EMAIL_NOTIFICATIONS_ENABLED=false`), hàng đợi giới hạn, retry có backoff, opt-out từng tài khoản (`EMAIL_PREF_GET`/`SET`), kiểm thử bằng GreenMail.
- **Dashboard Lãnh đạo & Khoa (`EXECUTIVE_DASHBOARD`):** `ExecutiveDashboardWindow` hiển thị KPI, biểu đồ cột thuần Swing `Graphics2D`, và bảng so sánh các đợt thực tập theo phạm vi vai trò/khoa.
- **Nhập Excel hàng loạt (`IMPORT_STUDENTS_EXCEL`, `IMPORT_GRADES_EXCEL`):** Giới hạn 5 MB / 1.000 dòng, chế độ xem trước (`commit=false`), ghi nguyên tử (`commit=true`), chặn formula injection và phân biệt ô trống ≠ 0 điểm.
- **Quản lý phiên (`SESSIONS_LIST`, `SESSION_REVOKE`, `SESSION_REVOKE_ALL`):** `SessionManagementWindow` cho phép tự thu hồi hoặc Admin thu hồi phiên theo mã rút gọn 12 ký tự hex (không bao giờ lộ token thô).
- **Vận hành & Hiệu năng:** Script đóng gói `jpackage` (`scripts/build-client-installer.ps1`), kiểm tra tương thích phiên bản (`HANDSHAKE`), chỉ số vận hành `OPS_METRICS`, script sao lưu tự động (`scripts/scheduled-backup.ps1`/`.sh`), báo cáo đo tải thực tế Docker Compose MySQL 8 ở 10/50/100 kết nối đồng thời (`docs/LOAD_TEST_REPORT.md`).
- **Tái cấu trúc DAO:** Tách `MysqlDossierWorkflowDao` khỏi `MysqlStore` (giảm `MysqlStore.java` xuống còn 521 dòng không trống, 92.1% LINE coverage trên DAO mới).


### Tối ưu hiệu năng & rà bảo mật (Bước 1 – 5, 2026-12-08)
- **HikariCP `5.1.0` (`DbConnectionPool`):** Tái sử dụng kết nối SSL tới MySQL 8 cho `DbMonitor` và `JdbcSessionStore` (`maximumPoolSize=32`, `connectionTimeout=5s`, `maxLifetime=30m`, `leakDetectionThreshold=15s`).
- **`UnifiedSocketServer`:** Thay `ArrayBlockingQueue(128)` bằng `SynchronousQueue` (`maxPoolSize=maxConnections=200`), loại bỏ hoàn toàn lỗi kẹt từ client persistent thứ 33 (`0.00%` lỗi ở 100 client đồng thời, thông lượng đọc/ghi tăng 10–14×, RAM container `app` giảm 74%).
- **Bảo vệ CPU `LOGIN`:** Bổ sung semaphore giới hạn số yêu cầu xác thực đồng thời (giữ nguyên `BCRYPT_COST = 12`).
- **Rà bảo mật 4a–4g (`NewFeaturesSecurityAuditTest`):** Chống zip-bomb (`ZipSecureFile` + giới hạn dung lượng giải nén 20 MB), chặn XXE (`DOCTYPE`/`ENTITY`), giới hạn số sheet/cột/độ dài ô Excel; chống CR/LF header injection & che bí mật nội dung email; che bí mật JSON lồng nhau và sửa thứ tự redaction `Bearer` trong `AuditLogService`; ghi audit log khi `QUAN_TRI` thu hồi phiên tài khoản khác; giới hạn tần suất `HANDSHAKE`/`PING` chưa xác thực theo IP.


### Đợt Hardening kết nối, XXE & đo tải có kiểm soát (2026-12-08)
- **Kiểm kê DB & chống rò kết nối (`docs/DB_CONNECTIONS.md`, `DbConnectionPoolTest`):** Xác nhận 100% lớp Store/DAO/Repo dùng chung 1 pool HikariCP (`32 << 151` MySQL `max_connections`) và kiểm chứng trả kết nối khi transaction lỗi trên MySQL 8.0.40 thật.
- **Chống cạn kiệt kết nối trước xác thực (`UnifiedSocketServer`, `SocketConnectionHardeningTest`):** Pre-auth read timeout (`10s`), giới hạn kết nối/IP trực tiếp (`120/IP`), từ chối gọn bằng khung `RATE_LIMITED`, test 250 kết nối im lặng không rò luồng & hồi quy 100 client persistent.
- **XXE đa mã hóa & NAT handshake:** Kiểm tra nội dung XML đã giải nén UTF-8/UTF-16LE/BE bằng `SAXParserFactory` tắt `DOCTYPE`/`ENTITY`; nâng giới hạn `HANDSHAKE`/`PING` lên `300/phút/IP` kèm `UnifiedSocketClient.handshakeWithBackoff`.
- **Cố định JVM & đo tải minh bạch (`Dockerfile`, `docs/LOAD_TEST_REPORT.md`):** Khóa `JAVA_TOOL_OPTIONS="-Xms256m -Xmx512m"`, đo 10/50/100 persistent có kiểm soát RAM rảnh/sau tải và ghi rõ hạn chế đo chung máy.
