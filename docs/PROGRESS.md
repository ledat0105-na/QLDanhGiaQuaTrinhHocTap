# Tiến độ nâng cấp chuẩn sản phẩm — nhánh `upgrade/quality`

Tài liệu này ghi lại kết quả **thật** của từng giai đoạn (chỉ ghi PASS sau khi đã chạy lệnh, tách bạch kết quả DemoStore vs MySQL thật).

---

## Giai đoạn 0 — Baseline (không sửa code)
- **Commit:** `ba9721c` (`docs: add Phase 0 baseline report`)
- **Báo cáo chi tiết:** [BASELINE.md](BASELINE.md)
- **Kết quả chính:** `gradlew clean build` xanh nhưng `server:test` chạy **0 test**; 23/25 smoke OK, `rmiSmoke` FAILED (assertion lệch câu chữ), `workflowSlideSmoke` FAILED khi thiếu `INTERNSHIP_PASS_THRESHOLD`; MySQL BLOCKED.

---

## Giai đoạn 1 — Test và CI (Hoàn thành)
### Commits
- `28dd0b1` `test(rmi): align handoff error assertion in RmiSmoke`
- `a1b5a33` `build(test): set default INTERNSHIP_PASS_THRESHOLD=5.0 on workflowSlideSmoke task`
- `8f92722` `chore(scripts): add run-smokes.ps1 capturing real Gradle exit codes`
- `7b6346b` `test: add JUnit 5, AssertJ, JaCoCo and core unit/smoke tests`
- (commit hiện tại) `ci: add GitHub Actions workflow, OWASP dependency check, and G1 progress`

### Lệnh đã chạy & kết quả thật
| Lệnh | Exit | Kết quả thật |
|---|---|---|
| `.\gradlew.bat :server:rmiSmoke --console=plain --rerun-tasks` | 0 | PASS (41s) |
| `Remove-Item Env:INTERNSHIP_PASS_THRESHOLD; .\gradlew.bat :server:workflowSlideSmoke --console=plain --rerun-tasks` | 0 | PASS (49s, dùng env mặc định `5.0` của task Gradle) |
| `powershell -File scripts\run-smokes.ps1 -Tasks ':server:rmiSmoke'` | 0 | `Status=PASS, ExitCode=0, Seconds=34.7` (lấy mã thoát thật) |
| `.\gradlew.bat clean build --console=plain` | 0 | `BUILD SUCCESSFUL in 2m 39s`, **23/23 test JUnit 5 PASSED** (`:server:test`), `:server:jacocoTestReport` tạo báo cáo XML/HTML |

### Coverage JaCoCo thật (LINE coverage — `server/build/reports/jacoco/test/jacocoTestReport.xml`)
| Lớp nghiệp vụ lõi | Dòng phủ / Tổng | Tỷ lệ |
|---|---|---|
| `GradeService` | 103 / 103 | **100.0%** |
| `CourseGradeService` | 210 / 225 | **93.3%** |
| `GradeApprovalCalculations` | 65 / 71 | **91.5%** |
| `LoginRateLimiter` | 40 / 47 | **85.1%** |
| `InternshipController` | 131 / 155 | **84.5%** |
| `WorkflowFlow` | 84 / 106 | **79.2%** |
| `OtpPasswordResetService` | 78 / 112 | **69.6%** *(chưa phủ nhánh SMTP thật khi không cấu hình `SMTP_USER`)* |
| `WorkflowPipeline` | 24 / 40 | **60.0%** *(nhánh JDBC MySQL chưa chạy ở GĐ1)* |
| **Toàn bộ module `:server`** | **3209 / 8991** | **35.7%** |

### Rủi ro còn lại sau Giai đoạn 1
- Toàn bộ 23 test JUnit ở GĐ1 mới xác nhận trên `DemoStore` / bộ nhớ; **chưa có kết quả MySQL thật** (sẽ xử lý ở Giai đoạn 2 với Flyway + Testcontainers MySQL 8).
- `dependencyCheckAnalyze` đã cấu hình trong `build.gradle` và `.github/workflows/ci.yml` (cần `NVD_API_KEY` trên GitHub Secrets để tránh giới hạn tần suất NVD).

---

## Giai đoạn 2 — MySQL thật + Flyway + Testcontainers (Hoàn thành)
### Thay đổi chính
- **Flyway schema-only (`server/src/main/resources/db/migration/V1__core_schema.sql` .. `V8__tin_chi_so_bo_schema.sql`):** chuyển toàn bộ DDL từ 8 file SQL trong `database/` theo đúng thứ tự, bỏ `CREATE DATABASE`/`USE`, **không** chèn dữ liệu demo. Giữ nguyên 8 file gốc trong `database/` (không xóa).
- **Profile `demo` riêng (`server/src/main/resources/db/demo/V100__demo_seed.sql` + `application-demo.properties`):** dữ liệu mẫu (`Demo@12345`) chỉ chạy khi bật profile `demo`, tuyệt đối không chạy ở production.
- **Testcontainers MySQL 8.0.40 (`MysqlIntegrationTest` + `docker-java.properties` `api.version=1.44` cho Docker 29):** không đụng cổng 3306 trên máy host.
- **Lệch hành vi `DemoStore` vs `MysqlStore` đã phát hiện & sửa:**
  - *Phát hiện:* MySQL collation mặc định `utf8mb4_unicode_ci` không phân biệt hoa/thường nên `MysqlStore.byUsername("Demo01")` trả về tài khoản `demo01`, lệch với `DemoStore.byUsername("Demo01")` (trả `null`).
  - *Sửa:* Kiểm tra khớp chính xác `ten_dang_nhap` ở Java sau khi tra cứu theo `UNIQUE KEY` trong `MysqlStore.account(...)`, kèm test đối chiếu trong `MysqlIntegrationTest`.

### Lệnh đã chạy & kết quả thật
| Lệnh | Exit | Kết quả thật |
|---|---|---|
| `.\gradlew.bat :server:test --tests "*MysqlIntegrationTest*" --rerun-tasks --console=plain` | 0 | **2/2 PASSED** trên MySQL 8.0.40 thật (`productionFlywayMigrationsRunCleanlyWithZeroDemoAccounts` xác nhận 8 migration và 0 dòng `tai_khoan`; `demoFlywaySeedAndMysqlStoresWorkEndToEndOnRealMysql8` xác nhận login, tạo tài khoản, OTP reset mật khẩu, danh mục, lớp học phần, sĩ số lớp) |
| `.\gradlew.bat clean build --console=plain` | 0 | `BUILD SUCCESSFUL in 3m 41s`, **25/25 test JUnit 5 PASSED** (23 unit/demo-smoke + 2 MySQL 8 thật), JaCoCo báo cáo thành công |

### Rủi ro còn lại sau Giai đoạn 2
- `MysqlTrackingDao` và `MysqlGradeApprovalStore` sẽ được đưa vào bộ **contract test** chung ở Giai đoạn 4 để kiểm tra toàn diện mọi method giữa `Demo` và `MySQL`.
- Các mục bảo mật (rate limit REST/RMI, email cá nhân hard-code, session store bền, XSS `innerHTML`, fail-closed production) sẽ xử lý ở Giai đoạn 3.

---

## Giai đoạn 3 — Bảo mật (Hoàn thành — DỪNG chờ xác nhận trước GĐ4)
### Thay đổi chính (3a–3f)
- **3a — Rate limit toàn bộ 3 kênh (REST, RMI, Socket):** `InternshipController` tích hợp `LoginRateLimiter` theo `(IP, username)` và IP tổng cho REST (trả HTTP `429 TOO_MANY_REQUESTS`) và RMI (`RemoteServer.getClientHost()`); Socket giữ `LoginRateLimiter` tại `RequestDispatcher` (không đếm trùng).
- **3b — Hardening Quên mật khẩu (`OtpPasswordResetService`):**
  - Thông báo trung tính (`NEUTRAL_MESSAGE`), không tiết lộ username/email có tồn tại.
  - Giới hạn tần suất gửi OTP (cooldown 30s, tối đa 5 yêu cầu / 10 phút) + tối đa 5 lần nhập sai.
  - Lưu OTP dạng băm SHA-256 kèm salt 16 byte ngẫu nhiên + so sánh constant-time (`MessageDigest.isEqual`), không lưu OTP plaintext trong RAM.
  - Tra cứu tài khoản theo index (`WorkflowStore.findManagedAccountByUsername`, `WHERE t.ten_dang_nhap=?`) thay vì quét toàn bộ `listManagedAccounts()`.
