# Tăng cường bảo mật xác thực & mật khẩu (`upgrade/auth-hardening`)

Tài liệu này mô tả chi tiết các cơ chế bảo vệ tài khoản, mật khẩu, phiên hạn chế và khóa lũy tiến được bổ sung cho kênh **Swing + Unified Socket (`9443`)** cùng tầng dịch vụ/lưu trữ dùng chung trên nhánh `upgrade/auth-hardening`.

> **Nguyên tắc tương thích chế độ DEMO:** Khi chạy chế độ DEMO (`INTERNSHIP_MODE=demo`, `APP_ENV=DEVELOPMENT`/`TEST`, profile `demo`), toàn bộ các ràng buộc tự động mới (chính sách mật khẩu khi tạo/đặt lại tài khoản, ép đổi mật khẩu lần đầu, khóa lũy tiến) đều **TẮT mặc định** để kịch bản demo (`demo01`, `demo_pdt`, mật khẩu `Demo@12345`) chạy nguyên vẹn. Ở môi trường `APP_ENV=PRODUCTION` (với `INTERNSHIP_MODE=mysql`), các cơ chế này **BẬT mặc định** và có thể tùy chỉnh bằng biến môi trường.

---

## 1. Chính sách mật khẩu (`PasswordPolicy`)

Triển khai tập trung tại một lớp dùng chung: `vn.quanlythuctap.server.model.PasswordPolicy`.

| Quy tắc | Chi tiết |
|---|---|
| **Độ dài ký tự** | Tối thiểu **10 ký tự**, tối đa **64 ký tự**. |
| **Giới hạn byte UTF-8** | Kiểm tra chính xác số byte UTF-8 **≤ 72 byte** (tránh BCrypt cắt âm thầm ở byte thứ 72 với ký tự tiếng Việt có dấu / Unicode). Vượt 72 byte bị từ chối rõ ràng. |
| **Không ép quy tắc ký tự cứng nhắc** | Không bắt buộc "1 hoa + 1 số + 1 ký tự đặc biệt"; khuyến khích cụm mật khẩu dài (passphrase) dễ nhớ. |
| **Danh sách mật khẩu phổ biến** | Chặn danh sách đóng gói tại `server/src/main/resources/security/common-passwords.txt` (~235 mẫu phổ biến từ OWASP/SecLists/NCSC + mật khẩu yếu tiếng Việt, ghi nguồn tại [DEPENDENCIES.md](DEPENDENCIES.md)) và mọi biến thể chứa `Demo@12345`. |
| **Chặn mẫu lặp / tuần tự** | Từ chối chuỗi chỉ gồm ≤ 2 ký tự khác nhau (`aaaaaaaaaa`), mẫu lặp chu kỳ ngắn (`ababababab`, `123123123123`), và chuỗi tăng/giảm/phím bấm tuần tự ≥ 6 ký tự (`1234567890`, `9876543210`, `abcdefghij`, `qwertyuiop`). |
| **Chặn thông tin cá nhân** | Từ chối mật khẩu trùng hoặc chứa tên đăng nhập, địa chỉ email / phần trước `@`, hoặc họ tên (có chuẩn hóa bỏ dấu tiếng Việt). |
| **Chống dùng lại mật khẩu** | Từ chối trùng mật khẩu hiện tại và **5 mật khẩu gần nhất** lưu trong bảng `lich_su_mat_khau` (mặc định `PASSWORD_HISTORY_SIZE=5`). |
| **Thông báo lỗi** | Trả về lý do tiếng Việt rõ ràng, thân thiện (qua `SwingErrorMessages`), không lộ chi tiết nội bộ. |
| **Phạm vi áp dụng (kênh Socket)** | `AUTH_CHANGE_PASSWORD` (luôn áp dụng), `FORGOT_PASSWORD_RESET`, `ACCOUNT_CREATE`, `ACCOUNT_UPDATE`, `STUDENT_CREATE`, `STUDENT_UPDATE`, `AUTH_ADMIN_RESET_PASSWORD` (sinh mật khẩu tạm 16 ký tự ngẫu nhiên bằng `SecureRandom` đạt chuẩn `PasswordPolicy`). |

---

