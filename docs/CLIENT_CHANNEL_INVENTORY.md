# Kiểm kê kênh giao tiếp & Độ phủ chức năng Swing (`client/`)

Tài liệu cập nhật kết quả quét trực tiếp mã nguồn `client/src/main/java` và `server/src/main/java/vn/quanlythuctap/server/socket/` trên nhánh `upgrade/quality` (sau khi hoàn tất Bước C, Bước D và Giai đoạn 5 qua Swing + Socket `9443`).

---

## 1. Bảng kiểm kê kênh giao tiếp theo từng file Swing

| File / Cửa sổ Swing | Kênh hiện tại | Còn dùng HTTP / RMI / Socket cũ? | Chi tiết & Ghi chú | Trạng thái |
|---|---|---|---|---|
| `ClientMain` / `ClientController` / `InternshipView` | **Unified Socket (`9443`)** | **Không dùng RMI** (`RemoteException` chỉ do chữ ký interface `InternshipRemote`) | Đi qua `UnifiedRemoteAdapter` → `UnifiedSocketClient` + `SwingErrorMessages` | Đã hợp nhất `9443` |
| `AcademicCatalogApi` (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `AccountManagementWindow`) | **Unified Socket (`9443`)** | **Không** | Gọi `CATALOG_*`, `COURSE_CLASS_*`, `CLASS_ROSTER_*`, `ACCOUNT_*`, `STUDENT_*`, `MANAGED_ORGANISATIONS` | Đã hợp nhất `9443` |
| `ForgotPasswordDialog` | **Unified Socket (`9443`)** | **Không** | Gọi `FORGOT_PASSWORD_*` qua `UnifiedSocketClient` | Đã hợp nhất `9443` |
| `StudentClientMain` | **Unified Socket (`9443`)** | **Không** | Dùng `UnifiedRemoteAdapter` + `UnifiedSocketClient` (`WF_CASES`, `DOC_*`, `NOTIFICATIONS_*`) | Đã hợp nhất `9443` |
| **`WorkflowWindow.java`** | **Unified Socket (`9443`)** *(fallback HTTP chỉ dùng cho legacy smoke `socket == null`)* | Upload minh chứng đã chuyển sang `UnifiedEvidenceClient` chunked qua `9443`; giữ nhánh fallback `call(...)` khi `socket == null` để không vỡ `WorkflowWindowSmoke` | Gọi `WF_*`, `EVIDENCE_*`, `TRACKING_*`, `REPORT_EXPORT`, `NOTIFICATIONS_*`, mở `TrackingWindow`, dùng `SwingErrorMessages` | Đã hợp nhất `9443` (cập nhật GĐ5: thêm `WF_ADVISORS`, `WF_DOSSIER_ASSIGN_ADVISOR`, `WF_DOSSIER_INTAKE`, `WF_UNIT_CONTACTS`, `WF_DOSSIER_UNIT_DECISION`) |
| **`TrackingWindow.java`** *(mới — GĐ5)* | **Unified Socket (`9443`)** | **Không** | 4 tab: Tiêu chí chấm điểm (`TRACKING_CRITERIA_*`), Lịch thực tập (`TRACKING_SCHEDULE*`), Nhật ký & Chuyên cần (`TRACKING_LOG*` + `UnifiedEvidenceClient`), Đánh giá nhận xét & điểm (`TRACKING_EVALUATIONS_GET`, `TRACKING_COMMENT_SAVE`, `TRACKING_SCORE_SAVE`), dùng `SwingErrorMessages` | Mới thêm trên `9443` |
| `DocumentClientMain.java` | **Unified Socket (`9443`)** | **Không** (đã chuyển từ `9090` sang `UnifiedDocumentClient` cổng `9443`) | Gọi `DOC_*` qua `9443` | Đã hợp nhất `9443` |
| `GradeClientMain.java` | **Unified Socket (`9443`)** | **Không** (đã chuyển từ `9091` sang `UnifiedGradeClient` cổng `9443`) | Gọi `GRADE_*` qua `9443` | Đã hợp nhất `9443` |
| `AuditLogWindow`, `ExecutiveDashboardWindow`, `SessionManagementWindow` | **Unified Socket (`9443`)** | **Không** | Gọi `AUDIT_LOG_LIST`, `EXECUTIVE_DASHBOARD`, `SESSIONS_LIST`, `SESSION_REVOKE*` | Đã hợp nhất `9443` |