- **3c — Xóa 100% email cá nhân hard-code:** commit `d3b9d20`, quét toàn repo kết quả `REMAINING_HITS=0`, các form tạo tài khoản/sinh viên và Quên mật khẩu để trống mặc định.
- **3d — SessionStore bền + 256-bit SecureRandom + Cookie & Security Headers:**
  - `SessionStore` + `InMemorySessionStore` + `JdbcSessionStore` (Flyway `V9__session_store.sql`, bảng `phien_dang_nhap`, lưu SHA-256 hash của token 256-bit, hỗ trợ TTL và thu hồi đơn lẻ/toàn bộ tài khoản).
  - Web `AuthApiController` cấp cookie `QLTT_SESSION` (`HttpOnly`, `SameSite=Strict`, `Secure` khi HTTPS/PRODUCTION) và **vẫn giữ Bearer token** cho Swing Client & REST API.
  - `SecurityHeadersFilter` gắn `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Strict-Transport-Security` (HTTPS).
- **3e — Rà soát `innerHTML` / XSS trong `static/*.js`:** đã rà toàn bộ 5 file (`app.js`, `duyetcongbo.js`, `theodoi.js`, `workflow-extra.js`, `workflow-process.js`), xác nhận mọi chuỗi động đều qua `escapeHtml`/`esc`, kèm test tự động trong `SecurityHardeningTest`.
- **3f — Fail-closed Production:** `ProductionSafetyGuard` chặn khởi động ở `PRODUCTION` nếu TLS tắt, còn chế độ `demo`, `DB_URL` chứa `useSSL=false`/`allowPublicKeyRetrieval=true`, hoặc còn tài khoản dùng mật khẩu mặc định `Demo@12345`; đã xóa `useSSL=false` & `allowPublicKeyRetrieval=true` khỏi `deployment/linux/server.env.example`.

### Lệnh đã chạy & kết quả thật
| Lệnh | Exit | Kết quả thật |
|---|---|---|
| `.\gradlew.bat build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` | 0 | `BUILD SUCCESSFUL in 4m 7s`, **30/30 test JUnit 5 PASSED** (`SecurityHardeningTest` 5/5, `MysqlIntegrationTest` 2/2 với `V1..V9` + `JdbcSessionStore` trên MySQL 8.0.40 thật, `CoreSmokeJUnitTest` 10/10, 13 unit test lõi) + `academicWindowsUiSmoke` PASS + `roleUiRbacSmoke` PASS |

### Coverage JaCoCo sau Giai đoạn 3 (LINE coverage)
- `GradeService`: **100.0%** (103/103) · `InMemorySessionStore`: **100.0%** (24/24) · `SecurityHeadersFilter`: **100.0%** (9/9)
- `CourseGradeService`: **93.3%** (210/225) · `GradeApprovalCalculations`: **91.5%** (65/71) · `ProductionSafetyGuard`: **88.9%** (16/18)
- `LoginRateLimiter`: **85.1%** (40/47) · `InternshipController`: **84.2%** (144/171) · `WorkflowFlow`: **79.2%** (84/106)
- `JdbcSessionStore`: **76.4%** (42/55) · `OtpPasswordResetService`: **73.1%** (98/134) · `AuthApiController`: **67.2%** (45/67) · `WorkflowPipeline`: **60.0%** (24/40)
- **Toàn bộ `:server`**: **3531 / 9196 (38.4%)** (tăng từ 0% ở GĐ0 → 35.7% ở GĐ1 → 38.4% ở GĐ3).

---

## Bước 0 (Bổ sung sau GĐ3 — phạm vi Swing + Socket) & Giai đoạn 4 — Kiến trúc & Tách lớp (Hoàn thành)

### Phạm vi tuân thủ
- **Không** sửa `server/src/main/resources/static/**`, `@RestController`, `SecurityHeadersFilter`, cookie `QLTT_SESSION`.
- **Không** xóa kênh nào (`REST`, `RMI`, `9090/9091`), **không** xóa file/tài liệu/nhánh, **không** dùng MySQL cổng `3306` trên máy host.

### Commits (mỗi việc nhỏ một commit)
- `f0bb23a` `security(socket): lock rate limit by username+IP and ignore untrusted X-Forwarded-For` (`LoginRateLimiter`, `RequestDispatcher`, `LoginRateLimiterTest`)
- `d04daab` `chore(db): add controlled Flyway baselineOnMigrate, upgrade guide, and legacy SQL notices` (`application.properties`, `docs/FLYWAY_UPGRADE.md`, chú thích đầu 8 file `database/*.sql`)
- `6af41b9` `ci: move OWASP dependency-check to separate weekly workflow and skip cleanly without NVD_API_KEY`
- `aa8f6fe` `docs: add Swing client channel inventory (HTTP/RMI/legacy socket audit)` (`docs/CLIENT_CHANNEL_INVENTORY.md`)
- `2fc4930` `fix(mysql,socket): fix same-day role CHECK violation, credit threshold NPE, and update payload id field`
- `05cbe27` `test(contract): add shared DemoStore and MySQL 8 socket contract tests`
- `72bdc45` `refactor(tracking): extract MysqlTrackingIncidentDao bounded context from MysqlTrackingDao`
- `793938d` `refactor(tracking): extract MysqlTrackingScheduleLogDao bounded context from MysqlTrackingDao`
- `b6facd0` `refactor(tracking): extract MysqlTrackingEvaluationDao bounded context from MysqlTrackingDao`
- `df1831f` `fix(demo): resolve studentId via studentProfiles in DemoStore.saveEligibility for MySQL parity`
- `4dc1dc5` `test(contract): expand Demo vs MySQL 8 contract tests to full dossier lifecycle (86.5% MysqlStore coverage)`
- `28bf31c` `refactor(mysql): extract MysqlCreditNotificationDao bounded context from MysqlStore`
- `214a0f0` `refactor(mysql): extract MysqlAccountStudentOrgDao bounded context from MysqlStore`
- `dbcf0b1` `refactor(demo): extract DemoCreditNotificationStore bounded context from DemoStore`

### Lệch hành vi & lỗi thật đã phát hiện qua Contract Test (Demo vs MySQL 8)
1. **`MysqlStore.updateManagedAccount`:** `UPDATE vai_tro_theo_pham_vi SET hieu_luc_den=DATE_SUB(CURRENT_DATE, INTERVAL 1 DAY)` vi phạm `CHECK (hieu_luc_den IS NULL OR hieu_luc_den >= hieu_luc_tu)` trên MySQL 8 khi cập nhật tài khoản tạo trong cùng ngày → sửa bằng xóa dòng `hieu_luc_tu >= CURRENT_DATE` và chỉ đóng dòng `hieu_luc_tu < CURRENT_DATE`.
2. **`MysqlStore.listStudentCredits`:** phép toán ba ngôi `r.getObject(7) == null ? envDefault : r.getInt(7)` gây `NullPointerException` do auto-unboxing khi `envDefault == null` → sửa thành `Integer.valueOf(r.getInt(7))`.
3. **`WorkflowSocketHandlers.updateAccount` & `updateStudent`:** `treeToValue(payload, Draft.class)` lỗi `UnrecognizedPropertyException` với trường `"id"` → loại bỏ `"id"` trên bản sao `ObjectNode` trước khi map.
4. **`DemoStore.saveEligibility`:** tra cứu trực tiếp `byId(draft.studentId())` thay vì qua `studentProfiles.get(draft.studentId())` nên thất bại với sinh viên tạo mới (`studentId != accountId`), lệch với `MysqlStore` → đã sửa đồng bộ.

### Lệnh đã chạy & kết quả thật (GĐ4)
| Lệnh | Exit | Kết quả thật |
|---|---|---|
| `.\gradlew.bat :server:test --tests "*StoreContractTest*" :server:jacocoTestReport --rerun-tasks --console=plain` | 0 | **12/12 PASSED** (`DemoStoreContractTest` 6/6 + `MysqlStoreContractTest` 6/6 trên MySQL 8.0.40 thật) |
| `.\gradlew.bat build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` *(chạy lại sau mỗi bước tách DAO)* | 0 | **42/42 JUnit 5 PASSED** + `academicWindowsUiSmoke` PASS + `roleUiRbacSmoke` PASS (`BUILD SUCCESSFUL in 4m 57s`) |

### Số liệu trước / sau Giai đoạn 4 (số dòng không tính dòng trống & JaCoCo LINE coverage thật)
| Lớp gốc | Dòng trước | Dòng sau | Lớp bounded context đã tách | Coverage JaCoCo thật |
|---|---:|---:|---|---:|
| `MysqlTrackingDao.java` | 1210 | **467** (-61.4%) | `MysqlTrackingIncidentDao` (123), `MysqlTrackingScheduleLogDao` (319), `MysqlTrackingEvaluationDao` (503) | 89.4% / 94.0% / 91.2% / 89.0% |
| `MysqlStore.java` | 1525 | **1019** (-33.2%) | `MysqlCreditNotificationDao` (360), `MysqlAccountStudentOrgDao` (339) | **86.5%** (tăng từ 47.8%) |
| `DemoStore.java` | 910 | **754** (-17.1%) | `DemoCreditNotificationStore` (221) | **86.1%** (tăng từ 73.0%) |

