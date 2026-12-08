# Lộ trình hợp nhất kênh giao tiếp Swing & Socket (Unified TLS Socket Gateway 9443)

> **Phạm vi tài liệu:** Chỉ áp dụng cho **ứng dụng Desktop Swing (`client/`) và các kênh Socket/RMI**.
> **Kênh Web/REST (`@RestController`, `server/src/main/resources/static/**`, cookie `QLTT_SESSION`) là NGOÀI PHẠM VI — GIỮ NGUYÊN, không mở rộng và không xóa.**

---

## 1. Hiện trạng kênh giao tiếp (cập nhật sau GĐ4)

| Kênh | Cổng | Trạng thái hiện tại | Vai trò trong kiến trúc mục tiêu |
|---|---:|---|---|
| **Unified TLS Socket Gateway** (`UnifiedSocketServer` + `RequestDispatcher` + `ProtocolEnvelope`) | `9443` | **ĐÃ HỢP NHẤT TOÀN BỘ SWING** (`LoginWindow`, `InternshipWindow`, `AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `TrackingWindow`, `GradeApprovalWindow`, `WorkflowWindow` kể cả upload/download minh chứng chunked, `GradeClientMain` qua `UnifiedGradeClient`, `DocumentClientMain` qua `UnifiedDocumentClient`, `AuditLogWindow`, `ExecutiveDashboardWindow`, `SessionManagementWindow`) | **Kênh duy nhất cho toàn bộ ứng dụng Swing** |
| **HTTP REST (`@RestController` + Web UI)** | `8080` | Đang hoạt động song song (đã hardening ở GĐ3, không chạm vào từ GĐ4 trở đi) | **Ngoài phạm vi — giữ nguyên**, không xóa |
| **Java RMI** (`RmiRegistry` / `InternshipRemote`) | `1099` | Không còn lời gọi nào trong `client/src/main` (giữ server + `RmiSmoke` tương thích) | **Ngừng phát triển mới**; đóng cổng trên production |
| **Legacy Raw Socket Tài liệu** (`DocumentServerMain` / `DocumentClientMain`) | `9090` | **ĐÃ CHUYỂN `DocumentClientMain` sang `9443`** (`UnifiedDocumentClient`); server `9090` đã gắn `@Deprecated` + cảnh báo log (chưa xóa, giữ `vanbanSmoke` xanh) | **Đã thay thế bởi `9443` (`DOC_*`)**; chỉ giữ cho tương thích ngược |
| **Legacy Raw Socket Điểm** (`GradeServerMain` / `GradeClientMain`) | `9091` | **ĐÃ CHUYỂN `GradeClientMain` sang `9443`** (`UnifiedGradeClient`); server `9091` đã gắn `@Deprecated` + cảnh báo log (chưa xóa, giữ `nhapDiemSmoke` xanh) | **Đã thay thế bởi `9443` (`GRADE_*`)**; chỉ giữ cho tương thích ngược |

Chi tiết kiểm kê từng file trong `client/` xem tại [CLIENT_CHANNEL_INVENTORY.md](CLIENT_CHANNEL_INVENTORY.md).

---

## 2. Trạng thái 3 điểm di trú đã hoàn tất

1. **`WorkflowWindow.java` (upload/download minh chứng):**
   - **ĐÃ HOÀN TẤT** (`53542c5`, `267b22a`): bổ sung truyền file minh chứng theo chunk có kiểm tra SHA-256, chống path traversal, giới hạn 10 MB và kiểm tra đuôi file (`EVIDENCE_UPLOAD_INIT`, `EVIDENCE_UPLOAD_CHUNK`, `EVIDENCE_UPLOAD_COMMIT`, `EVIDENCE_DOWNLOAD_INIT`, `EVIDENCE_DOWNLOAD_CHUNK`) qua `9443` (`SocketEvidenceTransferService` + `UnifiedEvidenceClient`), chuyển `WorkflowWindow.upload()` sang `9443` (đã chứng minh bởi `SocketEvidenceTransferTest` 2/2).
2. **`DocumentClientMain.java` (Raw Socket `9090` → `9443`):**
   - **ĐÃ HOÀN TẤT** (`e3d2182`): chuyển sang `UnifiedDocumentClient` qua `9443`, gắn `@Deprecated` + log cảnh báo cho cổng `9090` (đã chứng minh bởi `UnifiedGradeAndDocumentMigrationTest` + `vanbanSmoke`).
3. **`GradeClientMain.java` (Raw Socket `9091` → `9443`):**
   - **ĐÃ HOÀN TẤT** (`5a93b53`): chuyển sang `UnifiedGradeClient` qua `9443`, gắn `@Deprecated` + log cảnh báo cho cổng `9091` (đã chứng minh bởi `UnifiedGradeAndDocumentMigrationTest` + `nhapDiemSmoke`).

---

## 3. Lộ trình vận hành trên production (không xóa mã nguồn legacy)

| Bước | Nội dung | Trạng thái | Rollback |
|---|---|---|---|
| **Bước A — Hoàn thiện 9443** | Upload/download minh chứng chunked + chuyển `GradeClientMain` & `DocumentClientMain` sang `9443`. | **ĐÃ XONG** | Dùng biến môi trường chuyển lại endpoint cũ nếu cần. |
| **Bước B — Đánh dấu legacy** | Gắn `@Deprecated` + cảnh báo log cho `9090`/`9091`; `Dockerfile` & `docker-compose.yml` chỉ khởi chạy `UnifiedServerMain` và chỉ mở cổng `9443`. | **ĐÃ XONG** | Khởi chạy lại profile đầy đủ có bật `9090/9091/1099`. |
| **Bước C — Giám sát trước khi gỡ bỏ** | Theo dõi 1 học kỳ production không có lưu lượng legacy rồi mới đề xuất xóa mã nguồn `9090`/`9091`/`1099` trong đợt phát hành sau. | **Chờ vận hành thực tế** | Không áp dụng (chưa xóa). |