## 2. Ép đổi mật khẩu lần đầu, đổi mật khẩu an toàn, khóa lũy tiến & thông tin đăng nhập

### 2.1 Phiên hạn chế (Restricted Session) & Ép đổi mật khẩu
- Cột `tai_khoan.must_change_password` (migration `V10__auth_hardening.sql`, mặc định `0` — không ảnh hưởng tài khoản cũ).
- Cờ được bật khi:
  1. Quản trị viên tạo tài khoản mới (`ACCOUNT_CREATE`, `STUDENT_CREATE`) khi `FORCE_PASSWORD_CHANGE_ENABLED=true`.
  2. Quản trị viên đặt lại mật khẩu (`AUTH_ADMIN_RESET_PASSWORD`, chỉ `QUAN_TRI`): sinh mật khẩu tạm ngẫu nhiên 16 ký tự qua `SecureRandom`, trả về **MỘT LẦN** (`shownOnce=true`, không cache idempotency, không ghi log/audit), thu hồi toàn bộ phiên cũ và bật `must_change_password=1`.
  3. Tài khoản còn dùng `Demo@12345` khi `APP_ENV=PRODUCTION` và `FORCE_PASSWORD_CHANGE_ENABLED=true`.
  4. Mật khẩu vượt tuổi tối đa `PASSWORD_MAX_AGE_DAYS > 0`.
- Khi đăng nhập với cờ bật, server đánh dấu token là **phiên HẠN CHẾ** (`restrictedSession=true`):
  - **Chỉ cho phép** 2 action: `AUTH_CHANGE_PASSWORD` và `LOGOUT`.
  - Mọi action khác (`DOSSIERS`, `ME`, `ROUNDS`, `WF_*`, `TRACKING_*`...) bị từ chối rõ ràng với `ErrorCode.FORBIDDEN`.
  - Trên Swing (`ClientController` + `ChangePasswordDialog`), hệ thống tự mở hộp thoại **Bắt buộc đổi mật khẩu** và chặn vào cửa sổ chính cho tới khi đổi xong (hủy sẽ tự động đăng xuất).
  - Sau khi `AUTH_CHANGE_PASSWORD` thành công: phiên hiện tại được nâng cấp thành **phiên đầy đủ**, đồng thời **thu hồi mọi phiên khác** của tài khoản đó (`SessionStore.revokeOtherSessions`).

### 2.2 Đổi mật khẩu an toàn (`AUTH_CHANGE_PASSWORD`)
- Yêu cầu xác thực mật khẩu hiện tại bằng BCrypt constant-time (`Passwords.matches`).
- Có bộ giới hạn tần suất riêng (`CHANGE_PASSWORD_MAX_ATTEMPTS`, mặc định `5` lần / `300s`).
- Lưu băm mật khẩu cũ vào `lich_su_mat_khau`, cắt gọn giữ tối đa `PASSWORD_HISTORY_SIZE` (mặc định `5`).
- Thu hồi toàn bộ phiên khác của tài khoản, giữ phiên hiện tại.
- Ghi audit event (`AUTH_CHANGE_PASSWORD`: ai, thời điểm, IP; **tuyệt đối không ghi mật khẩu**).

### 2.3 Khóa lũy tiến theo cặp `(IP, username)` & Mở khóa quản trị
- Giữ nguyên khóa theo cặp `(remoteIp, username)` — **không bao giờ** khóa theo `username` đơn thuần nên kẻ tấn công từ IP A không thể khóa người dùng thật ở IP B.
- Khi `PROGRESSIVE_LOCKOUT_ENABLED=true`, thời gian khóa tăng lũy tiến theo công thức `min(LOCKOUT_BASE_SECONDS * LOCKOUT_MULTIPLIER^(level-1), LOCKOUT_MAX_SECONDS)` (mặc định: `60s → 120s → 240s → ... → trần 3600s`).
- Action chỉ dành cho `QUAN_TRI`:
  - `AUTH_LOCKED_LIST`: liệt kê các cặp `(username, remoteIp)` đang bị khóa kèm số lần sai, cấp khóa và số giây còn lại.
  - `AUTH_UNLOCK_ACCOUNT`: mở khóa một cặp `(username, remoteIp)` (hoặc mọi IP của `username`), có ghi audit log.
