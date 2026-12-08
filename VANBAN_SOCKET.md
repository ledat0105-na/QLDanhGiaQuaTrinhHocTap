# VB-01, VB-02, VB-03 — Java Socket

Phân hệ riêng của nhánh `vanban`, gồm server TCP (`ServerSocket`), client Swing (`Socket`) và DTO chung trong `common`. Entry point này không chạy Spring Boot, HTTP hay RMI. Các phân hệ web/RMI cũ vẫn giữ nguyên.

## Chạy nhanh trong PowerShell / IntelliJ

Dùng JDK 17 (Gradle không chạy được với Java 8). Từ thư mục gốc dự án, chạy hai terminal:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
.\gradlew.bat :server:vanbanServer
```

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
.\gradlew.bat :client:vanbanRun
```

Trong IntelliJ có thể chạy trực tiếp `DocumentServerMain` và `DocumentClientMain`, với Project SDK và Gradle JVM là Java 17. Cổng TCP mặc định 9090. Có thể truyền `--args="127.0.0.1 9091"` cho cả hai task.

Chế độ demo tạo sẵn hai hồ sơ được duyệt cho `demo01`, `demo03`, có đơn vị và GVHD `demo_gv`. Mật khẩu chung `Demo@12345`. Các tài khoản `demo_ctsv` và `demo_admin` xử lý giấy tờ. Dữ liệu demo chỉ nằm trong bộ nhớ, mất khi tắt server.

## VB-01: mẫu và phiên bản

Sinh viên đăng nhập, chọn hồ sơ, bấm **Tạo phiên bản** để dùng mẫu đề cương: tiêu đề, mục tiêu, nội dung/tiến độ và kết quả dự kiến. Khi sửa đề cương, chọn phiên bản cũ rồi tạo phiên bản mới và dùng **Sao chép nội dung phiên bản đang chọn**. Số phiên bản tăng riêng theo loại văn bản trong hồ sơ. Nội dung phiên bản cũ không bị ghi đè.

Bảng liệt kê toàn bộ phiên bản; chọn từng dòng để xem nội dung, mã băm SHA-256, người tạo, chữ ký và lịch sử xử lý. Có thể in bằng **In văn bản**. Mỗi hồ sơ tối đa 100 phiên bản cho hai loại văn bản.

## VB-02: xác nhận đề cương ba bên

1. Sinh viên tạo đề cương ở trạng thái `NHAP`, chọn **Gửi ký** để chuyển `CHO_KY`, sau đó **Xác nhận ký**.
2. Đăng nhập `demo_ctsv`, chọn đúng hồ sơ và phiên bản, xác nhận ký với vai trò CTSV.
3. Đăng nhập `demo_gv`, chọn hồ sơ được phân công, xác nhận ký với vai trò người hướng dẫn.

Ba bên có thể ký theo thứ tự bất kỳ sau khi gửi ký. Chỉ khi có đủ `SINH_VIEN`, `CTSV`, `NGUOI_HUONG_DAN`, trạng thái mới là `DA_KY`. Server xác định vai trò từ phiên đăng nhập, kiểm tra chủ hồ sơ và GVHD được phân công, chặn ký trùng. Quản trị viên không được ký thay ba bên. Phiên bản mới bắt đầu lại từ `NHAP` với danh sách chữ ký rỗng; phiên bản cũ chỉ được xem/in.

Chữ ký trong phân hệ này là xác nhận bằng tài khoản đăng nhập, gắn với nội dung SHA-256 và thời gian server; không tích hợp chứng thư số, USB token hay dịch vụ ký số. **Đóng dấu** ghi nhận thao tác nghiệp vụ, người thực hiện và thời gian; không đóng dấu hình ảnh lên PDF.

## VB-03: giấy giới thiệu

CTSV hoặc quản trị viên chọn hồ sơ đã duyệt, có đơn vị thực tập, tạo giấy giới thiệu từ mẫu và nhập **Nơi nhận**. Quy trình:

`NHAP` → Gửi ký → `CHO_KY` → CTSV ký → `DA_KY` → Đóng dấu → `DA_DONG_DAU` → Phát hành → `DA_PHAT_HANH`.

