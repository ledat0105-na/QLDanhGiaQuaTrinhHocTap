# PHASE 10.4A — ĐIỀU CHỈNH BƯỚC 1 VÀ BƯỚC 11: NHẬP TÍN CHỈ VÀ XÉT ĐIỀU KIỆN SINH VIÊN

## 1. Hiện trạng trước khi thay đổi
- **Branch / Base commit:** `hailn` @ `726ce0387a2e5db90431f7bf6626a220297677d1`.
- **Bước 1:** `WorkflowWindow` (chế độ `Xét sơ bộ`) hiển thị tất cả sinh viên trong một danh sách phẳng, chưa cho chọn theo ngành/lớp, chưa có bảng nhập số tín chỉ tích lũy thủ công, chưa có cấu hình ngưỡng tín chỉ theo ngành (tránh hardcode 105), và chưa có xác minh 2 cấp cho dữ liệu tín chỉ.
- **Bước 11:** `WorkflowFlow.requireQualified(...)` chỉ kiểm tra `transferred`, `DAO_TAO=DAT`, `CTSV=DAT`; `ClientController.openSubmission()` chưa hiển thị lý do cụ thể khi sinh viên chưa nhập tín chỉ, không đạt tín chỉ, chưa được Phó phòng Đào tạo xác minh, hoặc chưa được bàn giao về Khoa.

## 2. Những nghiệp vụ đã thay đổi tại Bước 1
1. **Cấu hình ngưỡng tín chỉ theo ngành (không hardcode 105):**
   - Bổ sung `cau_hinh_tin_chi_nganh` (và fallback tùy chọn qua biến môi trường `INTERNSHIP_DEFAULT_MIN_CREDITS` nếu được cấu hình). Nếu chưa có ngưỡng áp dụng, hệ thống tự động trả trạng thái `CAN_KIEM_TRA` (không tự động cho `DAT`).
2. **Nhập tín chỉ thủ công theo Ngành / Lớp (`NHAN_VIEN_DAO_TAO`):**
   - `WorkflowWindow` (chế độ `Xét sơ bộ` cho `NHAN_VIEN_DAO_TAO` và `PHO_PHONG_DAO_TAO`) hiển thị panel chọn Ngành, Lớp, Ngưỡng tín chỉ yêu cầu và bảng sinh viên thuộc lớp (`MSSV`, `Họ tên`, `Ngành`, `Lớp`, `Tín chỉ tích lũy`, `Ngưỡng`, `Kết quả`, `Xác minh`, `Người nhập`, `Cập nhật`).
   - Server tự động đối chiếu và tính `CHUA_NHAP` / `DAT` / `KHONG_DAT` / `CAN_KIEM_TRA`, đặt `trang_thai_xac_minh = CHO_XAC_MINH` (không tự động xác minh), lưu lịch sử thay đổi (`lich_su_tin_chi_sv`) và từ chối số âm hoặc ghi đè trực tiếp dữ liệu đã `DA_XAC_MINH`.
3. **Cấp duyệt thứ hai (`PHO_PHONG_DAO_TAO`) & Đề xuất (`DE_XUAT`):**
   - Phó phòng Đào tạo xác minh đạt (`DA_XAC_MINH`) hoặc trả lại kèm lý do (`TU_CHOI`).
   - Nhân viên Phòng Đào tạo chỉ gửi `DE_XUAT` (`WF_CREDIT_PROPOSE` / `WF_PRELIMINARY`) cho các sinh viên có kết quả tín chỉ `DAT` và đã `DA_XAC_MINH`.
   - Không yêu cầu sinh viên đăng nhập để tải bảng điểm hay minh chứng tín chỉ.

## 3. Những nghiệp vụ đã thay đổi tại Bước 11
- `WorkflowFlow.requireQualified(store, student)` kiểm tra đầy đủ trạng thái tín chỉ (`CHUA_NHAP`, `KHONG_DAT`, `CAN_KIEM_TRA`, `creditVerified != DA_XAC_MINH`) và trạng thái bàn giao về Khoa (`transferred`, `DAO_TAO=DAT`, `CTSV=DAT`), trả về lý do từ chối rõ ràng cho từng trường hợp.
- Bổ sung Socket action `WF_STUDENT_SUBMISSION_CHECK` để `ClientController.openSubmission()` kiểm tra và hiển thị lý do từ chối ngay khi sinh viên bấm `Nộp hồ sơ`, đồng thời giữ nguyên toàn bộ form và thao tác nộp hồ sơ khi đủ điều kiện (không yêu cầu tải minh chứng tín chỉ).

