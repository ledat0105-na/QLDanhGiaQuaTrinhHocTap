# Xuất báo cáo PDF & Excel qua Socket 9443 (`REPORT_EXPORT`)

## 1. Kiến trúc & Bảo mật
- Xuất báo cáo được thực hiện **tại server** thông qua action `REPORT_EXPORT` trên `UnifiedSocketServer:9443` ([ReportExportService.java](../server/src/main/java/vn/quanlythuctap/server/report/ReportExportService.java)).
- Server luôn kiểm tra quyền và phạm vi trước khi xuất:
  - `DOSSIERS`: lọc theo `WorkflowStore.listWorkflowDossiers(actorId)` (không lộ hồ sơ ngoài phạm vi Khoa/vai trò).
  - `GRADES`: gọi qua `GradeService.view(actor, roundId)` (chỉ GVHD phụ trách nhóm mới được xuất).
  - `HANDOFF`: chỉ xuất biên bản bàn giao khi hồ sơ nằm trong danh sách hồ sơ mà `actor` được phép xem.
- **Tiếng Việt có dấu:** nhúng font Unicode (`LiberationSans-Regular.ttf` từ `openpdf-fonts-extra:2.0.3`, `IDENTITY_H`, `EMBEDDED`) nên không vỡ dấu trên cả Windows lẫn Linux Docker.
- **Chống Excel formula injection:** mọi chuỗi bắt đầu bằng `=`, `+`, `-`, `@`, `\t`, `\r` được thêm tiền tố `'` trước khi ghi vào ô `.xlsx`.

## 2. Giao diện Swing
- Trong `WorkflowWindow`: nút **Xuất báo cáo** cho phép chọn xuất `Danh sách hồ sơ` hoặc `Biên bản bàn giao` dưới dạng `PDF` hoặc `XLSX` qua [ReportExportHelper.java](../client/src/main/java/vn/quanlythuctap/client/ReportExportHelper.java).
- Kiểm thử tự động: [ReportExportTest.java](../server/src/test/java/vn/quanlythuctap/server/report/ReportExportTest.java).
