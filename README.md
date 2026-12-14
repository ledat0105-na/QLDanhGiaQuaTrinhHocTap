# Hệ thống Quản lý & Đánh giá Quá trình Thực tập Sinh viên

Dự án Java 17 (Gradle multi-module: `common`, `client` Swing, `server` Spring Boot 3.5.8, MySQL 8) vận hành theo kiến trúc **Unified TLS Socket Gateway (cổng `9443`)** cho ứng dụng Desktop Swing, quản lý lược đồ CSDL bằng **Flyway (`V1..V10`)**.

| Module | Trách nhiệm |
|---|---|
| `common` | Giao thức JSON length-prefixed (`ProtocolEnvelope`), TLS factory, DTO, ngoại lệ nghiệp vụ |
| `client` | Ứng dụng Desktop Swing (`UnifiedSocketClient`) phục vụ đủ 15 vai trò |
| `server` | `UnifiedServerMain` (TCP/TLS Socket `9443`), nghiệp vụ lõi, `MysqlStore`/`DemoStore`, Flyway migrations, giám sát JSON có `requestId` |

---

## 1. Chạy nhanh ở chế độ Demo (không cần MySQL)

Yêu cầu: **JDK 17** (Gradle Wrapper `8.8` có sẵn trong repo).

```powershell
# Terminal 1: Khởi chạy Unified Socket Server (cổng 9443, dữ liệu demo trong RAM)
.\gradlew.bat :server:unifiedServerRun

# Terminal 2: Khởi chạy ứng dụng Desktop Swing
.\gradlew.bat :client:run
```

### Tài khoản mẫu chế độ Demo (mật khẩu chung: `Demo@12345`)
> **Lưu ý:** Dữ liệu mẫu chỉ nạp ở chế độ `demo` / profile Flyway `demo`, tuyệt đối không nạp ở `PRODUCTION` (`ProductionSafetyGuard` chặn fail-closed nếu phát hiện tài khoản demo hoặc tắt TLS).

| Nhóm vai trò | Tên đăng nhập mẫu |
|---|---|
| Sinh viên | `demo01`..`demo10`, `demo_baoluu` |
| Giảng viên hướng dẫn | `demo_gv`, `demo_gv2` |
| Khoa (Giáo vụ / Phó khoa / Trưởng khoa) | `demo_giaovu`, `demo_phokhoa`, `demo_truongkhoa` |
| Phòng Đào tạo | `demo_pdt`, `demo_phophongpdt` |
| Phòng CTSV | `demo_ctsv`, `demo_phophongctsv` |
| Hành chính / Ban Giám hiệu / Quản trị | `demo_hanhchinh`, `demo_bgh`, `demo_admin` |
| Đơn vị thực tập (Tiếp nhận / Quản lý / Hướng dẫn) | `demo_donvi`, `demo_tiepnhan`, `demo_quanlytt`, `demo_huongdan` *(MySQL seed có hậu tố `01`..`05`)* |

---

## 2. Chạy với MySQL 8 bằng Docker Compose (chỉ mở cổng Socket `9443`)

```bash
# 1. Tạo file biến môi trường từ mẫu và điền mật khẩu/chứng chỉ TLS thật
cp .env.example .env

# 2. Đặt keystore PKCS12 vào ./certs/server-keystore.p12

# 3. Khởi chạy MySQL 8.0.40 + Unified TLS Socket Server (non-root, healthcheck PING)
docker compose up -d --build
docker compose ps
```

- Database được khởi tạo tự động qua Flyway (`server/src/main/resources/db/migration/V1__core_schema.sql` .. `V10__auth_hardening.sql`).
- Nếu nâng cấp từ cơ sở dữ liệu cũ tạo bằng 8 file `database/*.sql`, xem hướng dẫn tại [docs/FLYWAY_UPGRADE.md](docs/FLYWAY_UPGRADE.md).
- Không ghi bí mật/mật khẩu vào repo; truyền qua `.env` hoặc biến môi trường (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `TLS_KEYSTORE_PASSWORD`, `INTERNSHIP_PASS_THRESHOLD`).

---

## 3. Kiểm thử & Chất lượng (JUnit 5 + Testcontainers MySQL 8 + Swing UI Smoke)

