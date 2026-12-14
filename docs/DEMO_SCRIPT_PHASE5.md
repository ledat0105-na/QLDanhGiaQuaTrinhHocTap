# Kịch bản Demo Giai đoạn 5 — 100% Swing + Unified Socket (`9443`)

Kịch bản này trình diễn trọn vẹn **Giai đoạn 5 (Tiếp nhận đơn vị, Phân công & Theo dõi, Đánh giá quá trình thực tập)** và nối liền tới **Công nhận kết quả cuối kỳ** hoàn toàn bằng ứng dụng Desktop **Swing** qua cổng **Unified Socket `9443`** (không cần mở trình duyệt Web / REST).

---

## 0. Khởi chạy hệ thống (chế độ Demo)

```powershell
# Terminal 1: Khởi chạy Unified Socket Server (cổng 9443, chế độ Demo trong RAM)
cd C:\test\QLDanhGiaQuaTrinhHocTap
.\gradlew.bat :server:unifiedServer

# Terminal 2: Mở tự động 15 cửa sổ Swing Client (mật khẩu chung: Demo@12345)
cd C:\test\QLDanhGiaQuaTrinhHocTap
.\gradlew.bat :client:demo15Accounts

# Terminal 3 (khi đến bước Văn bản): Mở cửa sổ Văn bản (cổng 9443)
cd C:\test\QLDanhGiaQuaTrinhHocTap
.\gradlew.bat :client:vanbanRun
```

> **Kiểm chứng tài khoản demo từ mã nguồn seed thật** (mật khẩu chung: `Demo@12345`):
> - **Chế độ `DemoStore` (`:server:unifiedServer` mặc định, `DemoStore.java` L68–120):** `demo01`..`demo10`, `demo_gv`, `demo_gv2`, `demo_pdt`, `demo_phophongpdt`, `demo_ctsv`, `demo_phophongctsv`, `demo_giaovu`, `demo_phokhoa`, `demo_truongkhoa`, `demo_hanhchinh`, `demo_bgh`, `demo_admin`, `demo_donvi`, `demo_tiepnhan`, `demo_quanlytt`, `demo_huongdan`.
> - **Chế độ MySQL 8 seed (`V100__demo_seed.sql` L28–56, L472):** các tài khoản trường/SV giữ nguyên tên; các tài khoản đơn vị thực tập có hậu tố mã đơn vị `01`..`10` (`demo_donvi01`, `demo_tiepnhan01`, `demo_quanlytt01`, `demo_huongdan01`).
>
> **Mẹo thao tác:** Trong cửa sổ **`Quy trình & bàn giao`**, bấm **`Tải lại`** mỗi khi chuyển sang vai trò tiếp theo; có thể chuyển bộ lọc sang **`Việc cần làm`** để chỉ hiện hồ sơ cần mình xử lý.

---

## 1. Chuỗi thao tác chi tiết theo từng bước (100% Swing + Socket `9443`)

