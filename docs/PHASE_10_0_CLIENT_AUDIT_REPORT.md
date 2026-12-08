# PHASE 10.0 — CLIENT AUDIT & SOCKET MIGRATION ASSESSMENT

Ngày kiểm tra: 2026-12-05 (nhánh `hailn`, commit nền `c0835bb7b11a9a211eab974c8d690e15f3d12820`).  
Phạm vi: **Chỉ kiểm tra và lập báo cáo**, không sửa code, không xóa REST API, không đổi DB schema, không đổi giao diện và không đổi nghiệp vụ F1–F8.

---

## 1. Tổng quan kiến trúc Client

Module `client` (`client/build.gradle`) có 3 entry point Swing độc lập và 4 cửa sổ con mở từ `ClientMain`:

1. **Entry point chính — `vn.quanlythuctap.client.ClientMain`** (`ClientMain.java:7-36`):
   - Đọc cấu hình từ `ClientConfig.load(args)` (`ClientConfig.java:36-139`, hỗ trợ `DEVELOPMENT`, `TEST`, `PRODUCTION`).
   - Khởi tạo `InternshipView` và `ClientController(view, config)`.
   - **Đăng nhập & Session:** `ClientController.signIn()` (`ClientController.java:110-130`) mở `UnifiedSocketClient` qua `config.createSocketClient()`, gắn `StateListener` cập nhật thanh trạng thái kết nối, bọc vào `UnifiedRemoteAdapter(socketClient)` và gọi `LOGIN`.
   - **Xử lý lỗi / timeout / mất kết nối:** Mọi tác vụ mạng chạy trên `SwingWorker` trong `ClientController.work(...)` (`ClientController.java:488-535`). `UnifiedSocketClient` hỗ trợ `connectTimeoutMs`, `readTimeoutMs` và `reconnectEnabled` (tối đa `maxReconnectAttempts`). Khi phiên hết hạn hoặc `RemoteException`, `ClientController` đưa UI về màn hình login.
   - **Điểm tồn đọng:** `ClientController` vẫn giữ `apiUrl` (`config.apiUrl()`, mặc định `http/https://<host>:8080`) để truyền cho 4 cửa sổ con qua `AcademicCatalogApi` và `WorkflowWindow`.

2. **2 Entry point Socket phân hệ cũ (chưa hợp nhất vào `UnifiedSocketClient`):**
   - `DocumentClientMain` (`DocumentClientMain.java:18-233`): Dùng `DocumentSocketClient` (`VB01`, cổng `9090`, plaintext TCP, response qua `ObjectInputStream`).
   - `GradeClientMain` (`GradeClientMain.java:21-245`): Dùng `GradeSocketClient` (`HAI1`, cổng `9091`, plaintext TCP, response qua `ObjectInputStream`).

---

## 2. Danh sách toàn bộ REST / HTTP / RMI Dependency trong `client/`

Quét toàn bộ `client/src/main/java`: **Không còn `LocateRegistry` (RMI)** trong `client/`, nhưng vẫn còn **2 thành phần dùng `java.net.http.HttpClient` (HTTP/REST)** và **1 lớp adapter mang chữ ký `InternshipRemote` / `RemoteException`**:

| File | Class / Method | Công nghệ | Chức năng phụ thuộc |
| --- | --- | --- | --- |
| `client/.../AcademicCatalogApi.java` | `AcademicCatalogApi.send(...)` (dòng 20, 83-108) | `java.net.http.HttpClient` | Toàn bộ CRUD danh mục học vụ, lớp học phần, danh sách SV trong lớp |
| `client/.../AcademicCatalogWindow.java` | `load()`, `save()`, `changeStatus()` (dòng 165, 166, 249, 286) | Qua `AcademicCatalogApi` | Quản lý Học kỳ (`hoc-ky`), Học phần (`hoc-phan`), Khoa (`khoa`) |
| `client/.../CourseClassWindow.java` | `loadReference()`, `loadClasses()`, `save()`, `assignTeacher()`, `changeStatus()` (dòng 119, 120, 155, 245, 267, 280) | Qua `AcademicCatalogApi` | Quản lý Lớp học phần (`lop-hoc-phan`), danh sách giảng viên (`giang-vien`) |
| `client/.../ClassRosterWindow.java` | `load()`, `addStudents()`, `changeStatus()` (dòng 98, 143, 160) | Qua `AcademicCatalogApi` | Danh sách sinh viên trong lớp (`lop-hoc-phan/{id}/sinh-vien`) |
| `client/.../WorkflowWindow.java` | `call(...)` (dòng 20, 101), `upload()` (dòng 98-99), `load()`, `perform()` | `java.net.http.HttpClient` trực tiếp + `multipart/form-data` | Quy trình F1–F8 (`quy-trinh/*`), minh chứng (`minh-chung/*`), chuyển trạng thái đợt/hồ sơ/tracking |
| `client/.../UnifiedRemoteAdapter.java` | Toàn bộ class (dòng 18-139) | `UnifiedSocketClient` (không còn RMI) | Vẫn `implements InternshipRemote` và ném `RemoteException` để tương thích `ClientController` |
| `client/.../ClientConfig.java` | `apiUrl` (dòng 131-135) | URL HTTP/HTTPS cổng `8080` | Cung cấp `baseUrl` cho `AcademicCatalogApi` và `WorkflowWindow` |

> **Lưu ý thêm:** `DocumentClientMain` (`DocumentSocketClient`) và `GradeClientMain` (`GradeSocketClient`) tuy không dùng REST/RMI nhưng đang dùng Socket protocol cũ (`VB01`/`HAI1`, không TLS, `ObjectInputStream`), dù `RequestDispatcher` trên Server đã có sẵn `DOC_*` và `GRADE_*`.

---

## 3. Bảng đối chiếu REST API với Socket Action hiện có (`RequestDispatcher`)

Hiện `RequestDispatcher.java` (`server/.../socket/RequestDispatcher.java:181-265`) có các action:
- Core: `PING`, `LOGIN`, `LOGOUT`, `ME`, `ROUNDS`, `ORGANISATIONS`, `DOSSIERS`, `SUBMIT_DOSSIER`, `DECIDE_DOSSIER`, `PLAN_ROUNDS`, `DEPARTMENTS`, `STUDENTS`, `ELIGIBILITY`, `CREATE_PLAN_ROUND`, `CHANGE_PLAN_ROUND_STATUS`, `SAVE_ELIGIBILITY`
- Document: `DOC_DOSSIERS`, `DOC_TEMPLATES`, `DOC_VERSIONS`, `DOC_CREATE`, `DOC_SUBMIT`, `DOC_SIGN`, `DOC_CHECK_ADMIN`, `DOC_RETURN`, `DOC_STAMP`, `DOC_ISSUE`, `DOC_RECEIVE`
- Grade: `GRADE_GROUPS`, `GRADE_VIEW`, `GRADE_PREVIEW`, `GRADE_SUBMIT`, `GRADE_CONFIGURE`, `GRADE_SAVE`

### Đối chiếu với các endpoint mà 4 cửa sổ REST đang gọi:

