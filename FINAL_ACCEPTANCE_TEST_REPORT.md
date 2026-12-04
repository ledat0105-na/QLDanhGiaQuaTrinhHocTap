# BÁO CÁO KIỂM THỬ NGHIỆM THU CUỐI CÙNG (FULL E2E ACCEPTANCE TEST: B01–B29)

- **Dự án:** Quản lý thực tập sinh (`QLDanhGiaQuaTrinhHocTap`)
- **Nhánh Git:** `feature/socket-server` (không merge vào `main`)
- **Kiến trúc:** Java 17 + Java Swing + TCP Socket Client–Server (`java.net.Socket` / `java.net.ServerSocket`, 137 routes, 1 cổng trung tâm `127.0.0.1:19091`)
- **Chế độ chạy:** `INTERNSHIP_MODE=demo`, cấu hình quy chế kiểm thử `INTERNSHIP_PASS_THRESHOLD=5.0`
- **Ngày kiểm thử:** 2026-12-04

> [!IMPORTANT]
> **Kết luận nghiệm thu trung thực (Tách bạch rõ phạm vi):**
> - **Giao diện Java Swing + TCP Socket Server (`mode=demo`):** **29/29 bước (B01–B29) PASS** qua thao tác UI thực tế; **9/10 kiểm tra bổ sung PASS**.
> - **Kiểm thử MySQL thật (`SP-08` & lưu trữ CSDL thực tế):** **BLOCKED** do môi trường máy kiểm thử chưa cấu hình biến môi trường `DB_URL`, `DB_USER`, `DB_PASSWORD` (và không có `.env`).
> - Vì `SP-08` / MySQL thật đang ở trạng thái **BLOCKED**, **chưa thể tuyên bố nghiệm thu toàn diện 29/29 cho môi trường MySQL thật**.

---

## 1. Mục tiêu và phạm vi kiểm thử

Kiểm thử toàn bộ quy trình nghiệp vụ thực tập 6 giai đoạn gồm 29 bước (`B01`–`B29`) và 10 kiểm tra bổ sung (`SP-01`–`SP-10`) thông qua **các màn hình Java Swing thực tế** (`InternshipView`, `WorkflowWindow`, `DossierOperationsWindow`, `DocumentClientMain`, `TrackingWindow`, `ResultsAndDashboardWindow`) giao tiếp bằng **TCP Socket thuần** với tiến trình server sống (`SocketServerMain`).

---

## 2. Môi trường kiểm thử thực tế

| Thành phần | Giá trị quan sát được |
|---|---|
| OS / JDK | Windows · JDK 17 (`C:\Program Files\Java\jdk-17`) |
| Server thực thi | `server\build\install\server\bin\server.bat 127.0.0.1 19091` (`routes=137`, `mode=demo`) |
| Ngưỡng đạt quy chế | `INTERNSHIP_PASS_THRESHOLD=5.0` (cấu hình môi trường kiểm thử) |
| Biến môi trường MySQL | `DB_URL_SET=False`, `DB_USER_SET=False`, `DB_PASS_SET=False`, `DOT_ENV_EXISTS=False` -> **MySQL BLOCKED** |
| Harness UI thực tế | `AcceptanceSwingRunner` điều khiển trực tiếp Swing EDT (`JFrame`, `JButton`, `JComboBox`, `JTable`, `JDialog`, `JFileChooser`) qua TCP Socket |

---

## 3. Tài khoản và vai trò đã kiểm tra

- **10 tài khoản nghiệm thu chính:** `demo_pdt`, `demo_ctsv`, `demo_giaovu`, `demo_truongkhoa`, `demo01`, `demo_phokhoa`, `demo_hanhchinh`, `demo_donvi`, `demo_quanlytt`, `demo_huongdan`.
- **Tài khoản đồng cấp / phụ trợ bắt buộc theo nghiệp vụ & kiểm tra cô lập:**
  - `demo_phophongpdt` (Phó phòng Đào tạo — duyệt cấp 2 ở B01, B09 theo quy tắc 2 cấp của `WorkflowProcessService`).
  - `demo_phophongctsv` (Phó phòng CTSV — duyệt cấp 2 ở B02, B10 theo quy tắc 2 cấp).
  - `demo_gv` (Giảng viên hướng dẫn được phân công ở B08).
  - `demo02` (Sinh viên khác — kiểm tra cô lập dữ liệu B29 và `SP-05`).

---

## 4. Kết quả chi tiết 29 bước nghiệp vụ (B01–B29)

