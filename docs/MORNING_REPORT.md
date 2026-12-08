# BÁO CÁO BUỔI SÁNG — CHẠY TỰ ĐỘNG QUA ĐÊM (`upgrade/quality`)

**Ngày hoàn tất:** 2026-12-08  
**Nhánh làm việc:** `upgrade/quality` (đã push lên `origin/upgrade/quality`; **KHÔNG** chạm `main`, **KHÔNG** chạm `hailn`, **KHÔNG** tạo tag/PR/merge)  
**Phạm vi tuân thủ:** Chỉ làm Swing client + Unified Socket (9443) + Store/DAO + Vận hành.  
**Kiểm chứng phạm vi Web/REST:**
```
git diff --stat 3f6ce5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static
→ EMPTY (0 files changed)
```

---

## 1. Tóm tắt hạng mục đã xong & chưa xong

| Giai đoạn | Hạng mục | Trạng thái | Ghi chú / Commit chính |
|---|---|---|---|
| **GĐ 1 (A–G)** | Kiểm chứng phạm vi, chạy Docker Compose thật, chuyển `9091`/`9090`/`WorkflowWindow.upload()` sang `9443`, nâng phủ nhánh socket ≥ 73% | **HOÀN TẤT** | `f2a51aa` → `c9cbb36` |
| **GĐ 2.1** | Xuất báo cáo **PDF (tiếng Việt nhúng font) & Excel (.xlsx, chống formula injection)** qua `REPORT_EXPORT` + nút Swing trong `WorkflowWindow` | **HOÀN TẤT** | `75ce656` (`docs/REPORTS_EXPORT.md`, `docs/DEPENDENCIES.md`) |
| **GĐ 2.2** | Màn hình **Audit Log** cho `QUAN_TRI` (`AUDIT_LOG_LIST`, đọc MySQL `lich_su_xu_ly` & `MonitoringEngine`, lọc/phân trang/ẩn bí mật) + `AuditLogWindow` | **HOÀN TẤT** | `baa13ee` (`docs/AUDIT_LOG.md`) |
| **GĐ 2.3** | **Thông báo Email bất đồng bộ** (`AsyncEmailNotificationService`, tắt mặc định `EMAIL_NOTIFICATIONS_ENABLED=false`, hàng đợi giới hạn 1024, retry, opt-out `EMAIL_PREF_GET`/`SET`, test GreenMail) | **HOÀN TẤT** | `e563160` (`docs/EMAIL_NOTIFICATIONS.md`) |
| **GĐ 2.4** | **Dashboard Lãnh đạo & Khoa** (`EXECUTIVE_DASHBOARD`, KPI + biểu đồ cột Swing `Graphics2D` + bảng so sánh đợt) + `ExecutiveDashboardWindow` | **HOÀN TẤT** | `651ac72` (`docs/EXECUTIVE_DASHBOARD.md`) |
| **GĐ 2.5** | **Nhập Excel hàng loạt** sinh viên & điểm (`IMPORT_STUDENTS_EXCEL`, `IMPORT_GRADES_EXCEL`: giới hạn 5 MB / 1000 dòng, xem trước `commit=false`, giao dịch nguyên tử `commit=true`, chặn formula injection, phân biệt ô trống ≠ 0 điểm) | **HOÀN TẤT** | `42d595f` (`docs/BULK_IMPORT.md`) |
| **GĐ 2.6** | **Quản lý phiên đăng nhập** (`SESSIONS_LIST`, `SESSION_REVOKE`, `SESSION_REVOKE_ALL`, chỉ trả mã rút gọn 12 ký tự hex — KHÔNG lộ token thô/hash đầy đủ) + `SessionManagementWindow` | **HOÀN TẤT** | `1217ff0` (`docs/SESSION_MANAGEMENT.md`) |
| **GĐ 3.1** | **Đóng gói Swing Client bằng `jpackage`** (`scripts/build-client-installer.ps1`, chạy thử thật `--type app-image` trên JDK 17.0.21.1) | **HOÀN TẤT** | `9e11f34` (`docs/BUILD_INSTALLER.md`) |
| **GĐ 3.2** | **Handshake kiểm tra tương thích phiên bản client** (`HANDSHAKE` / `PING`, trả `serverVersion`, `minClientVersion`, `compatible`) | **HOÀN TẤT** | `95665f4` |
| **GĐ 3.3** | **Đo tải thực tế trên Docker Compose** (`mysql:8.0.40` + `app` TLS `9443`) ở **10 / 50 / 100 kết nối đồng thời** | **HOÀN TẤT** | `6989fd0` (`docs/LOAD_TEST_REPORT.md`) |
| **GĐ 3.4** | **Chỉ số vận hành qua Socket/JSON** (`OPS_METRICS`, chỉ `QUAN_TRI`, KHÔNG mở thêm cổng HTTP) | **HOÀN TẤT** | `95665f4` |
| **GĐ 3.5** | **Script sao lưu định kỳ** Windows Task Scheduler & Linux Cron + cập nhật runbook | **HOÀN TẤT** | `62f89e1` (`scripts/scheduled-backup.ps1`, `scripts/scheduled-backup.sh`, `docs/BACKUP_ROLLBACK.md`) |
| **GĐ 4.1** | Tách `MysqlDossierWorkflowDao` khỏi `MysqlStore` (`1,093 → 586` dòng tổng / `521` dòng không trống), giữ nguyên 100% hành vi | **HOÀN TẤT** | `239d344` |
| **GĐ 4.2** | Cập nhật `docs/CHANNEL_CONSOLIDATION.md` phản ánh đã di trú `9090`/`9091`/`WorkflowWindow.upload()` sang `9443` | **HOÀN TẤT** | `5343fe6` |
| **Chưa xong / Bị chặn** | **Không có mục nào bị chặn (0 mục trong `BLOCKED.md`).** | — | — |

