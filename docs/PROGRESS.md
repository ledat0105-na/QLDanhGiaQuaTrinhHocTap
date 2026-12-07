# Tiến độ nâng cấp chuẩn sản phẩm — nhánh `upgrade/quality`

Tài liệu này ghi lại kết quả **thật** của từng giai đoạn (chỉ ghi PASS sau khi đã chạy lệnh, tách bạch kết quả DemoStore vs MySQL thật).

---

## Giai đoạn 0 — Baseline (không sửa code)
- **Commit:** `ba9721c` (`docs: add Phase 0 baseline report`)
- **Báo cáo chi tiết:** [BASELINE.md](BASELINE.md)
- **Kết quả chính:** `gradlew clean build` xanh nhưng `server:test` chạy **0 test**; 23/25 smoke OK, `rmiSmoke` FAILED (assertion lệch câu chữ), `workflowSlideSmoke` FAILED khi thiếu `INTERNSHIP_PASS_THRESHOLD`; MySQL BLOCKED.

---

## Giai đoạn 1 — Test và CI (Hoàn thành)
### Commits
- `28dd0b1` `test(rmi): align handoff error assertion in RmiSmoke`
- `a1b5a33` `build(test): set default INTERNSHIP_PASS_THRESHOLD=5.0 on workflowSlideSmoke task`
- `8f92722` `chore(scripts): add run-smokes.ps1 capturing real Gradle exit codes`
- `7b6346b` `test: add JUnit 5, AssertJ, JaCoCo and core unit/smoke tests`
- (commit hiện tại) `ci: add GitHub Actions workflow, OWASP dependency check, and G1 progress`

### Lệnh đã chạy & kết quả thật
| Lệnh | Exit | Kết quả thật |
|---|---|---|
| `.\gradlew.bat :server:rmiSmoke --console=plain --rerun-tasks` | 0 | PASS (41s) |
| `Remove-Item Env:INTERNSHIP_PASS_THRESHOLD; .\gradlew.bat :server:workflowSlideSmoke --console=plain --rerun-tasks` | 0 | PASS (49s, dùng env mặc định `5.0` của task Gradle) |
| `powershell -File scripts\run-smokes.ps1 -Tasks ':server:rmiSmoke'` | 0 | `Status=PASS, ExitCode=0, Seconds=34.7` (lấy mã thoát thật) |
| `.\gradlew.bat clean build --console=plain` | 0 | `BUILD SUCCESSFUL in 2m 39s`, **23/23 test JUnit 5 PASSED** (`:server:test`), `:server:jacocoTestReport` tạo báo cáo XML/HTML |

### Coverage JaCoCo thật (LINE coverage — `server/build/reports/jacoco/test/jacocoTestReport.xml`)
| Lớp nghiệp vụ lõi | Dòng phủ / Tổng | Tỷ lệ |
|---|---|---|
| `GradeService` | 103 / 103 | **100.0%** |
| `CourseGradeService` | 210 / 225 | **93.3%** |
| `GradeApprovalCalculations` | 65 / 71 | **91.5%** |
| `LoginRateLimiter` | 40 / 47 | **85.1%** |
| `InternshipController` | 131 / 155 | **84.5%** |
| `WorkflowFlow` | 84 / 106 | **79.2%** |
| `OtpPasswordResetService` | 78 / 112 | **69.6%** *(chưa phủ nhánh SMTP thật khi không cấu hình `SMTP_USER`)* |
| `WorkflowPipeline` | 24 / 40 | **60.0%** *(nhánh JDBC MySQL chưa chạy ở GĐ1)* |
| **Toàn bộ module `:server`** | **3209 / 8991** | **35.7%** |

### Rủi ro còn lại sau Giai đoạn 1
- Toàn bộ 23 test JUnit ở GĐ1 mới xác nhận trên `DemoStore` / bộ nhớ; **chưa có kết quả MySQL thật** (sẽ xử lý ở Giai đoạn 2 với Flyway + Testcontainers MySQL 8).
- `dependencyCheckAnalyze` đã cấu hình trong `build.gradle` và `.github/workflows/ci.yml` (cần `NVD_API_KEY` trên GitHub Secrets để tránh giới hạn tần suất NVD).

---

## Giai đoạn 2 — MySQL thật + Flyway + Testcontainers (Hoàn thành)
### Thay đổi chính
- **Flyway schema-only (`server/src/main/resources/db/migration/V1__core_schema.sql` .. `V8__tin_chi_so_bo_schema.sql`):** chuyển toàn bộ DDL từ 8 file SQL trong `database/` theo đúng thứ tự, bỏ `CREATE DATABASE`/`USE`, **không** chèn dữ liệu demo. Giữ nguyên 8 file gốc trong `database/` (không xóa).
- **Profile `demo` riêng (`server/src/main/resources/db/demo/V100__demo_seed.sql` + `application-demo.properties`):** dữ liệu mẫu (`Demo@12345`) chỉ chạy khi bật profile `demo`, tuyệt đối không chạy ở production.
- **Testcontainers MySQL 8.0.40 (`MysqlIntegrationTest` + `docker-java.properties` `api.version=1.44` cho Docker 29):** không đụng cổng 3306 trên máy host.
- **Lệch hành vi `DemoStore` vs `MysqlStore` đã phát hiện & sửa:**
  - *Phát hiện:* MySQL collation mặc định `utf8mb4_unicode_ci` không phân biệt hoa/thường nên `MysqlStore.byUsername("Demo01")` trả về tài khoản `demo01`, lệch với `DemoStore.byUsername("Demo01")` (trả `null`).
  - *Sửa:* Kiểm tra khớp chính xác `ten_dang_nhap` ở Java sau khi tra cứu theo `UNIQUE KEY` trong `MysqlStore.account(...)`, kèm test đối chiếu trong `MysqlIntegrationTest`.

### Lệnh đã chạy & kết quả thật
| Lệnh | Exit | Kết quả thật |
|---|---|---|
| `.\gradlew.bat :server:test --tests "*MysqlIntegrationTest*" --rerun-tasks --console=plain` | 0 | **2/2 PASSED** trên MySQL 8.0.40 thật (`productionFlywayMigrationsRunCleanlyWithZeroDemoAccounts` xác nhận 8 migration và 0 dòng `tai_khoan`; `demoFlywaySeedAndMysqlStoresWorkEndToEndOnRealMysql8` xác nhận login, tạo tài khoản, OTP reset mật khẩu, danh mục, lớp học phần, sĩ số lớp) |
| `.\gradlew.bat clean build --console=plain` | 0 | `BUILD SUCCESSFUL in 3m 41s`, **25/25 test JUnit 5 PASSED** (23 unit/demo-smoke + 2 MySQL 8 thật), JaCoCo báo cáo thành công |

### Rủi ro còn lại sau Giai đoạn 2
- `MysqlTrackingDao` và `MysqlGradeApprovalStore` sẽ được đưa vào bộ **contract test** chung ở Giai đoạn 4 để kiểm tra toàn diện mọi method giữa `Demo` và `MySQL`.
- Các mục bảo mật (rate limit REST/RMI, email hard-code `lenguyenhai43@gmail.com`, session store bền, XSS `innerHTML`, fail-closed production) sẽ xử lý ở Giai đoạn 3.

