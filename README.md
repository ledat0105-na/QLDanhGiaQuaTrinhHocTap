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
| `demo_baoluu` | Sinh viên bảo lưu mẫu, dùng kiểm tra điều kiện đăng ký lớp |
| `demo_gv` | Giảng viên hướng dẫn, xem hồ sơ được phân công |
| `demo_gv2` | Giảng viên hướng dẫn thứ hai, dùng thử phân quyền lớp học phần |
| `demo_pdt` | Phòng Đào tạo, xem hồ sơ |
| `demo_ctsv` | Phòng Công tác sinh viên, xem hồ sơ |
| `demo_truongkhoa` | Trưởng khoa, xem và duyệt hoặc từ chối hồ sơ đang chờ duyệt |
| `demo_admin` | Quản trị viên, xem hồ sơ |

Đăng nhập `demo_pdt` và `demo_ctsv` để xét sơ bộ, bàn giao danh sách đủ điều kiện; đăng nhập `demo_giaovu` để tạo đợt, gửi Trưởng khoa duyệt và mở đăng ký; dùng `demo_truongkhoa` để duyệt đợt và xử lý hồ sơ. Trong Swing, các chức năng của Phòng Đào tạo nằm ở tab **Đợt thực tập** và **Xét điều kiện**. Sinh viên `demo01` có thể nộp hồ sơ. Các vai trò nhân sự có menu theo quyền. Tên cũ `sv01`, `sv02` và `truongkhoa` vẫn dùng được trong chế độ demo.

## REST API và quyền truy cập

Đăng nhập qua `POST /api/auth/login` với JSON `{ "username": "demo01", "password": "Demo@12345" }`. Phản hồi trả về token phiên, role và menu phù hợp. Gửi token ở header `Authorization: Bearer <token>`. `GET /api/auth/me` xác thực phiên hiện tại; `POST /api/auth/logout` kết thúc phiên. Phiên hết hạn sau 2 giờ hoặc khi đăng xuất.

Các route chính: `GET/POST /api/rounds`, `PUT /api/rounds/{id}/status`, `GET/POST /api/rounds/{id}/eligibility`, `GET /api/students?departmentId={id}`, `POST /api/dossiers`, `GET /api/dossiers`, `POST /api/dossiers/{id}/advisor`, `POST /api/dossiers/{id}/organisation`, `POST /api/dossiers/{id}/decision`, `POST /api/dossiers/{id}/intake` và `GET /api/monitoring/intake`. Tạo đợt dành cho Giáo vụ Khoa và quản trị sau khi có danh sách sơ bộ bàn giao; xét điều kiện học vụ dành cho Phòng Đào tạo và quản trị; duyệt đợt/hồ sơ chỉ dành cho Trưởng khoa có phạm vi; chuyển hồ sơ sang đơn vị dành cho Giáo vụ sau khi giấy giới thiệu đã phát hành; sinh viên chỉ được nộp hồ sơ của mình. API trả HTTP 401 nếu chưa đăng nhập, 403 nếu sai role, 400 nếu dữ liệu hoặc chuyển trạng thái không hợp lệ.

Sinh viên dùng `GET /api/me/ket-qua` để xem điểm và nhận xét của chính mình. API chỉ trả các kết quả có trạng thái `DA_GHI_NHAN`; `[]` nghĩa là chưa có kết quả được công bố, còn điểm `0.00` là một kết quả hợp lệ.

Nhóm Phòng Đào tạo và Quản trị có các màn hình **Đơn vị học vụ**, **Đơn vị thực tập** và **Hồ sơ sinh viên**. Quản trị viên có thêm **Tài khoản và vai trò** để cấp role, gắn phạm vi Khoa/đơn vị thực tập, đổi mật khẩu hoặc khóa tài khoản. API tương ứng nằm dưới `/api/hoc-vu`: `/don-vi`, `/don-vi-thuc-tap`, `/tai-khoan` và `/sinh-vien`; quyền được kiểm tra ở server, còn lỗi dữ liệu/trùng mã được trả bằng thông báo JSON. Các đơn vị chỉ được ngừng hoạt động để giữ liên kết lịch sử.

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

