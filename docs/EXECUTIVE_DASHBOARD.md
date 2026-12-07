# Bảng điều khiển Ban Giám hiệu / Khoa (`EXECUTIVE_DASHBOARD`)

- **Action socket `9443`:** `EXECUTIVE_DASHBOARD` ([ExecutiveDashboardService.java](../server/src/main/java/vn/quanlythuctap/server/report/ExecutiveDashboardService.java)).
- **Phân quyền & phạm vi Khoa:** chỉ `BAN_GIAM_HIEU`, `TRUONG_KHOA`, `PHO_KHOA`, `GIAO_VU`, `NHAN_VIEN_DAO_TAO`, `PHO_PHONG_DAO_TAO`, `QUAN_TRI`; lãnh đạo Khoa tự động lọc theo phạm vi Khoa qua `WorkflowStore`.
- **Chỉ số & Biểu đồ:** tổng hồ sơ, tồn đọng, đang thực tập, hoàn thành, quá hạn, phân bố theo giai đoạn (biểu đồ cột `Graphics2D` Swing thuần trong [ExecutiveDashboardWindow.java](../client/src/main/java/vn/quanlythuctap/client/ExecutiveDashboardWindow.java)) và bảng so sánh giữa các đợt thực tập.
- **Kiểm thử:** [ExecutiveDashboardTest.java](../server/src/test/java/vn/quanlythuctap/server/report/ExecutiveDashboardTest.java).
