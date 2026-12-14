# BÁO CÁO TỔNG HỢP — HOÀN TẤT BƯỚC 1 → 5 ĐỢT HARDENING CUỐI (`upgrade/quality`)

**Ngày hoàn tất:** 2026-12-08  
**Nhánh làm việc:** `upgrade/quality` (đã push lên `origin/upgrade/quality`; **KHÔNG** chạm `main`/`hailn`, **KHÔNG** force-push, **KHÔNG** tag/PR/merge)  
**Phạm vi tuân thủ:** Chỉ Swing + Unified Socket (9443) + Store/DAO + Vận hành.  
**Kiểm chứng phạm vi Web/REST:**
```
git diff --stat 3f6ce5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static
→ EMPTY (0 files changed)
```

---

## 1. Tóm tắt hạng mục đã xong & chưa xong

| Bước | Hạng mục | Trạng thái | Commit chính |
|---|---|---|---|
| **Bước 1** | Kiểm kê 100% điểm mở kết nối DB trong [DB_CONNECTIONS.md](DB_CONNECTIONS.md) (toàn bộ 13 lớp Store/DAO/Repo đều qua `DbMonitor.connect` → **1 pool HikariCP dùng chung**, ngân sách `32 << 151` MySQL `max_connections` còn dư 119 kết nối), thêm `DbConnectionPoolTest` chứng minh trả kết nối khi có ngoại lệ trên MySQL 8.0.40 thật, đo lại 10/50/100 persistent | **HOÀN TẤT** | `b2c5700`, `1a3c59e` |
| **Bước 2** | Chống cạn kiệt kết nối trước xác thực trong `UnifiedSocketServer`: pre-auth read timeout (`10s` mặc định, cấu hình qua `SOCKET_PRE_AUTH_TIMEOUT_MS`), giới hạn kết nối đồng thời theo IP trực tiếp (`120/IP` mặc định, cấu hình qua `SOCKET_MAX_CONNECTIONS_PER_IP`, không tin `X-Forwarded-For`), từ chối gọn bằng khung `RATE_LIMITED` rồi đóng socket; thêm `SocketConnectionHardeningTest` (250 kết nối im lặng + 0 rò luồng + test hồi quy 100 client persistent) | **HOÀN TẤT** | `cdd7baf` |
| **Bước 3** | Semaphore đăng nhập trong `RequestDispatcher`: xác nhận thứ tự bắt buộc `rateLimiter.isBlocked` chạy **TRƯỚC** khi giữ lượt BCrypt, `LOGIN_QUEUE_TIMEOUT_MS=5000` (cấu hình được), thông báo tiếng Việt rõ ràng hiển thị trên Swing, thêm test tấn công từ 1 IP không chặn người dùng ở IP khác & xác nhận `BCRYPT_COST = 12` | **HOÀN TẤT** | `9781498` |
| **Bước 4** | (a) Chống XXE Excel trên **nội dung đã giải nén** mọi file XML hỗ trợ UTF-8 & UTF-16LE/BE + `SAXParserFactory` tắt `DOCTYPE`/`ENTITY` + xác nhận Apache POI `5.3.0` trong `docs/DEPENDENCIES.md`; (b) Khóa JVM `JAVA_TOOL_OPTIONS="-Xms256m -Xmx512m"` trong `Dockerfile`, giải thích minh bạch độ chênh RAM trước đó (không tuyên bố giảm 74% RAM), đo rảnh `167.6 MiB` vs sau tải `375.3 MiB` (`58/512 MB` heap); (c) Nâng ngưỡng `HANDSHAKE`/`PING` lên `300/phút/IP` (100 client sau cùng 1 NAT trong 10s đạt 100/100) + thêm `UnifiedSocketClient.handshakeWithBackoff` | **HOÀN TẤT** | `02dce9f`, `1a3c59e` |
| **Bước 5** | `clean build` + 73/73 JUnit + MySQL 8.0.40 thật + 2/2 Swing UI smokes + `docker compose build/up/healthcheck/down` + ghi rõ hạn chế đo chung máy trong `docs/LOAD_TEST_REPORT.md` + cập nhật báo cáo & push | **HOÀN TẤT** | Commit chốt này |
| **Chưa xong / Bị chặn** | **Không có mục nào bị chặn (`BLOCKED`: 0).** | — | — |

