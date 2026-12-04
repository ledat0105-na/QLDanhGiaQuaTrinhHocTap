# BÁO CÁO KIỂM THỬ E2E TOÀN BỘ HỆ THỐNG (GIAI ĐOẠN 2)

## 1. Thông tin chung & Cấu hình kiểm thử

| Hạng mục | Giá trị ghi nhận thực tế |
|---|---|
| Nhánh Git kiểm thử | `feature/socket-server` (commit `76c8088`, không thay đổi mã nguồn, không merge vào `dev-socket` hay `main`) |
| Ngày thực hiện | `2026-12-04` |
| Kiến trúc kiểm thử | Unified TCP Socket Server (`UnifiedSocketServer` + `SocketDispatcher`, **137 routes** đã đăng ký) |
| Chế độ dữ liệu | `demo` (`DemoStore` / `DemoTrackingDao` / `DocumentService` trong bộ nhớ Server) |
| Ngưỡng đạt kiểm thử | `INTERNSHIP_PASS_THRESHOLD=5.0` (**cấu hình kiểm thử demo**, không chỉnh sửa mã nguồn mặc định) |
| Cổng TCP phiên chạy E2E | `127.0.0.1:62353` (khởi chạy trực tiếp `UnifiedSocketServer` trong chế độ `demo`) |
| Kiểm thử MySQL thật | **`BLOCKED`** — Chưa có cấu hình `DB_URL`, `DB_USER`, `DB_PASSWORD` qua biến môi trường trên máy tại giai đoạn này (dịch vụ `MySQL80` đang chạy tại `127.0.0.1:3306` và trả về `Access denied for user 'thuctap_app'@'localhost' (using password: NO)` khi chạy chế độ `mysql` không có `DB_PASSWORD`). Không thực hiện thao tác thay đổi dữ liệu hay cấu trúc CSDL thật. |
| Smoke test tự động (chế độ `demo`) | **16/16 PASS** (`:server:allSmokeTests`, `:client:nhapDiemUiSmoke`, `:client:workflowUiSmoke` với JDK 17) |
| Trạng thái sửa mã nguồn | **KHÔNG SỬA CODE** — Toàn bộ tệp mã nguồn và CSDL giữ nguyên nguyên trạng; kịch bản chạy E2E được đặt ngoài thư mục repository. |

> **Ghi chú minh bạch về danh mục 6 giai đoạn — 29 bước:**
> Tại kho lưu trữ hiện tại không tồn tại tệp văn bản đánh số sẵn 29 bước rời rạc. Danh mục **6 giai đoạn, 29 bước (`B01`–`B29`)** dưới đây được ánh xạ trực tiếp, tuần tự và đầy đủ theo vòng đời nghiệp vụ thực tế của tài khoản sinh viên `demo01` trên toàn bộ hệ thống backend (từ Xét sơ bộ 2 cấp PĐT/CTSV → Lập & duyệt kế hoạch đợt → Nộp, xác minh 2 cấp, duyệt hồ sơ → Văn bản Giấy giới thiệu VB-03, tiếp nhận tại đơn vị, ký Đề cương 3 bên VB-01/VB-02 → Theo dõi nhật ký, chuyên cần, chấm điểm 4 tiêu chí TD-01..03 → Nộp báo cáo cuối kỳ, phê duyệt kết quả & sinh viên `demo01` tra cứu kết quả cuối cùng), không dùng lối tắt `F1–F8` và không tự ý cập nhật DB để ép trạng thái.

---

## 2. Tổng hợp kết quả theo 3 trục độc lập (Backend Socket / Swing UI / MySQL thật)

> **Nguyên tắc đánh giá:** Không đánh dấu hoàn thành E2E chỉ vì Backend Socket PASS. Mọi bước đều tách riêng kết quả **Backend TCP Socket (demo)**, **Swing UI**, và **MySQL thật**.

