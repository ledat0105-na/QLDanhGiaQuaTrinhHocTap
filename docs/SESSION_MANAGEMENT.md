# Quản lý phiên đăng nhập (Swing + Unified Socket)

## Mục tiêu
Cho phép người dùng xem các phiên đăng nhập đang hoạt động của chính mình và thu hồi phiên lẻ hoặc tất cả phiên (ví dụ khi quên đăng xuất trên máy khác). Quản trị viên (`QUAN_TRI`) có thể xem và thu hồi phiên của tài khoản khác theo `accountId`.

## Bảo mật
- Server **KHÔNG BAO GIỜ** trả về token thô hoặc toàn bộ SHA-256 hash 64 ký tự.
- Mỗi phiên chỉ hiển thị `sessionId` rút gọn 12 ký tự hex đầu của `token_hash` cùng thời điểm tạo (`createdAt`), thời điểm hết hạn (`expiresAt`), và cờ `current` (có phải phiên hiện tại hay không).
- Tài khoản không phải `QUAN_TRI` truy cập `accountId` khác sẽ bị từ chối với mã lỗi `FORBIDDEN`.

## Action trên Unified Socket (9443)
| Action | Payload | Quyền | Kết quả |
|---|---|---|---|
| `SESSIONS_LIST` | `{"accountId": <tùy chọn>}` | Chính chủ hoặc `QUAN_TRI` | `{accountId, count, items: [{sessionId, accountId, createdAt, expiresAt, current}]}` |
| `SESSION_REVOKE` | `{"sessionId": "<8-16 hex>", "accountId": <tùy chọn>}` | Chính chủ hoặc `QUAN_TRI` | `{accountId, sessionId, revoked}` |
| `SESSION_REVOKE_ALL` | `{"accountId": <tùy chọn>}` | Chính chủ hoặc `QUAN_TRI` | `{accountId, revokedAll: true}` |

## Cửa sổ Swing
- Lớp: `vn.quanlythuctap.client.SessionManagementWindow`
- Hiển thị bảng phiên đang hoạt động, nút **Làm mới**, **Thu hồi phiên đã chọn**, **Thu hồi tất cả phiên** (có hộp thoại xác nhận). Với `QUAN_TRI`, có thêm ô nhập `ID tài khoản`.