- Thông báo lỗi đăng nhập luôn trung tính (`"Thông tin đăng nhập không hợp lệ."`), sử dụng băm BCrypt giả (`absentAccountHash`, cost 12) cho tài khoản không tồn tại để cân bằng thời gian xử lý.

### 2.4 Thông tin đăng nhập (`AUTH_LOGIN_INFO` & payload `LOGIN`)
- Lưu `last_login_at`, `last_login_ip`, `failed_since_last_login` trên `tai_khoan`.
- Khi đăng nhập thành công, server trả về ảnh chụp lần đăng nhập thành công **trước đó** cùng số lần đăng nhập sai phát sinh kể từ đó để chủ tài khoản tự phát hiện truy cập bất thường (hiển thị ngay trên thanh tiêu đề của `InternshipView`).
- `AUTH_LOGIN_INFO` chỉ trả về dữ liệu của chính phiên đang gọi, không nhận tham số `accountId` từ client và không lộ thông tin tài khoản khác.

### 2.5 Bảo mật phía Swing client
- `ChangePasswordDialog` chỉ dùng `JPasswordField` + `char[]`, xóa trắng mọi mảng `char[]` trong khối `finally` (`Arrays.fill(..., '\0')`) và xóa nội dung ô nhập ngay sau khi hoàn tất/đóng hộp thoại; không in mật khẩu ra console/log và không lưu mật khẩu xuống đĩa.
- `AccountManagementWindow` hiển thị nút **Đặt lại mật khẩu** (mở hộp thoại hiển thị mật khẩu tạm một lần có nút sao chép) và tab **Tài khoản bị khóa** (xem & mở khóa) **chỉ khi** tài khoản có vai trò `QUAN_TRI`.

---

## 3. Biến môi trường cấu hình

Tất cả biến dưới đây đều đọc được từ biến môi trường (ưu tiên system property chữ thường chấm nối tương ứng nếu có).

