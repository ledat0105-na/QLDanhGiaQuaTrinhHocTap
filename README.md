# Quản lý thực tập sinh viên – Nhóm Mất phương hướng

Nhóm trưởng: **Lê Nguyễn Tiến Đạt**. Dự án dùng Java 17 và Gradle (Groovy DSL). Các mô-đun mẫu hiện có theo MVC; mô-đun học vụ có ứng dụng desktop Swing giao tiếp TCP socket.

| Thành viên | Mô-đun | Nhánh đề xuất | Phần việc |
|---|---|---|---|
| Trần Quốc Cường | hoc-vu | feature/hoc-vu | Tài khoản, phân quyền, đơn vị và sinh viên |
| Lê Nguyễn Tiến Đạt (nhóm trưởng) | dang-ky | feature/dang-ky | Đợt, xét điều kiện, đăng ký và phân công; tích hợp các mô-đun |
| Lê Nguyễn Hải | van-ban | feature/van-ban | Đề cương, ký xác nhận, đóng dấu và phát hành |
| Trương Văn Trà | theo-doi | feature/theo-doi | Tiến độ, chuyên cần, đánh giá, điểm và kết quả |

Mỗi người phụ trách mô-đun tương ứng trong `server/src/main/java/vn/quanlythuctap/modules/`. Các mô-đun mẫu còn lại dùng MVC; mô-đun học vụ chạy bằng TCP socket và ứng dụng desktop Swing. SQL MySQL 21 bảng ở `server/database/csdl_quan_ly_thuc_tap_sv.sql`.

## Chạy ở máy cá nhân

Cài JDK 17 và Gradle 8.14.x. Mở hai terminal trong thư mục `server`:

```sh
gradle runHocVuSocketServer
```

```sh
gradle runHocVuDesktopApp
```

Server lắng nghe TCP trên `127.0.0.1:5050`; có thể truyền cổng khác cho `HocVuSocketServer`. Giao thức là một đối tượng JSON trên mỗi dòng, phản hồi cũng là JSON một dòng. Thao tác hỗ trợ: `list`, `create`, `update`, `delete`; danh mục: `school-units`, `internship-units`, `accounts`, `roles`, `students`. Dữ liệu hiện giữ trong bộ nhớ và sẽ mất khi dừng server.

Trong IntelliJ IDEA có thể mở `server/build.gradle` dưới dạng Gradle project. Chạy kiểm thử bằng `gradle test`; trên Windows có thể dùng `gradlew.bat` sau khi tạo wrapper.
