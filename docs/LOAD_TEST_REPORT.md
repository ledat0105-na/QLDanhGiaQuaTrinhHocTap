# BÁO CÁO ĐO TẢI & PHÂN TÍCH NÚT THẮT — QLDanhGiaQuaTrinhHocTap

## Phần I — So sánh TRƯỚC / SAU tối ưu (Bước 2 → Bước 3, Docker Compose MySQL 8.0.40 + TLS 9443)

### Các thay đổi đã áp dụng ở Bước 3 (đúng 3 nút thắt đã đo)
1. **`UnifiedSocketServer`:** đổi hàng đợi `ThreadPoolExecutor` từ `ArrayBlockingQueue(128)` (core=32, max=64) sang `SynchronousQueue<>()` với `maxPoolSize = maxConnections (200)` để tối đa 200 client persistent được phục vụ ngay lập tức, loại bỏ hoàn toàn lỗi kẹt từ client thứ 33.
2. **`DbConnectionPool` (HikariCP `5.1.0`) trong `DbMonitor` + `JdbcSessionStore`:** thay thế `DriverManager.getConnection` bằng pool tái sử dụng kết nối SSL (`maximumPoolSize = 32` < MySQL `max_connections = 151`, `connectionTimeout = 5s`, `maxLifetime = 30m`, `idleTimeout = 60s`, `leakDetectionThreshold = 15s`).
3. **Giới hạn đồng thời `LOGIN` trong `RequestDispatcher`:** bổ sung semaphore giới hạn số yêu cầu xác thực BCrypt song song (`max(8, 2×CPU)`), **GIỮ NGUYÊN `BCRYPT_COST = 12`**, trả `RATE_LIMITED` + thông báo tiếng Việt rõ ràng khi quá tải.

### Bảng đối chiếu TRƯỚC / SAU (cùng kịch bản 3 lần lặp, bỏ 20% đầu làm nóng)

| Kịch bản | TRƯỚC tối ưu (Bước 2) | SAU tối ưu (Bước 3) | Mức cải thiện |
|---|---|---|---|
| **Thăm dò 40 kết nối persistent** | 32 OK / **8 timeout (20% lỗi)** | **40 OK / 0 timeout (0.00% lỗi)** | **Hết kẹt hàng đợi** |
| **30 client ĐỌC (`DOSSIERS`, 840 req/run × 3)** | 31–41 rps · p50 **393–532 ms** · p95 750–1,049 ms · p99 872–1,391 ms | **377–497 rps** · p50 **34–39 ms** · p95 **78–100 ms** · p99 **97–117 ms** · 0.00% lỗi | **~12× thông lượng, giảm 11× độ trễ** |
| **30 client GHI (`NOTIFICATIONS_READ`, 840 req/run × 3)** | 111–132 rps · p50 **159–201 ms** · p95 263–388 ms · p99 321–489 ms | **1,178–1,333 rps** · p50 **14–16 ms** · p95 **29–41 ms** · p99 **38–60 ms** · 0.00% lỗi | **~10× thông lượng, giảm 11× độ trễ** |
| **100 client ĐỌC (`DOSSIERS`, 2,800 req/run × 3)** | **68/100 timeout (7.05% lỗi)** · 47 rps · p50 363–379 ms · p95 733–827 ms | **0.00% lỗi (2,800/2,800 OK × 3)** · **617–688 rps** · p50 **89–93 ms** · p95 **238–278 ms** · p99 **318–398 ms** | **0% lỗi, ~14× thông lượng, giảm 4× p50** |
| **100 client GHI (`NOTIFICATIONS_READ`, 2,800 req/run × 3)** | **68/100 timeout (7.05% lỗi)** · 126–137 rps · p50 170–192 ms · p95 281–328 ms | **0.00% lỗi (2,800/2,800 OK × 3)** · **1,436–1,683 rps** · p50 **31–44 ms** · p95 **103–131 ms** · p99 **133–179 ms** | **0% lỗi, ~12× thông lượng, giảm 5× p50** |
| **100 người đăng nhập cùng lúc (`LOGIN` burst × 3, `BCRYPT_COST=12`)** | 12.9–14.5 rps · p50 4,512–4,843 ms · p95 6,769–7,629 ms | **19.1–19.6 rps** · p50 **3,179–3,478 ms** · p95 **5,004–5,096 ms** · 0.00% lỗi | **+40% thông lượng, giữ nguyên BCrypt cost 12** |
| **RAM container `app` / JVM Heap (`docker stats` / `OPS_METRICS`)** | **1.161 GiB** (581 MB heap) · 80,894 DB queries | **305.8 MiB** (127 MB heap) · **213,455 DB queries (`0` lỗi, `0` slow)** | **Giảm 74% RAM dù xử lý gấp 2.6× khối lượng** |
| **RAM/CPU container `mysql`** | 528.9 MiB (14.19%) · CPU 0.64% | **472.5 MiB (12.68%)** · CPU 3.27% | Ổn định, giảm RAM |