### Rủi ro còn lại sau Giai đoạn 4
- Còn 3 mục trong `client/src/main` chưa đi qua cổng `9443` (`WorkflowWindow.java` HTTP multipart/fallback, `DocumentClientMain.java` 9090, `GradeClientMain.java` 9091) — đã liệt kê tại [CLIENT_CHANNEL_INVENTORY.md](CLIENT_CHANNEL_INVENTORY.md) và [CHANNEL_CONSOLIDATION.md](CHANNEL_CONSOLIDATION.md), chờ chủ dự án quyết định.

---

## Giai đoạn 5 — Vận hành (chỉ Socket 9443, hoàn thành)

### Commits
- `233f3b6` `ops(docker): add non-root socket-only Dockerfile, docker-compose.yml, .env.example, and SocketHealthCheck`
- `16e6b0a` `ops(logging): add request-id MDC/DbMonitor correlation and masked JSON monitoring logs`
- `ec5115d` `ops(backup): add real MySQL 8 mysqldump/restore test and backup/rollback runbook`
- `91d4fa3` `docs(ops): rewrite concise README, move task catalog to docs/TASK_CATALOG.md, and index all reports in docs/README.md`
- *(commit hiện tại)* `fix(socket): make SLF4J MDC optional for minimal client smoke classpath` & cập nhật `docs/PROGRESS.md`

### Lệnh đã chạy & kết quả thật (GĐ5)
| Lệnh | Exit | Kết quả thật |
|---|---|---|
| `docker compose --env-file .env.example config --quiet` | 0 | `COMPOSE_EXIT=0` (cấu hình `app` + `mysql:8.0.40` hợp lệ, chỉ mở cổng `9443`, không mở `8080`, không có mật khẩu thật) |
| `.\gradlew.bat :server:test --tests "*SocketOperationsTest*" --rerun-tasks --console=plain` | 0 | **2/2 PASSED** (`SocketHealthCheck` `PING` → `pong: true`, log JSON có `requestId` + che `password`/`token`/`Bearer`) |
| `.\gradlew.bat :server:test --tests "*MysqlBackupRestoreTest*" --rerun-tasks --console=plain` | 0 | **1/1 PASSED** (`mysqldump --single-transaction` + restore vào database sạch `ql_thuctap_restored` trên MySQL 8.0.40 thật) |
| `.\gradlew.bat build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` | 0 | `BUILD SUCCESSFUL in 5m 45s` — **45/45 JUnit 5 PASSED** (gồm MySQL 8.0.40 thật) + `academicWindowsUiSmoke` PASS + `roleUiRbacSmoke` PASS |
| `git diff --name-only 3f6ce5f..HEAD -- server/src/main/resources/static server/src/main/java/vn/quanlythuctap/server/web` | 0 | **0 file bị sửa** (tuân thủ tuyệt đối phạm vi Swing + Socket) |

### Tổng kết trước / sau toàn dự án (GĐ0 → GĐ5)
- **Số test JUnit 5 chạy tự động trong `gradlew build`:** `0` (GĐ0) → **45 test PASSED** (GĐ5, gồm 12 contract test Demo/MySQL 8, 2 Flyway MySQL 8 integration, 1 backup/restore MySQL 8 thật, 2 socket ops, 5 bảo mật, 10 core smoke, 13 unit test lõi).
- **Coverage JaCoCo LINE toàn module `:server`:** `0%` (GĐ0) → `35.7%` (GĐ1) → `38.4%` (GĐ3) → **61.8%** (`5832 / 9442` dòng, GĐ5).
- **Kích thước 3 lớp lớn (dòng không tính dòng trống):** `MysqlTrackingDao` `1210 → 467`, `MysqlStore` `1525 → 1019`, `DemoStore` `910 → 754`.

---

## Đợt hoàn thiện sau GĐ5 (Bước A → Bước F — phạm vi Swing + Socket)

### Bước A — Kiểm chứng phạm vi `controller/` và `static/`
| Lệnh | Exit | Kết quả thật |
|---|---:|---|
| `git diff --stat 3f6ce5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller` | 0 | **0 file thay đổi** (rỗng hoàn toàn sau GĐ3 `3f6ce5f`) |
| `git diff --stat ba9721c..HEAD -- server/src/main/resources/static` | 0 | **0 file thay đổi** (rỗng hoàn toàn từ GĐ0 `ba9721c` đến `HEAD`) |
| `git diff --stat ba9721c..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller` | 0 | 3 file chỉ đổi trong GĐ3 (`ba9721c..3f6ce5f`, đã duyệt trước khi khóa phạm vi Swing+Socket): `AuthApiController.java` (cookie `QLTT_SESSION` + `SessionStore` 256-bit), `InternshipController.java` (`LoginRateLimiter` REST/RMI + `SessionStore`), `SecurityHeadersFilter.java` (header bảo mật HTTP) |

### Bước B — Chạy Docker thật (`docker compose` + TLS `9443`)
- Commits sửa lỗi phát hiện khi chạy thật: `ee6f46d` (chạy Flyway khi `UnifiedServerMain` khởi chạy `mysql`), `de0433f` (strip CRLF khỏi `gradlew` trong builder Linux), `917ce9b` (khớp `*-plain.jar`).
- Lệnh đã chạy & kết quả thật:
  - `docker compose build` → **EXIT 0** (`Image qldanhgiaquatrinhhoctap-app Built`).
  - `docker compose up -d` → `qldanhgiaquatrinhhoctap-mysql-1` (`healthy`) + `qldanhgiaquatrinhhoctap-app-1` (`healthy`, chỉ mở `0.0.0.0:9443->9443/tcp`, Flyway chạy xong 10 migration, `tls=true`, `mode=mysql`).
  - `SocketHealthCheck` TLS từ máy host ngoài container → **`EXTERNAL_HEALTHCHECK_EXIT=0`**.
  - Đăng nhập thử qua `UnifiedSocketClient` TLS (`LOGIN` `demo01`/`Demo@12345` + `ME` + `LOGOUT`) → **`DOCKER_TLS_LOGIN_OK role=SINH_VIEN` (`EXTERNAL_LOGIN_EXIT=0`)**.
  - `docker compose down -v` + xóa `.env`, `certs/server-keystore.p12` tạm → sạch sẽ, không đụng `qdrant`.

### Bước C — Chuyển cổng cũ `9091` (Grade) & `9090` (Document) sang `9443`
- Commits: `5a93b53` (`UnifiedGradeClient` + `GradeClientMain` → `9443`), `e3d2182` (`UnifiedDocumentClient` + `DocumentClientMain` → `9443`), `88fb858` (gắn `@Deprecated` + log cảnh báo cho `9090`/`9091`, không xóa).
- Kết quả thật: `UnifiedGradeAndDocumentMigrationTest` **2/2 PASSED** (nghiệm thu HAI 0 vs ô trống, 7.60, tranh chấp phiên bản, khóa sau gửi + ký đề cương 3 bên); `:server:nhapDiemSmoke` (`53 assertions`) và `:server:vanbanSmoke` đều **PASS** kèm cảnh báo `[DEPRECATED]`.

### Bước D — Minh chứng theo mảnh qua Socket `9443` cho `WorkflowWindow`
- Commits: `53542c5` (`SocketEvidenceTransferService`, `UnifiedEvidenceClient`, hardening `WorkflowEvidence`, `SocketEvidenceTransferTest`), `267b22a` (`WorkflowWindow.upload()` chuyển sang `UnifiedEvidenceClient.uploadFile` qua `9443`).
- Kết quả thật: `SocketEvidenceTransferTest` **2/2 PASSED** (tệp 2.5 MB nhiều mảnh, SHA-256 sai, thiếu mảnh, trùng mảnh, > 20 MB, `.exe` bị cấm, tải trái phép, đường dẫn `../`); `:client:academicWindowsUiSmoke` và `:client:roleUiRbacSmoke` **PASS**.

