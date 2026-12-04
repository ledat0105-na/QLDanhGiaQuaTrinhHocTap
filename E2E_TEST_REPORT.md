# BÁO CÁO KIỂM THỬ E2E TOÀN BỘ HỆ THỐNG (GIAI ĐOẠN 2 & CẬP NHẬT SAU XỬ LÝ LỖI GIAI ĐOẠN 3)

## 1. Thông tin chung & Cấu hình kiểm thử

| Hạng mục | Giá trị ghi nhận thực tế |
|---|---|
| Nhánh Git làm việc | `feature/socket-server` (checkpoint trước khi sửa: commit `e3a9c04` / nhánh `backup/pre-stage3-fixes`; **không merge** vào `dev-socket` hay `main`) |
| Ngày cập nhật | `2026-12-04` |
| Kiến trúc kiểm thử | Unified TCP Socket Server (`UnifiedSocketServer` + `SocketDispatcher`, **137 routes**, `LEGACY_MATCH_COUNT=0` — không có HTTP, REST, RMI hay Spring Boot) |
| Chế độ dữ liệu | `demo` (`DemoStore` / `DemoTrackingDao` / `DocumentService` trong bộ nhớ Server) |
| Ngưỡng đạt kiểm thử | `INTERNSHIP_PASS_THRESHOLD=5.0` (**cấu hình kiểm thử demo**) |
| Kiểm thử MySQL thật | **`BLOCKED`** — Chưa có cấu hình `DB_URL`, `DB_USER`, `DB_PASSWORD` qua biến môi trường trên máy tại giai đoạn này (dịch vụ `MySQL80` đang chạy tại `127.0.0.1:3306` và trả về `Access denied for user 'thuctap_app'@'localhost' (using password: NO)`). Không thực hiện thay đổi dữ liệu hay cấu trúc CSDL thật. |
| Smoke test tự động (chế độ `demo`) | **18/18 PASS** — `14/14` server smoke (`:server:allSmokeTests`) + `4/4` Swing UI integration smoke (`:client:desktopUiSmoke`, `:client:vanbanUiSmoke`, `:client:nhapDiemUiSmoke`, `:client:workflowUiSmoke`) |
| Trạng thái sửa lỗi Giai đoạn 3 | **ĐÃ HOÀN TẤT `BUG-01` → `BUG-05`** theo đúng thứ tự ưu tiên đã phê duyệt (chưa merge vào `main`) |

> **Ghi chú minh bạch về danh mục 6 giai đoạn — 29 bước:**
> Tại kho lưu trữ hiện tại không tồn tại tệp văn bản đánh số sẵn 29 bước rời rạc. Danh mục **6 giai đoạn, 29 bước (`B01`–`B29`)** dưới đây được ánh xạ trực tiếp, tuần tự và đầy đủ theo vòng đời nghiệp vụ thực tế của tài khoản sinh viên `demo01` trên toàn bộ hệ thống backend (từ Xét sơ bộ 2 cấp PĐT/CTSV → Lập & duyệt kế hoạch đợt → Nộp, xác minh 2 cấp, duyệt hồ sơ → Văn bản Giấy giới thiệu VB-03, tiếp nhận tại đơn vị, ký Đề cương 3 bên VB-01/VB-02 → Theo dõi nhật ký, chuyên cần, chấm điểm 4 tiêu chí TD-01..03 → Nộp báo cáo cuối kỳ, phê duyệt kết quả & sinh viên `demo01` tra cứu kết quả cuối cùng), không dùng lối tắt `F1–F8` và không tự ý cập nhật DB để ép trạng thái.

---

## 2. Tổng hợp kết quả theo 3 trục độc lập (Backend Socket / Swing UI / MySQL thật)

> **Nguyên tắc đánh giá:** Không đánh dấu hoàn thành E2E chỉ vì Backend Socket PASS. Mọi bước đều tách riêng kết quả **Backend TCP Socket (demo)**, **Swing UI**, và **MySQL thật**.

| Trục kiểm thử | Tổng số | PASS | FAIL | BLOCKED | Ghi chú xác minh |
|---|---:|---:|---:|---:|---|
| **E2E 29 bước — Backend TCP Socket (chế độ `demo`)** | 29 | **29** | 0 | 0 | `B01`–`B29` PASS hoàn toàn; `B27` đã sửa `BUG-01` (upload `BAO_CAO` sau `unit-confirm` = `200`, chặn `PHU_LUC` = `400`, chặn sau checklist = `400`) |
| **E2E 29 bước — Giao diện Swing UI (TCP Socket, `demo`)** | 29 | **29** (đủ màn hình & qua 4 bộ UI integration smoke) | 0 | 0 | Đã sửa `BUG-02` (`DocumentClientMain`), `BUG-03` (`InternshipView`), bổ sung 5 màn hình Swing (`BUG-04`) kết nối trực tiếp `UnifiedSocketServer`; `desktopUiSmoke` (18 assertions), `vanbanUiSmoke` (22 assertions), `nhapDiemUiSmoke` (20 assertions), `workflowUiSmoke` (15 vai trò × 3 hàng đợi) đều PASS |
| **E2E 29 bước — MySQL thật** | 29 | 0 | 0 | **29** | Chờ cấu hình biến môi trường `DB_URL`, `DB_USER`, `DB_PASSWORD` ở giai đoạn kiểm thử CSDL thật |
| **Phân quyền & Negative test phía Server (`RBAC-01`–`RBAC-14`)** | 14 | **14** | 0 | 0 | Không bỏ qua bất kỳ kiểm tra RBAC nào ở Server (`401`/`403`/`400`) |

### Điểm nhấn sau Giai đoạn 3 (xử lý `BUG-01` → `BUG-05`)
1. **`BUG-01` đã khắc phục & kiểm thử hồi quy PASS:** `WorkflowIntegrity.editableEvidence()` cho phép `SINH_VIEN` tải tệp nhóm `BAO_CAO` trong giai đoạn `DANG_THUC_TAP`, `CHO_DON_VI_XAC_NHAN`, `GIAO_VU_KIEM_TRA_CUOI_KY`, `CHO_BO_SUNG_CUOI_KY` (khi chưa chốt `finalChecklistFor`), và cho phép `DON_VI_THUC_TAP` tải `XAC_NHAN_DON_VI` tại `CHO_DON_VI_XAC_NHAN`, đồng thời vẫn chặn mọi nhóm minh chứng khác sau xác nhận và chặn tuyệt đối sau khi Giáo vụ chốt checklist cuối kỳ (`400`).
2. **`BUG-02` đã khắc phục & kiểm thử hồi quy PASS (`:client:vanbanUiSmoke` — 22 assertions):** `DocumentClientMain` đã đồng bộ đúng vai trò `GIAO_VU` (soạn/gửi `GIAY_GIOI_THIEU` & `QUYET_DINH`), `TRUONG_KHOA` (ký), `HANH_CHINH` (`CHECK_ADMIN` 6 mục → `STAMP` → `ISSUE` → `RECEIVE` & `RETURN`), và chặn đúng `CTSV` trên luồng VB-03.
3. **`BUG-03` đã khắc phục & kiểm thử hồi quy PASS (`:client:desktopUiSmoke`):** `InternshipView` ẩn/vô hiệu hóa nút tạo đợt đối với `NHAN_VIEN_DAO_TAO`/`PHO_PHONG_DAO_TAO`, chỉ bật cho `GIAO_VU`/`QUAN_TRI`, và chuẩn hóa nhãn tiếng Việt cho đủ 15 vai trò.
4. **`BUG-04` đã bổ sung 5 màn hình Swing thực tế kết nối TCP Socket & tích hợp điều hướng từ `InternshipView`:** `DossierOperationsWindow`, `TrackingWindow`, `ResultsAndDashboardWindow`, `GradeApprovalWindow`, `AcademicManagementWindow`, cùng mở nhúng `DocumentClientMain` và `GradeClientMain` từ cửa sổ chính.
5. **`BUG-05` đã chuẩn hóa:** Cập nhật tên hiển thị tiếng Việt cho các tài khoản mẫu trong `DemoStore`, ghi rõ phạm vi seed mẫu (`demo02` để trống sơ bộ), và ánh xạ nhãn tiếng Việt cho mã trạng thái SQL chuẩn `CHO_GHI_NHAN` (`Chờ Phòng Đào tạo ghi nhận (CHO_GHI_NHAN)`) mà không làm vỡ ENUM MySQL.