| Biến môi trường | Mặc định DEMO (`INTERNSHIP_MODE=demo` hoặc `APP_ENV!=PRODUCTION`) | Khuyến nghị PRODUCTION (`APP_ENV=PRODUCTION`, `INTERNSHIP_MODE=mysql`) | Ý nghĩa |
|---|---|---|---|
| `AUTH_HARDENING_ENABLED` | `false` | `true` | Công tắc tổng mặc định cho các cờ bên dưới |
| `PASSWORD_POLICY_ENABLED` | `false` | `true` | Áp dụng `PasswordPolicy` cho `ACCOUNT_CREATE`/`UPDATE`, `STUDENT_CREATE`/`UPDATE`, `FORGOT_PASSWORD_RESET` *(lưu ý: `AUTH_CHANGE_PASSWORD` luôn kiểm tra `PasswordPolicy`)* |
| `FORCE_PASSWORD_CHANGE_ENABLED` | `false` | `true` | Ép đổi mật khẩu lần đầu cho tài khoản quản trị mới tạo, tài khoản còn `Demo@12345` ở production, và mật khẩu hết hạn |
| `PASSWORD_HISTORY_SIZE` | `5` | `5` | Số lượng băm mật khẩu gần nhất không cho dùng lại (`0..20`) |
| `PASSWORD_MAX_AGE_DAYS` | `0` *(tắt)* | `0` *(hoặc `90`/`180` tùy chính sách trường)* | Hạn dùng mật khẩu theo ngày; `0` = không giới hạn thời gian |
| `PROGRESSIVE_LOCKOUT_ENABLED` | `false` | `true` | Bật tăng thời gian khóa lũy tiến cho các đợt sai liên tiếp |
| `LOCKOUT_MAX_FAILURES` | `5` | `5` | Số lần sai liên tiếp trong cửa sổ trước khi khóa |
| `LOCKOUT_WINDOW_SECONDS` | `300` | `300` | Cửa sổ trượt đếm số lần đăng nhập sai (giây) |
| `LOCKOUT_BASE_SECONDS` | `300` *(cố định khi tắt lũy tiến)* | `60` | Thời gian khóa cấp 1 khi bật khóa lũy tiến (giây) |
| `LOCKOUT_MULTIPLIER` | `1` | `2` | Hệ số nhân mỗi lần tái phạm khóa (`1..10`) |
| `LOCKOUT_MAX_SECONDS` | `300` | `3600` | Trần thời gian khóa tối đa (giây) |
| `CHANGE_PASSWORD_MAX_ATTEMPTS` | `5` | `5` | Số lần nhập sai mật khẩu hiện tại tối đa khi đổi mật khẩu |
| `CHANGE_PASSWORD_WINDOW_SECONDS` | `300` | `300` | Cửa sổ đếm số lần sai mật khẩu hiện tại (giây) |
| `CHANGE_PASSWORD_LOCKOUT_SECONDS` | `300` | `300` | Thời gian tạm khóa thao tác `AUTH_CHANGE_PASSWORD` khi sai quá ngưỡng (giây) |
| `REST_HTTP_GUARD_MODE` | *(chỉ áp dụng ở `PRODUCTION`)* | `FAIL` *(hoặc `WARN` nếu chấp nhận rủi ro)* | `ProductionSafetyGuard`: từ chối khởi động (`FAIL`) hoặc cảnh báo lớn (`WARN`) nếu bật cổng HTTP REST (`8080`) ở `PRODUCTION` |
| `GLOBAL_USERNAME_SLOWDOWN_ENABLED` | `false` | `true` | Bật làm chậm lũy tiến + cảnh báo audit khi 1 username bị thử sai từ nhiều IP khác nhau (KHÔNG khóa cứng) |
| `GLOBAL_USERNAME_WINDOW_SECONDS` | `300` | `300` | Cửa sổ trượt theo dõi tấn công phân tán nhiều IP (giây) |
| `GLOBAL_USERNAME_DISTINCT_IPS` | `3` | `3` | Số IP nguồn khác nhau tối thiểu để kích hoạt làm chậm |
| `GLOBAL_USERNAME_FAILURES_THRESHOLD` | `6` | `6` | Tổng số lần sai tối thiểu trong cửa sổ để kích hoạt làm chậm |
| `GLOBAL_USERNAME_BASE_DELAY_MS` | `500` | `500` | Độ trễ khởi điểm (ms) khi vượt ngưỡng phân tán |
| `GLOBAL_USERNAME_DELAY_MULTIPLIER` | `2` | `2` | Hệ số nhân lũy tiến của độ trễ |
| `GLOBAL_USERNAME_MAX_DELAY_MS` | `5000` | `5000` | Trần độ trễ tối đa (ms) để người dùng thật vẫn đăng nhập được |
| `PASSWORD_BLOCKLIST_PATH` | *(trống — dùng tệp nhỏ mặc định)* | Đường dẫn tệp danh sách lớn ngoài repo (tùy chọn) | Nạp thêm danh sách mật khẩu phổ biến bên ngoài (UTF-8, mỗi dòng 1 mục, tối đa 500.000 mục, gộp cùng danh sách mặc định) |
| `ADMIN_RECOVERY_LOG` | `logs/admin-recovery.log` | `/app/logs/admin-recovery.log` | Đường dẫn tệp nhật ký kiểm toán JSON cho công cụ phục hồi quản trị cục bộ |

---

## 4. Hướng dẫn nâng cấp cơ sở dữ liệu (Migration `V10`)

- Migration mới: `server/src/main/resources/db/migration/V10__auth_hardening.sql` (không chỉnh sửa `V1`–`V9`).
- Thay đổi schema an toàn ngược (additive-only):
  - Thêm 5 cột vào `tai_khoan`: `must_change_password TINYINT(1) NOT NULL DEFAULT 0`, `password_changed_at DATETIME NULL`, `last_login_at DATETIME NULL`, `last_login_ip VARCHAR(64) NULL`, `failed_since_last_login INT NOT NULL DEFAULT 0`.
  - Tạo bảng `lich_su_mat_khau` (`id_lich_su_mk`, `id_tai_khoan`, `mat_khau_bam`, `tao_luc`, khóa ngoại `ON DELETE CASCADE` tới `tai_khoan`).
