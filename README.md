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
4. Mở `http://localhost:8080` để đăng nhập web. Nếu cần client Swing cũ, chạy thêm `:client:run`.

Lệnh terminal tương ứng: `gradlew.bat :server:bootRun` và `gradlew.bat :client:run`. Chạy client trong terminal riêng.

## Trình diễn dữ liệu mẫu

Mặc định server dùng cấu hình `demo` lưu dữ liệu trong bộ nhớ. Các tài khoản mẫu đều dùng mật khẩu `Demo@12345`.

| Tài khoản | Vai trò và thao tác thử |
| --- | --- |
| `demo01` đến `demo10` | Sinh viên. `demo02` chưa đủ điều kiện để nộp hồ sơ |
| `demo_baoluu` | Sinh viên bảo lưu mẫu, dùng kiểm tra điều kiện đăng ký lớp |
| `demo_gv` | Giảng viên hướng dẫn, xem hồ sơ được phân công |
| `demo_gv2` | Giảng viên hướng dẫn thứ hai, dùng thử phân quyền lớp học phần |
| `demo_pdt` | Phòng Đào tạo, xem hồ sơ |
| `demo_ctsv` | Phòng Công tác sinh viên, xem hồ sơ |
| `demo_truongkhoa` | Trưởng khoa, xem và duyệt hoặc từ chối hồ sơ đang chờ duyệt |
| `demo_admin` | Quản trị viên, xem hồ sơ |

Đăng nhập `demo_pdt` để tạo đợt và xét điều kiện; dùng `demo_truongkhoa` để duyệt đợt và xử lý hồ sơ. Sinh viên `demo01` có thể nộp hồ sơ. Các vai trò nhân sự có menu theo quyền. Tên cũ `sv01`, `sv02` và `truongkhoa` vẫn dùng được trong chế độ demo.

## REST API và quyền truy cập

Đăng nhập qua `POST /api/auth/login` với JSON `{ "username": "demo01", "password": "Demo@12345" }`. Phản hồi trả về token phiên, role và menu phù hợp. Gửi token ở header `Authorization: Bearer <token>`. `GET /api/auth/me` xác thực phiên hiện tại; `POST /api/auth/logout` kết thúc phiên. Phiên hết hạn sau 2 giờ hoặc khi đăng xuất.

Các route chính: `GET/POST /api/rounds`, `PUT /api/rounds/{id}/status`, `GET/POST /api/rounds/{id}/eligibility`, `POST /api/dossiers`, `GET /api/dossiers`, `POST /api/dossiers/{id}/advisor`, `POST /api/dossiers/{id}/organisation`, `POST /api/dossiers/{id}/decision` và `GET /api/monitoring/intake`. Route tạo đợt/xét điều kiện chỉ dành cho Phòng Đào tạo và quản trị; duyệt đợt/hồ sơ chỉ dành cho Trưởng khoa có phạm vi; sinh viên chỉ được nộp hồ sơ của mình. API trả HTTP 401 nếu chưa đăng nhập, 403 nếu sai role, 400 nếu dữ liệu hoặc chuyển trạng thái không hợp lệ.

Client Swing có nút **Danh mục học vụ** sau khi đăng nhập để tra cứu và (theo quyền) thêm, sửa, ngừng/kích hoạt học kỳ, học phần, khoa. Client gọi REST API cùng server (mặc định HTTP cổng 8080); nếu REST ở địa chỉ khác, truyền URL làm đối số thứ ba, ví dụ `gradlew.bat :client:run --args="127.0.0.1 1099 http://127.0.0.1:8081"`. Các API gồm `GET/POST /api/hoc-ky`, `GET/PUT /api/hoc-ky/{id}`, `PUT /api/hoc-ky/{id}/status`; tương tự với `/api/hoc-phan` và `/api/khoa`. Thao tác ghi chỉ dành cho Phòng Đào tạo, Phó phòng Đào tạo, Giáo vụ và Quản trị. Học phần chỉ gắn với khoa đang hoạt động; không thể ngừng khoa còn học phần hoạt động. Với MySQL, chạy thêm `database/lop_hoc_phan.sql` sau file cấu trúc chính.

### Lớp học phần (CUO-02)

Sau khi đăng nhập, API `GET /api/lop-hoc-phan` hỗ trợ lọc bằng `hocKyId`, `hocPhanId`, `khoaId`, `giangVienId` và `q`. `GET /api/lop-hoc-phan/{id}` trả thông tin lớp kèm học kỳ, học phần/khoa và giảng viên. Nhóm Phòng Đào tạo, Phó phòng Đào tạo, Giáo vụ và Quản trị được dùng `POST /api/lop-hoc-phan` để mở lớp; `PUT /api/lop-hoc-phan/{id}` để sửa; `PUT /api/lop-hoc-phan/{id}/giang-vien` để gán/đổi/bỏ giảng viên (`{"giangVienId":null}` để bỏ); và `PUT /api/lop-hoc-phan/{id}/status` để đóng/mở lớp (`NGUNG_HOAT_DONG`/`HOAT_DONG`). `GET /api/giang-vien` liệt kê giảng viên đủ điều kiện để gán. Giảng viên hướng dẫn chỉ xem được lớp được giao cho mình; lớp đang hoạt động sẽ ngăn ngừng học kỳ hoặc học phần tương ứng.