---

## 2. Lệnh đã chạy & kết quả thật

| Lệnh | Kết quả thật |
|---|---|
| `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` | **EXIT 0 (`BUILD SUCCESSFUL in 6m 45s`)** — **73/73 JUnit tests PASSED** (gồm MySQL 8.0.40 thật: `DbConnectionPoolTest`, `MysqlIntegrationTest`, `MysqlStoreContractTest`, `MysqlBackupRestoreTest`, `AuditLogServiceTest`, `SessionManagementTest`; cùng `SocketConnectionHardeningTest` 2/2, `SocketOperationsTest` 5/5, `NewFeaturesSecurityAuditTest` 6/6) + `academicWindowsUiSmoke` PASS + `roleUiRbacSmoke` PASS |
| `docker compose build` + `up -d` + `SocketHealthCheck 127.0.0.1 9443` (TLS ngoài container) + `SocketLoadBenchMain` (10/50/100 × 3 runs) + `docker compose down -v` | **EXIT 0** — cả `mysql:8.0.40` và `app` đạt `(healthy)`, `External TLS SocketHealthCheck exit=0`, dọn sạch container & volume dự án |
| `git diff --stat 3f6ce5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static` | **EMPTY (0 files changed)** |

---

## 3. Số liệu trước / sau (đo thật)

### 3.1 Cấu trúc & Kiểm thử (Baseline `ba9721c` → Hiện tại `upgrade/quality`)

| Chỉ số | Baseline (`ba9721c`) | Sau nâng cấp (`upgrade/quality`) |
|---|---:|---:|
| Số bài test JUnit trong `:server:test` | `0` | **73/73 PASSED** |
| Swing UI Smokes | Thủ công | **2/2 PASSED** |
| Độ phủ JaCoCo LINE tổng thể `:server` | `0.0%` | **65.0%** (`6,966 / 10,722` dòng) |
| `MysqlStore.java` (số dòng **không tính dòng trống**, đếm `Trim() -ne ""` khớp `docs/BASELINE.md`) | `1,513` dòng | **521 dòng** (tách `MysqlAccountStudentOrgDao` 339, `MysqlCreditNotificationDao` 360, `MysqlDossierWorkflowDao` 629) |

### 3.2 Hiệu năng trên cùng máy Docker Desktop (`-Xms256m -Xmx512m`, chỉ dùng so sánh tương đối trước/sau)

| Kịch bản (≥30 req/conn, bỏ 20% đầu làm nóng, lặp 3 lần) | TRƯỚC tối ưu (Bước 2 cũ) | SAU tối ưu (HikariCP 32 + `SynchronousQueue` + `-Xms256m -Xmx512m`) |
|---|---|---|
| **Thăm dò 40 kết nối persistent** | 32 OK / **8 timeout (20% lỗi)** | **40 OK / 0 timeout (0.00% lỗi)** |
| **10 client ĐỌC / GHI** | — | ĐỌC: **200–350 rps** (p50 17–26 ms) · GHI: **602–814 rps** (p50 8–10 ms) · **0.00% lỗi** |
| **50 client ĐỌC / GHI** | — | ĐỌC: **452–564 rps** (p50 51–66 ms) · GHI: **1,219–1,532 rps** (p50 21–27 ms) · **0.00% lỗi** |
| **100 client ĐỌC (`DOSSIERS`)** | **68/100 timeout (7.05% lỗi)** · 47 rps · p50 368 ms | **0.00% lỗi · 648–677 rps · p50 93–98 ms · p95 242–265 ms** |
| **100 client GHI (`NOTIFICATIONS_READ`)** | **68/100 timeout (7.05% lỗi)** · 137 rps · p50 175 ms | **0.00–0.07% lỗi · 1,274–1,570 rps · p50 28–40 ms · p95 109–125 ms** |
| **100 `LOGIN` burst (`BCRYPT_COST = 12`)** | 12.9–14.5 rps · p50 4,512–4,843 ms | **16.6–19.0 rps · p50 3,405–3,815 ms · 0.00% lỗi** |
| **RAM container `app` (`-Xms256m -Xmx512m`)** | *(không cố định `-Xmx`, không so trực tiếp)* | Rảnh: **167.6 MiB** · Sau tải (34,836 req / 262,219 DB queries): **375.3 MiB** (`58/512 MB` heap) |