- Cách nâng cấp trên môi trường đang chạy:
  1. Sao lưu CSDL bằng `scripts/backup-mysql.ps1` (hoặc `mysqldump --single-transaction`).
  2. Triển khai bản build mới với `FLYWAY_ENABLED=true` (mặc định). Flyway sẽ tự nhận diện và áp dụng duy nhất `V10__auth_hardening.sql` (tài khoản cũ giữ `must_change_password = 0`).
  3. Kiểm tra nhật ký khởi động có dòng áp dụng `V10` thành công và chạy healthcheck TLS `9443`.
  4. Đối với triển khai production mới hoặc chuẩn hóa mật khẩu cũ: thiết lập `APP_ENV=PRODUCTION`, `INTERNSHIP_MODE=mysql`, `TLS_ENABLED=true` (các biến hardening tự động bật mặc định).

---

## 5. Khoảng hở REST (kết quả đo thật — chưa sửa `@RestController`)

Theo giới hạn phạm vi của nhánh `upgrade/auth-hardening`, mọi `@RestController` hiện có (`AuthApiController`, `AcademicManagementController`...) và giao diện web tĩnh (`server/src/main/resources/static/**`) **không** bị chỉnh sửa. Nhóm đã viết bài kiểm thử đo đạc trực tiếp [RestAuthHardeningGapTest.java](../server/src/test/java/vn/quanlythuctap/server/RestAuthHardeningGapTest.java) gọi thẳng `AuthApiController` và `AcademicManagementController` (MockMvc) song song với `RequestDispatcher` (`9443`) để đo kết quả thật:

| Kịch bản kiểm thử | Hành vi Socket `9443` | Kết quả đo thật trên REST (`8080`) | Kết luận | Mức độ rủi ro nếu mở REST ở production |
|---|---|---|---|---|
| **(a) Tài khoản đang bật `must_change_password = true`** (sau khi quản trị đặt lại mật khẩu tạm) | Đăng nhập nhận `restrictedSession=true`; gọi `DOSSIERS` bị chặn (`FORBIDDEN`) | `POST /api/auth/login` trả **HTTP `200`** (cấp token + cookie `QLTT_SESSION` đầy đủ); `GET /api/auth/me` trả **HTTP `200`** và gọi nghiệp vụ `dossiers(token)` thành công | **BỊ VÒNG QUA (KHÔNG CHẶN)** | **CAO** — tài khoản bị ép đổi mật khẩu hoặc mới đặt lại mật khẩu tạm có thể truy cập toàn bộ dữ liệu nghiệp vụ qua REST mà không đổi mật khẩu |
| **(a2) Đổi mật khẩu & Quên mật khẩu trên REST** | Có `AUTH_CHANGE_PASSWORD` & `FORGOT_PASSWORD_*` qua Socket `9443` | `POST /api/auth/change-password` và `POST /api/auth/forgot-password` không có handler (`NoHandlerFoundException`, HTTP `404`/`500`) | **KHÔNG TỒN TẠI TRÊN REST** | **TRUNG BÌNH** — người dùng web không có luồng tự đổi/đặt lại mật khẩu an toàn |
| **(b) Mật khẩu yếu khi tạo/cập nhật tài khoản** (`Demo@12345`, `password123`, `aaaaaaaaaa`, `1234567890`, trùng `username`, dài 9 ký tự `<10`) | `ACCOUNT_CREATE` từ chối **6/6** (`VALIDATION_ERROR`) | `POST /api/hoc-vu/tai-khoan` trả **HTTP `200`** chấp nhận **6/6** mẫu yếu và không bật `must_change_password` *(chỉ chặn `<8` ký tự và `>72` byte UTF-8 với HTTP `400` nhờ `Passwords.validate` cũ)* | **BỊ VÒNG QUA 6/6 MẪU YẾU** | **CAO** — tạo/đặt mật khẩu mặc định `Demo@12345`, mật khẩu phổ biến hoặc trùng tên đăng nhập qua REST vượt qua hoàn toàn `PasswordPolicy` |
| **(c) Tài khoản đang bị khóa lũy tiến ở Socket (`198.51.100.77`)** | Socket trả `RATE_LIMITED` (khóa lũy tiến 60s → 120s → ...) | `POST /api/auth/login` từ **cùng IP `198.51.100.77`** trả **HTTP `200`** (đăng nhập thành công vì REST dùng `LoginRateLimiter` riêng biệt trong `ThucTapApplication`) | **BỊ VÒNG QUA KÊNH KHÓA SOCKET** | **CAO** — kẻ tấn công bị khóa ở cổng `9443` có thể chuyển sang dò mật khẩu ở cổng `8080` với bộ đếm tách biệt |
| **(c2) Tự khóa của chính REST** | Khóa lũy tiến có trần + mở khóa qua `AUTH_LOCKED_LIST`/`AUTH_UNLOCK_ACCOUNT` | REST có khóa cố định **5 phút** (`HTTP 429` sau 5 lần sai cùng IP), nhưng tái phạm lần 2 vẫn chỉ khóa **300 giây cố định** (không lũy tiến, không đồng bộ màn quản trị `AccountManagementWindow`) | **CHẶN MỘT PHẦN (KHÔNG LŨY TIẾN)** | **TRUNG BÌNH** — tốc độ dò mật khẩu qua REST không bị kìm hãm lũy tiến và quản trị không giám sát được |