*(Lưu ý minh bạch từ `OPS_METRICS` sau tối ưu: khi hệ thống đạt 1,683 req/s với 213,455 truy vấn DB trong vài giây, bộ đệm giám sát bất đồng bộ `MonitoringEngine` chủ động drop sự kiện thừa thay vì chặn luồng xử lý — `droppedEvents = 118,069`, đúng thiết kế non-blocking bảo vệ thông lượng.)*

---

## Phần II — Chi tiết đo tải tách kịch bản & phân tích thành phần (TRƯỚC TỐI ƯU — Bước 2)

- **Ngày đo thực tế:** 2026-12-08 (Windows local + Docker Desktop 29.8.1, `docker compose` gồm `mysql:8.0.40` và `qldanhgiaquatrinhhoctap-app` chạy `UnifiedServerMain` với `TLS_ENABLED=true`, `FLYWAY_DEMO_SEED=true`).
- **Công cụ đo:** `server/src/test/java/vn/quanlythuctap/server/SocketLoadBenchMain.java`.
- **Phương pháp:**
  - Tách riêng: **đăng nhập hàng loạt (`LOGIN`)**, **đọc sau đăng nhập (`DOSSIERS`)**, **ghi CSDL sau đăng nhập (`NOTIFICATIONS_READ`)**.
  - Các kịch bản sau đăng nhập: mỗi client đăng nhập **1 lần duy nhất**, giữ kết nối TLS persistent, gửi **35 yêu cầu/kết nối**, **bỏ 20% đầu (7 yêu cầu làm nóng)**, đo **28 yêu cầu/kết nối**, lặp **3 lần độc lập**.

### 1. Đo riêng từng thành phần (Micro-profiling)

| Thành phần | Mẫu đo | p50 | p95 | p99 | Max | Ghi chú |
|---|---:|---:|---:|---:|---:|---|
| **BCrypt verify (`BCRYPT_COST = 12`, đơn luồng)** | 15 | **289 ms** | 333 ms | 333 ms | 333 ms | Thuần CPU, không được giảm cost |
| **Mở kết nối MySQL (`DriverManager.getConnection`, SSL trong mạng Docker)** | 24 | **12 ms** | 18 ms | 21 ms | 21 ms | Mở mới TCP+SSL cho từng truy vấn |
| **Truy vấn `SELECT` trên kết nối đã mở** | 24 | **1 ms** | 1 ms | 1 ms | 1 ms | Nhanh gấp **12×** so với mở kết nối |
| **Thăm dò 40 kết nối persistent tới `UnifiedSocketServer`** | 40 | 14 ms (32 mở được) | 26 ms | 521 ms | 521 ms | **32 kết nối OK, 8 kết nối bị treo/timeout (20% lỗi)** |

### 2. So sánh "100 người đăng nhập cùng lúc" vs "Người đã đăng nhập đang thao tác" (3 lần lặp)

| Kịch bản | Lần 1 (p50 / p95 / p99, rps, lỗi) | Lần 2 (p50 / p95 / p99, rps, lỗi) | Lần 3 (p50 / p95 / p99, rps, lỗi) |
|---|---|---|---|
| **A. 100 người đăng nhập cùng lúc (`LOGIN` burst)** | 4,843 / 7,629 / 7,737 ms · 12.9 rps · 0.00% | 4,626 / 6,769 / 6,861 ms · 14.5 rps · 0.00% | 4,512 / 6,959 / 7,036 ms · 14.1 rps · 0.00% |
| **B1. 30 client đã đăng nhập — ĐỌC (`DOSSIERS`, 840 req/run)** | 532 / 1,049 / 1,391 ms · 31.1 rps · 0.00% | 396 / 997 / 1,311 ms · 41.0 rps · 0.00% | 393 / 750 / 872 ms · 40.6 rps · 0.00% |
| **C1. 30 client đã đăng nhập — GHI (`NOTIFICATIONS_READ`, 840 req/run)** | 188 / 352 / 481 ms · 115.4 rps · 0.00% | 201 / 388 / 489 ms · 111.0 rps · 0.00% | 159 / 263 / 321 ms · 132.5 rps · 0.00% |
| **B2. 100 client đã đăng nhập — ĐỌC (`DOSSIERS`)** | **68/100 client timeout login (7.05% lỗi)**; 32 client còn lại: 379 / 764 / 881 ms · 46.4 rps | **68/100 timeout**; 368 / 827 / 986 ms · 47.5 rps | **68/100 timeout**; 363 / 733 / 945 ms · 47.1 rps |
| **C2. 100 client đã đăng nhập — GHI (`NOTIFICATIONS_READ`)** | **68/100 client timeout login (7.05% lỗi)**; 32 client còn lại: 170 / 281 / 354 ms · 137.1 rps | **68/100 timeout**; 175 / 295 / 344 ms · 136.8 rps | **68/100 timeout**; 192 / 328 / 387 ms · 125.6 rps |

