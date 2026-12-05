# PHASE 10.3A.1 — POST-MIGRATION AUDIT & BUSINESS REGRESSION VERIFICATION

## 1. Tổng quan
- **Branch:** `hailn`
- **Base commit:** `b5422bbfa6ee5e47a213db9dc75f0429f715815f`
- **Audited implementation commit:** `06509748740cd28aa8871292e464c742b27099f6`
- **Mục tiêu:** Kiểm toán độc lập toàn bộ 16 Socket actions mới của Phase 10.3A, cơ chế RBAC, idempotency, error mapping, client regression trên `WorkflowWindow`, và đối chiếu hồi quy nghiệp vụ F1–F8.

## 2. Kiểm toán 16 Socket Actions mới

| Action | Handler | Service / Store | Vai trò được phép | Payload Validation | Session Auth | Idempotency | Error Mapping | Request ID Correlation | Giữ nguyên nghiệp vụ |
|---|---|---|---|---|---|---|---|---|---|
| `WF_CASES` | `WorkflowSocketHandlers.handle` | `WorkflowProcessService.cases` | Theo `store.listWorkflowDossiers(actorId)` | Không yêu cầu payload | `routeAuthenticated` | Read-only (không cache) | `RequestDispatcher` | `ProtocolEnvelope` + `DbMonitor` | Có |
| `WF_CANDIDATES` | `WorkflowSocketHandlers.handle` | `WorkflowProcessService.candidates` | `GIAO_VU`, `PHO_KHOA`, `TRUONG_KHOA`, `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `NHAN_VIEN_CTSV`, `PHO_PHONG_CTSV`, `BAN_GIAM_HIEU`, `QUAN_TRI` (scoped theo Khoa cho nhóm Khoa) | Không yêu cầu payload | `routeAuthenticated` | Read-only | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có |
| `WF_ROUNDS` | `WorkflowSocketHandlers.handle` | `WorkflowProcessService.rounds` -> `store.listPlanRounds` | Theo scope của `listPlanRounds` | Không yêu cầu payload | `routeAuthenticated` | Read-only | `DATABASE_ERROR` / `VALIDATION_ERROR` | Có | Có |
| `EVIDENCE_LIST` | `WorkflowSocketHandlers.handle` | `WorkflowEvidence.list` | Theo quyền đọc đối tượng trong `WorkflowEvidence` | `reqText("resource")`, `reqPositiveLong("id")` | `routeAuthenticated` | Read-only | `VALIDATION_ERROR` / `FORBIDDEN` | Có | Có (chỉ JSON metadata) |
| `WF_PRELIMINARY` | `WorkflowSocketHandlers.handle` | `WorkflowProcessService.preliminary` | `DE_XUAT`: `NHAN_VIEN_DAO_TAO`, `NHAN_VIEN_CTSV`; `SO_BO_DAO_TAO`/`CTSV`: NV/Phó phòng tương ứng; `XU_LY_NGOAI_LE_SO_BO`: Phó phòng; `BAN_GIAO_KHOA`: `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` | `reqPositiveLong("studentId")`, `parseCommand` + `WorkflowFlow.validate` | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F1) |
| `WF_PLAN_STEP` | `WorkflowSocketHandlers.handle` | `WorkflowExtensions.round` | `CAU_HINH_KE_HOACH`/`KHAC_PHUC_KE_HOACH`: `GIAO_VU`; `THAM_DINH_KE_HOACH`: `PHO_KHOA`; `BGH_PHE_DUYET`/`BGH_TRA_LAI`: `BAN_GIAM_HIEU`; `TRINH_BGH`: `GIAO_VU`/`TRUONG_KHOA` | `reqPositiveLong("roundId")`, `parseCommand` | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F1) |
| `WF_DOSSIER_PROCESS` | `WorkflowSocketHandlers.handle` | `WorkflowProcessService.process` | `GIAO_VU` (vòng 1/2, trả cuối kỳ) / `PHO_PHONG_*` (ngoại lệ), scoped Khoa | `reqPositiveLong("dossierId")`, `parseCommand` | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F2–F3) |
| `WF_FINAL_REPORT` | `WorkflowSocketHandlers.handle` | `WorkflowProcessService.finalReport` | `SINH_VIEN` (chính chủ hồ sơ) | `reqPositiveLong("dossierId")`, `parseCommand`, `WorkflowEvidence.require` | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F6) |
| `WF_FINAL_CHECKLIST` | `WorkflowSocketHandlers.handle` | `WorkflowProcessService.finalChecklist` | `GIAO_VU` (scoped Khoa) | `reqPositiveLong("dossierId")`, `parseCommand`, đủ 6 mục checklist | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F6–F7) |
| `WF_DOSSIER_ADJUST` | `WorkflowSocketHandlers.handle` | `WorkflowExtensions.dossier` | Theo từng action điều chỉnh (`SINH_VIEN`, `GIAO_VU`, `PHO_KHOA`, `TRUONG_KHOA`, `BAN_GIAM_HIEU`, đơn vị/GV) | `reqPositiveLong("dossierId")`, `parseCommand` | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F4–F5) |
| `WF_DOSSIER_VERIFY` | `WorkflowSocketHandlers.verifyDossier` | `WorkflowStore.verifyDossier` | `NHAN_VIEN_CTSV`, `PHO_PHONG_CTSV` (CTSV); `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` (Đào tạo) | `reqPositiveLong("dossierId")`, `evidence` bắt buộc `<=4000`, `reason` bắt buộc khi `!passed` | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` (đã sửa) / `VALIDATION_ERROR` | Có | Có (F2) |
| `WF_DOSSIER_FACULTY_REVIEW` | `WorkflowSocketHandlers.facultyReviewDossier` | `WorkflowStore.reviewDossier` | `PHO_KHOA` | `reqPositiveLong("dossierId")`, `comment` bắt buộc `<=10000` | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F3) |
| `TRACKING_UNIT_CONFIRM` | `WorkflowSocketHandlers.unitConfirm` | `TrackingStore.unitConfirmResult` | `DON_VI_THUC_TAP` | `reqPositiveLong("dossierId")`, `note` tùy chọn (trim) | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F6) |
| `TRACKING_FACULTY_REVIEW` | `WorkflowSocketHandlers.trackingFacultyReview` | `TrackingStore.facultyReviewResult` | `PHO_KHOA` | `reqPositiveLong("dossierId")`, `comment` bắt buộc | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F7) |
| `TRACKING_FACULTY_APPROVE` | `WorkflowSocketHandlers.trackingFacultyApprove` | `TrackingStore.facultyApproveResult` | `TRUONG_KHOA` | `reqPositiveLong("dossierId")`, `approve` bắt buộc, `reason` bắt buộc khi `!approve` | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F7) |
| `TRACKING_ACADEMIC_RECORD` | `WorkflowSocketHandlers.trackingAcademicRecord` | `TrackingStore.academicRecordResult` | `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` | `reqPositiveLong("dossierId")`, `note` tùy chọn (trim) | `routeAuthenticated` | Có (`MUTATING_ACTIONS`) | `FORBIDDEN` / `VALIDATION_ERROR` | Có | Có (F8) |