---

## 4. `docs/BLOCKED.md` & cấu hình cần chốt trước khi go-live

- **Không có mục nào bị chặn (`BLOCKED`: 0).**
- **3 cấu hình môi trường production anh cần cung cấp khi triển khai thật:**
  1. Chứng chỉ TLS PKCS12 thật gắn vào `/app/certs/server-keystore.p12`.
  2. Thông số SMTP thật nếu bật `EMAIL_NOTIFICATIONS_ENABLED=true` (mặc định tắt).
  3. WiX Toolset 3.x nếu muốn xuất `.msi` thay cho `app-image` từ `scripts/build-client-installer.ps1`.

---

## 5. Checklist việc anh cần thử tay trên Swing UI

1. **Đăng nhập & khóa tài khoản:** đăng nhập sai 6 lần `demo01` → bị tạm khóa; tài khoản `demo03` cùng IP vẫn đăng nhập được.
2. **Quên mật khẩu OTP:** yêu cầu OTP, xác minh giới hạn 60s / 5 lần sai, đổi mật khẩu và kiểm tra reset token không dùng lại được.
3. **Nộp hồ sơ & upload minh chứng chunked qua `9443`:** mở `WorkflowWindow`, tải lên tệp PDF/ảnh (đi hoàn toàn qua cổng `9443`).
4. **Xuất báo cáo PDF & Excel:** bấm **Xuất báo cáo** trong `WorkflowWindow` → kiểm tra tiếng Việt có dấu trên PDF và mở `.xlsx`.
5. **Audit Log (`AuditLogWindow`):** mở bằng `demo_admin`, lọc theo người dùng/ngày, xác nhận không lộ mật khẩu/token.
6. **Dashboard Lãnh đạo & Khoa (`ExecutiveDashboardWindow`):** mở bằng Trưởng khoa / PĐT / Admin → kiểm tra KPI, biểu đồ cột và bảng so sánh đợt.
7. **Nhập Excel hàng loạt:** thử nạp file lỗi/công thức `=CMD` ở chế độ xem trước (`commit=false`), rồi nạp file sạch với `commit=true`.
8. **Quản lý phiên (`SessionManagementWindow`):** mở 2 phiên cùng tài khoản, kiểm tra chỉ hiện mã 12 ký tự (không hiện token), thu hồi phiên còn lại.

---

## 6. Gợi ý lệnh tạo tag / mở PR (CHƯA tự chạy)

```powershell
git log --oneline ba9721c..HEAD
# git tag -a v1.0.0-rc1 -m "Release candidate: Swing + Unified TLS Socket 9443"
# git push origin v1.0.0-rc1
# gh pr create --base hailn --head upgrade/quality --title "Nâng cấp sản phẩm Swing + Unified TLS Socket 9443" --body-file docs/PR_DESCRIPTION.md
```


---

## Bổ sung Đợt 3: Mạng Docker, Thông báo lỗi Swing & Soak Test 30 phút (2026-12-08)

| Mục | Kết quả thật | Tài liệu / Commit |
|---|---|---|
| **1. IP nguồn trong Docker Compose & `TRUSTED_PROXIES`** | Đo thật từ `/app/logs/monitoring-events.log`: Host → `172.18.0.1` (gateway `172.18.0.0/16`), container khác → `172.18.0.4`, healthcheck nội bộ → `127.0.0.1`. Đã thêm `TRUSTED_PROXIES` an toàn (mặc định không tin header) cho cả `UnifiedSocketServer` và `HANDSHAKE`/`PING` + test 3/3 PASS | [DEPLOYMENT_NETWORK.md](DEPLOYMENT_NETWORK.md) (`1d9eb54`) |
| **2. Thông báo thân thiện trên Swing** | Thêm `SwingErrorMessages` cho `RATE_LIMITED`, `"hệ thống đang bận"`, và hết thời gian chờ kết nối DB (`HikariPool`/timeout); tích hợp `UnifiedRemoteAdapter` + kiểm chứng UI trên EDT qua `FriendlyErrorUiSmokeTest` (PASS trong `:client:test`) | `0f441a7` |
| **3. Soak Test 30 phút (50 client persistent đọc/ghi)** | **`342,324` request (`0` lỗi), `2,633,508` truy vấn MySQL 8**, luồng JVM phẳng `62–63`, heap răng cưa `22–155 / 512 MB`, `poolActive = 0–6` (quay về `0`, `permits = 32/32`), RSS ổn định `375.2 MiB` → **0 dấu hiệu rò rỉ** | [LOAD_TEST_REPORT.md](LOAD_TEST_REPORT.md) (`a52ddcf`) |
| **4. Kiểm chứng cuối** | `clean build` + **74/74 server JUnit + 1/1 client UI smoke JUnit + 2/2 Swing UI smokes PASSED** (`BUILD SUCCESSFUL in 6m 43s`, JaCoCo `:server` LINE **65.0%**), `docker compose up/healthcheck/down` (**External TLS SocketHealthCheck exit=0**), `controller/` & `static/` **0 file thay đổi** | Commit chốt này |


