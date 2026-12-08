# Kiểm kê truy cập cơ sở dữ liệu & Ngân sách kết nối (`docs/DB_CONNECTIONS.md`)

## 1. Bảng kiểm kê mọi điểm mở kết nối DB trong `server/src/main/java`

Toàn bộ các lớp nghiệp vụ và hạ tầng trong module `:server` đều mở kết nối qua một cổng thống nhất `DbMonitor.connect(url, user, password, module)` → trỏ tới **một `HikariDataSource` dùng chung** trong `DbConnectionPool` (khóa theo cặp `url|user`, không tạo pool riêng theo từng DAO).

| # | Lớp | Cách mở kết nối | Qua HikariCP dùng chung? | Hành vi giao dịch |
|---|---|---|---|---|
| 1 | `MysqlStore` (+ 3 DAO tách: `MysqlAccountStudentOrgDao`, `MysqlCreditNotificationDao`, `MysqlDossierWorkflowDao`) | `DbMonitor.connect(url, user, password, "WorkflowStore")` | **Có** | `setAutoCommit(false)` / `commit()` / `rollback()` trong `MysqlStore.transaction(...)` |
| 2 | `JdbcSessionStore` | `DbMonitor.connect(url, user, password, "SessionStore")` | **Có** | Auto-commit từng câu lệnh (try-with-resources tự trả về pool) |
| 3 | `MysqlAcademicCatalogStore` | `DbMonitor.connect(url, user, password, "AcademicCatalog")` | **Có** | Try-with-resources + transaction nội bộ |
| 4 | `MysqlCourseClassStore` | `DbMonitor.connect(url, user, password, "CourseClass")` | **Có** | Try-with-resources + transaction nội bộ |
| 5 | `MysqlClassRosterStore` | `DbMonitor.connect(url, user, password, "ClassRoster")` | **Có** | Try-with-resources + transaction nội bộ |
| 6 | `MysqlPublicContentStore` | `DbMonitor.connect(url, user, password, "PublicContent")` | **Có** | Chỉ đọc, try-with-resources |
| 7 | `MysqlGradeApprovalStore` | `DbMonitor.connect(url, user, password, "GradeApproval")` | **Có** | Try-with-resources + transaction nội bộ |
| 8 | `MysqlTrackingDao` | `DbMonitor.connect(url, user, password, "TrackingDao")` | **Có** | Try-with-resources + transaction nội bộ |
| 9 | `CourseGradeRepository` | `DbMonitor.connect(url, user, password, "CourseGradeRepo")` | **Có** | Try-with-resources + transaction nội bộ |
| 10 | `DocumentRepository` | `DbMonitor.connect(url, user, password, "DocumentRepo")` | **Có** | Try-with-resources + transaction nội bộ |
| 11 | `GradeRepository` | `DbMonitor.connect(url, user, password, "GradeRepo")` | **Có** | Try-with-resources + transaction nội bộ |
| 12 | `WorkflowPipeline` | `DbMonitor.connect(url, user, password, "WorkflowPipeline")` | **Có** | Nhận `Connection` giao dịch ngoài hoặc mở mới qua `DbMonitor` |
| 13 | `AuditLogService` | `DbMonitor.connect(dbUrl, dbUser, dbPass, "AuditLogService")` | **Có** | Chỉ đọc, try-with-resources |
| 14 | `UnifiedServerMain` (Flyway) | `Flyway.configure().dataSource(dbUrl, dbUser, dbPass)` | Không (chỉ chạy 1 lần lúc khởi động, tự đóng ngay sau `migrate()`) | Tự quản lý theo từng migration |
| 15 | `DbMonitor` (fallback) | `DriverManager.getConnection(...)` | Chỉ chạy khi thiếu jar `HikariCP` trên classpath smoke nhẹ (`LinkageError`) | Không kích hoạt ở server thật |

*(Ghi chú: Không còn bất kỳ lời gọi trực tiếp `DriverManager.getConnection(...)` nào trong các lớp Store/DAO/Repository.)*

---

## 2. Ngân sách kết nối (Connection Budget)

| Thông số | Giá trị cấu hình | Ghi chú |
|---|---:|---|
| MySQL 8.0.40 `max_connections` (mặc định) | **151** | Giá trị chuẩn của image `mysql:8.0.40` |
| `UnifiedSocketServer.maxConnections` (tối đa luồng socket) | **200** | Tối đa 200 client persistent |
| `DbConnectionPool` HikariCP `maximumPoolSize` | **32** (chặn cứng `<= 40`) | Dùng chung cho toàn bộ 13 lớp trên |
| `DbMonitor` Semaphore permits (`maxConnections`) | **32** | Đồng bộ với `maximumPoolSize` |
| HikariCP `connectionTimeout` | **5,000 ms** | Thất bại rõ ràng thay vì treo vô hạn |
| HikariCP `maxLifetime` / `idleTimeout` | **30 phút** / **60 giây** | Tự làm mới kết nối trước `wait_timeout` của MySQL |
| HikariCP `leakDetectionThreshold` | **15,000 ms** | Cảnh báo sớm nếu có kết nối bị giữ quá 15 giây |
| Kết nối dự phòng còn lại trên MySQL (`151 - 32`) | **119 kết nối (~79%)** | Đủ chỗ cho `mysqldump`, giám sát, quản trị khẩn cấp |

**Kết luận ngân sách:** Tổng số kết nối MySQL thực tế tối đa của tiến trình server là **32**, nhỏ hơn nhiều so với `max_connections = 151` (còn dư **119** kết nối dự phòng). Khi 200 luồng socket cùng truy cập DB, tối đa 32 luồng giữ kết nối MySQL đồng thời và phần còn lại chờ có giới hạn (`connectionTimeout`), không bao giờ gây lỗi `Too many connections`.

---

## 3. Bằng chứng trả kết nối về pool khi có ngoại lệ

Kiểm thử tự động `DbConnectionPoolTest` chạy trên **MySQL 8.0.40 thật (Testcontainers)** thực hiện 50 giao dịch lỗi liên tiếp (nhiều hơn `maximumPoolSize = 32`) trong `MysqlStore` và xác nhận:
- `DbMonitor.availablePermits()` quay về đúng giá trị ban đầu (0 rò permit).
- `DbMonitor.activePoolConnections(url, user) == 0` (0 rò kết nối HikariCP).
- Các truy vấn hợp lệ kế tiếp vẫn thực thi thành công ngay lập tức.