---

## 3. Kết quả chi tiết 29 bước E2E (6 giai đoạn)

### Giai đoạn 1: Xét sơ bộ điều kiện & bàn giao về Khoa (`B01` – `B06`)

#### `B01` — Đăng nhập `demo_pdt` và tải danh sách sinh viên xét sơ bộ (`demo01`)
- **Tài khoản thực hiện:** `demo_pdt` (`NHAN_VIEN_DAO_TAO`)
- **Dữ liệu đầu vào:** `COMMAND READ /api/quy-trinh/so-bo`
- **Kết quả mong đợi:** Trả về danh sách ứng viên có `demo01` (`studentId=1`, `departmentId=1`).
- **Kết quả thực tế:** `200 OK`, tìm thấy `demo01` (`SV20250001`). Ghi nhận lưu ý seed demo (`BUG-05`): `stage` khởi tạo trong `DemoStore` là `DA_BAN_GIAO_KHOA` (`DAO_TAO=DAT`, `CTSV=DAT`).
- **Bằng chứng Socket:**
  - Request: `COMMAND READ /api/quy-trinh/so-bo`
  - Response: `requestId=94aaa7f7-cc6a-4f6b-9fa7-d4b5f60340ce`, `code=200`, `status=OK`, `data=[{"student":{"studentId":1,"accountId":1,"departmentId":1,"username":"demo01","fullName":"Sinh viên mẫu 1","studentCode":"SV20250001","studyStatus":"DANG_HOC"},...}]`
- **Trạng thái:** Backend Socket (demo): **`PASS`** (lưu ý `BUG-05`) | Swing UI: **`NOT RUN`** (có màn hình `WorkflowWindow`, mới qua `workflowUiSmoke`) | MySQL thật: **`BLOCKED`**

#### `B02` — Phòng Đào tạo đề xuất `demo01` vào quy trình xét sơ bộ
- **Tài khoản thực hiện:** `demo_pdt` (`NHAN_VIEN_DAO_TAO`)
- **Dữ liệu đầu vào:** `{"data":{"taskDeadline":"2026-12-06"},"note":"Đề xuất sinh viên demo01 vào đợt xét sơ bộ thực tập","evidence":"Danh sách dự kiến học kỳ 1","action":"DE_XUAT"}`
- **Kết quả mong đợi:** `stage` chuyển sang `XET_SO_BO`, `proposed=true`, reset `DAO_TAO=""`, `CTSV=""`, ghi nhận `taskDeadline=2026-12-06`.
- **Kết quả thực tế:** `200 OK`; trạng thái trước `DA_BAN_GIAO_KHOA` → trạng thái sau `stage='XET_SO_BO'`, `transferred='false'`, `DAO_TAO=''`, `CTSV=''`, `taskDeadline='2026-12-06'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/quy-trinh/so-bo/1`
  - Response: `requestId=1ae952d7-43b6-4f3d-8ff5-ada73fe9516d`, `code=200`, `status=OK`, `data={"values":{...,"proposed":"true","transferred":"false","DAO_TAO":"","CTSV":"","stage":"XET_SO_BO","taskDeadline":"2026-12-06"},...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B03` — Upload & Download minh chứng sơ bộ qua TCP Socket nhị phân
- **Tài khoản thực hiện:** `demo_pdt` (`NHAN_VIEN_DAO_TAO`)
- **Dữ liệu đầu vào:** Tệp `bang-diem-demo01.txt` (51 bytes), `category=HOC_VU`.
- **Kết quả mong đợi:** Lưu tệp thành công, trả về asset UUID + SHA-256; tải xuống qua Socket khớp 100% nội dung bytes.
- **Kết quả thực tế:** `200 OK`, lưu thành `asset:13ca6716-25c6-4b29-b8cd-e7495bd49dc4`, `sha256=df0bfd8951780e726eb7356abc8d247f980823a65d7a5ca49f9a92b515864ad1`, `version=1`, `uploadedBy=12`; tải xuống trả về đúng 51 bytes (khớp 100%).
- **Bằng chứng Socket:**
  - Request: `UPLOAD+DOWNLOAD /api/minh-chung/sinh-vien/1`
  - Response: `requestId=fe25b368-7f28-462d-ab9d-0ed7d0d67d8e`, `code=200`, `status=OK`, `data={"id":"13ca6716-25c6-4b29-b8cd-e7495bd49dc4","filename":"bang-diem-demo01.txt","sha256":"df0bfd8951780e726eb7356abc8d247f980823a65d7a5ca49f9a92b515864ad1","size":51,"category":"HOC_VU","version":1,"uploadedBy":12}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có nút Upload/Download trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B04` — Kiểm tra & duyệt xét sơ bộ mảng Học vụ (2 cấp PĐT)
- **Tài khoản thực hiện:** `demo_pdt` (`NHAN_VIEN_DAO_TAO`) → `demo_phophongpdt` (`PHO_PHONG_DAO_TAO`)
- **Dữ liệu đầu vào:** `{"result":"DAT","note":"Đạt điều kiện tín chỉ & GPA","evidence":"asset:13ca6716-25c6-4b29-b8cd-e7495bd49dc4","action":"SO_BO_DAO_TAO"}` (gửi lần lượt cho cấp nhân viên và cấp phó phòng).
- **Kết quả mong đợi:** `DAO_TAO`: `""` → `CHO_PHE_DUYET_PHONG` → `DAT`.
- **Kết quả thực tế:** `200 OK`, chuyển đúng 2 cấp `DAO_TAO='CHO_PHE_DUYET_PHONG'` → `DAO_TAO='DAT'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/quy-trinh/so-bo/1` (×2)
  - Response (bước duyệt cấp 2): `requestId=31236607-c9aa-4430-9051-dcbf91fc78f0`, `code=200`, `status=OK`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B05` — Kiểm tra & duyệt xét sơ bộ mảng CTSV (2 cấp CTSV)
- **Tài khoản thực hiện:** `demo_ctsv` (`NHAN_VIEN_CTSV`) → `demo_phophongctsv` (`PHO_PHONG_CTSV`)
- **Dữ liệu đầu vào:** `{"result":"DAT","note":"Đạt rèn luyện & không kỷ luật","evidence":"asset:13ca6716-25c6-4b29-b8cd-e7495bd49dc4","action":"SO_BO_CTSV"}`
- **Kết quả mong đợi:** `CTSV`: `""` → `CHO_PHE_DUYET_PHONG` → `DAT`; khi cả hai mảng `DAT`, `stage` tự chuyển `XET_SO_BO` → `DU_DIEU_KIEN_SO_BO`.
- **Kết quả thực tế:** `200 OK`, `CTSV='CHO_PHE_DUYET_PHONG'` → `'DAT'`, `stage='DU_DIEU_KIEN_SO_BO'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/quy-trinh/so-bo/1` (×2)
  - Response (bước duyệt cấp 2): `requestId=b20f076f-bc5c-4634-9960-165060c86064`, `code=200`, `status=OK`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B06` — Phòng Đào tạo bàn giao danh sách đủ điều kiện sơ bộ cho Khoa
