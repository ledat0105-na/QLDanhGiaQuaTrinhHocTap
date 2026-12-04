package vn.quanlythuctap.server.controller;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipTypes.*;
import vn.quanlythuctap.server.model.InternshipStore.Account;
import vn.quanlythuctap.server.model.Passwords;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.*;

public final class InternshipController {
    private record Login(long accountId, Instant expiresAt) {}
    @FunctionalInterface private interface Action<T> { T run() throws SQLException, BusinessException; }

    private static final System.Logger LOGGER = System.getLogger(InternshipController.class.getName());
    private final WorkflowStore store;
    private final ConcurrentHashMap<String, Login> sessions = new ConcurrentHashMap<>();
    private final String absentAccountHash = Passwords.encode(UUID.randomUUID().toString().toCharArray());

    public InternshipController(WorkflowStore store) { this.store = store; }

    public Session login(String username, char[] password) throws SQLException, BusinessException {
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

    public void logout(String token) {
        if (token != null) sessions.remove(token);
    }

    public Session currentSession(String token) throws SQLException, BusinessException {
        Account account = account(token);
        return new Session(token, account.id(), account.name(), account.role(), account.student(), account.facultyHead());
    }

    public Round[] rounds(String token) throws SQLException, BusinessException {
        return run(() -> store.rounds(account(token).id()));
    }

    public Organisation[] organisations(String token) throws SQLException, BusinessException {
        return run(() -> { account(token); return store.organisations(); });
    }

    public Dossier[] dossiers(String token) throws SQLException, BusinessException {
        return run(() -> store.dossiers(account(token).id()));
    }

    public void submit(String token, long roundId, long organisationId, String position, String description)
            throws SQLException, BusinessException {
        run(() -> {
            Account a = account(token);
            if (!a.student()) throw new BusinessException("Thao tác chỉ dành cho sinh viên.");
            if (roundId <= 0 || organisationId < 0) throw new BusinessException("Đợt hoặc đơn vị không hợp lệ.");
            store.submit(a.id(), roundId, organisationId, field(position, "Vị trí", 200, true),
                    field(description, "Mô tả", 4000, false));
            return null;
        });
    }

    public void decide(String token, long dossierId, boolean approve, String reason)
            throws SQLException, BusinessException {
        run(() -> {
            Account a = account(token);
            if (!a.facultyHead()) throw new BusinessException("Thao tác chỉ dành cho Trưởng khoa.");
            store.decide(a.id(), dossierId, approve, field(reason, "Lý do", 1000, !approve));
            return null;
        });
    }

    public vn.quanlythuctap.api.InternshipTypes.PlanRound[] planRounds(String token) throws SQLException, BusinessException {
        return run(() -> {
            Account actor = account(token);
            requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
            return store.listPlanRounds(actor.id()).stream().map(InternshipController::toDto)
                    .toArray(vn.quanlythuctap.api.InternshipTypes.PlanRound[]::new);
        });
    }

    public vn.quanlythuctap.api.InternshipTypes.DepartmentSummary[] departments(String token) throws SQLException, BusinessException {
        return run(() -> {
            requireRole(account(token), "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
            return store.listDepartments().stream()
                    .map(item -> new vn.quanlythuctap.api.InternshipTypes.DepartmentSummary(item.id(), item.name()))
                    .toArray(vn.quanlythuctap.api.InternshipTypes.DepartmentSummary[]::new);
        });
    }

    public vn.quanlythuctap.api.InternshipTypes.StudentSummary[] students(String token, long departmentId)
            throws SQLException, BusinessException {
        return run(() -> {
            requireRole(account(token), "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
            if (departmentId < 0) throw new BusinessException("Khoa không hợp lệ.");
            return store.listStudents(store.scopedFaculty(account(token).id(),departmentId)).stream()
                    .map(item -> new vn.quanlythuctap.api.InternshipTypes.StudentSummary(item.studentId(), item.accountId(), item.departmentId(),
                            item.username(), item.fullName(), item.studentCode(), item.studyStatus()))
                    .toArray(vn.quanlythuctap.api.InternshipTypes.StudentSummary[]::new);
        });
    }

    public vn.quanlythuctap.api.InternshipTypes.EligibilityResult[] eligibility(String token, long roundId)
            throws SQLException, BusinessException {
        return run(() -> {
            requireRole(account(token), "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
            if (roundId <= 0) throw new BusinessException("Đợt thực tập không hợp lệ.");
            if(store.listPlanRounds(account(token).id()).stream().noneMatch(r->r.id()==roundId))throw new BusinessException("Đợt ngoài phạm vi Khoa.");
            return store.listEligibility(roundId).stream().map(InternshipController::toDto)
                    .toArray(vn.quanlythuctap.api.InternshipTypes.EligibilityResult[]::new);
        });
    }

    public vn.quanlythuctap.api.InternshipTypes.PlanRound createPlanRound(String token, vn.quanlythuctap.api.InternshipTypes.RoundDraft draft)
            throws SQLException, BusinessException {
        return run(() -> {
            Account actor = account(token);
            requireRole(actor, "GIAO_VU", "QUAN_TRI");
            if (draft == null || draft.departmentId() <= 0 || blank(draft.name()) || blank(draft.semester())
                    || blank(draft.schoolYear()) || blank(draft.startDate()) || blank(draft.endDate())
                    || blank(draft.opensAt()) || blank(draft.closesAt()) || blank(draft.reportAt()))
                throw new BusinessException("Vui lòng nhập đầy đủ thông tin kế hoạch và đợt.");
            if (draft.name().length() > 200 || draft.semester().length() > 30 || draft.schoolYear().length() > 20)
                throw new BusinessException("Tên đợt, học kỳ hoặc năm học vượt quá độ dài cho phép.");
            if (draft.proposal() != null && draft.proposal().length() > 10000)
                throw new BusinessException("Nội dung đề xuất tối đa 10.000 ký tự.");
            LocalDate start = parseDate(draft.startDate(), "Ngày bắt đầu");
            LocalDate end = parseDate(draft.endDate(), "Ngày kết thúc");
            LocalDateTime opens = parseDateTime(draft.opensAt(), "Thời điểm mở đăng ký");
            LocalDateTime closes = parseDateTime(draft.closesAt(), "Thời điểm đóng đăng ký");
            LocalDateTime report = parseDateTime(draft.reportAt(), "Lịch báo cáo");
            if (end.isBefore(start) || closes.isBefore(opens))
                throw new BusinessException("Ngày kết thúc phải sau ngày bắt đầu và giờ đóng phải sau giờ mở.");
            if (report.toLocalDate().isBefore(start))
                throw new BusinessException("Lịch báo cáo không được trước ngày bắt đầu thực tập.");
            boolean departmentExists = store.listDepartments().stream().anyMatch(d -> d.id() == draft.departmentId());
            if (!departmentExists) throw new BusinessException("Không tìm thấy Khoa đã chọn.");
            var clean = new WorkflowStore.RoundDraft(draft.departmentId(), draft.name().strip(),
                    draft.semester().strip(), draft.schoolYear().strip(), start, end, opens, closes, report,
                    draft.proposal() == null ? "" : draft.proposal().strip());
            return toDto(store.createPlanRound(actor.id(), clean));
        });
    }

    public vn.quanlythuctap.api.InternshipTypes.PlanRound changePlanRoundStatus(String token, long roundId, String status)
            throws SQLException, BusinessException {
        return run(() -> {
            Account actor = account(token);
            if ("DA_PHE_DUYET".equals(status) || "TU_CHOI".equals(status))
                requireRole(actor, "TRUONG_KHOA", "QUAN_TRI");
            else requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
            if (roundId <= 0 || blank(status)) throw new BusinessException("Đợt hoặc trạng thái không hợp lệ.");
            return toDto(store.changePlanRoundStatus(actor.id(), roundId, status));
        });
    }

    public vn.quanlythuctap.api.InternshipTypes.EligibilityResult saveEligibility(
            String token, long roundId, vn.quanlythuctap.api.InternshipTypes.EligibilityDraft draft)
            throws SQLException, BusinessException {
        return run(() -> {
            Account actor = account(token);
            requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
            if (roundId <= 0 || draft == null || draft.studentId() <= 0)
                throw new BusinessException("Chọn đợt và sinh viên cần xét.");
            if (blank(draft.reason()) || draft.reason().length() > 10000)
                throw new BusinessException("Nhập lý do kết luận (tối đa 10.000 ký tự).");
            vn.quanlythuctap.api.InternshipTypes.CriterionDraft[] submitted = draft.criteria();
            if (submitted.length == 0 || submitted.length > 25)
                throw new BusinessException("Cần nhập từ 1 đến 25 tiêu chí kèm minh chứng.");
            var criteria = new java.util.ArrayList<WorkflowStore.CriterionDraft>();
            for (vn.quanlythuctap.api.InternshipTypes.CriterionDraft item : submitted) {
                if (item == null || blank(item.name()) || blank(item.threshold()) || blank(item.comparedValue())
                        || blank(item.evidence()))
                    throw new BusinessException("Mỗi tiêu chí cần tên, ngưỡng, kết quả đối chiếu và minh chứng.");
                if (item.name().length() > 200 || item.threshold().length() > 150
                        || item.comparedValue().length() > 150 || item.evidence().length() > 20000)
                    throw new BusinessException("Tên tiêu chí tối đa 200, ngưỡng/kết quả 150 và minh chứng 20.000 ký tự.");
                criteria.add(new WorkflowStore.CriterionDraft(item.name().strip(), item.threshold().strip(),
                        item.comparedValue().strip(), item.evidence().strip(), item.passed()));
            }
            boolean allPassed = criteria.stream().allMatch(WorkflowStore.CriterionDraft::passed);
            if (draft.eligible() != allPassed)
                throw new BusinessException("Kết luận phải khớp với kết quả các tiêu chí.");
            return toDto(store.saveEligibility(actor.id(), roundId,
                    new WorkflowStore.EligibilityDraft(draft.studentId(), draft.eligible(), draft.reason().strip(), criteria)));
        });
    }

    private static vn.quanlythuctap.api.InternshipTypes.PlanRound toDto(WorkflowStore.PlanRound item) {
        return new vn.quanlythuctap.api.InternshipTypes.PlanRound(item.id(), item.departmentId(), item.name(), item.semester(), item.schoolYear(),
                item.startDate().toString(), item.endDate().toString(), item.opensAt().toString(),
                item.closesAt().toString(), item.reportAt().toString(), item.proposal(), item.status());
    }

    private static vn.quanlythuctap.api.InternshipTypes.EligibilityResult toDto(WorkflowStore.EligibilityResult item) {
        vn.quanlythuctap.api.InternshipTypes.Criterion[] criteria = item.criteria().stream()
                .map(c -> new vn.quanlythuctap.api.InternshipTypes.Criterion(c.id(), c.name(), c.threshold(),
                        c.comparedValue(), c.evidence(), c.passed(), c.checkedAt().toString()))
                .toArray(vn.quanlythuctap.api.InternshipTypes.Criterion[]::new);
        return new vn.quanlythuctap.api.InternshipTypes.EligibilityResult(item.id(), item.roundId(), item.studentId(), item.studentCode(), item.fullName(),
                item.conclusion(), item.reason(), item.checkedAt().toString(), criteria);
    }

    private static LocalDate parseDate(String value, String label) throws BusinessException {
        try { return LocalDate.parse(value.strip()); }
        catch (DateTimeParseException e) { throw new BusinessException(label + " phải theo định dạng yyyy-MM-dd."); }
    }

    private static LocalDateTime parseDateTime(String value, String label) throws BusinessException {
        try { return LocalDateTime.parse(value.strip()); }
        catch (DateTimeParseException e) {
            throw new BusinessException(label + " phải theo định dạng yyyy-MM-dd'T'HH:mm:ss.");
        }
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    private static void requireRole(Account account, String... allowed) throws BusinessException {
        if (account == null) throw new BusinessException("Phiên đã hết hạn. Hãy đăng nhập lại.");
        for (String role : allowed) if (role.equals(account.role())) return;
        throw new BusinessException("Vai trò hiện tại không được phép thực hiện thao tác này.");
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

    private static <T> T run(Action<T> action) throws SQLException, BusinessException {
        try {
            return action.run();
        } catch (SQLException e) {
            LOGGER.log(System.Logger.Level.ERROR, "Lỗi thao tác MySQL", e);
            throw e;
        }
    }
}
