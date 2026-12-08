# PHASE 10.4A.1 — RÀ SOÁT PHÂN QUYỀN VÀ XÁC NHẬN MIGRATION

## 1. Thông tin chung
- **Branch:** `hailn`
- **Base commit trước điều chỉnh:** `46dae254e341aa6539b6183e24b0e78bb260b5e0`
- **Phạm vi:** Điều chỉnh RBAC cho `WF_CREDIT_THRESHOLD_SAVE` (chỉ `PHO_PHONG_DAO_TAO`), rà soát migration `database/tin_chi_so_bo.sql` cho MySQL 8, cập nhật kiểm thử và chạy lại hồi quy.

## 2. Điều chỉnh RBAC cấu hình ngưỡng tín chỉ (`WF_CREDIT_THRESHOLD_SAVE`)
- **Server Socket Handler (`WorkflowSocketHandlers.saveCreditThreshold`):** chỉ cho phép `PHO_PHONG_DAO_TAO` (`requireRole(actor, "PHO_PHONG_DAO_TAO")`).
- **Store layer (`DemoStore.saveCreditThreshold`, `MysqlStore.saveCreditThreshold`):** đồng bộ kiểm tra chỉ `PHO_PHONG_DAO_TAO` được phép lưu ngưỡng tín chỉ; `NHAN_VIEN_DAO_TAO`, `QUAN_TRI`, `GIAO_VU`, `SINH_VIEN` và các vai trò khác bị từ chối ở Server.
- **Client UI (`WorkflowWindow.refreshCreditPanel`):** ẩn nút `Lưu ngưỡng` và đặt ô nhập ngưỡng chỉ đọc (`setEditable(false)`) khi không phải `PHO_PHONG_DAO_TAO`.
- **Phân quyền đầy đủ sau điều chỉnh:**
  - `NHAN_VIEN_DAO_TAO`: xem danh sách (`WF_CREDIT_CLASS_VIEW`), nhập/cập nhật tín chỉ (`WF_CREDIT_SAVE`), gửi đề xuất SV đạt đã xác minh (`WF_CREDIT_PROPOSE`). Không được cấu hình ngưỡng hoặc xác minh.
  - `PHO_PHONG_DAO_TAO`: cấu hình ngưỡng (`WF_CREDIT_THRESHOLD_SAVE`), xác minh đạt hoặc trả lại kèm lý do (`WF_CREDIT_VERIFY`).
  - `QUAN_TRI`: không có quyền cấu hình ngưỡng chuyên môn, nhập tín chỉ, xác minh hay đề xuất.

## 3. Rà soát Migration MySQL 8 (`database/tin_chi_so_bo.sql`)
- **Môi trường:** `mysql.exe` phiên bản `8.0.43` và service `MySQL80` đang chạy, nhưng thông tin đăng nhập DB (`DB_USER` / `DB_PASSWORD`) chưa được cấu hình trong phiên shell hiện tại nên **chưa chạy thực tế trên MySQL 8 live**.
- **Rà soát tĩnh cú pháp & cấu trúc:**
  - Sử dụng `CREATE TABLE IF NOT EXISTS` cho cả 3 bảng (`cau_hinh_tin_chi_nganh`, `ho_so_tin_chi_sv`, `lich_su_tin_chi_sv`), đảm bảo an toàn idempotent khi bảng đã tồn tại, không xóa hay ghi đè dữ liệu cũ.
  - Khóa chính & khóa ngoại: `id_sinh_vien BIGINT NOT NULL` khớp `sinh_vien(id_sinh_vien)`, `ON DELETE RESTRICT ON UPDATE RESTRICT`, `ENGINE=InnoDB` đồng bộ với `database/csdl_quan_ly_thuc_tap_sv.sql`.
  - Chỉ mục: `UNIQUE KEY uq_cau_hinh_tin_chi_nganh (nganh)` và `KEY ix_lich_su_tin_chi_sv (id_sinh_vien, thoi_gian)`.
  - Ràng buộc dữ liệu: `CHECK (so_tin_chi_yeu_cau > 0)`, `CHECK (so_tin_chi IS NULL OR so_tin_chi >= 0)` (được MySQL 8.0.16+ thực thi), `ENUM` khớp chính xác các trạng thái xử lý trong `MysqlStore`.

## 4. Các file đã sửa / thêm
- `server/src/main/java/vn/quanlythuctap/server/socket/WorkflowSocketHandlers.java`
- `server/src/main/java/vn/quanlythuctap/server/model/DemoStore.java`
- `server/src/main/java/vn/quanlythuctap/server/model/MysqlStore.java`
- `client/src/main/java/vn/quanlythuctap/client/WorkflowWindow.java`
- `server/src/test/java/vn/quanlythuctap/server/Step1And11CreditEligibilitySmoke.java`
- `docs/PHASE_10_4A_1_RBAC_MIGRATION_REVIEW.md`

## 5. Kết quả kiểm thử (sau chỉnh sửa cuối cùng)
Lệnh chạy (`$env:INTERNSHIP_PASS_THRESHOLD = '5.0'`):
```powershell
.\gradlew.bat :server:step1And11CreditSmoke :server:workflowSocketMigrationSmoke :client:workflowWindowSocketUiSmoke :client:workflowUiSmoke :client:roleUiRbacSmoke :server:workflowSlideSmoke :server:apiSmoke :server:trackingSmoke :server:academicSocketMigrationSmoke :server:unifiedSocketSmoke :client:installDist :server:installUnifiedServerDist
```
- **Kết quả:** `BUILD SUCCESSFUL in 1m 28s` — toàn bộ 12 tasks đều **PASS**.
- **Chi tiết kiểm thử bổ sung trong `Step1And11CreditEligibilitySmoke`:**
  - `NHAN_VIEN_DAO_TAO` (`demo_pdt`) gọi `WF_CREDIT_THRESHOLD_SAVE` → bị từ chối.
  - `QUAN_TRI` (`demo_admin`) gọi `WF_CREDIT_THRESHOLD_SAVE` → bị từ chối.
  - `GIAO_VU` (`demo_giaovu`) gọi `WF_CREDIT_THRESHOLD_SAVE` → bị từ chối.
  - `PHO_PHONG_DAO_TAO` (`demo_phophongpdt`) gọi `WF_CREDIT_THRESHOLD_SAVE` → thành công.
  - `NHAN_VIEN_DAO_TAO` vẫn nhập/cập nhật tín chỉ và gửi đề xuất bình thường; toàn bộ kiểm thử Bước 1 & Bước 11 trước đó và các smoke test hồi quy đều PASS.

## 6. Giới hạn phạm vi & Phần chưa kiểm thử
- Chưa chạy thực tế `database/tin_chi_so_bo.sql` trên MySQL 8 live (do chưa cấu hình `DB_USER`/`DB_PASSWORD` trong shell).
- Chưa chạy thủ công toàn bộ E2E 34 bước qua Swing UI; chỉ kiểm thử Bước 1, Bước 11 và các smoke test hồi quy tự động.
