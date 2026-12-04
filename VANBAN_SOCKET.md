# VB-01, VB-02, VB-03 — Tích hợp trên TCP Socket Server trung tâm

Phân hệ Văn bản và Ký duyệt (`VB-01`, `VB-02`, `VB-03`) đã được hợp nhất hoàn toàn vào **TCP Socket Server trung tâm duy nhất** (`UnifiedSocketServer` + `SocketDispatcher`), không chạy server riêng và không dùng Spring Boot, HTTP/REST hay Java RMI.

## Chạy nhanh trong PowerShell / IntelliJ

Dùng JDK 17 (Gradle không chạy được với Java 8). Từ thư mục gốc dự án, chạy hai terminal:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
.\gradlew.bat :server:run
```

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
.\gradlew.bat :client:vanbanRun
```

Trong IntelliJ có thể chạy trực tiếp `SocketServerMain` và `DocumentClientMain`, với Project SDK và Gradle JVM là Java 17. Cổng TCP mặc định `9090`. Có thể truyền `--args="127.0.0.1 9090"` cho cả server và client.

Chế độ demo tạo sẵn dữ liệu mẫu trong bộ nhớ, mật khẩu chung `Demo@12345`. Dữ liệu demo mất khi tắt server.

## VB-01: mẫu và phiên bản

Sinh viên đăng nhập, chọn hồ sơ, bấm **Tạo phiên bản** để dùng mẫu đề cương: tiêu đề, mục tiêu, nội dung/tiến độ và kết quả dự kiến. Khi sửa đề cương, chọn phiên bản cũ rồi tạo phiên bản mới và dùng **Sao chép nội dung phiên bản đang chọn**. Số phiên bản tăng riêng theo loại văn bản trong hồ sơ. Nội dung phiên bản cũ không bị ghi đè.

Bảng liệt kê toàn bộ phiên bản; chọn từng dòng để xem nội dung, mã băm SHA-256, người tạo, chữ ký và lịch sử xử lý. Có thể in bằng **In văn bản**. Mỗi hồ sơ tối đa 100 phiên bản cho các loại văn bản.

## VB-02: xác nhận đề cương ba bên

1. Sinh viên tạo đề cương ở trạng thái `NHAP`, chọn **Gửi ký** để chuyển `CHO_KY`, sau đó **Xác nhận ký**.
2. Đăng nhập `demo_ctsv`, chọn đúng hồ sơ và phiên bản, xác nhận ký với vai trò CTSV.
3. Đăng nhập `demo_gv` / `demo_huongdan`, chọn hồ sơ được phân công, xác nhận ký với vai trò người hướng dẫn.

Ba bên có thể ký theo thứ tự bất kỳ sau khi gửi ký. Chỉ khi có đủ `SINH_VIEN`, `CTSV`, `NGUOI_HUONG_DAN`, trạng thái mới là `DA_KY`. Server xác định vai trò từ phiên đăng nhập (`InternshipTypes.Session`), kiểm tra chủ hồ sơ và GVHD được phân công, chặn ký trùng. Quản trị viên không được ký thay ba bên. Phiên bản mới bắt đầu lại từ `NHAP` với danh sách chữ ký rỗng; phiên bản cũ chỉ được xem/in.

## VB-03: giấy giới thiệu

Giáo vụ/CTSV chọn hồ sơ đã duyệt, có đơn vị thực tập, tạo giấy giới thiệu từ mẫu và nhập **Nơi nhận**. Quy trình:

`NHAP` → Gửi ký → `CHO_KY` → Ký duyệt → `DA_KY` → Kiểm tra hành chính (`CHECK_ADMIN`) → Đóng dấu → `DA_DONG_DAU` → Phát hành → `DA_PHAT_HANH`.

Server ghi ngày phát hành theo thời gian xử lý. **Nhận lại** ghi ngày nhận lại theo dạng `yyyy-MM-dd`, từ ngày phát hành đến hôm nay. Chỉ nhận lại một lần.

## MySQL

Chạy script cấu trúc và dữ liệu mẫu trong thư mục `database/`, bao gồm `database/vb_documents.sql`. Tất cả truy cập MySQL nằm ở Server trung tâm:

```powershell
$env:INTERNSHIP_MODE = 'mysql'
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap'
$env:DB_USER = 'thuctap_app'
$env:DB_PASSWORD = 'mat_khau_mysql'
.\gradlew.bat :server:run
```

Client không kết nối trực tiếp database. Mọi lần cập nhật MySQL dùng transaction, khóa dòng hồ sơ bằng `SELECT ... FOR UPDATE` trước khi đọc/sửa/lưu JSON, tránh mất chữ ký khi nhiều bên ký đồng thời.

## Giao thức thống nhất và cấu trúc mã

- `common/.../SocketProtocol.java`, `SocketRequest.java`, `SocketResponse.java`, `SocketClient.java`: giao thức đóng khung TCP thống nhất (`magic = 0x514C5454`, `version = 1`, `requestId`, giới hạn JSON 16 MB và binary 20 MB).
- `common/.../DocumentTypes.java`, `DocumentSocketClient.java`: DTO và client TCP cho VB-01..03 kết nối vào cổng trung tâm (`9090`).
- `server/.../UnifiedSocketServer.java`, `SocketDispatcher.java`, `SocketServerMain.java`: TCP Server trung tâm duy nhất sử dụng `java.net.ServerSocket`, pool worker giới hạn, xử lý đồng thời nhiều Client.
- `server/.../model/DocumentService.java`, `DocumentRepository.java`: nghiệp vụ và lưu trữ demo/MySQL.
- `client/.../DocumentClientMain.java`: giao diện Swing kết nối qua `java.net.Socket` tới server trung tâm.

Các lệnh văn bản trên giao thức thống nhất: `DOCUMENTS.LOGIN`, `DOCUMENTS.LOGOUT`, `DOCUMENTS.DOSSIERS`, `DOCUMENTS.TEMPLATES`, `DOCUMENTS.VERSIONS`, `DOCUMENTS.CREATE`, `DOCUMENTS.SUBMIT`, `DOCUMENTS.SIGN`, `DOCUMENTS.CHECK_ADMIN`, `DOCUMENTS.RETURN`, `DOCUMENTS.STAMP`, `DOCUMENTS.ISSUE`, `DOCUMENTS.RECEIVE` (và tương ứng qua `COMMAND` `/api/van-ban/...`).

## Kiểm thử

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
.\gradlew.bat :server:vanbanSmoke
```

Bài kiểm thử khởi chạy `UnifiedSocketServer` trên cổng TCP ngẫu nhiên, kiểm tra đăng nhập/đăng xuất, phạm vi hồ sơ, quyền từng bên, phiên bản, ký đồng thời, không kế thừa chữ ký cũ, thứ tự kiểm tra hành chính/đóng dấu/phát hành, ngày nhận lại, lỗi đầu vào và bảo toàn JSON dùng cho lưu MySQL.
