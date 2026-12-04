# Kiểm tra nghiệm thu và vận hành

## Kết quả kiểm chứng tự động

`gradlew.bat build` và các smoke task của repository được chạy trên JDK 17. Luồng theo slide chạy trên store demo và trên một database MySQL QA riêng. Bộ test đi qua toàn bộ luồng F1–F8, kiểm tra các trạng thái bàn giao, người nhận, checklist, chữ ký, kết quả chính thức và menu/quyền của 15 loại tài khoản hệ thống. Không chạy luồng ghi dữ liệu trên database production.

Các bài smoke API và Swing là kiểm thử kỹ thuật, không thay cho việc người dùng nghiệp vụ duyệt giao diện theo quy chế đã ban hành.

`trackingPolicySmoke` xác nhận kết luận đạt yêu cầu ngưỡng được trường cấu hình, không có giá trị mặc định. Trong lượt smoke tích hợp, biến `INTERNSHIP_PASS_THRESHOLD=5` chỉ được đặt tạm cho tiến trình kiểm thử.

`client:workflowUiSmoke` dựng các cửa sổ Swing cho 15 vai trò, tải ba hàng đợi qua TCP Socket fixture thuần (`java.net.ServerSocket`/`java.net.Socket`) và kiểm tra số thao tác được hiển thị theo vai trò/trạng thái. `client:nhapDiemUiSmoke`, `client:vanbanUiSmoke` và `client:desktopUiSmoke` kiểm tra tương tác giao diện trực tiếp với `UnifiedSocketServer`. Đây là kiểm thử giao diện tự động, không phải biên bản UAT do Phòng Đào tạo/CTSV/Khoa ký.

## Backup MySQL và tệp minh chứng

Ứng dụng lưu metadata minh chứng trong MySQL và bytes của tệp trong thư mục `data/workflow-files` (hoặc đường dẫn trong `WORKFLOW_UPLOAD_DIR`). Phải sao lưu cả hai. Khi khôi phục, giữ nguyên tên tệp UUID và thư mục đích.

Trước khi backup, dừng server ứng dụng để không có lượt tải tệp đang chạy. Mở PowerShell tại thư mục dự án và đặt credentials chỉ trong phiên hiện tại:

```powershell
$env:DB_USER = 'root'
$env:DB_PASSWORD = Read-Host 'MySQL password' -AsSecureString | ConvertFrom-SecureString -AsPlainText
.\scripts\backup-workflow.ps1
Remove-Item Env:DB_PASSWORD
```

Script tạo archive gồm `database.sql` và toàn bộ `workflow-files`. Nó dùng tệp cấu hình MySQL tạm có ACL riêng cho tài khoản Windows đang chạy script, rồi xóa tệp cấu hình đó. Bảo vệ archive như dữ liệu hồ sơ sinh viên; chuyển archive sang nơi lưu backup an toàn.

Để khôi phục, giải nén archive vào thư mục tạm, kiểm tra database đích và sau đó chạy:

```powershell
Get-Content -Raw database.sql | mysql -u root -p
Copy-Item -Recurse -Force workflow-files 'C:\duong-dan-server\data\workflow-files'
```

Nếu server dùng `WORKFLOW_UPLOAD_DIR`, chép tệp vào đúng đường dẫn đã cấu hình. Không khôi phục đè database đang có dữ liệu nếu chưa kiểm tra tên database đích và có bản backup hiện tại.

## Phần cần phía trường xác nhận trước biên bản nghiệm thu

- Bản hiện tại dùng luồng mặc định mô tả trong slide, theo lựa chọn của nhóm; trường có thể điều chỉnh cờ `requiresBGH` cho từng kế hoạch. Quy chế phải xác định bước nào bắt buộc BGH duyệt.
- Mỗi lần bàn giao có thể ghi hạn xử lý theo quy chế; hệ thống cảnh báo và thống kê quá hạn theo ngày đã ghi. Hạn bổ sung cho sinh viên được lưu riêng và bắt buộc khi trả bổ sung.
- Slide không cho số ngày xử lý, ngưỡng nghỉ hoặc điểm đạt tối thiểu. Những con số này vẫn cần người có thẩm quyền cấu hình/chốt; hệ thống không tự áp ngưỡng 7 ngày, 3 ngày hay một điểm đạt mặc định. Trước khi xác nhận kết quả thực tập, cấu hình `INTERNSHIP_PASS_THRESHOLD` từ 0 đến 10 theo quy chế đã duyệt.
- Người đại diện nghiệp vụ cần thao tác UAT trên các màn hình với tài khoản thật theo từng vai trò và ký xác nhận. Smoke test không xác nhận tính đúng đắn của nội dung quy chế.
- Kiểm thử tải đồng thời và mất mạng cần dựa trên số người dùng mục tiêu, cấu hình triển khai và môi trường gần production; hiện không được tuyên bố là đã đạt nếu chưa có các ngưỡng đó.

## Mã nguồn

Các thay đổi hiện ở nhánh `feature/socket-server`. Xem đối chiếu slide tại `DOI_CHIEU_TOAN_BO_SLIDE.md`, báo cáo E2E tại `E2E_TEST_REPORT.md` và báo cáo kiểm toán tại `FINAL_AUDIT_REPORT.md`.