Đăng nhập lấy token với `POST /api/auth/login` và tài khoản `demo_pdt`, `demo_gv` hoặc `demo_gv2` (mật khẩu `Demo@12345`). Chạy `gradlew.bat :server:lopSmoke` để kiểm tra mở lớp, lọc, gán giảng viên, quyền truy cập và bảo vệ học kỳ/học phần trong chế độ demo.

Trong client Swing, đăng nhập bằng `demo_pdt` để thấy nút **Lớp học phần** với chức năng lọc, mở/sửa lớp, gán hoặc bỏ giảng viên và đóng/mở lớp. Đăng nhập `demo_gv` hoặc `demo_gv2` để chỉ tra cứu các lớp được phân công; nhấp đúp một dòng để xem chi tiết.

### Sinh viên trong lớp (CUO-03)

`GET /api/lop-hoc-phan/{id}/sinh-vien` trả danh sách sinh viên đang học lớp; nhóm Phòng Đào tạo, Phó phòng Đào tạo, Giáo vụ và Quản trị có thể thêm `?includeDaRut=true` để xem cả sinh viên đã rút. `POST` cùng route nhận mảng mã sinh viên, ví dụ `["SV20250002","SV20250004"]`; yêu cầu được xử lý nguyên tử. `PUT /api/lop-hoc-phan/{id}/sinh-vien/{studentId}/status` nhận `{"status":"DA_RUT"}` để rút hoặc `{"status":"DANG_HOC"}` để cho học lại. `studentId` là khóa sinh viên; giảng viên hướng dẫn chỉ xem danh sách của lớp được phân công. Mở lớp, thêm/rút sinh viên và xem cả đăng ký đã rút chỉ dành cho nhóm quyền thao tác. Phản hồi lớp học phần có `siSo` là số sinh viên đang học.

#### Bàn giao cho nhập điểm

Bảng `dang_ky_lop_hoc_phan` có khóa chính `id_dang_ky`, khóa ngoại `id_lop_hoc_phan` và `id_sinh_vien`, cùng ràng buộc duy nhất theo lớp/sinh viên. Không xóa dòng đăng ký: rút và học lại chỉ đổi `trang_thai`; thêm lại sẽ kích hoạt đúng dòng cũ để giữ liên kết điểm. API `GET /api/lop-hoc-phan/{id}/sinh-vien` là nguồn danh sách sinh viên của lớp, và module nhập điểm nên tham chiếu `id_dang_ky` làm khóa ngoại.

Chạy `gradlew.bat :server:lopSinhVienSmoke` để kiểm tra thêm theo lô, trùng đăng ký, rút/kích hoạt lại, sĩ số và phân quyền trong chế độ demo.

Trong giao diện Swing, chọn lớp rồi nhấn **Danh sách sinh viên**. Nhóm quyền thao tác có thể thêm nhiều mã cùng lúc, rút sinh viên hoặc hiện cả đăng ký đã rút để cho học lại; giảng viên chỉ xem danh sách lớp được phân công.

Luồng trạng thái đợt: `NHAP` → `CHO_PHE_DUYET` → `DA_PHE_DUYET` → `MO_DANG_KY` → `DONG_DANG_KY` → `KET_THUC`; đợt có thể bị từ chối hoặc hủy theo quyền. Hồ sơ thiếu đơn vị ở trạng thái `CHO_GOI_DON_VI`; Trưởng khoa/Phòng Đào tạo gán đơn vị để đưa hồ sơ sang `CHO_DUYET`. Hồ sơ có đơn vị được Trưởng khoa duyệt thành `CHO_TIEP_NHAN` hoặc từ chối thành `TU_CHOI`.

## Lưu hồ sơ trong MySQL