| Cửa sổ Client | REST Endpoint đang gọi | Socket Action hiện có | Trạng thái |
| --- | --- | --- | --- |
| `AcademicCatalogWindow` | `GET /api/{hoc-ky\|hoc-phan\|khoa}` | *Chưa có* | **Thiếu** |
| `AcademicCatalogWindow` | `POST /api/{hoc-ky\|hoc-phan\|khoa}` | *Chưa có* | **Thiếu** |
| `AcademicCatalogWindow` | `PUT /api/{hoc-ky\|hoc-phan\|khoa}/{id}` | *Chưa có* | **Thiếu** |
| `AcademicCatalogWindow` | `PUT /api/{hoc-ky\|hoc-phan\|khoa}/{id}/status` | *Chưa có* | **Thiếu** |
| `CourseClassWindow` | `GET /api/giang-vien` | *Chưa có* | **Thiếu** |
| `CourseClassWindow` | `GET /api/lop-hoc-phan?...` | *Chưa có* | **Thiếu** |
| `CourseClassWindow` | `POST /api/lop-hoc-phan`, `PUT /api/lop-hoc-phan/{id}` | *Chưa có* | **Thiếu** |
| `CourseClassWindow` | `PUT /api/lop-hoc-phan/{id}/giang-vien` | *Chưa có* | **Thiếu** |
| `CourseClassWindow` | `PUT /api/lop-hoc-phan/{id}/status` | *Chưa có* | **Thiếu** |
| `ClassRosterWindow` | `GET /api/lop-hoc-phan/{id}/sinh-vien?includeDaRut=...` | *Chưa có* | **Thiếu** |
| `ClassRosterWindow` | `POST /api/lop-hoc-phan/{id}/sinh-vien` | *Chưa có* | **Thiếu** |
| `ClassRosterWindow` | `PUT /api/lop-hoc-phan/{id}/sinh-vien/{studentId}/status` | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `GET /api/quy-trinh/{ho-so\|so-bo\|dot}` | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `POST /api/quy-trinh/so-bo/{student}` | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `POST /api/quy-trinh/ho-so/{id}` (+ `/bao-cao`, `/kiem-tra-cuoi-ky`, `/dieu-chinh`) | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `POST /api/quy-trinh/dot/{id}/ke-hoach` | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `PUT /api/rounds/{id}/status` | `CHANGE_PLAN_ROUND_STATUS` | **Đã có** |
| `WorkflowWindow` | `POST /api/dossiers/{id}/decision` | `DECIDE_DOSSIER` (cần kiểm tra đồng bộ `WorkflowProcessService`) | **Có một phần** |
| `WorkflowWindow` | `POST /api/dossiers/{id}/verification` | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `POST /api/dossiers/{id}/faculty-review` | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `POST /api/tracking/dossiers/{id}/result/{faculty-review\|academic-record\|unit-confirm\|faculty-approve}` | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `GET /api/minh-chung/{resource}/{id}` | *Chưa có* | **Thiếu** |
| `WorkflowWindow` | `POST /api/minh-chung/{resource}/{id}` (multipart upload tối đa 20 MB) | *Chưa có* | **Thiếu** |

---

## 4. Danh sách Socket Action còn thiếu (Cần bổ sung ở Server `RequestDispatcher` trong Phase 10.1+)

1. **Nhóm Danh mục học vụ (`AcademicCatalogStore`):**
   - `CATALOG_LIST` (`resource`: `hoc-ky` | `hoc-phan` | `khoa`)
   - `CATALOG_CREATE` (`resource`, payload fields)
   - `CATALOG_UPDATE` (`resource`, `id`, payload fields)
   - `CATALOG_CHANGE_STATUS` (`resource`, `id`, `status`)
2. **Nhóm Lớp học phần (`CourseClassStore`):**
   - `COURSE_CLASS_LIST` (filters: `hocKyId`, `hocPhanId`, `khoaId`, `giangVienId`, `q`)
   - `COURSE_CLASS_CREATE`, `COURSE_CLASS_UPDATE`
   - `COURSE_CLASS_ASSIGN_TEACHER` (`id`, `giangVienId`)
   - `COURSE_CLASS_CHANGE_STATUS` (`id`, `status`)
   - `TEACHER_LIST` (`/api/giang-vien`)
3. **Nhóm Sinh viên trong lớp (`ClassRosterStore`):**
   - `CLASS_ROSTER_LIST` (`classId`, `includeDaRut`)
   - `CLASS_ROSTER_ADD` (`classId`, `studentCodes[]`)
   - `CLASS_ROSTER_CHANGE_STATUS` (`classId`, `studentId`, `status`)
