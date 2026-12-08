# FINAL ACCEPTANCE PHASE 10.4B — BÁO CÁO NGHIỆM THU TOÀN HỆ THỐNG

## 1. Branch & HEAD commit ban đầu
- **Branch:** `hailn` (tracking `origin/hailn`)
- **HEAD commit đầu pha:** `6b175468486b543c98f437ede04edf6ce4743efe` (Phase 10.4A.1)
- **Commit Phase 10.4A:** `46dae254e341aa6539b6183e24b0e78bb260b5e0`

## 2. Phiên bản Java
- **OpenJDK:** `17.0.21.1` (Eclipse Adoptium Temurin-17.0.21.1+2)

## 3. Phiên bản Gradle
- **Gradle:** `8.8`

## 4. Phiên bản MySQL
- **MySQL Client / Server:** `8.0.43` (`C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe`), service `MySQL80` đang ở trạng thái `Running`.
- **JDBC Driver:** `com.mysql:mysql-connector-j` (trong `server/build.gradle`).

## 5. Database thử nghiệm
- **Database mục tiêu:** `qltt_acceptance_test` (hoặc `quan_ly_thuc_tap` theo cấu hình `application.properties`).
- **Trạng thái truy cập:** `DB_USER` và `DB_PASSWORD` chưa được cấu hình trong biến môi trường (`Process` / `User` / `Machine`). Theo nguyên tắc bảo mật, không đoán mật khẩu và không ghi thông tin nhạy cảm.

## 6. Kết quả Migration (`database/tin_chi_so_bo.sql`)
- **Trạng thái thực thi live MySQL 8:** **BLOCKED** (thiếu `DB_USER`/`DB_PASSWORD` trong môi trường).
- **Kết quả rà soát tĩnh:** Script sử dụng `CREATE TABLE IF NOT EXISTS` cho 3 bảng (`cau_hinh_tin_chi_nganh`, `ho_so_tin_chi_sv`, `lich_su_tin_chi_sv`), `BIGINT` FK khớp `sinh_vien(id_sinh_vien)`, `ON DELETE RESTRICT ON UPDATE RESTRICT`, `CHECK` constraints, `ENUM`, `ENGINE=InnoDB`, không xóa/ghi đè dữ liệu cũ và chạy lại an toàn.

## 7. Kết quả kết nối Server – MySQL
- **Trạng thái live MySQL 8:** **BLOCKED** (chưa khởi động `UnifiedServerMain` chế độ `INTERNSHIP_MODE=mysql` do thiếu thông tin đăng nhập MySQL).
- **Lưu ý:** Toàn bộ smoke test bên dưới chạy trên `DemoStore` / Spring Boot test in-memory; không sử dụng kết quả `DemoStore` để thay thế cho xác nhận MySQL 8 live.

## 8. Kết quả Bước 1 (qua `Step1And11CreditEligibilitySmoke` & `WorkflowWindow`)
- **Trạng thái (Socket + DemoStore):** **PASS**
  - Chọn ngành/lớp (`CTK02`), `CHUA_NHAP`, thiếu ngưỡng → `CAN_KIEM_TRA`.
  - Phó phòng (`demo_phophongpdt`) cấu hình ngưỡng `110` (không hardcode 105); `NHAN_VIEN_DAO_TAO`, `QUAN_TRI`, `GIAO_VU` bị từ chối khi gọi `WF_CREDIT_THRESHOLD_SAVE`.
  - Từ chối tín chỉ âm (`-5`); `< 110` → `KHONG_DAT`; `>= 110` → `DAT` (`CHO_XAC_MINH`).
  - Phó phòng trả lại kèm lý do (`TU_CHOI`), nhân viên nhập lại (`116`), Phó phòng xác minh (`DA_XAC_MINH`), cấm ghi đè trực tiếp sau xác minh.
  - Ghi nhận đầy đủ audit history (`WF_CREDIT_HISTORY`), giữ nguyên trạng thái sau `LOGOUT`/`LOGIN` lại.
- **Trạng thái (Swing UI thủ công + MySQL 8 live):** **BLOCKED** (cần credentials MySQL 8 + thao tác desktop tương tác).

## 9. Kết quả Bước 11 (qua `Step1And11CreditEligibilitySmoke`)
- **Trạng thái (Socket + DemoStore):** **PASS**
  - Từ chối nộp hồ sơ khi `CAN_KIEM_TRA`, `KHONG_DAT`, chưa xác minh (`CHO_XAC_MINH`), hoặc chưa bàn giao về Khoa (`BAN_GIAO_KHOA`).
  - Cho phép `demo02` (sau khi hoàn tất Giai đoạn 1) và `demo01` kiểm tra `WF_STUDENT_SUBMISSION_CHECK` (`qualified=true`) và nộp hồ sơ (`SUBMIT_DOSSIER`) không cần tải bảng điểm/minh chứng tín chỉ.
