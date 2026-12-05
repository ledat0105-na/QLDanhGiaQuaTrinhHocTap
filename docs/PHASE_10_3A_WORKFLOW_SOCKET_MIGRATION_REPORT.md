# PHASE 10.3A — WORKFLOW JSON MIGRATION TO UNIFIED SOCKET

## 1. Thông tin chung
- **Repository:** `QLDanhGiaQuaTrinhHocTap`
- **Branch:** `hailn`
- **Base commit:** `b5422bbfa6ee5e47a213db9dc75f0429f715815f`
- **Phạm vi:** Chuyển toàn bộ các thao tác JSON của `WorkflowWindow.java` từ REST/HTTP (`HttpClient`) sang `UnifiedSocketClient`. Không bao gồm upload/download file (Phase 10.3B).

## 2. Các Endpoint REST đã được chuyển sang Socket cho `WorkflowWindow`

| Nhóm | REST Endpoint cũ | Socket Action mới / tái sử dụng |
|---|---|---|
| Hàng đợi hồ sơ | `GET /api/quy-trinh/ho-so` | `WF_CASES` |
| Hàng đợi sơ tuyển | `GET /api/quy-trinh/so-tuyen` | `WF_CANDIDATES` |
| Hàng đợi đợt kế hoạch | `GET /api/quy-trinh/dot` | `WF_ROUNDS` |
| Danh sách minh chứng (JSON metadata) | `GET /api/minh-chung/{resource}/{id}` | `EVIDENCE_LIST` |
| Sơ tuyển | `POST /api/quy-trinh/so-tuyen` | `WF_PRELIMINARY` |
| Cấu hình bước kế hoạch | `POST /api/quy-trinh/dot/{roundId}/buoc-ke-hoach` | `WF_PLAN_STEP` |
| Trạng thái đợt kế hoạch | `POST /api/quy-trinh/dot/{roundId}/trang-thai` | `CHANGE_PLAN_ROUND_STATUS` (tái sử dụng) |
| Xử lý hồ sơ quy trình | `POST /api/quy-trinh/ho-so/{caseId}/xu-ly` | `WF_DOSSIER_PROCESS` |
| Kết quả cuối cùng / tổng hợp | `POST /api/quy-trinh/ho-so/{caseId}/ket-qua-cuoi` | `WF_FINAL_REPORT` |
| Checklist hoàn thành cuối | `POST /api/quy-trinh/ho-so/{caseId}/checklist-cuoi` | `WF_FINAL_CHECKLIST` |
| Điều chỉnh hồ sơ | `POST /api/quy-trinh/ho-so/{caseId}/dieu-chinh` | `WF_DOSSIER_ADJUST` |
| Kiểm tra / đối soát hồ sơ | `POST /api/quy-trinh/ho-so/{caseId}/kiem-tra` | `WF_DOSSIER_VERIFY` |
| Khoa thẩm định hồ sơ | `POST /api/quy-trinh/ho-so/{caseId}/khoa-duyet` | `WF_DOSSIER_FACULTY_REVIEW` |
| Quyết định hồ sơ (BGH / duyệt) | `POST /api/quy-trinh/ho-so/{caseId}/quyet-dinh` | `DECIDE_DOSSIER` (tái sử dụng) |
| Đơn vị thực tập xác nhận | `POST /api/theo-doi/don-vi-xac-nhan` | `TRACKING_UNIT_CONFIRM` |
| Giảng viên/Khoa rà soát theo dõi | `POST /api/theo-doi/khoa-ra-soat` | `TRACKING_FACULTY_REVIEW` |
| Khoa phê duyệt theo dõi | `POST /api/theo-doi/khoa-phe-duyet` | `TRACKING_FACULTY_APPROVE` |
| Học vụ ghi nhận kết quả | `POST /api/theo-doi/hoc-vu-ghi-nhan` | `TRACKING_ACADEMIC_RECORD` |

## 3. Contract Request / Response & Mapping Service/Store
- Toàn bộ giao tiếp đi qua `ProtocolEnvelope` trên `UnifiedSocketClient` với `token`, `action`, `requestId` được bảo toàn để hỗ trợ correlation và idempotency trên `RequestDispatcher` (`MUTATING_ACTIONS` đã bổ sung 12 action mutating mới).
- `WorkflowSocketHandlers.java` điều phối trực tiếp tới các Service/Store hiện có:
  - `WorkflowProcessService` (hàng đợi `WF_CASES`, `WF_CANDIDATES`, `WF_ROUNDS` và các bước quy trình `WF_*`)
  - `WorkflowExtensions` (điều chỉnh/kiểm tra/khoa duyệt/kết quả/checklist cuối)
  - `WorkflowEvidence.list(...)` (`EVIDENCE_LIST`, chỉ đọc metadata JSON)
  - `WorkflowStore` và `TrackingStore` (`DemoTrackingDao` / `MysqlTrackingDao` qua `TrackingConfig.create(...)`) cho các action `TRACKING_*`.

## 4. RBAC & Validation phía Server
- Tất cả 16 action mới đều đi qua `routeAuthenticated(...)` trong `RequestDispatcher`, kiểm tra session token hợp lệ.
- Kiểm tra vai trò (RBAC) và điều kiện nghiệp vụ (validation, trạng thái hợp lệ, ngưỡng điểm `INTERNSHIP_PASS_THRESHOLD`, quyền theo từng bước F1–F8) giữ nguyên như các REST Controller tương ứng; không chuyển logic nghiệp vụ sang Client.
- Các action mutating được đăng ký trong `MUTATING_ACTIONS` để đảm bảo idempotency theo `requestId`.