4. **Nhóm Quy trình & Bàn giao F1–F8 (`WorkflowProcessService`, `WorkflowExtensions`, `WorkflowStore`, `TrackingStore`, `WorkflowEvidence`):**
   - `WF_LIST` (`mode`: `ho-so` | `so-bo` | `dot`)
   - `WF_PRELIMINARY` (`studentId`, `Command`)
   - `WF_PLAN_STEP` (`roundId`, `Command`)
   - `WF_DOSSIER_STEP` (`dossierId`, `route`: `process` | `bao-cao` | `kiem-tra-cuoi-ky` | `dieu-chinh`, `Command`)
   - `WF_DOSSIER_VERIFY` (`dossierId`, `passed`, `reason`)
   - `WF_DOSSIER_FACULTY_REVIEW` (`dossierId`, `comment`)
   - `WF_TRACKING_RESULT_ACT` (`dossierId`, `step`: `faculty-review` | `unit-confirm` | `faculty-approve` | `academic-record`, payload)
   - `EVIDENCE_LIST` (`resource`, `id`)
   - `EVIDENCE_UPLOAD` (`resource`, `id`, `filename`, `category`, `contentBase64` hoặc chunked upload)

---

## 5. Bảng mapping đầy đủ: Cửa sổ → Controller/API → Server Controller → Service/Store → Repository

| Cửa sổ Client | Client Helper / Caller | REST Controller cũ | Service / Store tầng nghiệp vụ | Repository / Persistence |
| --- | --- | --- | --- | --- |
| `AcademicCatalogWindow` | `AcademicCatalogApi` | `AcademicCatalogController` | `AcademicCatalogStore` (`DemoAcademicCatalogStore` / `MysqlAcademicCatalogStore`) | Trực tiếp trong `MysqlAcademicCatalogStore` (`DbMonitor`) |
| `CourseClassWindow` | `AcademicCatalogApi` | `CourseClassController` | `CourseClassStore` (`DemoCourseClassStore` / `MysqlCourseClassStore`) | Trực tiếp trong `MysqlCourseClassStore` (`DbMonitor`) |
| `ClassRosterWindow` | `AcademicCatalogApi` | `ClassRosterController` | `ClassRosterStore` + `CourseClassStore` | `MysqlClassRosterStore` (`DbMonitor`) |
| `WorkflowWindow` | `WorkflowWindow.call/upload` (`HttpClient`) | `WorkflowProcessController`, `WorkflowEvidenceController`, `WorkflowApiController`, `TrackingApiController` | `WorkflowProcessService`, `WorkflowExtensions`, `WorkflowEvidence`, `WorkflowStore`, `TrackingStore` | `WorkflowPipeline` (`DbMonitor`), `MysqlStore` (`DbMonitor`), `MysqlTrackingDao` (`DbMonitor`) |

---

## 6. Ma trận quyền truy cập (RBAC & Scope cần bảo toàn tuyệt đối)