## 4. Danh sách file được sửa / thêm
- `database/tin_chi_so_bo.sql` (mới — migration an toàn `CREATE TABLE IF NOT EXISTS`)
- `server/src/main/java/vn/quanlythuctap/server/model/WorkflowStore.java` (sửa)
- `server/src/main/java/vn/quanlythuctap/server/model/DemoStore.java` (sửa)
- `server/src/main/java/vn/quanlythuctap/server/model/MysqlStore.java` (sửa)
- `server/src/main/java/vn/quanlythuctap/server/model/WorkflowFlow.java` (sửa)
- `server/src/main/java/vn/quanlythuctap/server/model/WorkflowProcessService.java` (sửa)
- `server/src/main/java/vn/quanlythuctap/server/socket/WorkflowSocketHandlers.java` (sửa)
- `server/src/main/java/vn/quanlythuctap/server/socket/RequestDispatcher.java` (sửa)
- `client/src/main/java/vn/quanlythuctap/client/WorkflowWindow.java` (sửa)
- `client/src/main/java/vn/quanlythuctap/client/ClientController.java` (sửa)
- `server/src/test/java/vn/quanlythuctap/server/Step1And11CreditEligibilitySmoke.java` (mới)
- `server/build.gradle` (sửa)
- `docs/PHASE_10_4A_LIMITED_STEP_1_11_REPORT.md` (mới)

## 5. Thay đổi Database
- Thêm 3 bảng mới trong `database/tin_chi_so_bo.sql`: `cau_hinh_tin_chi_nganh`, `ho_so_tin_chi_sv`, `lich_su_tin_chi_sv`.
- Không sửa/xóa bảng hiện có, không gắn bắt buộc với `id_dot`, không xóa dữ liệu cũ.

## 6. Quyền của từng vai trò (RBAC phía Server)
- `NHAN_VIEN_DAO_TAO`: Xem danh sách tín chỉ theo ngành/lớp, cấu hình ngưỡng (`WF_CREDIT_THRESHOLD_SAVE`), nhập/cập nhật tín chỉ (`WF_CREDIT_SAVE`), gửi đề xuất SV đạt (`WF_CREDIT_PROPOSE`). Không được tự xác minh (`WF_CREDIT_VERIFY`).
- `PHO_PHONG_DAO_TAO`: Xem danh sách, cấu hình ngưỡng, thực hiện xác minh đạt / trả lại (`WF_CREDIT_VERIFY`).
- `SINH_VIEN`: Không được nhập/xác minh tín chỉ; được gọi `WF_STUDENT_SUBMISSION_CHECK` và `SUBMIT_DOSSIER` (khi đã đạt & được bàn giao).
- `QUAN_TRI`, `GIAO_VU`, `CTSV`, v.v.: Không có quyền nhập hoặc xác minh tín chỉ.

## 7. Kết quả kiểm thử (Bước 1 & Bước 11)
- `:server:step1And11CreditSmoke`: **PASS**
  - Kiểm tra chọn ngành/lớp (`CTK02`), `CHUA_NHAP`, thiếu ngưỡng → `CAN_KIEM_TRA`, cấu hình ngưỡng `110`, từ chối tín chỉ âm (`-5`), `< 110` → `KHONG_DAT`, `>= 110` → `DAT` (`CHO_XAC_MINH`), Phó phòng xác minh → `DA_XAC_MINH`, cấm ghi đè trực tiếp sau xác minh, audit history, RBAC (`demo_admin`, `demo02`, `demo_giaovu`, `demo_pdt` tự duyệt bị từ chối).
  - Kiểm tra Bước 11: từ chối `CAN_KIEM_TRA`, `KHONG_DAT`, chưa xác minh, chưa bàn giao; cho phép nộp hồ sơ sau khi đủ điều kiện & bàn giao mà không cần tải minh chứng tín chỉ (`demo02` và `demo01`).

## 8. Kết quả kiểm thử hồi quy
Lệnh chạy (`$env:INTERNSHIP_PASS_THRESHOLD = '5.0'`):
```powershell
.\gradlew.bat :server:step1And11CreditSmoke :server:workflowSocketMigrationSmoke :client:workflowWindowSocketUiSmoke :client:workflowUiSmoke :client:roleUiRbacSmoke :server:workflowSlideSmoke :server:apiSmoke :server:trackingSmoke :server:academicSocketMigrationSmoke :server:unifiedSocketSmoke :client:installDist :server:installUnifiedServerDist
```
- **Kết quả:** `BUILD SUCCESSFUL in 1m 36s` — toàn bộ 12 tasks đều **PASS** (`step1And11CreditSmoke`, `workflowSocketMigrationSmoke`, `workflowWindowSocketUiSmoke`, `workflowUiSmoke`, `roleUiRbacSmoke`, `workflowSlideSmoke`, `apiSmoke`, `trackingSmoke`, `academicSocketMigrationSmoke`, `unifiedSocketSmoke`, `client:installDist`, `server:installUnifiedServerDist`).
- Không làm gãy các bước 2–10, 12–34 hay B1/B2 trong các bộ kiểm thử hiện có.

## 9. Những phần chưa kiểm thử được
- Chưa chạy kiểm thử trực tiếp trên MySQL 8 live với script `database/tin_chi_so_bo.sql` (các kiểm thử chạy trên `DemoStore` và luồng Socket/Spring Boot test).
- Chưa chạy lại thủ công toàn bộ 34 bước E2E qua giao diện Swing từng cửa sổ một (chỉ xác minh Bước 1, Bước 11 và các smoke test hồi quy tự động).

## 10. Git
- Commit và push trên nhánh `hailn` (xem commit hash ở phần kết quả cuối cùng).