| Bước | Giai đoạn | Nội dung nghiệp vụ & điều kiện tiên quyết UI | Tài khoản thực hiện | Swing UI + TCP Socket | MySQL thật | Bằng chứng UI / Dữ liệu |
|---|---|---|---|---|---|---|
| `B01` | Giai đoạn 1 | Phòng Đào tạo đề xuất, tải minh chứng `HOC_VU` & xác nhận sơ bộ 2 cấp | `demo_pdt` -> `demo_phophongpdt` | **PASS** | `BLOCKED` | `WorkflowWindow` (`Xét sơ bộ`): `DE_XUAT`, upload `.txt`, `SO_BO_DAO_TAO` x2 -> `DAO_TAO=DAT` |
| `B02` | Giai đoạn 1 | CTSV xác nhận điều kiện sơ bộ 2 cấp | `demo_ctsv` -> `demo_phophongctsv` | **PASS** | `BLOCKED` | `WorkflowWindow` (`Xét sơ bộ`): `SO_BO_CTSV` x2 -> `CTSV=DAT`, `stage=DU_DIEU_KIEN_SO_BO` |
| `B03` | Giai đoạn 1 | Phòng Đào tạo bàn giao danh sách đạt cho Khoa/Giáo vụ | `demo_pdt` | **PASS** | `BLOCKED` | `WorkflowWindow`: `BAN_GIAO_KHOA` -> `stage=DA_BAN_GIAO_KHOA` |
| `B04` | Giai đoạn 2 | Giáo vụ tạo đợt thực tập mới & gửi Trưởng khoa duyệt | `demo_giaovu` | **PASS** | `BLOCKED` | `InternshipView` tab `Đợt thực tập`: tạo `roundId=2` (`Đợt Nghiệm Thu E2E 1698`) -> `CHO_PHE_DUYET` |
| `B05` | Giai đoạn 2 | Phó khoa rà soát kế hoạch (`THAM_DINH_KE_HOACH`) -> Trưởng khoa duyệt đợt | `demo_phokhoa` -> `demo_truongkhoa` | **PASS** | `BLOCKED` | `WorkflowWindow` + `InternshipView` nút `Duyệt đợt` -> `DA_PHE_DUYET` |
| `B06` | Giai đoạn 2 | Giáo vụ mở đăng ký đợt thực tập | `demo_giaovu` | **PASS** | `BLOCKED` | `InternshipView` nút `Mở đăng ký` -> `roundId=2` chuyển `MO_DANG_KY` |
| `B07` | Giai đoạn 2 | Sinh viên đăng ký thực tập và tải lên minh chứng | `demo01` | **PASS** | `BLOCKED` | `InternshipView` `Nộp hồ sơ` -> `dossierId=1` (`CHO_DUYET`) + `WorkflowWindow` upload `PHU_LUC` |
| `B08` | Giai đoạn 3 | Giáo vụ phân công GVHD & kiểm tra vòng 1 | `demo_giaovu` | **PASS** | `BLOCKED` | `DossierOperationsWindow` phân công `demo_gv` + `WorkflowWindow` `KIEM_TRA_VONG_1` -> `CHO_XAC_MINH` |
| `B09` | Giai đoạn 3 | Phòng Đào tạo xác minh học vụ Đạt (2 cấp) | `demo_pdt` -> `demo_phophongpdt` | **PASS** | `BLOCKED` | `WorkflowWindow` `VERIFY` x2 -> `DAO_TAO=DAT` |
| `B10` | Giai đoạn 3 | CTSV xác minh Đạt (2 cấp) | `demo_ctsv` -> `demo_phophongctsv` | **PASS** | `BLOCKED` | `WorkflowWindow` `VERIFY` x2 -> `CTSV=DAT`, `stage=GIAO_VU_VONG_2` |
| `B11` | Giai đoạn 3 | Giáo vụ kiểm tra vòng 2 đủ 6 mục checklist | `demo_giaovu` | **PASS** | `BLOCKED` | `WorkflowWindow` `KIEM_TRA_VONG_2` (6 mục) -> `CHO_PHO_KHOA` |
| `B12` | Giai đoạn 3 | Phó khoa thẩm định hồ sơ | `demo_phokhoa` | **PASS** | `BLOCKED` | `WorkflowWindow` `REVIEW` -> `CHO_TRUONG_KHOA` |
| `B13` | Giai đoạn 3 | Trưởng khoa duyệt hồ sơ chính thức | `demo_truongkhoa` | **PASS** | `BLOCKED` | `InternshipView` `Duyệt` -> `dossier.status=CHO_TIEP_NHAN` |
| `B14` | Giai đoạn 4 | Giáo vụ tạo & gửi ký Giấy giới thiệu (`GIAY_GIOI_THIEU`) | `demo_giaovu` | **PASS** | `BLOCKED` | `DocumentClientMain`: tạo `GIAY_GIOI_THIEU` v1 -> `SUBMIT` -> `CHO_KY` |
| `B15` | Giai đoạn 4 | Trưởng khoa ký Giấy giới thiệu | `demo_truongkhoa` | **PASS** | `BLOCKED` | `DocumentClientMain`: `SIGN` -> `GIAY_GIOI_THIEU=DA_KY` |
| `B16` | Giai đoạn 4 | Hành chính kiểm tra, đóng dấu và phát hành Giấy giới thiệu | `demo_hanhchinh` | **PASS** | `BLOCKED` | `DocumentClientMain`: `CHECK_ADMIN` -> `STAMP` -> `ISSUE` -> `DA_PHAT_HANH` |
| `B17` | Giai đoạn 4 | Giáo vụ chuyển hồ sơ sang đơn vị thực tập | `demo_giaovu` | **PASS** | `BLOCKED` | `DossierOperationsWindow`: `Bàn giao sang đơn vị` -> `DA_TIEP_NHAN` |
| `B18` | Giai đoạn 5 | Đơn vị xác nhận tiếp nhận & phân công quản lý/hướng dẫn | `demo_donvi` | **PASS** | `BLOCKED` | `DossierOperationsWindow`: `Đơn vị tiếp nhận / Từ chối` -> `DANG_THUC_TAP` |
| `B19` | Giai đoạn 5 | Ký Đề cương 3 bên (`demo01`, `demo_ctsv`, `demo_huongdan`) & lập lịch thực tập | `demo01`, `demo_ctsv`, `demo_huongdan`, `demo_quanlytt` | **PASS** | `BLOCKED` | `DocumentClientMain` (`DE_CUONG` 3 bên) + `TrackingWindow` Tab 1 `Tạo lịch biểu` -> `DANG_THUC_HIEN` |
| `B20` | Giai đoạn 5 | Sinh viên ghi nhật ký theo lịch thực tập | `demo01` | **PASS** | `BLOCKED` | `TrackingWindow` Tab 2 `Ghi nhật ký` -> `CHO_XAC_NHAN` |
| `B21` | Giai đoạn 5 | Người hướng dẫn xác nhận nhật ký `CO_MAT` & ghi nhận/xử lý sự cố | `demo_huongdan` | **PASS** | `BLOCKED` | `TrackingWindow` Tab 2 `CO_MAT` + Tab 3 `SU_CO` -> `DA_XU_LY` |
| `B22` | Giai đoạn 5 | Sinh viên nộp báo cáo cuối kỳ (`BAO_CAO`) và minh chứng | `demo01` | **PASS** | `BLOCKED` | `WorkflowWindow`: Upload `BAO_CAO` (.pdf) + action `REPORT` |
| `B23` | Giai đoạn 6 | Giáo vụ cấu hình 4 tiêu chí -> Người hướng dẫn lập Phiếu nhận xét & Phiếu chấm điểm (`8, 7, 6, 9` = `7.6`) | `demo_giaovu` -> `demo_huongdan` | **PASS** | `BLOCKED` | `TrackingWindow` Tab 4: `NHAN_XET=DA_NOP` & `CHAM_DIEM=DA_NOP` (`Điểm quy đổi: 7.6`) |
| `B24` | Giai đoạn 6 | Hoàn tất lịch (`HOAN_THANH`), Quản lý tổng hợp đơn vị (`TONG_HOP_DON_VI`) & Đơn vị xác nhận hoàn thành (`UNIT_CONFIRM`) | `demo_quanlytt` -> `demo_donvi` | **PASS** | `BLOCKED` | `TrackingWindow` + `WorkflowWindow` (`TONG_HOP_DON_VI` -> `UNIT_CONFIRM` với tệp `XAC_NHAN_DON_VI`) |
| `B25` | Giai đoạn 6 | Giáo vụ kiểm tra hồ sơ kết quả (đủ 6 hạng mục) | `demo_giaovu` | **PASS** | `BLOCKED` | `WorkflowWindow` `FINAL_CHECK` (6 mục) -> `CHO_PHO_KHOA_KET_QUA` |
| `B26` | Giai đoạn 6 | Phó khoa thẩm định kết quả | `demo_phokhoa` | **PASS** | `BLOCKED` | `WorkflowWindow` `FINAL_REVIEW` -> `CHO_KHOA_PHE_DUYET_KET_QUA` |
| `B27` | Giai đoạn 6 | Trưởng khoa duyệt kết quả | `demo_truongkhoa` | **PASS** | `BLOCKED` | `WorkflowWindow` `FINAL_APPROVE` -> `CHO_DAO_TAO_GHI_NHAN` |
| `B28` | Giai đoạn 6 | Phòng Đào tạo ghi nhận kết quả chính thức | `demo_pdt` | **PASS** | `BLOCKED` | `WorkflowWindow` `RECORD` -> `DA_CONG_NHAN` (`status=HOAN_THANH`, `score=7.6`) |
| `B29` | Giai đoạn 6 | Sinh viên `demo01` tra cứu kết quả chính thức & cô lập `demo02` | `demo01` + `demo02` | **PASS** | `BLOCKED` | `ResultsAndDashboardWindow`: `demo01` thấy `Đợt Nghiệm Thu E2E 1698`, điểm `7.6`, kết luận `DAT`; `demo02` thấy `0` dòng |

