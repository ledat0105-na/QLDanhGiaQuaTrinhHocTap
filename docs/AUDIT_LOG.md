# Nhật ký thao tác hệ thống (Audit Log — chỉ Quản trị viên)

- **Action socket `9443`:** `AUDIT_LOG_LIST` (`actor`, `category`, `fromDate`, `toDate`, `page`, `pageSize` tối đa 100).
- **Nguồn dữ liệu:** đọc trực tiếp từ bảng `lich_su_xu_ly` JOIN `tai_khoan` khi chạy MySQL (không cần đổi bảng cũ) và từ `MonitoringEngine.recentEvents()` trong chế độ demo.
- **Phân quyền & Bảo mật:** chỉ `QUAN_TRI` được truy cập; toàn bộ giá trị `password`/`mat_khau`/`token`/`secret`/`otp`/`Bearer` được che thành `***` trước khi trả về client.
- **Giao diện Swing:** [AuditLogWindow.java](../client/src/main/java/vn/quanlythuctap/client/AuditLogWindow.java) (lọc theo người/loại/ngày và phân trang).
- **Kiểm thử:** [AuditLogServiceTest.java](../server/src/test/java/vn/quanlythuctap/server/monitoring/AuditLogServiceTest.java) (Demo + MySQL 8.0.40 thật).
