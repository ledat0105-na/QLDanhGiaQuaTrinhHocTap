# Quản lý thực tập sinh viên

Ứng dụng dùng Gradle multi-module với Java 17, Spring Boot và MySQL. Server cung cấp REST API và giao diện web ở cổng 8080, đồng thời giữ Java RMI ở cổng 1099/1100 để client Swing cũ tiếp tục dùng được. RMI Registry được khởi tạo bởi server, không cần chạy `rmiregistry` riêng.

| Module | Trách nhiệm |
| --- | --- |
| common | Giao diện Remote, đối tượng truyền dữ liệu, lỗi nghiệp vụ |
| client | Swing View và ClientController gọi đối tượng RMI |
| server | Spring Boot REST/web, bộ điều khiển RMI, nghiệp vụ, kho dữ liệu thử hoặc MySQL |

## Mở trong IntelliJ IDEA 2024.2.6

1. Dùng File → Open, chọn thư mục chứa `settings.gradle` và import dưới dạng Gradle.
2. Chọn JDK 17 cho Project SDK và Gradle JVM. Wrapper trong repo chọn Gradle 8.8. Lần đồng bộ đầu cần truy cập Gradle Plugin Portal và Maven Central.
3. Chạy `:server:bootRun`. Server mở REST/web ở `http://localhost:8080` và RMI ở cổng 1099/1100.
4. Mở `http://localhost:8080` để đăng nhập web. Hoặc chạy `:client:run` để dùng ứng dụng Swing; Phòng Đào tạo có các tab Đợt thực tập và Xét điều kiện.

Lệnh terminal tương ứng: `gradlew.bat :server:bootRun` và `gradlew.bat :client:run`. Chạy client trong terminal riêng.

## Trình diễn dữ liệu mẫu

Mặc định server dùng cấu hình `demo` lưu dữ liệu trong bộ nhớ. Các tài khoản mẫu đều dùng mật khẩu `Demo@12345`.

| Tài khoản | Vai trò và thao tác thử |
| --- | --- |
| `demo01` đến `demo10` | Sinh viên. `demo02` chưa đủ điều kiện để nộp hồ sơ |
| `demo_gv` | Giảng viên hướng dẫn, xem hồ sơ được phân công |
| `demo_pdt` | Phòng Đào tạo, tạo/gửi duyệt đợt, mở đăng ký và xét điều kiện sinh viên |
| `demo_ctsv` | Phòng Công tác sinh viên, xem hồ sơ |
| `demo_truongkhoa` | Trưởng khoa, xem và duyệt hoặc từ chối hồ sơ đang chờ duyệt |
| `demo_admin` | Quản trị viên, xem hồ sơ |

Đăng nhập `demo_pdt` để tạo đợt, gửi Trưởng khoa duyệt, mở đăng ký và xét điều kiện; dùng `demo_truongkhoa` để duyệt đợt và xử lý hồ sơ. Trong Swing, các chức năng của Phòng Đào tạo nằm ở tab **Đợt thực tập** và **Xét điều kiện**. Sinh viên `demo01` có thể nộp hồ sơ. Các vai trò nhân sự có menu theo quyền. Tên cũ `sv01`, `sv02` và `truongkhoa` vẫn dùng được trong chế độ demo.

## REST API và quyền truy cập

Đăng nhập qua `POST /api/auth/login` với JSON `{ "username": "demo01", "password": "Demo@12345" }`. Phản hồi trả về token phiên, role và menu phù hợp. Gửi token ở header `Authorization: Bearer <token>`. `GET /api/auth/me` xác thực phiên hiện tại; `POST /api/auth/logout` kết thúc phiên. Phiên hết hạn sau 2 giờ hoặc khi đăng xuất.

