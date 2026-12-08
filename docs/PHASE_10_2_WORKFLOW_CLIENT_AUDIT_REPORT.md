# PHASE 10.2 — WORKFLOW CLIENT AUDIT & UNIFIED SOCKET MIGRATION ASSESSMENT

**Trạng thái:** AUDIT ONLY — KHÔNG SỬA CODE.  
**Ngày kiểm toán:** 2026-12-05.

---

## 1. Commit và trạng thái Git được kiểm toán

- **Nhánh:** `hailn` (`## hailn...origin/hailn`)
- **Commit hash:** `b5422bbfa6ee5e47a213db9dc75f0429f715815f`
- **Trạng thái working tree:** Sạch trước khi tạo báo cáo này.
- **Tài liệu nghiệp vụ đối chiếu:**
  - Bộ 28/30 slide `Phan_tich_nghiep_vu_quan_ly_thuc_tap.pptx` (nội dung đầy đủ đã cung cấp trực tiếp trong phiên làm việc) và `docs/DOI_CHIEU_TOAN_BO_SLIDE.md`.
  - *Ghi chú minh bạch:* Tệp `Quy_Trinh_Kiem_Thu_E2E_34_Buoc.docx` không tồn tại dưới dạng file nhị phân trong repo; bản đối chiếu 34 bước (1–34 + B1, B2) dưới đây được ánh xạ trực tiếp theo đúng phân đoạn bước 1–34 trong yêu cầu Phase 10.2 với mã nguồn thực tế tại commit `b5422bb`.

---

## 2. Danh sách file và lớp liên quan

- **Client:**
  - `client/.../WorkflowWindow.java` (103 dòng — `HttpClient`, `multipart/form-data`, 3 hàng đợi: Hồ sơ / Xét sơ bộ / Kế hoạch)
  - `client/.../ClientController.java` (`openWorkflow()`, `apiUrl`)
  - `client/.../UnifiedRemoteAdapter.java`, `common/.../UnifiedSocketClient.java`, `common/.../ProtocolEnvelope.java`
- **Server Socket Gateway:**
  - `server/.../socket/RequestDispatcher.java` (361 dòng), `UnifiedSocketServer.java`, `AcademicSocketHandlers.java`
- **Server REST Controllers (đang được `WorkflowWindow` & Web UI gọi):**
  - `server/.../controller/WorkflowProcessController.java` (`/api/quy-trinh/*`)
  - `server/.../controller/WorkflowEvidenceController.java` (`/api/minh-chung/*`)
  - `server/.../controller/WorkflowApiController.java` (`/api/rounds/*`, `/api/dossiers/*`, `/api/me/ket-qua`, ...)
  - `server/.../theodoi/TrackingApiController.java` (`/api/tracking/*`)
  - `server/.../controller/InternshipController.java` (RMI & Core Socket auth/session/rounds/dossiers)
- **Business Services & Repositories:**
  - `server/.../model/WorkflowProcessService.java`, `WorkflowExtensions.java`, `WorkflowFlow.java`, `WorkflowIntegrity.java`, `WorkflowPipeline.java`, `WorkflowEvidence.java`
  - `server/.../model/WorkflowStore.java`, `DemoStore.java`, `MysqlStore.java` (`DbMonitor`)
  - `server/.../theodoi/TrackingStore.java`, `DemoTrackingDao.java`, `MysqlTrackingDao.java` (`DbMonitor`), `TrackingCalculations.java`

---

## 3. Sơ đồ kiến trúc Workflow Client hiện tại

```text
[InternshipView / ClientController]
   ├── (Đã qua Socket) ──► UnifiedRemoteAdapter ──► UnifiedSocketClient (TCP/TLS 9443) ──► RequestDispatcher
   ├── (Đã qua Socket) ──► AcademicCatalogApi   ──► UnifiedSocketClient (TCP/TLS 9443) ──► AcademicSocketHandlers
   └── (CÒN DÙNG REST) ──► WorkflowWindow.java  ──► java.net.http.HttpClient (HTTP 8080, Bearer token)
                              ├── /api/quy-trinh/*          ──► WorkflowProcessController ──► WorkflowProcessService / WorkflowExtensions
                              ├── /api/minh-chung/* (20MB)  ──► WorkflowEvidenceController──► WorkflowEvidence ──► data/workflow-files + WorkflowPipeline
                              ├── /api/rounds/{id}/status   ──► WorkflowApiController     ──► InternshipController / WorkflowStore
                              ├── /api/dossiers/{id}/*      ──► WorkflowApiController     ──► WorkflowStore
                              └── /api/tracking/dossiers/*  ──► TrackingApiController     ──► TrackingStore (DemoTrackingDao / MysqlTrackingDao)
```

