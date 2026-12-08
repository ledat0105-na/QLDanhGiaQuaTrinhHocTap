# Mạng triển khai & IP nguồn thực tế (`docs/DEPLOYMENT_NETWORK.md`)

## 1. Kết quả đo IP nguồn thực tế trong Docker Compose

Kiểm chứng thực tế trên cụm `docker compose` (`qldanhgiaquatrinhhoctap_default`, mạng bridge `Subnet=172.18.0.0/16`, `Gateway=172.18.0.1`), trích trực tiếp từ `/app/logs/monitoring-events.log` của container `app`:

| Nguồn kết nối | Đích kết nối | IP nguồn server `UnifiedSocketServer` quan sát được | Ghi chú |
|---|---|---|---|
| **Healthcheck nội bộ trong container `app`** | `127.0.0.1:9443` | **`127.0.0.1`** | Loopback nội bộ container |
| **Client từ máy Host Windows qua cổng publish `9443:9443`** | `127.0.0.1:9443` | **`172.18.0.1`** | **IP Gateway của Docker bridge!** Mọi client ngoài đi qua userland-proxy/NAT của Docker Desktop đều xuất hiện cùng 1 IP này |
| **Client từ container khác cùng mạng Docker** | `app:9443` | **`172.18.0.4`** | IP riêng của container khách trên subnet `172.18.0.0/16` |

**Hệ quả vận hành:** Khi triển khai sau Docker bridge (Windows/macOS Docker Desktop hoặc Docker NAT) hay sau một NAT/reverse proxy L4 dùng chung, toàn bộ client bên ngoài sẽ đến server với **cùng một IP peer trực tiếp** (ví dụ `172.18.0.1`). Nếu không cấu hình đúng `SOCKET_MAX_CONNECTIONS_PER_IP` và `TRUSTED_PROXIES`, giới hạn theo IP có thể chặn nhầm người dùng thật.

---

## 2. Cơ chế `TRUSTED_PROXIES` an toàn (mặc định KHÔNG tin header)

- Biến môi trường: `TRUSTED_PROXIES` (hoặc JVM property `-Dtrusted.proxies=...`), danh sách IP phân tách bằng dấu phẩy, **mặc định rỗng (`""`)**.
- **Khi `TRUSTED_PROXIES` rỗng (mặc định):**
  - `RequestDispatcher` (`LOGIN`, `HANDSHAKE`, `PING`) **bỏ qua hoàn toàn** trường `xForwardedFor`; chỉ dùng IP peer TCP trực tiếp để chống giả mạo IP.
  - `UnifiedSocketServer` áp dụng giới hạn `SOCKET_MAX_CONNECTIONS_PER_IP` cho mọi IP peer.
- **Khi IP peer trực tiếp nằm trong `TRUSTED_PROXIES` (ví dụ IP proxy nội bộ / gateway tin cậy):**
  - `RequestDispatcher` đọc IP thật của client từ `xForwardedFor` (giá trị đầu tiên hợp lệ) để tách riêng rate limit cho từng người dùng.
  - `UnifiedSocketServer` miễn giới hạn `SOCKET_MAX_CONNECTIONS_PER_IP` cho IP proxy tin cậy đó (vẫn bị chặn cứng bởi tổng `maxConnections = 200`).

---

## 3. Khuyến nghị cấu hình theo từng mô hình triển khai

| Mô hình triển khai | IP server thấy | Khuyến nghị `SOCKET_MAX_CONNECTIONS_PER_IP` | Khuyến nghị `HANDSHAKE_MAX_PER_MINUTE` | Khuyến nghị `TRUSTED_PROXIES` |
|---|---|---:|---:|---|
| **1. Chạy trực tiếp trên Linux / Docker `network_mode: host`** | IP thật của từng máy Swing | `20` – `50` (mỗi máy thường mở 1–2 kết nối) | `120` – `300` | Để trống (`""`) |
| **2. Sau Docker bridge / Docker Desktop (publish port `9443:9443`)** | Mọi client ngoài = IP gateway bridge (`172.18.0.1`) | `200` (bằng `maxConnections`) hoặc đưa gateway vào `TRUSTED_PROXIES` | `300` – `600` | Để trống nếu chỉ có 1 gateway không gửi `xForwardedFor`, hoặc đặt `SOCKET_MAX_CONNECTIONS_PER_IP=200` |
| **3. Sau NAT khuôn viên trường (nhiều phòng máy dùng chung 1 IP công cộng)** | Mọi máy trong trường = 1 IP NAT | `120` – `200` (đủ cho số máy mở đồng thời trong cùng phòng thi/giờ cao điểm) | `300` – `600` | Để trống (`""`, NAT không chèn `xForwardedFor`) |
| **4. Sau Reverse Proxy L4/L7 nội bộ tin cậy (có truyền `xForwardedFor`)** | IP nội bộ của proxy | `20` – `50` cho IP thường; proxy được miễn nhờ `TRUSTED_PROXIES` | `120` – `300` (tính theo IP thật của client) | **Bắt buộc khai báo IP nội bộ của proxy** (ví dụ `10.0.1.5`) |
