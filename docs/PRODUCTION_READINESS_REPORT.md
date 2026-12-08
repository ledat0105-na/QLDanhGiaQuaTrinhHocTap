# PRODUCTION READINESS REPORT — QLDanhGiaQuaTrinhHocTap (Phase 9)

Ngày đánh giá: 2026-12-05 (nhánh `hailn`)

---

## 1. Kết luận tổng quan

Hệ thống đã vượt qua **toàn bộ 14 suite kiểm thử tự động trong workspace** (gồm bộ nâng cấp TCP/TLS Socket, Monitoring Engine, Server Control Center, T12 slow-handler timeout, tải 12 client đồng thời, ma trận TLS, và toàn bộ 13 suite nghiệp vụ/UI hiện hữu).

> **Trạng thái sẵn sàng Production (Trung thực theo môi trường):**
> - **Code & Kiến trúc (Local/Demo):** **ĐẠT** — Đã kiểm chứng trên JDK 17.
> - **Triển khai Linux VPS & MySQL thực tế:** **CHƯA THỂ XÁC NHẬN HOÀN TẤT** tại local vì môi trường Windows hiện tại chưa có MySQL server, chưa có `mysqldump` và chưa có thông tin máy chủ VPS thật. Cần chạy kiểm thử khói trên VPS staging trước khi mở cho người dùng thật.

---

## 2. Bằng chứng kiểm thử đã chạy

### Lệnh đã chạy
```powershell
.\gradlew.bat :server:phase9HardeningSmoke :server:apiSmoke :server:courseGradeSmoke :server:academicManagementSmoke :server:lopSmoke :server:lopHocPhanSmoke :server:lopSinhVienSmoke :server:trackingSmoke :server:duyetCongBoSmoke :server:vanbanSmoke :server:nhapDiemSmoke :server:rmiSmoke :client:nhapDiemUiSmoke :client:workflowUiSmoke
```
Kết quả: **BUILD SUCCESSFUL in 1m 52s** (22 actionable tasks: 16 executed, 6 up-to-date).

### Chi tiết các hạng mục đã xác minh

| Hạng mục | Kết quả thực tế | Bằng chứng / File liên quan |
| --- | --- | --- |
| **T12 Slow-handler Timeout** | **PASS** — Client timeout (`SocketTimeoutException`) khi handler chậm 1500ms; client thứ 2 vẫn được phục vụ ngay; client chậm reconnect lại sạch sẽ và khớp `requestId` | `Phase9HardeningSmoke.testT12SlowHandlerTimeout` |
| **Tương thích nghiệp vụ cũ** | **PASS** — Tất cả 13 smoke test cũ (`apiSmoke`, `courseGradeSmoke`, `academicManagementSmoke`, `lopSmoke`, `lopHocPhanSmoke`, `lopSinhVienSmoke`, `trackingSmoke`, `duyetCongBoSmoke`, `vanbanSmoke`, `nhapDiemSmoke`, `rmiSmoke`, `nhapDiemUiSmoke`, `workflowUiSmoke`) đều PASS | `server/build.gradle`, `client/build.gradle` |
| **Monitoring Engine** | **PASS** — Ring buffer giới hạn $\le 1000$ khi flood 3.500 event; mask password/token thành `***MASKED***`; ghi log lỗi ra đường dẫn sai không làm sập worker | `MonitoringEngine.java`, `Phase9HardeningSmoke.java` |
| **DbMonitor JDBC Proxy** | **PASS** — Ghi nhận slow query ($\ge 250$ ms), số dòng ảnh hưởng, `TX_COMMIT`, `TX_ROLLBACK`, `SQLException` và giới hạn pool (`Semaphore`) | `DbMonitor.java`, `MysqlStore.java`, `Mysql*Store.java` |
| **Đóng gói độc lập** | **PASS** — Build riêng `:server:installUnifiedServerDist` và `:client:installDist` thành công | `server/build.gradle`, `client/build.gradle` |

---

## 3. Những phần chưa thể kiểm thử tại local & Rủi ro còn tồn tại

1. **MySQL 8 thực tế & Backup/Restore (`backup-mysql.sh` / `restore-mysql.sh`):**
   - Lệnh `Get-Command mysql` trên máy local trả về không tồn tại. Chưa chạy `INTERNSHIP_MODE=mysql` với MySQL server thật.
2. **Linux VPS thực tế (`systemd`, `ufw`, `logrotate`, Let's Encrypt, mạng Internet WAN):**
   - Chưa có thông tin VPS thật nên chưa kiểm thử kết nối qua Internet thật giữa 2 máy khác nhau.
3. **Các màn hình phụ trong Client (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `WorkflowWindow`):**
   - Vẫn dùng `apiUrl` (HTTP REST) kết nối tới Spring Boot web (`8080`). Cần lưu ý nếu sau này tắt cổng `8080` trên VPS thì các màn hình phụ này phải được chuyển tiếp sang `UnifiedSocketClient` hoặc reverse proxy HTTPS nội bộ.
4. **Rủi ro cấu hình `CourseGradeRepository` & `WorkflowPipeline`:**
   - Phần lớn store MySQL đã qua `DbMonitor.connect(...)`; `CourseGradeRepository` và `WorkflowPipeline` vẫn giữ `DriverManager.getConnection` riêng (không ảnh hưởng chức năng nhưng chưa nằm dưới semaphore của `DbMonitor`).
