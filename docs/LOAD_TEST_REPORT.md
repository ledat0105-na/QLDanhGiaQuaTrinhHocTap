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


---

## Phần III — Kiểm thử chạy dài (Soak Test 30 phút, 50 client persistent đọc/ghi xen kẽ)

- **Ngày chạy thực tế:** 2026-12-08 (Docker Compose `mysql:8.0.40` + `qldanhgiaquatrinhhoctap-app`, TLS `9443`, `JAVA_TOOL_OPTIONS="-Xms256m -Xmx512m"`).
- **Công cụ:** `server/src/test/java/vn/quanlythuctap/server/SocketSoakTestMain.java`.
- **Kịch bản:** **50 client TLS persistent** đăng nhập 1 lần, giữ kết nối suốt **30 phút** (`1800 giây`), mỗi client luân phiên gửi ĐỌC (`DOSSIERS`) và GHI (`NOTIFICATIONS_READ`) cách nhau `250 ms`, lấy mẫu `OPS_METRICS` định kỳ mỗi **2 phút**.
- **Tổng kết quả 30 phút:** **`342,324` request thành công** (`171,163` ĐỌC + `171,161` GHI), **`0` lỗi (`0.00%`)**, **`2,633,508` truy vấn MySQL 8** (`slowDb = 1` ở lúc khởi động `t=0m`, `0` slow query mới trong suốt 30 phút).

### Bảng chuỗi thời gian (lấy mẫu mỗi 2 phút qua `OPS_METRICS`)

| Thời điểm | ĐỌC OK | GHI OK | Lỗi | Socket mở | Số luồng JVM | Heap (MB / Max) | Hikari Active / Idle | Permits còn | Tổng DB Queries | Slow DB |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `t=0m` | 163 | 162 | 0 | 51 | 62 | 153 / 512 | 4 / 13 | 28 / 32 | 2,651 | 1 |
| `t=2m` | 11,612 | 11,618 | 0 | 51 | 62 | 30 / 512 | 1 / 17 | 31 / 32 | 178,759 | 1 |
| `t=4m` | 23,132 | 23,124 | 0 | 51 | 62 | 64 / 512 | 1 / 17 | 31 / 32 | 355,942 | 1 |
| `t=6m` | 34,671 | 34,667 | 0 | 51 | 62 | 123 / 512 | 0 / 18 | 32 / 32 | 533,506 | 1 |
| `t=8m` | 46,200 | 46,206 | 0 | 51 | 63 | 22 / 512 | 0 / 18 | 32 / 32 | 710,926 | 1 |
| `t=10m` | 57,750 | 57,751 | 0 | 51 | 62 | 85 / 512 | 6 / 12 | 26 / 32 | 888,678 | 1 |
| `t=12m` | 69,302 | 69,310 | 0 | 51 | 62 | 150 / 512 | 0 / 18 | 32 / 32 | 1,066,413 | 1 |
| `t=14m` | 80,857 | 80,866 | 0 | 51 | 62 | 66 / 512 | 0 / 18 | 32 / 32 | 1,244,204 | 1 |
| `t=16m` | 92,413 | 92,403 | 0 | 51 | 62 | 131 / 512 | 1 / 17 | 31 / 32 | 1,421,981 | 1 |
| `t=18m` | 103,877 | 103,879 | 0 | 51 | 62 | 126 / 512 | 0 / 18 | 32 / 32 | 1,598,355 | 1 |
| `t=20m` | 115,386 | 115,387 | 0 | 51 | 62 | 155 / 512 | 0 / 18 | 32 / 32 | 1,775,435 | 1 |
| `t=22m` | 126,933 | 126,926 | 0 | 51 | 63 | 72 / 512 | 0 / 18 | 32 / 32 | 1,953,065 | 1 |
| `t=24m` | 138,320 | 138,314 | 0 | 51 | 62 | 155 / 512 | 1 / 17 | 31 / 32 | 2,128,187 | 1 |
| `t=26m` | 149,732 | 149,727 | 0 | 51 | 62 | 113 / 512 | 0 / 18 | 32 / 32 | 2,303,755 | 1 |
| `t=28m` | 161,149 | 161,147 | 0 | 51 | 62 | 75 / 512 | 0 / 19 | 32 / 32 | 2,479,418 | 1 |
| `t=30m` | 171,163 | 171,161 | 0 | 51 | 62 | 80 / 512 | 0 / 10 | 32 / 32 | 2,633,416 | 1 |
| `POST_CLOSE` | 171,163 | 171,161 | 0 | 1 | 62 | 87 / 512 | 0 / 10 | 32 / 32 | 2,633,508 | 1 |

- **Container stats sau 30 phút (`1.51 GB / 1.82 GB` Net I/O):**
  - `qldanhgiaquatrinhhoctap-app-1`: **375.2 MiB / 3.64 GiB (10.07%)**, CPU `0.14%`, PIDs `86`
  - `qldanhgiaquatrinhhoctap-mysql-1`: **506.7 MiB / 3.64 GiB (13.60%)**, CPU `0.69%`, PIDs `54`
- **Đánh giá xu hướng rò rỉ:**
  - **Luồng JVM:** đi ngang hoàn toàn (`62–63` luồng trong suốt 30 phút) → **KHÔNG có dấu hiệu rò luồng**.
  - **Heap JVM:** dao động răng cưa GC ổn định trong khoảng `22 – 155 MB / 512 MB` (cuối phiên `80 MB`), container RSS giữ nguyên `375.2 MiB` (trùng khớp với bài đo ngắn `375.3 MiB`) → **KHÔNG có dấu hiệu rò bộ nhớ**.
  - **Kết nối HikariCP & Permits:** `poolActive = 0–6`, quay về `0` và `permits = 32/32` khi đóng kết nối → **KHÔNG có dấu hiệu rò kết nối DB**.