```powershell
# Toàn bộ build + unit test + contract test (DemoStore & MySQL 8.0.40 thật) + backup/restore + JaCoCo
.\gradlew.bat clean build --console=plain

# Kiểm thử riêng contract test Demo vs MySQL 8 (yêu cầu Docker Desktop)
.\gradlew.bat :server:test --tests "*StoreContractTest*" --console=plain

# Kiểm thử sao lưu mysqldump & khôi phục trên MySQL 8 thật
.\gradlew.bat :server:test --tests "*MysqlBackupRestoreTest*" --console=plain

# Kiểm thử giao diện Swing 15 vai trò & phân hệ học vụ qua Socket 9443 (không cần HTTP server)
.\gradlew.bat :client:academicWindowsUiSmoke :client:roleUiRbacSmoke --console=plain

# Chạy toàn bộ 25 smoke test (tổng hợp PASS / SKIPPED / FAIL, thoát mã khác 0 nếu có FAIL)
powershell -ExecutionPolicy Bypass -File scripts\run-smokes.ps1
```

### Danh mục 25 Smoke Test thực tế (`scripts/run-smokes.ps1`)

| Nhóm | Số lượng | Danh sách task Gradle | Ghi chú thực thi |
|---|---:|---|---|
| **Server — Nghiệp vụ lõi & API/RMI** | 12 | `:server:rmiSmoke`, `:server:apiSmoke`, `:server:trackingSmoke`, `:server:trackingPolicySmoke`, `:server:duyetCongBoSmoke`, `:server:lopSmoke`, `:server:lopHocPhanSmoke`, `:server:lopSinhVienSmoke`, `:server:vanbanSmoke`, `:server:nhapDiemSmoke`, `:server:courseGradeSmoke`, `:server:academicManagementSmoke` | Chạy độc lập bằng `DemoStore` trong RAM (không cần MySQL cổng 3306) |
| **Server — Quy trình, Tín chỉ, Bảo mật & Unified Socket `9443`** | 8 | `:server:workflowSlideSmoke`, `:server:step1And11CreditSmoke`, `:server:phase9HardeningSmoke`, `:server:phase91AcceptanceSmoke`, `:server:productionReadinessSmoke`, `:server:unifiedSocketSmoke`, `:server:academicSocketMigrationSmoke`, `:server:workflowSocketMigrationSmoke` | `productionReadinessSmoke` dùng Testcontainers MySQL 8 hoặc `DB_URL`/`DB_USER`/`DB_PASSWORD` rõ ràng (từ chối `localhost:3306`); nếu thiếu cấu hình & không có Docker (hoặc `SKIP_MYSQL_SMOKE=true`) sẽ báo `SKIPPED` |
| **Client — Giao diện Swing UI** | 5 | `:client:workflowUiSmoke`, `:client:nhapDiemUiSmoke`, `:client:academicWindowsUiSmoke`, `:client:roleUiRbacSmoke`, `:client:workflowWindowSocketUiSmoke` | `nhapDiemUiSmoke`, `academicWindowsUiSmoke`, `roleUiRbacSmoke`, `workflowWindowSocketUiSmoke` chạy qua `UnifiedSocketServer` (`9443`); `workflowUiSmoke` kiểm tra ngữ nghĩa hiện diện/vắng mặt thao tác của 16 vai trò |

`scripts/run-smokes.ps1` ghi log từng bài vào `build/baseline/smokes/`, in bảng tổng kết (`PASS` / `SKIPPED` / `FAIL`) và trả mã thoát `1` nếu có bất kỳ bài `FAIL` hoặc quá thời gian (`TIMEOUT`).

Báo cáo coverage JaCoCo được sinh tại `server/build/reports/jacoco/test/html/index.html`.

---

## 4. Tài liệu chi tiết

- [Mục lục toàn bộ tài liệu & báo cáo](docs/README.md)
- [Tiến độ nâng cấp & số liệu đo thật](docs/PROGRESS.md)
- [Danh mục nghiệp vụ theo mã công việc (`CUO-`, `VB-`, `HAI-`, `TRA-`, `DAT-`)](docs/TASK_CATALOG.md)
- [Hướng dẫn nâng cấp Flyway từ 8 file SQL cũ](docs/FLYWAY_UPGRADE.md)
- [Quy trình sao lưu, khôi phục & rollback](docs/BACKUP_ROLLBACK.md)
- [Kiểm kê kênh Swing & lộ trình hợp nhất cổng 9443](docs/CHANNEL_CONSOLIDATION.md)
- [Hướng dẫn triển khai VPS Linux](docs/VPS_DEPLOYMENT_GUIDE.md)
