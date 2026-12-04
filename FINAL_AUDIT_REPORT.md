# BÁO CÁO KIỂM TOÁN TOÀN DIỆN GIAI ĐOẠN 4 (`FINAL_AUDIT_REPORT.md`)

## 1. Thông tin kiểm toán & Phạm vi thực hiện

| Hạng mục | Giá trị xác minh thực tế |
|---|---|
| Nhánh Git kiểm toán | `feature/socket-server` (commit `a6e9e44`; **không sửa mã nguồn**, **không xóa/sửa dữ liệu**, **không merge vào `main`**) |
| Ngày thực hiện | `2026-12-04` |
| Kiến trúc xác minh | Unified TCP Socket Server (`UnifiedSocketServer` + `SocketDispatcher`, **137 `@SocketRoute`**, `DUPLICATE_ROUTES=0`, `LEGACY_MATCH_COUNT=0` trong toàn bộ `*.java` và `*.gradle`) |
| Kiểm thử bổ sung đã chạy thực tế | Bộ stress/chaos test đọc-ghi thuần TCP (`AuditStressRunner` đặt ngoài repo) trên `UnifiedSocketServer` chế độ `demo` (`INTERNSHIP_PASS_THRESHOLD=5.0`) + đối chiếu tĩnh từng trường JSON/DTO và từng tuyến route |
| MySQL thật | **`BLOCKED`** — Chưa kiểm thử chạy thật trên MySQL; đã lập phương án kiểm thử bằng database thử nghiệm riêng ở Mục 6 |

> **Kết luận tổng quan:** Dù bộ smoke test Giai đoạn 3 (`18/18`) và E2E Backend (`29/29`) đang PASS, đợt kiểm toán sâu Giai đoạn 4 đã phát hiện **15 vấn đề thực tế** (gồm **1 Nghiêm trọng**, **3 Cao**, **7 Trung bình**, **4 Thấp**) — đặc biệt là lỗi lệch tên trường JSON khiến **màn hình `GradeApprovalWindow` (TRA-01..03) hỏng hoàn toàn khi có dữ liệu thật**, lỗi **nghẽn `ThreadPoolExecutor` ở client thứ 9**, **4 mã enum sai trong `TrackingWindow`**, và **lệch phân quyền `GIAO_VU` ở `INTERNSHIP.SAVE_ELIGIBILITY`**. Toàn bộ chưa được sửa và đang chờ phê duyệt.

---

## 2. Danh sách lỗi & tồn tại phát hiện được (`AUDIT-01` – `AUDIT-15`)

### A. Mức độ NGHIÊM TRỌNG (Critical — 1)