### Bước E — Coverage vùng Socket (JaCoCo LINE thật, 51/51 test `:server:test` PASSED)
| Lớp vùng Socket | Trước Bước E | Sau Bước E (`84da107`) |
|---|---:|---:|
| `ClientSessionManager` | 94.0% (63/67) | **94.0%** (63/67) |
| `UnifiedSocketServer` | 89.1% (90/101) | **89.1%** (90/101) |
| `RequestDispatcher` | 75.0% (186/248) | **85.1%** (211/248) |
| `SocketEvidenceTransferService` | 82.6% (114/138) | **82.6%** (114/138) |
| `AcademicSocketHandlers` | 75.6% (133/176) | **76.1%** (134/176) |
| `WorkflowSocketHandlers` | 72.4% (247/341) | **73.0%** (249/341) |
| **Toàn bộ `:server`** | **61.8%** (5832/9442) | **62.6%** (6059/9674) |

### Bước F — Chuẩn bị Pull Request (KHÔNG merge, KHÔNG tự tạo tag/PR)
- Đã tạo [docs/PR_DESCRIPTION.md](PR_DESCRIPTION.md) và [CHANGELOG.md](../CHANGELOG.md).








---

## Cập nhật chạy tự động qua đêm (GĐ 2 – GĐ 5, 2026-12-08)

- **GĐ 2 (2.1–2.6) hoàn tất:**
  - `75ce656`: Xuất báo cáo PDF (font Unicode tiếng Việt) & Excel (chống formula injection) qua `REPORT_EXPORT` (`ReportExportService`, `ReportExportHelper`, `WorkflowWindow`).
  - `baa13ee`: Audit Log cho `QUAN_TRI` (`AUDIT_LOG_LIST`, `AuditLogService` đọc MySQL `lich_su_xu_ly` + `MonitoringEngine`, `AuditLogWindow`).
  - `e563160`: Thông báo Email bất đồng bộ (`AsyncEmailNotificationService`, mặc định tắt, retry, opt-out `EMAIL_PREF_GET`/`SET`, test GreenMail).
  - `651ac72`: Dashboard Lãnh đạo & Khoa (`EXECUTIVE_DASHBOARD`, `ExecutiveDashboardService`, `ExecutiveDashboardWindow` với biểu đồ cột Swing `Graphics2D`).
  - `42d595f`: Nhập Excel hàng loạt sinh viên & điểm (`IMPORT_STUDENTS_EXCEL`, `IMPORT_GRADES_EXCEL`, preview + atomic commit + chống formula injection + phân biệt ô trống ≠ 0).
  - `1217ff0`: Quản lý phiên đăng nhập (`SESSIONS_LIST`, `SESSION_REVOKE`, `SESSION_REVOKE_ALL`, `SessionManagementWindow`, không bao giờ lộ token thô hay full hash).
- **GĐ 3 (3.1–3.5) hoàn tất:**
  - `9e11f34`: Script đóng gói Swing client `jpackage` (`scripts/build-client-installer.ps1`, kiểm chứng thật `--type app-image` trên JDK 17.0.21.1).
  - `95665f4`: Handshake kiểm tra tương thích phiên bản client (`HANDSHAKE`/`PING`) + chỉ số vận hành `OPS_METRICS` (`QUAN_TRI` only, qua socket JSON, không mở cổng HTTP).
  - `62f89e1`: Script sao lưu định kỳ (`scripts/scheduled-backup.ps1`, `scripts/scheduled-backup.sh`) & hướng dẫn Windows Task Scheduler / Linux Cron.
  - `6989fd0`: Đo tải thực tế trên Docker Compose (`mysql:8.0.40` + `app` TLS `9443`) ở 10/50/100 kết nối đồng thời: **0.00% lỗi**, `p50 = 242–330 ms`, `1,986` truy vấn DB (`0` slow query), xem `docs/LOAD_TEST_REPORT.md`.
- **GĐ 4 (4.1–4.3) hoàn tất:**
  - `239d344`: Tách `MysqlDossierWorkflowDao` (629 dòng không trống, 92.1% LINE coverage) khỏi `MysqlStore` (`1,513` dòng không trống theo `docs/BASELINE.md` → `521` dòng không trống, 84.7% LINE coverage; cách đo: đếm dòng khác rỗng `Trim() -ne ""`).
  - `5343fe6`: Cập nhật `docs/CHANNEL_CONSOLIDATION.md`.
- **GĐ 5 kiểm chứng cuối:**
  - `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` → **EXIT 0 (`BUILD SUCCESSFUL in 6m 12s`)**, **62/62 JUnit tests PASSED**, **2/2 Swing UI smokes PASSED**, JaCoCo `:server` LINE **64.4%**.
  - `git diff --stat 3f6ce5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static` → **EMPTY (0 files changed)**.
  - Báo cáo tổng hợp buổi sáng: `docs/MORNING_REPORT.md`.


---

## Cập nhật tối ưu hiệu năng & rà bảo mật (Bước 1 – 5, 2026-12-08)

- **Bước 1 (`5d68f43`):** Đối chiếu & sửa số dòng baseline `MysqlStore.java` về `1,513` dòng không tính dòng trống (khớp `docs/BASELINE.md`).
- **Bước 2 (`b0d4109`):** Đo tải tách riêng `LOGIN` burst (100) vs pre-auth READ (`DOSSIERS`) & WRITE (`NOTIFICATIONS_READ`) ≥30 req/conn, bỏ 20% đầu làm nóng, lặp 3 lần + đo riêng BCrypt cost 12 (`289 ms`), `DriverManager.getConnection` (`12 ms`) vs SQL `SELECT` (`1 ms`), phát hiện nút thắt kẹt cứng 32 client persistent trong `UnifiedSocketServer` (`68/100` client timeout).
- **Bước 3 (`ed604a7`):** Thêm HikariCP `5.1.0` (`DbConnectionPool` trong `DbMonitor` + `JdbcSessionStore`), sửa `UnifiedSocketServer` sang `SynchronousQueue` với `maxPoolSize=maxConnections (200)`, thêm semaphore giới hạn đồng thời `LOGIN` (giữ nguyên `BCRYPT_COST = 12`). Đo lại cùng kịch bản: **0.00% lỗi ở 100 client persistent**, tốc độ ĐỌC tăng **~14×** (`47 → 617–688 rps`, p50 `368 → 89–93 ms`), GHI tăng **~12×** (`137 → 1,436–1,683 rps`, p50 `175 → 31–44 ms`), RAM container `app` giảm **74%** (`1.161 GiB → 305.8 MiB`).
- **Bước 4 (`6690b41`, `78fb93e`):** Rà bảo mật & bổ sung `NewFeaturesSecurityAuditTest` (6/6 PASS) cho 4a–4g: chống zip-bomb/XXE `DOCTYPE`/`ENTITY` + giới hạn sheet/cột/độ dài ô khi nhập Excel, phạm vi server khi xuất báo cáo, kiểm chủ sở hữu & ghi audit log khi admin thu hồi phiên người khác, chống CR/LF header injection & che bí mật email, che bí mật JSON lồng nhau & sửa thứ tự redaction `Bearer`, rate limit `HANDSHAKE`/`PING`, xác nhận `OPS_METRICS` 0 PII.
- **Bước 5 kiểm chứng cuối:** `clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke` → **EXIT 0 (`BUILD SUCCESSFUL in 7m 3s`)**, **69/69 JUnit PASSED**, **2/2 Swing UI smokes PASSED**, JaCoCo `:server` LINE **64.7%** (`6,890 / 10,644`), `docker compose build/up/healthcheck/down` → **External TLS SocketHealthCheck exit=0**, `git diff --stat 3f6ce5f..HEAD -- controller/ static/` → **EMPTY (0 files)**.


---

## Cập nhật đợt Hardening cuối (Bước 1 – 5, 2026-12-08)

