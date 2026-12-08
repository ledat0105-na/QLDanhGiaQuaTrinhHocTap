# PHASE 10.1.1 — ROLE-BASED UI & WORKFLOW PERMISSIONS FIX REPORT

Ngày hoàn thành: 2026-12-05 (nhánh `hailn`).  
Phạm vi: Sửa lỗi hiển thị tab/chức năng sai vai trò trên Swing Client (`InternshipView`, `ClientController`) theo báo cáo [POST_PHASE_10_1_BUSINESS_WORKFLOW_AUDIT.md](file:///c:/test/QLDanhGiaQuaTrinhHocTap/docs/POST_PHASE_10_1_BUSINESS_WORKFLOW_AUDIT.md). Không thay đổi DB schema, không sửa F1–F8, không xóa REST Controller/Socket action, không triển khai Phase 10.2.

---

## 1. Những file đã sửa / thêm mới

### File đã sửa
- [InternshipView.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/InternshipView.java):
  - Tách các hàm kiểm tra vai trò rõ ràng: `isPdt(role)` (chỉ `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`), `isAcademicPlanner(role)` (`GIAO_VU`), `canViewRoundsTab(role)`, `canCreateRound(role)`, `canViewEligibilityTab(role)`, `canViewCatalog(role)`, `canViewCourseClasses(role)`, `canViewWorkflow(role)`.
  - Trong `showSession(Session)`: rebuild `sessionTabs` để **ẩn hoàn toàn** các tab không thuộc phạm vi (`Đợt thực tập`, `Xét điều kiện`), chỉ hiện `Hồ sơ` cho mọi tài khoản, và cập nhật visibility của `createRound`, `catalog`, `courseClasses`, `workflow`, `submit`, `approve`, `reject`.
  - Trong `showLogin()`: reset `sessionTabs` về chỉ còn `Hồ sơ`, xóa dữ liệu phiên cũ (`clearWorkflowData()`), reset tất cả nút hành động về ẩn.
- [ClientController.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/main/java/vn/quanlythuctap/client/ClientController.java):
  - `signIn()` chỉ gọi `refreshPdtCatalog()` khi `canViewRoundsTab(role)`.
  - `refreshPdtCatalog()` chỉ tải `departments` khi `canViewEligibilityTab(role) || canCreateRound(role)` và **chỉ gọi `refreshEligibility()` khi `canViewEligibilityTab(role)`** (không tải dữ liệu xét điều kiện cho `TRUONG_KHOA` hoặc `GIAO_VU`).
  - Bổ sung guard ở `openAcademicCatalog()`, `openCourseClasses()`, `openWorkflow()`, `refreshEligibility()`.
- [client/build.gradle](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/build.gradle): Thêm task `:client:roleUiRbacSmoke`.

### File thêm mới
- [RoleUiRbacSmoke.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/client/src/test/java/vn/quanlythuctap/client/RoleUiRbacSmoke.java): Kiểm thử toàn bộ 15 vai trò, đăng xuất/đăng nhập liên tiếp trên cùng 1 cửa sổ, và Server-side RBAC.

---

## 2. Ma trận quyền trước và sau khi sửa

| Vai trò | Trước khi sửa (UI bị lỗi) | Sau khi sửa (UI đúng chuẩn) |
| --- | --- | --- |
| `SINH_VIEN` (`demo01`) | Thấy `Hồ sơ`, `Đợt thực tập` (Tạo đợt), `Xét điều kiện` (Thêm/Xóa/Lưu), `Danh mục học vụ`, `Quy trình`, `Nộp hồ sơ` | Chỉ thấy tab `Hồ sơ`, nút `Nộp hồ sơ`, `Quy trình & bàn giao` |
| `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO` | Thấy 3 tab + tất cả nút (gồm `Tạo đợt` dù server chặn) | Thấy `Hồ sơ`, `Đợt thực tập` (không có `Tạo đợt`), `Xét điều kiện`, `Danh mục học vụ`, `Lớp học phần`, `Quy trình & bàn giao` |
| `GIAO_VU` | Bị gộp vào `isPdt`, thấy cả tab `Xét điều kiện` | Thấy `Hồ sơ`, `Đợt thực tập` (có `Tạo đợt`), `Danh mục học vụ`, `Lớp học phần`, `Quy trình & bàn giao`; **ẩn** `Xét điều kiện` |
| `TRUONG_KHOA` | Thấy cả tab `Xét điều kiện`, `Danh mục học vụ` | Thấy `Hồ sơ` (`Duyệt`/`Từ chối`), `Đợt thực tập` (xem/duyệt, không có `Tạo đợt`), `Quy trình & bàn giao`; **ẩn** `Xét điều kiện` & `Danh mục học vụ` |
| `GIANG_VIEN_HUONG_DAN` | Thấy cả `Đợt thực tập`, `Xét điều kiện`, `Danh mục học vụ` | Chỉ thấy `Hồ sơ`, `Lớp học phần`, `Quy trình & bàn giao` |
| `DON_VI_THUC_TAP`, `NGUOI_QUAN_LY_THUC_TAP`, `NGUOI_HUONG_DAN`, `PHO_KHOA`, `NHAN_VIEN_CTSV`, `PHO_PHONG_CTSV`, `BAN_GIAM_HIEU` | Thấy cả `Đợt thực tập`, `Xét điều kiện`, `Danh mục học vụ` | Chỉ thấy `Hồ sơ`, `Quy trình & bàn giao` |
| `HANH_CHINH` | Thấy cả `Đợt thực tập`, `Xét điều kiện`, `Danh mục học vụ`, `Quy trình & bàn giao` | Chỉ thấy `Hồ sơ` (tác vụ văn bản nằm ở phân hệ Văn bản) |
| `QUAN_TRI` | Thấy 3 tab + toàn bộ nút | Thấy `Hồ sơ`, `Đợt thực tập` (có `Tạo đợt`), `Xét điều kiện`, `Danh mục học vụ`, `Lớp học phần`, `Quy trình & bàn giao` |

---

## 3. Kết quả kiểm thử (Chạy thực tế)

Lệnh chạy:
```powershell
.\gradlew.bat :client:roleUiRbacSmoke :client:academicWindowsUiSmoke :client:nhapDiemUiSmoke :client:workflowUiSmoke :server:academicSocketMigrationSmoke :server:phase91AcceptanceSmoke :server:phase9HardeningSmoke :server:unifiedSocketSmoke :server:rmiSmoke :server:apiSmoke :client:installDist :server:installUnifiedServerDist
```
Kết quả tổng hợp: **BUILD SUCCESSFUL in 1m 8s** (**12/12** task đều **PASS**).

### 3.1. Kết quả kiểm thử từng vai trò trong `RoleUiRbacSmoke` (15/15 vai trò PASS)
1. `demo01` (`SINH_VIEN`): **PASS**
2. `demo_pdt` (`NHAN_VIEN_DAO_TAO`): **PASS**
3. `demo_phophongpdt` (`PHO_PHONG_DAO_TAO`): **PASS**
4. `demo_giaovu` (`GIAO_VU`): **PASS**
5. `demo_truongkhoa` (`TRUONG_KHOA`): **PASS**
6. `demo_phokhoa` (`PHO_KHOA`): **PASS**
7. `demo_gv` (`GIANG_VIEN_HUONG_DAN`): **PASS**
8. `demo_donvi` (`DON_VI_THUC_TAP`): **PASS**
9. `demo_quanlytt` (`NGUOI_QUAN_LY_THUC_TAP`): **PASS**
10. `demo_huongdan` (`NGUOI_HUONG_DAN`): **PASS**
11. `demo_ctsv` (`NHAN_VIEN_CTSV`): **PASS**
12. `demo_phophongctsv` (`PHO_PHONG_CTSV`): **PASS**
13. `demo_hanhchinh` (`HANH_CHINH`): **PASS**
14. `demo_bgh` (`BAN_GIAM_HIEU`): **PASS**
15. `demo_admin` (`QUAN_TRI`): **PASS**

### 3.2. Kiểm thử đăng xuất / đăng nhập liên tiếp & Server-side RBAC
- **Sequential login → logout → login** cả 15 tài khoản trên **cùng 1 cửa sổ `InternshipView`**: Sau mỗi lần đăng xuất, `sessionTabs` reset về đúng 1 tab (`Hồ sơ`), `roundModel` và `eligibilityModel` về `0` dòng, không kế thừa tab hay quyền của tài khoản trước (**PASS**).
- **Server-side RBAC:** Gọi trực tiếp `SAVE_ELIGIBILITY` và `PLAN_ROUNDS` bằng token của `demo01` (`SINH_VIEN`) và `PLAN_ROUNDS` bằng token của `demo_hanhchinh` (`HANH_CHINH`) qua `UnifiedSocketClient` đều bị Server từ chối (`BusinessException`) (**PASS**).

### 3.3. Regression tests
- `:client:academicWindowsUiSmoke`, `:client:nhapDiemUiSmoke`, `:client:workflowUiSmoke`, `:server:academicSocketMigrationSmoke`, `:server:phase91AcceptanceSmoke`, `:server:phase9HardeningSmoke`, `:server:unifiedSocketSmoke`, `:server:rmiSmoke`, `:server:apiSmoke`, `:client:installDist`, `:server:installUnifiedServerDist` → Tất cả **PASS**.

---

## 4. Vấn đề còn chờ xác minh nghiệp vụ

- **RBAC-SRV-01 (Chờ xác minh nghiệp vụ):** Theo yêu cầu mục D, quyền `saveEligibility` của `GIAO_VU` trong [InternshipController.java](file:///c:/test/QLDanhGiaQuaTrinhHocTap/server/src/main/java/vn/quanlythuctap/server/controller/InternshipController.java) (dòng `187`) được **giữ nguyên** không thu hẹp trong đợt này để tránh phá vỡ hợp đồng hiện hữu; cần người phụ trách nghiệp vụ xác nhận lại trước khi siết ở Server.

---

## 5. Trạng thái Git

- Nhánh: `hailn` (không merge vào `main`).
- Commit hash sẽ được ghi nhận ngay sau khi commit và push lên `origin/hailn`.