---

## 5. Kết quả kiểm tra bổ sung (SP-01–SP-10)

| Mã | Nội dung kiểm tra | Trạng thái | Bằng chứng quan sát |
|---|---|---|---|
| `SP-01` | Kiểm tra RBAC tất cả vai trò (10 vai trò nghiệm thu + `demo02`/`demo_gv`) | **PASS** | `12/12` tài khoản đăng nhập đúng vai trò & phân quyền UI + Server |
| `SP-02` | Sinh viên không thể duyệt hồ sơ | **PASS** | `403 FORBIDDEN: Vai trò hiện tại không được phép thực hiện thao tác này.` |
| `SP-03` | Người hướng dẫn không thể ghi nhận kết quả chính thức | **PASS** | `403 FORBIDDEN: Vai trò hiện tại không được phép thực hiện thao tác này.` |
| `SP-04` | Đơn vị không thể ký Giấy giới thiệu | **PASS** | Từ chối: `Bạn không phải bên được ký văn bản này. Kiểm tra phân công người hướng dẫn.` |
| `SP-05` | Người dùng không thể truy cập dữ liệu ngoài phạm vi | **PASS** | `demo02` truy vấn `demo01`: `minh-chung=400 (Hồ sơ ngoài phạm vi.)`, `tracking=400 (Bạn không có quyền truy cập hồ sơ này.)` |
| `SP-06` | Tính nhất quán dữ liệu xuyên suốt 6 giai đoạn | **PASS** | `dossier.status=HOAN_THANH`, `stage=DA_CONG_NHAN`, `score=7.60 (DAT)` khớp mọi phân hệ |
| `SP-07` | Nhật ký hoạt động & truy vết bàn giao | **PASS** | `Workflow transfers=34`, `Tracking history entries=12` |
| `SP-08` | Kiểm tra dữ liệu lưu thực tế trong MySQL | **BLOCKED** | Chưa cấu hình `DB_URL`, `DB_USER`, `DB_PASSWORD` trong môi trường máy kiểm thử (`INTERNSHIP_MODE=demo`). |
| `SP-09` | Kết nối Client–Server ổn định sau toàn bộ 29 bước | **PASS** | `PING status=UP, routes=137` |
| `SP-10` | Server không bị treo hoặc rò rỉ kết nối TCP | **PASS** | `activeClients` sau đóng phiên = `1` (`<= 2`) |