### Khuyến nghị triển khai bắt buộc ở Production
1. **Tắt hoàn toàn cổng HTTP REST (`8080`) ở môi trường PRODUCTION** — chỉ chạy `UnifiedServerMain` (cổng TLS `9443`) như cấu hình mặc định trong `docker-compose.yml` (`ports: 9443:9443`, không chạy Spring Boot Tomcat).
2. **`ProductionSafetyGuard`** (Mục 2) mặc định **từ chối khởi động (fail-closed)** nếu phát hiện `APP_ENV=PRODUCTION` mà cổng HTTP/REST còn bật, trừ khi quản trị cấu hình tường minh chế độ cảnh báo (`REST_HTTP_GUARD_MODE=WARN`).
3. Nếu về sau cần mở lại kênh web ở production, cần một PR riêng cho nhóm web nối lại trực tiếp `AuthHardeningService`, `PasswordPolicy`, bộ lọc phiên hạn chế và `LoginRateLimiter` dùng chung từ tầng `server/model`.

---

## 6. Bảo vệ tấn công phân tán nhiều IP & Kết quả đo độ chênh thời gian phản hồi

### 6.1 Làm chậm lũy tiến theo `username` toàn cục (`DistributedUsernameGuard`)
- Không khóa cứng tài khoản theo `username` đơn thuần (tránh kẻ tấn công khóa chết người dùng thật).
- Khi cùng một `username` nhận nhiều lần đăng nhập sai từ ≥ `GLOBAL_USERNAME_DISTINCT_IPS` (mặc định `3`) IP khác nhau và ≥ `GLOBAL_USERNAME_FAILURES_THRESHOLD` (mặc định `6`) lần trong cửa sổ `GLOBAL_USERNAME_WINDOW_SECONDS` (`300s`):
  - Áp dụng độ trễ lũy tiến `min(base * mult^level, max)` (`500ms → 1000ms → 2000ms → 4000ms → 5000ms`) **trước** khi giữ lượt BCrypt.
  - Ghi sự kiện cảnh báo kiểm toán `DISTRIBUTED_LOGIN_ATTACK_WARN` (kèm `username`, `distinctIps`, `failures`, `delayMs`).
  - **Không làm lộ tài khoản tồn tại:** bộ đếm, độ trễ và thông báo lỗi trung tính (`"Thông tin đăng nhập không hợp lệ."`) áp dụng y hệt cho cả tài khoản tồn tại lẫn không tồn tại.
  - **Không khóa chết người dùng thật:** người dùng nhập đúng mật khẩu từ IP sạch vẫn đăng nhập thành công (chỉ chậm hơn trong khoảng trễ có trần).

### 6.2 Kết quả đo thật độ chênh thời gian qua TCP Unified Socket (`LoginTimingParitySocketTest`)
Đo trực tiếp qua `UnifiedSocketServer` + `UnifiedSocketClient` (`127.0.0.1`, BCrypt cost `12`, 3 cặp làm nóng + `n = 12` cặp đo xen kẽ):