Các route chính: `GET/POST /api/rounds`, `PUT /api/rounds/{id}/status`, `GET/POST /api/rounds/{id}/eligibility`, `GET /api/students?departmentId={id}`, `POST /api/dossiers`, `GET /api/dossiers`, `POST /api/dossiers/{id}/advisor`, `POST /api/dossiers/{id}/organisation`, `POST /api/dossiers/{id}/decision`, `POST /api/dossiers/{id}/intake` và `GET /api/monitoring/intake`. Route tạo đợt/xét điều kiện chỉ dành cho Phòng Đào tạo và quản trị; duyệt đợt/hồ sơ chỉ dành cho Trưởng khoa có phạm vi; xác nhận tiếp nhận dành cho Phòng Đào tạo; sinh viên chỉ được nộp hồ sơ của mình. API trả HTTP 401 nếu chưa đăng nhập, 403 nếu sai role, 400 nếu dữ liệu hoặc chuyển trạng thái không hợp lệ.

### Hợp đồng API

Các request có xác thực gửi `Authorization: Bearer <token>`. Đăng nhập nhận `username` và `password`; phản hồi `/api/auth/login` và `/api/auth/me` có dạng `{ "token", "accountId", "name", "role", "menu": [{"id", "label"}] }`. Menu theo role: sinh viên có `registration`/`my-dossiers`; GVHD có `assigned`; Trưởng khoa có `review`/`missing-unit`/`rounds`; Phòng Đào tạo có `rounds`/`eligibility`/`intake`; CTSV có `monitoring`; quản trị có `rounds`/`eligibility`/`intake`/`monitoring`.

`POST /api/rounds` nhận `{ "departmentId", "name", "semester", "schoolYear", "startDate", "endDate", "opensAt", "closesAt", "reportAt", "proposal" }`; ngày dùng `yyyy-MM-dd`, thời điểm dùng ISO local datetime. `PUT /api/rounds/{id}/status` nhận `{ "status" }`. `POST /api/rounds/{id}/eligibility` nhận `{ "studentId", "eligible", "reason", "criteria": [{"name", "threshold", "comparedValue", "evidence", "passed"}] }`; kết luận phải khớp với kết quả tất cả tiêu chí.

`POST /api/dossiers` nhận `{ "roundId", "organisationId", "position", "description" }`; `organisationId: 0` biểu thị chưa có đơn vị. Phân công GVHD nhận `{ "advisorAccountId" }` tại `/api/dossiers/{id}/advisor`; bổ sung đơn vị nhận `{ "organisationId" }` tại `/api/dossiers/{id}/organisation`; quyết định duyệt nhận `{ "approve", "reason" }` tại `/api/dossiers/{id}/decision`; Phòng Đào tạo xác nhận tiếp nhận qua `POST /api/dossiers/{id}/intake` không cần body. Lỗi API trả JSON `{ "time", "message" }` cùng mã HTTP tương ứng.

Luồng trạng thái đợt: `NHAP` → `CHO_PHE_DUYET` → `DA_PHE_DUYET` → `MO_DANG_KY` → `DONG_DANG_KY` → `KET_THUC`; đợt có thể bị từ chối hoặc hủy theo quyền. Hồ sơ thiếu đơn vị ở trạng thái `CHO_GOI_DON_VI`; Trưởng khoa/Phòng Đào tạo gán đơn vị để đưa hồ sơ sang `CHO_DUYET`. Hồ sơ có đơn vị được Trưởng khoa duyệt thành `CHO_TIEP_NHAN` hoặc từ chối thành `TU_CHOI`. Phòng Đào tạo xác nhận hồ sơ đã nhận để chuyển `CHO_TIEP_NHAN` thành `DA_TIEP_NHAN`. Chỉ sinh viên có kết luận đạt mới thấy đợt đủ điều kiện đăng ký; kết quả xét lưu nhiều tiêu chí và minh chứng, thuộc Khoa của sinh viên và đợt.

## Lưu hồ sơ trong MySQL

