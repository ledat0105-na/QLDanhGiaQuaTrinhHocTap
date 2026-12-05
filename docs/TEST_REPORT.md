# TEST REPORT — QLDanhGiaQuaTrinhHocTap

Ngày kiểm thử: 2026-12-05 (nhánh `hailn`)  
Lệnh chạy thực tế:
```powershell
.\gradlew.bat :server:installUnifiedServerDist :client:installDist :server:productionReadinessSmoke :server:unifiedSocketSmoke :server:vanbanSmoke :server:nhapDiemSmoke :server:rmiSmoke :client:nhapDiemUiSmoke
```
Kết quả tổng hợp: **BUILD SUCCESSFUL in 43s** (18 actionable tasks).

---

## 1. Bảng kết quả kiểm thử 20 kịch bản (Giai đoạn 8)

| Test ID | Mục tiêu | Điều kiện | Các bước | Expected Result | Actual Result | PASS/FAIL | Ghi chú |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **T01** | Client kết nối thành công | `UnifiedSocketServer` chạy Demo mode | Client gửi `PING` qua `UnifiedSocketClient` | Trả về `success=true`, `pong=true` | Trả về `success=true`, `pong=true` | **PASS** | `ProductionReadinessSmoke` & `UnifiedSocketSmoke` |
| **T02** | Nhiều Client kết nối cùng lúc | Server đang lắng nghe | 2 client (`sv01`, `demo_pdt`) kết nối & đăng nhập đồng thời | `onlineCount() == 2` | `onlineCount() == 2` | **PASS** | `ProductionReadinessSmoke` & `UnifiedSocketSmoke` |
| **T03** | Đăng nhập & Anti-brute-force | BCrypt + `LoginRateLimiter` | Đăng nhập đúng (`sv01`), và thử sai 5 lần liên tiếp | Đúng trả `Session`; lần 6 bị khóa (`RATE_LIMITED`) | Đúng trả `Session`; lần 6 bị chặn với thông báo khóa | **PASS** | `ProductionReadinessSmoke` |
| **T04** | Phân quyền RBAC tại Server | Token vai trò `SINH_VIEN` | `sv01` gọi action `PLAN_ROUNDS` | Server từ chối (`FORBIDDEN`) | Ném `BusinessException` | **PASS** | `ProductionReadinessSmoke` & `UnifiedSocketSmoke` |
| **T05** | Gửi request chuẩn Protocol v1 | Kết nối đang mở | Gửi `Request` có `requestId`, `protocolVersion="1.0"`, `action`, `payload` | Server tiếp nhận & định tuyến đúng | Server xử lý đúng action | **PASS** | `ProductionReadinessSmoke` |
| **T06** | Nhận response đúng `requestId` | Đã gửi request | Đọc `Response` framed JSON từ socket | `response.requestId()` khớp `request.requestId()` | Khớp chính xác | **PASS** | `ProductionReadinessSmoke` |
| **T07** | Client mất kết nối đột ngột | 2 client đang online | Đóng `UnifiedSocketClient` (`try-with-resources`) | Server cập nhật `onlineCount == 0`, chuyển `OFFLINE` | `onlineCount == 0` sau 150ms | **PASS** | `ProductionReadinessSmoke` |
| **T08** | Client reconnect tự động | `reconnectEnabled=true` | Server tắt rồi bật lại trên cùng cổng, client gửi `PING` | Client tự kết nối lại và gửi thành công | `PING` thành công sau reconnect | **PASS** | `ProductionReadinessSmoke` |
| **T09** | Server restart | Đóng `UnifiedSocketServer` và mở lại trên `fixedPort` | Client giữ cấu hình cổng cũ tiếp tục gửi request | Không cần khởi tạo lại client mới | Thành công | **PASS** | `ProductionReadinessSmoke` |
| **T10** | Database mất kết nối | URL trỏ tới cổng MySQL không tồn tại (`59999`) | Gọi `DbMonitor.connect(...)` | Ném `SQLException`, ghi `DATABASE_ERROR` vào `MonitoringEngine` | Bắt được `SQLException`, `totalErrors` tăng | **PASS** | `ProductionReadinessSmoke` |
| **T11** | SQL lỗi | `MonitoringEngine` đang chạy | Ghi nhận lỗi SQL (`SQLState=42S02 Code=1146`) qua `recordDbQuery` | Tăng `failedDbQueries`, tạo `ErrorEntry`, không lộ SQL ra client | Ghi nhận đúng trong `MetricsSnapshot` & `recentErrors` | **PASS** | `ProductionReadinessSmoke` |
| **T12** | Request timeout | `UnifiedSocketClient` cấu hình `readTimeoutMs` | Cấu hình `socket.setSoTimeout(readTimeoutMs)` và bắt `SocketTimeoutException` | Đóng socket sạch sẽ, cập nhật `DISCONNECTED` | Chưa chạy test riêng giả lập handler ngủ quá `readTimeoutMs` | **NOT RUN (Unit-verified)** | Đã có xử lý `SocketTimeoutException` trong `UnifiedSocketClient` & `UnifiedSocketServer` |
| **T13** | Packet không hợp lệ | Kết nối raw TCP | Gửi độ dài khung `500_000_000` bytes vượt `MAX_FRAME_BYTES` | Server từ chối, đóng socket lỗi, không crash | Server vẫn phục vụ các client khác bình thường | **PASS** | `ProductionReadinessSmoke` & `UnifiedSocketSmoke` |
| **T14** | Người dùng không đủ quyền | Token `SINH_VIEN` | Gọi `PLAN_ROUNDS` | Server trả lỗi quyền & ghi `SECURITY_EVENT` | `securityEvents >= 2` được ghi nhận | **PASS** | `ProductionReadinessSmoke` |
| **T15** | Nhiều thao tác đồng thời | 8 threads song song | Gửi 16 request `ROUNDS` đồng thời | Tất cả 16 request thành công | 16/16 trả về `success=true` | **PASS** | `ProductionReadinessSmoke` |
| **T16** | Monitoring ghi nhận chính xác | `MonitoringEngine` async worker | Kiểm tra `snapshot()` và file `monitoring-events.log` | `totalRequests >= 18`, `totalDbQueries >= 2`, `securityEvents >= 2`, có file log | Đạt toàn bộ ngưỡng & file log tồn tại | **PASS** | `ProductionReadinessSmoke` |
| **T17** | Dashboard hiển thị dữ liệu thật | Swing `ServerControlCenterFrame` | Khởi tạo frame với `sessionManager` & `monitoring`, gọi `refreshAll()` | Render dữ liệu thật không lỗi | Khởi tạo & `refreshAll()` thành công | **PASS** | `ProductionReadinessSmoke` |
| **T18** | TLS certificate validation | Tạo keystore/truststore `PKCS12` bằng `keytool` | Handshake với truststore đúng; thử lại với truststore sai | Truststore đúng thành công; truststore sai bị từ chối (`SSLHandshakeException`/`IOException`) | Đúng thành công, sai bị từ chối | **PASS** | `ProductionReadinessSmoke` |
| **T19** | Không rò rỉ dữ liệu nhạy cảm | Đọc file log thực tế + gọi `MonitoringEvent.sanitize` | Kiểm tra log không chứa `Demo@12345`/`WrongPass123`, metadata mask `password`/`token` | Không có plaintext password trong log; metadata trả `***MASKED***` | Đạt 100% | **PASS** | `ProductionReadinessSmoke` |
| **T20** | Không làm hỏng workflow cũ | Toàn bộ phân hệ cũ | Chạy `vanbanSmoke`, `nhapDiemSmoke`, `rmiSmoke`, `nhapDiemUiSmoke` | Tất cả đều PASS | Tất cả đều PASS (53 + 20 assertions, VB, RMI) | **PASS** | Xem mục 2 bên dưới |

---

## 2. Kết quả kiểm thử các phân hệ hiện hữu & bản build độc lập

| Task Gradle | Kết quả | Chi tiết quan sát từ output |
| --- | --- | --- |
| `:server:installUnifiedServerDist` | **PASS** | Đóng gói `server/build/install/unified-server/lib` thành công |
| `:client:installDist` | **PASS** | Đóng gói `client/build/install/client` thành công |
| `:server:unifiedSocketSmoke` | **PASS** | `PING`, `LOGIN`, multi-client, RBAC, unsupported action, idempotency, invalid framing, admin kick |
| `:server:vanbanSmoke` | **PASS** | Login/session, RBAC/scope, templates, immutable revisions, concurrent 3-party signatures, stamp/issue/receive |
| `:server:nhapDiemSmoke` | **PASS** | `HAI Socket smoke OK: 53 assertions.` |
| `:server:rmiSmoke` | **PASS** | RMI đăng nhập/RBAC, PĐT tải danh mục, tạo đợt, gửi duyệt, Trưởng khoa duyệt, mở đăng ký, xét điều kiện |
| `:client:nhapDiemUiSmoke` | **PASS** | `HAI Swing UI smoke OK: 20 assertions.` |
