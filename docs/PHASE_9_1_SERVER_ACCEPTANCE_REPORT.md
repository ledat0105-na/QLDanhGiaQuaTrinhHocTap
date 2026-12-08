# PHASE 9.1 — SERVER PRODUCTION HARDENING & ACCEPTANCE REPORT

Ngày nghiệm thu: 2026-12-05 (nhánh `hailn`, xuất phát từ commit `c0c4112f98534e8ef74c0de89f828d2af536c9e5`).

---

## 1. Những file đã thay đổi / thêm mới trong Phase 9.1

- [UnifiedServerMain.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/UnifiedServerMain.java): Bổ sung `AppEnv` (`DEVELOPMENT`, `TEST`, `PRODUCTION`) và `resolveServerSocketFactory(...)` bắt buộc `TLS_ENABLED=true` + keystore hợp lệ khi `APP_ENV=PRODUCTION` (fail-closed, từ chối khởi động plaintext TCP).
- [DbMonitor.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/monitoring/DbMonitor.java): Bổ sung `SqlOpener` / `connectWith(...)` dùng chung với `connect(...)` để bảo vệ pool semaphore và hỗ trợ kiểm thử cạn pool / nhả semaphore khi đóng hoặc lỗi `SQLException`.
- [CourseGradeRepository.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/model/CourseGradeRepository.java): Chuyển 4 điểm mở kết nối trực tiếp (`read`, `list`, `save`, `history`) sang `DbMonitor.connect(..., "CourseGradeRepo")`.
- [WorkflowPipeline.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/model/WorkflowPipeline.java): Chuyển 2 điểm tự mở kết nối (`read(String)`, `change(String, Work)`) sang `DbMonitor.connect(..., "WorkflowPipeline")`; các phương thức nhận `Connection` sẵn vẫn tái sử dụng đúng transaction hiện hữu.
- [server.env.example](file:///c:/test/QLDanhGiaQuaTrinhHocTap/deployment/linux/server.env.example) & [thuctap-server.service](file:///c:/test/QLDanhGiaQuaTrinhHocTap/deployment/systemd/thuctap-server.service): Bổ sung `APP_ENV=PRODUCTION`.
- [Phase91AcceptanceSmoke.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/test/java/vn/quanlythuctap/server/Phase91AcceptanceSmoke.java) & [server/build.gradle](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/build.gradle): Bổ sung task `:server:phase91AcceptanceSmoke`.

---

## 2. Những lỗ hổng đã phát hiện, sửa & Báo cáo quét Database Access (Task 3)

### 2.1. Kết quả quét toàn bộ `server/src` trước khi sửa
- `CourseGradeRepository.java` (dòng `41`, `54`, `77`, `139`): gọi `DriverManager.getConnection(...)` trực tiếp → **Đã chuyển qua `DbMonitor.connect(...)`**.
- `WorkflowPipeline.java` (dòng `42`, `58`): gọi `DriverManager.getConnection(...)` trực tiếp → **Đã chuyển qua `DbMonitor.connect(...)`**.
- `DbMonitor.java` (dòng `71`): điểm mở kết nối tập trung duy nhất còn lại trong toàn bộ `server/src` → **Cần thiết** (factory gốc của `DbMonitor`).
- Không phát hiện `DataSource.getConnection` hay lời gọi JDBC mở kết nối nào khác bị bỏ sót.

### 2.2. Lỗ hổng khởi động plaintext trong Production (Task 1)
- Trước Phase 9.1, `UnifiedServerMain` mặc định `TLS_ENABLED=false` bất kể môi trường. Đã sửa thành **fail-closed**: `APP_ENV=PRODUCTION` mặc định `TLS_ENABLED=true` và ném `IllegalStateException`/`IllegalArgumentException`/`IOException` nếu cố tình tắt TLS, thiếu keystore, hoặc sai mật khẩu keystore.

---

## 3. Kết quả từng suite kiểm thử (Chạy thực tế)

Lệnh chạy:
```powershell
.\gradlew.bat :server:installUnifiedServerDist :server:phase91AcceptanceSmoke :server:phase9HardeningSmoke :server:productionReadinessSmoke :server:unifiedSocketSmoke :server:apiSmoke :server:courseGradeSmoke :server:academicManagementSmoke :server:lopSmoke :server:lopHocPhanSmoke :server:lopSinhVienSmoke :server:trackingSmoke :server:duyetCongBoSmoke :server:vanbanSmoke :server:nhapDiemSmoke :server:rmiSmoke :client:nhapDiemUiSmoke :client:workflowUiSmoke
```
Kết quả tổng hợp: **BUILD SUCCESSFUL in 2m 16s** (26 actionable tasks: 22 executed, 4 up-to-date).

| Task Gradle | Kết quả | Nội dung kiểm chứng |
| --- | --- | --- |
| `:server:installUnifiedServerDist` | **PASS** | Đóng gói bundle Server độc lập tại `server/build/install/unified-server/lib` |
| `:server:phase91AcceptanceSmoke` | **PASS** | TLS fail-closed ở `PRODUCTION` (từ chối plaintext, thiếu keystore, sai file, sai mật khẩu; cho phép `DEV`/`TEST`), `DbMonitor` cạn pool & trả semaphore khi `close()`/`SQLException`, giới hạn kết nối (`maxConnections=2`) và graceful shutdown giải phóng cổng |
| `:server:phase9HardeningSmoke` | **PASS** | T12 slow-handler timeout + thread isolation + reconnect; 12 client / 120 request trong `772 ms` (`155.4 req/s`, heap delta `16026 KB`); ma trận TLS (hợp lệ, plaintext, cert hết hạn CA-signed, sai hostname); `DbMonitor` proxy (slow query, commit, rollback, `SQLException`); `MonitoringEngine` ring buffer ($\le 1000$), masking, chịu lỗi đường dẫn log |
| `:server:productionReadinessSmoke` | **PASS** | Toàn bộ 20 kịch bản Socket, TLS, DB monitor, brute-force rate limit, reconnect sau restart server, không rò rỉ dữ liệu nhạy cảm |
| `:server:unifiedSocketSmoke` | **PASS** | `PING`, `LOGIN`, multi-client, RBAC, unsupported action, idempotency, invalid framing, admin kick |
| `:server:apiSmoke` | **PASS** | Luồng REST đăng nhập/RBAC, tạo-duyệt-mở đợt, xét điều kiện, nộp hồ sơ, phân công GVHD |
| `:server:courseGradeSmoke` | **PASS** | Nhập/tính/duyệt/công bố điểm học phần |
| `:server:academicManagementSmoke` | **PASS** | CRUD đơn vị học vụ, đơn vị thực tập, tài khoản, hồ sơ sinh viên |
| `:server:lopSmoke` | **PASS** | API lớp học phần CUO-02 |
| `:server:lopHocPhanSmoke` | **PASS** | CRUD học kỳ, học phần, khoa |
| `:server:lopSinhVienSmoke` | **PASS** | Danh sách & đăng ký sinh viên vào lớp CUO-03 |
| `:server:trackingSmoke` | **PASS** | Theo dõi, nhật ký, chuyên cần, phiếu điểm |
| `:server:duyetCongBoSmoke` | **PASS** | Duyệt và công bố điểm |
| `:server:vanbanSmoke` | **PASS** | Văn bản & ký 3 bên qua `DocumentSocketServer` |
| `:server:nhapDiemSmoke` | **PASS** | Nhập điểm qua `GradeSocketServer` (53 assertions) |
| `:server:rmiSmoke` | **PASS** | Giao thức RMI cũ |
| `:client:nhapDiemUiSmoke` | **PASS** | Swing UI nhập điểm (20 assertions) |
| `:client:workflowUiSmoke` | **PASS** | Swing UI quy trình 15 vai trò |

---

## 4. Những rủi ro còn tồn tại

1. **4 cửa sổ Client phụ vẫn dùng HTTP REST (`/api/...`):** `AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `WorkflowWindow` chưa chuyển sang `UnifiedSocketClient` (được giữ nguyên theo phạm vi Phase 9.1).
2. **Chưa có bài test tích hợp MySQL 8 thật tại local:** Môi trường Windows hiện tại chưa cài MySQL server nên phần `Mysql*Store` và `DbMonitor` chỉ mới kiểm chứng qua JDBC proxy và lỗi kết nối từ chối, chưa chạy trên MySQL daemon thật.
3. **Kênh `RmiEndpoint` và REST cũ vẫn chạy song song:** Khi triển khai VPS chỉ chạy `UnifiedServerMain`, cần đảm bảo không mở cổng 8080/1099 ra Internet nếu chưa có nhu cầu.

---

## 5. Những việc bắt buộc phải kiểm tra trên VPS thật

1. Cài đặt Java 17 và MySQL 8.0+ (`bind-address = 127.0.0.1`), chạy các script SQL trong `database/`.
2. Tạo `/etc/thuctap/keystore.p12` (Let's Encrypt hoặc CA nội bộ) và `/etc/thuctap/server.env` với mật khẩu thật (`chmod 600`).
3. Cài đặt `deployment/systemd/thuctap-server.service`, `deployment/systemd/thuctap-logrotate` và chạy `deployment/firewall/ufw-rules.sh`.
4. Kiểm thử khởi động `systemctl start thuctap-server`, kiểm tra `reboot` VPS dịch vụ tự chạy lại, kiểm thử `backup-mysql.sh` và `restore-mysql.sh` vào DB thử nghiệm.
5. Kiểm thử kết nối TLS thực tế từ máy Client khác mạng Internet tới VPS.

---

## 6. Kết luận nghiệm thu Server

**ĐẠT ĐIỀU KIỆN CHUYỂN SANG GIAI ĐOẠN NÂNG CẤP CLIENT.**

Phần Server (`UnifiedServerMain`, `UnifiedSocketServer`, `RequestDispatcher`, `DbMonitor`, `MonitoringEngine`, `ServerControlCenterFrame`, cấu hình TLS fail-closed và bộ deployment) đã hoàn thiện, đồng nhất JDBC monitoring, giữ nguyên 100% các nghiệp vụ và smoke test hiện hữu, sẵn sàng làm nền ổn định cho giai đoạn chuyển đổi các cửa sổ Client còn lại. (Việc xác nhận trên hạ tầng VPS/MySQL thật vẫn bắt buộc thực hiện theo mục 5 trước khi phát hành cho người dùng cuối).
