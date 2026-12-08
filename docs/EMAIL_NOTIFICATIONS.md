# Thông báo Email bất đồng bộ (`AsyncEmailNotificationService`)

- **Tắt mặc định:** `EMAIL_NOTIFICATIONS_ENABLED=false`. Chỉ hoạt động khi cấu hình `EMAIL_NOTIFICATIONS_ENABLED=true` cùng `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM`.
- **Hàng đợi bất đồng bộ có thử lại giới hạn:** dùng `ArrayBlockingQueue(1024)` + luồng nền riêng, tối đa `3` lần thử lại có backoff, tuyệt đối không chặn luồng socket.
- **Quyền tắt nhận của người dùng:** hỗ trợ action socket `EMAIL_PREF_GET` và `EMAIL_PREF_SET` (`{"optOut": true|false}`) để từng tài khoản tự bật/tắt nhận email.
- **Bảo mật log:** địa chỉ email luôn được che qua `maskEmail(...)` (`u***@domain`) trước khi ghi log lỗi.
- **Kiểm thử:** [AsyncEmailNotificationServiceTest.java](../server/src/test/java/vn/quanlythuctap/server/notification/AsyncEmailNotificationServiceTest.java) dùng máy chủ SMTP giả **GreenMail** (`com.icegreen:greenmail-junit5:2.0.1`), không gửi email thật.
