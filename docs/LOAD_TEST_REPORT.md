# LOAD & CONCURRENCY TEST REPORT — QLDanhGiaQuaTrinhHocTap (Phase 9)

Ngày đo thực tế: 2026-12-05 (Windows local, JDK 17.0.21, DemoStore in-memory)

---

## 1. Kết quả đo tải đa Client (`:server:phase9HardeningSmoke`)

- **Cấu hình bài test:** 12 client đồng thời (6 `sv01`, 6 `demo_pdt`), mỗi client thực hiện 10 vòng lặp nghiệp vụ (`DOSSIERS` + kiểm tra chặn trái quyền `PLAN_ROUNDS` cho sinh viên; `PLAN_ROUNDS` cho PĐT) = **120 request hợp lệ** + các request kiểm tra RBAC.
- **Thời gian thực thi đo được:** `733 ms`
- **Thông lượng đo được:** `163.7 req/s`
- **Biến thiên bộ nhớ Heap JVM đo được:** `15213 KB` (~14.8 MB trong quá trình cấp phát đối tượng ban đầu).
- **Tính cô lập & chính xác:**
  - `120/120` request khớp chính xác `requestId` của từng client gửi đi.
  - `0` trường hợp lẫn response hoặc lẫn session giữa `sv01` và `demo_pdt`.
  - Kiểm tra idempotency (`UnifiedSocketSmoke`): gửi trùng `requestId` cho `SUBMIT_DOSSIER` chỉ tạo đúng `1` hồ sơ.

---

## 2. Kết quả kiểm thử Timeout & Cô lập luồng (T12)

- **Kịch bản:** Giả lập `WorkflowStore.rounds` ngủ `1500 ms` trong khi `UnifiedSocketClient` đặt `readTimeoutMs = 1000 ms`.
- **Kết quả quan sát thực tế:**
  - `slowClient` ném `SocketTimeoutException` đúng hạn mức 1000 ms.
  - `fastClient` kết nối song song gửi `PING` nhận phản hồi thành công ngay lập tức (không bị nghẽn bởi `slowClient`).
  - Sau khi hết nghẽn, `slowClient` tự động reconnect và gửi request với `requestId` mới thành công.

---

## 3. Kiểm thử giới hạn tài nguyên `MonitoringEngine`

- Đẩy liên tiếp `3.500` event vào `MonitoringEngine` (vượt `QUEUE_CAPACITY = 2048` và `MAX_MEMORY_EVENTS = 1000`).
- **Kết quả:** Thread gọi `publish()` không bị block; kích thước ring buffer trong RAM luôn duy trì `<= 1000` phần tử, không rò rỉ bộ nhớ.

---

## 4. Giới hạn của bài đo

- Bài đo chạy trên `DemoStore` (in-memory) tại máy local, chưa đo độ trễ mạng WAN Internet và chưa đo I/O MySQL 8 thực tế. Thông lượng thực tế với MySQL trên VPS sẽ phụ thuộc vào tốc độ đĩa, mạng và chỉ mục DB.