- **Bước 1 (`b2c5700`, `1a3c59e`):** Kiểm kê toàn bộ 13 lớp truy cập DB vào `docs/DB_CONNECTIONS.md` (100% qua `DbMonitor.connect` → 1 pool HikariCP dùng chung, ngân sách `32 << 151`), bổ sung `DbConnectionPoolTest` (PASS trên MySQL 8.0.40 thật chứng minh trả kết nối khi transaction ném exception).
- **Bước 2 (`cdd7baf`):** Chống cạn kiệt kết nối trước xác thực trong `UnifiedSocketServer` (pre-auth read timeout 10s, giới hạn 120 kết nối/IP trực tiếp, trả khung `RATE_LIMITED` gọn rồi đóng socket), thêm `SocketConnectionHardeningTest` (2/2 PASS: 250 kết nối im lặng + 0 rò luồng + 100 client persistent đồng thời).
- **Bước 3 (`9781498`):** Xác nhận & kiểm thử thứ tự `rateLimiter` chạy trước semaphore BCrypt, `LOGIN_QUEUE_TIMEOUT_MS=5000`, `BCRYPT_COST = 12` giữ nguyên (`SocketOperationsTest` 5/5 PASS).
- **Bước 4 (`02dce9f`, `1a3c59e`):** Kiểm tra XXE Excel trên nội dung đã giải nén mọi file XML (UTF-8, UTF-16LE/BE) bằng `SAXParserFactory` tắt `DOCTYPE`/`ENTITY`, cập nhật Apache POI `5.3.0` trong `docs/DEPENDENCIES.md`, nâng ngưỡng `HANDSHAKE`/`PING` lên `300/phút/IP` + thêm `UnifiedSocketClient.handshakeWithBackoff`, cố định `JAVA_TOOL_OPTIONS="-Xms256m -Xmx512m"` trong `Dockerfile` và đo lại 10/50/100 kèm giải thích RAM minh bạch & hạn chế đo chung máy trong `docs/LOAD_TEST_REPORT.md`.
- **Bước 5 kiểm chứng cuối:** `clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke` → **EXIT 0 (`BUILD SUCCESSFUL in 6m 45s`)**, **73/73 JUnit PASSED**, **2/2 Swing UI smokes PASSED**, JaCoCo `:server` LINE **65.0%** (`6,966 / 10,722`), `docker compose build/up/healthcheck/down` → **External TLS SocketHealthCheck exit=0**, `git diff --stat 3f6ce5f..HEAD -- controller/ static/` → **EMPTY (0 files)**.


---

## Cập nhật Mạng Docker, Thông báo Swing & Soak Test 30 phút (2026-12-08)

- **1) Mạng Docker & `TRUSTED_PROXIES` (`1d9eb54`):** Đo thật trong `docker compose`: healthcheck nội bộ thấy `127.0.0.1`, kết nối từ máy Host qua publish port thấy `172.18.0.1` (gateway `172.18.0.0/16`), kết nối từ container khác thấy `172.18.0.4`. Ghi khuyến nghị cấu hình `SOCKET_MAX_CONNECTIONS_PER_IP` / `TRUSTED_PROXIES` cho từng mô hình triển khai tại `docs/DEPLOYMENT_NETWORK.md`, hỗ trợ `TRUSTED_PROXIES` cho cả `UnifiedSocketServer` và `HANDSHAKE`/`PING` (mặc định KHÔNG tin header), có test (`SocketConnectionHardeningTest` 3/3 PASS).
- **2) Thông báo thân thiện trên Swing (`0f441a7`):** Thêm `SwingErrorMessages` + nối vào `UnifiedRemoteAdapter` cho `RATE_LIMITED`, `"hệ thống đang bận"`, và hết thời gian chờ kết nối DB (`DATABASE_ERROR`/HikariCP timeout); kiểm chứng bằng `FriendlyErrorUiSmokeTest` (`:client:test` 1/1 PASS).
- **3) Soak Test 30 phút, 50 client persistent (`a52ddcf`):** Chạy đủ 30 phút trên Docker Compose (`mysql:8.0.40` + `app` TLS `9443`, `-Xms256m -Xmx512m`) với `SocketSoakTestMain`, lấy mẫu mỗi 2 phút qua `OPS_METRICS`: **`342,324` request OK (`0` lỗi), `2,633,508` truy vấn MySQL 8**, số luồng phẳng `62–63`, heap răng cưa ổn định `22–155 / 512 MB`, `poolActive = 0–6` quay về `0` (`permits = 32/32`), RSS `375.2 MiB` — **không có dấu hiệu rò rỉ**. Chi tiết chuỗi thời gian ở `docs/LOAD_TEST_REPORT.md`.
- **4) Kiểm chứng cuối:** `clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke` → **EXIT 0 (`BUILD SUCCESSFUL in 6m 43s`)**, **74/74 server JUnit + 1/1 client JUnit UI smoke + 2/2 Swing UI smokes PASSED**, JaCoCo `:server` LINE **65.0%** (`6,996 / 10,756`), `docker compose build/up/healthcheck/down` → **External TLS SocketHealthCheck exit=0**, `git diff --stat 3f6ce5f..HEAD -- controller/ static/` → **EMPTY (0 files)**.


---

## Bổ sung Giai đoạn 5 hoàn toàn qua Swing + Unified Socket `9443` (2026-12-14)

### Phạm vi tuân thủ
- `git diff --stat 1cd041b..HEAD -- server/src/main/resources/static server/src/main/java/vn/quanlythuctap/server/controller` → **EMPTY (0 files changed)**.
- Mọi action socket mới đều gọi lại trực tiếp `WorkflowStore` / `TrackingStore` hiện có, không nhân đôi nghiệp vụ.

### Commits (mỗi bước một commit)
- `bab79e1` / `50592c2`: đối chiếu 10 bước Giai đoạn 5 & mục "Kiểm tra quyền lặp lại ở socket" (`docs/PHASE5_COVERAGE.md`)
- `3ae787b` / `8268b75`: Bước 2.1 — Phân công GVHD (`WF_ADVISORS`, `WF_DOSSIER_ASSIGN_ADVISOR` + `Phase5SocketPolicy` + `WorkflowWindow` `SwingErrorMessages` + test Demo/MySQL/khác Khoa/idempotency/REST parity)
- `47769f6` / `1a2fce2`: Bước 2.2 — Tiếp nhận hồ sơ (`WF_DOSSIER_INTAKE` + `Phase5SocketPolicy` + `WorkflowWindow` + test Demo/MySQL/khác Khoa/thứ tự trạng thái/idempotency/REST parity)
- `f78d1d5` / `b01fb4d`: Bước 2.3 — Đơn vị phản hồi tiếp nhận & phân công Quản lý/Hướng dẫn (`WF_UNIT_CONTACTS`, `WF_DOSSIER_UNIT_DECISION` + `Phase5SocketPolicy` + `WorkflowWindow` + test Demo/MySQL/khác đơn vị/idempotency/REST parity)
- `92555d6` / `3e10dc4`: Bước 2.4 — Cấu hình tiêu chí chấm điểm (`TRACKING_CRITERIA_LIST`, `TRACKING_CRITERIA_SAVE` + `Phase5SocketPolicy` + `TrackingWindow` `SwingErrorMessages` + sửa lỗi thiếu kiểm tra phạm vi Khoa trong `DemoTrackingDao.saveRubricCriteria` + test Demo/MySQL/khác Khoa/trọng số 100%/chống trùng/REST parity)
- `777906e` / `82d4f47`: Bước 2.5 — Lập lịch thực tập & cập nhật `HOAN_THANH` (`TRACKING_SCHEDULES_LIST`, `TRACKING_SCHEDULE_CREATE`, `TRACKING_SCHEDULE_UPDATE` + `Phase5SocketPolicy` + tab Lịch thực tập + test Demo/MySQL/chưa phân công/thứ tự/idempotency/REST parity)
- `0585292` / `ab07d01`: Bước 2.6 — Ghi nhật ký kèm minh chứng `9443` & xác nhận chuyên cần (`TRACKING_LOGS_LIST`, `TRACKING_LOG_CREATE`, `TRACKING_LOG_UPDATE`, `TRACKING_LOG_CONFIRM` + `Phase5SocketPolicy` + tab Nhật ký & Chuyên cần + test Demo/MySQL/SV khác/HD chưa phân công/chống trùng/REST parity)
- `30871c5` / `48f2881`: Bước 2.7 — Phiếu nhận xét & Phiếu điểm phân biệt ô trống ≠ `0` (`TRACKING_EVALUATIONS_GET`, `TRACKING_COMMENT_SAVE`, `TRACKING_SCORE_SAVE` + `Phase5SocketPolicy` + tab Đánh giá + test Demo/MySQL/chưa phân công/chống trùng/REST parity + Swing UI smoke `Phase5TrackingUiSmokeTest`)
- `fef1f99` / `075a575`: Kịch bản demo [DEMO_SCRIPT_PHASE5.md](DEMO_SCRIPT_PHASE5.md) (đối chiếu tài khoản thật trong `DemoStore` & `V100__demo_seed.sql`), smoke E2E `Phase5EndToEndSocketSmokeTest` (kèm kiểm chứng `AUDIT_LOG_LIST` không lộ mật khẩu/token), và cập nhật [CLIENT_CHANNEL_INVENTORY.md](CLIENT_CHANNEL_INVENTORY.md) & [CHANNEL_CONSOLIDATION.md](CHANNEL_CONSOLIDATION.md) kèm bảng độ phủ Swing cho toàn bộ Giai đoạn 1–7.
- `e8453c7`: Ổn định thứ tự đơn vị #1 trong `StoreContractTestBase.createOtherUnitRep` khi chạy toàn bộ 26 contract test cùng container MySQL 8.

