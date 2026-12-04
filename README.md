# Quản lý thực tập sinh viên — Client–Server TCP Socket Standalone

Ứng dụng sử dụng Gradle multi-module với **Java 17**, kiến trúc **Client–Server thuần TCP Socket** (`java.net.ServerSocket` / `java.net.Socket`) và **MySQL**. Hệ thống vận hành trên **một TCP Socket Server trung tâm duy nhất** (mặc định `127.0.0.1:9090`), không sử dụng Spring Boot Web, HTTP/HTTPS, REST API, Java RMI hay Microservice.

| Module | Trách nhiệm |
| --- | --- |
| `common` | Giao thức đóng khung TCP (`SocketProtocol`, `SocketRequest`, `SocketResponse`), `SocketClient`, `InternshipSocketClient`, `DocumentSocketClient`, `GradeSocketClient`, DTO (`InternshipTypes`, `DocumentTypes`, `GradeTypes`) và ngoại lệ nghiệp vụ |
| `client` | Giao diện Swing (`ClientMain`, `InternshipView`, `WorkflowWindow`, `DossierOperationsWindow`, `DocumentClientMain`, `TrackingWindow`, `ResultsAndDashboardWindow`, `GradeClientMain`, `CourseGradeWindow`, `GradeApprovalWindow`, `AcademicManagementWindow`, `AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`) giao tiếp qua `java.net.Socket` |
| `server` | TCP Socket Server trung tâm duy nhất (`SocketServerMain`, `UnifiedSocketServer`, `SocketDispatcher`, `ServerRuntime`), toàn bộ nghiệp vụ, kiểm tra quyền/phạm vi, lưu trữ tệp minh chứng và truy cập MySQL |

## Mở và chạy nhanh (JDK 17)

1. Chọn **JDK 17** (`$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'`).
2. Khởi chạy **TCP Socket Server trung tâm**:
   ```powershell
   $env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
   .\gradlew.bat :server:run
   ```
   Hoặc chạy bản đóng gói độc lập (`server/build/install/server` / `server-1.0.0.zip`) trên máy khác (đã cấu hình sẵn `-Dfile.encoding=UTF-8`):
   ```powershell
   .\server\build\install\server\bin\server.bat 0.0.0.0 9090
   .\client\build\install\client\bin\client.bat 127.0.0.1 9090
   ```
   Có thể truyền địa chỉ/cổng hoặc đặt biến môi trường `SOCKET_HOST`, `SOCKET_PORT`.
3. Khởi chạy các **Swing Client** ở terminal riêng (hoặc mở trực tiếp mọi phân hệ từ cửa sổ chính `:client:run`):
   ```powershell
   .\gradlew.bat :client:run
   .\gradlew.bat :client:vanbanRun
   .\gradlew.bat :client:nhapDiemRun
   ```

## Giao thức TCP Socket thống nhất

Mọi gói tin giữa Client và Server đều dùng khung nhị phân + JSON UTF-8 (`SocketProtocol`):

- Header cố định: `magic = 0x514C5454 ("QLTT")`, `version = 1`.
- Phần JSON: độ dài 4 byte (`1 .. 16 MB`), chứa `SocketRequest` (bắt buộc có `requestId`, `action`, `token`, `params`, `payload`, `fileName`, `contentType`) hoặc `SocketResponse` (khớp `requestId`, `ok`, `code`, `status`, `message`, `data`, `fileName`, `contentType`).
- Phần nhị phân (truyền tệp hai chiều): độ dài 4 byte (`0 .. 20 MB`), truyền nguyên vẹn `byte[]` cho upload và download tệp minh chứng/xuất văn bản mà không phình Base64.
- Hỗ trợ nhiều Client kết nối đồng thời thông qua `ThreadPoolExecutor` có giới hạn hàng đợi, đặt `SO_TIMEOUT`, hỗ trợ cả kết nối một yêu cầu lẫn kết nối bền nhiều yêu cầu liên tiếp.

### Các phân hệ hợp nhất trên 1 Server trung tâm