| Nhóm chức năng | Xem (Read) | Tạo / Sửa / Đổi trạng thái (Write) | Phạm vi đặc biệt (Scope) |
| --- | --- | --- | --- |
| **Danh mục học vụ** (`AcademicCatalogController`) | Mọi tài khoản đã đăng nhập | `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `GIAO_VU`, `QUAN_TRI` | Chặn ngừng `hoc-ky`/`hoc-phan` nếu còn lớp đang hoạt động |
| **Lớp học phần** (`CourseClassController`) | `EDIT_ROLES` + `GIANG_VIEN_HUONG_DAN` | `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `GIAO_VU`, `QUAN_TRI` | `GIANG_VIEN_HUONG_DAN` chỉ xem lớp được phân công cho mình |
| **Sinh viên trong lớp** (`ClassRosterController`) | `EDIT_ROLES` + `GIANG_VIEN_HUONG_DAN` | `EDIT_ROLES` (thêm lô, rút/học lại) | `includeDaRut=true` chỉ dành cho `EDIT_ROLES`; GV chỉ xem lớp của mình |
| **Quy trình F1–F8** (`WorkflowProcessService` / `WorkflowExtensions`) | Mọi actor trong phạm vi hồ sơ/đợt của mình | Theo từng bước F1–F8 (`GIAO_VU`, `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_*`, `NHAN_VIEN_CTSV`, `PHO_KHOA`, `TRUONG_KHOA`, `SINH_VIEN`, `DON_VI_THUC_TAP`, `NGUOI_QUAN_LY_THUC_TAP`, `BAN_GIAM_HIEU`) | Scope theo Khoa (`requireFacultyScope`), chủ hồ sơ, hoặc đơn vị thực tập |
| **Minh chứng** (`WorkflowEvidence`) | Actor có quyền xem hồ sơ/SV tương ứng | Cấm `BAN_GIAM_HIEU`, `HANH_CHINH`, `PHO_KHOA`, `TRUONG_KHOA` upload thay người lập | Dung lượng 1B–20MB, checksum SHA-256, lưu file bất biến |

---

## 7. Các rủi ro và mức độ ưu tiên khi chuyển đổi

| Mức độ | Rủi ro | Phân tích kỹ thuật từ mã nguồn | Hướng xử lý an toàn |
| --- | --- | --- | --- |
| **CAO** | **Giới hạn kích thước gói tin khi upload minh chứng (`WorkflowEvidence`)** | `WorkflowEvidence.upload` (`WorkflowEvidence.java:35`) cho phép tệp tối đa **20 MB**, nhưng `ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES` (`ProtocolEnvelope.java:18`) chỉ là **4 MB** (chưa kể Base64 tăng 33%). | Chia chunk (`EVIDENCE_UPLOAD_INIT`/`CHUNK`/`COMMIT`) hoặc nâng trần frame riêng cho luồng upload có kiểm soát. |
| **CAO** | **Lệch logic giữa `InternshipController.decide` và `WorkflowApiController.decide`** | `WorkflowWindow` gọi `POST /api/dossiers/{id}/decision`, `/verification`, `/faculty-review` có cập nhật kèm `WorkflowPipeline` / `WorkflowStore`; cần đối chiếu kỹ để `DECIDE_DOSSIER` trên Socket không bỏ sót bước cập nhật pipeline. | Tái sử dụng đúng service/method mà `WorkflowApiController` và `WorkflowProcessController` đang gọi. |
| **TRUNG BÌNH** | **Idempotency cho thao tác ghi mới** | `RequestDispatcher.MUTATING_ACTIONS` (`RequestDispatcher.java:37-43`) hiện chỉ liệt kê action cũ. Nếu không thêm các action ghi mới (`CATALOG_*`, `COURSE_CLASS_*`, `CLASS_ROSTER_*`, `WF_*`), retry khi rớt mạng có thể gây ghi trùng. | Bổ sung toàn bộ action ghi mới vào `MUTATING_ACTIONS`. |
| **TRUNG BÌNH** | **Khác biệt validation HTTP vs Socket** | Một số validation nằm ở Controller REST (`AcademicCatalogController.validateSemester`, `ClassRosterController.changeStatus`) thay vì nằm trong Store. | Tách validation dùng chung hoặc gọi trực tiếp helper validation ở `RequestDispatcher` để không mất rule kiểm tra đầu vào. |
| **THẤP** | **2 entry point phụ (`DocumentClientMain`, `GradeClientMain`)** | Vẫn dùng `DocumentSocketClient`/`GradeSocketClient` plaintext cũ dù Server đã có `DOC_*` và `GRADE_*`. | Có thể chuyển ở phase sau cùng; không ảnh hưởng 4 cửa sổ chính. |

---

## 8. Lộ trình chuyển đổi đề xuất theo từng cửa sổ

