# POST-PHASE 10.1 BUSINESS & WORKFLOW RBAC AUDIT REPORT

Ngày kiểm tra: 2026-12-05 (nhánh `hailn`).  
Phạm vi: **Chỉ kiểm tra (Audit)** sau phản ánh lỗi hiển thị tab **Xét điều kiện** trên tài khoản sinh viên `demo01`. Không sửa code, không đổi DB, không đặt quy trình mới.

---

## 1. Xác nhận nguyên nhân gốc rễ lỗi `demo01` (`SINH_VIEN`)

Khi `demo01` đăng nhập vào `ClientMain`, giao diện `InternshipView` hiển thị:
- Tab **Xét điều kiện** (kèm nút **Thêm tiêu chí**, **Xóa tiêu chí**, **Lưu kết quả xét**, **Tải kết quả**, ComboBox **Sinh viên**, ComboBox **Đợt thực tập**, ô **Lý do kết luận**).
- Tab **Đợt thực tập** (kèm nút **Tạo đợt**, **Làm mới danh sách đợt**).
- Nút **Danh mục học vụ**.

**Nguyên nhân trực tiếp trong mã nguồn:**
- `InternshipView` (`client/.../InternshipView.java:179-182`) khởi tạo cố định cả 3 tab (`Hồ sơ`, `Đợt thực tập`, `Xét điều kiện`) vào `sessionTabs`.
- Hàm `InternshipView.showSession(Session)` (`InternshipView.java:198-209`) chỉ bật/tắt `submit`, `approve`, `reject`, `courseClasses`, nhưng **không hề ẩn/gỡ bỏ tab `Đợt thực tập` và tab `Xét điều kiện`**, và đặt cứng `catalog.setVisible(true)` (`dòng 203`).

---

## 2. Danh sách chi tiết các lỗi phân quyền & luồng nghiệp vụ phát hiện