| Trục kiểm thử | Tổng số | PASS | PASS (có lỗi/lưu ý) | FAIL | BLOCKED | NOT RUN / Thiếu UI |
|---|---:|---:|---:|---:|---:|---:|
| **E2E 29 bước — Backend TCP Socket (chế độ `demo`)** | 29 | 28 | 1 (`B27` vướng `BUG-01` khi upload sau `unit-confirm`) | 0 | 0 | 0 |
| **E2E 29 bước — Giao diện Swing UI** | 29 | 0 (chưa chạy E2E đầy đủ thao tác người dùng qua UI) | 0 | 3 (`B19`, `B20` chặn bởi `BUG-02`; `B27` chặn bởi `BUG-01`) | 0 | 26 (17 bước có UI nhưng chỉ mới qua smoke UI / chưa E2E tương tác; 9 bước **thiếu UI Swing hoàn toàn**) |
| **E2E 29 bước — MySQL thật** | 29 | 0 | 0 | 0 | **29** | 0 |
| **Phân quyền & Negative test phía Server (`RBAC-01`–`RBAC-14`)** | 14 | **14** | 0 | 0 | 0 | 0 |

### Điểm nhấn quan trọng cần lưu ý ngay
1. **Backend TCP Socket (chế độ `demo`)** chạy thông suốt cả 6 giai đoạn từ `B01` đến `B29` cho tài khoản `demo01`, với điểm tổng kết cuối kỳ **7.60 (`DAT`)** hiển thị chính xác trên `/api/me/ket-qua` của `demo01` và báo cáo điều hành của `demo_bgh` (`completed=1`).
2. **Phát hiện 1 lỗi nghiêm trọng ở Backend (`BUG-01` tại `B27`):** `WorkflowIntegrity.editable()` khóa mọi thao tác upload minh chứng ngay sau khi có `managerSummary` / `confirmation`, khiến sinh viên **không thể upload tệp `BAO_CAO` trong giai đoạn `GIAO_VU_KIEM_TRA_CUOI_KY`** nếu chưa tải lên trước bước `unit-confirm` (trả về `400`).
3. **Phát hiện 2 lỗi lệch phân quyền giữa Swing UI và Backend (`BUG-02` tại `DocumentClientMain.java`, `BUG-03` tại `InternshipView.java`)** cùng **nhiều phân hệ chưa có giao diện Swing** (`BUG-04`).
4. **Phân quyền phía Server được thực thi thực sự ở Server** (`14/14` kịch bản tấn công/trái quyền/dữ liệu thiếu đều bị Server từ chối bằng mã `401`/`403`/`400`), không chỉ ẩn nút trên UI.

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
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`THIẾU UI`** cho bước phân công GVHD (`/advisor` chưa có màn hình Swing; vòng 1 có trong `WorkflowWindow`) | MySQL thật: **`BLOCKED`**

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
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`FAIL` (`BUG-02`)** | MySQL thật: **`BLOCKED`**
- **Nguyên nhân lỗi UI (`BUG-02`):** `DocumentClientMain.java:147-162` giới hạn hàm `office()` chỉ cho `NHAN_VIEN_CTSV`, `PHO_PHONG_CTSV`, `QUAN_TRI` và không có `TRUONG_KHOA` trong `signingRole`, khiến `demo_giaovu` và `demo_truongkhoa` bị vô hiệu hóa nút tạo/gửi/ký Giấy giới thiệu trên giao diện Swing.

