# BÁO CÁO ĐO TẢI & PHÂN TÍCH NÚT THẮT — QLDanhGiaQuaTrinhHocTap

> **HẠN CHẾ BẮT BUỘC LƯU Ý (Môi trường đo):** Máy phát tải (`SocketLoadBenchMain`) và cụm server (`docker compose`: `app` + `mysql:8.0.40`) chạy **chung trên cùng một máy Windows / Docker Desktop** (chia sẻ CPU, RAM và loopback/bridge mạng). Do đó, mọi số liệu trong báo cáo này **CHỈ dùng để so sánh tương đối trước/sau khi sửa mã**, **KHÔNG** dùng để cam kết sức chịu tải hay số lượng người dùng đồng thời trên môi trường production thật.

---

## Phần I — Đo tải có kiểm soát sau khi hợp nhất HikariCP + Sửa Socket Pool + Khóa cấu hình JVM (10 / 50 / 100 kết nối persistent)

- **Ngày đo thực tế:** 2026-12-08 (Docker Desktop 29.8.1, `mysql:8.0.40` + `qldanhgiaquatrinhhoctap-app`, `TLS_ENABLED=true`, `FLYWAY_DEMO_SEED=true`).
- **Cấu hình JVM cố định trong `Dockerfile`:** `JAVA_TOOL_OPTIONS="-Xms256m -Xmx512m"`.
- **Cấu hình server lúc đo:** `maxConnections = 200`, `maxConnectionsPerIp = 120`, `preAuthReadTimeoutMs = 10,000 ms`, `HikariCP maximumPoolSize = 32` (`connectionTimeout = 5s`, `maxLifetime = 30m`, `leakDetectionThreshold = 15s`), `LOGIN_QUEUE_TIMEOUT_MS = 5,000 ms`, `BCRYPT_COST = 12` (giữ nguyên).
- **Kịch bản:** Mỗi mức đồng thời **10 / 50 / 100** kết nối persistent chạy **35 yêu cầu/kết nối**, **bỏ 20% đầu (7 yêu cầu làm nóng)**, đo **28 yêu cầu/kết nối**, lặp **3 lần độc lập**.

### 1. Kết quả đo thực tế (10 / 50 / 100 kết nối persistent & 100 `LOGIN` burst)

| Kịch bản | Lần 1 (p50 / p95 / p99 · rps · lỗi) | Lần 2 (p50 / p95 / p99 · rps · lỗi) | Lần 3 (p50 / p95 / p99 · rps · lỗi) |
|---|---|---|---|
| **Thăm dò 40 kết nối persistent** | **40/40 OK (0.00% lỗi)** · p50 17 ms · p95 27 ms | — | — |
| **100 người đăng nhập cùng lúc (`LOGIN` burst, cost 12)** | 3,682 / 5,795 / 5,996 ms · 16.6 rps · 0.00% | 3,815 / 5,692 / 5,781 ms · 17.2 rps · 0.00% | 3,405 / 5,140 / 5,243 ms · 19.0 rps · 0.00% |
| **10 client ĐỌC (`DOSSIERS`, 280 req/run)** | 26 / 52 / 67 ms · 200.3 rps · 0.00% | 18 / 34 / 42 ms · 313.5 rps · 0.00% | 17 / 37 / 44 ms · 350.0 rps · 0.00% |
| **10 client GHI (`NOTIFICATIONS_READ`, 280 req/run)** | 10 / 23 / 30 ms · 602.2 rps · 0.00% | 10 / 20 / 23 ms · 634.9 rps · 0.00% | 8 / 17 / 28 ms · 814.0 rps · 0.00% |
| **50 client ĐỌC (`DOSSIERS`, 1,400 req/run)** | 66 / 175 / 238 ms · 451.8 rps · 0.00% | 51 / 137 / 177 ms · 563.8 rps · 0.00% | 56 / 125 / 168 ms · 549.2 rps · 0.00% |
| **50 client GHI (`NOTIFICATIONS_READ`, 1,400 req/run)** | 27 / 61 / 88 ms · 1,218.5 rps · 0.00% | 21 / 49 / 63 ms · 1,531.7 rps · 0.00% | 27 / 70 / 85 ms · 1,236.7 rps · 0.00% |
| **100 client ĐỌC (`DOSSIERS`, 2,800 req/run)** | 93 / 242 / 347 ms · 657.1 rps · 0.00% | 98 / 265 / 366 ms · 648.4 rps · 0.00% | 98 / 244 / 346 ms · 677.0 rps · 0.00% |
| **100 client GHI (`NOTIFICATIONS_READ`, 2,800 req/run)** | 28 / 109 / 156 ms · 1,569.5 rps · 0.00% | 35 / 114 / 143 ms · 1,507.0 rps · 0.00% | 40 / 125 / 176 ms · 1,273.9 rps · 0.07% *(2/100 login chạm hạn 5s semaphore)* |