Server ghi ngày phát hành theo thời gian xử lý. **Nhận lại** ghi ngày nhận lại theo dạng `yyyy-MM-dd`, từ ngày phát hành đến hôm nay. Chỉ nhận lại một lần. Vẫn có thể ghi nhận giấy đã phát hành thuộc phiên bản cũ sau khi tạo phiên bản kế tiếp. Nơi nhận, ngày phát, ngày nhận lại và lịch sử được hiển thị trong bảng/chi tiết.

## MySQL

Chạy script cấu trúc và dữ liệu mẫu hiện có, sau đó chạy thêm `database/vb_documents.sql` một lần bằng tài khoản quản trị database. Phân hệ sử dụng bảng mới `vb_document_state`, liên kết khóa ngoại với `ho_so_thuc_tap`; nội dung, các phiên bản, chữ ký và lịch sử lưu thành JSON trong cùng một bản ghi cho mỗi hồ sơ. Các bảng văn bản cũ chưa được nhập sang phân hệ Socket. Cấp `SELECT`, `INSERT`, `UPDATE` trên bảng mới cho tài khoản ứng dụng; tài khoản đó không cần quyền tạo bảng.

```powershell
$env:INTERNSHIP_MODE = 'mysql'
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap'
$env:DB_USER = 'thuctap_app'
$env:DB_PASSWORD = 'mat_khau_mysql'
.\gradlew.bat :server:vanbanServer
```

Client không cần cấu hình database. Server dùng tài khoản và phân công hồ sơ hiện có. Mọi lần cập nhật MySQL dùng transaction, khóa dòng hồ sơ bằng `SELECT ... FOR UPDATE` trước khi đọc/sửa/lưu JSON, tránh mất chữ ký khi nhiều bên ký đồng thời. Bản demo và MySQL dùng cùng quy tắc nghiệp vụ.

## Giao thức và cấu trúc mã

- `common/.../DocumentTypes.java`: mẫu, nội dung, phiên bản, chữ ký, lịch sử, phản hồi.
- `common/.../DocumentSocketClient.java`: timeout kết nối/đọc, gửi yêu cầu TCP, lọc đối tượng phản hồi.
- `server/.../DocumentSocketServer.java`: listener TCP, nhóm worker có giới hạn, đọc yêu cầu bằng dữ liệu nguyên thủy.
- `server/.../model/DocumentService.java`: kiểm tra phiên bản, quyền, chữ ký và chuyển trạng thái.
- `server/.../model/DocumentRepository.java`: demo và MySQL.
- `client/.../DocumentClientMain.java`: giao diện Swing, tác vụ mạng chạy bằng `SwingWorker`.

Mỗi kết nối xử lý một yêu cầu. Request là `int magic=0x56423031`, chuỗi lệnh, chuỗi token, `int số_trường`, các chuỗi tham số. Mỗi chuỗi là `int số_byte` rồi UTF-8. Lệnh tối đa 30 byte, token 100 byte, tối đa 8 tham số, mỗi tham số tối đa 200.000 byte. Response là `DocumentTypes.Reply` qua `ObjectOutputStream`; client kiểm tra lớp và giới hạn kích thước khi đọc. Các lệnh: `LOGIN`, `LOGOUT`, `DOSSIERS`, `TEMPLATES`, `VERSIONS`, `CREATE`, `SUBMIT`, `SIGN`, `STAMP`, `ISSUE`, `RECEIVE`.

Mặc định server bind loopback. Nếu chạy hai máy, truyền địa chỉ bind phù hợp cho server và địa chỉ máy server cho client, ví dụ `--args="0.0.0.0 9090"` ở server. TCP hiện không có TLS; dùng mạng tin cậy hoặc đường hầm bảo mật khi truyền thông tin đăng nhập.

## Kiểm thử

```powershell
.\gradlew.bat :server:vanbanSmoke
```

Bài kiểm thử mở cổng TCP ngẫu nhiên, kiểm tra đăng nhập/đăng xuất, phạm vi hồ sơ, quyền từng bên, phiên bản, ký đồng thời, không kế thừa chữ ký cũ, thứ tự đóng dấu/phát hành, ngày nhận lại, lỗi đầu vào và bảo toàn JSON dùng cho lưu MySQL. Không khởi động HTTP/RMI. Kiểm thử này dùng bộ nhớ; cần chạy thử MySQL với database thật để xác nhận cấu hình và quyền truy cập môi trường.
