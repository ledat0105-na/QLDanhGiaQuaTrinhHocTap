# Hướng dẫn nâng cấp CSDL cũ sang Flyway

Các file SQL rời trong thư mục `database/` (8 file gốc) đã được thay thế bởi chuỗi migration chính thức tại `server/src/main/resources/db/migration/` (`V1`..`V9`). 8 file gốc vẫn được giữ lại để tham khảo và **không bị xóa**.

## 1. Cài mới hoàn toàn (Production)
- Chạy Flyway với `spring.flyway.locations=classpath:db/migration` (mặc định).
- Flyway chạy lần lượt `V1`..`V9` (chỉ tạo bảng, **không** nạp dữ liệu demo hay mật khẩu `Demo@12345`).
- Dữ liệu demo (`db/demo/V100__demo_seed.sql`) chỉ được nạp khi bật tường minh profile `SPRING_PROFILES_ACTIVE=demo`.

## 2. Nâng cấp CSDL đã tạo sẵn bằng 8 file SQL cũ
Vì 8 file SQL cũ tương ứng đúng với `V1`..`V8`, khi chuyển sang Flyway:
1. Sao lưu CSDL trước khi chạy (`mysqldump --single-transaction ...`).
2. Bật baseline có kiểm soát **chỉ cho lần nâng cấp đầu tiên**:
   ```powershell
   $env:FLYWAY_BASELINE_ON_MIGRATE = "true"
   $env:FLYWAY_BASELINE_VERSION = "8"
   ```
3. Khởi động migration: Flyway sẽ đánh dấu CSDL hiện tại ở mốc `V8` (`flyway_schema_history`) mà không chạy lại `V1`..`V8`, sau đó tự động áp dụng `V9__session_store.sql` và các bản `V10+` về sau.
4. Sau khi `V9` hoàn tất, tắt lại `FLYWAY_BASELINE_ON_MIGRATE=false`.