1. Trên MySQL 8.0.16 trở lên, chạy `database/csdl_quan_ly_thuc_tap_sv.sql` bằng công cụ quản trị. Script tạo database `quan_ly_thuc_tap` và các bảng theo thiết kế của đồ án. Bảng `tai_khoan` có cột `ma_vai_tro` để xem role chính; `vai_tro_theo_pham_vi` lưu quyền có phạm vi Khoa/đơn vị và là nguồn kiểm tra quyền của ứng dụng. Có thể xem nhanh bằng `SELECT ten_dang_nhap, ho_ten, ma_vai_tro, trang_thai FROM tai_khoan;`. Tạo tài khoản MySQL cho ứng dụng với quyền SELECT, INSERT và UPDATE trên database.
2. Khi database còn trống, chạy đến hết phần **DỮ LIỆU MẪU** ở cuối file cấu trúc. Tài khoản đăng nhập dùng mật khẩu `Demo@12345`. `demo01` đến `demo10` là sinh viên, `demo_gv` là giảng viên hướng dẫn, `demo_pdt` là nhân viên Phòng Đào tạo, `demo_ctsv` là nhân viên CTSV, `demo_truongkhoa` là Trưởng khoa, và `demo_admin` là quản trị viên. Phần dữ liệu tạo 10 sinh viên và thêm 5 tài khoản nhân sự để các vai trò có tài khoản riêng. Sau đó chạy `database/lop_hoc_phan.sql` để thêm hai lớp học phần mẫu, tài khoản `demo_gv2`, sinh viên mẫu bảo lưu và các đăng ký mẫu; có thể chạy lại script này. Nếu database đã có dữ liệu mẫu cũ, chỉ chạy riêng khối cuối có tiêu đề `CẬP NHẬT TÀI KHOẢN NHÂN SỰ CHO DATABASE ĐÃ CÓ DỮ LIỆU CŨ`; khối này bổ sung cột `ma_vai_tro` nếu thiếu và đồng bộ role chính từ bảng phân quyền.
3. Đặt biến môi trường cho tiến trình server: `INTERNSHIP_MODE=mysql`, `DB_URL=jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap`, `DB_USER` và `DB_PASSWORD`. Chạy lại `:server:bootRun` rồi mở client như trên. Nếu `INTERNSHIP_MODE` chưa đặt, ứng dụng chạy chế độ demo trong bộ nhớ và các tài khoản mẫu nêu trên vẫn dùng được.
4. Server MySQL đọc đợt đang mở trong thời hạn, chỉ cho sinh viên có kết luận DAT nộp, chặn trùng theo kết quả xét và giới hạn quyền duyệt của Trưởng khoa theo Khoa được phân công. Khi nộp hoặc ra quyết định, cập nhật hồ sơ và lịch sử trong cùng giao dịch.

RMI mặc định chỉ lắng nghe trên loopback. Nếu demo hai máy, có thể chuyển tiếp cả hai cổng TCP qua SSH nếu đã có server SSH được phép sử dụng. Từ máy client chạy `ssh -N -L 1099:127.0.0.1:1099 -L 1100:127.0.0.1:1100 user@may-server` rồi chạy client trỏ vào `127.0.0.1:1099`. Hai cổng local phải khớp cổng mà server công bố.

## Kiểm thử

Chạy `gradlew.bat :server:apiSmoke` để kiểm tra REST login/session, role, tạo và duyệt đợt, xét điều kiện kèm minh chứng, nộp hồ sơ thiếu đơn vị, phân công GVHD, bổ sung đơn vị và duyệt hồ sơ. Chạy `gradlew.bat :server:rmiSmoke` để kiểm tra tương thích RMI; hai cổng thử 22899 và 22900 phải còn trống.

Chạy `gradlew.bat :server:lopHocPhanSmoke` để kiểm tra CRUD học kỳ, học phần, khoa, dữ liệu sai và phân quyền trên store demo.

Chạy `gradlew.bat :server:lopSmoke` để kiểm tra API lớp học phần CUO-02 trên store demo.

Chạy `gradlew.bat :server:lopSinhVienSmoke` để kiểm tra API danh sách và đăng ký sinh viên vào lớp CUO-03 trên store demo.

Web UI hiện hỗ trợ tạo và duyệt đợt, xét điều kiện kèm minh chứng, nộp hồ sơ, chuyển hồ sơ thiếu đơn vị sang xử lý, phân công GVHD và theo dõi hồ sơ theo role. Client Swing có giao diện danh mục học vụ, quản lý lớp học phần và danh sách sinh viên trong lớp. Các phân hệ phát hành giấy, tiếp nhận thực tế, nhật ký và đánh giá nằm ngoài phạm vi các mục DAT/DK trong bảng công việc.

## Văn bản và ký duyệt bằng Java Socket (VB-01 đến VB-03)

Chạy server riêng bằng `gradlew.bat :server:vanbanServer` và giao diện Swing bằng `gradlew.bat :client:vanbanRun` (TCP 9090, JDK 17). Các phần web/RMI cũ giữ nguyên. Xem [hướng dẫn đầy đủ](VANBAN_SOCKET.md) về phiên bản đề cương, ký ba bên, giấy giới thiệu, MySQL và kiểm thử `:server:vanbanSmoke`.