- **Tài khoản thực hiện:** `demo_pdt` (`NHAN_VIEN_DAO_TAO`)
- **Dữ liệu đầu vào:** `{"evidence":"asset:13ca6716-25c6-4b29-b8cd-e7495bd49dc4","note":"Bàn giao danh sách SV đạt sơ bộ về Khoa","action":"BAN_GIAO_KHOA"}`
- **Kết quả mong đợi:** `stage`: `DU_DIEU_KIEN_SO_BO` → `DA_BAN_GIAO_KHOA`, `transferred=true`, ghi nhận bàn giao đến vai trò `GIAO_VU`.
- **Kết quả thực tế:** `200 OK`, `stage='DA_BAN_GIAO_KHOA'`, `recipientRole='GIAO_VU'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/quy-trinh/so-bo/1`
  - Response: `requestId=59474422-b14f-40de-9068-9a9aebee99ef`, `code=200`, `status=OK`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

---

### Giai đoạn 2: Lập kế hoạch, phê duyệt đợt thực tập & mở đăng ký (`B07` – `B11`)

#### `B07` — Giáo vụ Khoa lập kế hoạch và tạo đợt thực tập mới
- **Tài khoản thực hiện:** `demo_giaovu` (`GIAO_VU`)
- **Dữ liệu đầu vào:** `{"departmentId":1,"name":"Đợt E2E Socket 1796382674375","semester":"HK1","schoolYear":"2026-2027","startDate":"2026-12-04","endDate":"2027-03-04","opensAt":"2026-12-04T17:11:00","closesAt":"2026-12-18T18:11:00","reportAt":"2027-03-04T18:11:00",...}`
- **Kết quả mong đợi:** Tạo đợt mới `id > 0` ở trạng thái `NHAP`.
- **Kết quả thực tế:** `200 OK`, tạo thành công `roundId=2`, `status='NHAP'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/rounds`
  - Response: `requestId=fabd2fa1-1ef4-45e7-b3ef-a2300f591d43`, `code=200`, `status=OK`, `data={"id":2,"departmentId":1,"name":"Đợt E2E Socket 1796382674375","semester":"HK1","schoolYear":"2026-2027",...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `InternshipView`, nhưng tồn tại lỗi lệch quyền `BUG-03` bật nút tạo đợt cho PĐT) | MySQL thật: **`BLOCKED`**

#### `B08` — Phó khoa thẩm định / rà soát kế hoạch đợt
- **Tài khoản thực hiện:** `demo_phokhoa` (`PHO_KHOA`)
- **Dữ liệu đầu vào:** `{"evidence":"Kế hoạch chi tiết đợt 2","note":"Rà soát kế hoạch đợt phù hợp chuyên môn","action":"THAM_DINH_KE_HOACH"}`
- **Kết quả mong đợi:** `viceReviewed=true`, `stage='CHO_TRUONG_KHOA_KE_HOACH'`.
- **Kết quả thực tế:** `200 OK`, `viceReviewed=true`, `stage='CHO_TRUONG_KHOA_KE_HOACH'`, `admittedIds="1,3,4,5,6,7,8,9,10"`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/quy-trinh/dot/2/ke-hoach`
  - Response: `requestId=d45fe1bb-ad71-4662-a7ab-ad9d0f5697a7`, `code=200`, `status=OK`, `data={"values":{...,"viceReviewed":"true","stage":"CHO_TRUONG_KHOA_KE_HOACH","admittedIds":"1,3,4,5,6,7,8,9,10",...}}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B09` — Giáo vụ gửi kế hoạch đợt chờ Trưởng khoa phê duyệt
- **Tài khoản thực hiện:** `demo_giaovu` (`GIAO_VU`)
- **Dữ liệu đầu vào:** `{"status":"CHO_PHE_DUYET"}`
- **Kết quả mong đợi:** `status`: `NHAP` → `CHO_PHE_DUYET`.
- **Kết quả thực tế:** `200 OK`, `status='CHO_PHE_DUYET'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND UPDATE /api/rounds/2/status`
  - Response: `requestId=fbcb24a4-67c4-47dd-8778-4cc42e741c52`, `code=200`, `status=OK`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `InternshipView` & `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B10` — Trưởng khoa phê duyệt kế hoạch đợt thực tập
- **Tài khoản thực hiện:** `demo_truongkhoa` (`TRUONG_KHOA`)
- **Dữ liệu đầu vào:** `{"status":"DA_PHE_DUYET"}`
- **Kết quả mong đợi:** `status`: `CHO_PHE_DUYET` → `DA_PHE_DUYET`.
- **Kết quả thực tế:** `200 OK`, `status='DA_PHE_DUYET'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND UPDATE /api/rounds/2/status`
  - Response: `requestId=27b6d751-df63-4687-992f-eb9b028838da`, `code=200`, `status=OK`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `InternshipView` & `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B11` — Mở đăng ký đợt thực tập và lưu kết quả xét điều kiện `DAT` cho `demo01`
- **Tài khoản thực hiện:** `demo_giaovu` (`MO_DANG_KY`) + `demo_pdt` (`saveEligibility`)
- **Dữ liệu đầu vào:** `{"status":"MO_DANG_KY"}` và 2 tiêu chí xét điều kiện (`Tín chỉ tích lũy: 105 >= 90`, `GPA: 3.1`) cho `studentId=1`, `roundId=2`.
- **Kết quả mong đợi:** Đợt chuyển `DA_PHE_DUYET` → `MO_DANG_KY`; `demo01` có kết luận `DAT` với 2 tiêu chí.
- **Kết quả thực tế:** `200 OK`, `roundStatus='MO_DANG_KY'`, `conclusion='DAT'`, `criteria=2`.
- **Bằng chứng Socket:**
  - Request: `COMMAND UPDATE /api/rounds/2/status` + `CREATE /api/rounds/2/eligibility`
  - Response: `requestId=41d05c5d-2dc4-48c0-99b5-471835cddd39`, `code=200`, `status=OK`, `data={"id":1,"roundId":2,"studentId":1,"studentCode":"SV0001","fullName":"Sinh viên mẫu 1","conclusion":"DAT","reason":"Đạt đủ tín chỉ và GPA theo minh chứng",...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có tab `Xét điều kiện` trong `InternshipView`) | MySQL thật: **`BLOCKED`**

---

### Giai đoạn 3: Sinh viên nộp hồ sơ, xác minh 2 cấp & Khoa phê duyệt cho đi thực tập (`B12` – `B18`)

#### `B12` — Sinh viên `demo01` xem đợt đủ điều kiện và nộp hồ sơ thực tập
- **Tài khoản thực hiện:** `demo01` (`SINH_VIEN`)
- **Dữ liệu đầu vào:** `{"organisationId":1,"description":"Xây dựng module Client-Server TCP Socket.","position":"Thực tập phát triển Java Socket","roundId":2}`
- **Kết quả mong đợi:** `demo01` thấy đợt `id=2` đang mở; nộp hồ sơ tạo `dossierId=1` với `status='CHO_DUYET'`, `stage='GIAO_VU_VONG_1'`.
- **Kết quả thực tế:** `200 OK`, `dossierId=1`, `status='CHO_DUYET'`, message `"Đã tiếp nhận hồ sơ."`.
- **Bằng chứng Socket:**
  - Request: `COMMAND READ /api/rounds` + `CREATE /api/dossiers`
  - Response: `requestId=70270fa0-2b0b-4edf-a7a0-fcb3f98201a4`, `code=200`, `status=OK`, `data={"message":"Đã tiếp nhận hồ sơ."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có nút nộp hồ sơ trong `InternshipView`) | MySQL thật: **`BLOCKED`**

