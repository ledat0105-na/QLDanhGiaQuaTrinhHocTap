# Phân hệ Duyệt và Công bố bảng điểm (`feature/duyet-cong-bo`)

Phụ trách: **Trương Văn Trà** (`TRA-01`, `TRA-02`, `TRA-03`)

## 1. Phạm vi và kiến trúc tách biệt

Toàn bộ mã nguồn của phân hệ nằm tách biệt hoàn toàn, không chỉnh sửa mã nguồn của các thành viên khác:

- **CSDL MySQL**: `database/duyet_cong_bo.sql` (chỉ dùng `SELECT / INSERT / UPDATE`, không dùng `DELETE`; tạo 3 bảng `bang_diem_lop`, `ket_qua_hoc_phan`, `lich_su_bang_diem` kèm dữ liệu mẫu cho lớp `CS101-2026-01`).
- **Backend (TCP Socket Server trung tâm)**: gói `vn.quanlythuctap.server.duyetcongbo`:
  - `GradeApprovalStore` — hợp đồng lưu trữ & DTOs.
  - `GradeApprovalCalculations` — kiểm tra cơ cấu trọng số (tổng = 100%), phân biệt ô trống (`null`) khác `0`, tính tổng điểm thang 10 (`8, 7, 6, 9` với `10/20/30/40` = `7.60`), thống kê có/không ngưỡng đạt.
  - `DemoGradeApprovalStore` — kho dữ liệu demo kết nối trực tiếp với `CourseClassStore` và `ClassRosterStore` (`CUO-02`, `CUO-03`).
  - `MysqlGradeApprovalStore` — kho dữ liệu MySQL dùng JDBC + transaction `FOR UPDATE`.
  - `GradeApprovalController` — `@SocketEndpoint("/api/duyet-cong-bo")` chạy qua `UnifiedSocketServer` + `SocketDispatcher` (thuần `java.net.ServerSocket`, không dùng Spring Boot / HTTP / REST / RMI).
- **Giao diện Desktop Swing**: `GradeApprovalWindow` (mở từ nút **Duyệt & Công bố điểm** trong `InternshipView`) và `CourseGradeWindow` (nút **Gửi hàng chờ TRA-01** của Giảng viên).
- **Kiểm thử tự động**: `server/src/test/java/vn/quanlythuctap/server/duyetcongbo/DuyetCongBoApiSmoke.java` (task Gradle `:server:duyetCongBoSmoke`).

## 2. Danh sách API

| Nhóm | Method & Path | Quyền | Mô tả |
|---|---|---|---|
| **TRA-01** | `GET /api/duyet-cong-bo/hang-cho` | PĐT, GV (chỉ lớp mình), Lãnh đạo | Danh sách bảng điểm theo trạng thái (`ALL`, `CHO_DUYET`, `DA_DUYET`, `DA_CONG_BO`, `TRA_LAI`), học kỳ, lớp |
| **TRA-01** | `GET /api/duyet-cong-bo/bang-diem/{sheetId}` | PĐT, GV (chỉ lớp mình), Lãnh đạo | Chi tiết phiên bản bảng điểm (thành phần, điểm từng SV, lịch sử) |
| **TRA-01** | `POST /api/duyet-cong-bo/bang-diem/gui-duyet` | `GIANG_VIEN_HUONG_DAN` (chỉ lớp phụ trách) | Gửi bảng điểm chờ duyệt / gửi lại phiên bản mới sau khi bị trả lại |
| **TRA-01** | `POST /api/duyet-cong-bo/bang-diem/{sheetId}/duyet` | Chỉ `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` | Duyệt bảng điểm đang `CHO_DUYET` -> `DA_DUYET` |
| **TRA-01** | `POST /api/duyet-cong-bo/bang-diem/{sheetId}/tra-lai` | Chỉ `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` | Trả lại bảng điểm đang `CHO_DUYET` -> `TRA_LAI` (**bắt buộc có `reason`**) |
| **TRA-02** | `POST /api/duyet-cong-bo/bang-diem/{sheetId}/cong-bo` | Chỉ `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` | Công bố bản đã `DA_DUYET` -> `DA_CONG_BO`, giữ nguyên phiên bản và ghi lịch sử |
| **TRA-02** | `GET /api/duyet-cong-bo/bang-diem/{sheetId}/lich-su` | PĐT, GV (chỉ lớp mình), Lãnh đạo | Lịch sử thao tác của một phiên bản bảng điểm |
| **TRA-02** | `GET /api/duyet-cong-bo/lop/{classId}/lich-su` | PĐT, GV (chỉ lớp mình), Lãnh đạo | Lịch sử tất cả phiên bản của một lớp học phần |
| **TRA-02** | `GET /api/duyet-cong-bo/cong-bo` | PĐT, GV (chỉ lớp mình), Lãnh đạo | Danh sách bảng điểm đã công bố (bàn giao tra cứu) |
| **TRA-02** | `GET /api/duyet-cong-bo/sinh-vien/ket-qua` | `SINH_VIEN` | Sinh viên tra cứu điểm **đã công bố** của chính mình (ẩn bản chưa công bố) |
| **TRA-03** | `GET /api/duyet-cong-bo/thong-ke` | PĐT, GV (chỉ lớp mình), Lãnh đạo | Thống kê điểm theo lớp, học kỳ (khớp `ClassRosterStore`; chỉ tính tỷ lệ đạt khi có `passThreshold`) |

## 3. Cách chạy và kiểm thử

```bash
# Chạy kiểm thử riêng phân hệ Duyệt & Công bố (TCP Socket)
./gradlew :server:duyetCongBoSmoke :client:desktopUiSmoke

# Khởi chạy TCP Socket Server trung tâm (cổng 9090) và Swing Client
./gradlew :server:run
./gradlew :client:run
```

Tài khoản mẫu (mật khẩu `Demo@12345`):
- Phòng Đào tạo (duyệt / trả lại / công bố / thống kê): `demo_pdt`
- Giảng viên (gửi duyệt / sửa gửi lại lớp phụ trách): `demo_gv` (`CS101-2026-01`), `demo_gv2` (`CS101-2026-02`)
- Sinh viên (tra cứu kết quả đã công bố): `demo01`, `demo03`
