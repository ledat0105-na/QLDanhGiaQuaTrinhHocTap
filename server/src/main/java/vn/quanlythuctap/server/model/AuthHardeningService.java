package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.AuthHardeningStore.AccountSecurityState;
import vn.quanlythuctap.server.model.AuthHardeningStore.LoginInfoSnapshot;
import vn.quanlythuctap.server.model.InternshipStore.Account;
import vn.quanlythuctap.server.model.WorkflowStore.ManagedAccount;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Dịch vụ dùng chung xử lý các nghiệp vụ tăng cường xác thực qua socket:
 * ép đổi mật khẩu lần đầu / hết hạn mật khẩu, đổi mật khẩu an toàn có lịch sử 5 mật khẩu
 * và thu hồi các phiên khác, quản trị đặt lại mật khẩu tạm ngẫu nhiên (hiển thị một lần),
 * và ghi nhận thông tin lần đăng nhập gần nhất.
 */
public final class AuthHardeningService {
    public record AdminResetResult(
            long accountId,
            String username,
            String temporaryPassword,
            boolean mustChangePassword
    ) {}

    private final WorkflowStore workflowStore;
    private final AuthHardeningStore authStore;
    private final SessionStore sessionStore;
    private final AuthHardeningConfig config;
    private final Clock clock;

    public AuthHardeningService(
            WorkflowStore workflowStore,
            AuthHardeningStore authStore,
            SessionStore sessionStore,
            AuthHardeningConfig config
    ) {
        this(workflowStore, authStore, sessionStore, config, Clock.systemUTC());
    }