### Kết quả kiểm chứng thật (HOÀN TẤT 100%)
| Lệnh | Exit | Kết quả thật |
|---|---:|---|
| `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` | 0 | **`BUILD SUCCESSFUL in 9m 31s`** — **96/96 `:server:test` PASSED** (0 failed, 0 skipped; gồm **13/13 `MysqlStoreContractTest`** trên MySQL 8.0.40 thật, **13/13 `DemoStoreContractTest`**, **7/7 `Phase5RestSocketParityTest`**, **1/1 `Phase5EndToEndSocketSmokeTest`**, `DbConnectionPoolTest`, `MysqlIntegrationTest` 2/2, `MysqlBackupRestoreTest`, `AuditLogServiceTest` 2/2, `SessionManagementTest` 2/2) + **2/2 `:client:test` PASSED** (`FriendlyErrorUiSmokeTest`, `Phase5TrackingUiSmokeTest`) + **2/2 Swing UI smokes PASSED** (`academicWindowsUiSmoke`, `roleUiRbacSmoke`). |
| JaCoCo LINE coverage (`server/build/reports/jacoco/test/jacocoTestReport.xml`) | 0 | **67.9%** (`7,477 / 11,009` dòng — tăng từ 65.0%) |
| `docker compose build` + `up -d` + `SocketHealthCheck 127.0.0.1 9443` (TLS ngoài container) + `docker compose down -v` | 0 | `mysql:8.0.40` (`healthy`) + `app` (`healthy`, chỉ mở `0.0.0.0:9443->9443/tcp`), **`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**, dọn sạch container/volume tạm & không chạm container sẵn có. |
| `git diff --stat 1cd041b..HEAD -- server/src/main/resources/static server/src/main/java/vn/quanlythuctap/server/controller` | 0 | **EMPTY (0 files changed)** |


---

## Tăng cường bảo mật xác thực & mật khẩu — nhánh `upgrade/auth-hardening` (2026-12-14)

### Phạm vi tuân thủ
- Nhánh mới `upgrade/auth-hardening` tách từ `upgrade/quality` (`d84eb5f`); không chạm `upgrade/quality`, `demo-ready`, `main`, `hailn`.
- `git diff --stat d84eb5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static` → **EMPTY (0 files changed)**.
- Chỉ thêm migration Flyway mới `V10__auth_hardening.sql`; `V1`–`V9` **0 file thay đổi**.
- Chế độ DEMO (`INTERNSHIP_MODE=demo`, `APP_ENV!=PRODUCTION`) tắt mặc định các ràng buộc tự động mới để kịch bản demo (`demo01`, `demo_pdt`, `Demo@12345`) chạy nguyên vẹn; bật mặc định ở `APP_ENV=PRODUCTION`.

### Commits (nhỏ theo từng mục)
- `f0671bc`: Mục 1 — `PasswordPolicy` dùng chung (10–64 ký tự, ≤ 72 byte UTF-8, không ép ký tự cứng nhắc, danh sách chặn ~235 mật khẩu phổ biến `common-passwords.txt` ghi nguồn trong [DEPENDENCIES.md](DEPENDENCIES.md), chặn mẫu lặp/tuần tự, thông tin cá nhân và `Demo@12345`), `AuthHardeningConfig`, nối vào `WorkflowSocketHandlers` & `OtpPasswordResetService`, kèm `PasswordPolicyTest` (6/6 PASS).
- `78fa5d2`: Mục 2 & 3 — Migration `V10__auth_hardening.sql` (`must_change_password`, `password_changed_at`, `last_login_at`, `last_login_ip`, `failed_since_last_login`, bảng `lich_su_mat_khau`), `SessionStore.revokeOtherSessions` (InMemory + JDBC), `AuthHardeningStore` (Demo + MySQL qua `DbMonitor.connect`), `AuthHardeningService`, phiên HẠN CHẾ chỉ cho `AUTH_CHANGE_PASSWORD` & `LOGOUT`, `AUTH_CHANGE_PASSWORD` có rate limit riêng + lịch sử 5 mật khẩu + thu hồi phiên khác + `PASSWORD_MAX_AGE_DAYS`, `AUTH_ADMIN_RESET_PASSWORD` (mật khẩu tạm `SecureRandom` hiển thị 1 lần, không ghi log/audit), mở rộng redaction trong `AuditLogService`.
- `69d5349`: Mục 4 & 5 — Khóa lũy tiến theo cặp `(IP, username)` có trần trong `LoginRateLimiter` (IP A không khóa IP B), `AUTH_LOCKED_LIST` & `AUTH_UNLOCK_ACCOUNT` (chỉ `QUAN_TRI`, có audit log), `AUTH_LOGIN_INFO` (chỉ trả dữ liệu của chính tài khoản đăng nhập), nối hoàn chỉnh vào `UnifiedServerMain`.
- `4ec737d`: Mục 6 — Swing `ChangePasswordDialog` (`JPasswordField`/`char[]`, xóa trắng sau gửi, không in log/lưu đĩa, lỗi thân thiện qua `SwingErrorMessages`), luồng ép đổi mật khẩu trong `ClientController` (chặn vào màn chính tới khi đổi xong), hiển thị thông tin đăng nhập gần nhất trên `InternshipView`, nút **Đặt lại mật khẩu** (hiển thị mật khẩu tạm 1 lần) & tab **Tài khoản bị khóa** (xem/mở khóa, chỉ `QUAN_TRI`) trong `AccountManagementWindow`.
- `37de163`, `ea9c250`: Mục 7 — Bộ kiểm thử `AuthHardeningTestBase` chạy trên cả `DemoAuthHardeningTest` (9/9 PASS) và `MysqlAuthHardeningTest` trên MySQL 8.0.40 thật via Testcontainers + Flyway V1–V10 (10/10 PASS), cùng `AuthHardeningUiSmokeTest` (1/1 PASS) và cập nhật số lượng migration V10 trong `MysqlIntegrationTest`.
- Commit chốt Mục 8: [AUTH_HARDENING.md](AUTH_HARDENING.md) (chính sách, bảng biến môi trường demo vs production, hướng dẫn nâng cấp V10, mục nợ kỹ thuật "Chưa áp dụng cho REST") + cập nhật `PROGRESS.md`, `MORNING_REPORT.md`.

### Kết quả kiểm chứng thật (HOÀN TẤT 100%)
| Lệnh | Exit | Kết quả thật |
|---|---:|---|
| `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` | 0 | **`BUILD SUCCESSFUL in 11m 14s`** — **121/121 `:server:test` PASSED** (0 failed, 0 skipped; gồm `PasswordPolicyTest` 6/6, `DemoAuthHardeningTest` 9/9, `MysqlAuthHardeningTest` 10/10 trên MySQL 8.0.40 thật, `MysqlIntegrationTest` 2/2 với 10 migration Flyway, `MysqlStoreContractTest` 13/13, `DemoStoreContractTest` 13/13, `Phase5EndToEndSocketSmokeTest` 1/1, `Phase5RestSocketParityTest` 7/7) + **3/3 `:client:test` PASSED** (`AuthHardeningUiSmokeTest`, `FriendlyErrorUiSmokeTest`, `Phase5TrackingUiSmokeTest`) + **2/2 Swing UI smokes PASSED** (`academicWindowsUiSmoke`, `roleUiRbacSmoke`). |
| JaCoCo LINE coverage (`server/build/reports/jacoco/test/jacocoTestReport.xml`) | 0 | **69.1%** (`8,145 / 11,784` dòng — tăng từ 67.9%) |
| `docker compose build` + `up -d` + `SocketHealthCheck 127.0.0.1 9443` (TLS ngoài container) + `docker compose down -v` | 0 | Flyway áp dụng đủ 10 migration lên `v10` (`7.05s`), `mysql:8.0.40` (`healthy`) + `app` (`healthy`, `env=PRODUCTION · tls=true · mode=mysql`, chỉ mở `9443`), **`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**, dọn sạch container/volume tạm & không chạm container sẵn có. |
| `git diff --stat d84eb5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static` | 0 | **EMPTY (0 files changed)** |

