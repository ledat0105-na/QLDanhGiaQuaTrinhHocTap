# Danh sách thư viện bổ sung (`docs/DEPENDENCIES.md`)

Tất cả thư viện bổ sung trên nhánh `upgrade/quality` đều là bản phát hành ổn định, ghim phiên bản cụ thể và dùng giấy phép mã nguồn mở được phép (Apache-2.0 / MIT / BSD / LGPL-3.0 / MPL-2.0).

| Thư viện (Maven coordinates) | Phiên bản | Giấy phép | Phạm vi | Lý do sử dụng |
|---|---:|---|---|---|
| `com.github.librepdf:openpdf` | `2.0.3` | LGPL-3.0 / MPL-2.0 | `implementation` (`:server`) | Xuất báo cáo PDF (bảng điểm, danh sách hồ sơ, biên bản bàn giao) hỗ trợ Unicode tiếng Việt |
| `com.github.librepdf:openpdf-fonts-extra` | `2.0.3` | Liberation / SIL OFL | `implementation` (`:server`) | Nhúng font TrueType Unicode (`LiberationSans`) trực tiếp vào PDF, hiển thị chuẩn tiếng Việt có dấu trên cả Windows & Linux Docker |
| `org.apache.poi:poi-ooxml` | `5.3.0` | Apache-2.0 | `implementation` (`:server`) | Xuất báo cáo Excel (`.xlsx`) và nhập hàng loạt danh sách sinh viên/điểm; nhánh 5.x đang được hỗ trợ, đã vá CVE-2022-26336 & CVE-2019-12415, không có lỗ hổng XXE/zip-bomb chưa vá đã biết (kết hợp `ZipSecureFile` + SAXParser tắt DOCTYPE/XXE) |
| `com.icegreen:greenmail-junit5` | `2.0.1` | Apache-2.0 | `testImplementation` (`:server`) | Máy chủ SMTP giả trong bộ test để kiểm thử thông báo email bất đồng bộ mà không gửi email thật |
| `org.testcontainers:junit-jupiter` / `mysql` | `1.21.4` | MIT | `testImplementation` (`:server`) | Chạy kiểm thử tích hợp, contract test và backup/restore trên MySQL 8.0.40 thật |

| `com.zaxxer:HikariCP` | `5.1.0` | Apache-2.0 | `implementation` (`:server`) | JDBC connection pool cho MySQL 8 (tái sử dụng kết nối SSL, `maximumPoolSize=32`, `connectionTimeout=5s`, `maxLifetime=30m`, `leakDetectionThreshold=15s`) |

## Tài nguyên dữ liệu đóng gói nội bộ & tùy chọn ngoài repo (nhánh `upgrade/auth-hardening`)

| Tài nguyên | Nguồn gốc | Giấy phép | Phạm vi | Lý do sử dụng |
|---|---|---|---|---|
| `server/src/main/resources/security/common-passwords.txt` *(mặc định đóng gói trong repo)* | Danh sách rút gọn (~235 mục) biên tập từ OWASP Authentication Cheat Sheet / SecLists (`10-million-password-list-top-1000.txt`, Daniel Miessler), NCSC Top Passwords, kết hợp mật khẩu yếu tiếng Việt và `Demo@12345` | MIT (SecLists) / Open Government Licence v3.0 (NCSC) | `resources` (`:server`) | Danh sách chặn mật khẩu phổ biến mặc định trong `PasswordPolicy` |
| Tệp danh sách lớn bên ngoài (`PASSWORD_BLOCKLIST_PATH` / `-Dpassword.blocklist.path`, **không** nhúng vào repo) | Tùy chọn do vận hành gắn ngoài repo (ví dụ: SecLists `10-million-password-list-top-100000.txt` — MIT; hoặc danh sách rút trích offline từ Have I Been Pwned — CC BY 4.0; hoặc danh sách nội bộ của nhà trường). Không nhúng tệp lớn / tệp không rõ giấy phép vào Git repo | Phụ thuộc nguồn do đơn vị vận hành tự chọn & xác minh (khuyến nghị MIT / CC BY 4.0 / OGL v3.0) | Runtime ngoài repo (gộp cùng danh sách mặc định, tối đa 500.000 mục, định dạng UTF-8 mỗi dòng 1 mật khẩu) | Mở rộng tập chặn mật khẩu rò rỉ quy mô lớn ở môi trường production mà không phình kích thước repo hay vi phạm bản quyền |