1. **Xác thực & Phiên** (`INTERNSHIP.LOGIN/LOGOUT`, `COMMAND /api/auth/*`): xác thực BCrypt, token phiên 2 giờ, kiểm tra vai trò và phạm vi Khoa/đơn vị ở Server.
2. **Quản lý thực tập & Quy trình bàn giao** (`INTERNSHIP.*`, `/api/rounds`, `/api/dossiers`, `/api/quy-trinh/*`): xét sơ bộ, lập/duyệt đợt, đăng ký, xét điều kiện, phân công GVHD, tiếp nhận đơn vị, bàn giao có người nhận định danh, báo cáo điều hành BGH.
3. **Minh chứng hai chiều** (`/api/minh-chung/*`): upload và download tệp nhị phân tối đa 20 MB qua TCP Socket, kiểm tra toàn vẹn SHA-256 và phân quyền phạm vi.
4. **Văn bản & Ký duyệt VB-01..03** (`DOCUMENTS.*`, `/api/van-ban/*`): mẫu đề cương/giấy giới thiệu/quyết định, quản lý phiên bản bất biến, ký 3 bên đồng thời, kiểm tra hành chính, đóng dấu, phát hành, nhận lại. Xem thêm [VANBAN_SOCKET.md](VANBAN_SOCKET.md).
5. **Nhập điểm thực tập HAI-01..03** (`GRADES.*`): cấu hình thành phần trọng số 100%, lưu nháp, xem trước, gửi duyệt có khóa phiên bản lạc quan.
6. **Danh mục học vụ, Quản lý học vụ & Lớp học phần (CUO-01..03, HV-01..03)** (`/api/hoc-ky`, `/api/hoc-phan`, `/api/khoa`, `/api/hoc-vu/*`, `/api/lop-hoc-phan/*`, `/api/giang-vien`).
7. **Nhập điểm học phần, Duyệt & Công bố điểm (TRA-01..03)** (`/api/lop-hoc-phan/{id}/bang-diem/*`, `/api/bang-diem/*`, `/api/duyet-cong-bo/*`).
8. **Theo dõi & Đánh giá thực tập (TD-01..03)** (`/api/tracking/*`): lịch biểu, nhật ký, chuyên cần, sự cố, rubric tiêu chí, phiếu nhận xét/điểm, xác nhận đơn vị, thẩm định Khoa, ghi nhận PĐT.
9. **Thông báo & Công văn** (`/api/public/slides`, `/api/thong-bao`, `/api/tra-cuu/ho-so`, `/api/me/ket-qua`).

## Trình diễn dữ liệu mẫu (`INTERNSHIP_MODE=demo`)

Mặc định server chạy chế độ `demo` trong bộ nhớ. Mật khẩu chung cho các tài khoản mẫu là `Demo@12345`:
- Sinh viên: `demo01` .. `demo10`, `sv01`, `sv02`, `demo_baoluu`
- Giảng viên: `demo_gv`, `demo_gv2`
- Khoa / Giáo vụ / Đào tạo / CTSV / Hành chính / BGH / Quản trị: `demo_giaovu`, `demo_phokhoa`, `demo_truongkhoa`, `truongkhoa`, `demo_pdt`, `demo_phophongpdt`, `demo_ctsv`, `demo_phophongctsv`, `demo_hanhchinh`, `demo_bgh`, `demo_admin`
- Đơn vị thực tập: `demo_donvi`, `demo_quanlytt`, `demo_huongdan` (trong MySQL có hậu tố `01`).

## Chạy với MySQL thật

1. Khởi tạo schema và dữ liệu mẫu từ thư mục `database/`:
   - Để tạo **database thử nghiệm riêng** (an toàn, không đụng dữ liệu chính `quan_ly_thuc_tap`), dùng script:
     ```powershell
     $env:DB_USER = '<tai_khoan_mysql>'
     $env:DB_PASSWORD = '<mat_khau_mysql>'
     .\scripts\init-test-mysql.ps1 -TestDb qltt_e2e_test
     ```
   - Hoặc nạp thủ công theo thứ tự cho `quan_ly_thuc_tap`: `csdl_quan_ly_thuc_tap_sv.sql`, `lop_hoc_phan.sql`, `duyet_cong_bo.sql`, `luong_ban_giao.sql`, `nhap_diem.sql`, `vb_documents.sql`.
2. Đặt biến môi trường cho tiến trình Server (Client không cần thông tin database):
   ```powershell
   $env:INTERNSHIP_MODE = 'mysql'
   $env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap'
   $env:DB_USER = 'thuctap_app'
   $env:DB_PASSWORD = 'mat_khau_mysql'
   .\gradlew.bat :server:run
   ```

## Kiểm thử tự động

Chạy toàn bộ các bài smoke test của Server trên TCP Socket trung tâm:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
.\gradlew.bat :server:allSmokeTests
```

Hoặc chạy từng bài riêng lẻ:
- `:server:socketSmoke` — 4+ Client kết nối đồng thời, bảo vệ giao thức (`magic`, `version`, `requestId`, kích thước khung), upload/download nhị phân 512 KB, hợp nhất tất cả phân hệ trên 1 cổng.
- `:server:internshipSocketSmoke` — đăng nhập/RBAC, tạo/duyệt/mở đợt, xét điều kiện và nộp hồ sơ qua `InternshipSocketClient`.
- `:server:workflowSmoke`, `:server:workflowSlideSmoke` (hỗ trợ `-PsmokeMode=mysql`), `:server:vanbanSmoke`, `:server:nhapDiemSmoke`, `:server:courseGradeSmoke`, `:server:academicManagementSmoke`, `:server:lopSmoke`, `:server:lopHocPhanSmoke`, `:server:lopSinhVienSmoke`, `:server:duyetCongBoSmoke`, `:server:trackingSmoke`, `:server:trackingPolicySmoke`.
- Kiểm thử Swing UI: `.\gradlew.bat :client:desktopUiSmoke :client:vanbanUiSmoke :client:nhapDiemUiSmoke :client:workflowUiSmoke`.
