# Hướng dẫn Sao lưu, Khôi phục và Rollback (MySQL 8 + Unified Socket Server)

## 1. Sao lưu định kỳ (Logical Backup — không khóa bảng)

Sử dụng `mysqldump --single-transaction --routines --triggers` và truyền mật khẩu qua biến môi trường `MYSQL_PWD` (hoặc file `~/.my.cnf` quyền `600`), **không** đặt mật khẩu trên dòng lệnh:

```bash
export BACKUP_DIR=/var/backups/ql_thuctap
export TS=$(date +%Y%m%d_%H%M%S)
mkdir -p "$BACKUP_DIR"

docker compose exec -T -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql \
  mysqldump -u root --single-transaction --routines --triggers --hex-blob "$MYSQL_DATABASE" \
  | gzip > "$BACKUP_DIR/ql_thuctap_${TS}.sql.gz"
```

## 2. Kiểm thử khôi phục tự động (Restore Verification)

- Trong bộ test CI/CD, [MysqlBackupRestoreTest.java](../server/src/test/java/vn/quanlythuctap/server/MysqlBackupRestoreTest.java) tự động:
  1. Khởi tạo MySQL 8.0.40 thật (Testcontainers), chạy Flyway `V1..V9` + seed kiểm thử, tạo tài khoản đánh dấu `backup_sentinel`.
  2. Chạy `mysqldump --single-transaction --routines --triggers`.
  3. Tạo database sạch `ql_thuctap_restored` và nạp lại bản dump.
  4. Kiểm chứng qua `MysqlStore` rằng số lượng tài khoản và bản ghi `backup_sentinel` khớp 100%.

Chạy riêng kiểm thử này bất cứ lúc nào:
```powershell
.\gradlew.bat :server:test --tests "*MysqlBackupRestoreTest*" --rerun-tasks --console=plain
```

## 3. Quy trình Khôi phục sự cố (Disaster Recovery)

```bash
# 1. Dừng container app để tránh ghi dữ liệu mới trong lúc restore
docker compose stop app

# 2. Tạo bản chụp khẩn cấp trạng thái hiện tại trước khi ghi đè
docker compose exec -T -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql \
  mysqldump -u root --single-transaction "$MYSQL_DATABASE" \
  | gzip > "/var/backups/ql_thuctap/pre_restore_$(date +%Y%m%d_%H%M%S).sql.gz"

# 3. Khôi phục từ bản backup gần nhất đã xác minh
gunzip -c /var/backups/ql_thuctap/ql_thuctap_<TIMESTAMP>.sql.gz | \
  docker compose exec -T -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql \
  mysql -u root "$MYSQL_DATABASE"

# 4. Khởi động lại app và xác minh healthcheck socket 9443
docker compose up -d app
docker compose ps
```

## 4. Rollback khi nâng cấp phiên bản ứng dụng / Flyway migration

1. **Nguyên tắc bắt buộc:** Luôn chụp backup MySQL (mục 1) **trước** khi triển khai phiên bản mới có Flyway migration mới.
2. **Rollback ứng dụng không đổi schema:** quay lại Docker image tag cũ trong `docker-compose.yml` và chạy `docker compose up -d app`.
3. **Rollback khi migration thất bại hoặc cần lùi schema:**
   - Dừng `app` (`docker compose stop app`).
   - Khôi phục bản backup đã chụp trước khi nâng cấp (mục 3) — Flyway community không hỗ trợ undo tự động; restore từ backup là cách an toàn và nhất quán duy nhất.
   - Triển khai lại image tag cũ và kiểm tra `SocketHealthCheck` (`PING` → `pong: true`).


## 5. Lịch sao lưu tự động và cảnh báo lỗi

Kho mã cung cấp sẵn 2 script sao lưu tự động không lộ mật khẩu, tự xoay vòng retention (mặc định 14 ngày) và ghi nhật ký JSON từng lần chạy vào `backup-history.jsonl`:
- Windows: `scripts/scheduled-backup.ps1`
- Linux: `scripts/scheduled-backup.sh`

### Windows Task Scheduler (chạy 02:00 mỗi ngày)
1. Thiết lập biến môi trường hệ thống (hoặc tài khoản dịch vụ chạy Task) `MYSQL_ROOT_PASSWORD` và `MYSQL_DATABASE=quan_ly_thuctap`.
2. Đăng ký tác vụ định kỳ:
```powershell
$action = New-ScheduledTaskAction -Execute "powershell.exe" `
  -Argument "-NoProfile -ExecutionPolicy Bypass -File C:\path\to\repo\scripts\scheduled-backup.ps1 -BackupDir D:\backups\ql_thuctap -RetentionDays 14"
$trigger = New-ScheduledTaskTrigger -Daily -At 2:00AM
Register-ScheduledTask -TaskName "QLThucTap_MySQL_DailyBackup" -Action $action -Trigger $trigger -Description "Daily MySQL logical backup"
```
3. **Cảnh báo lỗi:** kiểm tra exit code khác 0 của Task Scheduler hoặc giám sát dòng `"status":"FAILED"` trong `D:\backups\ql_thuctap\backup-history.jsonl`.

### Linux Cron (chạy 02:00 mỗi ngày)
```cron
0 2 * * * MYSQL_DATABASE=quan_ly_thuctap MYSQL_ROOT_PASSWORD="$(cat /etc/ql_thuctap/mysql_root_pwd)" BACKUP_DIR=/var/backups/ql_thuctap /opt/ql_thuctap/scripts/scheduled-backup.sh || echo "QLThucTap backup FAILED on $(hostname)" | mail -s "[ALERT] Backup MySQL Failed" ops@example.local
```
*(Bảo đảm quyền file `/etc/ql_thuctap/mysql_root_pwd` là `chmod 600`.)*