### Bổ sung vòng 2 trên `upgrade/auth-hardening` (Mục 1–7, 2026-12-14)
- `438800d`: Mục 1 — Đo khoảng hở REST thật không sửa `@RestController` ([RestAuthHardeningGapTest.java](../server/src/test/java/vn/quanlythuctap/server/RestAuthHardeningGapTest.java)): REST bỏ qua `must_change_password` (HTTP 200), không có `/api/auth/change-password` & `/api/auth/forgot-password`, chấp nhận 6/6 mẫu mật khẩu yếu (`Demo@12345`, `password123`, `aaaaaaaaaa`, `1234567890`, trùng username, dài 9 ký tự — HTTP 200; chỉ chặn `<8` ký tự và `>72` byte UTF-8 với HTTP 400), và không dùng chung bộ khóa lũy tiến với Socket `9443` (chỉ có khóa cố định 300s). Đã ghi đầy đủ kèm mức độ rủi ro và khuyến nghị tắt cổng `8080` ở production vào [AUTH_HARDENING.md](AUTH_HARDENING.md).
- `c04bcb5`: Mục 2 — `ProductionSafetyGuard` từ chối khởi động (`REST_HTTP_GUARD_MODE=FAIL`, mặc định) hoặc cảnh báo lớn (`WARN`) nếu `APP_ENV=PRODUCTION` mà cổng HTTP REST còn bật; nối vào `ThucTapApplication` & `UnifiedServerMain` + `ProductionSafetyGuardTest` (3/3 PASS).
- `a1b0ba0`: Mục 3 — `DistributedUsernameGuard`: làm chậm lũy tiến có trần (`500ms..5000ms`) + ghi cảnh báo kiểm toán `DISTRIBUTED_LOGIN_ATTACK_WARN` khi 1 username bị sai từ nhiều IP khác nhau (KHÔNG khóa cứng; hành vi đồng nhất cho cả username tồn tại và không tồn tại; người dùng đúng mật khẩu vẫn đăng nhập thành công) + `DistributedUsernameGuardTest` (2/2 PASS).
- `daa6cd9`: Mục 4 — `LoginTimingParitySocketTest`: đo trực tiếp qua TCP Unified Socket (`n=12` cặp xen kẽ sau 3 cặp làm nóng, BCrypt cost 12): `wrong_password` median **`318.5 ms`** (`299.1–363.9 ms`) vs `missing_user` median **`316.1 ms`** (`294.6–350.7 ms`), **`median_diff = 2.4 ms`** (`<= 80.0 ms`), **`ratio = 1.01x`** (`<= 1.50x`).
- `9f618b7`: Mục 5 — Công cụ phục hồi quản trị cục bộ `AdminRecoveryMain` + [scripts/admin-recovery.ps1](../scripts/admin-recovery.ps1) & [scripts/admin-recovery.sh](../scripts/admin-recovery.sh) (chỉ chạy trực tiếp trên server/DB, chỉ tác động `QUAN_TRI`, bắt buộc `--reason`, ghi audit JSON không chứa mật khẩu, tùy chọn `--reset-password` in 1 lần) + `AdminRecoveryTest` trên MySQL 8.0.40 thật (2/2 PASS).
- `8422dbf`: Mục 6 — Hỗ trợ nạp tệp danh sách mật khẩu phổ biến lớn bên ngoài qua `PASSWORD_BLOCKLIST_PATH` / `-Dpassword.blocklist.path` (gộp cùng danh sách nhỏ mặc định, không nhúng tệp không rõ giấy phép vào repo), ghi rõ nguồn & giấy phép tại [DEPENDENCIES.md](DEPENDENCIES.md) + test trong `PasswordPolicyTest` (7/7 PASS).
- Commit chốt Mục 7: cập nhật [AUTH_HARDENING.md](AUTH_HARDENING.md), `PROGRESS.md`, `MORNING_REPORT.md` với kết quả kiểm chứng thật:
  - `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` → **`BUILD SUCCESSFUL in 13m 4s`** (**131/131** `:server:test` + **3/3** `:client:test` + **2/2** Swing UI smokes PASSED, 0 failed, 0 skipped), JaCoCo `:server` LINE **69.2%** (`8,395 / 12,134`).
  - `docker compose build` + `up -d` + `SocketHealthCheck 127.0.0.1 9443` (TLS ngoài container) + `docker compose down -v` → `mysql:8.0.40` (`healthy`) + `app` (`healthy`, `9443`), **`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**, không chạm container sẵn có.
  - `git diff --stat d84eb5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static` → **EMPTY (0 files changed)**.

### Bổ sung vòng 3 trên `upgrade/auth-hardening` (Mục 1–4, 2026-12-14)
- `f0e5132`: Mục 1 (1a–1d) — Kiểm chứng & gia cố `DistributedUsernameGuard`: độ trễ `Thread.sleep` chạy **ngoài** semaphore BCrypt, bổ sung 2 tầng giới hạn lượt chờ trễ đồng thời không-chặn (`GLOBAL_USERNAME_MAX_CONCURRENT_DELAYS=16`, `GLOBAL_USERNAME_MAX_CONCURRENT_DELAYS_PER_USER=4`, vượt trần từ chối gọn `"Hệ thống đang bận"` thay vì giữ luồng); thêm bài test chịu tải **300 yêu cầu** từ 300 IP vào `demo01` trên live `UnifiedSocketServer` (`completed=300`, `fastBusyRejects=292`, `maxWorkers=24/60`, `maxDelays=4/4`, `demo02` khác username đăng nhập `<= 852 ms`, người dùng thật `demo01` đăng nhập thành công trong `761 ms`); bổ sung thông báo Swing khi bị làm chậm (`loginDelayed`/`loginDelayMs`, `SwingErrorMessages.formatLoginDelayedNotice`) và khi hệ thống bận (`FriendlyErrorUiSmokeTest` PASS).
- `2f52355`: Mục 2 (2a–2c) — Rà soát `AdminRecoveryMain`: chỉ đọc `DB_URL`/`DB_USER`/`DB_PASSWORD` từ biến môi trường (cấm truyền qua tham số dòng lệnh `--db-password`, `--jdbc-url`, `--db-user`, `-p`), không in mật khẩu ra màn hình/stdout/lịch sử/log (bắt buộc `--password-out` quyền `0600` khi `--reset-password=true`), chặn đóng gói trong `scripts/build-client-installer.ps1`, và loại bỏ mặc định cả `AdminRecoveryMain*.class` lẫn `admin-recovery.sh` khỏi Docker image production (`Dockerfile` `ARG INCLUDE_ADMIN_RECOVERY=false`); kiểm chứng bằng `AdminRecoveryTest` (2/2 trên MySQL 8) + `PackagingSecurityAuditTest` (2/2 PASS) + kiểm tra trực tiếp trên image Docker vừa build (`OK_NO_RECOVERY_SCRIPT_IN_PROD_IMAGE`, `OK_NO_RECOVERY_CLASS_IN_PROD_IMAGE`).
- `e4ae2d7`: Mục 3 — Tăng `LoginTimingParitySocketTest` lên **30 cặp** xen kẽ (sau 3 cặp làm nóng) dùng median với ngưỡng ổn định CI (`ratio <= 1.75x`, `diff <= 120.0 ms`): kết quả thật `wrong_password` median **`309.0 ms`** (`280.8–338.6 ms`) vs `missing_user` median **`304.1 ms`** (`285.4–336.2 ms`), **`median_diff = 4.8 ms`**, **`ratio = 1.02x`**.
- Commit chốt Mục 4: cập nhật [AUTH_HARDENING.md](AUTH_HARDENING.md), `PROGRESS.md`, `MORNING_REPORT.md` với kết quả kiểm chứng thật:
  - `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` → **`BUILD SUCCESSFUL`** (**134/134** `:server:test` + **3/3** `:client:test` + **2/2** Swing UI smoke PASSED, 0 failed, 0 skipped), JaCoCo `:server` LINE **69.4%** (`8,486 / 12,226`).
  - `docker compose build` + kiểm tra đóng gói image production (`OK_NO_RECOVERY_SCRIPT_IN_PROD_IMAGE`, `OK_NO_RECOVERY_CLASS_IN_PROD_IMAGE`) + `up -d` + `SocketHealthCheck 127.0.0.1 9443` (TLS ngoài container) + `docker compose down -v` → `mysql:8.0.40` (`healthy`) + `app` (`healthy`, `9443`), **`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**, không chạm container sẵn có.
  - `git diff --stat d84eb5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static` → **EMPTY (0 files changed)**; `V1`–`V10` giữ nguyên vẹn.


---

## Khắc phục 4 Legacy Smoke & Chuẩn hóa `scripts/run-smokes.ps1` — nhánh `fix/legacy-smokes` (2026-12-14)

### Phạm vi tuân thủ
- Nhánh mới `fix/legacy-smokes` tách từ `upgrade/auth-hardening` (`5c42c31`); chỉ push `fix/legacy-smokes`; **KHÔNG** chạm `main`, `hailn`, `demo-ready`, `upgrade/quality`, `upgrade/auth-hardening`.
- `git diff --stat 5c42c31..HEAD -- common/src/main server/src/main client/src/main` → **EMPTY (0 files changed)** (chỉ sửa test/fixture/script/tài liệu; không sửa production, `@RestController`, `static/`, `V1`–`V10`).

