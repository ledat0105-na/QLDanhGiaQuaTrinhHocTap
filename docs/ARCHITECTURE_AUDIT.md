# ARCHITECTURE AUDIT — QLDanhGiaQuaTrinhHocTap (Giai đoạn 1)

Ngày kiểm tra: 2026-12-05 (nhánh `hailn`).

---

## 1. Kiến trúc thực tế hiện tại

### 1.1. Cấu trúc Gradle Multi-Module
Root project: `quan-ly-thuc-tap-rmi` (`settings.gradle`), Java 17 (`options.release = 17`), Gradle 8.8.

| Module | Vai trò thực tế | Dependencies chính |
| --- | --- | --- |
| `common` | Interface RMI (`InternshipRemote`), DTOs/Records (`DocumentTypes`, `GradeTypes`), Exceptions (`BusinessException`, `ConflictException`), và 2 Socket client (`DocumentSocketClient`, `GradeSocketClient`) | `java-library` (chỉ JDK 17) |
| `client` | Giao diện Java Swing (`ClientMain`, `InternshipView`, `ClientController`, `AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `WorkflowWindow`, `DocumentClientMain`, `GradeClientMain`) | `:common`, `jackson-databind:2.19.4` |
| `server` | Spring Boot 3.5.8 Web + RMI + 2 TCP Socket Server độc lập + JDBC MySQL / Demo in-memory | `:common`, `spring-boot-starter-web`, `jbcrypt:0.4`, `mysql-connector-j` |

### 1.2. Các kênh giao tiếp mạng hiện hữu (Đa giao thức phân mảnh)
Hiện tại dự án **không** chạy trên một Unified Socket Gateway mà đang phân mảnh thành **4 cơ chế giao tiếp khác nhau**:

1. **Java RMI (`RmiEndpoint`, cổng `1099` / `1100`):**
   - Khởi tạo bởi `ThucTapApplication` qua `@Bean RmiEndpoint`.
   - Bind cứng loopback `127.0.0.1` (`LoopbackSockets`, `java.rmi.server.hostname=127.0.0.1`).
   - Có `ObjectInputFilter` giới hạn depth/bytes/class cho `InternshipRemote`.
   - Được `ClientMain` / `ClientController` gọi cho: đăng nhập, hồ sơ thực tập, đợt thực tập, xét điều kiện.
2. **Spring Boot REST/Web HTTP (`ThucTapApplication`, cổng `8080`):**
   - Chứa **13 `@RestController` + 1 `@RestControllerAdvice`**:
     - `AuthApiController` (`/api/auth`)
     - `AcademicCatalogController` (`/api`)
     - `AcademicManagementController` (`/api/hoc-vu`)
     - `ClassRosterController` (`/api/lop-hoc-phan/{id}/sinh-vien`)
     - `CourseClassController` (`/api`)
     - `CourseGradeApiController` (`/api`)
     - `DocumentApiController` (`/api/van-ban`)
     - `PublicContentApiController` (`/api`)
     - `WorkflowApiController` (`/api`)
     - `WorkflowEvidenceController` (`/api/minh-chung`)
     - `WorkflowProcessController` (`/api/quy-trinh`)
     - `GradeApprovalController` (`/api/duyet-cong-bo`)
     - `TrackingApiController` (`/api/tracking`)
   - Được dùng bởi cả Web UI (`server/src/main/resources/static/...`) và **chính Swing Client** (`AcademicCatalogApi`, `WorkflowWindow` qua `java.net.http.HttpClient`).
3. **TCP Socket Server 1 — Văn bản (`DocumentSocketServer` / `DocumentServerMain`, cổng `9090`):**
   - Entry point riêng (`:server:vanbanServer`), không khởi động Spring/RMI.
   - Client riêng: `DocumentClientMain` -> `DocumentSocketClient`.
   - Protocol riêng: magic `0x56423031` (`VB01`), request gồm `action`, `token`, `count`, `fields[]` (UTF-8 length-prefixed); response trả về qua `ObjectOutputStream(DocumentTypes.Reply)` (Java serialization kèm `ObjectInputFilter`).
4. **TCP Socket Server 2 — Nhập điểm (`GradeSocketServer` / `GradeServerMain`, cổng `9091`):**
   - Entry point riêng (`:server:nhapDiemServer`), không khởi động Spring/RMI.
   - Client riêng: `GradeClientMain` -> `GradeSocketClient`.
   - Protocol riêng: magic `0x48414931` (`HAI1`), cấu trúc tương tự `VB01` nhưng khác magic và khác `Reply` (`GradeTypes.Reply`), một số field nhúng JSON (`CONFIGURE`, `SAVE`).

### 1.3. Trả lời các câu hỏi kiểm tra đặc biệt

| Tiêu chí kiểm tra | Thực tế trong source code |
| --- | --- |
| **Có bao nhiêu Socket Server?** | Có **2** TCP `ServerSocket` riêng biệt (`DocumentSocketServer`, `GradeSocketServer`) chạy ở 2 process/main khác nhau, chưa tính `RmiEndpoint` (`LoopbackSockets`) và Tomcat HTTP (`8080`). |
| **Các Socket Server có dùng chung protocol không?** | **Không.** `DocumentSocketServer` dùng magic `0x56423031` (`VB01`) + `DocumentTypes.Reply`; `GradeSocketServer` dùng magic `0x48414931` (`HAI1`) + `GradeTypes.Reply`. Thiếu `requestId`, thiếu version negotiation chuẩn, response vẫn dùng `ObjectOutputStream` (Java native serialization). |
| **Có cơ chế quản lý `ClientSession` không?** | Chỉ có `ConcurrentHashMap<String, Login>` (token -> `accountId`, `expiresAt` 2 giờ) bên trong `InternshipController`. **Không** theo dõi kết nối TCP, IP, thời điểm hoạt động gần nhất, trạng thái online/offline, hay ngắt kết nối chủ động. |
| **Có xử lý nhiều Client đồng thời không?** | Có mức cơ bản: `DocumentSocketServer` và `GradeSocketServer` dùng `ThreadPoolExecutor(4, 8, 30s, ArrayBlockingQueue(32))` với mô hình 1 connection = 1 request rồi đóng (`try (socket)`). |
| **Có phân quyền tại Server không?** | **Có.** `InternshipController`, `DocumentService`, `GradeService` và các REST controller đều kiểm tra `actor` từ `token` và `requireRole(...)` / phạm vi Khoa. |
| **Có kiểm tra dữ liệu đầu vào không?** | **Có mức cơ bản:** `Passwords` kiểm tra độ dài 8–72 bytes; Socket đọc độ dài chuỗi tối đa `200000` bytes, tối đa 8 fields; `InternshipController` kiểm tra `field(...)` và độ dài. Tuy nhiên chưa có rate limit/anti-brute-force đăng nhập, chưa có idempotency/chống duplicate request. |
| **Có cơ chế xử lý Client mất kết nối không?** | Có `socket.setSoTimeout(10000)` trên server và `15000` trên client, catch `IOException` và đóng socket. **Chưa** có persistent connection, heartbeat, reconnect tự động, hay tracking trạng thái mất kết nối. |
| **Có thể triển khai trên Linux VPS không?** | **Chưa sẵn sàng cho production Internet:** không có TLS, RMI khóa cứng `127.0.0.1`, các client mặc định `127.0.0.1` / `http://127.0.0.1:8080`, thiếu cấu hình môi trường client ngoài code, thiếu systemd/firewall/backup scripts, và Database không có connection pool (`DriverManager.getConnection` mỗi query trong `MysqlStore`). |

---

## 2. Các vấn đề phát hiện (Issues & Risks)

1. **Vi phạm định hướng kiến trúc tập trung:**
   - `ClientMain` dùng **RMI** + **HTTP REST** (`AcademicCatalogApi`, `WorkflowWindow`), hoàn toàn chưa dùng TCP Socket.
   - Có tới **3 ứng dụng Swing riêng lẻ** (`ClientMain`, `DocumentClientMain`, `GradeClientMain`) kết nối tới 3 cổng khác nhau (`1099`/`8080`, `9090`, `9091`).
2. **Bảo mật qua Internet chưa đạt:**
   - `DocumentSocketServer` và `GradeSocketServer` truyền plaintext TCP (không TLS), gửi username/password dạng clear text trên dây mạng nếu ra Internet.
   - Response vẫn dùng `ObjectOutputStream` / `ObjectInputStream` (Java native serialization) thay vì JSON/structured framing thuần.
   - Chưa có chống brute-force đăng nhập (rate limiting / account lockout tạm thời).
   - `RmiEndpoint` chỉ bind `127.0.0.1`, không phù hợp qua Internet/NAT.
3. **Thiếu hoàn toàn hệ thống giám sát & quản trị (Monitoring & Server Control Center):**
   - Không có `MonitoringEngine` ghi nhận event (`CLIENT_CONNECTED`, `DATABASE_QUERY`, `SERVER_ERROR`, `SECURITY_EVENT`, ...).
   - Không có JDBC/Repository wrapper để đo thời gian truy vấn, số dòng ảnh hưởng, commit/rollback, slow query.
   - Không có giao diện Swing Server Control Center (Client Activity Monitor, Database Monitor, Error Center).
4. **Hiệu năng & Độ tin cậy Database:**
   - `MysqlStore` và các `Mysql*Store` mở kết nối qua `DriverManager` trực tiếp; thiếu lớp DataSource tập trung để quản lý pool và hook monitoring an toàn.
5. **Hardcode `127.0.0.1` / `localhost`:**
   - Xuất hiện tại `ClientMain.java`, `DocumentClientMain.java`, `GradeClientMain.java`, `RmiEndpoint.java`, `ThucTapApplication.java`, `application.properties`, `DocumentServerMain.java`, `GradeServerMain.java`.
6. **Chưa có hạ tầng triển khai VPS (`deployment/`):**
   - Thiếu systemd service, script build tách biệt client/server, cấu hình UFW/firewall, backup/restore MySQL, log rotation và tài liệu `VPS_DEPLOYMENT_GUIDE.md`.

---

## 3. Các chức năng đang hoạt động (Baseline Verified)

Đã chạy kiểm thử thực tế trên nhánh `hailn` trước khi chỉnh sửa:
- `./gradlew.bat compileJava compileTestJava`: **BUILD SUCCESSFUL** (biên dịch thành công cả 3 module `:common`, `:server`, `:client`).
- `./gradlew.bat :server:vanbanSmoke`: **PASS** (đăng nhập, RBAC/scope, mẫu văn bản, phiên bản bất biến, ký 3 bên đồng thời, đóng dấu/phát hành/nhận lại, validation, JSON roundtrip).
- `./gradlew.bat :server:nhapDiemSmoke`: **PASS** (53 assertions cho luồng nhập/tính/duyệt điểm qua `GradeSocketServer`).
- `./gradlew.bat :server:rmiSmoke`: **PASS** (RMI đăng nhập/RBAC, Phòng Đào tạo tải danh mục, tạo đợt, gửi duyệt, Trưởng khoa duyệt, mở đăng ký, xét điều kiện).
- `./gradlew.bat :client:nhapDiemUiSmoke`: **PASS** (20 assertions cho Swing UI `GradeClientMain`).

Các nghiệp vụ cốt lõi đang chạy ổn định trên cả `DemoStore` và `MysqlStore`:
- Xác thực BCrypt (`Passwords`, cost 12) + phân quyền theo vai trò & phạm vi Khoa (`vai_tro_theo_pham_vi`).
- Quản lý đợt thực tập, xét điều kiện, nộp hồ sơ, duyệt hồ sơ, bàn giao luồng (`WorkflowProcessService`, `WorkflowPipeline`).
- Quản lý danh mục học vụ, lớp học phần (`CUO-02`), danh sách sinh viên (`CUO-03`), nhập/duyệt/công bố điểm (`CourseGradeService`, `GradeService`, `GradeApprovalController`).
- Quản lý văn bản & ký 3 bên (`DocumentService`, `DocumentRepository`).
- Theo dõi đánh giá (`TrackingApiController`, `MysqlTrackingDao`).

---

## 4. Các chức năng có nguy cơ bị ảnh hưởng khi chuyển đổi

1. **Các `@RestController` và Web UI (`static/`):** Nếu tắt hoặc xóa Spring Boot Web quá sớm sẽ làm gãy Web UI và các smoke test HTTP (`apiSmoke`, `courseGradeSmoke`, `lopSmoke`, `lopHocPhanSmoke`, `lopSinhVienSmoke`, `trackingSmoke`, `duyetCongBoSmoke`, `academicManagementSmoke`).
2. **`ClientMain` (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `WorkflowWindow`):** Đang phụ thuộc trực tiếp vào RMI (`InternshipController`) và HTTP (`AcademicCatalogApi`, `WorkflowWindow`). Phải chuyển sang gọi qua Unified Socket Client trước khi vô hiệu hóa/gỡ bỏ RMI hoặc HTTP ở client.
3. **`DocumentClientMain` & `GradeClientMain`:** Đang dùng `DocumentSocketClient` (`VB01`) và `GradeSocketClient` (`HAI1`). Cần giữ tương thích hoặc nâng cấp đồng bộ với Unified Socket Gateway để không làm hỏng `:server:vanbanSmoke` và `:server:nhapDiemSmoke`.

---

## 5. Kiến trúc đề xuất

```text
JAVA SWING CLIENT (ClientMain + Document + Grade + Config ngoài code)
        │
        │  TCP / TLS 1.3 (Length-prefixed JSON Envelope v1)
        ▼
UNIFIED SOCKET GATEWAY (ServerSocket / SSLServerSocket, 1 cổng duy nhất)
        ├── Session & Connection Registry (ClientSession, IP, Heartbeat, Kick)
        ├── Security Guard (TLS, Rate Limit, Packet Limit, Idempotency)
        ├── Monitoring Engine (Bounded Async Event Queue -> Ring Buffer + Log File)
        ▼
REQUEST DISPATCHER (Action Router + RBAC/Scope Enforcement)
        ▼
BUSINESS SERVICE LAYER (Tái sử dụng 100% Service & Controller hiện có)
        ▼
REPOSITORY / JDBC MONITOR WRAPPER (Instrumented DataSource / SqlMonitor)
        ▼
MYSQL DATABASE (Bind nội bộ 127.0.0.1 / Private Network)

[SONG SONG TRÊN SERVER]: Server Control Center (Java Swing Dark Dashboard)
  ├── Trang 1: Client Activity Monitor (Online/Offline, Session, Kick)
  ├── Trang 2: Database Monitor (Query count, Slow query, Commit/Rollback)
  └── Trang 3: Error Center (INFO/WARN/ERROR/CRITICAL, Filter, Stack Trace)
```

---

## 6. Kế hoạch chuyển đổi an toàn (Theo từng giai đoạn)

1. **Giai đoạn 2 — Thiết kế & Xây dựng Unified Socket Gateway + Protocol v1 (`common` & `server`):**
   - Định nghĩa protocol JSON có `requestId`, `protocolVersion`, `action`, `sessionToken`, `payload` và response `requestId`, `success`, `errorCode`, `message`, `payload` với 4-byte length-prefix framing (không dùng Java native serialization).
   - Xây dựng `UnifiedSocketServer` + `RequestDispatcher` + `ClientSessionManager` + chống duplicate request (idempotency cache cho write actions).
   - **Không xóa** `DocumentSocketServer`, `GradeSocketServer`, `RmiEndpoint`, hay REST Controllers ở bước này để giữ nguyên toàn bộ smoke test cũ.
2. **Giai đoạn 3 — Bảo mật Internet (TCP over TLS + Brute-force Protection):**
   - Hỗ trợ `SSLServerSocket` / `SSLSocket` (TLS 1.2/1.3) với keystore/truststore cấu hình ngoài code, không bỏ qua kiểm tra chứng chỉ ở mode production.
   - Thêm Login Rate Limiter (chống brute-force theo IP/username), session timeout, packet size limit, masking dữ liệu nhạy cảm trong log.
3. **Giai đoạn 5 — Monitoring Engine (Nền tảng dữ liệu thật cho Dashboard):**
   - Xây dựng `MonitoringEngine` thread-safe với `ArrayBlockingQueue` giới hạn kích thước, worker bất đồng bộ, ring buffer trong RAM + ghi file có rotation, không làm nghẽn socket/DB.
   - Tích hợp `MonitoredDataSource` / JDBC interceptor tại tầng Repository/SQL (ẩn tham số nhạy cảm).
4. **Giai đoạn 4 — Server Control Center (Java Swing Dark Dashboard):**
   - Xây dựng giao diện quản trị Dark Dashboard hiện đại với Sidebar, Top Navigation, Cards thống kê, Charts, Data Tables, Search/Filter và 3 trang bắt buộc: **Client Activity Monitor**, **Database Monitor**, **Error Center**.
5. **Giai đoạn 6 — Nâng cấp Client kết nối Internet & Cấu hình ngoài source code:**
   - Tạo `ClientConfig` đọc file `.properties` / env bên ngoài (`DEVELOPMENT`, `TEST`, `PRODUCTION`), không hardcode `localhost`.
   - Tích hợp `UnifiedSocketClient` vào `ClientMain` (thay thế dần RMI/HTTP ở client bằng `SwingWorker` + trạng thái kết nối + reconnect có giới hạn + chống gửi trùng).
6. **Giai đoạn 7 — Triển khai Linux VPS:**
   - Tạo thư mục `deployment/` (`linux/`, `systemd/`, `firewall/`, `backup/`, `scripts/`), cấu hình Gradle build jar độc lập cho Server và Client, viết `docs/VPS_DEPLOYMENT_GUIDE.md`.
7. **Giai đoạn 8 — Kiểm thử toàn diện & Báo cáo:**
   - Chạy lại toàn bộ smoke tests cũ + bộ kiểm thử mới cho 20 kịch bản (đa client, TLS, mất kết nối, reconnect, lỗi SQL, timeout, packet lỗi, phân quyền, monitoring thật) và lập `docs/TEST_REPORT.md`.

---

## 7. Danh sách file dự kiến thay đổi / tạo mới

- **Tài liệu & Triển khai:**
  - `docs/ARCHITECTURE_AUDIT.md` (đã tạo)
  - `docs/VPS_DEPLOYMENT_GUIDE.md`
  - `docs/TEST_REPORT.md`
  - `deployment/systemd/...`, `deployment/firewall/...`, `deployment/backup/...`, `deployment/scripts/...`
- **Module `common`:**
  - `common/build.gradle` (thêm `jackson-databind` nếu cần cho protocol JSON dùng chung, hoặc giữ gọn nhẹ)
  - `common/src/main/java/vn/quanlythuctap/api/socket/ProtocolEnvelope.java` (Request/Response/ErrorCode)
  - `common/src/main/java/vn/quanlythuctap/api/socket/UnifiedSocketClient.java` (TCP/TLS client, framing, timeout, reconnect, requestId)
  - `common/src/main/java/vn/quanlythuctap/client/ClientConfig.java` (hoặc đặt ở `client`)
- **Module `server`:**
  - `server/src/main/java/vn/quanlythuctap/server/monitoring/MonitoringEngine.java`, `MonitoringEvent.java`, `DbMonitor.java`, `ErrorCenterService.java`
  - `server/src/main/java/vn/quanlythuctap/server/socket/UnifiedSocketServer.java`, `ClientSessionManager.java`, `RequestDispatcher.java`, `LoginRateLimiter.java`, `TlsContextFactory.java`
  - `server/src/main/java/vn/quanlythuctap/server/ServerControlCenterMain.java` & gói `ui/` (Dark Dashboard 3 trang)
  - Tích hợp `DbMonitor` vào các `Mysql*Store` / `DocumentRepository` / `GradeRepository`
- **Module `client`:**
  - `client/src/main/java/vn/quanlythuctap/client/ClientConfig.java` + file mẫu `config/client.properties.example`
  - Cập nhật `ClientMain.java`, `ClientController.java`, `AcademicCatalogApi.java`, `WorkflowWindow.java` để chạy qua `UnifiedSocketClient` và hiển thị trạng thái kết nối.