1. Trên MySQL 8.0.16 trở lên, chạy `database/csdl_quan_ly_thuc_tap_sv.sql` bằng công cụ quản trị. Script tạo database `quan_ly_thuc_tap` và các bảng theo thiết kế của đồ án. Bảng `tai_khoan` có cột `ma_vai_tro` để xem role chính; `vai_tro_theo_pham_vi` lưu quyền có phạm vi Khoa/đơn vị và là nguồn kiểm tra quyền của ứng dụng. Có thể xem nhanh bằng `SELECT ten_dang_nhap, ho_ten, ma_vai_tro, trang_thai FROM tai_khoan;`. Tạo tài khoản MySQL cho ứng dụng với quyền SELECT, INSERT và UPDATE trên database.
2. Khi database còn trống, chạy đến hết phần **DỮ LIỆU MẪU** ở cuối file cấu trúc. Tài khoản đăng nhập dùng mật khẩu `Demo@12345`. `demo01` đến `demo10` là sinh viên, `demo_gv` là giảng viên hướng dẫn, `demo_pdt` là nhân viên Phòng Đào tạo, `demo_ctsv` là nhân viên CTSV, `demo_truongkhoa` là Trưởng khoa, và `demo_admin` là quản trị viên. Phần dữ liệu tạo 10 sinh viên và thêm 5 tài khoản nhân sự để các vai trò có tài khoản riêng. Nếu database đã có dữ liệu mẫu cũ, chỉ chạy riêng khối cuối có tiêu đề `CẬP NHẬT TÀI KHOẢN NHÂN SỰ CHO DATABASE ĐÃ CÓ DỮ LIỆU CŨ`; khối này bổ sung cột `ma_vai_tro` nếu thiếu và đồng bộ role chính từ bảng phân quyền.
3. Đặt biến môi trường cho tiến trình server: `INTERNSHIP_MODE=mysql`, `DB_URL=jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap`, `DB_USER` và `DB_PASSWORD`. Chạy lại `:server:bootRun` rồi mở client như trên. Nếu `INTERNSHIP_MODE` chưa đặt, ứng dụng chạy chế độ demo trong bộ nhớ và các tài khoản mẫu nêu trên vẫn dùng được.
4. Server MySQL đọc đợt đang mở trong thời hạn, chỉ cho sinh viên có kết luận DAT nộp, chặn trùng theo kết quả xét và giới hạn quyền duyệt của Trưởng khoa theo Khoa được phân công. Khi nộp hoặc ra quyết định, cập nhật hồ sơ và lịch sử trong cùng giao dịch.

RMI mặc định chỉ lắng nghe trên loopback. Nếu demo hai máy, có thể chuyển tiếp cả hai cổng TCP qua SSH nếu đã có server SSH được phép sử dụng. Từ máy client chạy `ssh -N -L 1099:127.0.0.1:1099 -L 1100:127.0.0.1:1100 user@may-server` rồi chạy client trỏ vào `127.0.0.1:1099`. Hai cổng local phải khớp cổng mà server công bố.

## Kiểm thử

Chạy `gradlew.bat :server:apiSmoke` để kiểm tra REST login/session, role, tạo và duyệt đợt, lọc đợt theo điều kiện, xét điều kiện kèm minh chứng, nộp hồ sơ thiếu đơn vị, phân công GVHD, bổ sung đơn vị, duyệt và xác nhận tiếp nhận. Chạy `gradlew.bat :server:rmiSmoke` để kiểm tra client RMI gồm tải danh mục cho Phòng Đào tạo, tạo đợt, gửi duyệt, Trưởng khoa duyệt, mở đăng ký, lưu kết quả xét/minh chứng và chặn sai quyền; hai cổng thử 22899 và 22900 phải còn trống.

Chạy `gradlew.bat :server:lopHocPhanSmoke` để kiểm tra CRUD học kỳ, học phần, khoa, dữ liệu sai và phân quyền trên store demo.

Web UI hiện hỗ trợ tạo và duyệt đợt, xét điều kiện kèm minh chứng, nộp hồ sơ, chuyển hồ sơ thiếu đơn vị sang xử lý, phân công GVHD và theo dõi hồ sơ theo role. Các phân hệ phát hành giấy, tiếp nhận thực tế, nhật ký và đánh giá nằm ngoài phạm vi các mục DAT/DK trong bảng công việc.

## Văn bản và ký duyệt bằng Java Socket (VB-01 đến VB-03)

Chạy server riêng bằng `gradlew.bat :server:vanbanServer` và giao diện Swing bằng `gradlew.bat :client:vanbanRun` (TCP 9090, JDK 17). Các phần web/RMI cũ giữ nguyên. Xem [hướng dẫn đầy đủ](VANBAN_SOCKET.md) về phiên bản đề cương, ký ba bên, giấy giới thiệu, MySQL và kiểm thử `:server:vanbanSmoke`.
