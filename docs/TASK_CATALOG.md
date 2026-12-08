# Danh mục phân hệ theo mã công việc (`CUO-`, `VB-`, `HAI-`, `TRA-`, `DAT-`)

Tài liệu này lưu giữ phần mô tả chi tiết theo mã công việc được chuyển từ `README.md` gốc để giữ `README.md` ngắn gọn.

---

## 1. Lớp học phần (`CUO-02`) & Sinh viên trong lớp (`CUO-03`)

- **Lớp học phần (`CUO-02`):** Quản lý học kỳ, học phần, mở/sửa/đóng lớp học phần, gán/đổi/bỏ giảng viên phụ trách (`NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `GIAO_VU`, `QUAN_TRI`). Giảng viên hướng dẫn (`demo_gv`, `demo_gv2`) chỉ xem lớp được giao. Lớp đang hoạt động chặn ngừng học kỳ/học phần tương ứng.
- **Sinh viên trong lớp (`CUO-03`):** Bảng `dang_ky_lop_hoc_phan` có khóa chính `id_dang_ky`, khóa ngoại `id_lop_hoc_phan` và `id_sinh_vien`, ràng buộc duy nhất theo cặp lớp/sinh viên. Không xóa dòng đăng ký: rút học đổi `trang_thai = 'DA_RUT'`, thêm lại kích hoạt dòng cũ để bảo toàn liên kết điểm.
- **Màn hình Swing:** `AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow` (đều chạy qua `UnifiedSocketClient:9443`).
- **Kiểm thử:** `.\gradlew.bat :server:academicSocketMigrationSmoke :client:academicWindowsUiSmoke`.

---

## 2. Văn bản và ký duyệt (`VB-01` đến `VB-03`)

- Quản lý phiên bản đề cương thực tập, ký ba bên (Sinh viên / GVHD / Đơn vị), giấy giới thiệu.
- Kênh Unified Socket (`9443`) hỗ trợ đầy đủ nhóm action `DOC_*`.
- Kênh legacy TCP riêng (`9090`): `.\gradlew.bat :server:vanbanServer` và `.\gradlew.bat :client:vanbanRun`. Xem thêm [VANBAN_SOCKET.md](../VANBAN_SOCKET.md).

---

## 3. Nhập, duyệt và công bố điểm (`HAI-01` đến `HAI-03`, `TRA-01` đến `TRA-03`, `DAT-03`)

- **Công thức điểm:** Quy đổi theo trọng số sang thang 10, làm tròn `HALF_UP` 2 chữ số thập phân:
  `10 × Σ(điểm / điểm tối đa × trọng số / 100)`.
  Ví dụ: `8, 7, 6, 9` (tối đa 10, trọng số `10/20/30/40`) → **`7.60`**.
- **Quy ước ô điểm:** Ô trống là `null` (chưa nhập), `0` là điểm hợp lệ, vắng có phép có trạng thái & lý do riêng.
- **Ngưỡng đạt:** Không hard-code trong server; truyền qua biến môi trường `INTERNSHIP_PASS_THRESHOLD` (0–10) theo quy chế.
- **Điều chỉnh sau công bố:** Tạo phiên bản mới; phiên bản cũ tiếp tục hiển thị cho sinh viên đến khi bản điều chỉnh được duyệt và công bố.
- **HAI-01..HAI-03 (Socket thực tập):**
  - `HAI-01`: GVHD phụ trách cấu hình thành phần đánh giá (tổng trọng số = 100% trước khi xem trước/gửi duyệt).
  - `HAI-02`: Lưu nháp bảng điểm nguyên tử với kiểm soát phiên bản (`revision`).
  - `HAI-03`: Xem trước tổng điểm và gửi duyệt chuyển sang `CHO_XAC_NHAN_DON_VI` (chưa công bố sớm vào `ket_qua_thuc_tap`).
- **Kênh legacy TCP riêng (`9091`):** `.\gradlew.bat :server:nhapDiemServer` và `.\gradlew.bat :client:nhapDiemRun`.
- **Kiểm thử:** `.\gradlew.bat :server:courseGradeSmoke :server:nhapDiemSmoke`.

---

## 4. Luồng bàn giao 6 giai đoạn theo slide

1. **Xét sơ bộ & tín chỉ:** PĐT nhập tín chỉ, Phó phòng ĐT xác minh, PĐT & CTSV đối chiếu độc lập 2 mảng → PĐT bàn giao danh sách đạt cho Khoa.
2. **Lập đợt & đăng ký:** Giáo vụ lập đợt từ danh sách đã bàn giao → Phó khoa thẩm định → Trưởng khoa duyệt → PĐT mở đăng ký → Sinh viên nộp hồ sơ.
3. **Kiểm tra & xác minh 2 cấp:** Giáo vụ kiểm tra vòng 1 → PĐT & CTSV xác minh 2 cấp độc lập (4 kết luận: đạt, cần bổ sung có hạn, không đủ điều kiện, ngoại lệ) → Giáo vụ kiểm tra vòng 2 (6 mục checklist) → Phó khoa thẩm định → Trưởng khoa duyệt.
4. **Phát hành giấy & tiếp nhận:** Giáo vụ soạn giấy giới thiệu → Trưởng khoa ký → Hành chính đóng dấu/phát hành → Giáo vụ bàn giao đơn vị → Đơn vị tiếp nhận và phân công Quản lý + Người hướng dẫn.
5. **Theo dõi & đánh giá:** Đề cương đủ 3 chữ ký → Lập lịch biểu → Ghi & xác nhận nhật ký → Nộp phiếu nhận xét & phiếu chấm điểm → Đơn vị xác nhận hoàn thành → Giáo vụ kiểm tra checklist cuối kỳ → Phó khoa thẩm định → Trưởng khoa duyệt → PĐT ghi nhận kết quả chính thức.
6. **Điều hành & tra cứu:** Sinh viên tra cứu kết quả đã ghi nhận (`DA_GHI_NHAN`); Ban Giám hiệu theo dõi tổng hợp tồn đọng/quá hạn.
