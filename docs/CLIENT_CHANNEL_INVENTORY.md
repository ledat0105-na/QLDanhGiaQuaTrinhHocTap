# Kiểm kê kênh giao tiếp trong `client/` (Bước 0d)

Kết quả quét toàn bộ mã nguồn `client/src/main/java` (không tự động chuyển kênh; liệt kê để quyết định từng mục).

## 1. Bảng kiểm kê tổng hợp

| File / Cửa sổ Swing | Kênh hiện tại | Còn dùng HTTP / RMI / Socket cũ? | Chi tiết & Ghi chú | Đề xuất quyết định |
|---|---|---|---|---|
| `ClientMain` / `ClientController` / `InternshipView` | **Unified Socket (9443)** | `apiUrl` chỉ truyền xuống `WorkflowWindow`; **không dùng RMI** (`java.rmi.RemoteException` chỉ do chữ ký interface `InternshipRemote`) | Mọi tác vụ chính đi qua `UnifiedRemoteAdapter` → `UnifiedSocketClient` | Giữ nguyên; bỏ `apiUrl` sau khi `WorkflowWindow` bỏ HTTP |
| `AcademicCatalogApi` (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `AccountManagementWindow`) | **Unified Socket (9443)** | **Không** (đã bỏ HTTP hoàn toàn) | Gọi `CATALOG_*`, `COURSE_CLASS_*`, `CLASS_ROSTER_*`, `ACCOUNT_*`, `STUDENT_*` | Giữ nguyên |
| `ForgotPasswordDialog` | **Unified Socket (9443)** | **Không** | Gọi `FORGOT_PASSWORD_*` qua `UnifiedSocketClient` | Giữ nguyên |
| `StudentClientMain` | **Unified Socket (9443)** | **Không** | Dùng `UnifiedRemoteAdapter` + `UnifiedSocketClient` | Giữ nguyên |
| **`WorkflowWindow.java`** (dòng 29, 365–367) | **Unified Socket (9443) + HTTP (`HttpClient`)** | **Còn HTTP** cho upload/download tệp minh chứng (`/api/minh-chung/...`) và nhánh fallback `call(...)` khi `socket == null` | Toàn bộ tác vụ JSON (`WF_*`, `TRACKING_*`, `EVIDENCE_LIST`) đã chạy qua `UnifiedSocketClient` | **Cần quyết định:** có chuyển upload/download file sang frame nhị phân/Base64 trên cổng 9443 hay giữ nguyên? |
| **`DocumentClientMain.java`** (dòng 225) | **Legacy Socket (9090)** | **Còn socket riêng 9090** (`DocumentServerMain`) | `RequestDispatcher` trên 9443 đã có đủ action `DOC_*` | **Cần quyết định:** có chuyển `DocumentClientMain` sang `UnifiedSocketClient` (9443) không? |
| **`GradeClientMain.java`** (dòng 237) | **Legacy Socket (9091)** | **Còn socket riêng 9091** (`GradeServerMain`) | `RequestDispatcher` trên 9443 đã có đủ action `GRADE_*` | **Cần quyết định:** có chuyển `GradeClientMain` sang `UnifiedSocketClient` (9443) không? |
| **`ClientConfig.java`** (dòng 32, 129) | Cấu hình | Còn trường `apiUrl` mặc định `http://127.0.0.1:8080` | Chỉ dùng để truyền cho `WorkflowWindow` upload/download minh chứng | Giữ nguyên cho đến khi `WorkflowWindow` bỏ HTTP |

## 2. Kết luận kiểm kê
- **RMI (`LocateRegistry` / `Naming`):** **0 chỗ** còn gọi trong `client/src/main`.
- **HTTP (`HttpClient`):** chỉ còn **1 chỗ** (`WorkflowWindow.java` cho tải lên/tải xuống tệp minh chứng và fallback HTTP).
- **Socket riêng cũ (9090, 9091):** còn **2 chỗ** (`DocumentClientMain.java` cổng 9090, `GradeClientMain.java` cổng 9091).
- Chưa có cửa sổ nào bị chuyển tự ý trong bước này.