---

## Bổ sung Đợt 4: Hoàn thiện Giai đoạn 5 qua Swing + Unified Socket `9443` (2026-12-14)

| Mục | Kết quả thật | Tài liệu / Commit |
|---|---|---|
| **1. Đối chiếu độ phủ Giai đoạn 5 & kiểm tra lặp lại ở socket** | Kiểm kê 10 bước Giai đoạn 5 (REST vs Socket `9443` vs Swing vs RBAC) và mục "Kiểm tra quyền lặp lại ở socket" (`Phase5SocketPolicy`) | [PHASE5_COVERAGE.md](PHASE5_COVERAGE.md) (`bab79e1`, `50592c2`) |
| **2. Bổ sung Socket `9443` + Swing + `Phase5SocketPolicy` (2.1 → 2.7)** | Thêm 17 action socket gọi trực tiếp `WorkflowStore`/`TrackingStore`, lớp kiểm tra dùng chung `Phase5SocketPolicy`, cửa sổ `TrackingWindow` (4 tab) + thao tác GĐ5 trong `WorkflowWindow` + `SwingErrorMessages`; phát hiện & sửa lỗi thiếu kiểm tra phạm vi Khoa trong `DemoTrackingDao.saveRubricCriteria`; đủ test Demo + MySQL 8.0.40 thật + khác Khoa/đơn vị/hồ sơ + idempotency + 7/7 test đối chiếu REST↔Socket (`Phase5RestSocketParityTest`) + UI smoke (`Phase5TrackingUiSmokeTest`) | `3ae787b` .. `48f2881`, `e8453c7` |
| **3. Kịch bản Demo, E2E Smoke & Kiểm kê độ phủ GĐ 1–7** | [DEMO_SCRIPT_PHASE5.md](DEMO_SCRIPT_PHASE5.md) kiểm chứng đúng tài khoản seed, `Phase5EndToEndSocketSmokeTest` đi hết chuỗi qua TCP Socket `9443` (`7.60`, `DAT`, `DA_GHI_NHAN`, `HOAN_THANH`, kiểm chứng `AUDIT_LOG_LIST` không lộ mật khẩu/token); cập nhật [CLIENT_CHANNEL_INVENTORY.md](CLIENT_CHANNEL_INVENTORY.md) & [CHANNEL_CONSOLIDATION.md](CHANNEL_CONSOLIDATION.md) kèm bảng độ phủ Swing cho toàn bộ Giai đoạn 1–7 | `fef1f99`, `075a575` |
| **4. Kiểm chứng cuối & Push** | `clean build` + **96/96 server JUnit + 2/2 client UI JUnit + 2/2 Swing UI smokes PASSED** (`BUILD SUCCESSFUL in 9m 31s`, 0 failed, 0 skipped, JaCoCo `:server` LINE **67.9%** = `7,477/11,009`); `docker compose build/up/healthcheck/down` (**`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**, chỉ mở cổng `9443`); `controller/` & `static/` **0 file thay đổi**; **BLOCKED: 0**; đã push `upgrade/quality` | Commit chốt này |


---

## Bổ sung Đợt 5: Tăng cường bảo mật xác thực & mật khẩu trên nhánh `upgrade/auth-hardening` (2026-12-14)

| Mục | Kết quả thật | Tài liệu / Commit |
|---|---|---|
| **1. Chính sách mật khẩu dùng chung (`PasswordPolicy`)** | Độ dài 10–64 ký tự, kiểm theo **≤ 72 byte UTF-8**, không ép quy tắc ký tự cứng nhắc, danh sách chặn ~235 mật khẩu phổ biến đóng gói (`common-passwords.txt`), chặn mẫu lặp/tuần tự, thông tin cá nhân và `Demo@12345`; tắt mặc định ở chế độ DEMO để kịch bản demo chạy nguyên vẹn, bật mặc định ở `PRODUCTION`; ghi nợ kỹ thuật chưa áp dụng cho REST | [AUTH_HARDENING.md](AUTH_HARDENING.md), [DEPENDENCIES.md](DEPENDENCIES.md) (`f0671bc`) |
| **2 & 3. Ép đổi mật khẩu lần đầu & Đổi mật khẩu an toàn (`V10`)** | Migration mới `V10__auth_hardening.sql` (không sửa V1–V9): thêm `must_change_password`, `password_changed_at`, `last_login_at`, `last_login_ip`, `failed_since_last_login` và bảng `lich_su_mat_khau` (lưu 5 mật khẩu gần nhất). Phiên hạn chế chỉ cho `AUTH_CHANGE_PASSWORD` & `LOGOUT`; đổi mật khẩu có rate limit riêng, thu hồi mọi phiên khác, tùy chọn `PASSWORD_MAX_AGE_DAYS`; `AUTH_ADMIN_RESET_PASSWORD` (`QUAN_TRI`) sinh mật khẩu tạm ngẫu nhiên bằng `SecureRandom`, hiển thị 1 lần, không ghi log/audit | `78fa5d2` |
| **4 & 5. Khóa lũy tiến theo `(IP, username)`, mở khóa quản trị & thông tin đăng nhập** | Khóa lũy tiến có trần trong `LoginRateLimiter` (IP A không khóa IP B), action `AUTH_LOCKED_LIST` & `AUTH_UNLOCK_ACCOUNT` (chỉ `QUAN_TRI`, có audit log), `AUTH_LOGIN_INFO` hiển thị thời điểm/IP đăng nhập gần nhất & số lần sai kể từ đó cho riêng chủ tài khoản, giữ thông báo lỗi trung tính và độ chênh thời gian cân bằng (BCrypt giả) | `69d5349` |
| **6. Swing UI (`ChangePasswordDialog` & `AccountManagementWindow`)** | Hộp thoại đổi mật khẩu (`JPasswordField`/`char[]`, xóa trắng sau gửi, lỗi thân thiện qua `SwingErrorMessages`), tự mở hộp thoại ép đổi & chặn vào cửa sổ chính khi nhận phiên hạn chế, hiện thông tin đăng nhập gần nhất trên `InternshipView`, màn `AccountManagementWindow` (`QUAN_TRI`) thêm nút **Đặt lại mật khẩu** (mật khẩu tạm 1 lần) và tab **Tài khoản bị khóa** | `4ec737d` |
| **7 & 8. Kiểm thử Demo + MySQL 8 + UI + Docker Compose & Push** | `clean build` + **121/121 server JUnit** (gồm `PasswordPolicyTest` 6/6, `DemoAuthHardeningTest` 9/9, `MysqlAuthHardeningTest` 10/10 trên MySQL 8.0.40 thật, `Phase5EndToEndSocketSmokeTest` 1/1) + **3/3 client JUnit** (`AuthHardeningUiSmokeTest`, `FriendlyErrorUiSmokeTest`, `Phase5TrackingUiSmokeTest`) + **2/2 Swing UI smokes** (`academicWindowsUiSmoke`, `roleUiRbacSmoke`) **PASSED** (`BUILD SUCCESSFUL in 11m 14s`, 0 failed, 0 skipped, JaCoCo `:server` LINE **69.1%** = `8,145/11,784`); `docker compose build/up/healthcheck/down` (Flyway lên `v10`, **`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**); `controller/`, `static/`, `V1`–`V9` **0 file thay đổi**; **BLOCKED: 0**; push duy nhất `upgrade/auth-hardening` | `37de163`, `ea9c250`, commit chốt này |
| **Vòng 2 (Mục 1–7): Đo khoảng hở REST, Production Guard, Làm chậm phân tán, Đo thời gian socket, Phục hồi quản trị cục bộ & Danh sách chặn ngoài repo** | Đo thật 3 khoảng hở REST (`RestAuthHardeningGapTest`, không sửa `@RestController`, khuyến nghị tắt cổng `8080` ở production); `ProductionSafetyGuard` chặn/cảnh báo HTTP REST ở `PRODUCTION` (`ProductionSafetyGuardTest` 3/3); `DistributedUsernameGuard` làm chậm lũy tiến nhiều IP + audit cảnh báo không khóa cứng/không lộ tài khoản (`DistributedUsernameGuardTest` 2/2); đo độ chênh thời gian qua TCP socket sống `LoginTimingParitySocketTest` (**`318.5 ms` vs `316.1 ms`, chênh `2.4 ms`, tỷ số `1.01x`**); công cụ phục hồi cục bộ `AdminRecoveryMain` + `scripts/admin-recovery.{ps1,sh}` (`AdminRecoveryTest` 2/2 trên MySQL 8 thật); hỗ trợ `PASSWORD_BLOCKLIST_PATH` ngoài repo (`PasswordPolicyTest` 7/7). Chốt: **`BUILD SUCCESSFUL in 13m 4s`** (**131/131** server JUnit + **3/3** client JUnit + **2/2** Swing UI smoke, 0 failed/0 skipped, JaCoCo `:server` LINE **69.2%** = `8,395/12,134`), `docker compose build/up/healthcheck/down` (**`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**), `controller/` & `static/` & `V1`–`V9` **0 file thay đổi**, push `upgrade/auth-hardening` | `438800d`, `c04bcb5`, `a1b0ba0`, `daa6cd9`, `9f618b7`, `8422dbf`, `be8b20a` |
| **Vòng 3 (Mục 1–4): Chặn tràn luồng chờ trễ phân tán (300 req), rà soát đóng gói `AdminRecoveryMain` & timing 30 cặp** | `DistributedUsernameGuard` chạy ngoài semaphore BCrypt + chặn trần chờ trễ đồng thời (`16` toàn cục / `4` mỗi username, vượt trần báo `"Hệ thống đang bận"`) + test 300 yêu cầu phân tán (`fastBusyRejects=292`, `maxWorkers=24/60`, `maxDelays=4/4`, `demo02 <= 852 ms`, `demo01` thật `761 ms`) + thông báo làm chậm/bận trên Swing; `AdminRecoveryMain` & script `.ps1`/`.sh` chỉ đọc DB qua biến môi trường, không in mật khẩu ra stdout/lịch sử/log (`--password-out` `0600`), loại bỏ mặc định khỏi client jpackage & Docker image production (`INCLUDE_ADMIN_RECOVERY=false`, kiểm chứng `PackagingSecurityAuditTest` 2/2 + kiểm tra trực tiếp image Docker: `OK_NO_RECOVERY_SCRIPT_IN_PROD_IMAGE`, `OK_NO_RECOVERY_CLASS_IN_PROD_IMAGE`); `LoginTimingParitySocketTest` **30 cặp** median **`309.0 ms` vs `304.1 ms`** (`median_diff = 4.8 ms <= 120 ms`, `ratio = 1.02x <= 1.75x`). Chốt: **`BUILD SUCCESSFUL`** (**134/134** server JUnit + **3/3** client JUnit + **2/2** Swing UI smoke, 0 failed/0 skipped, JaCoCo `:server` LINE **69.4%** = `8,486/12,226`), `docker compose build/up/healthcheck/down` (**`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**), `controller/` & `static/` & `V1`–`V10` giữ nguyên, push `upgrade/auth-hardening` | `f0e5132`, `2f52355`, `e4ae2d7`, commit chốt này |