- **`OPS_METRICS` sau toàn bộ bài đo:** `totalRequests = 34,836`, `totalDbQueries = 262,219` (`0` lỗi DB), `jvmMemoryUsedMb = 58 MB / 512 MB`.

### 2. Soát bộ nhớ RAM container `app` và `mysql` (Bước 4b)

| Thời điểm đo (`docker stats --no-stream`) | Container `app` (`-Xms256m -Xmx512m`) | Container `mysql:8.0.40` |
|---|---|---|
| **Rảnh sau khi `healthy` (trước tải)** | **167.6 MiB** / 3.64 GiB (4.50%) · CPU 0.17% · 34 PIDs | **454.5 MiB** / 3.64 GiB (12.19%) · CPU 5.57% · 39 PIDs |
| **Ổn định ngay sau bài đo 10/50/100 (34,836 req)** | **375.3 MiB** / 3.64 GiB (10.07%) · CPU 0.27% · 136 PIDs · Heap `58/512 MB` | **519.3 MiB** / 3.64 GiB (13.93%) · CPU 4.97% · 70 PIDs |

**Giải thích sự chênh lệch `1.161 GiB` → `305.8 MiB` ở bản báo cáo trước:**
- Ở hai lần đo cũ (trước khi cố định `JAVA_TOOL_OPTIONS="-Xms256m -Xmx512m"` trong `Dockerfile`), container `app` chạy với cấu hình JVM mặc định (`Xmx = 932 MB`), không có giới hạn heap cố định, và thời điểm chụp `docker stats` chịu ảnh hưởng trực tiếp bởi chu kỳ GC của JVM cũng như bộ đệm tạm khi mở mới 80,894 kết nối SSL chưa gom pool.
- Vì hai lần đo cũ chưa đồng nhất cờ `-Xms/-Xmx` và trạng thái GC, báo cáo này **không tuyên bố mức "giảm 74% RAM"**, mà ghi nhận trung thực số liệu đã khóa cấu hình JVM (`-Xms256m -Xmx512m`): `app` dùng `167.6 MiB` khi rảnh và ổn định ở `375.3 MiB` RSS (`58 MB` heap sống) sau 34,836 request và 262,219 truy vấn DB.

---

## Phần II — Đối chiếu TRƯỚC / SAU tối ưu (Bước 2 → Bước 3, trên cùng máy)

| Kịch bản | TRƯỚC tối ưu (Bước 2: chưa HikariCP, `ArrayBlockingQueue(128)` core=32) | SAU tối ưu (Bước 3–4: HikariCP 32 + `SynchronousQueue` max=200 + `-Xms256m -Xmx512m`) |
|---|---|---|
| **Thăm dò 40 kết nối persistent** | 32 OK / **8 timeout (20% lỗi)** | **40 OK / 0 timeout (0.00% lỗi)** |
| **100 client ĐỌC (`DOSSIERS`)** | **68/100 timeout (7.05% lỗi)** · 47 rps · p50 368 ms | **0.00% lỗi · 648–677 rps · p50 93–98 ms · p95 242–265 ms** |
| **100 client GHI (`NOTIFICATIONS_READ`)** | **68/100 timeout (7.05% lỗi)** · 137 rps · p50 175 ms | **0.00–0.07% lỗi · 1,274–1,570 rps · p50 28–40 ms · p95 109–125 ms** |
| **100 `LOGIN` burst (`BCRYPT_COST = 12`)** | 12.9–14.5 rps · p50 4,512–4,843 ms | **16.6–19.0 rps · p50 3,405–3,815 ms · 0.00% lỗi** |

---

## Phụ lục A — Đo riêng thành phần trước tối ưu (Bước 2)
- `BCrypt` (`BCRYPT_COST = 12`, đơn luồng): `p50 = 289 ms`, `p95 = 333 ms`.
- `DriverManager.getConnection` (SSL trong mạng Docker): `p50 = 12 ms`, `p95 = 18 ms`, `p99 = 21 ms`.
- `SELECT` trên kết nối đã mở: `p50 = 1 ms`, `p95 = 1 ms`, `p99 = 1 ms`.

## Phụ lục B — Báo cáo đo tải cũ (Phase 9, DemoStore in-memory, 2026-12-05)
- `:server:phase9HardeningSmoke`: 12 client đồng thời × 10 vòng = 120 req hợp lệ trong `733 ms` (`163.7 req/s`), `0` lẫn session, `120/120` khớp `requestId`.
