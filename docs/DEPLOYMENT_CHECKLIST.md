# DEPLOYMENT CHECKLIST — QLDanhGiaQuaTrinhHocTap

Danh sách kiểm tra bắt buộc trước và trong khi triển khai lên Linux VPS.

---

## 1. Kiểm tra trước khi triển khai (Pre-Deployment)

- [x] **Không có secret/mật khẩu thật trong Git:** Đã kiểm tra `deployment/linux/server.env.example` và `config/client.properties.example` chỉ chứa placeholder (`CHANGE_ME_*`).
- [x] **Build độc lập Server & Client thành công:** Đã chạy `:server:installUnifiedServerDist` và `:client:installDist`.
- [x] **Systemd service chạy quyền tối thiểu:** `deployment/systemd/thuctap-server.service` cấu hình `User=thuctap`, `Group=thuctap`, `NoNewPrivileges=true`, `PrivateTmp=true`, `Restart=on-failure`.
- [x] **Log rotation:** `deployment/systemd/thuctap-logrotate` xoay vòng log hàng ngày, giữ 14 ngày, nén gzip.
- [x] **Firewall:** `deployment/firewall/ufw-rules.sh` chỉ mở `22/tcp` (SSH) và `9443/tcp` (Unified TLS Socket), chặn `3306/tcp` từ bên ngoài.
- [x] **Script Backup & Restore:** Đã có `deployment/backup/backup-mysql.sh` (`--single-transaction`, `gzip -t` kiểm tra toàn vẹn) và `deployment/backup/restore-mysql.sh`.
- [x] **Tài liệu hướng dẫn & Rollback:** Đã có `docs/VPS_DEPLOYMENT_GUIDE.md` đầy đủ quy trình cập nhật và rollback.

---

## 2. Các bước bắt buộc thực hiện trên VPS thật (Chưa thể tự chạy từ local)

- [ ] Cài đặt Java 17 và MySQL 8.0+ trên Linux VPS.
- [ ] Cấu hình MySQL `bind-address = 127.0.0.1` và chạy các script SQL trong `database/`.
- [ ] Tạo user MySQL `thuctap_app`@`127.0.0.1` chỉ với quyền `SELECT, INSERT, UPDATE`.
- [ ] Tạo `/etc/thuctap/keystore.p12` (Let's Encrypt hoặc CA nội bộ) và phân quyền `0600`.
- [ ] Copy `deployment/linux/server.env.example` → `/etc/thuctap/server.env`, thay đổi `DB_PASSWORD` và `TLS_KEYSTORE_PASSWORD` thật, phân quyền `0600`.
- [ ] Cài đặt `thuctap-server.service`, `thuctap-logrotate` và chạy `ufw-rules.sh`.
- [ ] Chạy thử `backup-mysql.sh` và kiểm tra khôi phục bằng `restore-mysql.sh` vào DB thử nghiệm.
- [ ] Cấu hình `config/client.properties` với `app.env=PRODUCTION`, `server.host=<domain-vps>`, `tls.enabled=true` và kiểm thử kết nối thực tế từ máy Client qua Internet.