---

## Bổ sung Đợt 6: Khắc phục 4 Legacy Smoke & Chuẩn hóa `scripts/run-smokes.ps1` trên nhánh `fix/legacy-smokes` (2026-12-14)

| Mục | Kết quả thật | Tài liệu / Commit |
|---|---|---|
| **0. Thu log thật trước khi sửa** | Đã chạy và lưu log thật cho cả 4 smoke lỗi tại `build/baseline/smokes/before/`: `phase9HardeningSmoke` (kỳ vọng `***MASKED***` cũ), `productionReadinessSmoke` (`HikariPool$PoolInitializationException` tại `127.0.0.1:59999`), `workflowUiSmoke` (đếm cứng `NHAN_VIEN_DAO_TAO = 1` + treo EDT), `nhapDiemUiSmoke` (`GradeSocketServer` cũ vs `UnifiedGradeClient` 9443) | [PROGRESS.md](PROGRESS.md) |
| **1. `phase9HardeningSmoke` + Red-proof** | Cập nhật kỳ vọng JSON có cấu trúc (`"***"`, `"Bearer ***"`), kiểm tra không lọt mật khẩu/token/Bearer thật kể cả trong giá trị lồng nhau và `AuditLogService` redaction; **đã chạy thử có chủ ý** tắt tạm `MonitoringEngine.maskSensitiveMetadata` → **FAIL** (`RED_PROOF_EXIT=1`) rồi hoàn tác ngay → **PASS** | `7ec179b` |
| **2. `productionReadinessSmoke` (không cổng 3306)** | Bắt đúng lỗi fail-fast HikariCP + kiểm tra không rò permit `DbMonitor`; kiểm chứng MySQL 8 thật qua **Testcontainers (`mysql:8.0.40`)** hoặc `DB_URL`/`DB_USER`/`DB_PASSWORD` rõ ràng (từ chối `localhost:3306`); báo `SKIPPED` rõ ràng khi thiếu biến & không có Docker hoặc bật `SKIP_MYSQL_SMOKE=true` (đã test cả `PASS_MODE_EXIT=0` và `SKIP_MODE_EXIT=0`) | `8bfa9b0` |
| **3. `workflowUiSmoke` (ngữ nghĩa vai trò)** | Bỏ đếm cứng thao tác; kiểm tra sự hiện diện thao tác hợp lệ và vắng mặt thao tác cấm cho đủ **16 vai trò** trên cả 3 hàng đợi, kèm kiểm tra riêng `CHO_TIEP_NHAN` (`"Tiếp nhận hồ sơ (chuyển đơn vị)"` chỉ cho `GIAO_VU`) và `DA_TIEP_NHAN` (`"Đơn vị phản hồi tiếp nhận"` chỉ cho đơn vị); luôn `dispose()` trong `finally` | `9f303d2` |
| **4. `nhapDiemUiSmoke` (Unified Socket `9443`)** | Chuyển fixture sang `UnifiedSocketServer` + `RequestDispatcher`; giữ và kiểm chứng đủ **24 assertions** nghiệp vụ nhập điểm (ô trống → `"Chưa đủ điểm"` ≠ `0`, `7,60`, `0,00`, xem trước, hủy gửi giữ `NHAP`, gửi duyệt `CHO_XAC_NHAN_DON_VI` & khóa sửa, đăng xuất) | `e147592` |
| **5. `scripts/run-smokes.ps1` & README/docs** | Phân biệt rành mạch `PASS` / `SKIPPED` / `FAIL`, dừng cây tiến trình khi quá hạn (`taskkill /T /F`), in bảng tổng kết và mã thoát `1` nếu có `FAIL` (đã kiểm chứng `SKIP_PASS_EXIT=0` & `FAIL_EXIT=1`); cập nhật [README.md](../README.md) & [docs/README.md](README.md) đúng 25 smoke thực tế | `54bb622` |
| **6. Kiểm chứng chốt & Push `fix/legacy-smokes`** | `scripts/run-smokes.ps1` → **`TOTAL=25 PASS=25 SKIPPED=0 FAIL=0`** (`exit=0`); `clean build` → **`BUILD SUCCESSFUL in 10m 40s`** (**134/134** server JUnit + **3/3** client JUnit + **2/2** Swing UI smoke, 0 failed/0 skipped, JaCoCo `:server` LINE **69.4%** = `8,486/12,226`); `docker compose build/up/healthcheck/down` (**`EXTERNAL_TLS_HEALTHCHECK_EXIT=0`**); `common/src/main`, `server/src/main`, `client/src/main` **0 file thay đổi**; **BLOCKED: 0**; push duy nhất `fix/legacy-smokes` | Commit chốt này |
