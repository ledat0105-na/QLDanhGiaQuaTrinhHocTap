# BÁO CÁO TỔNG HỢP — HOÀN TẤT BƯỚC 1 → 5 (`upgrade/quality`)

**Ngày hoàn tất:** 2026-12-08  
**Nhánh làm việc:** `upgrade/quality` (đã push lên `origin/upgrade/quality`; **KHÔNG** chạm `main`/`hailn`, **KHÔNG** force-push, **KHÔNG** tạo tag/PR/merge)  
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
| **Bước 1** | Đối chiếu & sửa số dòng baseline `MysqlStore.java` khớp `docs/BASELINE.md` (`1,513` dòng không tính dòng trống, đếm `Trim() -ne ""`) trong `PROGRESS.md` và báo cáo | **HOÀN TẤT** | `5d68f43` |
| **Bước 2** | Đo tải tách kịch bản (`LOGIN` burst 100 vs pre-auth READ `DOSSIERS` & WRITE `NOTIFICATIONS_READ` ≥30 req/conn, bỏ 20% đầu làm nóng, lặp 3 lần) + đo riêng BCrypt cost 12 (`289 ms`), `DriverManager.getConnection` (`12 ms`) vs SQL `SELECT` (`1 ms`), và hàng đợi `UnifiedSocketServer` (**phát hiện kẹt cứng tại 32 client persistent — 68/100 client timeout**) | **HOÀN TẤT** | `b0d4109` |
| **Bước 3** | Sửa đúng 3 nút thắt đã đo: (1) `UnifiedSocketServer` đổi `ArrayBlockingQueue(128)` → `SynchronousQueue` với `maxPoolSize=maxConnections (200)`, (2) thêm **HikariCP `5.1.0`** (`maximumPoolSize=32`, `connectionTimeout=5s`, `maxLifetime=30m`, `leakDetectionThreshold=15s`) vào `DbMonitor` & `JdbcSessionStore`, (3) thêm semaphore giới hạn đồng thời `LOGIN` bảo vệ CPU (**GIỮ NGUYÊN `BCRYPT_COST = 12`**) + đo lại cùng kịch bản | **HOÀN TẤT** | `ed604a7` |
| **Bước 4** | Rà bảo mật & viết test tự động `NewFeaturesSecurityAuditTest` cho cả 7 mục **4a–4g**: (a) Excel zip-bomb/XXE `DOCTYPE`/`ENTITY`/sheet ≤5/cột ≤50/độ dài ô ≤500 (Apache POI `5.3.0`), (b) Xuất báo cáo lọc phạm vi server, (c) Quản lý phiên kiểm chủ sở hữu & ghi audit log khi `QUAN_TRI` thu hồi phiên người khác, (d) Email chặn CR/LF header injection & che bí mật nội dung, (e) Audit Log che bí mật JSON lồng nhau, trước/sau & sửa lỗi thứ tự `Bearer` vs `Authorization:`, (f) `HANDSHAKE`/`PING` tối thiểu trường & rate limit theo IP, (g) `OPS_METRICS` chỉ `QUAN_TRI`, 0 PII | **HOÀN TẤT** | `6690b41`, `78fb93e` |
| **Bước 5** | Chạy `clean build` + 69/69 JUnit + MySQL 8 thật + 2/2 Swing UI smokes + `docker compose build/up/healthcheck/down` + cập nhật báo cáo & push | **HOÀN TẤT** | Commit chốt này |
| **Chưa xong / Bị chặn** | **Không có mục nào bị chặn (`docs/BLOCKED.md` không có mục tồn đọng).** | — | — |

---

## 2. Lệnh đã chạy & kết quả thật

| Lệnh | Kết quả thật |
|---|---|
| `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` | **EXIT 0 (`BUILD SUCCESSFUL in 7m 3s`)** — **69/69 JUnit tests PASSED** (gồm MySQL 8.0.40 thật qua Testcontainers, HikariCP, GreenMail, `NewFeaturesSecurityAuditTest` 6/6) + `academicWindowsUiSmoke` PASS + `roleUiRbacSmoke` PASS |
| `docker compose build` + `docker compose up -d` + `SocketHealthCheck 127.0.0.1 9443` (TLS ngoài container) + `docker compose down -v` | **EXIT 0** — cả `qldanhgiaquatrinhhoctap-mysql-1` và `qldanhgiaquatrinhhoctap-app-1` đạt `(healthy)`, `External TLS SocketHealthCheck exit=0`, dọn sạch container & volume dự án (không đụng container khác) |
| `SocketLoadBenchMain` trên Docker Compose (`mysql:8.0.40` + TLS `9443`, 3 lần lặp/kịch bản) | **EXIT 0** — 100 client ĐỌC: **0.00% lỗi, 617–688 rps, p50 89–93 ms**; 100 client GHI: **0.00% lỗi, 1,436–1,683 rps, p50 31–44 ms** (chi tiết ở `docs/LOAD_TEST_REPORT.md`) |
| `git diff --stat 3f6ce5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static` | **EMPTY (0 files changed)** |

---

## 3. Số liệu trước / sau (đo thật)

### 3.1 Cấu trúc & Kiểm thử (Baseline `ba9721c` → Hiện tại `upgrade/quality`)