| Trường hợp | Min | Median | Mean | P95 | Thông báo lỗi |
|---|---:|---:|---:|---:|---|
| Đúng tên đăng nhập, sai mật khẩu (`demo01`) | `299.1 ms` | **`318.5 ms`** | `321.4 ms` | `363.9 ms` | `"Thông tin đăng nhập không hợp lệ."` |
| Tên đăng nhập không tồn tại (`ghost_user_timing_*`) | `294.6 ms` | **`316.1 ms`** | `317.6 ms` | `350.7 ms` | `"Thông tin đăng nhập không hợp lệ."` |

- **Độ chênh tuyệt đối median:** **`2.4 ms`** (ngưỡng cấu hình mặc định `timing.parity.max.diff.ms <= 80.0 ms`).
- **Tỷ số median:** **`1.01x`** (ngưỡng cấu hình mặc định `timing.parity.max.ratio <= 1.50x`).
- Cả hai nhánh đều chạy đầy đủ BCrypt cost `12` (`>= 30 ms`), không tồn tại điểm rò rỉ thời gian (timing oracle).

---

## 7. Hướng dẫn phục hồi quản trị khẩn cấp trên máy chủ (Local-Only Admin Recovery)

Công cụ `vn.quanlythuctap.server.AdminRecoveryMain` (kèm wrapper [scripts/admin-recovery.ps1](../scripts/admin-recovery.ps1) cho Windows và [scripts/admin-recovery.sh](../scripts/admin-recovery.sh) cho Linux/Docker) **chỉ chạy trực tiếp trên máy chủ có quyền truy cập CSDL**, **tuyệt đối không mở qua mạng/socket/HTTP**.

### Phạm vi & kiểm soát an toàn
- **Chỉ cho phép** tác động lên tài khoản có vai trò `QUAN_TRI` (tự động từ chối mọi vai trò khác).
- **Bắt buộc** truyền lý do vận hành `--reason` (≥ 5 ký tự) để ghi vào tệp nhật ký kiểm toán JSON `ADMIN_RECOVERY_LOG` (mặc định `logs/admin-recovery.log`, chứa thời gian, tài khoản OS thực thi, hostname, trạng thái cũ/mới và lý do — **không bao giờ ghi mật khẩu**).
- Mở khóa `trang_thai = 'HOAT_DONG'`, tắt `must_change_password = 0`, cập nhật `password_changed_at = NOW()`, đặt lại `failed_since_last_login = 0` và thu hồi toàn bộ phiên cũ trong `phien_dang_nhap`.
- Tùy chọn `--reset-password=true` sinh mật khẩu khẩn cấp ngẫu nhiên 16 ký tự (in **một lần** ra `stdout`, không ghi log).

### Cách chạy trên Docker Compose (Production)
```bash
# 1. Mở khóa & gỡ kẹt ép đổi mật khẩu cho tài khoản QUAN_TRI (giữ mật khẩu hiện tại)
docker compose exec app sh -c 'java -cp "/app/server.jar:/app/libs/*" \
  vn.quanlythuctap.server.AdminRecoveryMain \
  --username=admin_prod \
  --reason="Mo khoa quan tri bi ket ep doi mat khau" \
  --audit-log=/app/logs/admin-recovery.log'

# 2. Nếu quên mật khẩu quản trị: thêm --reset-password=true (in 1 lần ra màn hình)
docker compose exec app sh -c 'java -cp "/app/server.jar:/app/libs/*" \
  vn.quanlythuctap.server.AdminRecoveryMain \
  --username=admin_prod \
  --reason="Cap mat khau khan cap cho quan tri" \
  --reset-password=true \
  --audit-log=/app/logs/admin-recovery.log'

# 3. Nếu IP vận hành còn đang bị khóa tạm trong RAM của tiến trình socket, khởi động lại container app:
docker compose restart app
```

### Cách chạy trên máy chủ Windows (PowerShell)
```powershell
$env:DB_URL = "jdbc:mysql://127.0.0.1:3306/ql_thuctap?sslMode=REQUIRED"
$env:DB_USER = "qltt_app"
$env:DB_PASSWORD = "<mat_khau_db>"
.\scripts\admin-recovery.ps1 -Username "admin_prod" -Reason "Mo khoa quan tri ket ep doi mat khau"
# Thêm -ResetPassword nếu cần cấp mật khẩu khẩn cấp một lần
```
