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

## 3. Cập nhật bổ sung Giai đoạn 5 trên Swing + Socket `9443` (2026-12-14)

- Đã bổ sung toàn bộ **10 bước lõi của Giai đoạn 5** (17 action mới: `WF_ADVISORS`, `WF_DOSSIER_ASSIGN_ADVISOR`, `WF_DOSSIER_INTAKE`, `WF_UNIT_CONTACTS`, `WF_DOSSIER_UNIT_DECISION`, `TRACKING_CRITERIA_LIST`, `TRACKING_CRITERIA_SAVE`, `TRACKING_SCHEDULES_LIST`, `TRACKING_SCHEDULE_CREATE`, `TRACKING_SCHEDULE_UPDATE`, `TRACKING_LOGS_LIST`, `TRACKING_LOG_CREATE`, `TRACKING_LOG_UPDATE`, `TRACKING_LOG_CONFIRM`, `TRACKING_EVALUATIONS_GET`, `TRACKING_COMMENT_SAVE`, `TRACKING_SCORE_SAVE`) đi qua `RequestDispatcher` + lớp kiểm tra dùng chung `Phase5SocketPolicy` (gọi lại trực tiếp `WorkflowStore` / `TrackingStore`, không sửa `@RestController` và không nhân đôi nghiệp vụ).
- Đã thêm cửa sổ Swing **`TrackingWindow.java`** (4 tab: Tiêu chí chấm điểm, Lịch thực tập, Nhật ký & Chuyên cần kèm tải minh chứng chunked `9443`, Đánh giá nhận xét & điểm) và tích hợp các thao tác phân công GVHD / tiếp nhận / phản hồi đơn vị vào **`WorkflowWindow.java`**, hiển thị lỗi thân thiện qua `SwingErrorMessages`.

## 4. Độ phủ chức năng Swing theo giai đoạn nghiệp vụ (tóm tắt)

Đối chiếu chi tiết từng giai đoạn (từ mã nguồn thật, chưa viết code bổ sung cho các giai đoạn ngoài GĐ5) nằm tại [CLIENT_CHANNEL_INVENTORY.md](CLIENT_CHANNEL_INVENTORY.md) mục 2 và [PHASE5_COVERAGE.md](PHASE5_COVERAGE.md):

| Giai đoạn | Mức độ phủ trên Swing + Socket `9443` | Ghi chú khoảng trống còn lại (chỉ ghi nhận) |
|---|---|---|
| **Giai đoạn 1 (Xét sơ bộ & Tín chỉ)** | **Đủ** | — |
| **Giai đoạn 2 (Kế hoạch & Đợt)** | **Đủ** | — |
| **Giai đoạn 3 (Đăng ký & Duyệt cho đi)** | **Đủ luồng chính** | Thiếu Socket + Swing cho nhánh phụ: SV nộp bổ sung (`PUT /api/dossiers/{id}/supplement`) và gán đơn vị (`POST /api/dossiers/{id}/organisation`). |
| **Giai đoạn 4 (Văn bản)** | **Đủ Socket `9443`** | `DocumentClientMain` chưa có nút UI cho `DOC_CHECK_ADMIN` và `DOC_RETURN` (dù socket đã hỗ trợ). |
| **Giai đoạn 5 (Tiếp nhận, Phân công, Theo dõi & Đánh giá)** | **Đủ 10/10 bước lõi** | Nhánh phụ Sự cố/Giám sát (`/api/tracking/.../incidents`) chưa có trên Socket + Swing. |
| **Giai đoạn 6 (Tổng hợp & Công nhận kết quả)** | **Đủ** | — |
| **Giai đoạn 7 (Ghi nhận, BGH & Tra cứu)** | **Đủ Ghi nhận & BGH** | Thiếu Socket + Swing cho tra cứu kết quả đã công bố của SV (`GET /api/me/ket-qua`) và tra cứu công khai MSSV (`GET /api/tra-cuu/ho-so`). |

---

## 5. Lộ trình vận hành trên production (không xóa mã nguồn legacy)

| Bước | Nội dung | Trạng thái | Rollback |
|---|---|---|---|
| **Bước A — Hoàn thiện 9443** | Upload/download minh chứng chunked + chuyển `GradeClientMain` & `DocumentClientMain` sang `9443`. | **ĐÃ XONG** | Dùng biến môi trường chuyển lại endpoint cũ nếu cần. |
| **Bước B — Đánh dấu legacy** | Gắn `@Deprecated` + cảnh báo log cho `9090`/`9091`; `Dockerfile` & `docker-compose.yml` chỉ khởi chạy `UnifiedServerMain` và chỉ mở cổng `9443`. | **ĐÃ XONG** | Khởi chạy lại profile đầy đủ có bật `9090/9091/1099`. |
| **Bước C — Giám sát trước khi gỡ bỏ** | Theo dõi 1 học kỳ production không có lưu lượng legacy rồi mới đề xuất xóa mã nguồn `9090`/`9091`/`1099` trong đợt phát hành sau. | **Chờ vận hành thực tế** | Không áp dụng (chưa xóa). |