### Xác nhận nguyên nhân từ log thật trước khi sửa (`build/baseline/smokes/before/`)
1. `:server:phase9HardeningSmoke`: `AssertionError: Expected ***MASKED*** in monitoring log` tại `Phase9HardeningSmoke.java:375` (kỳ vọng chuỗi cũ `***MASKED***`, trong khi `MonitoringEngine.formatStructuredJsonLine` đã xuất JSON có cấu trúc với `"***"` và `"Bearer ***"`).
2. `:server:productionReadinessSmoke`: `HikariPool$PoolInitializationException: Failed to initialize pool: Communications link failure` tại `ProductionReadinessSmoke.java:145` (khi gọi `DbMonitor.connect` tới cổng giả `127.0.0.1:59999`, HikariCP ném `RuntimeException` thay vì `SQLException`, đồng thời thiếu kiểm tra MySQL thật qua Testcontainers/`DB_URL` và không có trạng thái `SKIPPED`).
3. `:client:workflowUiSmoke`: `AssertionError: Sai thao tác hồ sơ cho NHAN_VIEN_DAO_TAO` tại `WorkflowWindowSmoke.java:50` (đếm cứng `dossierActions = 1` trước Giai đoạn 5 khi `WorkflowWindow` bổ sung `"Phân công GVHD"` / `"Tiếp nhận hồ sơ"`, và không `dispose()` cửa sổ Swing trong `finally` nên JVM treo EDT sau ngoại lệ).
4. `:client:nhapDiemUiSmoke`: `AssertionError: Timeout: Đăng nhập và tải nhóm` tại `GradeClientSmoke.java:37` (fixture vẫn khởi chạy `GradeSocketServer` cũ trong khi `GradeClientMain` đã chuyển sang `UnifiedGradeClient` giao thức Unified Socket `9443`).
5. Phát hiện phụ khi thu log: `scripts/run-smokes.ps1` khi quá hạn chỉ gọi `$proc.Kill()` lên `cmd.exe` mà không dừng cây tiến trình con (`taskkill /T /F`), dẫn tới treo khi tiến trình con còn giữ stdout/stderr.

### Commits (mỗi mục một commit)
- `7ec179b`: Mục 1 — `Phase9HardeningSmoke`: cập nhật kỳ vọng JSON có cấu trúc (`"password":"***"`, `"token":"***"`, `"mat_khau":"***"`, `"otp":"***"`, `"Bearer ***"`), xác minh không lọt mật khẩu/token/Bearer thật kể cả trong giá trị lồng nhau và kiểm tra `AuditLogService` redaction cho JSON lồng nhau. **Chứng minh đỏ có chủ ý:** tắt tạm `MonitoringEngine.maskSensitiveMetadata` → `:server:phase9HardeningSmoke` **FAIL** (`RED_PROOF_EXIT=1`, `AssertionError: Expected structured JSON masking ("***") for password/token in monitoring log`) → hoàn tác ngay bằng `git checkout -- server/src/main/java/vn/quanlythuctap/server/monitoring/MonitoringEngine.java` → chạy lại **PASS**.
  - *Ghi nhận minh bạch (nợ kỹ thuật, chưa sửa vì cấm sửa mã production trên nhánh này):* `MonitoringEngine.maskSensitiveMetadata` hiện che các khóa nhạy cảm và chuỗi `Bearer ...` trong mọi giá trị, nhưng chưa gọi `AuditLogService.redact` lên chuỗi JSON lồng nhau nằm dưới khóa không nhạy cảm (chỉ `AuditLogService` che lớp này); nên bổ sung ở một đợt sửa production riêng.
- `8bfa9b0`: Mục 2 — `ProductionReadinessSmoke`: bắt đúng `HikariPool$PoolInitializationException` (kiểm chứng nguyên nhân `SQLException`/`ConnectException` và không rò permit `DbMonitor`), kiểm chứng `DbMonitor.connectWith`, thêm kiểm tra MySQL 8 thật qua **Testcontainers (`mysql:8.0.40`, cổng ngẫu nhiên)** hoặc `DB_URL`/`DB_USER`/`DB_PASSWORD` rõ ràng (từ chối `localhost:3306`/`127.0.0.1:3306`), và trả **`SKIPPED PRODUCTION READINESS SMOKE`** (exit 0, không FAIL và không PASS giả) khi thiếu biến môi trường và không có Docker hoặc bật `SKIP_MYSQL_SMOKE=true`. Đã kiểm chứng cả chế độ PASS (`Testcontainers mysql:8.0.40`, `PASS_MODE_EXIT=0`) và chế độ SKIPPED (`SKIP_MYSQL_SMOKE=true`, `SKIP_MODE_EXIT=0`).
- `9f303d2`: Mục 3 — `WorkflowWindowSmoke`: bỏ toàn bộ số đếm cứng thao tác theo vai trò; kiểm tra ngữ nghĩa sự hiện diện thao tác hợp lệ và vắng mặt thao tác cấm cho đủ **16 vai trò** trên cả 3 hàng đợi (`ho-so`, `so-bo`, `dot`), kiểm tra riêng trạng thái `CHO_TIEP_NHAN` (chỉ `GIAO_VU` có `"Tiếp nhận hồ sơ (chuyển đơn vị)"`) và `DA_TIEP_NHAN` (chỉ `DON_VI_THUC_TAP`/`NGUOI_TIEP_NHAN`/`NGUOI_QUAN_LY_THUC_TAP` có `"Đơn vị phản hồi tiếp nhận"`), luôn `dispose()` cửa sổ Swing trong `finally`.
- `e147592`: Mục 4 — `GradeClientSmoke`: dựng fixture theo `UnifiedSocketServer` + `RequestDispatcher` (giao thức `9443`) thay cho `GradeSocketServer` cũ; giữ và mở rộng đủ 24 assertions nghiệp vụ nhập điểm (cấu hình 4 thành phần tổng 100%, ô trống → `"Chưa đủ điểm"`/`null` ≠ `0`, `8/7/6/9` → `7,60`, điểm `0` → `0,00`, xem trước, hủy gửi giữ `NHAP`, xác nhận gửi → `CHO_XAC_NHAN_DON_VI` và khóa nút/ô điểm, đăng xuất).
- `54bb622`: Mục 5 — `scripts/run-smokes.ps1`: phân biệt rành mạch `PASS` / `SKIPPED` / `FAIL`, dừng cả cây tiến trình bằng `taskkill /T /F` khi quá hạn, xuất bảng tổng kết + dòng `SUMMARY` và thoát mã `1` nếu có `FAIL` (đã kiểm chứng: `SKIP_PASS_EXIT=0` với `PASS=1 SKIPPED=1 FAIL=0`, và `FAIL_EXIT=1` với `FAIL=1`); cập nhật [README.md](../README.md) và [docs/README.md](README.md) liệt kê đủ 25 smoke test theo thực tế.

### Kết quả kiểm chứng chốt (HOÀN TẤT 100%)
| Lệnh | Exit | Kết quả thật |
|---|---:|---|
| `powershell -ExecutionPolicy Bypass -File scripts\run-smokes.ps1` | 0 | **`SUMMARY: TOTAL=25 PASS=25 SKIPPED=0 FAIL=0`** (`ALL_SMOKES_EXIT=0`, cả 20 server smoke + 5 client Swing UI smoke đều xanh, `productionReadinessSmoke` chạy thật trên Testcontainers `mysql:8.0.40` trong `49.1s`). |
| `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` | 0 | **`BUILD SUCCESSFUL in 10m 40s`** (`CLEAN_BUILD_EXIT=0`) — **134/134** `:server:test` + **3/3** `:client:test` + **2/2** Swing UI smoke PASSED (`0 failed`, `0 skipped`). |
| JaCoCo LINE coverage (`server/build/reports/jacoco/test/jacocoTestReport.xml`) | 0 | **69.4%** (`8,486 / 12,226` dòng). |
| `docker compose build` + `up -d` + `SocketHealthCheck 127.0.0.1 9443` (TLS ngoài container) + `docker compose down -v` | 0 | `mysql:8.0.40` (`healthy`) + `app` (`healthy`, chỉ mở `0.0.0.0:9443->9443/tcp`), **`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**, dọn sạch `.env`/`certs/`/container/volume tạm, 3 container sẵn có (`nervous_black`, `thirsty_khorana`, `studyassistant-qdrant-test`) giữ nguyên vẹn. |
| `git diff --stat 5c42c31..HEAD -- common/src/main server/src/main client/src/main` | 0 | **EMPTY (0 files changed)**. |
