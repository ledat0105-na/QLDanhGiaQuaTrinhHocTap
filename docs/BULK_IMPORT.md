# Nhập hàng loạt từ Excel (`IMPORT_STUDENTS_EXCEL`, `IMPORT_GRADES_EXCEL`)

- **Hai bước an toàn:** `commit=false` chỉ đọc, kiểm tra và trả danh sách lỗi từng dòng (`errors`); `commit=true` chỉ ghi nguyên tử khi **0 lỗi**.
- **Giới hạn & Bảo mật:** tệp tối đa `5 MB`, tối đa `1000` dòng/lần; từ chối mọi ô `FORMULA` hoặc chuỗi mở đầu bằng `=`, `+`, `@`, `\t`, `\r` để chống CSV/Excel injection.
- **Quy ước điểm:** ô trống (`BLANK` hoặc rỗng) được lưu thành `null` (chưa nhập), khác hoàn toàn với điểm `0` hợp lệ.
- **Phân quyền:** `IMPORT_STUDENTS_EXCEL` chỉ cho `QUAN_TRI`, `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`; `IMPORT_GRADES_EXCEL` kiểm tra GVHD phụ trách qua `GradeService.view`/`save`.
- **Kiểm thử:** [BulkExcelImportTest.java](../server/src/test/java/vn/quanlythuctap/server/report/BulkExcelImportTest.java).