## 3. Kiểm tra RBAC & Session

| Kịch bản | Kết quả | Chi tiết xác minh |
|---|---|---|
| Request không hợp lệ / token hết hạn / đã `LOGOUT` | **PASS** | `currentSession(token)` từ chối token giả và token đã `LOGOUT` (`WorkflowSocketMigrationSmoke`). |
| `SINH_VIEN` gọi `WF_CANDIDATES`, `WF_PRELIMINARY`, `WF_DOSSIER_VERIFY`, `TRACKING_UNIT_CONFIRM`, `TRACKING_FACULTY_APPROVE` | **PASS** | Bị Server từ chối trước khi thay đổi dữ liệu. |
| Truy cập chéo vai trò (`demo_pdt` -> `WF_DOSSIER_FACULTY_REVIEW`, `demo_truongkhoa` -> `TRACKING_ACADEMIC_RECORD`, `demo_giaovu` -> `TRACKING_FACULTY_REVIEW`) | **PASS** | Bị Server từ chối (`FORBIDDEN`). |
| Kiểm tra đồng bộ Swing UI & Server | **PASS** | `roleUiRbacSmoke` xác minh 15 vai trò và reset state khi login/logout tuần tự. |

## 4. Kiểm tra Idempotency & Correlation

| Kịch bản | Cơ chế | Kết quả |
|---|---|---|
| Gửi lặp cùng `requestId` (`WF_PRELIMINARY`) | `idemKey = token + "|" + action + "|" + reqId` trong `RequestDispatcher` (`TTL = 5 phút`, `MAX = 2000`) | **PASS** — chỉ ghi 1 transfer duy nhất. |
| Hai session khác nhau gửi cùng `requestId` (`demo_pdt` và `demo_ctsv`) | `idemKey` chứa `token` | **PASS** — không trả nhầm response giữa các session. |
| 18 client đồng thời gửi `WF_CANDIDATES` / `WF_ROUNDS` | `reqId` giữ nguyên xuyên suốt request/response | **PASS** — 18/18 khớp `requestId`. |
| Ngắt kết nối & kết nối lại (`pdtClient.close()` -> client mới dùng cùng token) | Session gắn với token ở Server | **PASS** — client kết nối lại vẫn gọi được `WF_CANDIDATES`. |

