# BÁO CÁO ĐO TẢI & ĐỒNG THỜI — QLDanhGiaQuaTrinhHocTap

## Phần I — Đo tải thực tế qua Docker Compose (MySQL 8.0.40 + Unified TLS Socket 9443)

- **Ngày đo thực tế:** 2026-12-08 (Windows local + Docker Desktop 29.8.1, `docker compose` gồm `mysql:8.0.40` và `qldanhgiaquatrinhhoctap-app` chạy `UnifiedServerMain` với `TLS_ENABLED=true`, `FLYWAY_DEMO_SEED=true`, chứng chỉ PKCS12 tự ký tạm thời).
- **Công cụ đo:** `server/src/test/java/vn/quanlythuctap/server/SocketLoadBenchMain.java`.
- **Kịch bản mỗi kết nối đồng thời:** mở kết nối TLS mới tới `127.0.0.1:9443` → thực hiện tuần tự 4 thao tác thật (`LOGIN` có xác thực mật khẩu + lưu phiên vào MySQL `phien_dang_nhap`, `DOSSIERS` đọc CSDL, `ME` xác thực phiên, `EMAIL_PREF_SET` ghi trạng thái).

### 1. Bảng kết quả đo thực tế (10 / 50 / 100 kết nối đồng thời)

| Mức đồng thời | Tổng request | Thành công | Lỗi | Tỉ lệ lỗi | Tổng thời gian | Thông lượng (req/s) | p50 (ms) | p95 (ms) | Max (ms) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **10** | 40 | 40 | 0 | **0.00%** | 2,100 ms | 19.0 | 242 ms | 1,604 ms | 1,632 ms |
| **50** | 200 | 200 | 0 | **0.00%** | 5,104 ms | 39.2 | 298 ms | 4,235 ms | 4,711 ms |
| **100** | 400 | 400 | 0 | **0.00%** | 8,885 ms | 45.0 | 330 ms | 7,426 ms | 8,425 ms |

### 2. Chỉ số vận hành & tài nguyên sau 3 mức tải (`OPS_METRICS` + `docker stats`)

- **Từ `OPS_METRICS` (qua socket 9443, tài khoản `demo_admin`):**
  - `totalRequests = 642`, `failedRequests = 0`
  - `totalDbQueries = 1986`, `successDbQueries = 1986`, `failedDbQueries = 0`, `slowDbQueries = 0`
  - `totalErrors = 0`, `securityEvents = 0`, `droppedEvents = 0`
  - `jvmMemoryUsedMb = 134 MB / 932 MB`
- **Từ `docker stats --no-stream`:**
  - `qldanhgiaquatrinhhoctap-app-1`: RAM `313.5 MiB / 3.64 GiB (8.41%)`, CPU `15.81%`, PIDs `65`
  - `qldanhgiaquatrinhhoctap-mysql-1`: RAM `432.7 MiB / 3.64 GiB (11.61%)`, CPU `0.78%`, PIDs `47`

### 3. Phân tích điểm nghẽn & khuyến nghị

- **Độ tin cậy:** 100% request thành công (`0/640` lỗi) ở cả 100 kết nối TLS đồng thời, không rớt sự kiện giám sát (`droppedEvents = 0`), không có truy vấn chậm (`slowDbQueries = 0`).
- **Điểm nghẽn quan sát được ở p95 (7.4s tại 100 kết nối đồng thời):** p50 vẫn rất thấp (`330 ms`), nhưng p95 tăng theo mức đồng thời chủ yếu do 100 luồng `LOGIN` đồng thời cùng thực hiện TLS handshake + băm mật khẩu (BCrypt/PBKDF2 tiêu tốn CPU) và mở kết nối JDBC trực tiếp qua `DriverManager.getConnection(...)`.
- **Khuyến nghị cho giai đoạn tối ưu kế tiếp:** bổ sung connection pool (HikariCP) cho `MysqlStore` và `JdbcSessionStore` nếu dự kiến có trên 100 người dùng đăng nhập cùng một giây.

---

## Phụ lục — Báo cáo đo tải cũ (Phase 9, DemoStore in-memory, giữ nguyên để đối chiếu)

Ngày đo thực tế: 2026-12-05 (Windows local, JDK 17.0.21, DemoStore in-memory)

### 1. Kết quả đo tải đa Client (`:server:phase9HardeningSmoke`)

- **Cấu hình bài test:** 12 client đồng thời (6 `sv01`, 6 `demo_pdt`), mỗi client thực hiện 10 vòng lặp nghiệp vụ (`DOSSIERS` + kiểm tra chặn trái quyền `PLAN_ROUNDS` cho sinh viên; `PLAN_ROUNDS` cho PĐT) = **120 request hợp lệ** + các request kiểm tra RBAC.
- **Thời gian thực thi đo được:** `733 ms`
- **Thông lượng đo được:** `163.7 req/s`
- **Biến thiên bộ nhớ Heap JVM đo được:** `15213 KB` (~14.8 MB trong quá trình cấp phát đối tượng ban đầu).
- **Tính cô lập & chính xác:**
  - `120/120` request khớp chính xác `requestId` của từng client gửi đi.
  - `0` trường hợp lẫn response hoặc lẫn session giữa `sv01` và `demo_pdt`.
  - Kiểm tra idempotency (`UnifiedSocketSmoke`): gửi trùng `requestId` cho `SUBMIT_DOSSIER` chỉ tạo đúng `1` hồ sơ.

### 2. Kết quả kiểm thử Timeout & Cô lập luồng (T12)

- **Kịch bản:** Giả lập `WorkflowStore.rounds` ngủ `1500 ms` trong khi `UnifiedSocketClient` đặt `readTimeoutMs = 1000 ms`.
- **Kết quả quan sát thực tế:**
  - `slowClient` ném `SocketTimeoutException` đúng hạn mức 1000 ms.
  - `fastClient` kết nối song song gửi `PING` nhận phản hồi thành công ngay lập tức (không bị nghẽn bởi `slowClient`).
  - Sau khi hết nghẽn, `slowClient` tự động reconnect và gửi request với `requestId` mới thành công.

### 3. Kiểm thử giới hạn tài nguyên `MonitoringEngine`

- Đẩy liên tiếp `3.500` event vào `MonitoringEngine` (vượt `QUEUE_CAPACITY = 2048` và `MAX_MEMORY_EVENTS = 1000`).
- **Kết quả:** Thread gọi `publish()` không bị block; kích thước ring buffer trong RAM luôn duy trì `<= 1000` phần tử, không rò rỉ bộ nhớ.