| Mã lỗi | Mức độ | File / Class / Method (Dòng) | Mô tả hiện trạng | Role hiện tại thấy / làm được | Role đúng theo F1–F8 |
| --- | --- | --- | --- | --- | --- |
| **RBAC-UI-01** | **CRITICAL** | `InternshipView.java` → `InternshipView()` (179–181), `showSession(Session)` (198–209) | Tab `Xét điều kiện` (nút `addCriterion`, `removeCriterion`, `saveEligibility`, `eligibilityStudent`, `eligibilityRound`, `eligibilityReason`) không bị ẩn khi đăng nhập vai trò không có quyền. | **Tất cả 15 vai trò** (gồm `SINH_VIEN` `demo01`, `DON_VI_THUC_TAP`, `HANH_CHINH`, `CTSV`, `TRUONG_KHOA`, v.v.) | Chỉ nhóm Học vụ xét điều kiện (`NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `QUAN_TRI`). Tuyệt đối **không** hiển thị cho `SINH_VIEN` và các vai trò ngoài phạm vi. |
| **RBAC-UI-02** | **HIGH** | `InternshipView.java` → `InternshipView()` (180), `showSession(Session)` (198–209) | Tab `Đợt thực tập` (nút `createRound`, `refreshRounds`, `roundTable`) hiển thị cho mọi vai trò. | **Tất cả 15 vai trò** (gồm `SINH_VIEN`, `DON_VI_THUC_TAP`, `HANH_CHINH`) | Chỉ nhóm lập/duyệt/theo dõi đợt (`GIAO_VU`, `TRUONG_KHOA`, `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `QUAN_TRI`). Nút `createRound` chỉ dành cho `GIAO_VU`, `QUAN_TRI`. |
| **RBAC-UI-03** | **HIGH** | `InternshipView.java` → `showSession(Session)` (203) | `catalog.setVisible(true);` bật cứng nút **Danh mục học vụ** cho mọi tài khoản (kể cả `SINH_VIEN`, `DON_VI_THUC_TAP`, `HANH_CHINH`). | **Tất cả 15 vai trò** | Chỉ nhóm Học vụ/Khoa/Giảng viên (`NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `GIAO_VU`, `QUAN_TRI`; hoặc `GIANG_VIEN_HUONG_DAN` / `TRUONG_KHOA` chỉ xem). Không hiện cho `SINH_VIEN`, `DON_VI_THUC_TAP`, `HANH_CHINH`. |
| **RBAC-UI-04** | **MEDIUM** | `InternshipView.java` → `showSession(Session)` (123, 198–209) | Nút `workflow` (**Quy trình & bàn giao**) luôn hiển thị cho cả `HANH_CHINH`, dù `AuthApiController.java:105` loại trừ `HANH_CHINH` khỏi luồng này (Hành chính chỉ xử lý văn bản). | **Tất cả 15 vai trò** (gồm `HANH_CHINH`) | Mọi vai trò trừ `HANH_CHINH`. |
| **RBAC-UI-05** | **MEDIUM** | `InternshipView.java` → `isPdt(String)` (357–359) & `ClientController.java` → `signIn()` (131–132) | `isPdt` gộp `GIAO_VU` (Khoa) chung với `NHAN_VIEN_DAO_TAO` / `PHO_PHONG_DAO_TAO` (Phòng Đào tạo); `signIn` gọi `refreshPdtCatalog()` cho `TRUONG_KHOA`, khiến `TRUONG_KHOA` thấy tab `Xét điều kiện` dù không được phép xét điều kiện. | `GIAO_VU` bị gắn nhãn PĐT; `TRUONG_KHOA` thấy tab `Xét điều kiện` | Tách rõ: **Phòng Đào tạo** (`NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`) thực hiện xét điều kiện học vụ; **Khoa** (`GIAO_VU` tạo đợt, `TRUONG_KHOA` duyệt đợt/hồ sơ). |
| **RBAC-SRV-01** | **MEDIUM** | `InternshipController.java` → `students()` (120), `eligibility()` (132), `saveEligibility()` (187) | Server cho phép `"GIAO_VU"` gọi `saveEligibility` (lưu kết quả xét điều kiện). Theo F1 chuẩn, sơ tuyển & xét điều kiện học vụ do Phòng Đào tạo thực hiện trước khi bàn giao danh sách cho Khoa tạo đợt. | `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `GIAO_VU`, `QUAN_TRI` | Xem xét giới hạn `saveEligibility` chỉ cho `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `QUAN_TRI` (cần xác nhận không làm gãy `RmiSmoke` trước khi siết). |

---

## 3. Kết quả kiểm tra Server-side RBAC & Giới hạn dữ liệu (Data Scoping)

1. **Server-side RBAC (`InternshipController.java:66-212`):**
   - **Đạt an toàn nền:** Khi `SINH_VIEN` (`demo01`) gọi `planRounds`, `departments`, `students`, `eligibility`, `createPlanRound`, `changePlanRoundStatus`, `saveEligibility`, `decide`, Server đều gọi `requireRole(...)` và chặn với `BusinessException` (`FORBIDDEN`).
   - **Điểm cần lưu ý:** Lỗi `demo01` thấy tab **Xét điều kiện** là **lỗi rò rỉ giao diện phía Client (UI RBAC)**; dữ liệu từ Server không bị lộ ra cho sinh viên (vì `ClientController.signIn` không gọi `refreshPdtCatalog()` cho sinh viên nên các bảng/combobox ở 2 tab đó rỗng, nhưng nút thao tác vẫn hiện trên UI).
2. **Giới hạn dữ liệu theo người dùng (`DemoStore.java:273`, `MysqlStore.java`):**
   - `dossiers(accountId)` chỉ trả về hồ sơ thuộc sở hữu của `SINH_VIEN`, hoặc được phân công cho `GIANG_VIEN_HUONG_DAN`, hoặc trong phạm vi Khoa của `GIAO_VU`/`TRUONG_KHOA`/`PHO_KHOA`, hoặc đơn vị của `DON_VI_THUC_TAP`.
   - `AcademicSocketHandlers.java`: Đã kiểm tra RBAC theo đúng từng vai trò ở cả `CATALOG_*`, `COURSE_CLASS_*`, `TEACHER_LIST`, `CLASS_ROSTER_*`.
3. **Sub-windows (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`):**
   - Có cờ `canEdit` ẩn/khóa các nút tạo/sửa/gán/đổi trạng thái đối với vai trò không có quyền chỉnh sửa.

---

## 4. Đối chiếu luồng nghiệp vụ F1–F8 (`docs/DOI_CHIEU_TOAN_BO_SLIDE.md`)

Luồng F1 chuẩn trong tài liệu dự án:
1. **Nhà trường (PĐT / CTSV) đề xuất & sơ tuyển (`WorkflowProcessService.preliminary`):** `NHAN_VIEN_DAO_TAO` / `NHAN_VIEN_CTSV` đề xuất, hai phòng sơ tuyển độc lập, `PHO_PHONG_*` xử lý ngoại lệ, bàn giao danh sách đạt cho Khoa (`BAN_GIAO_KHOA`).
2. **Khoa tạo & công bố đợt (`GIAO_VU` tạo đợt → `TRUONG_KHOA` phê duyệt → `GIAO_VU` mở đăng ký):** Nằm ở `createPlanRound`, `changePlanRoundStatus` và `WorkflowWindow` (`mode=Kế hoạch`).
3. **Phòng Đào tạo xét điều kiện học vụ (`saveEligibility`)** và **Sinh viên đăng ký (`submit`)** vào đợt `MO_DANG_KY` khi kết luận `DAT`.
4. **F2–F8 (`WorkflowProcessService`, `WorkflowExtensions`, `DocumentService`, `GradeService`):** Đã phân tách đúng theo vai trò trên `WorkflowWindow` và Backend; không phát hiện sai lệch thứ tự bước trên Backend.

---

## 5. Đề xuất phương án sửa (Chờ phê duyệt)

