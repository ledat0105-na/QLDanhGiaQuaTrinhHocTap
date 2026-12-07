# Lộ trình hợp nhất kênh giao tiếp Swing & Socket (Unified TLS Socket Gateway 9443)

> **Phạm vi tài liệu:** Chỉ áp dụng cho **ứng dụng Desktop Swing (`client/`) và các kênh Socket/RMI**.
> **Kênh Web/REST (`@RestController`, `server/src/main/resources/static/**`, cookie `QLTT_SESSION`) là NGOÀI PHẠM VI — GIỮ NGUYÊN, không mở rộng và không xóa.**

---

## 1. Hiện trạng kênh giao tiếp

| Kênh | Cổng | Trạng thái hiện tại | Vai trò trong kiến trúc mục tiêu |
|---|---:|---|---|
| **Unified TLS Socket Gateway** (`UnifiedSocketServer` + `RequestDispatcher` + `ProtocolEnvelope`) | `9443` | **Kênh chính** của hầu hết màn hình Swing (`LoginWindow`, `InternshipWindow`, `AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `TrackingWindow`, `GradeApprovalWindow`, `WorkflowWindow` phần chính) | **Kênh duy nhất cho toàn bộ ứng dụng Swing** |
| **HTTP REST (`@RestController` + Web UI)** | `8080` | Đang hoạt động song song (đã hardening ở GĐ3) | **Ngoài phạm vi — giữ nguyên**, không xóa |
| **Java RMI** (`RmiRegistry` / `InternshipRemote`) | `1099` | Đã không còn lời gọi nào trong `client/src/main` (chỉ còn server + `RmiSmoke` tương thích) | **Ngừng phát triển mới → Giai đoạn loại bỏ có kiểm soát** sau khi xác nhận không còn bên thứ 3 phụ thuộc |
| **Legacy Raw Socket Tài liệu** (`DocumentServerMain` / `DocumentClientMain`) | `9090` | Còn `client/.../DocumentClientMain.java` độc lập | **Hợp nhất vào 9443** (action `DOC_*` trên `UnifiedSocketServer` đã có sẵn) |
| **Legacy Raw Socket Điểm** (`GradeServerMain` / `GradeClientMain`) | `9091` | Còn `client/.../GradeClientMain.java` độc lập | **Hợp nhất vào 9443** (action `GRADE_*` trên `UnifiedSocketServer` đã có sẵn) |

Chi tiết kiểm kê từng file trong `client/` xem tại [CLIENT_CHANNEL_INVENTORY.md](CLIENT_CHANNEL_INVENTORY.md).

---

## 2. Các hạng mục còn lại cần quyết định trước khi di trú (KHÔNG tự ý chuyển)

Theo kiểm kê ở [CLIENT_CHANNEL_INVENTORY.md](CLIENT_CHANNEL_INVENTORY.md), còn đúng **3 điểm** trong `client/src/main` chưa đi hoàn toàn qua cổng `9443`:

1. **`WorkflowWindow.java` (HTTP `HttpClient`)**:
   - Đang dùng HTTP cho **upload/download file minh chứng multipart** (`/api/minh-chung/...`) và một số nhánh fallback khi `socket == null`.
   - *Phương án đề xuất:* Bổ sung action nhị phân/Base64 có giới hạn kích thước (ví dụ `EVIDENCE_UPLOAD` / `EVIDENCE_DOWNLOAD` ≤ 5 MB) trên `UnifiedSocketServer:9443` và bỏ fallback HTTP khi chạy chế độ socket thuần.
2. **`DocumentClientMain.java` (Raw Socket `9090`)**:
   - Công cụ dòng lệnh/cửa sổ độc lập cũ gọi trực tiếp cổng `9090`.
   - *Phương án đề xuất:* Chuyển sang dùng `UnifiedSocketClient` cổng `9443` hoặc gắn cờ `@Deprecated` nếu không còn dùng trực tiếp.
3. **`GradeClientMain.java` (Raw Socket `9091`)**:
   - Công cụ độc lập cũ gọi trực tiếp cổng `9091`.
   - *Phương án đề xuất:* Chuyển sang dùng `UnifiedSocketClient` cổng `9443` hoặc gắn cờ `@Deprecated`.

---

## 3. Lộ trình hợp nhất theo 3 bước an toàn (không phá vỡ tương thích)

| Bước | Nội dung | Điều kiện hoàn tất | Rollback |
|---|---|---|---|
| **Bước A — Hoàn thiện 9443** | Bổ sung upload/download minh chứng qua `9443` (khi chủ dự án duyệt mục #1); giữ nguyên `8080`, `1099`, `9090`, `9091` chạy song song. | Contract test + Swing UI smoke pass với `8080` tắt hoàn toàn. | Đổi biến môi trường cấu hình client quay lại endpoint cũ. |
| **Bước B — Đánh dấu ngừng phát triển kênh legacy** | Gắn cảnh báo log `[DEPRECATED]` khi có kết nối tới RMI (`1099`) và raw socket (`9090`, `9091`); chuyển mặc định khởi chạy sang `UnifiedServerMain` (chỉ mở `9443`). | 100% chức năng Swing hoạt động chỉ với `UnifiedServerMain:9443`. | Khởi chạy lại profile đầy đủ có bật `9090/9091/1099`. |
| **Bước C — Đóng cổng legacy trên production** | Tắt mở cổng `1099`, `9090`, `9091` qua biến môi trường mặc định trên production (vẫn giữ mã nguồn cho đến khi xác nhận không còn nhu cầu tương thích ngược). | Giám sát 1 chu kỳ không có lưu lượng legacy. | Bật lại cờ env trong `docker-compose.yml` / `server.env`. |