---

## 6. Lỗi phát hiện và khắc phục trong quá trình nghiệm thu

### Lỗi UI-01: `WorkflowWindow` giữ nguyên thông báo `"Đang xử lý qua TCP Socket…"` sau khi tải xong
- **Triệu chứng & Bằng chứng:** Khi mở `WorkflowWindow` ở B01 (`task-928`), trạng thái đáy cửa sổ (`message` `JLabel`) hiển thị `"Đang xử lý qua TCP Socket…"` dù dữ liệu đã tải xong và combo mục tiêu đã đổ dữ liệu, khiến người dùng không biết thao tác đã hoàn tất.
- **Nguyên nhân gốc (`client/src/main/java/vn/quanlythuctap/client/WorkflowWindow.java`):** `load()` gọi `work(...)` làm `message` đổi sang `"Đang xử lý qua TCP Socket…"`, nhưng callback thành công của `load()` chỉ gọi `select()` mà không khôi phục trạng thái sẵn sàng; đồng thời `perform()` gọi `load()` lồng trong `done()` nên không phân biệt được worker cũ và worker mới.
- **Khắc phục:** Bổ sung cờ `busy` và bộ đếm thế hệ `workSeq` trong `WorkflowWindow.work(...)`; chỉ khi `seq == workSeq` trong `finally` mới đặt `busy = false` và cập nhật `message` thành `"Sẵn sàng (" + rows.size() + " mục)."`.
- **Kiểm chứng sau sửa:** `:client:installDist`, `:client:workflowUiSmoke`, toàn bộ `18/18` task Gradle regression (`:server:allSmokeTests` + 4 client UI smoke), và chạy lại `AcceptanceSwingRunner` (29/29 bước PASS).