| Bước | Vai trò & Tài khoản | Cửa sổ Swing & Thao tác | Action Socket (`9443`) | Trạng thái hồ sơ / giai đoạn mong đợi |
|---|---|---|---|---|
| **0** | `GIAO_VU` (`demo_giaovu`), `PHO_KHOA` (`demo_phokhoa`), `TRUONG_KHOA` (`demo_truongkhoa`), `NHAN_VIEN_DAO_TAO` (`demo_pdt`), `SINH_VIEN` (`demo01`) | Tạo đợt → Phó khoa rà soát → Trưởng khoa duyệt → Mở đăng ký → Xét điều kiện `DAT` → Sinh viên bấm **`Nộp hồ sơ`** | `CREATE_PLAN_ROUND`, `WF_PLAN_STEP`, `CHANGE_PLAN_ROUND_STATUS`, `SAVE_ELIGIBILITY`, `SUBMIT_DOSSIER` | `CHO_DUYET` (giai đoạn `GIAO_VU_VONG_1`) |
| **1. Phân công GVHD** | `GIAO_VU` (`demo_giaovu`) | Mở **`Quy trình & bàn giao`** → chế độ `Hồ sơ` → chọn hồ sơ → chọn **`Phân công GVHD`** → **`Thực hiện`** → chọn `Giảng viên mẫu (demo_gv)` → **`Phân công`** | `WF_ADVISORS`, `WF_DOSSIER_ASSIGN_ADVISOR` | `CHO_DUYET` (đã gán GVHD `demo_gv`) |
| **2. Kiểm tra & Duyệt cho đi** | `demo_giaovu` → `demo_pdt`, `demo_phophongpdt`, `demo_ctsv`, `demo_phophongctsv` → `demo_giaovu` → `demo_phokhoa` → `demo_truongkhoa` | Kiểm tra vòng 1 (`DON_DANG_KY`, `MINH_CHUNG`) → 4 lượt xác minh `DAT` → Kiểm tra vòng 2 (đủ 6 mục) → Phó khoa **`Thẩm định cho đi`** → Trưởng khoa **`Duyệt cho đi`** | `WF_DOSSIER_PROCESS`, `WF_DOSSIER_VERIFY`, `WF_DOSSIER_FACULTY_REVIEW`, `DECIDE_DOSSIER` | `CHO_TIEP_NHAN` |
| **3. Phát hành Giấy giới thiệu** | `demo_giaovu` → `demo_truongkhoa` → `demo_hanhchinh` | Cửa sổ **`Văn bản`** (`:client:vanbanRun`): Tạo `GIAY_GIOI_THIEU` → **`Gửi ký`** → Trưởng khoa **`Xác nhận ký`** → Hành chính kiểm tra (`CHECK_ADMIN`), **`Đóng dấu`**, **`Phát hành`** | `DOC_CREATE`, `DOC_SUBMIT`, `DOC_SIGN`, `DOC_CHECK_ADMIN`, `DOC_STAMP`, `DOC_ISSUE` | `CHO_TIEP_NHAN` (văn bản `DA_PHAT_HANH`) |
| **4. Tiếp nhận hồ sơ** | `GIAO_VU` (`demo_giaovu`) | **`Quy trình & bàn giao`** → chọn hồ sơ → **`Tiếp nhận hồ sơ (chuyển đơn vị)`** → **`Thực hiện`** → **`Xác nhận tiếp nhận`** | `WF_DOSSIER_INTAKE` | **`DA_TIEP_NHAN`** |
| **5. Đơn vị chấp nhận & phân công** | `DON_VI_THUC_TAP` (`demo_donvi`) | **`Quy trình & bàn giao`** → chọn hồ sơ → **`Đơn vị phản hồi tiếp nhận`** → **`Thực hiện`** → chọn `Chấp nhận tiếp nhận`, Quản lý (`demo_quanlytt`), Hướng dẫn (`demo_huongdan`), ngày bắt đầu/kết thúc, địa điểm, nội quy → **`Gửi phản hồi`** | `WF_UNIT_CONTACTS`, `WF_DOSSIER_UNIT_DECISION` | **`DANG_THUC_TAP`** |
| **6. Đề cương 3 bên ký** | `demo01` → `demo_ctsv` → `demo_huongdan` | Cửa sổ **`Văn bản`** (`:client:vanbanRun`): `demo01` tạo `DE_CUONG` → **`Gửi ký`** → 3 tài khoản (`demo01`, `demo_ctsv`, `demo_huongdan`) lần lượt bấm **`Xác nhận ký`** | `DOC_CREATE`, `DOC_SUBMIT`, `DOC_SIGN` (3/3) | `DANG_THUC_TAP` (đề cương `DA_XAC_NHAN`) |
| **7. Cấu hình tiêu chí chấm điểm** | `GIAO_VU` (`demo_giaovu`) | Từ **`Quy trình & bàn giao`** bấm **`Theo dõi & Đánh giá`** → tab **`Tiêu chí chấm điểm`** → chọn đúng đợt → nhập 4 tiêu chí trọng số `10 / 20 / 30 / 40` (tổng đúng **`100%`**) → **`Lưu tiêu chí (tổng 100%)`** | `TRACKING_CRITERIA_LIST`, `TRACKING_CRITERIA_SAVE` | `DANG_THUC_TAP` (4 tiêu chí, tổng `100.00%`) |
| **8. Lập lịch thực tập** | `NGUOI_QUAN_LY_THUC_TAP` (`demo_quanlytt`) | Mở **`Theo dõi & Đánh giá`** → tab **`Lịch thực tập`** → chọn hồ sơ → **`Thêm lịch thực tập`** → nhập ngày bắt đầu/kết thúc, nhiệm vụ, sản phẩm dự kiến, trạng thái `DANG_THUC_HIEN` → **`Lưu lịch`** | `TRACKING_SCHEDULES_LIST`, `TRACKING_SCHEDULE_CREATE` | `DANG_THUC_TAP` (lịch `DANG_THUC_HIEN`) |
| **9. Ghi nhật ký kèm minh chứng** | `SINH_VIEN` (`demo01`) | Mở **`Theo dõi & Đánh giá`** → tab **`Nhật ký & Chuyên cần`** → **`Ghi nhật ký mới`** → chọn mốc lịch, nhập nội dung/kết quả, bấm **`Tải tệp minh chứng lên...`** (tải qua socket `9443`) → **`Lưu nhật ký`** | `EVIDENCE_UPLOAD_*`, `TRACKING_LOG_CREATE` | `DANG_THUC_TAP` (nhật ký `CHO_XAC_NHAN`) |
| **10. Xác nhận nhật ký + chấm chuyên cần** | `NGUOI_HUONG_DAN` (`demo_huongdan`) | Mở **`Theo dõi & Đánh giá`** → tab **`Nhật ký & Chuyên cần`** → chọn dòng nhật ký → **`Xác nhận & chấm chuyên cần`** → chọn **`CO_MAT`**, nhập nhận xét → **`Xác nhận`** | `TRACKING_LOG_CONFIRM`, `TRACKING_LOGS_LIST` | `DANG_THUC_TAP` (chuyên cần `CO_MAT`, `Có mặt: 1`) |
| **11. Phiếu nhận xét** | `NGUOI_HUONG_DAN` (`demo_huongdan`) | Tab **`Đánh giá (Nhận xét & Điểm)`** → nhập nhận xét thái độ/kỹ năng → bấm **`Nộp phiếu nhận xét`** | `TRACKING_EVALUATIONS_GET`, `TRACKING_COMMENT_SAVE` | `DANG_THUC_TAP` (phiếu nhận xét `DA_NOP`) |
| **12. Phiếu điểm (trống ≠ 0)** | `NGUOI_HUONG_DAN` (`demo_huongdan`) | Tab **`Đánh giá (Nhận xét & Điểm)`** → nhập đủ điểm các tiêu chí (vd: `8 / 7 / 6 / 9`; nếu để trống ô điểm hệ thống sẽ từ chối và không tự ép về `0`) → bấm **`Nộp phiếu điểm`** | `TRACKING_SCORE_SAVE` | `DANG_THUC_TAP` (phiếu điểm `DA_NOP`, tổng **`7.60`**) |
| **13. Cập nhật lịch sang `HOAN_THANH`** | `NGUOI_QUAN_LY_THUC_TAP` (`demo_quanlytt`) | Tab **`Lịch thực tập`** → chọn mốc lịch → bấm **`Đánh dấu HOÀN THÀNH`** | `TRACKING_SCHEDULE_UPDATE` | `DANG_THUC_TAP` (lịch **`HOAN_THANH`**) |
| **14. Tổng hợp, Xác nhận & Ghi nhận cuối kỳ** | `demo_quanlytt` → `demo_donvi` → `demo01` → `demo_giaovu` → `demo_phokhoa` → `demo_truongkhoa` → `demo_pdt` | Trong **`Quy trình & bàn giao`**: `Tổng hợp đánh giá` → `Xác nhận hoàn thành` → `Nộp báo cáo` → `Kiểm tra cuối kỳ` (đủ 6 mục) → `Thẩm định kết quả` → `Duyệt kết quả` → `Ghi nhận chính thức` | `WF_DOSSIER_ADJUST`, `TRACKING_UNIT_CONFIRM`, `WF_FINAL_REPORT`, `WF_FINAL_CHECKLIST`, `TRACKING_FACULTY_REVIEW`, `TRACKING_FACULTY_APPROVE`, `TRACKING_ACADEMIC_RECORD` | **`HOAN_THANH`** / **`DA_GHI_NHAN`** (điểm chính thức `7.60`, kết luận `DAT`) |

---

## 2. Chạy Smoke Test tự động toàn chuỗi trên `DemoStore` (qua TCP Socket `9443`)

```powershell
cd C:\test\QLDanhGiaQuaTrinhHocTap
.\gradlew.bat :server:test --tests "*Phase5EndToEndSocketSmokeTest*" --console=plain
```