---

## 2. Lệnh đã chạy & kết quả thật

| Lệnh | Kết quả thật |
|---|---|
| `.\gradlew.bat clean build :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain` | **EXIT 0 (`BUILD SUCCESSFUL in 6m 12s`)** — **62/62 JUnit tests PASSED** (gồm MySQL 8.0.40 thật qua Testcontainers: `MysqlIntegrationTest`, `MysqlStoreContractTest`, `MysqlBackupRestoreTest`, `AuditLogServiceTest`, `SessionManagementTest`) + `academicWindowsUiSmoke` PASS + `roleUiRbacSmoke` PASS |
| `powershell -ExecutionPolicy Bypass -File .\scripts\build-client-installer.ps1 -Type app-image -AppVersion 1.0.0` | **EXIT 0** — `jpackage 17.0.21.1` đóng gói thành công `client\build\jpackage\QLThucTapClient` |
| `docker compose up -d` + `java ... SocketLoadBenchMain 127.0.0.1 9443 ...` + `docker compose down -v` | **EXIT 0** — `10 conn`: 40/40 OK (0% err, p50=242ms, p95=1604ms); `50 conn`: 200/200 OK (0% err, p50=298ms, p95=4235ms); `100 conn`: 400/400 OK (0% err, p50=330ms, p95=7426ms); `totalDbQueries=1986`, `slowDbQueries=0`, `failedRequests=0` |
| `git diff --stat 3f6ce5f..HEAD -- server/src/main/java/vn/quanlythuctap/server/controller server/src/main/resources/static` | **EMPTY (0 files changed)** |

---

## 3. Bảng số liệu trước / sau (Baseline `ba9721c` → Hiện tại `upgrade/quality`)

| Chỉ số | Baseline (`ba9721c`) | Sau nâng cấp (`upgrade/quality`) |
|---|---:|---:|
| Số bài test JUnit trong `:server:test` | `0` (chỉ chạy smoke thủ công) | **62/62 PASSED** (kèm MySQL 8.0.40 thật & GreenMail) |
| Swing UI Smokes (`academicWindowsUiSmoke`, `roleUiRbacSmoke`) | Thủ công | **2/2 PASSED** |
| Độ phủ LINE tổng thể module `:server` (JaCoCo) | `0.0%` | **64.4%** (`6,765 / 10,501` dòng) |
| Độ phủ LINE `ClientSessionManager` | `0.0%` | **94.0%** |
| Độ phủ LINE `MysqlDossierWorkflowDao` / `MysqlStore` | `0.0%` | **92.1%** / **84.7%** |
| Độ phủ LINE `UnifiedSocketServer` | `0.0%` | **89.1%** |
| Độ phủ LINE `RequestDispatcher` | `0.0%` | **84.0%** |
| Độ phủ LINE `SocketEvidenceTransferService` | Chưa có | **82.6%** |
| Độ phủ LINE `AcademicSocketHandlers` / `WorkflowSocketHandlers` | `0.0%` | **76.1%** / **73.0%** |
| `MysqlStore.java` (số dòng **không tính dòng trống**, đếm `Trim() -ne ""` khớp `docs/BASELINE.md`) | `1,513` dòng | **521 dòng** (tách `MysqlAccountStudentOrgDao` 339, `MysqlCreditNotificationDao` 360, `MysqlDossierWorkflowDao` 629) |
| Tổng số commit trên `upgrade/quality` kể từ baseline | `0` | **56+ commit** (Conventional Commits) |

---

## 4. `docs/BLOCKED.md` & các quyết định cần anh chốt trước khi go-live