1. **Phase 10.1 — Nhóm Học vụ (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`):**
   - Ít rủi ro nhất, không có file upload nhị phân, payload JSON gọn, dùng chung `AcademicCatalogApi` (chỉ cần thay ruột `AcademicCatalogApi` gọi qua `UnifiedSocketClient` thay vì `HttpClient`, giữ nguyên 100% giao diện 3 cửa sổ!).
   - Thêm các action `CATALOG_*`, `COURSE_CLASS_*`, `TEACHER_LIST`, `CLASS_ROSTER_*` vào `RequestDispatcher` + `MUTATING_ACTIONS`.
2. **Phase 10.2 — Nhóm Quy trình (`WorkflowWindow` - phần JSON F1–F8):**
   - Thêm `WF_*` và `WF_TRACKING_RESULT_ACT` vào `RequestDispatcher`, gọi lại đúng `WorkflowProcessService`, `WorkflowExtensions`, `WorkflowApiController`/`TrackingStore` logic.
3. **Phase 10.3 — Upload Minh chứng (`WorkflowEvidence` qua Socket):**
   - Triển khai `EVIDENCE_LIST` và `EVIDENCE_UPLOAD` (chunked hoặc bounded 20MB stream) trong `UnifiedSocketServer`/`RequestDispatcher` và thay `WorkflowWindow.upload()`.
4. **Phase 10.4 (Tùy chọn) — Hợp nhất `DocumentClientMain` & `GradeClientMain` sang `UnifiedSocketClient`.**

---

## 9. Bộ test cần có để chứng minh không phá vỡ nghiệp vụ

1. **Unit/Integration Socket tests mới trên Server:**
   - `AcademicCatalogSocketSmoke`: CRUD `hoc-ky`, `hoc-phan`, `khoa`, chặn xóa/ngừng khi còn lớp hoạt động, RBAC `SINH_VIEN` bị từ chối.
   - `CourseClassAndRosterSocketSmoke`: lọc lớp, gán giảng viên, GV chỉ xem lớp mình, thêm lô SV nguyên tử, rút/học lại (`DA_RUT`/`DANG_HOC`), RBAC `includeDaRut`.
   - `WorkflowSocketSmoke`: chạy đủ luồng F1–F8, kiểm tra `WorkflowPipeline` stage & transfer history, upload minh chứng (bao gồm file > 4 MB và chặn file > 20 MB / sai loại / sai quyền).
2. **Regression tests bắt buộc giữ PASS:**
   - Toàn bộ 17 smoke tests hiện có từ Phase 9.1 (`phase91AcceptanceSmoke`, `phase9HardeningSmoke`, `productionReadinessSmoke`, `unifiedSocketSmoke`, `lopSmoke`, `lopHocPhanSmoke`, `lopSinhVienSmoke`, `apiSmoke`, `workflowUiSmoke`, v.v.).

---

## 10. Kết luận & Đề xuất phạm vi Phase 10.1

- **Kết luận:** Việc chuyển đổi 4 cửa sổ Client sang `UnifiedSocketClient` là **khả thi và an toàn**, vì 3 cửa sổ đầu đã gom hết lời gọi mạng vào một lớp duy nhất (`AcademicCatalogApi`), và toàn bộ nghiệp vụ ở Server đã tách sẵn thành Store/Service (`AcademicCatalogStore`, `CourseClassStore`, `ClassRosterStore`, `WorkflowProcessService`).
- **Đề xuất phạm vi Phase 10.1:**
  - Chuyển đổi **3 cửa sổ Học vụ** (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`) thông qua `AcademicCatalogApi` sang `UnifiedSocketClient`.
  - Giữ nguyên toàn bộ REST Controller cũ (để Web UI và các smoke test HTTP không bị phá vỡ).
  - Bổ sung action Socket tương ứng vào `RequestDispatcher` + `MUTATING_ACTIONS` + bộ test `AcademicSocketMigrationSmoke`.

*Báo cáo Phase 10.0 hoàn tất. Đang chờ phê duyệt của bạn trước khi bắt đầu Phase 10.1.*
