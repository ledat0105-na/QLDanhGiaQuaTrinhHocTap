# Mục lục tài liệu (`docs/`)

Tất cả tài liệu báo cáo lịch sử được **giữ nguyên, không xóa** và phân loại rõ ràng thành **Đang hiệu lực** (nguồn sự thật hiện tại) và **Lịch sử / Tham khảo** (báo cáo các đợt kiểm toán/di trú trước).

---

## 1. Tài liệu đang hiệu lực (Nguồn sự thật hiện tại)

| Tài liệu | Nội dung chính | Trạng thái |
|---|---|---|
| [PROGRESS.md](PROGRESS.md) | Tiến độ & kết quả kiểm thử thật theo từng đợt nâng cấp (`upgrade/quality`, `upgrade/auth-hardening`, `fix/legacy-smokes`) | **Đang hiệu lực** |
| [AUTH_HARDENING.md](AUTH_HARDENING.md) | Chính sách mật khẩu, `V10__auth_hardening.sql`, làm chậm phân tán, phục hồi quản trị cục bộ & khoảng hở REST | **Đang hiệu lực** |
| [PHASE5_COVERAGE.md](PHASE5_COVERAGE.md) | Bảng đối chiếu độ phủ Giai đoạn 5 (REST vs Unified Socket `9443` vs Swing) & `Phase5SocketPolicy` | **Đang hiệu lực** |
| [DEMO_SCRIPT_PHASE5.md](DEMO_SCRIPT_PHASE5.md) | Kịch bản demo đầy đủ Giai đoạn 5 bằng Swing + Unified Socket `9443` | **Đang hiệu lực** |
| [BASELINE.md](BASELINE.md) | Báo cáo baseline GĐ0 (lệnh, kết quả thật, thống kê dòng code, điểm nghẽn ban đầu) | **Đang hiệu lực** |
| [FLYWAY_UPGRADE.md](FLYWAY_UPGRADE.md) | Hướng dẫn nâng cấp từ 8 file `database/*.sql` cũ sang Flyway (`V1..V10`, `baselineOnMigrate`) | **Đang hiệu lực** |
| [BACKUP_ROLLBACK.md](BACKUP_ROLLBACK.md) | Quy trình sao lưu `mysqldump`, kiểm thử khôi phục tự động (`MysqlBackupRestoreTest`) và rollback | **Đang hiệu lực** |
| [CLIENT_CHANNEL_INVENTORY.md](CLIENT_CHANNEL_INVENTORY.md) | Kiểm kê các điểm trong `client/` còn dùng HTTP/RMI/raw socket 9090–9091 | **Đang hiệu lực** |
| [CHANNEL_CONSOLIDATION.md](CHANNEL_CONSOLIDATION.md) | Lộ trình hợp nhất toàn bộ Swing/Socket về Unified TLS Socket Gateway `9443` | **Đang hiệu lực** |
| [TASK_CATALOG.md](TASK_CATALOG.md) | Chi tiết nghiệp vụ theo mã công việc (`CUO-`, `VB-`, `HAI-`, `TRA-`, `DAT-`, luồng 6 giai đoạn) | **Đang hiệu lực** |
| [VPS_DEPLOYMENT_GUIDE.md](VPS_DEPLOYMENT_GUIDE.md) | Hướng dẫn triển khai server lên VPS Linux (systemd, TLS keystore, tường lửa) | **Đang hiệu lực** |
| [DEPLOYMENT_CHECKLIST.md](DEPLOYMENT_CHECKLIST.md) | Checklist kiểm tra trước khi đưa hệ thống lên vận hành thật | **Đang hiệu lực** |

---

## 2. Tài liệu chuyên đề nghiệp vụ (Tham khảo)

| Tài liệu | Nội dung chính | Trạng thái |
|---|---|---|
| [THEO_DOI.md](THEO_DOI.md) | Đặc tả phân hệ Theo dõi, lịch biểu, nhật ký, sự cố, đánh giá (`TD-01..TD-03`) | Tham khảo |
| [DUYET_CONG_BO.md](DUYET_CONG_BO.md) | Đặc tả quy trình duyệt và công bố bảng điểm | Tham khảo |
| [DOI_CHIEU_TOAN_BO_SLIDE.md](DOI_CHIEU_TOAN_BO_SLIDE.md) | Bảng đối chiếu chức năng theo toàn bộ slide yêu cầu | Tham khảo |
| [NGHIEM_THU_VA_SAO_LUU.md](NGHIEM_THU_VA_SAO_LUU.md) | Tài liệu nghiệm thu & script sao lưu cũ (`backup-workflow.ps1`) — *xem thêm `BACKUP_ROLLBACK.md`* | Lịch sử / Bổ sung |