### 3. Tài nguyên Container (`docker stats` + `OPS_METRICS` sau toàn bộ bài đo)

- `OPS_METRICS`: `totalRequests = 13,731`, `totalDbQueries = 80,894`, `slowDbQueries = 0`, `jvmMemoryUsedMb = 581 / 932 MB`, `droppedEvents = 0`.
- `qldanhgiaquatrinhhoctap-app-1`: RAM `1.161 GiB / 3.64 GiB (31.90%)`, CPU `0.17%` (sau tải), PIDs `77`.
- `qldanhgiaquatrinhhoctap-mysql-1`: RAM `528.9 MiB / 3.64 GiB (14.19%)`, CPU `0.64%` (sau tải), PIDs `46`.

### 4. Kết luận có căn cứ về 3 nút thắt thật sự

1. **Nút thắt #1 (NGHIÊM TRỌNG NHẤT — Hàng đợi luồng `UnifiedSocketServer`):**
   - `UnifiedSocketServer` khởi tạo `ThreadPoolExecutor(core=32, max=64, queue=ArrayBlockingQueue(128))`.
   - Do mỗi client Swing giữ kết nối TCP persistent, `ThreadPoolExecutor` chỉ mở rộng quá 32 luồng khi hàng đợi 128 phần tử đầy → **chỉ phục vụ tối đa đúng 32 client persistent đồng thời**; client thứ 33 → 100 (đúng **68/100 client**) bị kẹt vĩnh viễn trong hàng đợi đến khi client cũ ngắt kết nối!
2. **Nút thắt #2 (Chi phí mở kết nối DB — `DriverManager.getConnection`):**
   - Mở kết nối MySQL mới tốn **12 ms (p50) – 21 ms (p99)** trong khi câu truy vấn SQL chỉ tốn **1 ms**.
   - Với `80,894` truy vấn / `13,731` request (~5.9 kết nối DB/request), việc không có connection pool làm `DOSSIERS` mất `393–532 ms` và `NOTIFICATIONS_READ` mất `159–201 ms` ở mức 30 client.
3. **Nút thắt #3 (BCrypt cost 12 — thuần CPU theo thiết kế bảo mật):**
   - Mỗi lần kiểm tra mật khẩu tốn **289 ms CPU** → 100 người đăng nhập trong cùng 1 giây chắc chắn bão hòa CPU (`p50 ~ 4.6 s`).
   - **KHÔNG giảm `BCRYPT_COST = 12`**. Giải pháp an toàn: giới hạn số phiên `LOGIN` chạy song song bằng semaphore có giới hạn thời gian chờ và trả thông báo trạng thái rõ ràng khi quá tải, tránh làm nghẽn CPU của các người dùng đã đăng nhập.

---

## Phụ lục A — Báo cáo đo tải sơ bộ 10/50/100 (GĐ 3.3, chưa tách login/read/write)

- 10 conn (40 req): `0.00%` lỗi, `p50=242 ms`, `p95=1,604 ms`, `19.0 rps`
- 50 conn (200 req): `0.00%` lỗi, `p50=298 ms`, `p95=4,235 ms`, `39.2 rps`
- 100 conn (400 req): `0.00%` lỗi, `p50=330 ms`, `p95=7,426 ms`, `45.0 rps`
- Lý do bài đo cũ không phát hiện lỗi kẹt 32 luồng: mỗi client cũ chỉ chạy 4 request rồi **đóng socket ngay**, nên các client 33..100 trong hàng đợi lần lượt được giải phóng sau khi 32 client đầu đóng kết nối.

## Phụ lục B — Báo cáo đo tải cũ (Phase 9, DemoStore in-memory, 2026-12-05)

- `:server:phase9HardeningSmoke`: 12 client đồng thời × 10 vòng = 120 req hợp lệ trong `733 ms` (`163.7 req/s`), `0` lẫn session, `120/120` khớp `requestId`, `MonitoringEngine` đẩy 3.500 event không block và giữ RAM `<= 1000` phần tử.
