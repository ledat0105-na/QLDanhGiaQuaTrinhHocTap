# Đối chiếu slide và kết quả hoàn thiện

Ngày cập nhật: 04/12/2026
Nhánh: `feature/socket-server` (kiến trúc Client–Server thuần TCP Socket Standalone, loại bỏ hoàn toàn HTTP/REST/RMI/Spring Boot)
Nguồn nghiệp vụ: `Phan_tich_nghiep_vu_quan_ly_thuc_tap.pptx` (30 slide vật lý), cùng hai bảng phân công HV/DK/VB/TD và DAT/CUO/HAI/TRA trong yêu cầu.

## Kết quả

Luồng chính đã được nối từ đề xuất và xét sơ bộ, tạo đợt, đăng ký, hai vòng Giáo vụ kiểm tra, xác minh độc lập, Khoa duyệt, văn bản, theo dõi, hai phiếu đánh giá, xác nhận đơn vị, checklist cuối kỳ đến ghi nhận kết quả và tra cứu của sinh viên. Các nhánh điều chỉnh, gia hạn, tạm dừng, sự cố, trả hồ sơ và BGH cũng đã có API và giao diện xử lý.

Build hiện tại đạt trên JDK 17. Toàn bộ suite đạt qua TCP Socket thuần: 14 server smoke (`:server:allSmokeTests`) + 4 Swing UI integration smoke (`desktopUiSmoke`, `vanbanUiSmoke`, `nhapDiemUiSmoke`, `workflowUiSmoke`) và kiểm thử E2E 29 bước chế độ `demo`. Xem chi tiết tại `E2E_TEST_REPORT.md` và `FINAL_AUDIT_REPORT.md`.

Không thể tự xác nhận nghiệm thu nghiệp vụ thay cho trường: đã chọn mặc định theo slide, nhưng vẫn cần đối chiếu quy chế/ngưỡng/thời hạn và UAT do người dùng nghiệp vụ thực hiện. Các giới hạn còn lại ở cuối tài liệu.

## Các lỗi và thiếu sót đã xử lý

- **F1:** Có đề xuất của Phòng Đào tạo/CTSV, hai vòng xét sơ bộ độc lập, bàn giao danh sách đạt cho Khoa; tạo đợt chỉ sau khi hồ sơ sinh viên đủ điều kiện sơ bộ.
- **F2:** Giáo vụ có vòng kiểm tra 1 và vòng kiểm tra 2; hỗ trợ đạt, bổ sung, không đủ điều kiện và chờ/xử lý ngoại lệ. Mỗi lần xác minh chuyển đúng nhân viên hoặc Phó phòng.
- **Phân quyền:** GIAO_VU không còn duyệt/công bố điểm; quyền kiểm tra vòng 1/2 nằm ở Giáo vụ; xác minh do hai phòng và Phó phòng đảm nhiệm. Kiểm tra phạm vi Khoa và người được phân công được áp dụng ở cả DemoStore và MysqlStore.
- **F3/F7:** Giáo vụ xác nhận checklist đơn vị trước thẩm định; quản lý đơn vị tổng hợp lịch, nhật ký, đề cương, hai phiếu và minh chứng; đại diện đơn vị xác nhận riêng; Giáo vụ kiểm tra đủ bộ cuối kỳ trước Phó khoa/Khoa duyệt.
- **F8:** Ban Giám hiệu có menu điều hành, tổng hợp hồ sơ, ngành, tồn đọng, hạn và cảnh báo; có thể chỉ đạo xử lý. BGH có nhánh duyệt kế hoạch khi kế hoạch được cấu hình bắt buộc.
- **Bàn giao:** WorkflowPipeline lưu người gửi, người nhận, vai trò, trạng thái, nội dung, minh chứng và thời điểm. Các bước xử lý mới dùng chung pipeline và kiểm tra phạm vi.
- **Tính toàn vẹn quyết định:** Checklist cuối kỳ gắn với hash/phiên bản đề cương; thay đổi GVHD, người phụ trách, đơn vị hoặc thời hạn làm mất hiệu lực xác nhận liên quan và yêu cầu rà soát lại.
- **Văn bản:** Có mẫu quyết định, số bản/phụ lục/thông tin phát hành, checklist Hành chính, trả lại có lý do, đóng dấu, phát hành và ghi nhận nhận lại. Người hướng dẫn tại doanh nghiệp được ký khi đúng phân công.
- **Theo dõi/sự cố:** Có đề nghị đổi đơn vị/GVHD/người phụ trách, gia hạn, tạm dừng/tiếp tục, biên bản; Phó khoa thẩm định và Trưởng khoa quyết định. Chỉ quản lý được phân công tổng hợp; đại diện đơn vị xác nhận riêng.
- **Minh chứng:** Tệp tải lên có giới hạn kích thước, phiên bản, hash và người tải; checklist kiểm tra tệp tồn tại và còn nguyên hash.
- **Thống kê điểm:** Có thống kê một lớp và tổng hợp theo học kỳ; tỷ lệ đạt chỉ tính khi nhập ngưỡng. Menu không cấp công việc cho vai trò bị API từ chối.
- **Swing:** Đã nối cửa sổ “Quy trình & bàn giao” vào ứng dụng chính để vai trò đã đăng nhập mở các công việc theo quyền.

