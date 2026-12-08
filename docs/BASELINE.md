# BASELINE — Giai đoạn 0 (chưa sửa code)

> **LƯU Ý QUAN TRỌNG:** `gradlew build` xanh **chưa chứng minh nghiệp vụ đúng**. Task `server:test` chạy **0 test**
> (`common:test` là NO-SOURCE; `client:test` cũng không có test JUnit). Toàn bộ 26 file trong `src/test` là chương trình
> `main()` ("smoke") chỉ chạy khi gọi đúng tên task. Vì vậy `build` thành công không có nghĩa là các smoke đã chạy.

- Thời điểm đo: 2026-12-07, nhánh `hailn`, commit nền `d3667ed`.
- Môi trường: Windows, OpenJDK 17.0.21.1, Gradle 8.8 (wrapper), Docker Desktop 29.8.1 (`docker info` OK, daemon sẵn sàng).
- Nguồn bằng chứng: log lưu cục bộ ở `build/baseline/` (thư mục `build/` bị `.gitignore`, không commit).
- **Số dòng trong tài liệu này không tính dòng trống** (đếm bằng `Measure-Object -Line`), nên thấp hơn các số
  bạn đã nêu (MysqlStore 1593, app.js 1333, MysqlTrackingDao 1290, DemoStore 975).

## 1. `gradlew clean build`

| Lệnh | Kết quả thật |
|---|---|
| `gradlew clean build --continue` | exit 0, `BUILD SUCCESSFUL in 40s`, 19 task đã chạy |
| `server:test` | chạy nhưng **0 test** |
| Cảnh báo | "Deprecated Gradle features ... incompatible with Gradle 9.0" |

## 2. Smoke theo từng task (mỗi task chạy riêng với `--rerun-tasks`)

PASS/FAIL được xác định từ log: `BUILD SUCCESSFUL`/`BUILD FAILED` cùng dòng `PASS`/`OK` mà chính smoke in ra.
Cột mã thoát của script đo bị lỗi (trống) nên **không** dùng làm bằng chứng.

| # | Task | Kết quả | Giây | Ghi chú |
|---|---|---|---|---|
| 1 | `server:rmiSmoke` | **FAILED** | 31.5 | Xem 3.1 |
| 2 | `server:apiSmoke` | OK | 37.6 | PASS REST login/session/RBAC, luồng duyệt, nộp hồ sơ |
| 3 | `server:trackingSmoke` | OK | 34.4 | PASS lịch biểu, nhật ký, chuyên cần, sự cố, phiếu điểm |
| 4 | `server:trackingPolicySmoke` | OK | 51.3 | "no inferred threshold; configured threshold validated" |
| 5 | `server:duyetCongBoSmoke` | OK | 38.0 | `DUYET_CONG_BO_API_SMOKE_OK` |
| 6 | `server:lopSmoke` | OK | 31.6 | PASS |
| 7 | `server:lopHocPhanSmoke` | OK | 29.9 | PASS |
| 8 | `server:lopSinhVienSmoke` | OK | 32.8 | PASS |
| 9 | `server:vanbanSmoke` | OK | 38.7 | PASS VB SOCKET |
| 10 | `server:nhapDiemSmoke` | OK | 34.6 | "HAI Socket smoke OK: 53 assertions" |
| 11 | `server:courseGradeSmoke` | OK | 44.7 | PASS |
| 12 | `server:academicManagementSmoke` | OK | 36.2 | PASS HV-01/02/03 |
| 13 | `server:workflowSlideSmoke` | **FAILED** (không có env) / OK (có env) | 56.4 / 41 | Xem 3.2 |
| 14 | `server:step1And11CreditSmoke` | OK | 41.8 | PASS |
| 15 | `server:phase9HardeningSmoke` | OK | 44.6 | `[OK] T12 ...` |
| 16 | `server:phase91AcceptanceSmoke` | OK | 28.9 | `[OK] Task 1: PRODUCTION TLS fail-closed verified` |
| 17 | `server:productionReadinessSmoke` | OK | 34.4 | PASS (20 case socket/TLS/DB monitor/brute-force) |
| 18 | `server:unifiedSocketSmoke` | OK | 24.7 | PASS |
| 19 | `server:academicSocketMigrationSmoke` | OK | 23.8 | PASS (13 action) |
| 20 | `server:workflowSocketMigrationSmoke` | OK | 27.2 | PASS (WF_* và TRACKING_*) |
| 21 | `client:workflowUiSmoke` | OK | 46.7 | 15 vai trò, 3 hàng đợi mỗi vai trò |
| 22 | `client:nhapDiemUiSmoke` | OK | 31.6 | 20 assertion |
| 23 | `client:academicWindowsUiSmoke` | OK | 34.9 | PASS |
| 24 | `client:roleUiRbacSmoke` | OK | 42.9 | PASS 15 vai trò |
| 25 | `client:workflowWindowSocketUiSmoke` | OK | 33.5 | PASS |