    public AuthHardeningService(
            WorkflowStore workflowStore,
            AuthHardeningStore authStore,
            SessionStore sessionStore,
            AuthHardeningConfig config,
            Clock clock
    ) {
        this.workflowStore = workflowStore;
        this.authStore = authStore == null ? new DemoAuthHardeningStore() : authStore;
        this.sessionStore = sessionStore;
        this.config = config == null ? AuthHardeningConfig.demoDefaults() : config;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public AuthHardeningConfig config() {
        return config;
    }

    public AuthHardeningStore store() {
        return authStore;
    }

    /** Đánh dấu tài khoản mới do quản trị tạo cần đổi mật khẩu lần đầu (khi cờ cấu hình được bật). */
    public void onAdminCreatedAccount(long accountId) throws SQLException {
        if (config.forcePasswordChangeEnabled() && accountId > 0) {
            authStore.setMustChangePassword(accountId, true);
        }
    }

    /** Kiểm tra xem tài khoản vừa đăng nhập có phải vào phiên HẠN CHẾ (ép đổi mật khẩu) hay không. */
    public boolean requiresPasswordChange(long accountId) throws SQLException {
        AccountSecurityState state = authStore.getState(accountId);
        if (state.mustChangePassword()) {
            return true;
        }
        if (!config.forcePasswordChangeEnabled()) {
            return false;
        }
        if (config.production() && workflowStore != null) {
            Account acc = workflowStore.byId(accountId);
            if (acc != null && acc.hash() != null
                    && Passwords.matches(PasswordPolicy.DEMO_DEFAULT_PASSWORD.toCharArray(), acc.hash())) {
                return true;
            }
        }
        if (config.passwordMaxAgeDays() > 0 && state.passwordChangedAt() != null) {
            Instant expiry = state.passwordChangedAt().plus(Duration.ofDays(config.passwordMaxAgeDays()));
            if (clock.instant().isAfter(expiry)) {
                return true;
            }
        }
        return false;
    }

    /** Ghi nhận đăng nhập thành công và trả về thông tin lần đăng nhập thành công trước đó. */
    public LoginInfoSnapshot onLoginSuccess(long accountId, String remoteIp) throws SQLException {
        return authStore.recordLoginSuccess(accountId, remoteIp, clock.instant());
    }

    /** Ghi nhận đăng nhập thất bại nếu tài khoản tồn tại (không tiết lộ cho client). */
    public void onLoginFailure(String username) {
        if (workflowStore == null || username == null || username.isBlank()) return;
        try {
            Account acc = workflowStore.byUsername(username.trim());
            if (acc != null) {
                authStore.recordLoginFailure(acc.id());
            }
        } catch (Exception ignored) {
            // Tuyệt đối không làm lộ lỗi nội bộ trong đường thất bại đăng nhập
        }
    }

    /**
     * Đổi mật khẩu an toàn cho tài khoản đang đăng nhập:
     * kiểm tra mật khẩu hiện tại (constant-time BCrypt), kiểm tra {@link PasswordPolicy} cùng lịch sử 5 mật khẩu gần nhất,
     * lưu lịch sử, tắt cờ ép đổi mật khẩu, và thu hồi mọi phiên đăng nhập khác (giữ nguyên phiên hiện tại).
     */
    public void changeOwnPassword(
            Session actor,
            char[] currentPassword,
            char[] newPassword,
            String currentToken
    ) throws SQLException, BusinessException {
        try {
            if (actor == null || workflowStore == null) {
                throw new BusinessException("Phiên đăng nhập không hợp lệ.");
            }
            if (currentPassword == null || currentPassword.length == 0) {
                throw new IllegalArgumentException("Vui lòng nhập mật khẩu hiện tại.");
            }
            Account account = workflowStore.byId(actor.accountId());
            if (account == null) {
                throw new BusinessException("Tài khoản không còn hoạt động.");
            }
            if (!Passwords.matches(currentPassword, account.hash())) {
                throw new BusinessException("Mật khẩu hiện tại không chính xác.");
            }
            ManagedAccount managed = findManagedById(actor.accountId());
            List<String> recentHashes = authStore.recentPasswordHashes(
                    actor.accountId(), config.passwordHistorySize());
            PasswordPolicy.validate(newPassword, PasswordPolicy.Context.forChange(
                    managed == null ? null : managed.username(),
                    managed == null ? account.name() : managed.fullName(),
                    managed == null ? null : managed.email(),
                    account.hash(),
                    recentHashes
            ));
            String newHash = Passwords.encode(newPassword);
            workflowStore.resetPassword(actor.accountId(), newHash);
            authStore.recordPasswordChange(
                    actor.accountId(),
                    account.hash(),
                    newHash,
                    false,
                    clock.instant(),
                    config.passwordHistorySize()
            );
            if (sessionStore != null) {
                sessionStore.revokeOtherSessions(actor.accountId(), currentToken);
            }
        } finally {
            if (currentPassword != null) Arrays.fill(currentPassword, '\0');
            if (newPassword != null) Arrays.fill(newPassword, '\0');
        }
    }

    /**
     * Quản trị viên ({@code QUAN_TRI}) đặt lại mật khẩu cho tài khoản khác:
     * sinh mật khẩu tạm ngẫu nhiên bằng {@link java.security.SecureRandom}, bật cờ ép đổi mật khẩu lần đầu,
     * thu hồi toàn bộ phiên đang hoạt động của tài khoản bị đặt lại, và trả về mật khẩu tạm MỘT LẦN.
     */
    public AdminResetResult adminResetPassword(Session adminActor, long targetAccountId)
            throws SQLException, BusinessException {
        if (adminActor == null || !"QUAN_TRI".equals(adminActor.role())) {
            throw new BusinessException("Chỉ Quản trị viên mới có quyền đặt lại mật khẩu tài khoản khác.");
        }
        if (targetAccountId <= 0) {
            throw new IllegalArgumentException("Mã tài khoản không hợp lệ.");
        }
        if (targetAccountId == adminActor.accountId()) {
            throw new BusinessException("Không thể tự đặt lại mật khẩu tạm cho chính mình; hãy dùng chức năng Đổi mật khẩu.");
        }
        if (workflowStore == null) {
            throw new BusinessException("Dịch vụ tài khoản chưa được kích hoạt.");
        }
        Account target = workflowStore.byId(targetAccountId);
        ManagedAccount managed = findManagedById(targetAccountId);
        if (target == null || managed == null || !"HOAT_DONG".equals(managed.status())) {
            throw new BusinessException("Không tìm thấy tài khoản đang hoạt động.");
        }
        List<String> recentHashes = authStore.recentPasswordHashes(
                targetAccountId, config.passwordHistorySize());
        char[] tempPassword = PasswordPolicy.generateTemporaryPassword(PasswordPolicy.Context.forChange(
                managed.username(),
                managed.fullName(),
                managed.email(),
                target.hash(),
                recentHashes
        ));
        try {
            String newHash = Passwords.encode(tempPassword);
            workflowStore.resetPassword(targetAccountId, newHash);
            authStore.recordPasswordChange(
                    targetAccountId,
                    target.hash(),
                    newHash,
                    true,
                    clock.instant(),
                    config.passwordHistorySize()
            );
            if (sessionStore != null) {
                sessionStore.revokeAllForAccount(targetAccountId);
            }
            return new AdminResetResult(targetAccountId, managed.username(), new String(tempPassword), true);
        } finally {
            Arrays.fill(tempPassword, '\0');
        }
    }

    private ManagedAccount findManagedById(long accountId) throws SQLException {
        return workflowStore.listManagedAccounts().stream()
                .filter(a -> a.id() == accountId)
                .findFirst()
                .orElse(null);
    }
}