## Đối chiếu 30 slide

- **Slide 1–5 — Bối cảnh, tác nhân, nhóm chức năng và cấu trúc:** Vai trò, chức năng và phạm vi dữ liệu được thể hiện trong menu/API; MVC vẫn chia sẻ nghiệp vụ giữa controller, service và hai store.
- **Slide 6–9 — F1/F2 và quyết định cho đi:** Đề xuất, xét sơ bộ, hai vòng Giáo vụ, xác minh hai phòng, checklist đơn vị, Phó khoa thẩm định và Trưởng khoa duyệt được triển khai; có đường ngoại lệ và bổ sung.
- **Slide 10–11 — Văn bản và tiếp nhận:** Ký, checklist hành chính, trả lại, dấu/phát hành, ngày nhận lại, tiếp nhận và phân công đơn vị/GVHD được triển khai.
- **Slide 12–13 — Theo dõi và công nhận kết quả:** Lịch, nhật ký, chuyên cần, sự cố, hai phiếu, xác nhận doanh nghiệp, checklist cuối kỳ và ghi nhận học vụ được triển khai.
- **Slide 14–17 — Vai trò, RACI và giám sát:** Vai trò Giáo vụ/Phó khoa/Trưởng khoa/Phó phòng/PĐT/CTSV/đơn vị/BGH được phân tách; BGH xem dashboard và ra chỉ đạo; kế hoạch có thể yêu cầu BGH duyệt.
- **Slide 18–22 — Luồng thuận và ngoại lệ:** Có bàn giao, trả bổ sung, đổi người/đơn vị, gia hạn, tạm dừng, sự cố và trả hồ sơ. Điều kiện ngày/hạn và yêu cầu nghiệp vụ được kiểm tra ở service.
- **Slide 23–28 — Menu và màn hình:** Web có menu theo vai trò, xử lý hồ sơ, tải minh chứng, điều hành và thống kê; Swing chính đã có lối mở cửa sổ quy trình. Smoke API và Swing kiểm tra role, ba hàng đợi và thao tác hiển thị; chưa thay cho UAT mọi nhánh bằng người dùng nghiệp vụ.
- **Slide 29 — Truy vết:** Lịch sử lưu người xử lý, người nhận, vai trò, thời điểm và minh chứng; file có hash/phiên bản.
- **Slide 30 — Kết luận nghiệp vụ:** Luồng hiện đủ cho demo tích hợp và kiểm thử trên MySQL thử nghiệm; nghiệm thu cuối vẫn cần chốt quy chế trường và thao tác người dùng ở các nhánh.

## Hai bảng phân công

### HV/DK/VB/TD

- HV-01/HV-02/HV-03: Quản lý đơn vị, tài khoản/vai trò/phạm vi và hồ sơ sinh viên.
- DK-01/DK-02/DK-03: Kế hoạch/đợt, xét điều kiện, tiếp nhận, phân công, thiếu đơn vị và bàn giao.
- VB-01/VB-02/VB-03: Đề cương theo phiên bản, chữ ký ba bên phù hợp phân công, giấy giới thiệu, kiểm tra/dấu/phát hành/nhận lại.
- TD-01/TD-02/TD-03: Lịch, nhật ký, chuyên cần, sự cố, phiếu nhận xét/phiếu điểm riêng, xác nhận và kết quả.

### DAT/CUO/HAI/TRA

- DAT-01/DAT-02/DAT-03/DAT-04: Cấu trúc Java/Spring/Gradle/MySQL, đăng nhập/phân quyền, tra cứu kết quả đã công bố, demo mở lớp–nhập–duyệt–công bố–tra cứu.
- CUO-01/CUO-02/CUO-03: Học kỳ/học phần, lớp, giảng viên, danh sách sinh viên, chặn trùng và bảo toàn dữ liệu điểm.
- HAI-01/HAI-02/HAI-03: Cấu hình thành phần, nhập nháp, phân biệt ô trống với 0, kiểm tra trọng số; ví dụ 8/7/6/9 cho kết quả 7,60.
- TRA-01/TRA-02/TRA-03: Hàng chờ/trả lại, duyệt/công bố đúng vai trò, lịch sử phiên bản, thống kê lớp và tổng hợp học kỳ.

