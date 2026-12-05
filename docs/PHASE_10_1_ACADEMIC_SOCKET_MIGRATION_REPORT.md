# PHASE 10.1 — ACADEMIC CLIENT SOCKET MIGRATION REPORT

Ngày hoàn thành: 2026-12-05 (nhánh `hailn`).  
Phạm vi: Chuyển đổi **3 cửa sổ Học vụ** (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`) từ HTTP REST sang `UnifiedSocketClient`. Không sửa `WorkflowWindow`, `DocumentClientMain`, `GradeClientMain`, REST Controller cũ, DB schema hoặc nghiệp vụ F1–F8.

---

## 1. Những file đã sửa / thêm mới

### File đã sửa
- [common/build.gradle](file:///c:/test/QLDanhGiaQuaTrinhHocTap/common/build.gradle): Thêm `jackson-datatype-jsr310:2.19.4` để serialize `LocalDate` (`Semester`) chuẩn ISO-8601.
- [ProtocolEnvelope.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/common/src/main/java/vn/quanlythuctap/api/socket/ProtocolEnvelope.java): Đăng ký `JavaTimeModule` và tắt `WRITE_DATES_AS_TIMESTAMPS`.
- [RequestDispatcher.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/socket/RequestDispatcher.java): Bổ sung 13 action Học vụ, bổ sung 9 action ghi vào `MUTATING_ACTIONS` (idempotency), và phương thức `withAcademicStores(...)`.
- [UnifiedServerMain.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/UnifiedServerMain.java): Nạp `AcademicCatalogStore`, `CourseClassStore`, `ClassRosterStore` (cho cả `demo` và `mysql`) vào `RequestDispatcher`.
- [AcademicCatalogApi.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/AcademicCatalogApi.java): Thay thế hoàn toàn `java.net.http.HttpClient` bằng `UnifiedSocketClient` (không còn phụ thuộc HTTP/REST).
- [ClientController.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/ClientController.java): Truyền `socketClient` thay cho `apiUrl` khi mở `AcademicCatalogWindow` và `CourseClassWindow`.
- [server/build.gradle](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/build.gradle) & [client/build.gradle](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/build.gradle): Thêm task `:server:academicSocketMigrationSmoke` và `:client:academicWindowsUiSmoke`.

### File thêm mới
- [AcademicSocketHandlers.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/socket/AcademicSocketHandlers.java): Bộ xử lý Socket tái sử dụng `AcademicCatalogStore`, `CourseClassStore`, `ClassRosterStore` với đầy đủ validation và RBAC tương đương REST Controller.
- [AcademicSocketMigrationSmoke.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/test/java/vn/quanlythuctap/server/AcademicSocketMigrationSmoke.java): Kiểm thử 13 action Socket, RBAC, idempotency, validation, timeout và lỗi kết nối.
- [AcademicWindowsUiSmoke.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/test/java/vn/quanlythuctap/client/AcademicWindowsUiSmoke.java): Kiểm thử Swing UI cả 3 cửa sổ chạy qua `UnifiedSocketClient` mà không cần HTTP/Tomcat server.

---

## 2. Danh sách 13 Socket Action đã bổ sung

- **Nhóm Danh mục (`AcademicCatalogStore`):**
  1. `CATALOG_LIST`
  2. `CATALOG_CREATE` *(idempotent)*
  3. `CATALOG_UPDATE` *(idempotent)*
  4. `CATALOG_CHANGE_STATUS` *(idempotent)*
- **Nhóm Lớp học phần (`CourseClassStore`):**
  5. `COURSE_CLASS_LIST`
  6. `TEACHER_LIST`
  7. `COURSE_CLASS_CREATE` *(idempotent)*
  8. `COURSE_CLASS_UPDATE` *(idempotent)*
  9. `COURSE_CLASS_ASSIGN_TEACHER` *(idempotent)*
  10. `COURSE_CLASS_CHANGE_STATUS` *(idempotent)*
- **Nhóm Sinh viên trong lớp (`ClassRosterStore`):**
  11. `CLASS_ROSTER_LIST`
  12. `CLASS_ROSTER_ADD` *(idempotent)*
  13. `CLASS_ROSTER_CHANGE_STATUS` *(idempotent)*

---

## 3. Mapping API cũ → Socket Action mới

| Cửa sổ Swing | REST API cũ | Socket Action mới |
| --- | --- | --- |
| `AcademicCatalogWindow` | `GET /api/{hoc-ky\|hoc-phan\|khoa}` | `CATALOG_LIST` |
| `AcademicCatalogWindow` | `POST /api/{hoc-ky\|hoc-phan\|khoa}` | `CATALOG_CREATE` |
| `AcademicCatalogWindow` | `PUT /api/{hoc-ky\|hoc-phan\|khoa}/{id}` | `CATALOG_UPDATE` |
| `AcademicCatalogWindow` | `PUT /api/{hoc-ky\|hoc-phan\|khoa}/{id}/status` | `CATALOG_CHANGE_STATUS` |
| `CourseClassWindow` | `GET /api/giang-vien` | `TEACHER_LIST` |
| `CourseClassWindow` | `GET /api/lop-hoc-phan?...` | `COURSE_CLASS_LIST` |
| `CourseClassWindow` | `POST /api/lop-hoc-phan` | `COURSE_CLASS_CREATE` |
| `CourseClassWindow` | `PUT /api/lop-hoc-phan/{id}` | `COURSE_CLASS_UPDATE` |
| `CourseClassWindow` | `PUT /api/lop-hoc-phan/{id}/giang-vien` | `COURSE_CLASS_ASSIGN_TEACHER` |
| `CourseClassWindow` | `PUT /api/lop-hoc-phan/{id}/status` | `COURSE_CLASS_CHANGE_STATUS` |
| `ClassRosterWindow` | `GET /api/lop-hoc-phan/{id}/sinh-vien?includeDaRut=...` | `CLASS_ROSTER_LIST` |
| `ClassRosterWindow` | `POST /api/lop-hoc-phan/{id}/sinh-vien` | `CLASS_ROSTER_ADD` |
| `ClassRosterWindow` | `PUT /api/lop-hoc-phan/{id}/sinh-vien/{studentId}/status` | `CLASS_ROSTER_CHANGE_STATUS` |

---

## 4. Quyền truy cập (Server-side RBAC)

- `CATALOG_LIST`: Mọi tài khoản đã đăng nhập.
- `CATALOG_CREATE`, `CATALOG_UPDATE`, `CATALOG_CHANGE_STATUS`, `TEACHER_LIST`, `COURSE_CLASS_CREATE`, `COURSE_CLASS_UPDATE`, `COURSE_CLASS_ASSIGN_TEACHER`, `COURSE_CLASS_CHANGE_STATUS`, `CLASS_ROSTER_ADD`, `CLASS_ROSTER_CHANGE_STATUS`: Chỉ `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `GIAO_VU`, `QUAN_TRI`.
- `COURSE_CLASS_LIST` & `CLASS_ROSTER_LIST`: Các vai trò trên + `GIANG_VIEN_HUONG_DAN` (chỉ xem lớp được phân công cho mình; giảng viên bị chặn `includeDaRut=true`).

---

## 5. Kết quả kiểm thử (Chạy thực tế)

Lệnh chạy:
```powershell
.\gradlew.bat :server:installUnifiedServerDist :client:installDist :server:academicSocketMigrationSmoke :client:academicWindowsUiSmoke :server:lopSmoke :server:lopHocPhanSmoke :server:lopSinhVienSmoke :server:academicManagementSmoke :server:phase91AcceptanceSmoke :server:phase9HardeningSmoke :server:unifiedSocketSmoke
```
Kết quả tổng hợp: **BUILD SUCCESSFUL in 1m 3s** (21 actionable tasks: 10 executed, 11 up-to-date).

| Task Gradle | Kết quả | Chi tiết quan sát |
| --- | --- | --- |
| `:server:academicSocketMigrationSmoke` | **PASS** | Kiểm chứng đủ 13 action, RBAC (`demo_pdt`, `demo_gv`, `demo_gv2`, `sv01`), idempotency `CATALOG_CREATE`/`COURSE_CLASS_CREATE`, validation ngày học kỳ, `SocketTimeoutException` và lỗi kết nối `IOException` |
| `:client:academicWindowsUiSmoke` | **PASS** | Mở và tải dữ liệu thực tế cho `AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow` qua `UnifiedSocketClient` với **0 HTTP server** |
| `:server:lopSmoke` | **PASS** | Regression REST lớp học phần CUO-02 |
| `:server:lopHocPhanSmoke` | **PASS** | Regression học kỳ/học phần/khoa |
| `:server:lopSinhVienSmoke` | **PASS** | Regression danh sách SV trong lớp CUO-03 |
| `:server:academicManagementSmoke` | **PASS** | Regression HV-01..03 (34 assertions) |
| `:server:phase91AcceptanceSmoke` | **PASS** | TLS fail-closed, `DbMonitor`, connection limit, graceful shutdown |
| `:server:phase9HardeningSmoke` | **PASS** | T12 timeout, tải 12 client, ma trận TLS, `MonitoringEngine` |
| `:server:unifiedSocketSmoke` | **PASS** | Core Socket actions & admin kick |
| `:server:installUnifiedServerDist` & `:client:installDist` | **PASS** | Đóng gói bản build độc lập thành công |

---

## 6. Các lỗi còn tồn tại / Hạn chế môi trường

- Không phát hiện lỗi logic hoặc test thất bại nào trên chế độ `demo`.
- Chưa chạy kiểm thử trực tiếp trên MySQL 8 thật tại local do máy Windows hiện tại chưa cài MySQL server.

---

## 7. Các REST / Socket cũ còn lại trong `client/`

1. **[WorkflowWindow.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/WorkflowWindow.java):** Vẫn dùng `java.net.http.HttpClient` (`/api/quy-trinh/*`, `/api/minh-chung/*`, `/api/rounds/*`, `/api/dossiers/*`, `/api/tracking/*`) — dự kiến chuyển ở Phase 10.2 & 10.3.
2. **[DocumentClientMain.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/DocumentClientMain.java)** & **[GradeClientMain.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/GradeClientMain.java):** Vẫn dùng `DocumentSocketClient` (`VB01`) và `GradeSocketClient` (`HAI1`) độc lập.
3. Các `@RestController` trên Server được giữ nguyên theo yêu cầu để Web UI và regression test HTTP tiếp tục hoạt động.

---

## 8. Trạng thái Git

- Nhánh làm việc: `hailn` (không merge vào `main`).
- Commit sẽ được tạo ngay sau báo cáo này và push lên `origin/hailn` (commit hash được ghi nhận trực tiếp trong kết quả trả lời cuối cùng).