Tổng: 23 OK, 2 FAILED (đã tìm rõ nguyên nhân), 0 task bị TIMEOUT.

Tác vụ không phải smoke, không chạy trong đợt này: `server:unifiedServer`, `server:vanbanServer`, `server:nhapDiemServer`
(server chạy nền), `client:run`/`studentRun`/`vanbanRun`/`nhapDiemRun`/`demo15Accounts` (mở cửa sổ Swing, chạy tay),
`server:passwordTool` (công cụ), `server:installUnifiedServerDist`.

### 3.1 `server:rmiSmoke` — FAILED
- Lỗi: `AssertionError` tại `RmiSmoke.java:27`. Smoke kỳ vọng thông báo lỗi chứa chuỗi "chưa bàn giao",
  nhưng server trả "Chưa thể nộp hồ sơ: Nhà trường chưa hoàn tất xét sơ bộ và bàn giao sinh viên đủ điều kiện về Khoa."
- Nhận định: hành vi chặn nộp hồ sơ của sinh viên chưa được bàn giao **vẫn đúng**; assertion trong smoke đã cũ
  so với câu chữ hiện tại. Đây là lỗi của test, không phải hồi quy nghiệp vụ. **Chưa sửa** (đúng quy định Giai đoạn 0).
- Smoke này dùng `DemoStore`.

### 3.2 `server:workflowSlideSmoke` — phụ thuộc biến môi trường
- Không đặt `INTERNSHIP_PASS_THRESHOLD`: FAILED, HTTP 400
  "Chưa cấu hình ngưỡng đạt theo quy chế trường (INTERNSHIP_PASS_THRESHOLD)" tại `WorkflowSlideSmoke.java:93`.
- Đặt `INTERNSHIP_PASS_THRESHOLD=5.0` rồi chạy lại: `BUILD SUCCESSFUL in 41s`, in `PASS SLIDE demo ...`.
- Nhận định: server từ chối đúng theo thiết kế "ngưỡng không hard-code". Nhưng smoke **không tự đặt ngưỡng**
  và `server/build.gradle` cũng không truyền biến này, nên task phụ thuộc môi trường người chạy. Cần cố định trong Giai đoạn 1.

## 4. Số liệu cấu trúc (đo thật)

| Mục | Giá trị |
|---|---|
| Số file Java (client + server + common `src`) | 143 |
| File test trong `src/test` (server + client) | 26, tất cả là smoke `main()` |
| JUnit / AssertJ / JaCoCo / Testcontainers / Flyway / Actuator | **không có** trong các `build.gradle` |
| CI (`.github/workflows`) | **không có** |
| Script SQL rời trong `database/` | 8 file |
| Tài liệu trong `docs/` | 22 file |

File lớn nhất (không tính dòng trống):

| Dòng | File |
|---|---|
| 1513 | `server/.../model/MysqlStore.java` |
| 1262 | `server/src/main/resources/static/app.js` |
| 1210 | `server/.../theodoi/MysqlTrackingDao.java` |
| 910 | `server/.../model/DemoStore.java` |
| 782 | `client/.../StudentClientMain.java` |
| 767 | `server/.../theodoi/DemoTrackingDao.java` |
| 678 | `server/src/main/resources/static/theodoi/theodoi.js` |

## 5. MySQL — BLOCKED (chưa có kết quả MySQL thật)

- `DB_URL`, `DB_USER`, `DB_PASSWORD` **chưa được đặt**; `INTERNSHIP_MODE` chưa đặt (mặc định `demo`).
- Docker daemon đã sẵn sàng, nên Giai đoạn 1/2 có thể dùng Testcontainers MySQL 8.
- Trên máy có một MySQL đang mở cổng 3306. Theo chỉ đạo, **không dùng và không đăng nhập** vào đó.
- Toàn bộ kết quả ở mục 2 là chạy ở chế độ demo / bộ nhớ; riêng `rmiSmoke` đã xác nhận dùng `DemoStore`,
  các smoke còn lại **chưa được kiểm từng cái** về việc có chạm MySQL hay không. **Không có kết quả nào ở đây xác nhận `MysqlStore`.**

## 6. Rủi ro / việc cần làm tiếp (đề xuất, chưa thực hiện)

1. Không có test tự động thật: cần JUnit 5 + CI (Giai đoạn 1).
2. `rmiSmoke` có assertion lệch câu chữ; `workflowSlideSmoke` cần cố định `INTERNSHIP_PASS_THRESHOLD`.
3. Chưa có bất kỳ bằng chứng nào cho `MysqlStore`; hai kho `DemoStore`/`MysqlStore` có thể lệch hành vi.
4. Script đo có lỗi thu mã thoát; kết quả ở trên dựa vào log.