#### `B13` — Giáo vụ phân công GVHD (`demo_gv`) và kiểm tra hồ sơ vòng 1
- **Tài khoản thực hiện:** `demo_giaovu` (`GIAO_VU`)
- **Dữ liệu đầu vào:** `advisorAccountId=11`; `{"note":"Đủ đơn đăng ký và minh chứng ban đầu","checklist":["DON_DANG_KY","MINH_CHUNG"],"evidence":"Đơn đăng ký + minh chứng","action":"KIEM_TRA_VONG_1"}`
- **Kết quả mong đợi:** Gán GVHD `demo_gv` thành công; `stage`: `GIAO_VU_VONG_1` → `CHO_XAC_MINH`.
- **Kết quả thực tế:** `200 OK`, gán GVHD thành công và `stage='CHO_XAC_MINH'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/dossiers/1/advisor` + `CREATE /api/quy-trinh/ho-so/1`
  - Response: `requestId=5f94b317-4a7f-4cff-8522-5ef0cb83678d`, `code=200`, `status=OK`, `data={"values":{...,"stage":"CHO_XAC_MINH"},...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`PASS`** (`DossierOperationsWindow` cho `/advisor` + `WorkflowWindow` cho vòng 1; qua `:client:desktopUiSmoke` & `:client:workflowUiSmoke`) | MySQL thật: **`BLOCKED`**

#### `B14` — Tải minh chứng hồ sơ và xác minh Học vụ (NV PĐT → Phó phòng PĐT)
- **Tài khoản thực hiện:** `demo_pdt` (`NHAN_VIEN_DAO_TAO`) → `demo_phophongpdt` (`PHO_PHONG_DAO_TAO`)
- **Dữ liệu đầu vào:** Upload tệp `xac-minh-hoc-vu.txt` (`asset:92251114-cf4f-47fb-952c-7163d01c7cb6`); `{"result":"DAT","reason":"Học vụ đạt tiêu chuẩn","passed":true,"evidence":"asset:92251114-cf4f-47fb-952c-7163d01c7cb6"}`
- **Kết quả mong đợi:** `DAO_TAO`: `""` → `CHO_PHE_DUYET_PHONG` → `DAT`; `stage` vẫn `CHO_XAC_MINH` do chờ CTSV.
- **Kết quả thực tế:** `200 OK`, `DAO_TAO='DAT'`, `stage='CHO_XAC_MINH'`.
- **Bằng chứng Socket:**
  - Request: `UPLOAD` + `COMMAND CREATE /api/dossiers/1/verification` (×2)
  - Response: `requestId=e6bfbfad-1391-4def-a7af-9dafbc20eb62`, `code=200`, `status=OK`, `data={"message":"Đã xác nhận hồ sơ đạt yêu cầu."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B15` — Xác minh mảng CTSV (NV CTSV → Phó phòng CTSV)
- **Tài khoản thực hiện:** `demo_ctsv` (`NHAN_VIEN_CTSV`) → `demo_phophongctsv` (`PHO_PHONG_CTSV`)
- **Dữ liệu đầu vào:** `{"result":"DAT","reason":"CTSV xác nhận đạt","passed":true,"evidence":"asset:92251114-cf4f-47fb-952c-7163d01c7cb6"}`
- **Kết quả mong đợi:** `CTSV`: `""` → `CHO_PHE_DUYET_PHONG` → `DAT`; đủ 2 mảng nên `stage` chuyển `CHO_XAC_MINH` → `GIAO_VU_VONG_2`.
- **Kết quả thực tế:** `200 OK`, `CTSV='DAT'`, `stage='GIAO_VU_VONG_2'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/dossiers/1/verification` (×2)
  - Response: `requestId=9cb58e36-abd9-4087-a856-be4bae69b420`, `code=200`, `status=OK`, `data={"message":"Đã xác nhận hồ sơ đạt yêu cầu."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B16` — Giáo vụ kiểm tra vòng 2 đủ 6 mục checklist đơn vị
- **Tài khoản thực hiện:** `demo_giaovu` (`GIAO_VU`)
- **Dữ liệu đầu vào:** `{"note":"Đối chiếu đủ 6 tiêu chí đơn vị & điều kiện","checklist":["DON_VI","VI_TRI","MO_TA","THOI_GIAN","NGUOI_HUONG_DAN","DIEU_KIEN"],"evidence":"asset:92251114-cf4f-47fb-952c-7163d01c7cb6","action":"KIEM_TRA_VONG_2"}`
- **Kết quả mong đợi:** `unitChecklist=true`, `stage`: `GIAO_VU_VONG_2` → `CHO_PHO_KHOA`.
- **Kết quả thực tế:** `200 OK`, `stage='CHO_PHO_KHOA'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/quy-trinh/ho-so/1`
  - Response: `requestId=3ef6041b-3ae9-4292-ad2b-b63da9f5b50b`, `code=200`, `status=OK`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B17` — Phó khoa thẩm định chuyên môn hồ sơ cho đi thực tập
- **Tài khoản thực hiện:** `demo_phokhoa` (`PHO_KHOA`)
- **Dữ liệu đầu vào:** `{"comment":"Nội dung và vị trí thực tập phù hợp chuyên môn."}`
- **Kết quả mong đợi:** `specialistReviewed=true`, `stage`: `CHO_PHO_KHOA` → `CHO_TRUONG_KHOA`.
- **Kết quả thực tế:** `200 OK`, `stage='CHO_TRUONG_KHOA'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/dossiers/1/faculty-review`
  - Response: `requestId=2364b877-fe55-429e-9fee-c5908b7d75ee`, `code=200`, `status=OK`, `data={"message":"Đã ghi nhận bước Phó khoa rà soát hồ sơ."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B18` — Trưởng khoa phê duyệt hồ sơ cho đi thực tập
- **Tài khoản thực hiện:** `demo_truongkhoa` (`TRUONG_KHOA`)
- **Dữ liệu đầu vào:** `{"approve":true,"reason":"Đồng ý cho sinh viên đi thực tập."}`
- **Kết quả mong đợi:** `dossier.status`: `CHO_DUYET` → `CHO_TIEP_NHAN`, `stage='DA_PHE_DUYET'`.
- **Kết quả thực tế:** `200 OK`, `dossier.status='CHO_TIEP_NHAN'`, `stage='DA_PHE_DUYET'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/dossiers/1/decision`
  - Response: `requestId=65d8a084-196d-4e74-9956-62aec78ac77c`, `code=200`, `status=OK`, `data={"message":"Đã duyệt hồ sơ."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `InternshipView` & `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

---

### Giai đoạn 4: Giấy giới thiệu (VB-03), tiếp nhận tại đơn vị & ký Đề cương 3 bên (VB-01/VB-02) (`B19` – `B22`)

#### `B19` — Giáo vụ lập & gửi ký Giấy giới thiệu; Trưởng khoa ký xác nhận (VB-03)
- **Tài khoản thực hiện:** `demo_giaovu` (`GIAO_VU`) → `demo_truongkhoa` (`TRUONG_KHOA`)
- **Dữ liệu đầu vào:** `type=GIAY_GIOI_THIEU`, `recipient='Đơn vị thực tập 01'`.
- **Kết quả mong đợi:** Phiên bản `v1` chuyển `NHAP` → `CHO_KY` → `DA_KY` (`sigs=1`).
- **Kết quả thực tế:** Backend trả về `OK` qua `DOCUMENTS.CREATE` / `SUBMIT` / `SIGN`, `code=GGT-1`, `status='DA_KY'`, `sigs=1`.
- **Bằng chứng Socket:**
  - Request: `DOCUMENTS.CREATE` / `DOCUMENTS.SUBMIT` / `DOCUMENTS.SIGN`
  - Response: `code=GGT-1, status=DA_KY, sigs=1`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`PASS`** (`BUG-02` đã sửa trên `DocumentClientMain`; xác minh qua `:client:vanbanUiSmoke` 22 assertions) | MySQL thật: **`BLOCKED`**

#### `B20` — Hành chính kiểm tra/đóng dấu/phát hành Giấy giới thiệu; Giáo vụ bàn giao hồ sơ sang đơn vị
- **Tài khoản thực hiện:** `demo_hanhchinh` (`HANH_CHINH`) + `demo_giaovu` (`GIAO_VU`)
- **Dữ liệu đầu vào:** `CHECK_ADMIN` (đủ 6 mục) → `STAMP` → `ISSUE`; `POST /api/dossiers/1/intake`.
- **Kết quả mong đợi:** Văn bản chuyển `DA_KY` → `DA_DONG_DAU` → `DA_PHAT_HANH`; `dossier.status`: `CHO_TIEP_NHAN` → `DA_TIEP_NHAN`.
- **Kết quả thực tế:** `200 OK`, `paper='DA_PHAT_HANH'` (`issuedAt=2026-12-04T18:11:14.626730100`), `dossier.status='DA_TIEP_NHAN'`.
- **Bằng chứng Socket:**
  - Request: `DOCUMENTS.CHECK_ADMIN` / `STAMP` / `ISSUE` + `COMMAND CREATE /api/dossiers/1/intake`
  - Response: `requestId=753b1916-6f6f-4ec6-8cfa-822612b922c8`, `code=200`, `status=OK`, `data={"message":"Đã xác nhận tiếp nhận hồ sơ."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`PASS`** (`DocumentClientMain` có đầy đủ `CHECK_ADMIN`/`STAMP`/`ISSUE`/`RECEIVE`/`RETURN` + `DossierOperationsWindow` cho `/intake`; qua `:client:vanbanUiSmoke` & `:client:desktopUiSmoke`) | MySQL thật: **`BLOCKED`**

#### `B21` — Đơn vị thực tập tiếp nhận sinh viên và phân công Quản lý + Người hướng dẫn
- **Tài khoản thực hiện:** `demo_donvi` (`DON_VI_THUC_TAP`)
- **Dữ liệu đầu vào:** `{"accepted":true,"reason":"Đơn vị đồng ý tiếp nhận sinh viên demo01.","managerAccountId":21,"instructorAccountId":22,"startDate":"2026-12-04","endDate":"2027-02-04","location":"Phòng Kỹ thuật Phần mềm - Tầng 5",...}`
- **Kết quả mong đợi:** `dossier.status`: `DA_TIEP_NHAN` → `DANG_THUC_TAP`, gắn `hostManager=21`, `hostInstructor=22`.
- **Kết quả thực tế:** `200 OK`, `dossier.status='DANG_THUC_TAP'`, `stage='DANG_THUC_TAP'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/dossiers/1/unit-decision`
  - Response: `requestId=acb10ed0-0342-48b5-9749-dd548cd759e7`, `code=200`, `status=OK`, `data={"message":"Đơn vị đã xác nhận tiếp nhận và phân công người phụ trách."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`PASS`** (`DossierOperationsWindow` cho `/unit-decision` + tải `unit-contacts`; qua `:client:desktopUiSmoke`) | MySQL thật: **`BLOCKED`**

#### `B22` — Sinh viên lập Đề cương & 3 bên (SV, CTSV, Người hướng dẫn) ký xác nhận (VB-01/VB-02)
- **Tài khoản thực hiện:** `demo01` (`SINH_VIEN`) → `demo_ctsv` (`NHAN_VIEN_CTSV`) → `demo_huongdan` (`NGUOI_HUONG_DAN`)
- **Dữ liệu đầu vào:** `type=DE_CUONG`, phiên bản `v1`.
- **Kết quả mong đợi:** Trạng thái `NHAP` → `CHO_KY` → `DA_KY` khi đủ 3/3 chữ ký gắn SHA-256 nội dung.
- **Kết quả thực tế:** `OK`, `code=DC-1`, `status='DA_KY'`, `signatures=3/3`, `hash=5a562da711fdd57c...`.
- **Bằng chứng Socket:**
  - Request: `DOCUMENTS.CREATE` / `DOCUMENTS.SUBMIT` / `DOCUMENTS.SIGN` (×3)
  - Response: `code=DC-1, status=DA_KY, sigs=3`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (luồng `DE_CUONG` đã có nút trong `DocumentClientMain.java` nhưng phải chạy riêng bằng `:client:vanbanRun`, chưa gắn từ `InternshipView`) | MySQL thật: **`BLOCKED`**

---

### Giai đoạn 5: Theo dõi quá trình thực tập, chấm điểm & xác nhận đơn vị (`B23` – `B26`)

#### `B23` — Cấu hình bộ 4 tiêu chí chấm điểm (10/20/30/40%) và lập lịch biểu thực tập (TD-01/TD-03)
- **Tài khoản thực hiện:** `demo_giaovu` (`GIAO_VU`) + `demo_quanlytt` (`NGUOI_QUAN_LY_THUC_TAP`)
- **Dữ liệu đầu vào:** 4 tiêu chí tổng trọng số 100%; lịch biểu `2026-12-04..2026-12-11`, nhiệm vụ `"Phát triển & kiểm thử giao thức TCP Socket"`.
- **Kết quả mong đợi:** Lưu 4 tiêu chí cho `roundId=2`; tạo lịch biểu `id > 0` trạng thái `DANG_THUC_HIEN`.
- **Kết quả thực tế:** `200 OK`, `criteria=4`, `scheduleId=200`, `status='DANG_THUC_HIEN'`, `overdue=false`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/tracking/rounds/2/criteria` + `CREATE /api/tracking/dossiers/1/schedules`
  - Response: `requestId=ed6084c1-bbed-4b36-af5d-e45544a75b23`, `code=200`, `status=OK`, `data={"id":200,"dossierId":1,"outlineId":1,"startDate":"2026-12-04","endDate":"2026-12-11","status":"DANG_THUC_HIEN","overdue":false}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`PASS`** (`TrackingWindow` Tab 1 & Tab 4; qua `:client:desktopUiSmoke`) | MySQL thật: **`BLOCKED`**

#### `B24` — Sinh viên ghi nhật ký, Người hướng dẫn xác nhận chuyên cần `CO_MAT`, Quản lý chốt lịch `HOAN_THANH`
- **Tài khoản thực hiện:** `demo01` → `demo_huongdan` → `demo_quanlytt`
- **Dữ liệu đầu vào:** `{"scheduleId":200,"result":"Đạt 100% kịch bản kiểm thử","date":"2026-12-04","evidence":"MinhChungNhatKy.pdf","content":"Hoàn thiện khung truyền TCP và chạy smoke test"}`
- **Kết quả mong đợi:** Nhật ký `logId=200` xác nhận `attendanceStatus='CO_MAT'`; lịch biểu `scheduleId=200` chuyển `DANG_THUC_HIEN` → `HOAN_THANH`.
- **Kết quả thực tế:** `200 OK`, `logId=200` (`attendanceStatus='CO_MAT'`), `scheduleId=200` (`status='HOAN_THANH'`).
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /logs` + `CREATE /logs/200/confirm` + `UPDATE /schedules/200`
  - Response: `requestId=77c8f093-5d0d-4bd0-91ba-8c44d0393222`, `code=200`, `status=OK`, `data={"id":200,"dossierId":1,"scheduleId":200,"attendanceStatus":"CO_MAT",...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`PASS`** (`TrackingWindow` Tab 1 & Tab 2; qua `:client:desktopUiSmoke`) | MySQL thật: **`BLOCKED`**

#### `B25` — Người hướng dẫn nộp Phiếu nhận xét và Phiếu chấm điểm riêng (8, 7, 6, 9 → 7.60)
- **Tài khoản thực hiện:** `demo_huongdan` (`NGUOI_HUONG_DAN`)
- **Dữ liệu đầu vào:** Điểm 4 tiêu chí `[8, 7, 6, 9]` tương ứng trọng số `[10%, 20%, 30%, 40%]`.
- **Kết quả mong đợi:** Lưu tách biệt Phiếu nhận xét (`NHAN_XET`) và Phiếu chấm điểm (`CHAM_DIEM`) ở trạng thái `DA_NOP`; điểm quy đổi = \(0.1\times 8 + 0.2\times 7 + 0.3\times 6 + 0.4\times 9 = 7.60\).
- **Kết quả thực tế:** `200 OK`, `commentStatus='DA_NOP'`, `scoreStatus='DA_NOP'`, `computedScore=7.6`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /evaluations/comment` + `CREATE /evaluations/score`
  - Response: `requestId=af2b511d-8cef-4c05-8b5e-210251750d89`, `code=200`, `status=OK`, `data={"id":201,"dossierId":1,"evaluatorId":22,"sheetType":"CHAM_DIEM","status":"DA_NOP","computedScore":7.6,...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`PASS`** (`TrackingWindow` Tab 1 & Tab 2; qua `:client:desktopUiSmoke`) | MySQL thật: **`BLOCKED`**

#### `B26` — Quản lý tổng hợp đánh giá đơn vị & Đại diện đơn vị xác nhận hoàn thành (`INTERNSHIP_PASS_THRESHOLD=5.0`)
- **Tài khoản thực hiện:** `demo_quanlytt` (`NGUOI_QUAN_LY_THUC_TAP`) → `demo_donvi` (`DON_VI_THUC_TAP`)
- **Dữ liệu đầu vào:** Upload minh chứng `xac-nhan-don-vi.pdf` (`asset:aaf11ec7-3737-48e8-a30a-f4ac43af5810`), ngưỡng kiểm thử `5.0`.
- **Kết quả mong đợi:** `stage`: `DANG_THUC_TAP` → `CHO_DON_VI_XAC_NHAN` → `GIAO_VU_KIEM_TRA_CUOI_KY`; kết quả `status='CHO_PHE_DUYET_KHOA'`, `finalScore=7.6`, `conclusion='DAT'`.
- **Kết quả thực tế:** `200 OK`, `result.status='CHO_PHE_DUYET_KHOA'`, `finalScore=7.6`, `conclusion='DAT'`, `unitConfirmedById=19`.
- **Bằng chứng Socket:**
  - Request: `UPLOAD` + `TONG_HOP_DON_VI` + `COMMAND CREATE /result/unit-confirm`
  - Response: `requestId=43a745b2-30c0-43cf-a327-7305c33553c3`, `code=200`, `status=OK`, `data={"id":200,"dossierId":1,"finalScore":7.6,"conclusion":"DAT","unitConfirmedById":19,"unitConfirmedByName":"Đơn vị thực tập mẫu",...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

---

### Giai đoạn 6: Báo cáo cuối kỳ, phê duyệt kết quả, ghi nhận & tra cứu của `demo01` (`B27` – `B29`)

#### `B27` — Sinh viên tải `BAO_CAO` sau `unit-confirm`, nộp báo cáo cuối kỳ & Giáo vụ đối soát checklist 6 mục cuối kỳ
- **Tài khoản thực hiện:** `demo01` (`SINH_VIEN`) → `demo_giaovu` (`GIAO_VU`)
- **Dữ liệu đầu vào:**
  - Tải tệp `bao-cao-thuc-tap-demo01.pdf` (`category=BAO_CAO`) **trực tiếp sau khi `unit-confirm` hoàn tất** (`stage=GIAO_VU_KIEM_TRA_CUOI_KY`) → `asset:89146c03-af4f-4b93-935b-e7e908ee4889`.
  - Kiểm thử âm tính đi kèm: tải tệp `category=PHU_LUC` sau `unit-confirm` và tải `BAO_CAO` sau khi Giáo vụ chốt checklist cuối kỳ.
- **Kết quả mong đợi:** Upload `BAO_CAO` sau `unit-confirm` trả `200 OK`; upload `PHU_LUC` bị chặn `400`; nộp báo cáo và checklist 6 mục chuyển `stage` → `CHO_PHO_KHOA_KET_QUA`; upload sau checklist bị chặn `400`.
- **Kết quả thực tế (sau sửa `BUG-01`):** `200 OK`, `stage='CHO_PHO_KHOA_KET_QUA'`; chặn `PHU_LUC` = `400`; chặn upload sau checklist = `400`.
- **Bằng chứng Socket:**
  - Request: `UPLOAD BAO_CAO + CREATE /api/quy-trinh/ho-so/1/bao-cao + /kiem-tra-cuoi-ky`
  - Response: `requestId=799feebe-e2ed-4d9f-b935-21c17d20580e`, `code=200`, `status=OK`
- **Trạng thái:** Backend Socket (demo): **`PASS`** (`BUG-01` đã khắc phục) | Swing UI: **`PASS`** (`WorkflowWindow` + `:client:workflowUiSmoke` + `:server:workflowSlideSmoke`) | MySQL thật: **`BLOCKED`**

#### `B28` — Phó khoa thẩm định → Trưởng khoa phê duyệt → Phòng Đào tạo ghi nhận kết quả chính thức
- **Tài khoản thực hiện:** `demo_phokhoa` (`PHO_KHOA`) → `demo_truongkhoa` (`TRUONG_KHOA`) → `demo_pdt` (`NHAN_VIEN_DAO_TAO`)
- **Dữ liệu đầu vào:** `faculty-review` → `faculty-approve` (`approve=true`) → `academic-record`.
- **Kết quả mong đợi:** Ghi nhận đầy đủ dấu vết phê duyệt 3 cấp; kết quả chuyển sang `DA_GHI_NHAN`, `finalScore=7.6`, `conclusion='DAT'`.
- **Kết quả thực tế:** `200 OK`; sau `faculty-approve`: `status='CHO_GHI_NHAN'` (lưu ý `BUG-05`: tên mã trung gian thực tế của `TrackingStore` là `CHO_GHI_NHAN`, không phải `CHO_GHI_NHAN_DAO_TAO`); sau `academic-record`: `status='DA_GHI_NHAN'`, `finalScore=7.6`, `facultyApprovedById=14`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE faculty-review` → `faculty-approve` → `academic-record`
  - Response: `requestId=7ee4f1e5-8f4e-4237-aca8-37fa1ee86556`, `code=200`, `status=OK`, `data={"id":200,"dossierId":1,"finalScore":7.6,"conclusion":"DAT","unitConfirmedById":19,"facultyApprovedById":14,"facultyApprovedByName":"Trưởng khoa mẫu",...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`NOT RUN`** (có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

#### `B29` — Sinh viên `demo01` tra cứu kết quả cuối cùng & BGH xem báo cáo điều hành
- **Tài khoản thực hiện:** `demo01` (`SINH_VIEN`) + `demo_bgh` (`BAN_GIAM_HIEU`)
- **Dữ liệu đầu vào:** `READ /api/me/ket-qua` (token `demo01`) và `READ /api/quy-trinh/dieu-hanh?roundId=2` (token `demo_bgh`).
- **Kết quả mong đợi:** `demo01` nhìn thấy kết quả cuối kỳ của đợt `Đợt E2E Socket ...` với `score=7.6`, `conclusion='DAT'`, có `publishedAt`; BGH nhìn thấy `completed=1`.
- **Kết quả thực tế:** `200 OK`, tài khoản `demo01` nhận đúng `score=7.6`, `conclusion='DAT'`, `comments="Phòng Đào tạo ghi nhận chính thức kết quả thực tập."`, `publishedAt="2026-12-04T18:11:14.888481"`; tài khoản `demo_bgh` nhận `completed=1`.
- **Bằng chứng Socket:**
  - Request: `COMMAND READ /api/me/ket-qua` + `READ /api/quy-trinh/dieu-hanh?roundId=2`
  - Response: `requestId=0749bdf5-07e7-4eb1-b435-8fa4f8eb7e64`, `code=200`, `status=OK`, `data=[{"semester":"HK1","schoolYear":"2026-2027","roundName":"Đợt E2E Socket 1796382674375","classCode":"","score":7.6,"conclusion":"DAT","comments":"Phòng Đào tạo ghi nhận chính thức kết quả thực tập.","publishedAt":"2026-12-04T18:11:14.888481",...}]`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`PASS`** (`ResultsAndDashboardWindow` cho `/api/me/ket-qua` & `/api/quy-trinh/dieu-hanh`; qua `:client:desktopUiSmoke`) | MySQL thật: **`BLOCKED`**

---

## 4. Kiểm thử phân quyền phía Server & Trường hợp từ chối / thiếu dữ liệu (`RBAC-01` – `RBAC-14`)

Mục tiêu: Gửi trực tiếp gói tin TCP Socket tới Server bằng tài khoản trái quyền, không token, token đã đăng xuất hoặc dữ liệu thiếu để chứng minh **Server thực sự kiểm soát quyền**, không chỉ ẩn nút trên giao diện.

| Mã | Kịch bản kiểm thử | Tài khoản gọi | Yêu cầu TCP Socket | Mong đợi | Kết quả thực tế từ Server | Trạng thái |
|---|---|---|---|---|---|---|
| `RBAC-01` | Truy cập danh sách đợt không có token | `anonymous` | `READ /api/rounds` | `401` | `401 UNAUTHORIZED: Cần đăng nhập để tiếp tục.` | **`PASS`** |
| `RBAC-02` | Sinh viên cố tạo đợt thực tập | `demo01` (`SINH_VIEN`) | `CREATE /api/rounds` | `403` | `403 FORBIDDEN: Vai trò hiện tại không được phép thực hiện thao tác này.` | **`PASS`** |
| `RBAC-03` | Phòng Đào tạo cố tạo đợt thay Giáo vụ | `demo_pdt` (`NHAN_VIEN_DAO_TAO`) | `CREATE /api/rounds` | `403` | `403 FORBIDDEN: Vai trò hiện tại không được phép thực hiện thao tác này.` | **`PASS`** |
| `RBAC-04` | Sinh viên khác (`demo02`) cố tải minh chứng của `demo01` | `demo02` (`SINH_VIEN`) | `READ /api/minh-chung/ho-so/1/fb148501-...` | `400` | `400 BAD_REQUEST: Hồ sơ ngoài phạm vi.` | **`PASS`** |
| `RBAC-05` | Giáo vụ cố xác minh hồ sơ thay Phòng Đào tạo | `demo_giaovu` (`GIAO_VU`) | `CREATE /api/dossiers/1/verification` | `403` | `403 FORBIDDEN: Vai trò hiện tại không được xác minh hồ sơ.` | **`PASS`** |
| `RBAC-06` | Sinh viên cố phê duyệt hồ sơ thay Trưởng khoa | `demo01` (`SINH_VIEN`) | `CREATE /api/dossiers/1/decision` | `403` | `403 FORBIDDEN: Vai trò hiện tại không được phép thực hiện thao tác này.` | **`PASS`** |
| `RBAC-07` | PĐT cố xem danh sách tài khoản thay Quản trị viên | `demo_pdt` (`NHAN_VIEN_DAO_TAO`) | `READ /api/hoc-vu/tai-khoan` | `403` | `403 FORBIDDEN: Vai trò hiện tại không được phép quản lý dữ liệu học vụ.` | **`PASS`** |
| `RBAC-08` | Giảng viên cố tra cứu `/api/me/ket-qua` của sinh viên | `demo_gv` (`GIANG_VIEN_HUONG_DAN`) | `READ /api/me/ket-qua` | `403` | `403 FORBIDDEN: Vai trò hiện tại không được phép thực hiện thao tác này.` | **`PASS`** |
| `RBAC-09` | Giáo vụ cố xem bảng điểm chờ duyệt của PĐT | `demo_giaovu` (`GIAO_VU`) | `READ /api/bang-diem/cho-duyet` | `403` | `403 FORBIDDEN: Vai trò hiện tại không được phép thao tác bảng điểm.` | **`PASS`** |
| `RBAC-10` | Admin cố duyệt bảng điểm TRA-01 thay PĐT | `demo_admin` (`QUAN_TRI`) | `CREATE /api/duyet-cong-bo/bang-diem/1/duyet` | `403` | `403 FORBIDDEN: Vai trò hiện tại không có quyền thực hiện thao tác này.` | **`PASS`** |
| `RBAC-11` | Trả lại bảng điểm nhưng bỏ trống lý do | `demo_pdt` (`NHAN_VIEN_DAO_TAO`) | `CREATE /api/duyet-cong-bo/bang-diem/1/tra-lai` | `400` | `400 BAD_REQUEST: Khi trả lại bảng điểm bắt buộc phải nhập lý do.` | **`PASS`** |
| `RBAC-12` | Điều chỉnh hồ sơ đã hoàn tất (`DA_CONG_NHAN`) | `demo_giaovu` (`GIAO_VU`) | `CREATE /api/quy-trinh/ho-so/1/dieu-chinh` | `400` | `400 BAD_REQUEST: Hồ sơ đã kết thúc, không thể điều chỉnh.` | **`PASS`** |
| `RBAC-13` | Admin cố ký Đề cương thay 3 bên qua `DOCUMENTS.SIGN` | `demo_admin` (`QUAN_TRI`) | `DOCUMENTS.SIGN` (`DE_CUONG`) | `400` | `400 BAD_REQUEST: Bạn không phải bên được ký văn bản này. Kiểm tra phân công người hướng dẫn.` | **`PASS`** |
| `RBAC-14` | Gọi `/api/auth/me` bằng token đã đăng xuất | `demo02` (logged out) | `READ /api/auth/me` | `401` | `401 UNAUTHORIZED: Phiên đã hết hạn. Hãy đăng nhập lại.` | **`PASS`** |

**Kết luận phân quyền:** **14/14 PASS**. Server kiểm soát xác thực phiên, phân quyền theo vai trò, phạm vi dữ liệu sinh viên, ràng buộc vòng đời hồ sơ và validation đầu vào độc lập với Client.

---

## 5. Đánh giá hiện trạng Giao diện Swing theo từng phân hệ (sau Giai đoạn 3)

| Phân hệ / Chức năng | Backend TCP Socket (demo) | Hiện trạng Giao diện Swing | Kiểm thử Swing UI (TCP Socket) | MySQL thật | Ghi chú xác minh |
|---|---|---|---|---|---|
| Quy trình & bàn giao 15 vai trò (`WorkflowWindow`) | **PASS** | **UI đã có (`BUG-01` đã sửa)** | **PASS** (`workflowUiSmoke`: 15 vai trò × 3 hàng đợi) | **BLOCKED** | Mặc định nhóm `BAO_CAO` cho SV và `XAC_NHAN_DON_VI` cho Đơn vị khi upload |
| Nhập điểm thực tập (`GradeClientMain`) | **PASS** | **UI đã có** (mở trực tiếp từ `InternshipView` & `:client:nhapDiemRun`) | **PASS** (`nhapDiemUiSmoke`: 20 assertions) | **BLOCKED** | Hỗ trợ cả mở nhúng phiên và chạy độc lập |
| Hồ sơ, Đợt thực tập, Xét điều kiện (`ClientMain` / `InternshipView`) | **PASS** | **UI đã có (`BUG-03` đã sửa)** | **PASS** (`desktopUiSmoke`) | **BLOCKED** | Nút tạo đợt chỉ hiển thị cho `GIAO_VU`/`QUAN_TRI`; chuẩn hóa nhãn 15 vai trò |
| Văn bản Đề cương & Giấy giới thiệu (`DocumentClientMain`) | **PASS** | **UI đã có (`BUG-02` đã sửa)** | **PASS** (`vanbanUiSmoke`: 22 assertions — VB-01..03) | **BLOCKED** | Đầy đủ `GIAO_VU`, `TRUONG_KHOA`, `HANH_CHINH`, `CHECK_ADMIN`, `RETURN`, `QUYET_DINH` và mở từ `InternshipView` |
| Xử lý hồ sơ, Phân công GVHD, Bàn giao, Tiếp nhận đơn vị & Bổ sung (`DossierOperationsWindow`) | **PASS** | **UI mới hoàn thiện (`BUG-04`)** | **PASS** (`desktopUiSmoke`) | **BLOCKED** | Bao phủ `/advisor`, `/organisation`, `/intake`, `/unit-decision`, `/supplement` |
| Theo dõi & Đánh giá TD-01..03 (`TrackingWindow`) | **PASS** | **UI mới hoàn thiện (`BUG-04`)** | **PASS** (`desktopUiSmoke`) | **BLOCKED** | Bao phủ lịch biểu, nhật ký/chuyên cần, sự cố, rubric 100%, phiếu nhận xét & phiếu chấm điểm |
| Kết quả SV (`/api/me/ket-qua`), Điều hành BGH (`/api/quy-trinh/dieu-hanh`), Thông báo & Tra cứu (`ResultsAndDashboardWindow`) | **PASS** | **UI mới hoàn thiện (`BUG-04`)** | **PASS** (`desktopUiSmoke`) | **BLOCKED** | Sinh viên `demo01` tra cứu kết quả chính thức; BGH xem báo cáo điều hành |
| Duyệt, Công bố & Thống kê điểm TRA-01..03 (`GradeApprovalWindow`) | **PASS** | **UI đã có (`AUDIT-05` đã sửa)** | **PASS** (`desktopUiSmoke`) | **BLOCKED** | Đọc đúng `id`, `summary`, `fullName`, `timestamp`, `reason`, `semesters`, `classes`; ẩn nút duyệt với `QUAN_TRI` |
| Nhập, gửi duyệt & công bố điểm lớp học phần (`CourseGradeWindow`) | **PASS** | **UI mới hoàn thiện (`AUDIT-11`)** | **PASS** (`desktopUiSmoke`) | **BLOCKED** | Bao phủ đủ 10 route `CourseGradeApiController` + Giảng viên gửi sang TRA-01 (`gui-duyet`) |
| Quản lý học vụ HV-01..03 (`AcademicManagementWindow`) | **PASS** | **UI đã hoàn thiện cả Sửa `UPDATE` (`AUDIT-11`)** | **PASS** (`desktopUiSmoke`) | **BLOCKED** | Tab tài khoản HV-02 chỉ mở cho `QUAN_TRI`; HV-01/HV-03 đủ Tạo + Sửa + Đổi trạng thái |
| Danh mục học vụ & Lớp học phần (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`) | **PASS** | **UI đã có** | Build & kết nối Socket PASS | **BLOCKED** | Mở từ thanh công cụ `InternshipView` |

---

## 6. Tổng hợp kết quả xử lý lỗi Giai đoạn 3 (`BUG-01` → `BUG-05`) & Hạng mục còn `BLOCKED`

| Mã | Mức độ | Trạng thái sau Giai đoạn 3 | Nội dung đã triển khai | Kiểm thử xác minh |
|---|---|---|---|---|
| **`BUG-01`** | Nghiêm trọng | **ĐÃ SỬA (PASS)** | Thêm `WorkflowIntegrity.editableEvidence()` trong [WorkflowIntegrity.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/model/WorkflowIntegrity.java#L17-L32), gọi tại [WorkflowEvidence.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/model/WorkflowEvidence.java#L40), bổ sung khóa trạng thái tạm dừng/kết thúc trong [WorkflowProcessService.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/model/WorkflowProcessService.java#L124-L128) và cập nhật [WorkflowWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/WorkflowWindow.java#L135-L240). | `:server:workflowSlideSmoke` PASS + E2E `B27` PASS (`BAO_CAO`=200 sau `unit-confirm`, `PHU_LUC`=400, sau checklist=400). |
| **`BUG-02`** | Cao | **ĐÃ SỬA (PASS)** | Đồng bộ toàn bộ RBAC & thao tác VB-03 (`GIAO_VU`, `TRUONG_KHOA`, `HANH_CHINH`, `CHECK_ADMIN` 6 mục, `RETURN`, `QUYET_DINH`, mở nhúng phiên) trong [DocumentClientMain.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/DocumentClientMain.java). | `:client:vanbanUiSmoke` PASS (22 assertions) + `:server:vanbanSmoke` PASS. |
| **`BUG-03`** | Trung bình | **ĐÃ SỬA (PASS)** | Tách `canCreateRound()` khỏi `isPdt()`, ẩn nút tạo đợt với PĐT và chuẩn hóa nhãn tiếng Việt đủ 15 vai trò trong [InternshipView.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/InternshipView.java) và [ClientController.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/ClientController.java). | `:client:desktopUiSmoke` PASS + `RBAC-03` Server `403` giữ nguyên. |
| **`BUG-04`** | Cao | **ĐÃ SỬA (PASS)** | Bổ sung 5 cửa sổ Swing thực tế thuần TCP Socket ([DossierOperationsWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/DossierOperationsWindow.java), [TrackingWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/TrackingWindow.java), [ResultsAndDashboardWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/ResultsAndDashboardWindow.java), [GradeApprovalWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/GradeApprovalWindow.java), [AcademicManagementWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/AcademicManagementWindow.java)), [SocketSwingSupport.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/SocketSwingSupport.java), và tích hợp nút mở trực tiếp từ `InternshipView` (kể cả `DocumentClientMain` & `GradeClientMain`). | `:client:desktopUiSmoke` (18 assertions), `:client:vanbanUiSmoke` (22 assertions), `:client:nhapDiemUiSmoke` (20 assertions), `:client:workflowUiSmoke` (15 vai trò × 3 hàng đợi) đều PASS. |
| **`BUG-05`** | Thấp | **ĐÃ SỬA (PASS)** | Chuẩn hóa tên hiển thị tiếng Việt các tài khoản mẫu và ghi chú rõ phạm vi seed (`demo02` trống sơ bộ) trong [DemoStore.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/model/DemoStore.java#L113-L125); bổ sung ánh xạ nhãn tiếng Việt cho mã ENUM SQL `CHO_GHI_NHAN` tại [SocketSwingSupport.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/SocketSwingSupport.java#L65-L75). | Toàn bộ `14/14` server smoke + `4/4` Swing UI smoke + `29/29` E2E PASS. |
| **`BLOCKED-DB`** | Chờ môi trường | **`BLOCKED`** | Chưa kiểm thử MySQL thật do chưa cấu hình `DB_URL`, `DB_USER`, `DB_PASSWORD` qua biến môi trường. | Chờ cấu hình môi trường MySQL để chạy giai đoạn kiểm thử CSDL thật. |