## Kiểm thử đã chạy

- `gradle build`: thành công trên Gradle 8.8/JDK 17.
- Smoke demo (thuần TCP Socket): `socketSmoke`, `internshipSocketSmoke`, `workflowSmoke`, `trackingSmoke`, `trackingPolicySmoke`, `workflowSlideSmoke`, `vanbanSmoke`, `nhapDiemSmoke`, `courseGradeSmoke`, `academicManagementSmoke`, `lopSmoke`, `lopHocPhanSmoke`, `lopSinhVienSmoke`, `duyetCongBoSmoke`, `desktopUiSmoke`, `vanbanUiSmoke`, `nhapDiemUiSmoke`, `workflowUiSmoke` — đều đạt.
- `workflowSlideSmoke` trên MySQL thử nghiệm `quan_ly_thuc_tap_hailn_test` — đạt; kiểm tra F1/F2, ngoại lệ/bổ sung, bàn giao có người nhận, checklist đơn vị/cuối kỳ, kết quả và tra cứu.
- `workflowSlideSmoke` xác nhận hạn xử lý bàn giao được lưu và bị xóa sau khi chuyển bước; `trackingPolicySmoke` kiểm tra không có ngưỡng điểm mặc định và xác thực cấu hình 0–10.
- `courseGradeSmoke` — đạt, gồm kiểm tra tổng hợp học kỳ và chặn GIAO_VU khỏi thống kê.
- `node --check` cho `app.js`, `workflow-process.js`, `workflow-extra.js`, `theodoi.js` — đạt. `git diff --check` không có lỗi whitespace (chỉ cảnh báo Git về chuyển LF/CRLF).
- MySQL chính `quan_ly_thuc_tap`: đã chạy migration bổ sung theo hướng additive; ứng dụng khởi động, HTTP `/` trả 200, đăng nhập BGH thành công, menu luồng điều hành có mặt, dashboard đọc được.

## Quy chế mặc định đã áp dụng theo slide

- Không đặt sẵn ngưỡng số ngày xử lý. Mỗi lần bàn giao có trường hạn xử lý tùy chọn để người có thẩm quyền ghi hạn theo quy chế; dashboard lấy đúng hạn đó để cảnh báo và đếm tồn quá hạn. Hạn bổ sung cho sinh viên là hạn riêng và vẫn bắt buộc khi trả bổ sung.
- Đã bỏ ngưỡng cảnh báo tự đặt “chờ 7 ngày” và “3 ngày chưa nhật ký”. Theo dõi dùng hạn đã ghi, lịch thực tập quá hạn và cảnh báo chưa có nhật ký; slide không quy định số ngày để tự suy ra.
- BGH duyệt kế hoạch khi quy chế yêu cầu; có cờ cấu hình theo từng kế hoạch. Không tự bật bắt buộc cho mọi kế hoạch.
- Slide không nêu điểm đạt tối thiểu hay ngưỡng nghỉ cụ thể. Các ngưỡng này không được gán số mặc định; phải cấu hình theo quy chế trường trước khi sử dụng chức năng cần ngưỡng. Kết quả thực tập yêu cầu biến môi trường `INTERNSHIP_PASS_THRESHOLD` (thang 0–10) trước khi đơn vị xác nhận kết quả.

## Giới hạn còn lại

- File minh chứng vẫn lưu trên filesystem cục bộ (`data/workflow-files`), metadata nằm trong pipeline MySQL. Đã thêm script tạo archive backup và thử thành công trên QA; khi backup/di chuyển vẫn phải sao chép thư mục tệp cùng database. Chưa tích hợp object storage hoặc đồng bộ nhiều máy chủ.
- Đã chọn dùng luồng mặc định theo slide. Các trường/điểm cấu hình không có con số trong slide (điểm đạt, ngưỡng nghỉ, hạn xử lý cụ thể và bước nào bắt buộc BGH duyệt) vẫn cần người có thẩm quyền chốt trước nghiệm thu chính thức.
- Smoke Swing tự động kiểm tra 15 role/3 hàng đợi, nhưng chưa có UAT do người dùng thao tác mọi nhánh. Chưa kiểm thử tải đồng thời và mất mạng ở từng điểm chuyển bước.
- Chưa xác nhận dữ liệu production ngoài kiểm tra kết nối/đăng nhập/dashboard; không chạy smoke nghiệp vụ ghi dữ liệu trên database chính.
- Thay đổi đang ở trạng thái chưa commit trên `hailn`.