- **Không có mục nào bị chặn (`docs/BLOCKED.md` trống / không cần tạo).**
- **4 quyết định vận hành cần anh xác nhận trước khi triển khai thật:**
  1. **Chứng chỉ TLS production:** Thay file keystore PKCS12 tự ký bằng chứng chỉ thật (CA nội bộ hoặc Let's Encrypt chuyển đổi sang PKCS12) gắn vào `/app/certs/server-keystore.p12`.
  2. **Email SMTP:** Hiện `EMAIL_NOTIFICATIONS_ENABLED=false` (mặc định an toàn). Nếu muốn bật gửi mail thật, cấu hình `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM` trong `.env`.
  3. **Bộ cài `.msi` Windows:** Đã kiểm chứng đóng gói `app-image` thành công. Nếu muốn tạo file `.msi` cài đặt, cài thêm **WiX Toolset 3.x** rồi chạy `.\scripts\build-client-installer.ps1 -Type msi`.
  4. **Connection Pool (HikariCP):** Bài đo tải 100 kết nối đồng thời đạt 0% lỗi (`p50 = 330 ms`), nhưng `p95 = 7.4 s` do `DriverManager.getConnection` mở kết nối trực tiếp khi 100 người đăng nhập cùng lúc. Nếu kỳ vọng >100 người đăng nhập đồng thời trong 1 giây, nên bổ sung HikariCP ở đợt tối ưu tiếp theo.

---

## 5. Checklist kiểm thử thủ công trên giao diện Swing

1. **Đăng nhập & khóa tài khoản:**
   - Khởi động server (`UnifiedServerMain` chế độ demo hoặc Docker Compose) và chạy client Swing (`UnifiedClientMain`).
   - Nhập sai mật khẩu 6 lần liên tiếp với `demo01` → xác nhận hệ thống báo tạm khóa (rate limit), trong khi đăng nhập tài khoản khác (`demo03`) từ cùng IP vẫn thành công.
2. **Quên mật khẩu OTP:**
   - Chọn "Quên mật khẩu", gửi yêu cầu OTP, xác minh OTP hết hạn sau 60 giây hoặc bị chặn sau 5 lần nhập sai, đổi mật khẩu thành công và kiểm tra token reset không dùng lại được lần 2.
3. **Nộp hồ sơ & minh chứng chunked (9443):**
   - Đăng nhập `demo01`, nộp hồ sơ thực tập và tải lên tệp minh chứng PDF/ảnh trong `WorkflowWindow` → xác nhận đi qua cổng `9443` không cần cổng `8080`.
4. **Xuất báo cáo PDF & Excel (GĐ 2.1):**
   - Mở `WorkflowWindow` bằng tài khoản PĐT/Khoa/Admin → bấm **Xuất báo cáo** → chọn loại (`DOSSIERS` / `GRADES` / `HANDOFF`) và định dạng (`PDF` / `XLSX`) → kiểm tra file PDF hiển thị đúng tiếng Việt có dấu và file Excel mở bình thường.
5. **Audit Log (GĐ 2.2):**
   - Mở `AuditLogWindow` bằng `demo_admin` → lọc theo tác nhân/thời gian → xác nhận không có mật khẩu hay token thô nào xuất hiện.
6. **Cấu hình Email (GĐ 2.3):**
   - Gọi `EMAIL_PREF_GET` / `EMAIL_PREF_SET` để bật/tắt nhận thông báo email cho tài khoản hiện tại.
7. **Dashboard Lãnh đạo & Khoa (GĐ 2.4):**
   - Mở `ExecutiveDashboardWindow` bằng tài khoản Trưởng khoa / PĐT / BGH / Admin → kiểm tra 5 thẻ KPI, biểu đồ cột theo giai đoạn và bảng so sánh các đợt; xác nhận sinh viên bị chặn.
8. **Nhập Excel hàng loạt (GĐ 2.5):**
   - Thử nạp file `.xlsx` sinh viên hoặc điểm ở chế độ xem trước (`commit=false`) có 1 dòng lỗi/công thức `=CMD` → xác nhận trả về lỗi từng dòng mà không ghi dữ liệu; sửa sạch và chạy `commit=true` → xác nhận ghi nguyên tử.
9. **Quản lý phiên đăng nhập (GĐ 2.6):**
   - Đăng nhập cùng 1 tài khoản ở 2 cửa sổ client → mở `SessionManagementWindow` → thấy 2 phiên (chỉ hiển thị mã rút gọn 12 ký tự, không có token) → thu hồi phiên còn lại → xác nhận cửa sổ kia bị buộc đăng xuất.

---

## 6. Gợi ý lệnh tạo tag / mở Pull Request (CHƯA tự chạy)

Khi anh đã review xong và đồng ý merge vào `hailn` (hoặc `main`):

```powershell
# Xem lại lịch sử commit trên nhánh upgrade/quality
git log --oneline ba9721c..HEAD

# (Tùy chọn) Tạo tag phiên bản sau khi duyệt
git tag -a v1.0.0-rc1 -m "Release candidate: Swing + Unified TLS Socket 9443 production upgrade"
git push origin v1.0.0-rc1

# Mở Pull Request trên GitHub từ nhánh upgrade/quality vào hailn (hoặc dùng gh CLI):
# gh pr create --base hailn --head upgrade/quality --title "Nâng cấp sản phẩm Swing + Unified TLS Socket 9443" --body-file docs/PR_DESCRIPTION.md
```