- **Trạng thái (Swing UI thủ công + MySQL 8 live):** **BLOCKED**.

## 10. Bảng kết quả E2E 34 bước (`Quy_Trinh_Kiem_Thu_E2E_34_Buoc.docx`)
*(Lưu ý: Không tuyên bố PASS qua Swing UI + MySQL 8 live khi chưa thực hiện tương tác đầy đủ từng cửa sổ trên MySQL thật; cột trạng thái dưới đây phản ánh đúng thực tế môi trường hiện tại.)*

| Giai đoạn | Bước | Tài khoản | Mô tả ngắn | Trạng thái Swing UI + MySQL live | Bằng chứng tự động tương đương (DemoStore/Service/Socket) |
|---|---|---|---|---|---|
| 1 | 1 | `demo_pdt` | Nhập tín chỉ theo ngành/lớp & đề xuất SV đạt | **BLOCKED** (thiếu MySQL creds) | `Step1And11CreditEligibilitySmoke` (**PASS** trên Socket) |
| 1 | 2–4 | `demo_pdt`, `demo_phophongpdt`, `demo_ctsv`, `demo_phophongctsv` | Xét sơ bộ 2 cấp HV & CTSV, bàn giao Khoa | **NOT_RUN** (UI+MySQL) | `WorkflowSlideSmoke`, `Step1And11CreditEligibilitySmoke` (**PASS**) |
| 2 | 5–10 | `demo_giaovu`, `demo_phokhoa`, `demo_truongkhoa`, `demo_pdt` | Tạo, thẩm định, duyệt, mở đợt & xét ĐK vào đợt | **NOT_RUN** (UI+MySQL) | `WorkflowSlideSmoke`, `ApiSmoke` (**PASS**) |
| 3 | 11 | `demo01` / `demo02` | Làm mới & nộp hồ sơ thực tập (không cần tải bảng điểm) | **BLOCKED** (thiếu MySQL creds) | `Step1And11CreditEligibilitySmoke` (**PASS** trên Socket) |
| 3 | 12–17 | `demo_giaovu`, `demo_pdt`, `demo_ctsv`, `demo_phokhoa`, `demo_truongkhoa` | Phân công GVHD, vòng 1, xác minh 2 cấp, vòng 2, duyệt đi TT | **NOT_RUN** (UI+MySQL) | `WorkflowSlideSmoke`, `ApiSmoke` (**PASS**) |
| 4 | 18–23 | `demo_giaovu`, `demo_truongkhoa`, `demo_hanhchinh`, `demo_donvi`, `demo01`, `demo_ctsv`, `demo_huongdan` | Giấy giới thiệu, đóng dấu, tiếp nhận, ký Đề cương 3 bên | **NOT_RUN** (UI+MySQL) | `VanBanSmoke`, `WorkflowSlideSmoke` (**PASS**) |
| 5 | 24–28 | `demo_giaovu`, `demo_quanlytt`, `demo01`, `demo_huongdan`, `demo_donvi` | Tiêu chí, lịch biểu, nhật ký, phiếu chấm, xác nhận đơn vị | **NOT_RUN** (UI+MySQL) | `TrackingApiSmoke`, `WorkflowSlideSmoke` (**PASS**) |
| 6 | 29–34 | `demo01`, `demo_giaovu`, `demo_phokhoa`, `demo_truongkhoa`, `demo_pdt`, `demo_bgh` | Báo cáo cuối kỳ, checklist, duyệt kết quả, ghi nhận, Dashboard | **NOT_RUN** (UI+MySQL) | `WorkflowSlideSmoke` (**PASS**) |

## 11. Kết quả B1 và B2
- **B1 (GVHD nhập điểm → PĐT duyệt & công bố → SV tra cứu):** `:server:duyetCongBoSmoke` (`DUYET_CONG_BO_API_SMOKE_OK`) & `:server:nhapDiemSmoke` (`HAI Socket smoke OK: 53 assertions`) — **PASS** (chế độ test in-memory).
- **B2 (`demo_admin` thử ký Giấy giới thiệu hoặc phê duyệt kết quả Khoa bị từ chối):** `:server:vanbanSmoke` (`PASS VB SOCKET`), `:server:step1And11CreditSmoke` (`TRACKING_FACULTY_APPROVE` từ chối `demo_admin`), `:server:workflowSlideSmoke` — **PASS**.