## 5. Các file đã tạo / chỉnh sửa
- `server/src/main/java/vn/quanlythuctap/server/socket/WorkflowSocketHandlers.java` (mới)
- `server/src/main/java/vn/quanlythuctap/server/theodoi/TrackingConfig.java` (chỉnh sửa)
- `server/src/main/java/vn/quanlythuctap/server/socket/RequestDispatcher.java` (chỉnh sửa)
- `server/src/main/java/vn/quanlythuctap/server/UnifiedServerMain.java` (chỉnh sửa)
- `client/src/main/java/vn/quanlythuctap/client/WorkflowWindow.java` (chỉnh sửa)
- `client/src/main/java/vn/quanlythuctap/client/ClientController.java` (chỉnh sửa)
- `server/src/test/java/vn/quanlythuctap/server/WorkflowSocketMigrationSmoke.java` (mới)
- `server/build.gradle` (chỉnh sửa)
- `client/src/test/java/vn/quanlythuctap/client/WorkflowWindowSocketUiSmoke.java` (mới)
- `client/build.gradle` (chỉnh sửa)

## 6. Kết quả kiểm thử thực tế
Lệnh chạy kiểm thử sau chỉnh sửa cuối (với `$env:INTERNSHIP_PASS_THRESHOLD = '5.0'`):
```powershell
.\gradlew.bat :server:workflowSocketMigrationSmoke :client:workflowWindowSocketUiSmoke :client:workflowUiSmoke :client:roleUiRbacSmoke :server:workflowSlideSmoke :server:apiSmoke :server:trackingSmoke :server:academicSocketMigrationSmoke :server:phase91AcceptanceSmoke :server:phase9HardeningSmoke :server:unifiedSocketSmoke :client:installDist :server:installUnifiedServerDist
```
- **Kết quả chung:** `BUILD SUCCESSFUL in 1m 29s` (23 actionable tasks: 15 executed, 8 up-to-date).
- **Chi tiết các task đã PASS:**
  - `:server:workflowSocketMigrationSmoke`: PASS — xác minh các action `WF_*`, `TRACKING_*`, `EVIDENCE_LIST`, `CREATE_PLAN_ROUND` -> `WF_PLAN_STEP` -> `CHANGE_PLAN_ROUND_STATUS`, từ chối RBAC, token không hợp lệ, lỗi validation, phục hồi lỗi `SQLException`, idempotency `WF_PRELIMINARY`, và correlation `requestId` với 18 client đồng thời.
  - `:client:workflowWindowSocketUiSmoke`: PASS — xác minh `WorkflowWindow` tải các hàng đợi JSON cho `demo_pdt`, `demo_giaovu`, `demo_truongkhoa`, `demo01` hoàn toàn qua `UnifiedSocketClient` khi cổng HTTP đóng (`port = 1`).
  - `:client:workflowUiSmoke`: PASS — 15 vai trò, 3 hàng đợi công việc mỗi vai trò.
  - `:client:roleUiRbacSmoke`: PASS — 15 vai trò, reset trạng thái đăng nhập/đăng xuất tuần tự và RBAC phía server.
  - `:server:workflowSlideSmoke`: PASS — luồng demo theo slide nghiệp vụ.
  - `:server:apiSmoke`, `:server:trackingSmoke`, `:server:academicSocketMigrationSmoke`, `:server:phase91AcceptanceSmoke`, `:server:phase9HardeningSmoke`, `:server:unifiedSocketSmoke`, `:client:installDist`, `:server:installUnifiedServerDist`: tất cả đều PASS (exit 0).

## 7. Các phần REST / File Transfer còn lại (chưa chuyển trong Phase 10.3A)
- `WorkflowWindow.upload()` vẫn sử dụng HTTP `multipart/form-data` (`POST /api/minh-chung/{resource}/{id}`).
- `WorkflowEvidence.java` và `ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES` (4 MB) giữ nguyên.
- Không tạo `EVIDENCE_UPLOAD_*` hay `EVIDENCE_DOWNLOAD_*`.
- `DocumentClientMain` (`VB01`), `GradeClientMain` (`HAI1`) và toàn bộ `@RestController` phía Server được giữ nguyên.

## 8. Rủi ro còn lại & Phạm vi chưa chạy
- Chưa chạy kiểm thử trực tiếp với cơ sở dữ liệu MySQL 8 live trong pha này (các smoke test chạy trên chế độ demo/in-memory và mock DB exception).
- Chưa thực thi tuần tự toàn bộ 34 bước E2E qua giao diện `WorkflowWindow` Socket ở mức end-to-end đầy đủ.
- Upload/download tệp minh chứng vẫn phụ thuộc HTTP cho tới khi Phase 10.3B được phê duyệt.

## 9. Xác nhận bảo toàn
- Không thay đổi schema cơ sở dữ liệu, dữ liệu hay migration.
- Không thay đổi quy trình F1–F8, trình tự 34 bước E2E, ma trận phân quyền hay bố cục giao diện.