#### `B20` — Hành chính kiểm tra/đóng dấu/phát hành Giấy giới thiệu; Giáo vụ bàn giao hồ sơ sang đơn vị
- **Tài khoản thực hiện:** `demo_hanhchinh` (`HANH_CHINH`) + `demo_giaovu` (`GIAO_VU`)
- **Dữ liệu đầu vào:** `CHECK_ADMIN` (đủ 6 mục) → `STAMP` → `ISSUE`; `POST /api/dossiers/1/intake`.
- **Kết quả mong đợi:** Văn bản chuyển `DA_KY` → `DA_DONG_DAU` → `DA_PHAT_HANH`; `dossier.status`: `CHO_TIEP_NHAN` → `DA_TIEP_NHAN`.
- **Kết quả thực tế:** `200 OK`, `paper='DA_PHAT_HANH'` (`issuedAt=2026-12-04T18:11:14.626730100`), `dossier.status='DA_TIEP_NHAN'`.
- **Bằng chứng Socket:**
  - Request: `DOCUMENTS.CHECK_ADMIN` / `STAMP` / `ISSUE` + `COMMAND CREATE /api/dossiers/1/intake`
  - Response: `requestId=753b1916-6f6f-4ec6-8cfa-822612b922c8`, `code=200`, `status=OK`, `data={"message":"Đã xác nhận tiếp nhận hồ sơ."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`FAIL` (`BUG-02` & `BUG-04`)** | MySQL thật: **`BLOCKED`**
- **Nguyên nhân lỗi UI:** `DocumentClientMain.java` thiếu hẳn nút `CHECK_ADMIN` (bắt buộc trước `STAMP`), tắt nút `STAMP`/`ISSUE` với vai trò `HANH_CHINH`, đồng thời chưa có màn hình Swing cho `/api/dossiers/{id}/intake`.

#### `B21` — Đơn vị thực tập tiếp nhận sinh viên và phân công Quản lý + Người hướng dẫn
- **Tài khoản thực hiện:** `demo_donvi` (`DON_VI_THUC_TAP`)
- **Dữ liệu đầu vào:** `{"accepted":true,"reason":"Đơn vị đồng ý tiếp nhận sinh viên demo01.","managerAccountId":21,"instructorAccountId":22,"startDate":"2026-12-04","endDate":"2027-02-04","location":"Phòng Kỹ thuật Phần mềm - Tầng 5",...}`
- **Kết quả mong đợi:** `dossier.status`: `DA_TIEP_NHAN` → `DANG_THUC_TAP`, gắn `hostManager=21`, `hostInstructor=22`.
- **Kết quả thực tế:** `200 OK`, `dossier.status='DANG_THUC_TAP'`, `stage='DANG_THUC_TAP'`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/dossiers/1/unit-decision`
  - Response: `requestId=acb10ed0-0342-48b5-9749-dd548cd759e7`, `code=200`, `status=OK`, `data={"message":"Đơn vị đã xác nhận tiếp nhận và phân công người phụ trách."}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`THIẾU UI` (`BUG-04`)** (chưa có màn hình Swing cho `/unit-decision`) | MySQL thật: **`BLOCKED`**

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
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`THIẾU UI` (`BUG-04`)** (chưa có màn hình Swing TD-01/TD-03) | MySQL thật: **`BLOCKED`**

#### `B24` — Sinh viên ghi nhật ký, Người hướng dẫn xác nhận chuyên cần `CO_MAT`, Quản lý chốt lịch `HOAN_THANH`
- **Tài khoản thực hiện:** `demo01` → `demo_huongdan` → `demo_quanlytt`
- **Dữ liệu đầu vào:** `{"scheduleId":200,"result":"Đạt 100% kịch bản kiểm thử","date":"2026-12-04","evidence":"MinhChungNhatKy.pdf","content":"Hoàn thiện khung truyền TCP và chạy smoke test"}`
- **Kết quả mong đợi:** Nhật ký `logId=200` xác nhận `attendanceStatus='CO_MAT'`; lịch biểu `scheduleId=200` chuyển `DANG_THUC_HIEN` → `HOAN_THANH`.
- **Kết quả thực tế:** `200 OK`, `logId=200` (`attendanceStatus='CO_MAT'`), `scheduleId=200` (`status='HOAN_THANH'`).
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /logs` + `CREATE /logs/200/confirm` + `UPDATE /schedules/200`
  - Response: `requestId=77c8f093-5d0d-4bd0-91ba-8c44d0393222`, `code=200`, `status=OK`, `data={"id":200,"dossierId":1,"scheduleId":200,"attendanceStatus":"CO_MAT",...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`THIẾU UI` (`BUG-04`)** | MySQL thật: **`BLOCKED`**

#### `B25` — Người hướng dẫn nộp Phiếu nhận xét và Phiếu chấm điểm riêng (8, 7, 6, 9 → 7.60)
- **Tài khoản thực hiện:** `demo_huongdan` (`NGUOI_HUONG_DAN`)
- **Dữ liệu đầu vào:** Điểm 4 tiêu chí `[8, 7, 6, 9]` tương ứng trọng số `[10%, 20%, 30%, 40%]`.
- **Kết quả mong đợi:** Lưu tách biệt Phiếu nhận xét (`NHAN_XET`) và Phiếu chấm điểm (`CHAM_DIEM`) ở trạng thái `DA_NOP`; điểm quy đổi = \(0.1\times 8 + 0.2\times 7 + 0.3\times 6 + 0.4\times 9 = 7.60\).
- **Kết quả thực tế:** `200 OK`, `commentStatus='DA_NOP'`, `scoreStatus='DA_NOP'`, `computedScore=7.6`.
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /evaluations/comment` + `CREATE /evaluations/score`
  - Response: `requestId=af2b511d-8cef-4c05-8b5e-210251750d89`, `code=200`, `status=OK`, `data={"id":201,"dossierId":1,"evaluatorId":22,"sheetType":"CHAM_DIEM","status":"DA_NOP","computedScore":7.6,...}`
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`THIẾU UI` (`BUG-04`)** | MySQL thật: **`BLOCKED`**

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