**Tổng kết kiểm kê kênh:**
- **RMI (`LocateRegistry` / `Naming`):** **0 chỗ** trong `client/src/main`.
- **Legacy socket `9090` / `9091`:** **0 chỗ** trong `client/src/main`.
- **HTTP (`HttpClient`):** chỉ còn nhánh fallback `socket == null` trong `WorkflowWindow.java` (mọi phiên đăng nhập thật từ `ClientMain` đều truyền `socket != null` và chạy 100% qua `9443`).

---

## 2. Độ phủ chức năng Swing theo giai đoạn nghiệp vụ (Giai đoạn 1–7)

Đối chiếu trực tiếp mã nguồn `@RestController` vs `RequestDispatcher`/`WorkflowSocketHandlers`/`Phase5SocketPolicy` vs cửa sổ Swing trong `client/src/main/java` *(chỉ ghi nhận hiện trạng, chưa viết code bổ sung cho các giai đoạn ngoài GĐ5)*.

| Giai đoạn nghiệp vụ | Trạng thái trên Swing + Socket `9443` | Phần ĐÃ ĐỦ trên Swing + Socket `9443` | Phần CÒN THIẾU (hiện chỉ có REST/Web hoặc chỉ có Socket) |
|---|---|---|---|
| **Giai đoạn 1 — Nhập tín chỉ, Đề xuất & Xét sơ bộ (F1)** | **Đủ** | `WorkflowWindow` chế độ `Xét sơ bộ` + bảng tín chỉ theo ngành/lớp: `WF_CREDIT_CLASS_VIEW`, `WF_CREDIT_THRESHOLD_SAVE`, `WF_CREDIT_SAVE`, `WF_CREDIT_VERIFY`, `WF_CREDIT_PROPOSE`, `WF_CREDIT_HISTORY`, `WF_CANDIDATES`, `WF_PRELIMINARY` (`DE_XUAT`, `SO_BO_DAO_TAO`, `SO_BO_CTSV`, `XU_LY_NGOAI_LE_SO_BO`, `BAN_GIAO_KHOA`). | Không có khoảng trống ở luồng chính. |
| **Giai đoạn 2 — Kế hoạch & Mở đợt thực tập (DK-01)** | **Đủ** | `InternshipView` tab `Đợt thực tập` + `Xét điều kiện` và `WorkflowWindow` chế độ `Kế hoạch`: `CREATE_PLAN_ROUND`, `CHANGE_PLAN_ROUND_STATUS`, `SAVE_ELIGIBILITY`, `WF_ROUNDS`, `WF_PLAN_STEP` (`CAU_HINH_KE_HOACH`, `THAM_DINH_KE_HOACH`, `TRINH_BGH`, `BGH_PHE_DUYET`, `BGH_TRA_LAI`, `KHAC_PHUC_KE_HOACH`). | Không có khoảng trống ở luồng chính. |
| **Giai đoạn 3 — Đăng ký & Xét duyệt cho đi thực tập (F2)** | **Đủ luồng chính, còn thiếu 2 nhánh phụ** | `InternshipView`/`StudentClientMain`/`WorkflowWindow`: `SUBMIT_DOSSIER`, `WF_DOSSIER_PROCESS` (`KIEM_TRA_VONG_1`, `KIEM_TRA_VONG_2`, `TRA_BO_SUNG`, `XU_LY_NGOAI_LE`), `WF_DOSSIER_VERIFY`, `WF_DOSSIER_FACULTY_REVIEW`, `DECIDE_DOSSIER`, `WF_DOSSIER_ADJUST` (`GIOI_THIEU_DON_VI`, `GIA_HAN_TIM_DON_VI`, `DUNG_HO_SO`). | **Chưa có Socket + Swing:** (1) SV nộp bổ sung hồ sơ (`PUT /api/dossiers/{dossierId}/supplement`); (2) Gán đơn vị cho hồ sơ chưa có đơn vị (`POST /api/dossiers/{dossierId}/organisation`). |
| **Giai đoạn 4 — Văn bản: Giấy giới thiệu & Đề cương (VB-01..03)** | **Đủ Socket `9443`, còn thiếu 2 nút trên Swing** | Socket `9443` có đủ `DOC_DOSSIERS`, `DOC_TEMPLATES`, `DOC_VERSIONS`, `DOC_CREATE`, `DOC_SUBMIT`, `DOC_SIGN`, `DOC_CHECK_ADMIN`, `DOC_RETURN`, `DOC_STAMP`, `DOC_ISSUE`, `DOC_RECEIVE`. `DocumentClientMain` & `StudentClientMain` có Tạo phiên bản, Gửi ký, Ký xác nhận, Đóng dấu, Phát hành, Nhận lại, In. | **Chưa có nút trên `DocumentClientMain`:** (1) Checklist Hành chính (`DOC_CHECK_ADMIN` — cần gọi qua socket trước khi đóng dấu nếu áp dụng checklist bắt buộc); (2) Trả lại văn bản có lý do (`DOC_RETURN`). |
| **Giai đoạn 5 — Tiếp nhận đơn vị, Phân công, Theo dõi & Đánh giá (TD-01..02)** | **Đủ 10/10 bước lõi** | `WorkflowWindow` (`WF_ADVISORS`, `WF_DOSSIER_ASSIGN_ADVISOR`, `WF_DOSSIER_INTAKE`, `WF_UNIT_CONTACTS`, `WF_DOSSIER_UNIT_DECISION`) + `TrackingWindow` (`TRACKING_CRITERIA_*`, `TRACKING_SCHEDULE*`, `TRACKING_LOG*` + `UnifiedEvidenceClient`, `TRACKING_EVALUATIONS_GET`, `TRACKING_COMMENT_SAVE`, `TRACKING_SCORE_SAVE`). Chi tiết tại [PHASE5_COVERAGE.md](PHASE5_COVERAGE.md). | *Nhánh phụ ngoài 10 bước lõi:* Sự cố & Giám sát (`GET/POST/PUT /api/tracking/.../incidents`) hiện chỉ có trên REST, chưa có action socket `TRACKING_INCIDENT_*` và tab Swing. |
| **Giai đoạn 6 — Tổng hợp đơn vị, Nộp báo cáo, Kiểm tra cuối kỳ & Duyệt kết quả (F7 / TD-03)** | **Đủ** | `WorkflowWindow` chế độ `Hồ sơ`: `WF_DOSSIER_ADJUST` (`TONG_HOP_DON_VI`, `TRA_LAI_TONG_HOP`, `DE_NGHI_DIEU_CHINH`, `THAM_DINH_DIEU_CHINH`, `TU_CHOI_DIEU_CHINH`, `PHE_DUYET_DIEU_CHINH`), `TRACKING_UNIT_CONFIRM`, `WF_FINAL_REPORT`, `WF_FINAL_CHECKLIST`, `TRACKING_FACULTY_REVIEW`, `TRACKING_FACULTY_APPROVE`, tải minh chứng chunked `EVIDENCE_UPLOAD_*`. | Không có khoảng trống ở luồng chính. |
| **Giai đoạn 7 — Ghi nhận chính thức, Điều hành BGH & Tra cứu (F8)** | **Đủ Ghi nhận & BGH, còn thiếu 2 màn tra cứu** | `WorkflowWindow` (`TRACKING_ACADEMIC_RECORD`, `CHI_DAO_BGH`, `REPORT_EXPORT` PDF/XLSX), `ExecutiveDashboardWindow` (`EXECUTIVE_DASHBOARD`), `AuditLogWindow` (`AUDIT_LOG_LIST`), `SessionManagementWindow` (`SESSIONS_LIST`/`SESSION_REVOKE*`). | **Chưa có Socket + Swing:** (1) Màn hình SV tra cứu điểm/kết quả đã công bố (`GET /api/me/ket-qua`); (2) Tra cứu công khai trạng thái hồ sơ theo MSSV (`GET /api/tra-cuu/ho-so`). |