## 5. Lỗi phát hiện và cách xử lý trong Phase 10.3A.1
- **Lỗi phát hiện:** Trong `WorkflowSocketHandlers.verifyDossier(...)` (dòng 102), thông báo lỗi RBAC `"Vai trò hiện tại không được xác minh hồ sơ."` không chứa từ khóa `"không có quyền"` / `"quyền"` / `"chỉ dành cho"`, khiến `RequestDispatcher.classifyBusinessError(...)` phân loại thành `VALIDATION_ERROR` thay vì `FORBIDDEN` (và không ghi nhận `onSecurityEvent`).
- **Cách xử lý:** Đổi thông báo tại [WorkflowSocketHandlers.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/socket/WorkflowSocketHandlers.java#L102) thành `"Vai trò hiện tại không có quyền xác minh hồ sơ."` để khớp `ErrorCode.FORBIDDEN` như HTTP 403 của REST controller gốc.
- **Bổ sung test tại [WorkflowSocketMigrationSmoke.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/test/java/vn/quanlythuctap/server/WorkflowSocketMigrationSmoke.java):** thêm kiểm thử `WF_DOSSIER_VERIFY`, `TRACKING_UNIT_CONFIRM`, `TRACKING_FACULTY_REVIEW`, negative `dossierId`, missing `approve`, blank `resource`, cô lập idempotency giữa 2 session, token đã `LOGOUT`, và ngắt kết nối/kết nối lại.

## 6. Business & Client Regression Assessment
- **Business F1–F8:** Giữ nguyên hoàn toàn luồng F1 (Nhà trường đề xuất → PĐT & CTSV sơ tuyển → chuyển Khoa → Khoa tạo & duyệt kế hoạch → mở đăng ký), không gộp vai trò, không bỏ qua bước thẩm định/ký/đối soát, phân biệt rõ xét điều kiện tham gia thực tập (`SAVE_ELIGIBILITY` / `WF_PRELIMINARY`) với cấu hình tiêu chí đánh giá (`TrackingApiController` / `GradeService`).
- **Client `WorkflowWindow`:** Toàn bộ thao tác JSON (`load()`, `EVIDENCE_LIST`, và các action ghi) đi qua `UnifiedSocketClient` khi `socket != null`. `HttpClient` chỉ còn phục vụ `upload()` (`POST /api/minh-chung/{resource}/{id}` multipart/form-data) và fallback khi `socket == null` (`workflowUiSmoke`). Khi request Socket lỗi/timeout/hết hạn, `work(...)` hiển thị thông báo lỗi, đặt `"Thao tác chưa được lưu."` và giữ nguyên trạng thái UI.

## 7. Kết quả kiểm thử thực tế (sau sửa lỗi cuối cùng)
Lệnh chạy (`$env:INTERNSHIP_PASS_THRESHOLD = '5.0'`):
```powershell
.\gradlew.bat :server:workflowSocketMigrationSmoke :client:workflowWindowSocketUiSmoke :client:workflowUiSmoke :client:roleUiRbacSmoke :server:workflowSlideSmoke :server:apiSmoke :server:trackingSmoke :server:academicSocketMigrationSmoke :server:phase91AcceptanceSmoke :server:phase9HardeningSmoke :server:unifiedSocketSmoke :client:installDist :server:installUnifiedServerDist
```
- **Kết quả:** `BUILD SUCCESSFUL in 1m 38s` (23 actionable tasks: 15 executed, 8 up-to-date). Toàn bộ 13 tasks đều **PASS**.

## 8. Phạm vi thay đổi & Rủi ro còn tồn tại
- **Phạm vi:** Không thay đổi database schema, dữ liệu, `ProtocolEnvelope` framing (4 MB), hay xóa HTTP upload/download.
- **Rủi ro / phần chưa chạy trực tiếp:** Chưa chạy kiểm thử trực tiếp với MySQL 8 live và chưa chạy lại toàn bộ 34 bước E2E tuần tự qua `WorkflowWindow` Socket UI (các luồng F1–F8 được kiểm chứng qua `WorkflowSlideSmoke` ở tầng Service/REST và `WorkflowSocketMigrationSmoke` ở tầng Socket).

## 9. Kết luận
**GO cho Phase 10.3B** (chuyển chunked upload/download file sang Socket), với lưu ý giữ nguyên 4 MB frame limit cho kênh JSON và bổ sung kiểm thử MySQL 8 live + E2E đầy đủ sau khi hoàn thành Phase 10.3B.