#### `B27` — Sinh viên nộp báo cáo cuối kỳ & Giáo vụ đối soát checklist 6 mục cuối kỳ
- **Tài khoản thực hiện:** `demo01` (`SINH_VIEN`) → `demo_giaovu` (`GIAO_VU`)
- **Dữ liệu đầu vào:**
  - Minh chứng báo cáo `asset:fb148501-6497-41e4-ac57-26d6c03710fa` (tải lên trước `unit-confirm`) + checklist 6 mục cuối kỳ.
  - Kiểm thử bổ sung tình huống thực tế: `demo01` tải tệp `BAO_CAO` **sau** khi `unit-confirm` hoàn tất (trong giai đoạn `GIAO_VU_KIEM_TRA_CUOI_KY`).
- **Kết quả mong đợi:** Sinh viên tải được tệp báo cáo và nộp báo cáo; Giáo vụ đối soát xong, `stage` chuyển `GIAO_VU_KIEM_TRA_CUOI_KY` → `CHO_PHO_KHOA_KET_QUA`.
- **Kết quả thực tế:**
  - Với tệp `BAO_CAO` đã tải lên trước `unit-confirm`: `200 OK`, nộp báo cáo và đối soát 6 mục thành công, `stage='CHO_PHO_KHOA_KET_QUA'`.
  - **LỖI PHÁT HIỆN (`BUG-01`):** Khi `demo01` tải tệp `BAO_CAO` sau `unit-confirm`, Server **chặn với mã `400`**: `"Hồ sơ đã xác nhận hoặc tạm dừng. Cần được trả lại hoặc cho phép tiếp tục trước khi sửa minh chứng."`
- **Bằng chứng Socket:**
  - Request: `COMMAND CREATE /api/quy-trinh/ho-so/1/bao-cao` + `CREATE /api/quy-trinh/ho-so/1/kiem-tra-cuoi-ky`
  - Response: `requestId=8b03e84b-545c-4c3b-aa9c-a620970bf4f7`, `code=200`, `status=OK` (khi dùng tệp tải trước); upload sau `unit-confirm` trả về `400 BAD_REQUEST`.
- **Trạng thái:** Backend Socket (demo): **`PASS (CÓ LỖI BUG-01)`** | Swing UI: **`FAIL` (`BUG-01`)** | MySQL thật: **`BLOCKED`**
- **Nguyên nhân & hướng xử lý (`BUG-01`):** `WorkflowIntegrity.editable()` (`server/.../model/WorkflowIntegrity.java:12-16`) chặn mọi thao tác tải minh chứng ngay khi `managerSummary` hoặc `confirmation` khác rỗng, trong khi quy trình & `WorkflowWindow.java:135-136` lại cho phép sinh viên nộp báo cáo trong giai đoạn `GIAO_VU_KIEM_TRA_CUOI_KY`. Cần cho phép sinh viên upload riêng nhóm minh chứng `BAO_CAO` trong các giai đoạn `DANG_THUC_TAP`, `GIAO_VU_KIEM_TRA_CUOI_KY`, `CHO_BO_SUNG_CUOI_KY` (khi chưa chốt `finalChecklistFor`).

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
- **Trạng thái:** Backend Socket (demo): **`PASS`** | Swing UI: **`THIẾU UI` (`BUG-04`)** (chưa có màn hình Swing cho `/api/me/ket-qua` và `/api/quy-trinh/dieu-hanh`) | MySQL thật: **`BLOCKED`**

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

## 5. Đánh giá hiện trạng Giao diện Swing theo từng phân hệ

