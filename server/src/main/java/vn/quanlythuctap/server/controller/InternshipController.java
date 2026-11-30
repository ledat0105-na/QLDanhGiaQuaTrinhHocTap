package vn.quanlythuctap.server.controller;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote;
import vn.quanlythuctap.server.model.InternshipStore;
import vn.quanlythuctap.server.model.InternshipStore.Account;
import vn.quanlythuctap.server.model.Passwords;

public final class InternshipController implements InternshipRemote {
    private record Login(long accountId, Instant expiresAt) {}
    @FunctionalInterface private interface Action<T> { T run() throws SQLException, BusinessException; }

    private static final System.Logger LOGGER = System.getLogger(InternshipController.class.getName());
    private final InternshipStore store;
    private final ConcurrentHashMap<String, Login> sessions = new ConcurrentHashMap<>();
    private final String absentAccountHash = Passwords.encode(UUID.randomUUID().toString().toCharArray());

    public InternshipController(InternshipStore store) { this.store = store; }

    @Override public Session login(String username, char[] password) throws RemoteException, BusinessException {
        try {
            return run(() -> {
                String user = field(username, "Tên đăng nhập", 100, true);
                if (password == null || password.length == 0)
                    throw new BusinessException("Thông tin đăng nhập không hợp lệ.");
                Account account = store.byUsername(user);
                boolean match = Passwords.matches(password, account == null ? absentAccountHash : account.hash());
                if (account == null || account.role().isBlank() || !match)
                    throw new BusinessException("Thông tin đăng nhập không hợp lệ.");
                Instant now = Instant.now();
                sessions.entrySet().removeIf(e -> !e.getValue().expiresAt.isAfter(now));
                String token = UUID.randomUUID().toString();
                sessions.put(token, new Login(account.id(), now.plus(Duration.ofHours(2))));
                return new Session(token, account.id(), account.name(), account.role(), account.student(), account.facultyHead());
            });
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    @Override public void logout(String token) {
        if (token != null) sessions.remove(token);
    }

    public Session currentSession(String token) throws RemoteException, BusinessException {
        try {
            Account account = account(token);
            return new Session(token, account.id(), account.name(), account.role(), account.student(), account.facultyHead());
        } catch (SQLException e) {
            LOGGER.log(System.Logger.Level.ERROR, "Không đọc được phiên đăng nhập", e);
            throw new RemoteException("Không thể kiểm tra phiên đăng nhập.");
        }
    }

    @Override public Round[] rounds(String token) throws RemoteException, BusinessException {
        return run(() -> store.rounds(account(token).id()));
    }

    @Override public Organisation[] organisations(String token) throws RemoteException, BusinessException {
        return run(() -> { account(token); return store.organisations(); });
    }

    @Override public Dossier[] dossiers(String token) throws RemoteException, BusinessException {
        return run(() -> store.dossiers(account(token).id()));
    }

    @Override public void submit(String token, long roundId, long organisationId, String position, String description)
            throws RemoteException, BusinessException {
        run(() -> {
            Account a = account(token);
            if (!a.student()) throw new BusinessException("Thao tác chỉ dành cho sinh viên.");
            if (roundId <= 0 || organisationId < 0) throw new BusinessException("Đợt hoặc đơn vị không hợp lệ.");
            store.submit(a.id(), roundId, organisationId, field(position, "Vị trí", 200, true),
                    field(description, "Mô tả", 4000, false));
            return null;
        });
    }

    @Override public void decide(String token, long dossierId, boolean approve, String reason)
            throws RemoteException, BusinessException {
        run(() -> {
            Account a = account(token);
            if (!a.facultyHead()) throw new BusinessException("Thao tác chỉ dành cho Trưởng khoa.");
            store.decide(a.id(), dossierId, approve, field(reason, "Lý do", 1000, !approve));
            return null;
        });
    }

    private Account account(String token) throws BusinessException, SQLException {
        Login session = token == null ? null : sessions.get(token);
        if (session == null || !session.expiresAt.isAfter(Instant.now())) {
            logout(token);
            throw new BusinessException("Phiên đã hết hạn. Hãy đăng nhập lại.");
        }
        Account account = store.byId(session.accountId);
        if (account == null || account.role().isBlank()) {
            logout(token);
            throw new BusinessException("Tài khoản không còn quyền truy cập.");
        }
        return account;
    }

    private static String field(String raw, String label, int limit, boolean required) throws BusinessException {
        String value = raw == null ? "" : raw.strip();
        if ((required && value.isEmpty()) || value.length() > limit)
            throw new BusinessException(label + " không hợp lệ (tối đa " + limit + " ký tự).");
        return value;
    }

    private static <T> T run(Action<T> action) throws RemoteException, BusinessException {
        try {
            return action.run();
        } catch (SQLException e) {
            LOGGER.log(System.Logger.Level.ERROR, "Lỗi thao tác MySQL", e);
            throw new RemoteException("Không thể xử lý dữ liệu. Xem nhật ký máy chủ.");
        }
    }
}