---

## 7. Bằng chứng ảnh chụp màn hình Swing thực tế

Các ảnh chụp màn hình được lưu trong thư mục artifact của phiên kiểm thử:
- [01_b01_login_pdt.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/01_b01_login_pdt.png) — Đăng nhập `demo_pdt` trên `InternshipView`
- [02_b03_ban_giao_so_bo.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/02_b03_ban_giao_so_bo.png) — `WorkflowWindow` bàn giao sơ bộ `BAN_GIAO_KHOA`
- [03_b04_tao_dot_gui_duyet.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/03_b04_tao_dot_gui_duyet.png) — Tạo đợt mới & chuyển `Chờ Trưởng khoa duyệt`
- [04_b07_sv_nop_ho_so_minh_chung.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/04_b07_sv_nop_ho_so_minh_chung.png) — `demo01` nộp hồ sơ và tải minh chứng qua TCP Socket
- [05_b13_truong_khoa_duyet_ho_so.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/05_b13_truong_khoa_duyet_ho_so.png) — Trưởng khoa duyệt hồ sơ (`CHO_TIEP_NHAN`)
- [06_b16_hanh_chinh_phat_hanh.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/06_b16_hanh_chinh_phat_hanh.png) — `DocumentClientMain` phát hành Giấy giới thiệu (`DA_PHAT_HANH`)
- [07_b18_don_vi_tiep_nhan.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/07_b18_don_vi_tiep_nhan.png) — `DossierOperationsWindow` đơn vị tiếp nhận (`DANG_THUC_TAP`)
- [08_b21_nhat_ky_chuyen_can_su_co.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/08_b21_nhat_ky_chuyen_can_su_co.png) — `TrackingWindow` nhật ký `CO_MAT` & sự cố `DA_XU_LY`
- [09_b23_phieu_nhan_xet_cham_diem.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/09_b23_phieu_nhan_xet_cham_diem.png) — `TrackingWindow` Tab 4 Phiếu nhận xét & Phiếu chấm điểm (`7.6`)
- [10_b25_giao_vu_kiem_tra_cuoi_ky.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/10_b25_giao_vu_kiem_tra_cuoi_ky.png) — `WorkflowWindow` kiểm tra cuối kỳ (`FINAL_CHECK`)
- [11_b29_demo01_tra_cuu_ket_qua.png](file:///C:/Users/ASUS/.gemini/antigravity/brain/179e8d4f-f362-4ab8-978b-c897f4cf3fe7/screenshots/11_b29_demo01_tra_cuu_ket_qua.png) — `ResultsAndDashboardWindow` `demo01` tra cứu kết quả (`7.6`, `DAT`)

---

## 8. Kết quả kiểm thử hồi quy Gradle sau lần sửa cuối

Lệnh thực thi: `.\gradlew.bat :server:allSmokeTests :client:desktopUiSmoke :client:vanbanUiSmoke :client:nhapDiemUiSmoke :client:workflowUiSmoke` (`INTERNSHIP_PASS_THRESHOLD=5.0`):
- `:server:allSmokeTests` (14 smoke suites): **PASS**
- `:client:desktopUiSmoke` (28 assertions): **PASS**
- `:client:vanbanUiSmoke` (23 assertions): **PASS**
- `:client:nhapDiemUiSmoke` (20 assertions): **PASS**
- `:client:workflowUiSmoke` (15 vai trò × 3 hàng đợi): **PASS**
- Kết quả tổng Gradle: **BUILD SUCCESSFUL**

---

## 9. Trạng thái Git & Điều kiện hoàn tất MySQL thật

- **Nhánh hiện tại:** `feature/socket-server` (`main` giữ nguyên không thay đổi).
- **Hạng mục còn chặn nghiệm thu production/MySQL (`BLOCKED`):**
  1. Thiết lập `DB_URL`, `DB_USER`, `DB_PASSWORD`, `INTERNSHIP_MODE=mysql`, `INTERNSHIP_PASS_THRESHOLD=5.0` trên môi trường có MySQL thử nghiệm riêng.
  2. Chạy lại `server` ở chế độ `mysql` và thực thi lại `B01`–`B29` + `SP-08` để xác minh dữ liệu lưu thực tế trong các bảng MySQL.