1. **Sửa `InternshipView.java` (`showSession` + `sessionTabs`):**
   - Lưu tham chiếu 2 tab `roundPage` và `eligibilityPage`, hoặc chỉ add/hiển thị tab theo đúng vai trò trong `showSession(Session)`:
     - Tab **Hồ sơ**: Mọi vai trò đã đăng nhập.
     - Tab **Đợt thực tập**: Chỉ hiển thị khi role thuộc `{GIAO_VU, TRUONG_KHOA, NHAN_VIEN_DAO_TAO, PHO_PHONG_DAO_TAO, QUAN_TRI}`; nút `createRound` chỉ bật cho `{GIAO_VU, QUAN_TRI}`.
     - Tab **Xét điều kiện**: Chỉ hiển thị khi role thuộc `{NHAN_VIEN_DAO_TAO, PHO_PHONG_DAO_TAO, QUAN_TRI}` (ẩn hoàn toàn với `SINH_VIEN`, `TRUONG_KHOA`, `GIANG_VIEN_HUONG_DAN`, `DON_VI_THUC_TAP`, `CTSV`, `HANH_CHINH`, `BAN_GIAM_HIEU`, v.v.).
   - Nút `catalog` (**Danh mục học vụ**): Chỉ `setVisible(true)` cho `{NHAN_VIEN_DAO_TAO, PHO_PHONG_DAO_TAO, GIAO_VU, QUAN_TRI}` (hoặc thêm `GIANG_VIEN_HUONG_DAN` nếu cần xem). Ẩn với `SINH_VIEN`, `DON_VI_THUC_TAP`, `HANH_CHINH`.
   - Nút `workflow` (**Quy trình & bàn giao**): `workflow.setVisible(!"HANH_CHINH".equals(session.role()))`.
2. **Tách `isPdt(role)` và `isAcademicPlanner(role)` trong `InternshipView` & `ClientController`:**
   - Không gộp `GIAO_VU` vào `isPdt`. Phân tách rõ `canViewRoundsTab`, `canViewEligibilityTab`, `canCreateRound`.
3. **Kiểm tra đồng bộ `clearWorkflowData()` khi `showLogin()`:**
   - Khi đăng xuất, reset lại `sessionTabs` về chỉ còn tab `Hồ sơ` trước khi `showSession` cho lần đăng nhập tiếp theo (tránh rò tab từ tài khoản trước sang tài khoản sau trên cùng cửa sổ).

---

## 6. Bộ test đề xuất theo từng vai trò (sau khi được phê duyệt sửa)

Tạo `RoleUiRbacSmoke.java` trong `client/src/test/java/` kiểm chứng giao diện `InternshipView` thực tế khi đăng nhập qua `UnifiedSocketServer` cho các nhóm vai trò:
- `demo01` (`SINH_VIEN`): Chỉ thấy tab `Hồ sơ` + nút `Nộp hồ sơ`; **KHÔNG** có tab `Đợt thực tập`, **KHÔNG** có tab `Xét điều kiện`, **KHÔNG** có nút `Danh mục học vụ`, `Lớp học phần`, `Duyệt`, `Từ chối`; và Server từ chối nếu gọi trực tiếp `SAVE_ELIGIBILITY` / `CREATE_PLAN_ROUND`.
- `demo_pdt` (`NHAN_VIEN_DAO_TAO`): Thấy tab `Hồ sơ`, `Đợt thực tập`, `Xét điều kiện`, nút `Danh mục học vụ`, `Lớp học phần`, `Quy trình & bàn giao`; **KHÔNG** thấy nút `Tạo đợt` (chỉ `GIAO_VU`/`QUAN_TRI`) hoặc nút `Nộp hồ sơ`.
- `demo_giaovu` (`GIAO_VU`): Thấy tab `Hồ sơ`, `Đợt thực tập` (có nút `Tạo đợt`), `Danh mục học vụ`, `Lớp học phần`, `Quy trình & bàn giao`.
- `demo_truongkhoa` (`TRUONG_KHOA`): Thấy tab `Hồ sơ` (nút `Duyệt`/`Từ chối`), tab `Đợt thực tập` (xem/duyệt), `Quy trình & bàn giao`; **KHÔNG** thấy tab `Xét điều kiện`.
- `demo_gv` (`GIANG_VIEN_HUONG_DAN`): Thấy tab `Hồ sơ`, nút `Lớp học phần`, `Quy trình & bàn giao`; **KHÔNG** thấy tab `Đợt thực tập`, `Xét điều kiện`.
- `demo_donvi` (`DON_VI_THUC_TAP`) & `demo_hanhchinh` (`HANH_CHINH`): Không thấy tab `Đợt thực tập`, `Xét điều kiện`, `Danh mục học vụ`, `Lớp học phần`; riêng `HANH_CHINH` ẩn cả nút `Quy trình & bàn giao`.

*Báo cáo kiểm toán hoàn tất. Đang chờ phê duyệt của bạn trước khi sửa code.*