Chạy `gradlew.bat :server:apiSmoke` để kiểm tra REST login/session, role, tạo và duyệt đợt, lọc đợt theo điều kiện, xét điều kiện kèm minh chứng, nộp hồ sơ thiếu đơn vị, phân công GVHD, bổ sung đơn vị, duyệt và xác nhận tiếp nhận. Chạy `gradlew.bat :server:rmiSmoke` để kiểm tra client RMI gồm tải danh mục cho Phòng Đào tạo, tạo đợt, gửi duyệt, Trưởng khoa duyệt, mở đăng ký, lưu kết quả xét/minh chứng và chặn sai quyền; hai cổng thử 22899 và 22900 phải còn trống.

Chạy `gradlew.bat :server:courseGradeSmoke` để kiểm tra luồng điểm học phần gồm phân quyền, trọng số 100%, ô trống/0/vắng có phép, tổng 7,60, sửa trọng số không mất điểm, duyệt/công bố, thống kê, điểm thành phần và điều chỉnh có giữ bản cũ đến khi công bố bản mới.

Chạy `gradlew.bat :server:academicManagementSmoke` để kiểm tra CRUD khoa/phòng, đơn vị thực tập, tài khoản và phạm vi role, hồ sơ sinh viên/tìm kiếm cùng các trường hợp chặn sai quyền.

Chạy `gradlew.bat :server:lopHocPhanSmoke` để kiểm tra CRUD học kỳ, học phần, khoa, dữ liệu sai và phân quyền trên store demo.

Chạy `gradlew.bat :server:lopSmoke` để kiểm tra API lớp học phần CUO-02 trên store demo.

Chạy `gradlew.bat :server:lopSinhVienSmoke` để kiểm tra API danh sách và đăng ký sinh viên vào lớp CUO-03 trên store demo.

Web UI hiện hỗ trợ tạo và duyệt đợt, xét điều kiện kèm minh chứng, nộp hồ sơ, chuyển hồ sơ thiếu đơn vị sang xử lý, phân công GVHD và theo dõi hồ sơ theo role. Client Swing có giao diện danh mục học vụ, quản lý lớp học phần và danh sách sinh viên trong lớp. Các phân hệ phát hành giấy, tiếp nhận thực tế, nhật ký và đánh giá nằm ngoài phạm vi các mục DAT/DK trong bảng công việc.

## Văn bản và ký duyệt bằng Java Socket (VB-01 đến VB-03)

Chạy server riêng bằng `gradlew.bat :server:vanbanServer` và giao diện Swing bằng `gradlew.bat :client:vanbanRun` (TCP 9090, JDK 17). Các phần web/RMI cũ giữ nguyên. Xem [hướng dẫn đầy đủ](VANBAN_SOCKET.md) về phiên bản đề cương, ký ba bên, giấy giới thiệu, MySQL và kiểm thử `:server:vanbanSmoke`.

## Nhập, duyệt và công bố điểm học phần (HAI-01 đến HAI-03, TRA-01 đến TRA-03, DAT-03)

Đăng nhập trên giao diện web bằng `demo_gv` để nhập điểm ở menu **Nhập điểm học phần**; đăng nhập `demo_pdt` để duyệt/trả lại, công bố và xem thống kê. Giảng viên chỉ thấy lớp được phân công. Điểm tổng được quy đổi theo trọng số sang thang 10 và làm tròn 2 chữ số HALF_UP. Ô trống là chưa nhập, số 0 là điểm hợp lệ, còn vắng có lý do cần trạng thái và lý do riêng. Ngưỡng đạt chưa được tự áp đặt; Phòng Đào tạo nhập ngưỡng đã được nhóm thống nhất khi xem thống kê. Điều chỉnh sau công bố tạo phiên bản mới; phiên bản cũ tiếp tục hiển thị cho sinh viên đến khi bản điều chỉnh được duyệt và công bố. Lịch sử lưu người thao tác, thời điểm, trạng thái và dữ liệu trước/sau.

Các route chính:

- `GET /api/lop-hoc-phan/{id}/bang-diem`, `PUT /api/lop-hoc-phan/{id}/bang-diem/thanh-phan`, `PUT /api/lop-hoc-phan/{id}/bang-diem`, `POST /api/lop-hoc-phan/{id}/bang-diem/gui-duyet` dành cho giảng viên phụ trách.
- `POST /api/lop-hoc-phan/{id}/bang-diem/dieu-chinh` dành cho giảng viên phụ trách gửi yêu cầu điều chỉnh kèm lý do.
- `GET /api/bang-diem/cho-duyet`, `POST /api/bang-diem/{id}/quyet-dinh`, `POST /api/bang-diem/{id}/cong-bo`, `GET /api/bang-diem/{id}/thong-ke` và `GET /api/bang-diem/{id}/lich-su` dành cho Phòng Đào tạo/quản trị.
- `GET /api/me/ket-qua` trả kết quả thực tập và học phần đã công bố của chính sinh viên. Không có kết quả trả danh sách rỗng; điểm 0 vẫn được trả với trạng thái kết quả và nhận xét.

Trong chế độ MySQL, chạy `database/nhap_diem.sql` sau `database/lop_hoc_phan.sql`; script tạo bảng lưu snapshot/lịch sử và cập nhật ràng buộc trạng thái để hỗ trợ phiên điều chỉnh. Chế độ demo giữ bảng điểm trong bộ nhớ và xóa khi tắt server. Kiểm thử luồng qua HTTP bằng `gradlew.bat :server:courseGradeSmoke`.

### Nhập điểm hồ sơ thực tập bằng Java Socket (bản HAI riêng)

Phân hệ này chạy Swing và TCP riêng, không khởi động HTTP hay RMI. Cần JDK 17; nếu máy mặc định dùng Java 8, đặt `JAVA_HOME` trỏ đến JDK 17 trước khi chạy Gradle.

Mở hai terminal tại thư mục dự án:

```powershell
# Terminal 1: server TCP, mặc định 127.0.0.1:9091
.\gradlew.bat :server:nhapDiemServer

# Terminal 2: giao diện Swing
.\gradlew.bat :client:nhapDiemRun
```

Đăng nhập `demo_gv` / `Demo@12345`. Server demo tạo sẵn hai sinh viên đã được duyệt, tiếp nhận và phân công GVHD. Dữ liệu demo mất khi tắt server. Có thể đổi địa chỉ client bằng `:client:nhapDiemRun --args="127.0.0.1 9091"`; server nhận cùng hai đối số hoặc biến môi trường `HAI_SOCKET_HOST`, `HAI_SOCKET_PORT`.

API Java Socket dùng `GradeSocketClient` với các lệnh `LOGIN`, `LOGOUT`, `GROUPS`, `VIEW`, `CONFIGURE`, `SAVE`, `PREVIEW`, `SUBMIT`. Mỗi kết nối xử lý một yêu cầu với mã giao thức HAI1; các lệnh sau đăng nhập phải gửi token phiên do server cấp. `CONFIGURE`, `SAVE`, `SUBMIT` yêu cầu số phiên bản hiện tại. Server giới hạn kích thước trường và số kết nối xử lý, đặt timeout và không nhận đối tượng Java serialized từ client.

1. **HAI-01:** chọn nhóm, bấm **Cấu hình đánh giá**, nhập tên thành phần, điểm tối đa và trọng số. Mặc định có Chuyên cần, Thái độ, Kỹ năng, Chất lượng công việc với trọng số 10/20/30/40. Chỉ GVHD phụ trách được thao tác; quản trị viên không được sửa thay. Cho phép lưu cấu hình nháp chưa đủ 100%, nhưng chặn tổng điểm, xem trước và gửi duyệt khi tổng trọng số khác 100%. Đã có điểm hoặc nhận xét thì phải xóa dữ liệu nháp và lưu trước khi đổi cấu hình.
2. **HAI-02:** nhập điểm và nhận xét trực tiếp trên bảng, rồi **Lưu nháp**. Ô trống lưu thành `null`, điểm `0` vẫn hợp lệ. Chấp nhận dấu phẩy hoặc dấu chấm trong UI, tối đa hai chữ số thập phân. Server chặn điểm âm/vượt điểm tối đa, dòng trùng, sinh viên ngoài nhóm, hồ sơ chưa tiếp nhận và sai phiên bản. Một dòng sai làm cả lần lưu thất bại. Lưu nháp có thể thiếu điểm.
3. **HAI-03:** bấm **Xem trước tổng điểm** hoặc **Xem trước và gửi duyệt**. Giao diện lưu nháp trước rồi yêu cầu server kiểm tra đủ điểm của toàn bộ danh sách hiện tại và tổng trọng số đúng 100%. Điểm tổng theo thang 10: `10 × Σ(điểm / điểm tối đa × trọng số / 100)`, làm tròn HALF_UP đến hai chữ số ở kết quả cuối. Ví dụ 8, 7, 6, 9 với điểm tối đa đều 10 và trọng số 10/20/30/40 cho **7,60**. Hộp thoại cho xem điểm trước khi xác nhận gửi. Gửi thành công khóa sửa, lưu tài khoản, thời điểm và phiên bản trong lịch sử.

