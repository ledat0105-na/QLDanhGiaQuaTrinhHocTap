# SECURITY AUDIT — QLDanhGiaQuaTrinhHocTap (Phase 9)

Ngày kiểm toán: 2026-12-05 (nhánh `hailn`)

---

## 1. Kiểm soát bảo mật đã xác minh

| Hạng mục | Cơ chế triển khai | Kết quả kiểm thử | File liên quan |
| --- | --- | --- | --- |
| **TLS 1.2 / 1.3 nghiêm ngặt** | `TlsContextFactory` bật `TLSv1.3`, `TLSv1.2`, `EndpointIdentificationAlgorithm = HTTPS`, không dùng trust-all | **PASS** — Valid TLS OK; plaintext TCP tới TLS server bị từ chối; cert hết hạn bị từ chối; cert sai hostname bị từ chối | `TlsContextFactory.java`, `Phase9HardeningSmoke.java` |
| **Lưu trữ mật khẩu** | `Passwords` dùng `BCrypt` (cost 12), kiểm tra độ dài 8–72 bytes, xóa mảng `char[]` sau khi dùng | **PASS** | `Passwords.java`, `InternshipController.java` |
| **Chống Brute-force** | `LoginRateLimiter` khóa tạm thời sau 5 lần sai trong cửa sổ thời gian | **PASS** — Lần thử thứ 6 bị chặn (`RATE_LIMITED`) | `LoginRateLimiter.java`, `ProductionReadinessSmoke.java` |
| **Phân quyền tại Server (RBAC)** | Mọi action qua `RequestDispatcher` đều kiểm tra `currentSession(token)` và vai trò/phạm vi Khoa | **PASS** — Sinh viên gọi `PLAN_ROUNDS` bị chặn (`FORBIDDEN`) | `RequestDispatcher.java`, `InternshipController.java` |
| **Token không hợp lệ / hết hạn** | Session TTL 2 giờ, token lạ trả `UNAUTHORIZED` và phát `SECURITY_EVENT` | **PASS** | `InternshipController.java`, `Phase9HardeningSmoke.java` |
| **Chống packet quá kích thước / sai định dạng** | `ProtocolEnvelope.readFrame` giới hạn 4 MB (`DEFAULT_MAX_FRAME_BYTES`), JSON parsing an toàn | **PASS** — Gói `500_000_000` bytes bị từ chối, server không crash | `ProtocolEnvelope.java`, `UnifiedSocketServer.java` |
| **Không rò rỉ dữ liệu nhạy cảm** | `MonitoringEvent.sanitize` mask `password`, `token`, `secret`, `authorization`, `cookie`; `DbMonitor` không log SQL parameter | **PASS** — Kiểm tra file `monitoring.log` không chứa mật khẩu plaintext | `MonitoringEvent.java`, `DbMonitor.java` |
| **Audit Secret trong Git** | Quét `deployment/` và `config/` bằng `Select-String` | **PASS** — Chỉ có placeholder `CHANGE_ME_*` | `deployment/linux/server.env.example`, `config/client.properties.example` |

---

## 2. Khuyến nghị bảo mật trước khi mở Internet

1. Không chạy `UnifiedServerMain` với `TLS_ENABLED=false` trên môi trường Internet (`PRODUCTION`). `ClientConfig` mặc định ép `tls.enabled=true` ở môi trường `PRODUCTION`.
2. Đảm bảo quyền file `/etc/thuctap/server.env` và `/etc/thuctap/keystore.p12` là `0600`, thuộc sở hữu user `thuctap` (không chạy bằng `root`).
3. Chỉ mở cổng `22/tcp` và `9443/tcp` trên UFW; giữ MySQL bind `127.0.0.1:3306`.
4. Nếu chưa chuyển 4 cửa sổ phụ (`AcademicCatalogWindow`, `CourseClassWindow`, `ClassRosterWindow`, `WorkflowWindow`) sang `UnifiedSocketClient`, không mở thẳng cổng HTTP `8080` ra Internet mà phải bọc qua Nginx TLS hoặc tắt khi không dùng.