---

## 4. Bản đồ REST Endpoint mà `WorkflowWindow` đang gọi

| # | HTTP Method & URL | Payload / Params | Quyền Server kiểm tra | Service / Store xử lý |
| --- | --- | --- | --- | --- |
| 1 | `GET /api/quy-trinh/ho-so` | Header `Authorization: Bearer` | Mọi actor trong phạm vi hồ sơ của mình | `WorkflowProcessService.cases(actor)` |
| 2 | `GET /api/quy-trinh/so-bo` | Header `Authorization: Bearer` | `GIAO_VU`, `PHO_KHOA`, `TRUONG_KHOA`, `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `NHAN_VIEN_CTSV`, `PHO_PHONG_CTSV`, `BAN_GIAM_HIEU`, `QUAN_TRI` (scope Khoa cho nhóm Khoa) | `WorkflowProcessService.candidates(actor)` |
| 3 | `GET /api/quy-trinh/dot` | Header `Authorization: Bearer` | Theo phạm vi `store.listPlanRounds(actor)` | `WorkflowProcessService.rounds(actor)` |
| 4 | `POST /api/quy-trinh/so-bo/{student}` | `Command(action, note, evidence, result, deadline, checklist, data)` | `DE_XUAT`, `SO_BO_DAO_TAO`, `SO_BO_CTSV`, `XU_LY_NGOAI_LE_SO_BO`, `BAN_GIAO_KHOA` | `WorkflowProcessService.preliminary(...)` |
| 5 | `POST /api/quy-trinh/dot/{id}/ke-hoach` | `Command` | `CAU_HINH_KE_HOACH`, `THAM_DINH_KE_HOACH`, `BGH_PHE_DUYET`, `BGH_TRA_LAI`, `KHAC_PHUC_KE_HOACH` | `WorkflowExtensions.round(...)` |
| 6 | `PUT /api/rounds/{id}/status` | `{"status": "..."}` | `DA_PHE_DUYET`/`TU_CHOI`: `TRUONG_KHOA`,`QUAN_TRI`; khác: `NHAN_VIEN_DAO_TAO`,`PHO_PHONG_DAO_TAO`,`GIAO_VU`,`QUAN_TRI` | `InternshipController.changePlanRoundStatus(...)` |
| 7 | `POST /api/quy-trinh/ho-so/{dossier}` | `Command` (`KIEM_TRA_VONG_1`, `KIEM_TRA_VONG_2`, `TRA_BO_SUNG`, `XU_LY_NGOAI_LE`, `TRA_HO_SO_CUOI_KY`) | `GIAO_VU`, `PHO_PHONG_*` | `WorkflowProcessService.process(...)` |
| 8 | `POST /api/dossiers/{id}/verification` | `{"passed", "reason", "evidence", "result", "deadline", "taskDeadline"}` | `NHAN_VIEN_CTSV`, `PHO_PHONG_CTSV`, `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` | `WorkflowStore.verifyDossier(...)` |
| 9 | `POST /api/dossiers/{id}/faculty-review` | `{"comment"}` | `PHO_KHOA` | `WorkflowStore.reviewDossier(...)` |
| 10 | `POST /api/dossiers/{id}/decision` | `{"approve", "reason"}` | `TRUONG_KHOA` | `InternshipController.decide(...)` |
| 11 | `POST /api/quy-trinh/ho-so/{dossier}/bao-cao` | `Command` | `SINH_VIEN` (chủ hồ sơ) | `WorkflowProcessService.finalReport(...)` |
| 12 | `POST /api/quy-trinh/ho-so/{dossier}/kiem-tra-cuoi-ky` | `Command` (checklist 6 mục) | `GIAO_VU` (scope Khoa) | `WorkflowProcessService.finalChecklist(...)` |
| 13 | `POST /api/quy-trinh/ho-so/{dossier}/dieu-chinh` | `Command` (`TONG_HOP_DON_VI`, `TRA_LAI_TONG_HOP`, `DE_NGHI_DIEU_CHINH`, `THAM_DINH_DIEU_CHINH`, `TU_CHOI_DIEU_CHINH`, `PHE_DUYET_DIEU_CHINH`, `GIOI_THIEU_DON_VI`, `GIA_HAN_TIM_DON_VI`, `DUNG_HO_SO`, `CHI_DAO_BGH`) | Từng case trong `WorkflowExtensions.dossier(...)` | `WorkflowExtensions.dossier(...)` |
| 14 | `POST /api/tracking/dossiers/{id}/result/unit-confirm` | `{"note"}` | `DON_VI_THUC_TAP` | `TrackingStore.unitConfirmResult(...)` |
| 15 | `POST /api/tracking/dossiers/{id}/result/faculty-review` | `{"comment"}` | `PHO_KHOA` | `TrackingStore.facultyReviewResult(...)` |
| 16 | `POST /api/tracking/dossiers/{id}/result/faculty-approve` | `{"approve", "reason"}` | `TRUONG_KHOA` | `TrackingStore.facultyApproveResult(...)` |
| 17 | `POST /api/tracking/dossiers/{id}/result/academic-record` | `{"note"}` | `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` | `TrackingStore.academicRecordResult(...)` |
| 18 | `GET /api/minh-chung/{resource}/{id}` | Path `ho-so` \| `sinh-vien`, `id` | `WorkflowEvidence.key(actor, resource, id)` | `WorkflowEvidence.list(...)` |
| 19 | `POST /api/minh-chung/{resource}/{id}` | `multipart/form-data` (`file` ≤ 20 MB, `category`) | Cấm `BAN_GIAM_HIEU`, `HANH_CHINH`, `PHO_KHOA`, `TRUONG_KHOA` | `WorkflowEvidence.upload(...)` |

---

## 5. Bản đồ Socket Action hiện có (`RequestDispatcher`)

`RequestDispatcher.java` hiện đã có **45 action** chia 4 nhóm:
- **Auth & Core (16):** `PING`, `LOGIN`, `LOGOUT`, `ME`, `ROUNDS`, `ORGANISATIONS`, `DOSSIERS`, `SUBMIT_DOSSIER`, `DECIDE_DOSSIER`, `PLAN_ROUNDS`, `DEPARTMENTS`, `STUDENTS`, `ELIGIBILITY`, `CREATE_PLAN_ROUND`, `CHANGE_PLAN_ROUND_STATUS`, `SAVE_ELIGIBILITY`.
- **Document VB-01..03 (11):** `DOC_DOSSIERS`, `DOC_TEMPLATES`, `DOC_VERSIONS`, `DOC_CREATE`, `DOC_SUBMIT`, `DOC_SIGN`, `DOC_CHECK_ADMIN`, `DOC_RETURN`, `DOC_STAMP`, `DOC_ISSUE`, `DOC_RECEIVE`.
- **Grade HAI-01..03 (6):** `GRADE_GROUPS`, `GRADE_VIEW`, `GRADE_PREVIEW`, `GRADE_SUBMIT`, `GRADE_CONFIGURE`, `GRADE_SAVE`.
- **Academic Phase 10.1 (13):** `CATALOG_LIST`, `CATALOG_CREATE`, `CATALOG_UPDATE`, `CATALOG_CHANGE_STATUS`, `COURSE_CLASS_LIST`, `TEACHER_LIST`, `COURSE_CLASS_CREATE`, `COURSE_CLASS_UPDATE`, `COURSE_CLASS_ASSIGN_TEACHER`, `COURSE_CLASS_CHANGE_STATUS`, `CLASS_ROSTER_LIST`, `CLASS_ROSTER_ADD`, `CLASS_ROSTER_CHANGE_STATUS`.

---

## 6. Bảng đối chiếu 34 bước nghiệp vụ (1–34 + B1, B2)

| Bước | Tài khoản / Vai trò | Nghiệp vụ | Client window / action hiện tại | REST endpoint hiện tại | Socket action hiện có | Còn thiếu cho Client | Service xử lý |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **1–4** | `NHAN_VIEN_DAO_TAO`, `NHAN_VIEN_CTSV`, `PHO_PHONG_*` | Đề xuất SV, xét sơ bộ Học vụ & CTSV, xử lý ngoại lệ sơ bộ, bàn giao Khoa | `WorkflowWindow` (`mode=Xét sơ bộ`: `DE_XUAT`, `SO_BO_DAO_TAO`, `SO_BO_CTSV`, `XU_LY_NGOAI_LE_SO_BO`, `BAN_GIAO_KHOA`) | `GET /api/quy-trinh/so-bo`, `POST /api/quy-trinh/so-bo/{student}` | *Chưa có* | `WF_CANDIDATES`, `WF_PRELIMINARY` | `WorkflowProcessService` |
| **5–10** | `GIAO_VU`, `PHO_KHOA`, `TRUONG_KHOA`, `BAN_GIAM_HIEU`, `NHAN_VIEN_DAO_TAO` | Tạo đợt, cấu hình/thẩm định/duyệt kế hoạch, mở đăng ký, xét điều kiện | `InternshipView` (Tạo đợt, Xét ĐK) + `WorkflowWindow` (`mode=Kế hoạch`: `CAU_HINH_KE_HOACH`, `GUI_DUYET_DOT`, `THAM_DINH_KE_HOACH`, `PHE_DUYET_DOT`, `BGH_*`, `MO_DANG_KY`) | `POST/PUT /api/rounds*`, `GET /api/quy-trinh/dot`, `POST /api/quy-trinh/dot/{id}/ke-hoach` | `CREATE_PLAN_ROUND`, `CHANGE_PLAN_ROUND_STATUS`, `SAVE_ELIGIBILITY` | `WF_ROUNDS`, `WF_PLAN_STEP` | `InternshipController`, `WorkflowExtensions`, `WorkflowStore` |
| **11–17** | `SINH_VIEN`, `GIAO_VU`, `NHAN_VIEN_DAO_TAO`, `NHAN_VIEN_CTSV`, `PHO_KHOA`, `TRUONG_KHOA` | SV nộp hồ sơ, GV vòng 1/2, PĐT/CTSV xác minh 2 cấp, Phó khoa thẩm định, Trưởng khoa duyệt | `InternshipView` (`Nộp hồ sơ`, `Duyệt`/`Từ chối`) + `WorkflowWindow` (`KIEM_TRA_VONG_1`, `KIEM_TRA_VONG_2`, `TRA_BO_SUNG`, `VERIFY`, `REVIEW`, `APPROVE`, `REJECT`) | `POST /api/dossiers`, `GET/POST /api/quy-trinh/ho-so*`, `POST /api/dossiers/{id}/verification`, `faculty-review`, `decision` | `SUBMIT_DOSSIER`, `DECIDE_DOSSIER` | `WF_CASES`, `WF_DOSSIER_PROCESS`, `WF_DOSSIER_VERIFY`, `WF_FACULTY_REVIEW` | `WorkflowProcessService`, `WorkflowStore`, `InternshipController` |
| **18–21** | `GIAO_VU`, `TRUONG_KHOA`, `HANH_CHINH`, `DON_VI_THUC_TAP` | Giấy giới thiệu (VB-03), ký, Hành chính kiểm tra/đóng dấu/phát hành, ĐV tiếp nhận & phân công QLTT/GVHD | `DocumentClientMain` (VB-03) + Web UI cho tiếp nhận đơn vị | `POST /api/van-ban/*`, `POST /api/dossiers/{id}/intake`, `GET /unit-contacts`, `POST /unit-decision` | `DOC_*` đã có đủ cho VB-03 | ĐV tiếp nhận (`/intake`, `/unit-contacts`, `/unit-decision`) nếu đưa lên Swing | `DocumentService`, `WorkflowStore` |
| **22–23** | `SINH_VIEN`, `NHAN_VIEN_CTSV`, `NGUOI_HUONG_DAN` | Tạo & ký đề cương 3 bên (VB-01, VB-02) | `DocumentClientMain` (`VB01` socket) | `POST /api/van-ban/*` | `DOC_CREATE`, `DOC_SUBMIT`, `DOC_SIGN` đã có | Nối `DocumentClientMain` sang `UnifiedSocketClient` (ngoài phạm vi `WorkflowWindow`) | `DocumentService`, `DocumentRepository` |
| **24–28** | `GIAO_VU`, `NGUOI_QUAN_LY_THUC_TAP`, `NGUOI_HUONG_DAN`, `SINH_VIEN`, `DON_VI_THUC_TAP` | B24: Cấu hình tiêu chí; B25–27: Lịch biểu, nhật ký/chuyên cần, đánh giá 2 phiếu; B28: Tổng hợp ĐV & ĐV xác nhận hoàn thành | `WorkflowWindow` (`TONG_HOP_DON_VI`, `UNIT_CONFIRM`, `TRA_LAI_TONG_HOP`); phần lịch/nhật ký/tiêu chí/2 phiếu hiện ở Web UI | `/api/tracking/rounds/{id}/criteria`, `/schedules`, `/logs*`, `/evaluations/*`, `POST /api/quy-trinh/ho-so/{id}/dieu-chinh`, `/result/unit-confirm` | *Chưa có* | `WF_DOSSIER_ADJUST`, `TRACKING_UNIT_CONFIRM` (cho `WorkflowWindow`); nhóm `TRACKING_*` cho màn hình theo dõi riêng | `TrackingStore`, `WorkflowExtensions` |
| **29–34** | `SINH_VIEN`, `GIAO_VU`, `PHO_KHOA`, `TRUONG_KHOA`, `NHAN_VIEN_DAO_TAO` | SV nộp báo cáo cuối kỳ, GV kiểm tra 6 mục, Phó khoa thẩm định, Trưởng khoa duyệt, PĐT ghi nhận, SV tra cứu kết quả | `WorkflowWindow` (`REPORT`, `FINAL_CHECK`, `TRA_HO_SO_CUOI_KY`, `FINAL_REVIEW`, `FINAL_APPROVE`, `FINAL_RETURN`, `RECORD`); tra cứu SV ở Web UI | `/api/quy-trinh/ho-so/{id}/bao-cao`, `/kiem-tra-cuoi-ky`, `/api/tracking/dossiers/{id}/result/*`, `GET /api/me/ket-qua` | *Chưa có* | `WF_FINAL_REPORT`, `WF_FINAL_CHECKLIST`, `TRACKING_FACULTY_REVIEW`, `TRACKING_FACULTY_APPROVE`, `TRACKING_ACADEMIC_RECORD`, `STUDENT_RESULTS` | `WorkflowProcessService`, `TrackingStore`, `WorkflowStore` |
| **B1–B2** | `SINH_VIEN`, `GIAO_VU`, `PHO_KHOA`, `TRUONG_KHOA`, `BAN_GIAM_HIEU` | B1: Đề nghị đổi đơn vị/GVHD/sự cố; B2: Dashboard & chỉ đạo BGH | `WorkflowWindow` (`DE_NGHI_DIEU_CHINH`, `THAM_DINH_DIEU_CHINH`, `TU_CHOI_DIEU_CHINH`, `PHE_DUYET_DIEU_CHINH`, `CHI_DAO_BGH`) | `POST /api/quy-trinh/ho-so/{id}/dieu-chinh`, `GET /api/quy-trinh/dieu-hanh` | *Chưa có* | `WF_DOSSIER_ADJUST`, `WF_EXECUTIVE_REPORT` | `WorkflowExtensions`, `WorkflowProcessService` |

---

## 7. Danh sách Socket Action cần bổ sung cho `WorkflowWindow` (Phase 10.3+)

1. **Hàng đợi & Quy trình (`WorkflowProcessService` + `WorkflowExtensions`):**
   - `WF_CASES`, `WF_CANDIDATES`, `WF_ROUNDS` (tái sử dụng `WorkflowProcessService`)
   - `WF_PRELIMINARY` *(idempotent)*
   - `WF_PLAN_STEP` *(idempotent)*
   - `WF_DOSSIER_PROCESS` *(idempotent)*
   - `WF_DOSSIER_VERIFY` *(idempotent)* — gọi `WorkflowStore.verifyDossier(...)`
   - `WF_DOSSIER_FACULTY_REVIEW` *(idempotent)* — gọi `WorkflowStore.reviewDossier(...)`
   - `WF_FINAL_REPORT` *(idempotent)*
   - `WF_FINAL_CHECKLIST` *(idempotent)*
   - `WF_DOSSIER_ADJUST` *(idempotent)*
2. **Kết quả & Xác nhận (`TrackingStore`):**
   - `TRACKING_UNIT_CONFIRM` *(idempotent)*
   - `TRACKING_FACULTY_REVIEW` *(idempotent)*
   - `TRACKING_FACULTY_APPROVE` *(idempotent)*
   - `TRACKING_ACADEMIC_RECORD` *(idempotent)*
3. **Minh chứng (`WorkflowEvidence`):**
   - `EVIDENCE_LIST`
   - `EVIDENCE_UPLOAD_INIT`, `EVIDENCE_UPLOAD_CHUNK`, `EVIDENCE_UPLOAD_COMMIT` *(idempotent)*
   - `EVIDENCE_DOWNLOAD_CHUNK`

*(Lưu ý: `CHANGE_PLAN_ROUND_STATUS` và `DECIDE_DOSSIER` đã có sẵn trong `RequestDispatcher`, có thể tái sử dụng trực tiếp).*

---

## 8. Đánh giá Upload/Download Minh chứng & Chunked Transfer

- **Hiện trạng (`WorkflowEvidence.java`):**
  - Cho phép dung lượng **1 byte – 20 MB** (`dòng 35`), phân loại bắt buộc thuộc 7 nhóm: `HOC_VU`, `CTSV`, `BAO_CAO`, `XAC_NHAN_DON_VI`, `BIEN_BAN`, `PHU_LUC`, `SAN_PHAM`.
  - File vật lý lưu bất biến bằng UUID tại `WORKFLOW_UPLOAD_DIR` (`data/workflow-files/<uuid>`), metadata (`Asset`: `id`, `filename`, `sha256`, `size`, `category`, `version`, `uploadedBy`, `at`) lưu vào `WorkflowPipeline` kèm `transfer(...)` trong transaction khóa dòng.
  - Quyền đọc/ghi kiểm tra qua `WorkflowEvidence.key(actor, resource, id)`; cấm `BAN_GIAM_HIEU`, `HANH_CHINH`, `PHO_KHOA`, `TRUONG_KHOA` upload thay người lập (`dòng 34`).
- **Vấn đề khi chuyển qua Socket:**
  - `ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES` hiện là **4 MB** (`4 * 1024 * 1024`). Nếu gửi file 20 MB trong 1 frame JSON Base64 (~26.7 MB) sẽ bị từ chối.
- **Phương án đề xuất (Chunked Transfer qua Socket — chưa triển khai):**
  - Chia file thành từng chunk **1 MB raw** (~1.34 MB Base64, nằm gọn trong giới hạn 4 MB frame):
    1. `EVIDENCE_UPLOAD_INIT`: gửi `resource`, `id`, `filename`, `category`, `totalSize`, `sha256` → Server kiểm tra quyền trước (`key(...)` + role + size $\le 20$ MB), trả `uploadId`, tạo file tạm `.part`.
    2. `EVIDENCE_UPLOAD_CHUNK`: gửi `uploadId`, `offset`, `dataBase64` → Server kiểm tra tổng dung lượng không vượt `totalSize` & `20 MB`.
    3. `EVIDENCE_UPLOAD_COMMIT`: Server kiểm tra đủ `totalSize` và khớp `sha256`, di chuyển `.part` → `ROOT.resolve(uuid)`, gọi `WorkflowPipeline.change(...)` lưu `Asset` + lịch sử, trả `Asset`. Nếu lỗi/timeout ở bất kỳ bước nào, dọn file tạm `.part` mà không làm hỏng `WorkflowPipeline`!
  - Tương tự cho `EVIDENCE_DOWNLOAD_CHUNK` (`resource`, `id`, `uuid`, `offset`, `chunkSize`) để hỗ trợ tải file tới 20 MB mà không nâng trần frame 4 MB.

---

## 9. Ma trận quyền theo nghiệp vụ (Đối chiếu 13 chủ thể theo Slide)

- Mọi quyền trên Server (`WorkflowProcessService`, `WorkflowExtensions`, `WorkflowEvidence`, `WorkflowApiController`, `TrackingApiController`, `InternshipController`) **đã tách biệt chặt chẽ** theo đúng 13 chủ thể + `GIANG_VIEN_HUONG_DAN` + `QUAN_TRI`, kèm scope Khoa/đơn vị/chủ hồ sơ.
- Trên Client, `InternshipView` (sau Phase 10.1.1) đã ẩn/hiện tab và nút đúng vai trò; `WorkflowWindow` cũng lọc danh sách `actions` theo `role` và `stage`, đồng thời Server vẫn kiểm tra lại toàn bộ quyền (defense-in-depth). Không cần thay đổi RBAC.

---

## 10. Rủi ro tương thích và bảo toàn dữ liệu

1. **Rủi ro mất/lệch file minh chứng khi upload dở dang:** Nếu không dùng file tạm + commit nguyên tử (`SHA-256` + `WorkflowPipeline.change`), file hỏng có thể lọt vào `data/workflow-files` hoặc làm sai `version`. **Biện pháp:** Dùng cơ chế Init/Chunk/Commit có kiểm tra `SHA-256` và dọn file `.part` khi hủy/timeout.
2. **Rủi ro timeout trên `UnifiedSocketClient` (`15s`):** Các thao tác tổng hợp hoặc upload nhiều chunk cần chạy từng chunk nhỏ (1 MB) trong `SwingWorker`, tránh timeout 1 frame lớn.
3. **Rủi ro idempotency khi retry:** Tất cả action ghi (`WF_*`, `TRACKING_*`, `EVIDENCE_UPLOAD_COMMIT`) bắt buộc đưa vào `RequestDispatcher.MUTATING_ACTIONS` để tránh ghi trùng bản ghi `Transfer` trong `WorkflowPipeline`.
4. **Rủi ro tương thích Web UI & HTTP smoke tests:** Tuyệt đối giữ nguyên toàn bộ `@RestController` hiện hữu trong quá trình migrate Client.

---

## 11. Kế hoạch chia nhỏ triển khai (Đề xuất)

- **Phase 10.3A — Chuyển toàn bộ thao tác JSON của `WorkflowWindow` sang Socket:**
  - Thêm `WF_*` và `TRACKING_UNIT_CONFIRM` / `FACULTY_REVIEW` / `FACULTY_APPROVE` / `ACADEMIC_RECORD` vào `RequestDispatcher` + `MUTATING_ACTIONS`.
  - Chuyển `WorkflowWindow.load()` và `WorkflowWindow.perform()` sang `UnifiedSocketClient` (giữ nguyên UI/hành vi).
- **Phase 10.3B — Chuyển Upload/Download Minh chứng (`WorkflowEvidence`) sang Chunked Socket:**
  - Triển khai `EVIDENCE_LIST`, `EVIDENCE_UPLOAD_INIT/CHUNK/COMMIT`, `EVIDENCE_DOWNLOAD_CHUNK`.
  - Chuyển `WorkflowWindow.upload()` sang `UnifiedSocketClient`, xóa hoàn toàn `HttpClient` khỏi `WorkflowWindow.java`.
- **Phase 10.4 (Tùy chọn sau 10.3) — Hợp nhất `DocumentClientMain` & `GradeClientMain` sang `UnifiedSocketClient`.**

---

## 12. Danh sách kiểm thử cần bổ sung khi triển khai Phase 10.3

1. `WorkflowSocketMigrationSmoke`: Kiểm thử toàn bộ các action `WF_*` và `TRACKING_*` cho đủ 3 hàng đợi (`Hồ sơ`, `Xét sơ bộ`, `Kế hoạch`), xác minh `WorkflowPipeline` stage & transfer history, RBAC từng vai trò, và idempotency.
2. `EvidenceChunkSocketSmoke`: Upload file nhỏ (1 KB), file lớn (> 4 MB, ví dụ 6 MB để vượt ngưỡng 4 MB frame cũ), chặn file > 20 MB, chặn sai category, chặn sai quyền (`TRUONG_KHOA`/`HANH_CHINH`/`BAN_GIAM_HIEU`), kiểm tra `SHA-256` khớp 100% khi download lại.
3. `WorkflowWindowSocketUiSmoke`: Chạy `WorkflowWindow` qua `UnifiedSocketServer` với **0 HTTP server** cho 15 vai trò, kết hợp chạy lại toàn bộ regression tests (`workflowUiSmoke`, `apiSmoke`, `trackingSmoke`, `workflowSlideSmoke`, `roleUiRbacSmoke`).

---

## 13. Kết luận

- **Đủ điều kiện để lập kế hoạch và triển khai Phase 10.3A (JSON workflow) và Phase 10.3B (Chunked Evidence upload/download)** sau khi bạn phê duyệt.
- Các quy trình nghiệp vụ F1–F8, phân quyền 13 chủ thể và cấu trúc `WorkflowPipeline` / `WorkflowEvidence` trên Server đã hoàn chỉnh và tái sử dụng được 100% qua `RequestDispatcher` mà không làm thay đổi quy trình vận hành của nhà trường.