Phạm vi dữ liệu hiện có chưa có bảng lớp học phần và danh sách đăng ký lớp. Vì vậy nhóm nhập điểm hiện được xác định bằng **đợt thực tập + GVHD được phân công**, chỉ gồm hồ sơ `DA_TIEP_NHAN`, `DANG_THUC_TAP` hoặc `HOAN_THANH`. Đây là điểm cần tích hợp với CUO-02/CUO-03 khi nhóm bổ sung quản lý lớp; không nên xem nhóm hiện tại là một lớp học phần đã có đủ dữ liệu nghiệp vụ.

Theo slide 13 (F7), thứ tự là **Người hướng dẫn đánh giá → Đơn vị thực tập xác nhận hoàn thành → Giáo vụ kiểm tra hồ sơ → Phó khoa thẩm định → Trưởng khoa phê duyệt → Phòng Đào tạo ghi nhận**. HAI-03 chỉ hoàn tất phần đánh giá của GVHD và chuyển bảng điểm sang **`CHO_XAC_NHAN_DON_VI`**, chưa phải kết quả chính thức. Phiếu điểm và nhận xét được lưu riêng trong bảng điểm; HAI không thay chữ ký/đóng dấu của đơn vị, không tự xác nhận đề cương/lịch biểu và không tự công bố vào `ket_qua_thuc_tap`. Các bước xác nhận đơn vị, kiểm tra báo cáo/nhật ký/phiếu nhận xét/phiếu điểm, thẩm định, phê duyệt và ghi nhận phía sau cần được phân hệ phụ trách tiếp nhận và triển khai tiếp. Phân hệ HAI này chưa cung cấp màn hình cho các bước sau gửi duyệt.

Để lưu bền trong MySQL, chạy thêm `database/nhap_diem.sql` sau schema chính, cấp SELECT/INSERT/UPDATE cho tài khoản ứng dụng, rồi đặt `INTERNSHIP_MODE=mysql`, `DB_URL`, `DB_USER`, `DB_PASSWORD` như hướng dẫn trên. Bảng `hai_grade_state` lưu cấu hình, điểm nháp, trạng thái và lịch sử theo từng đợt/GVHD. Giao dịch khóa đợt và hồ sơ liên quan để lưu nguyên tử; số phiên bản ngăn hai cửa sổ ghi đè dữ liệu nhau. Server dùng phân công và trạng thái hồ sơ thực tế từ MySQL, không tạo dữ liệu mẫu trong chế độ này. Server VB và HAI ở chế độ demo có bộ nhớ riêng; muốn dùng chung hồ sơ phải trỏ về cùng MySQL.

Kiểm thử:

```powershell
.\gradlew.bat :server:nhapDiemSmoke :client:nhapDiemUiSmoke
```

`nhapDiemSmoke` kiểm tra qua kết nối TCP thật: quyền/phạm vi, cấu hình, ô trống và 0, điểm ngoài thang, lưu lô nguyên tử, thiếu điểm, trọng số, kết quả 7,60, tranh chấp phiên bản, khóa sau gửi, lịch sử và không công bố sớm. `nhapDiemUiSmoke` mở Swing với server TCP và dữ liệu demo riêng, kiểm tra toàn bộ thao tác UI đến gửi duyệt rồi tự đóng. Bài UI cần desktop có thể mở cửa sổ. Các bài này dùng demo, chưa thay thế kiểm thử tích hợp MySQL thật và luồng F7 đầy đủ với các phân hệ tiếp nhận phía sau.

## Bổ sung luồng theo slide trên nhánh hailn

Sau các script cơ sở dữ liệu hiện có, chạy thêm `database/luong_ban_giao.sql`. Script bổ sung trạng thái và nhật ký bàn giao, không đặt lại hồ sơ đang có. Tài khoản mẫu Giáo vụ được gắn về Khoa 1, cùng phạm vi sinh viên và lãnh đạo Khoa mẫu.