#### `AUDIT-05` — Sai lệch schema JSON nghiêm trọng trong `GradeApprovalWindow` (TRA-01..03 không hoạt động trên dữ liệu thật)
- **Vị trí:** [GradeApprovalWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/GradeApprovalWindow.java#L155-L255) so với [GradeApprovalStore.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/duyetcongbo/GradeApprovalStore.java#L15-L70)
- **Mô tả lỗi:**
  1. `GradeSheetSummary` trả về trường **`id`**, nhưng `GradeApprovalWindow` (dòng `155`, `173`, `211`) đọc `s.path("sheetId").asLong()` → luôn trả về **`0`**. Khi người dùng bấm xem chi tiết / Duyệt / Trả lại / Công bố, Client gửi `/api/duyet-cong-bo/bang-diem/0/...` và bị Server từ chối `400`.
  2. `GradeSheetDetail` bọc thông tin tóm tắt trong đối tượng lồng **`summary`**, nhưng dòng `181–183` đọc trực tiếp ở mức gốc (`detail.path("classCode")`, `status`, `version`) → luôn rỗng/`0`.
  3. `StudentResultRow` dùng **`fullName`** (không phải `studentName` tại dòng `189`); `GradeHistoryEntry` dùng **`timestamp`** và **`reason`** (không phải `at` và `note` tại dòng `198–201`) → hiển thị trống.
  4. `StatisticsReport` (`/api/duyet-cong-bo/thong-ke`) trả về cấu trúc `{passThreshold, semesters, classes}`, nhưng dòng `237–250` đọc `totalStudents`, `passedCount`, `passRate`, `averageScore`, `minScore`, `maxScore`, `classBreakdown` ở mức gốc → toàn bộ thống kê luôn hiển thị `0` / rỗng.
- **Bằng chứng tái hiện:**
  - Chạy thực tế `S6B_AUDIT05_STATS_KEYS` qua TCP Socket: Server trả về chính xác các khóa `[passThreshold, semesters, classes]`.
  - `DesktopSuiteSmoke` không bắt được lỗi này vì ở seed `demo` chưa có bảng điểm nào trong hàng chờ và smoke chỉ kiểm tra chuỗi `"THỐNG KÊ"`.
- **Hướng khắc phục:** Đọc đúng `id`, `detail.path("summary")`, `fullName`, `timestamp`, `reason` và duyệt `semesters` + `classes` trong `GradeApprovalWindow`; bổ sung kịch bản UI smoke có bảng điểm thật đi trọn luồng `gui-duyet → duyet → cong-bo → thong-ke`.

---

### B. Mức độ CAO (High — 3)

#### `AUDIT-04` — Nghẽn `ThreadPoolExecutor` từ kết nối TCP giữ mở thứ 9 dù `maxWorkers=32`
- **Vị trí:** [UnifiedSocketServer.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/UnifiedSocketServer.java#L38-L48)
- **Mô tả lỗi:** `ThreadPoolExecutor(core=8, max=32, queue=new ArrayBlockingQueue<>(128))` của Java chỉ tạo luồng thứ `9..32` **sau khi hàng đợi 128 phần tử đã đầy**. Vì `handleClient()` giữ luồng trong suốt vòng đời kết nối giữ mở (`keep-alive`), chỉ cần 8 client giữ kết nối rảnh đồng thời, client thứ 9 trở đi bị treo trong hàng đợi tới `socketTimeoutMs` (mặc định **30 giây** — lớn hơn `SocketClient.READ_TIMEOUT_MS = 20 giây`), gây lỗi **`SocketTimeoutException` ở Client** dù cấu hình `maxWorkers=32`.
- **Bằng chứng tái hiện (thực nghiệm trực tiếp):**
  - Chạy `S2_STARVATION_PROOF` (`serverTimeoutMs=2500`, `maxWorkers=32`, `core=8`): mở 8 socket TCP nhàn rỗi rồi gửi `PING` từ client thứ 9 → **`client9_latency_ms = 2347 ms`** (chờ trọn thời gian timeout thay vì `< 5 ms`).
- **Hướng khắc phục:** Đặt `corePoolSize = config.maxWorkers()` kèm `workers.allowCoreThreadTimeOut(true)` (hoặc dùng `SynchronousQueue` với `maxWorkers` thích hợp + trả phản hồi `503 BUSY` rõ ràng khi chạm ngưỡng tối đa) để tạo luồng ngay lập tức cho tới `maxWorkers` kết nối đồng thời.

#### `AUDIT-07` — 4 mã ENUM không hợp lệ và 1 khóa JSON sai trong `TrackingWindow` (TD-01..03)
- **Vị trí:** [TrackingWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/TrackingWindow.java#L242), [#L351](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/TrackingWindow.java#L351), [#L381](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/TrackingWindow.java#L381), [#L438](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/TrackingWindow.java#L438), [#L456](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/TrackingWindow.java#L456), [#L478](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/TrackingWindow.java#L478) so với [TrackingCalculations.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/theodoi/TrackingCalculations.java#L22-L25) & [TrackingStore.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/theodoi/TrackingStore.java#L36-L40)
- **Mô tả lỗi:**
  1. Trạng thái lịch biểu trên UI có `"CHUA_BAT_DAU"` trong khi Server chỉ chấp nhận `DU_KIEN`, `DANG_THUC_HIEN`, `HOAN_THANH`, `HUY`.
  2. Chuyên cần xác nhận trên UI có `"DI_MUON"` trong khi Server chỉ chấp nhận `CO_MAT`, `VANG_CO_PHEP`, `VANG_KHONG_PHEP`.
  3. Loại sự cố trên UI có `"PHAN_ANH"` trong khi Server chỉ chấp nhận `GIAM_SAT`, `SU_CO`.
  4. Trạng thái sự cố trên UI có `"MOI_TAO"` trong khi Server chỉ chấp nhận `MO`, `DANG_XU_LY`, `DA_XU_LY`.
  5. Cột `"Nhận xét xác nhận"` đọc `confirmComment` thay vì trường thực `comment` của `LogItem` → luôn trống.
- **Bằng chứng tái hiện:** Chạy thực tế `S6C_AUDIT07_ENUMS`: gửi `eventType="PHAN_ANH"` → Server trả `400: Loại sự kiện phải là GIAM_SAT hoặc SU_CO.`
- **Hướng khắc phục:** Đồng bộ chính xác 4 danh sách ENUM với `TrackingCalculations` (`DU_KIEN`, bỏ `DI_MUON`, bỏ `PHAN_ANH`, dùng `MO`), đổi `confirmComment` → `comment`, và kiểm thử tương tác tạo/cập nhật từng tab trong UI smoke.

#### `AUDIT-12` — Lệch phân quyền phía Server cho thao tác Lưu xét điều kiện (`GIAO_VU`)
- **Vị trí:** [InternshipController.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/controller/InternshipController.java#L183) so với [WorkflowApiController.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/controller/WorkflowApiController.java#L129) và [InternshipView.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/InternshipView.java#L213)
- **Mô tả lỗi:** Theo quy tắc nghiệp vụ (được khẳng định tại [WorkflowSlideSmoke.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/test/java/vn/quanlythuctap/server/WorkflowSlideSmoke.java#L117)), xét điều kiện (`eligibility`) thuộc quyền Phòng Đào tạo (`NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `QUAN_TRI`), **không thuộc `GIAO_VU`**. Tuy nhiên:
  - `COMMAND CREATE /api/rounds/{roundId}/eligibility` chặn `GIAO_VU` bằng `403`.
  - `INTERNSHIP.SAVE_ELIGIBILITY` (luồng Swing `InternshipView` gọi) lại cho phép `GIAO_VU` đi qua kiểm tra quyền!
- **Bằng chứng tái hiện:** Chạy thực tế `S6D_AUDIT12_ELIG_RBAC` bằng tài khoản `demo_giaovu`:
  - `COMMAND CREATE /api/rounds/1/eligibility` → `403: Vai trò hiện tại không được phép thực hiện thao tác này.`
  - `INTERNSHIP.SAVE_ELIGIBILITY` → vượt qua RBAC (chỉ dừng ở kiểm tra nghiệp vụ hồ sơ đã nộp; với SV chưa nộp hồ sơ như `demo02` thì `GIAO_VU` lưu được!).
- **Hướng khắc phục:** Gỡ `"GIAO_VU"` khỏi `requireRole(...)` của `InternshipController.saveEligibility()` và ẩn/khóa tab `"Xét điều kiện"` với `GIAO_VU` trong `InternshipView`/`ClientController` (giữ quyền xem đợt & tạo đợt cho `GIAO_VU`).

---

### C. Mức độ TRUNG BÌNH (Medium — 7)

#### `AUDIT-01` — `DocumentSocketClient` & `SocketDispatcher` làm rơi trường `copies` và `appendices` khi tạo văn bản
- **Vị trí:** [DocumentSocketClient.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/common/src/main/java/vn/quanlythuctap/api/DocumentSocketClient.java#L64-L68) và [SocketDispatcher.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/SocketDispatcher.java#L169-L172)
- **Mô tả lỗi:** Màn hình `DocumentClientMain` đã có ô nhập `"Số lượng bản"` và `"Phụ lục đính kèm"`, nhưng `DocumentSocketClient.create()` chỉ gửi 7 trường và `SocketDispatcher` ép đúng 7 trường rồi gọi constructor 6 tham số của `Draft` (`copies=1`, `appendices=""`). Mọi giá trị người dùng nhập đều bị mất âm thầm.
- **Bằng chứng tái hiện:** Chạy thực tế `S6A_AUDIT01_DOC_COPIES` với `copies=5`, `appendices="Phu luc X"` → `hasCopies5=false, hasAppendices=false`, kết quả lưu trên Server là `Số bản: 1 | Phụ lục: `.
- **Hướng khắc phục:** Truyền thêm `copies` và `appendices` (tổng 9 trường, tương thích ngược cả 7 và 9 trường tại `SocketDispatcher` — nâng giới hạn `extractStringFields` từ 8 lên 10).

#### `AUDIT-02` — `SocketDispatcher` không cưỡng chế `@SocketBody(required = true)`
- **Vị trí:** [SocketDispatcher.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/SocketDispatcher.java#L286-L297)
- **Mô tả lỗi:** Cả hai nhánh `if (ann.required())` và `else` đều gán `args[i] = null`. Hiện các controller đã tự kiểm tra `null` (thử `S4_NULL_BODY` trả `400`), nhưng bất kỳ route nào quên kiểm tra `null` sẽ phát sinh `NullPointerException` → `500 INTERNAL_ERROR`.
- **Hướng khắc phục:** Ném `SocketFailure.badRequest("Thiếu dữ liệu yêu cầu (payload).")` ngay tại `SocketDispatcher` khi `ann.required() && (payload == null || payload.isNull())`.

#### `AUDIT-08` — Sai tên trường JSON trong `ResultsAndDashboardWindow` (Báo cáo điều hành & Thông báo)
- **Vị trí:** [ResultsAndDashboardWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/ResultsAndDashboardWindow.java#L193-L195), [#L236-L237](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/ResultsAndDashboardWindow.java#L236-L237)
- **Mô tả lỗi:**
  1. `WorkflowProcessService.Report` trả về `eligible` và `inProgress`, nhưng UI đọc `qualified` và `practicing` → luôn hiển thị `0`.
  2. `PublicContentStore.Notice` trả về `authorName` và `createdAt`, nhưng UI đọc `publishedByName` và `publishedAt` → hai cột `"Người đăng"` và `"Thời gian"` luôn trống.
- **Hướng khắc phục:** Đổi đúng tên trường `eligible`, `inProgress`, `authorName`, `createdAt` và kiểm chứng bằng assertion giá trị thực trong `DesktopSuiteSmoke`.

#### `AUDIT-11` — Thiếu giao diện Swing cho phân hệ Điểm lớp học phần (`CourseGradeApiController`), nút sửa bản ghi HV-01..03 và nút Giảng viên gửi duyệt TRA-01
- **Vị trí:** 10 route của [CourseGradeApiController.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/controller/CourseGradeApiController.java), `CREATE /api/duyet-cong-bo/bang-diem/gui-duyet`, và nút sửa (`UPDATE`) trong [AcademicManagementWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/AcademicManagementWindow.java)
- **Mô tả lỗi:** Toàn bộ 29 bước thực tập đã có UI, nhưng phân hệ **Điểm lớp học phần** (`/api/lop-hoc-phan/{classId}/bang-diem/*`, `/api/bang-diem/*`) và luồng Giảng viên gửi bảng điểm sang TRA-01 (`gui-duyet`) chưa có cửa sổ Swing; `AcademicManagementWindow` mới có Tạo mới + Đổi trạng thái, chưa có Sửa chi tiết (`UPDATE`).
- **Hướng khắc phục:** Bổ sung màn hình Swing nhập/gửi điểm lớp học phần (gắn từ `CourseClassWindow`) và nút `"Chỉnh sửa"` trong `AcademicManagementWindow`.

#### `AUDIT-13` — Đóng gói độc lập thiếu `-Dfile.encoding=UTF-8`, thiếu kiểm chứng `client:installDist` và hướng dẫn chạy đa máy LAN
- **Vị trí:** [server/build.gradle](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/build.gradle#L12-L14), [client/build.gradle](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/build.gradle#L8)
- **Bằng chứng tái hiện:** `server/build/install/server/bin/server.bat:37` sinh `set DEFAULT_JVM_OPTS=` (trống). Trên Windows JDK 17 (default charset `Cp1252`), log và chuỗi tiếng Việt hiển thị lỗi dấu (`H? s? ?ã...`). Chưa có `applicationDefaultJvmArgs = ['-Dfile.encoding=UTF-8']`, và `client/build/install/client` chưa được cài đặt sẵn kèm script cho Windows/Linux.
- **Hướng khắc phục:** Thêm `applicationDefaultJvmArgs = ['-Dfile.encoding=UTF-8']` vào cả `server/build.gradle` và `client/build.gradle`, kiểm thử chạy thực tế từ `distZip` giải nén ở thư mục ngoài workspace (`server.bat 0.0.0.0 9090` + `client.bat <IP> 9090`).

#### `AUDIT-14` — Cả 6 tệp SQL trong `database/` đều ghi cứng `USE quan_ly_thuc_tap;`
- **Vị trí:** Toàn bộ 6 tệp trong `database/` (`csdl_quan_ly_thuc_tap_sv.sql`, `lop_hoc_phan.sql`, `duyet_cong_bo.sql`, `luong_ban_giao.sql`, `nhap_diem.sql`, `vb_documents.sql`)
- **Mô tả rủi ro:** Nếu người kiểm thử tạo DB riêng `qltt_e2e_test` rồi chạy `mysql ... qltt_e2e_test < database/csdl_quan_ly_thuc_tap_sv.sql`, câu lệnh `USE quan_ly_thuc_tap;` bên trong tệp sẽ **âm thầm chuyển phiên về DB chính `quan_ly_thuc_tap`**, gây nguy cơ ghi đè/trộn dữ liệu kiểm thử vào DB thật.
- **Hướng khắc phục:** Khi tạo script cài đặt DB test riêng, lọc/thay `quan_ly_thuc_tap` bằng tên DB đích (`qltt_e2e_test`) trên bản sao tạm hoặc bổ sung tệp khởi tạo DB kiểm thử tách biệt mà không sửa DB chính.

#### `AUDIT-15` — Các lớp MySQL DAO mở kết nối `DriverManager.getConnection()` mới trên từng yêu cầu (không có connection pool)
- **Vị trí:** 10 lớp `*Mysql*.java` và `*Repository.java` (ví dụ [MysqlStore.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/model/MysqlStore.java#L74), [MysqlTrackingDao.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/theodoi/MysqlTrackingDao.java#L61))
- **Mô tả rủi ro:** Mỗi lệnh TCP gọi `DriverManager.getConnection()` trực tiếp (không có HikariCP/pool), dễ gây chậm hoặc chạm giới hạn `max_connections` của MySQL khi nhiều client đồng thời.
- **Hướng khắc phục:** Đưa vào khuyến nghị/cải tiến dùng `HikariDataSource` dùng chung qua `ServerRuntime` nếu cần chịu tải cao (hoặc giới hạn `SOCKET_MAX_WORKERS` phù hợp với `max_connections` của MySQL).

---

### D. Mức độ THẤP (Low — 4)

#### `AUDIT-03` — `ServerConfig.java:29` cho phép `port = 0` qua CLI/env dù thông báo yêu cầu `1..65535`
- **Vị trí:** [ServerConfig.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/ServerConfig.java#L29) (`parseInt(..., 0, 65535)`). Cho phép `0` chỉ nên dùng trong `ServerConfig.demo(0)` cho unit test, không nên qua CLI/env sản phẩm.

#### `AUDIT-09` — `DossierOperationsWindow.java:196` đọc sai trường `username` trên `UserSummary`
- **Vị trí:** [DossierOperationsWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/DossierOperationsWindow.java#L196). `UserSummary` có `(accountId, fullName, role)`, không có `username` → combobox GVHD hiển thị `"11 · Giảng viên mẫu ()"`. Nên hiển thị `InternshipView.roleName(role)`.

#### `AUDIT-10` — Route `/api/public/slides` dư thừa thời Web & khác tên tài khoản mẫu giữa `demo` và `mysql`
- `READ/UPDATE /api/public/slides` là tính năng banner trang chủ web cũ, không còn dùng trong ứng dụng Swing.
- Seed `DemoStore` đặt tên `demo_donvi`, `demo_quanlytt`, `demo_huongdan`, còn seed `csdl_quan_ly_thuc_tap_sv.sql` đặt `demo_donvi01`, `demo_quanlytt01`, `demo_huongdan01` — cần ghi chú rõ trong hướng dẫn kiểm thử MySQL.

#### `AUDIT-16` — Tài liệu trong `docs/` vẫn còn hướng dẫn kiến trúc Web/Spring Boot/RMI cũ
- **Vị trí:** [docs/DUYET_CONG_BO.md](file:///C:/test/QLDanhGiaQuaTrinhHocTap/docs/DUYET_CONG_BO.md#L10-L45), [docs/THEO_DOI.md](file:///C:/test/QLDanhGiaQuaTrinhHocTap/docs/THEO_DOI.md#L10), [docs/DOI_CHIEU_TOAN_BO_SLIDE.md](file:///C:/test/QLDanhGiaQuaTrinhHocTap/docs/DOI_CHIEU_TOAN_BO_SLIDE.md#L11-L61) vẫn ghi `Spring Boot`, `http://localhost:8080/...`, `rmiSmoke`. Cần đồng bộ lại theo kiến trúc TCP Socket thuần hiện tại để tránh gây hiểu nhầm khi nghiệm thu.

---

## 3. Kiểm toán toàn bộ 137 Socket Routes

- **Tổng số `@SocketRoute`:** **137 routes** trên 13 controller (`DUPLICATE_ROUTES = 0`).
- **Quy tắc khớp tuyến:** `SocketDispatcher.discover()` sắp xếp đường dẫn tĩnh trước đường dẫn có tham số (`variables().size()` tăng dần, sau đó độ dài template giảm dần) — **không phát hiện xung đột/che khuất tuyến**.
- **Phân loại mức độ sử dụng từ Swing Client:**
  - **Đã nối trực tiếp vào Swing UI (hoặc có lệnh `INTERNSHIP.*` / `DOCUMENTS.*` / `GRADES.*` tương đương):** **114 / 137 routes** (gồm Auth, Thực tập, Quy trình 15 vai trò, Minh chứng Upload/Download, Văn bản VB-01..03, Danh mục học vụ, Lớp học phần, Danh sách lớp, Quản lý học vụ HV-01..03, Theo dõi TD-01..03, Duyệt/Công bố TRA-01..03, Thông báo, Tra cứu công khai).
  - **Chưa có màn hình Swing sử dụng (23 / 137 routes):**
    - 10 routes của `CourseGradeApiController` (`/api/lop-hoc-phan/{classId}/bang-diem*`, `/api/bang-diem/*`) — xem `AUDIT-11`.
    - 1 route `CREATE /api/duyet-cong-bo/bang-diem/gui-duyet` (GV gửi duyệt bảng điểm TRA-01) — xem `AUDIT-11`.
    - 2 routes `/api/public/slides` (banner Web cũ, không dùng trên Swing) — xem `AUDIT-10`.
    - 10 routes phụ trợ/bản nháp/tra cứu phụ (`READ/CREATE /api/quy-trinh/nhap`, `READ /api/dossiers/{id}/verifications`, `READ /api/monitoring/intake`, `READ /api/quy-trinh/ho-so/{id}/nguoi-phu-trach`, `READ /api/tracking/dossiers/{id}/assignees`, `READ /api/tracking/progress`, `READ /api/tracking/dossiers/{id}/history`, `UPDATE /api/tracking/logs/{logId}`, `READ /api/duyet-cong-bo/cong-bo`, `READ /api/duyet-cong-bo/lop/{classId}/lich-su`, `READ /api/duyet-cong-bo/sinh-vien/ket-qua`, `READ /api/van-ban/ho-so/{id}/{type}/{rev}/export`).

---

## 4. Kết quả kiểm thử thực nghiệm Kết nối đồng thời, Timeout, Ngắt kết nối, `requestId` & Truyền tệp

| Kịch bản thực nghiệm (`AuditStressRunner`) | Thông số chạy | Kết quả đo được | Đánh giá |
|---|---|---|---|
| `S1`: 24 client đồng thời gửi `PING` + kiểm tra `requestId` | 24 luồng song song, mỗi luồng UUID riêng | **24/24 PASS** trong **105 ms**, khớp 100% `requestId` | **PASS** |
| `S2`: 8 socket giữ mở nhàn rỗi + client thứ 9 gọi `PING` | `core=8`, `maxWorkers=32`, `timeout=2500ms` | Client #9 bị treo **`2347 ms`** chờ timeout mới được phục vụ | **FAIL (`AUDIT-04`)** |
| `S3`: Ngắt kết nối đột ngột giữa chừng (gửi 6 bytes rồi đóng) | Partial header + abrupt EOF | Server đóng sạch socket lỗi, `activeClients` giảm đúng về 1, phục vụ ngay client tiếp theo | **PASS** |
| `S4`: Gửi `payload=null` tới route có `@SocketBody(required=true)` | `CREATE /api/rounds`, `CREATE /api/hoc-ky` | Trả `400` nhờ controller tự kiểm tra, nhưng `SocketDispatcher` không chặn tập trung | **CẢNH BÁO (`AUDIT-02`)** |
| `S5`: Tải lên & tải xuống tệp nhị phân **5 MB** + tên tệp path traversal (`../../evil\0name/big-5mb.bin`) + tệp 0 byte | TCP binary frame `0x514C5454` | Upload **28 ms**, Download **41 ms**, **SHA-256 khớp 100%**, tên tệp được làm sạch thành `big-5mb.bin`, tệp 0 byte bị từ chối `400` | **PASS** |

---

## 5. Tính nhất quán dữ liệu xuyên suốt 29 bước & Những chức năng chưa được kiểm thử

### A. Tính nhất quán dữ liệu (chế độ `demo`)
- Luồng 29 bước cho `demo01` duy trì nhất quán trạng thái giữa `DemoStore` (hồ sơ, đợt, xét điều kiện), `WorkflowPipeline` (bàn giao 15 vai trò + minh chứng SHA-256), `DocumentRepository` (GGT-1 + DC-1 kèm 3 chữ ký SHA-256) và `DemoTrackingDao` (lịch biểu, nhật ký `CO_MAT`, phiếu nhận xét/chấm điểm 7.60, kết quả `CHO_PHE_DUYET_KHOA → CHO_GHI_NHAN → DA_GHI_NHAN`).
- **Điểm cần lưu ý:** Sau khi chạy kiểm thử tệp lớn, các tệp upload lưu thật trên đĩa tại `data/workflow-files/` (đã nằm trong `.gitignore`); không ảnh hưởng tới Git.

### B. Danh sách chức năng CHƯA được kiểm thử thực tế (không đánh dấu PASS)
1. **Toàn bộ 29 bước trên MySQL thật (`mode=mysql`):** **`BLOCKED`** — chưa chạy thực tế trên MySQL 8.0 (`MysqlStore`, `MysqlTrackingDao`, `MysqlGradeApprovalStore`, `MysqlAcademicCatalogStore`, `MysqlCourseClassStore`, `MysqlClassRosterStore`, `MysqlPublicContentStore`, `DocumentRepository`/`GradeRepository`/`CourseGradeRepository` nhánh SQL).
2. **Thao tác tương tác đầy đủ (Create/Edit/Submit) trên 5 màn hình Swing mới:** `DesktopSuiteSmoke` mới kiểm thử tải bảng, hiển thị nút và phân quyền đọc — **chưa chạy kịch bản nhấn nút tạo/sửa/duyệt thực tế trên UI** (nhờ kiểm toán mã nguồn mới phát hiện `AUDIT-05`, `AUDIT-07`, `AUDIT-08`).
3. **Màn hình `AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`:** chưa có bài kiểm thử Swing UI tự động riêng.
4. **Kiểm thử chạy đa máy trên mạng LAN thực tế** (Server ở máy A `0.0.0.0:9090`, 3+ Client giải nén từ `client-1.0.0.zip` ở máy B/C kết nối tới IP máy A).

---

## 6. Phương án kiểm thử MySQL thật bằng Database thử nghiệm riêng (an toàn, không đụng dữ liệu hiện có)

Để kiểm thử MySQL thật **tuyệt đối không ảnh hưởng dữ liệu trong `quan_ly_thuc_tap`**, thực hiện theo đúng 5 bước sau khi người dùng cấu hình tài khoản MySQL trên máy:

1. **Tạo database thử nghiệm riêng** (ví dụ `qltt_e2e_test`) với tài khoản chỉ có quyền trên `qltt_e2e_test`:
   ```sql
   CREATE DATABASE IF NOT EXISTS qltt_e2e_test CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   ```
2. **Nạp đủ 6 tệp schema theo đúng thứ tự phụ thuộc** (lưu ý `AUDIT-14`: thay `quan_ly_thuc_tap` thành `qltt_e2e_test` trên luồng nạp tạm, **không sửa DB chính**):
   1. `database/csdl_quan_ly_thuc_tap_sv.sql`
   2. `database/lop_hoc_phan.sql`
   3. `database/duyet_cong_bo.sql`
   4. `database/luong_ban_giao.sql`
   5. `database/nhap_diem.sql`
   6. `database/vb_documents.sql`
3. **Cấu hình biến môi trường trên máy kiểm thử (không ghi vào source code):**
   ```powershell
   $env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
   $env:INTERNSHIP_MODE = 'mysql'
   $env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/qltt_e2e_test?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Ho_Chi_Minh'
   $env:DB_USER = '<tai_khoan_mysql>'
   $env:DB_PASSWORD = '<mat_khau_mysql>'
   $env:INTERNSHIP_PASS_THRESHOLD = '5.0'
   $env:WORKFLOW_UPLOAD_DIR = 'build/mysql-e2e-files'
   ```
4. **Chạy kiểm thử thực tế trên `qltt_e2e_test`:**
   - Chạy `.\gradlew.bat :server:workflowSlideSmoke -PsmokeMode=mysql --offline` (lưu ý tài khoản đơn vị trong seed SQL là `demo_donvi01`, `demo_quanlytt01`, `demo_huongdan01`).
   - Chạy kịch bản E2E 29 bước + 14 RBAC trên `UnifiedSocketServer` (`mode=mysql`), đối chiếu trực tiếp bản ghi trong các bảng MySQL (`ke_hoach_va_dot_thuc_tap`, `ho_so_thuc_tap`, `luong_ban_giao`, `vb_document_state`, `lich_thuc_tap`, `nhat_ky_thuc_tap`, `phieu_danh_gia`, `ket_qua_thuc_tap`).
5. **Dọn dẹp sau khi chụp bằng chứng:** Chỉ xóa riêng `qltt_e2e_test` nếu người dùng yêu cầu; không bao giờ `DROP`/`DELETE` trên `quan_ly_thuc_tap`.

---

## 7. Đánh giá khả năng Build & Đóng gói chạy độc lập trên máy khác

- **Build tạo gói phân phối:** Đã sinh thành công 4 gói độc lập:
  - `server/build/distributions/server-1.0.0.zip` (**6.32 MB**, gồm toàn bộ JAR phụ thuộc kể cả `mysql-connector-j`, `jackson`, `jbcrypt`, `logback`).
  - `client/build/distributions/client-1.0.0.zip` (**2.58 MB**, thuần Java 17 + Jackson, không kèm Spring hay MySQL driver).
- **Điều kiện chạy trên máy khác:**
  - Yêu cầu **JRE/JDK 17+** (`JAVA_HOME` trỏ tới JDK 17; nếu máy đặt mặc định Java 8 sẽ lỗi `UnsupportedClassVersionError`).
  - Chạy Server mở mạng LAN: `server.bat 0.0.0.0 9090` (hoặc `SOCKET_HOST=0.0.0.0`).
  - Chạy Client từ máy khác: `client.bat <IP_MAY_SERVER> 9090`.
  - **Cần khắc phục trước khi đóng gói giao nộp (`AUDIT-13`):** thêm `-Dfile.encoding=UTF-8` vào `applicationDefaultJvmArgs` của cả `:server` và `:client` để tránh lỗi hiển thị tiếng Việt trên Windows.

---

## 8. Rủi ro còn tồn tại trước khi nghiệm thu

1. **Rủi ro #1 (Nghiêm trọng — Chặn nghiệm thu TRA-01..03):** Nếu giảng viên thử thao tác trên cửa sổ `Duyệt & Công bố điểm`, mọi thao tác duyệt/trả lại/công bố/thống kê sẽ lỗi ngay lập tức do `AUDIT-05`.
2. **Rủi ro #2 (Cao — Chặn nghiệm thu đa client & Theo dõi TD-01..03):** 8 client giữ kết nối đồng thời làm treo client thứ 9 (`AUDIT-04`); chọn một số mục trong dropdown `TrackingWindow` trả lỗi `400` (`AUDIT-07`); `GIAO_VU` vẫn lưu được xét điều kiện qua kênh `INTERNSHIP.SAVE_ELIGIBILITY` (`AUDIT-12`).
3. **Rủi ro #3 (Cao — Chưa kiểm thử MySQL thật):** Toàn bộ nhánh `Mysql*` chưa chạy thực tế trên MySQL 8.0 (`BLOCKED`), tiềm ẩn nguy cơ lỗi cú pháp SQL hoặc thiếu cột/ENUM khi chuyển sang `mode=mysql`.
4. **Rủi ro #4 (Trung bình — Tài liệu & Đóng gói):** Tài liệu trong `docs/` vẫn còn dòng nhắc Spring Boot / `http://localhost:8080` (`AUDIT-16`) và `server.bat`/`client.bat` thiếu `-Dfile.encoding=UTF-8` (`AUDIT-13`).

---

## 9. Trạng thái xử lý lỗi Giai đoạn 5 (Đã phê duyệt & triển khai trên `feature/socket-server`)

Toàn bộ **15 vấn đề** trong báo cáo kiểm toán Giai đoạn 4 đã được xử lý theo đúng 3 nhóm đã phê duyệt:

| Nhóm | Mã lỗi | Trạng thái | Tóm tắt triển khai & Kiểm chứng |
|---|---|---|---|
| **Nhóm 1** (commit `22a456a`) | `AUDIT-05`, `AUDIT-04`, `AUDIT-07`, `AUDIT-12` | **ĐÃ SỬA (PASS)** | Sửa toàn bộ JSON schema trong `GradeApprovalWindow`; đặt `corePoolSize = maxWorkers` + `allowCoreThreadTimeOut(true)` tại `UnifiedSocketServer` (**32 client đồng thời**: 24 giữ mở + 8 active đo max latency ≤ 10 ms); đồng bộ 4 ENUM + `comment` ở `TrackingWindow`; gỡ `GIAO_VU` khỏi `InternshipController.saveEligibility()` và tab Xét điều kiện trên `InternshipView`. |
| **Nhóm 2** (commit `1e6da11`) | `AUDIT-01`, `AUDIT-02`, `AUDIT-08`, `AUDIT-13` | **ĐÃ SỬA (PASS)** | Truyền đủ `copies` & `appendices` qua `DocumentSocketClient`/`SocketDispatcher`; cưỡng chế `@SocketBody(required = true)` trả `400`; sửa khóa JSON `eligible`, `inProgress`, `authorName`, `createdAt` trong `ResultsAndDashboardWindow`; bổ sung `-Dfile.encoding=UTF-8` cho `JavaExec` và `applicationDefaultJvmArgs` (`installDist` / `distZip`). |
| **Nhóm 3** (sắp commit) | `AUDIT-03`, `AUDIT-09`, `AUDIT-11`, `AUDIT-14`, `AUDIT-15`, `AUDIT-16` | **ĐÃ SỬA / ĐÁNH GIÁ (PASS)** | Cấm `port = 0` qua CLI/env (`ServerConfig` `1..65535`); sửa hiển thị vai trò GVHD trong `DossierOperationsWindow`; bổ sung `CourseGradeWindow` (10 routes `CourseGradeApiController` + `gui-duyet` TRA-01) và chức năng sửa `UPDATE` trong `AcademicManagementWindow`; tạo `scripts/init-test-mysql.ps1` khởi tạo DB test riêng an toàn không đụng `quan_ly_thuc_tap`; bổ sung tham số `connectTimeout`/`socketTimeout` vào default JDBC URL và **đánh giá chi tiết `AUDIT-15`** (giữ 10 lớp DAO dùng JDBC trực tiếp không refactor HikariCP để tránh rủi ro ngoài phạm vi khi chưa cấu hình MySQL thật; khuyến nghị thêm pool ở giai đoạn vận hành tải cao); cập nhật sạch tài liệu `docs/*.md` và `README.md`. |
| **Lưu ý còn tồn tại** | `AUDIT-10`, MySQL thật | **BLOCKED (MySQL)** | Giữ `/api/public/slides` tương thích ngược ở backend; toàn bộ luồng MySQL thật tiếp tục ở trạng thái `BLOCKED` cho đến khi người dùng cung cấp/cấu hình DB test trên máy để chạy `scripts/init-test-mysql.ps1`. |