| Phân hệ / Chức năng | Backend TCP Socket (demo) | Hiện trạng Giao diện Swing | Kiểm thử Swing UI | MySQL thật | Ghi chú chi tiết |
|---|---|---|---|---|---|
| Quy trình & bàn giao 15 vai trò (`WorkflowWindow`) | **PASS** (trừ `BUG-01`) | **UI đã có** | `workflowUiSmoke` PASS (15 vai trò × 3 hàng đợi); chưa E2E thao tác chuột/phím đủ 29 bước | **BLOCKED** | Vướng `BUG-01` khi SV nộp tệp báo cáo cuối kỳ sau `unit-confirm` |
| Nhập điểm thực tập (`GradeClientMain`) | **PASS** | **UI đã có** (chạy riêng `:client:nhapDiemRun`) | `nhapDiemUiSmoke` PASS (20 assertions) | **BLOCKED** | Chưa có nút mở từ cửa sổ chính `InternshipView` |
| Hồ sơ, Đợt thực tập, Xét điều kiện (`ClientMain` / `InternshipView`) | **PASS** | **UI đã có (có lệch quyền `BUG-03`)** | Chưa có E2E UI smoke riêng | **BLOCKED** | `isPdt()` bật nút tạo đợt cho PĐT nhưng Server trả `403` (`BUG-03`) |
| Danh mục học vụ & Lớp học phần (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`) | **PASS** | **UI đã có** | Chưa E2E UI | **BLOCKED** | Đã gắn nút mở từ `InternshipView` |
| Văn bản Đề cương & Giấy giới thiệu (`DocumentClientMain`) | **PASS** | **UI đã có nhưng LỖI LỆCH QUYỀN (`BUG-02`)** | **FAIL cho VB-03** (`B19`–`B20`) | **BLOCKED** | Không thao tác được Giấy giới thiệu cho `GIAO_VU`/`TRUONG_KHOA`/`HANH_CHINH`, thiếu nút `CHECK_ADMIN` & `RETURN`; phải chạy riêng `:client:vanbanRun` |
| Quản lý học vụ HV-01..03 (Đơn vị học vụ, Đơn vị thực tập, Tài khoản/vai trò, Hồ sơ SV) | **PASS** | **UI CHƯA CÓ** | Chưa kiểm thử được UI | **BLOCKED** | Thiếu toàn bộ màn hình Swing |
| Tiếp nhận tại đơn vị, Bàn giao đơn vị, Phân công GVHD, Bổ sung hồ sơ (`/unit-decision`, `/intake`, `/advisor`, `/organisation`, `/supplement`) | **PASS** | **UI CHƯA CÓ** | Chưa kiểm thử được UI | **BLOCKED** | Thiếu màn hình Swing cho `B13` (gán GVHD), `B20` (`/intake`), `B21` (`/unit-decision`) |
| Theo dõi & Đánh giá TD-01..03 (Lịch biểu, Nhật ký, Chuyên cần, Sự cố, Rubric 4 tiêu chí, Phiếu nhận xét & Phiếu chấm điểm) | **PASS** | **UI CHƯA CÓ** | Chưa kiểm thử được UI | **BLOCKED** | Thiếu toàn bộ màn hình Swing (`B23`–`B25`) |
| Nhập điểm học phần & Duyệt/Công bố/Thống kê điểm TRA-01..03 | **PASS** | **UI CHƯA CÓ** | Chưa kiểm thử được UI | **BLOCKED** | Thiếu toàn bộ màn hình Swing |
| Điều hành BGH (`/api/quy-trinh/dieu-hanh`), Tra cứu kết quả SV (`/api/me/ket-qua`), Thông báo/Công văn & Tra cứu công khai | **PASS** | **UI CHƯA CÓ** | Chưa kiểm thử được UI | **BLOCKED** | Sinh viên `demo01` chưa có màn hình Swing để xem kết quả `B29` |

---

## 6. Danh sách lỗi & tồn tại cần phê duyệt trước khi sửa code

> **Trạng thái:** Đã ghi nhận đầy đủ, **CHƯA SỬA MÃ NGUỒN**. Đề nghị duyệt phạm vi ưu tiên trước khi triển khai sửa lỗi ở giai đoạn tiếp theo.

| Mã lỗi | Mức độ | Vị trí mã nguồn | Mô tả lỗi & Tác động thực tế | Hướng xử lý đề xuất |
|---|---|---|---|---|
| **`BUG-01`** | **Nghiêm trọng (Critical)** | [WorkflowIntegrity.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/model/WorkflowIntegrity.java#L12-L16) & [WorkflowWindow.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/WorkflowWindow.java#L135-L136) | `WorkflowIntegrity.editable()` chặn mọi upload minh chứng ngay khi `managerSummary` hoặc `confirmation` đã ghi nhận (`400`), nhưng quy trình cuối kỳ cho phép sinh viên nộp báo cáo trong giai đoạn `GIAO_VU_KIEM_TRA_CUOI_KY` (sau `unit-confirm`). Sinh viên không thể tải tệp `BAO_CAO` nếu chưa tải trước bước xác nhận đơn vị (`B27`). | Cho phép `SINH_VIEN` tải minh chứng nhóm `BAO_CAO` khi `stage` thuộc `{DANG_THUC_TAP, GIAO_VU_KIEM_TRA_CUOI_KY, CHO_BO_SUNG_CUOI_KY}` và chưa chốt `finalChecklistFor`, vẫn giữ nguyên khóa sửa các minh chứng khác sau xác nhận. |
| **`BUG-02`** | **Cao (High)** | [DocumentClientMain.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/DocumentClientMain.java#L147-L169) | Giao diện văn bản Swing còn dùng kiểm tra vai trò cũ (`office()` chỉ nhận CTSV/Quản trị; `signingRole` thiếu `TRUONG_KHOA`; thiếu nút `CHECK_ADMIN` và `RETURN`; không tạo được `QUYET_DINH`), khiến luồng Giấy giới thiệu VB-03 (`B19`–`B20`) không thực hiện được qua Swing UI. | Đồng bộ quy tắc bật/tắt nút theo `DocumentService.java`: `GIAO_VU` tạo/gửi `GIAY_GIOI_THIEU` & `QUYET_DINH`, `TRUONG_KHOA` ký, `HANH_CHINH` thực hiện `CHECK_ADMIN` → `STAMP` → `ISSUE` → `RECEIVE` / `RETURN`. |
| **`BUG-03`** | **Trung bình (Medium)** | [InternshipView.java](file:///C:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/InternshipView.java#L347-L372) | `isPdt(role)` bật thao tác tạo đợt cho `NHAN_VIEN_DAO_TAO` và `PHO_PHONG_DAO_TAO` (và hiển thị nhãn `GIAO_VU` là `"Phòng đào tạo"`), trong khi Backend chặn PĐT bằng `403 FORBIDDEN` (đã xác minh ở `RBAC-03`). | Tách rõ quyền `isGiaoVu()` (tạo/gửi/mở đợt) với `isPdt()` (xét điều kiện/ghi nhận kết quả) và hiển thị đúng tên vai trò `"Giáo vụ Khoa"`. |
| **`BUG-04`** | **Cao (High)** | Các lớp dưới `client/src/main/java/vn/quanlythuctap/client/` | Nhiều phân hệ đã hoạt động ở Backend nhưng **chưa có giao diện Swing** (HV-01..03, tiếp nhận đơn vị `/unit-decision`, `/intake`, `/advisor`, theo dõi & chấm điểm TD-01..03, TRA-01..03, điều hành BGH, tra cứu kết quả sinh viên `/api/me/ket-qua`), và `InternshipView` chưa có nút mở `DocumentClientMain` / `GradeClientMain`. | Tích hợp menu điều hướng từ `InternshipView` sang `DocumentClientMain` / `GradeClientMain` và bổ sung các cửa sổ Swing cho từng phân hệ còn thiếu (ưu tiên trước luồng E2E 29 bước: phân công GVHD, tiếp nhận đơn vị, TD-01..03 và tra cứu `/api/me/ket-qua`). |
| **`BUG-05`** | **Thấp (Low / Quan sát)** | `DemoStore` & `DemoTrackingDao` | (1) `demo01` trong `DemoStore` được khởi tạo sẵn ở trạng thái `DA_BAN_GIAO_KHOA` (`B01`) trước khi `B02` reset lại; (2) tên trạng thái trung gian sau `faculty-approve` là `CHO_GHI_NHAN` (`B28`), cần thống nhất tài liệu nghiệp vụ để tránh hiểu nhầm với `CHO_GHI_NHAN_DAO_TAO`. | Chuẩn hóa dữ liệu khởi tạo demo rõ ràng giữa nhóm SV đã bàn giao và SV mới tinh; đồng bộ tài liệu mã trạng thái. |
| **`BLOCKED-DB`** | **Chờ điều kiện môi trường** | MySQL `127.0.0.1:3306` (`DB_URL`, `DB_USER`, `DB_PASSWORD`) | Toàn bộ 29 bước trên MySQL thật đang ở trạng thái **`BLOCKED`** do chưa cấu hình biến môi trường kết nối CSDL thật ở giai đoạn này. | Khi người dùng cấu hình biến môi trường `DB_URL`, `DB_USER`, `DB_PASSWORD` trên máy, chạy lại kịch bản E2E trên CSDL thật (schema test tách biệt, không xóa dữ liệu hiện có) và bổ sung bằng chứng bản ghi MySQL vào báo cáo. |