Luồng chính trên web:

1. PĐT và CTSV dùng **Xét sơ bộ và bàn giao**: đề xuất, đối chiếu hai mảng độc lập, giải quyết ngoại lệ rồi PĐT bàn giao danh sách đạt cho Khoa. Giáo vụ chỉ lập đợt có danh sách đã bàn giao.
2. Sinh viên đăng ký. Giáo vụ kiểm tra vòng 1 rồi chuyển PĐT/CTSV xác minh. Bốn kết luận là đạt, cần bổ sung kèm hạn, không đủ điều kiện, chờ xử lý ngoại lệ. Phó phòng chỉ quyết định kiểm tra lại hoặc không đạt, không bỏ qua điều kiện.
3. Sau hai xác minh đạt, Giáo vụ kiểm tra vòng 2 với checklist đơn vị, vị trí, mô tả, thời gian, người hướng dẫn và điều kiện; Phó khoa thẩm định rồi Trưởng khoa quyết định.
4. Giáo vụ soạn giấy giới thiệu; Trưởng khoa ký; Hành chính đóng dấu và phát hành; Giáo vụ chuyển đơn vị tiếp nhận, đơn vị phân công người quản lý và hướng dẫn.
5. Đề cương đủ ba chữ ký; lập lịch, ghi và xác nhận nhật ký, hoàn thành công việc và hai phiếu riêng. Đơn vị xác nhận hoàn thành; sinh viên nộp báo cáo; Giáo vụ đối soát bộ hồ sơ cuối kỳ trước Phó khoa thẩm định, Trưởng khoa duyệt, PĐT ghi nhận và sinh viên tra cứu kết quả. Xác nhận lại của đơn vị làm mất hiệu lực checklist và thẩm định cũ.
6. **Xử lý và bàn giao hồ sơ** hiển thị lịch sử, người gửi và từng người nhận cụ thể. **Điều hành Ban Giám hiệu** tổng hợp theo Khoa, đợt, đơn vị, trạng thái, tồn đọng, quá hạn và cảnh báo; có xuất CSV.

Tài khoản bổ sung: `demo_giaovu`, `demo_phokhoa`, `demo_phophongpdt`, `demo_phophongctsv`, `demo_hanhchinh`, `demo_bgh`; cùng mật khẩu mẫu `Demo@12345`. Trong MySQL dùng `demo_donvi01`, `demo_quanlytt01`, `demo_huongdan01`; demo bộ nhớ bỏ hậu tố 01.

Kiểm thử xuyên suốt: `gradlew.bat :server:workflowSlideSmoke`. Kiểm thử MySQL: đặt DB_URL tới **cơ sở dữ liệu thử nghiệm riêng**, DB_USER, DB_PASSWORD rồi chạy `gradlew.bat :server:workflowSlideSmoke -PsmokeMode=mysql`; kiểm thử có tạo hồ sơ và kết quả. Không dùng dữ liệu thật để chạy smoke test.

Theo slide, hệ thống không tự đặt điểm đạt hay số ngày xử lý. Khi vận hành, nhập `INTERNSHIP_PASS_THRESHOLD` (0–10) theo quy chế đã duyệt trước khi xác nhận kết quả thực tập; từng hạn xử lý được ghi tại bước bàn giao tương ứng.

Kiểm tra giao diện Swing của **Quy trình & bàn giao** theo 15 vai trò và ba hàng đợi: `gradlew.bat :client:workflowUiSmoke`. Bài dùng HTTP fixture trong bộ nhớ, không kết nối database.

Mật khẩu MySQL chỉ truyền qua biến môi trường DB_PASSWORD; không ghi mật khẩu vào source hoặc application.properties. Giao diện web và cửa sổ Swing **Quy trình & bàn giao** hỗ trợ các bước mới theo vai trò; RMI vẫn dùng cho các màn hình nghiệp vụ cũ và đăng nhập, còn checklist/luồng mở qua REST.

Để sao lưu metadata MySQL cùng các tệp minh chứng, dừng server và xem [hướng dẫn backup/khôi phục](docs/NGHIEM_THU_VA_SAO_LUU.md); script là `scripts/backup-workflow.ps1`.
