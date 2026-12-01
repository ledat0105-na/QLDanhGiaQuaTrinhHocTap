# Phân hệ Theo dõi và Đánh giá (`feature/theo-doi`)

- **Thành viên phụ trách**: Trương Văn Trà
- **Nhiệm vụ**: `TD-01`, `TD-02`, `TD-03`
- **Nguyên tắc tách biệt**: Toàn bộ mã nguồn, giao diện web và kiểm thử được đặt trong package/thư mục riêng (`vn.quanlythuctap.server.theodoi`, `static/theodoi/`, `docs/THEO_DOI.md`), **không chỉnh sửa các file lõi hay file nghiệp vụ của các thành viên khác**.

## 1. Mở giao diện & chạy kiểm thử

1. Khởi động server như hướng dẫn gốc (`gradlew.bat :server:bootRun`).
2. Mở trực tiếp giao diện phân hệ Theo dõi & Đánh giá tại: **`http://localhost:8080/theodoi/index.html`** (dùng chung phiên đăng nhập với cổng chính `/` và các tài khoản mẫu sẵn có của hệ thống như `demo03`, `demo04`, `demo_gv`, `demo_ctsv`, `demo_truongkhoa`, `demo_pdt`, `demo_admin`, mật khẩu `Demo@12345`).
3. Chạy kiểm thử tự động riêng cho phân hệ:
   ```bat
   gradlew.bat :server:trackingSmoke
   ```

## 2. Phạm vi 3 nhiệm vụ bàn giao

- **TD-01 — Lịch biểu, nhật ký & bảng chuyên cần**:
  - API: `GET/POST /api/tracking/dossiers/{id}/schedules`, `PUT /api/tracking/schedules/{id}`, `GET/POST /api/tracking/dossiers/{id}/logs`, `PUT /api/tracking/logs/{id}`, `POST /api/tracking/logs/{id}/confirm`.
  - Quy tắc: chặn `den_ngay < tu_ngay` (`KT18`), chặn trùng `(id_lich, ngay)` (`KT19`), chỉ người được phân công mới xác nhận nhật ký (`KT20`), tổng hợp chuyên cần theo ngày duy nhất không đếm trùng khi nhiều mục lịch chồng ngày (`KT17`).
- **TD-02 — Màn hình giám sát tiến độ & xử lý sự cố**:
  - API: `GET /api/tracking/progress`, `GET/POST /api/tracking/dossiers/{id}/incidents`, `PUT /api/tracking/incidents/{id}`, `GET /api/tracking/dossiers/{id}/history`.
  - Quy tắc: đếm tiến độ theo hồ sơ duy nhất (`KT25`), cảnh báo mốc trễ/sự cố mở, bắt buộc ghi hướng xử lý trước khi đóng sự cố (`KT21`), chặn sinh viên tự đóng sự cố.
- **TD-03 — Hai phiếu đánh giá riêng & công nhận kết quả 3 nấc**:
  - API: `GET/POST /api/tracking/rounds/{id}/criteria`, `GET /api/tracking/dossiers/{id}/evaluations`, `POST /api/tracking/dossiers/{id}/evaluations/comment`, `POST /api/tracking/dossiers/{id}/evaluations/score`, `POST /api/tracking/dossiers/{id}/result/unit-confirm`, `POST /api/tracking/dossiers/{id}/result/faculty-review`, `POST /api/tracking/dossiers/{id}/result/faculty-approve`, `POST /api/tracking/dossiers/{id}/result/academic-record`.
  - Quy tắc: tổng trọng số bộ tiêu chí = 100% và khóa sau khi chấm (`DG01`), tách biệt `NHAN_XET` và `CHAM_DIEM`, chặn điểm vượt mức tối đa / tiêu chí sai đợt (`KT23`), yêu cầu đủ 2 phiếu trước khi đơn vị xác nhận (`KT22`), bắt buộc đúng trình tự Đơn vị → Khoa → Phòng Đào tạo (`KT24`).