---

## 3. Báo cáo kiểm toán & di trú theo các đợt trước (Lịch sử — giữ nguyên, không xóa)

| Tài liệu | Nội dung | Trạng thái |
|---|---|---|
| [ARCHITECTURE_AUDIT.md](ARCHITECTURE_AUDIT.md) | Kiểm toán kiến trúc giai đoạn trước | Lịch sử |
| [SECURITY_AUDIT.md](SECURITY_AUDIT.md) | Kiểm toán bảo mật giai đoạn trước *(đã bổ sung hardening ở GĐ3 — xem `PROGRESS.md`)* | Lịch sử |
| [TEST_REPORT.md](TEST_REPORT.md) | Báo cáo kiểm thử giai đoạn trước *(xem `PROGRESS.md` cho bộ JUnit 5 + MySQL 8 mới nhất)* | Lịch sử |
| [LOAD_TEST_REPORT.md](LOAD_TEST_REPORT.md) | Báo cáo kiểm thử tải | Lịch sử |
| [PRODUCTION_READINESS_REPORT.md](PRODUCTION_READINESS_REPORT.md) | Đánh giá sẵn sàng sản phẩm đợt trước | Lịch sử |
| [PHASE_9_1_SERVER_ACCEPTANCE_REPORT.md](PHASE_9_1_SERVER_ACCEPTANCE_REPORT.md) | Nghiệm thu server đợt 9.1 | Lịch sử |
| [PHASE_10_0_CLIENT_AUDIT_REPORT.md](PHASE_10_0_CLIENT_AUDIT_REPORT.md) | Kiểm toán client Swing đợt 10.0 | Lịch sử |
| [PHASE_10_1_ACADEMIC_SOCKET_MIGRATION_REPORT.md](PHASE_10_1_ACADEMIC_SOCKET_MIGRATION_REPORT.md) | Báo cáo chuyển phân hệ học vụ sang socket 9443 | Lịch sử |
| [PHASE_10_1_1_ROLE_UI_RBAC_FIX_REPORT.md](PHASE_10_1_1_ROLE_UI_RBAC_FIX_REPORT.md) | Báo cáo rà soát RBAC giao diện 15 vai trò | Lịch sử |
| [POST_PHASE_10_1_BUSINESS_WORKFLOW_AUDIT.md](POST_PHASE_10_1_BUSINESS_WORKFLOW_AUDIT.md) | Kiểm toán luồng nghiệp vụ sau đợt 10.1 | Lịch sử |
| [PHASE_10_2_WORKFLOW_CLIENT_AUDIT_REPORT.md](PHASE_10_2_WORKFLOW_CLIENT_AUDIT_REPORT.md) | Kiểm toán client quy trình đợt 10.2 | Lịch sử |
| [PHASE_10_3A_WORKFLOW_SOCKET_MIGRATION_REPORT.md](PHASE_10_3A_WORKFLOW_SOCKET_MIGRATION_REPORT.md) | Báo cáo chuyển quy trình sang socket 9443 | Lịch sử |
| [PHASE_10_3A_1_POST_MIGRATION_AUDIT_REPORT.md](PHASE_10_3A_1_POST_MIGRATION_AUDIT_REPORT.md) | Kiểm toán sau di trú đợt 10.3a.1 | Lịch sử |
| [PHASE_10_4A_LIMITED_STEP_1_11_REPORT.md](PHASE_10_4A_LIMITED_STEP_1_11_REPORT.md) | Báo cáo bước 1 & 11 (tín chỉ sơ bộ) | Lịch sử |
| [PHASE_10_4A_1_RBAC_MIGRATION_REVIEW.md](PHASE_10_4A_1_RBAC_MIGRATION_REVIEW.md) | Đánh giá di trú RBAC đợt 10.4a.1 | Lịch sử |
| [FINAL_ACCEPTANCE_PHASE_10_4B_REPORT.md](FINAL_ACCEPTANCE_PHASE_10_4B_REPORT.md) | Báo cáo nghiệm thu tổng đợt 10.4b | Lịch sử |
