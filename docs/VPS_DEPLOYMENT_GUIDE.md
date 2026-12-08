# Hướng dẫn triển khai Linux VPS — QLDanhGiaQuaTrinhHocTap

> **Lưu ý:** Tài liệu này cung cấp quy trình và script chuẩn bị triển khai lên Linux VPS (Ubuntu 22.04/24.04 LTS). Hệ thống chưa tự động triển khai lên Internet khi chưa có thông tin máy chủ thực tế.

---

## 1. Kiến trúc triển khai Production

```text
[Client Swing (Máy SV/GV/PĐT)]
        │  TCP + TLS 1.3 (Cổng 9443)
        ▼
[Linux VPS Firewall (UFW: mở 22, 9443; chặn 3306)]
        │
        ▼
[Systemd Service: thuctap-server.service (UnifiedServerMain, headless=true)]
        │  JDBC nội bộ (127.0.0.1:3306)
        ▼
[MySQL 8.0+ (bind-address = 127.0.0.1)]
```

---

## 2. Build độc lập Server và Client

- **Build Server độc lập:**
  ```bash
  ./gradlew :server:installUnifiedServerDist
  ```
  Kết quả nằm tại `server/build/install/unified-server/lib/`.

- **Build Client độc lập (phát hành cho người dùng cuối):**
  ```bash
  ./gradlew :client:installDist
  ```
  Kết quả nằm tại `client/build/install/client/`. Copy `config/client.properties.example` thành `config/client.properties` và điền domain/IP VPS.

---

## 3. Cài đặt trên Linux VPS

### 3.1. Tạo user hệ thống và thư mục
```bash
sudo useradd --system --no-create-home --shell /usr/sbin/nologin thuctap
sudo mkdir -p /opt/thuctap/lib /etc/thuctap /var/log/thuctap /var/backups/thuctap
sudo chown -R thuctap:thuctap /opt/thuctap /var/log/thuctap /var/backups/thuctap
```

### 3.2. Cấu hình MySQL nội bộ
1. Trong `/etc/mysql/mysql.conf.d/mysqld.cnf`, đảm bảo:
   ```ini
   bind-address = 127.0.0.1
   ```
2. Khởi tạo schema từ `database/csdl_quan_ly_thuc_tap_sv.sql` và các script bổ sung (`lop_hoc_phan.sql`, `nhap_diem.sql`, `duyet_cong_bo.sql`, `vb_documents.sql`).
3. Tạo user `thuctap_app`@`127.0.0.1` với quyền tối thiểu `SELECT, INSERT, UPDATE` trên `quan_ly_thuc_tap`.

### 3.3. Cấu hình chứng chỉ TLS (`PKCS12`)
- **Cách 1 (Khuyến nghị với domain thật — Let's Encrypt):**
  ```bash
  sudo certbot certonly --standalone -d thuctap.example.com
  sudo openssl pkcs12 -export \
    -in /etc/letsencrypt/live/thuctap.example.com/fullchain.pem \
    -inkey /etc/letsencrypt/live/thuctap.example.com/privkey.pem \
    -out /etc/thuctap/keystore.p12 -name thuctap-server
  sudo chown thuctap:thuctap /etc/thuctap/keystore.p12
  sudo chmod 600 /etc/thuctap/keystore.p12
  ```
- **Cách 2 (Nội bộ / Test với CA riêng):** Tạo keystore PKCS12 và xuất chứng chỉ public sang `truststore.p12` cho Client (`tls.truststore=config/truststore.p12`). Tuyệt đối **không** tắt kiểm tra chứng chỉ ở Client.

### 3.4. Biến môi trường, Systemd, Logrotate & Firewall
```bash
sudo cp deployment/linux/server.env.example /etc/thuctap/server.env
sudo chmod 600 /etc/thuctap/server.env
sudo chown thuctap:thuctap /etc/thuctap/server.env

sudo cp deployment/systemd/thuctap-server.service /etc/systemd/system/
sudo cp deployment/systemd/thuctap-logrotate /etc/logrotate.d/thuctap-server
sudo systemctl daemon-reload
sudo systemctl enable --now thuctap-server

sudo bash deployment/firewall/ufw-rules.sh
```

---

## 4. Backup & Kiểm tra khôi phục Database

- Thiết lập cron chạy hàng ngày lúc 02:00 sáng:
  ```cron
  0 2 * * * /opt/thuctap/scripts/backup-mysql.sh >> /var/log/thuctap/backup.log 2>&1
  ```
- Kiểm tra khôi phục định kỳ vào database thử nghiệm:
  ```bash
  mysql -e "CREATE DATABASE IF NOT EXISTS quan_ly_thuc_tap_verify;"
  bash deployment/backup/restore-mysql.sh /var/backups/thuctap/quan_ly_thuc_tap_YYYYMMDD_HHMMSS.sql.gz quan_ly_thuc_tap_verify
  ```

---

## 5. Cập nhật phiên bản & Rollback

- **Cập nhật phiên bản mới:**
  1. Backup thư mục hiện tại: `sudo cp -r /opt/thuctap/lib /opt/thuctap/lib.bak.$(date +%Y%m%d%H%M)`
  2. Chạy backup DB: `sudo bash deployment/backup/backup-mysql.sh`
  3. Copy các file `.jar` mới vào `/opt/thuctap/lib/`
  4. Khởi động lại dịch vụ: `sudo systemctl restart thuctap-server && sudo systemctl status thuctap-server`
- **Rollback khi có sự cố:**
  1. Dừng dịch vụ: `sudo systemctl stop thuctap-server`
  2. Khôi phục `/opt/thuctap/lib` từ bản `.bak` gần nhất.
  3. (Nếu có thay đổi DB) Khôi phục từ bản dump bằng `restore-mysql.sh`.
  4. Bật lại dịch vụ: `sudo systemctl start thuctap-server`.