## 12. Kết quả Regression Test toàn hệ thống
Lệnh chạy (`$env:INTERNSHIP_PASS_THRESHOLD = '5.0'`):
```powershell
.\gradlew.bat :server:step1And11CreditSmoke :server:workflowSocketMigrationSmoke :client:workflowWindowSocketUiSmoke :client:workflowUiSmoke :client:roleUiRbacSmoke :server:workflowSlideSmoke :server:apiSmoke :server:trackingSmoke :server:academicSocketMigrationSmoke :server:unifiedSocketSmoke :server:phase91AcceptanceSmoke :server:phase9HardeningSmoke :server:duyetCongBoSmoke :server:vanbanSmoke :server:nhapDiemSmoke :client:installDist :server:installUnifiedServerDist
```
- **Kết quả:** `BUILD SUCCESSFUL in 1m 52s` — **17/17 tasks PASS**:
  - `:server:step1And11CreditSmoke` — PASS
  - `:server:workflowSocketMigrationSmoke` — PASS
  - `:client:workflowWindowSocketUiSmoke` — PASS
  - `:client:workflowUiSmoke` — PASS
  - `:client:roleUiRbacSmoke` — PASS
  - `:server:workflowSlideSmoke` — PASS
  - `:server:apiSmoke` — PASS
  - `:server:trackingSmoke` — PASS
  - `:server:academicSocketMigrationSmoke` — PASS
  - `:server:unifiedSocketSmoke` — PASS
  - `:server:phase91AcceptanceSmoke` — PASS
  - `:server:phase9HardeningSmoke` — PASS
  - `:server:duyetCongBoSmoke` — PASS
  - `:server:vanbanSmoke` — PASS
  - `:server:nhapDiemSmoke` — PASS
  - `:client:installDist`, `:server:installUnifiedServerDist` — PASS

## 13. Kết quả nhiều Client đồng thời
- `:server:phase9HardeningSmoke`: `12 clients, 120 requests in 975 ms (123.1 req/s), heap delta=7782 KB` — **PASS**.
- `:server:workflowSocketMigrationSmoke`: 18 concurrent requests trên 6 threads kiểm tra `requestId` correlation — **PASS**.
- `:server:unifiedSocketSmoke`: multi-client, idempotency, invalid framing, admin kick — **PASS**.

## 14. Lỗi phát hiện và cách sửa trong Phase 10.4B
- Trong `Step1And11CreditEligibilitySmoke.java`, khi bổ sung kiểm thử `LOGOUT`/`LOGIN` lại cho `demo_pdt`, biến `pdt` được gán lại khiến lambda trong `assertRejected` báo lỗi biên dịch (`effectively final`). Đã sửa bằng biến `Session pdt2 = login(...)`.

## 15. Danh sách file thay đổi trong Phase 10.4B
- `server/src/test/java/vn/quanlythuctap/server/Step1And11CreditEligibilitySmoke.java` (bổ sung kiểm thử Phó phòng trả lại `TU_CHOI`, logout/login lại giữ trạng thái, B2 `demo_admin` bị từ chối `TRACKING_FACULTY_APPROVE`)
- `docs/FINAL_ACCEPTANCE_PHASE_10_4B_REPORT.md` (mới)

## 16. Bằng chứng kiểm thử
- Log Gradle chạy 17 tasks: exit code `0`, `BUILD SUCCESSFUL in 1m 52s` (tất cả 17/17 tasks PASS).

## 17. Các trường hợp BLOCKED và NOT_RUN
- **BLOCKED:**
  - Chạy thực tế `database/tin_chi_so_bo.sql` trên MySQL 8 (`qltt_acceptance_test` / `quan_ly_thuc_tap`) và khởi động `UnifiedServerMain` với `INTERNSHIP_MODE=mysql` do `DB_USER` và `DB_PASSWORD` chưa được cấu hình trong môi trường.
- **NOT_RUN:**
  - Thực hiện thủ công từng bước E2E 34 bước qua cửa sổ Swing UI kết nối MySQL 8 live.

## 18. Kết luận nghiệm thu
- **Tầng logic, RBAC, Socket, Swing UI (chế độ test/DemoStore) và toàn bộ regression suite (17 tasks):** **ĐẠT (PASS)**, không có lỗi hồi quy trên F1–F8, Bước 2–10, 12–34, B1/B2.
- **Tích hợp MySQL 8 live & E2E 34 bước thủ công trên Swing UI + MySQL:** **CHƯA ĐỦ ĐIỀU KIỆN XÁC NHẬN** (BLOCKED bởi thiếu `DB_USER`/`DB_PASSWORD` trong môi trường). Cần người dùng chạy migration & UAT cuối với tài khoản MySQL nội bộ trước khi quyết định push/merge.

## 19. HEAD commit cuối cùng & Trạng thái working tree
- Xem phần kết quả bàn giao cuối cùng trên nhánh `hailn` (KHÔNG push, KHÔNG merge).