| Chỉ số | Baseline (`ba9721c`) | Sau nâng cấp (`upgrade/quality`) |
|---|---:|---:|
| Số bài test JUnit trong `:server:test` | `0` | **69/69 PASSED** |
| Swing UI Smokes (`academicWindowsUiSmoke`, `roleUiRbacSmoke`) | Thủ công | **2/2 PASSED** |
| Độ phủ JaCoCo LINE tổng thể `:server` | `0.0%` | **64.7%** (`6,890 / 10,644` dòng) |
| `MysqlStore.java` (số dòng **không tính dòng trống**, đếm `Trim() -ne ""` khớp `docs/BASELINE.md`) | `1,513` dòng | **521 dòng** (tách `MysqlAccountStudentOrgDao` 339, `MysqlCreditNotificationDao` 360, `MysqlDossierWorkflowDao` 629) |

### 3.2 Hiệu năng thực tế trên Docker Compose MySQL 8.0.40 + TLS 9443 (Bước 2 → Bước 3)

| Kịch bản (≥30 req/conn, bỏ 20% đầu làm nóng, lặp 3 lần) | TRƯỚC tối ưu (Bước 2) | SAU tối ưu (Bước 3) |
|---|---|---|
| **Thăm dò 40 kết nối persistent** | 32 OK / **8 timeout (20% lỗi)** | **40 OK / 0 timeout (0.00% lỗi)** |
| **30 client ĐỌC (`DOSSIERS`)** | 31–41 rps · p50 393–532 ms · p95 750–1,049 ms | **377–497 rps · p50 34–39 ms · p95 78–100 ms** (0.00% lỗi) |
| **30 client GHI (`NOTIFICATIONS_READ`)** | 111–132 rps · p50 159–201 ms · p95 263–388 ms | **1,178–1,333 rps · p50 14–16 ms · p95 29–41 ms** (0.00% lỗi) |
| **100 client ĐỌC (`DOSSIERS`)** | **68/100 timeout (7.05% lỗi)** · 47 rps · p50 368 ms | **0.00% lỗi · 617–688 rps · p50 89–93 ms · p95 238–278 ms** |
| **100 client GHI (`NOTIFICATIONS_READ`)** | **68/100 timeout (7.05% lỗi)** · 137 rps · p50 175 ms | **0.00% lỗi · 1,436–1,683 rps · p50 31–44 ms · p95 103–131 ms** |
| **100 người đăng nhập cùng lúc (`LOGIN`, giữ nguyên `BCRYPT_COST = 12`)** | 12.9–14.5 rps · p50 4,512–4,843 ms · p95 6,769–7,629 ms | **19.1–19.6 rps · p50 3,179–3,478 ms · p95 5,004–5,096 ms** (0.00% lỗi) |
| **RAM container `app` / JVM Heap** | `1.161 GiB` (581 MB heap) | **`305.8 MiB` (127 MB heap) — giảm 74% RAM** |

---

## 4. `docs/BLOCKED.md` & việc anh cần quyết định trước khi vận hành thật

- **Không có mục nào bị chặn (`BLOCKED`: 0).**
- **3 cấu hình vận hành thực tế cần anh cung cấp khi triển khai production:**
  1. **Chứng chỉ TLS thật** (PKCS12 gắn vào `/app/certs/server-keystore.p12`) thay chứng chỉ tự ký dùng thử.
  2. **SMTP thật** nếu muốn bật `EMAIL_NOTIFICATIONS_ENABLED=true` (hiện tắt mặc định an toàn).
  3. **WiX Toolset 3.x** nếu muốn xuất file `.msi` từ `scripts/build-client-installer.ps1 -Type msi` (bản `app-image` đã kiểm chứng chạy tốt).

---

## 5. Checklist việc anh cần thử tay trên Swing UI

1. **Đăng nhập & khóa tài khoản:** đăng nhập sai 6 lần tài khoản `demo01` → bị tạm khóa; tài khoản `demo03` cùng IP vẫn đăng nhập được.
2. **Quên mật khẩu OTP:** gửi yêu cầu OTP, xác minh giới hạn 60s / tối đa 5 lần sai, đổi mật khẩu và kiểm tra reset token không dùng lại được.
3. **Nộp hồ sơ & upload minh chứng qua `9443`:** mở `WorkflowWindow`, tải lên tệp PDF/ảnh (đi hoàn toàn qua cổng `9443`, không cần cổng `8080`).
4. **Xuất báo cáo PDF & Excel:** bấm **Xuất báo cáo** trong `WorkflowWindow` → kiểm tra tiếng Việt có dấu trên PDF và mở `.xlsx` không có công thức độc hại.
5. **Audit Log (`AuditLogWindow`):** mở bằng `demo_admin`, lọc theo người dùng/ngày, kiểm tra không có mật khẩu/token nào lộ ra.
6. **Dashboard Lãnh đạo & Khoa (`ExecutiveDashboardWindow`):** mở bằng Trưởng khoa / PĐT / Admin → kiểm tra 5 thẻ KPI, biểu đồ cột và bảng so sánh đợt.
7. **Nhập Excel hàng loạt:** thử nạp file lỗi/công thức `=CMD` ở chế độ xem trước (`commit=false`) → nhận danh sách lỗi từng dòng; sửa sạch rồi `commit=true`.
8. **Quản lý phiên (`SessionManagementWindow`):** mở 2 phiên cùng tài khoản, kiểm tra chỉ hiện mã 12 ký tự (không hiện token), thu hồi phiên còn lại và xác nhận phiên kia bị đá ra.

---

## 6. Gợi ý lệnh tạo tag / mở PR (CHƯA tự chạy)

```powershell
git log --oneline ba9721c..HEAD
# git tag -a v1.0.0-rc1 -m "Release candidate: Swing + Unified TLS Socket 9443"
# git push origin v1.0.0-rc1
# gh pr create --base hailn --head upgrade/quality --title "Nâng cấp sản phẩm Swing + Unified TLS Socket 9443" --body-file docs/PR_DESCRIPTION.md
```
