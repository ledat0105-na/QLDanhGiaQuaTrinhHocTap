package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Dossier;
import vn.quanlythuctap.api.InternshipRemote.Organisation;
import vn.quanlythuctap.api.InternshipRemote.Round;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class DemoStore implements WorkflowStore {
    public record ClassRosterStudent(long studentId, String code, String fullName, String studentClass,
                                     String major, String studyStatus, boolean accountActive) {}

    private record Entry(long owner, Dossier dossier) {
    }

    private final Map<String, Account> accounts;
    private final ArrayList<Entry> records = new ArrayList<>();
    private final ArrayList<PlanRound> planRounds = new ArrayList<>();
    private final Map<String, EligibilityResult> eligibility = new HashMap<>();
    private final Map<Long, Long> advisorByDossier = new HashMap<>();
    private final Map<Long, Long> organisationByDossier = new HashMap<>();
    private long nextId = 1;
    private long nextRoundId = 2;

    public DemoStore() {
        String hash = Passwords.encode("Demo@12345".toCharArray());
        var sampleAccounts = new java.util.HashMap<String, Account>();
        for (int number = 1; number <= 10; number++) {
            String username = "demo" + String.format("%02d", number);
            sampleAccounts.put(username, new Account(number, "Sinh viên mẫu " + number,
                    hash, "SINH_VIEN", true, false));
        }
        sampleAccounts.put("demo_gv", new Account(11, "Giảng viên mẫu", hash,
                "GIANG_VIEN_HUONG_DAN", false, false));
        sampleAccounts.put("demo_gv2", new Account(16, "Giảng viên mẫu 2", hash,
                "GIANG_VIEN_HUONG_DAN", false, false));
        sampleAccounts.put("demo_pdt", new Account(12, "Nhân viên phòng đào tạo", hash,
                "NHAN_VIEN_DAO_TAO", false, false));
        sampleAccounts.put("demo_ctsv", new Account(13, "Nhân viên công tác sinh viên", hash,
                "NHAN_VIEN_CTSV", false, false));
        sampleAccounts.put("demo_truongkhoa", new Account(14, "Trưởng khoa mẫu", hash,
                "TRUONG_KHOA", false, true));
        sampleAccounts.put("demo_admin", new Account(15, "Quản trị viên mẫu", hash,
                "QUAN_TRI", false, false));
        sampleAccounts.put("demo_baoluu", new Account(17, "Sinh viên bảo lưu mẫu", hash,
                "SINH_VIEN", true, false));
        sampleAccounts.put("sv01", sampleAccounts.get("demo01"));
        sampleAccounts.put("sv02", sampleAccounts.get("demo02"));
        sampleAccounts.put("truongkhoa", sampleAccounts.get("demo_truongkhoa"));
        accounts = Map.copyOf(sampleAccounts);
        LocalDate now = LocalDate.now();
        planRounds.add(new PlanRound(1, 1, "Đợt thực tập minh họa", "Học kỳ 1", "2026-2027",
                now, now.plusMonths(4), now.atStartOfDay(), now.plusDays(30).atTime(23, 59),
                now.plusMonths(4).atTime(8, 0), "Đợt mẫu cho chế độ demo", "MO_DANG_KY"));
    }

    @Override
    public Account byUsername(String username) {
        return accounts.get(username);
    }

    @Override
    public Account byId(long id) {
        return accounts.values().stream().filter(a -> a.id() == id).findFirst().orElse(null);
    }

    @Override
    public Round[] rounds(long accountId) {
        Account account = byId(accountId);
        var active = planRounds.stream().filter(round -> round.status().equals("MO_DANG_KY")
                        && !LocalDateTime.now().isBefore(round.opensAt()) && !LocalDateTime.now().isAfter(round.closesAt()))
                .findFirst().orElse(null);
        if (active == null || account == null || !account.student()) return new Round[0];
        var checked = eligibility.get(active.id() + ":" + accountId);
        String result = checked == null ? (accountId == 2 ? "KHONG_DAT" : "DAT") : checked.conclusion();
        return new Round[]{new Round(active.id(), active.name(), result)};
    }

    @Override
    public Organisation[] organisations() {
        return new Organisation[]{new Organisation(1, "Đơn vị thực tập minh họa")};
    }

    @Override
    public synchronized Dossier[] dossiers(long accountId) {
        Account account = byId(accountId);
        boolean canViewAll = account.facultyHead() || account.role().equals("NHAN_VIEN_DAO_TAO")
                || account.role().equals("PHO_PHONG_DAO_TAO") || account.role().equals("GIAO_VU")
                || account.role().equals("QUAN_TRI") || account.role().equals("GIANG_VIEN_HUONG_DAN")
                || account.role().equals("NHAN_VIEN_CTSV") || account.role().equals("PHO_PHONG_CTSV");
        return records.stream().filter(e -> e.owner == accountId || canViewAll)
                .map(Entry::dossier).toArray(Dossier[]::new);
    }

    @Override
    public synchronized void submit(long accountId, long roundId, long organisationId,
                                    String position, String description) throws BusinessException {
        Account account = byId(accountId);
        PlanRound active = planRounds.stream().filter(round -> round.id() == roundId
                        && round.status().equals("MO_DANG_KY")
                        && !LocalDateTime.now().isBefore(round.opensAt()) && !LocalDateTime.now().isAfter(round.closesAt()))
                .findFirst().orElse(null);
        if (account == null || !account.student() || active == null)
            throw new BusinessException("Tài khoản hoặc đợt đăng ký không hợp lệ.");
        var checked = eligibility.get(roundId + ":" + accountId);
        if (checked != null && !checked.conclusion().equals("DAT") || checked == null && accountId == 2)
            throw new BusinessException("Chưa đủ điều kiện đăng ký đợt này.");
        if (organisationId < 0 || organisationId > 1) throw new BusinessException("Đơn vị không hợp lệ.");
        if (records.stream().anyMatch(e -> e.owner == accountId && e.dossier.round().equals(active.name())))
            throw new BusinessException("Đã có hồ sơ trong đợt.");
        String organisation = organisationId == 0 ? "Chưa có đơn vị" : organisations()[0].name();
        String status = organisationId == 0 ? "CHO_GOI_DON_VI" : "CHO_DUYET";
        records.add(new Entry(accountId, new Dossier(nextId++, byId(accountId).name(), active.name(),
                organisation, position, description, status)));
    }

    @Override
    public synchronized void decide(long accountId, long id, boolean approve, String reason)
            throws BusinessException {
        Account account = byId(accountId);
        if (account == null || !account.facultyHead()) throw new BusinessException("Bạn không có quyền duyệt hồ sơ.");
        for (int i = 0; i < records.size(); i++) {
            Entry entry = records.get(i);
            Dossier old = entry.dossier;
            if (old.id() != id) continue;
            if (!old.status().equals("CHO_DUYET")) throw new BusinessException("Hồ sơ chưa ở trạng thái chờ duyệt.");
            records.set(i, new Entry(entry.owner, new Dossier(id, old.student(), old.round(), old.organisation(),
                    old.position(), old.description(), approve ? "CHO_TIEP_NHAN" : "TU_CHOI")));
            return;
        }
        throw new BusinessException("Không tìm thấy hồ sơ.");
    }

    @Override
    public synchronized List<PlanRound> listPlanRounds(long accountId) {
        return List.copyOf(planRounds);
    }

    @Override
    public List<PublishedGrade> listPublishedGrades(long studentAccountId) {
        if (studentAccountId != 1) return List.of();
        return List.of(new PublishedGrade(1, "Học kỳ 1", "2026-2027", "Đợt thực tập minh họa",
                BigDecimal.ZERO, "KHONG_DAT", "Điểm mẫu 0.00 để kiểm tra hiển thị; nhận xét đã công bố.",
                LocalDateTime.now()));
    }

    @Override
    public synchronized PlanRound createPlanRound(long actorAccountId, RoundDraft draft)
            throws BusinessException {
        requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        var round = new PlanRound(nextRoundId++, draft.departmentId(), draft.name(), draft.semester(),
                draft.schoolYear(), draft.startDate(), draft.endDate(), draft.opensAt(), draft.closesAt(),
                draft.reportAt(), draft.proposal(), "NHAP");
        planRounds.add(round);
        return round;
    }

    @Override
    public synchronized PlanRound changePlanRoundStatus(long actorAccountId, long roundId, String status)
            throws BusinessException {
        for (int i = 0; i < planRounds.size(); i++) {
            PlanRound old = planRounds.get(i);
            if (old.id() != roundId) continue;
            switch (status) {
                case "CHO_PHE_DUYET" ->
                        requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
                case "DA_PHE_DUYET", "TU_CHOI" -> requireRole(actorAccountId, "TRUONG_KHOA", "QUAN_TRI");
                case "MO_DANG_KY", "DONG_DANG_KY", "KET_THUC", "HUY" ->
                        requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
                default -> throw new BusinessException("Trạng thái đợt không hợp lệ.");
            }
            if (!allowedTransition(old.status(), status))
                throw new BusinessException("Chuyển trạng thái đợt không hợp lệ.");
            if (status.equals("MO_DANG_KY") && (LocalDateTime.now().isBefore(old.opensAt())
                    || LocalDateTime.now().isAfter(old.closesAt())))
                throw new BusinessException("Thời gian đăng ký chưa đến hoặc đã kết thúc.");
            var changed = new PlanRound(old.id(), old.departmentId(), old.name(), old.semester(), old.schoolYear(),
                    old.startDate(), old.endDate(), old.opensAt(), old.closesAt(), old.reportAt(), old.proposal(), status);
            planRounds.set(i, changed);
            return changed;
        }
        throw new BusinessException("Không tìm thấy đợt thực tập.");
    }

    private static boolean allowedTransition(String from, String to) {
        return switch (from) {
            case "NHAP" -> to.equals("CHO_PHE_DUYET") || to.equals("HUY");
            case "CHO_PHE_DUYET" -> to.equals("DA_PHE_DUYET") || to.equals("TU_CHOI") || to.equals("HUY");
            case "DA_PHE_DUYET" -> to.equals("MO_DANG_KY") || to.equals("HUY");
            case "MO_DANG_KY" -> to.equals("DONG_DANG_KY");
            case "DONG_DANG_KY" -> to.equals("KET_THUC");
            default -> false;
        };
    }

    @Override
    public List<StudentSummary> listStudents(long departmentId) {
        return accounts.values().stream().filter(Account::student).distinct()
                .sorted(java.util.Comparator.comparingLong(Account::id))
                .map(account -> new StudentSummary(account.id(), account.id(), 1, "demo" + String.format("%02d", account.id()),
                        account.name(), "SV" + String.format("%04d", account.id()), "DANG_HOC"))
                .toList();
    }

    @Override
    public List<DepartmentSummary> listDepartments() {
        return List.of(new DepartmentSummary(1, "Khoa mẫu"));
    }

    @Override
    public synchronized List<EligibilityResult> listEligibility(long roundId) {
        return eligibility.values().stream().filter(result -> result.roundId() == roundId).toList();
    }

    @Override
    public synchronized EligibilityResult saveEligibility(long actorAccountId, long roundId,
                                                          EligibilityDraft draft) throws BusinessException {
        requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        Account student = byId(draft.studentId());
        if (student == null || !student.student()) throw new BusinessException("Không tìm thấy sinh viên.");
        PlanRound round = planRounds.stream().filter(item -> item.id() == roundId).findFirst().orElse(null);
        if (round == null)
            throw new BusinessException("Không tìm thấy đợt thực tập.");
        if (records.stream().anyMatch(entry -> entry.owner() == draft.studentId()
                && entry.dossier().round().equals(round.name())))
            throw new BusinessException("Không thể sửa kết quả xét sau khi sinh viên đã nộp hồ sơ.");
        var details = new ArrayList<Criterion>();
        long criterionId = 1;
        for (var criterion : draft.criteria())
            details.add(new Criterion(criterionId++, criterion.name(), criterion.threshold(),
                    criterion.comparedValue(), criterion.evidence(), criterion.passed(), LocalDateTime.now()));
        String code = "SV" + String.format("%04d", student.id());
        var result = new EligibilityResult(draft.studentId(), roundId, draft.studentId(), code, student.name(),
                draft.eligible() ? "DAT" : "KHONG_DAT", draft.reason(), LocalDateTime.now(), List.copyOf(details));
        eligibility.put(roundId + ":" + draft.studentId(), result);
        return result;
    }

    @Override
    public synchronized List<DossierItem> listWorkflowDossiers(long accountId) {
        Account account = byId(accountId);
        boolean staff = account.facultyHead() || account.role().equals("NHAN_VIEN_DAO_TAO")
                || account.role().equals("PHO_PHONG_DAO_TAO") || account.role().equals("GIAO_VU")
                || account.role().equals("NHAN_VIEN_CTSV") || account.role().equals("PHO_PHONG_CTSV")
                || account.role().equals("QUAN_TRI");
        return records.stream().filter(entry -> entry.owner() == accountId || staff
                        || advisorByDossier.getOrDefault(entry.dossier().id(), -1L) == accountId)
                .map(entry -> {
                    long id = entry.dossier().id();
                    long advisorId = advisorByDossier.getOrDefault(id, -1L);
                    Account advisor = advisorId < 0 ? null : byId(advisorId);
                    long orgId = organisationByDossier.getOrDefault(id, -1L);
                    Long nullableOrg = orgId < 0 ? null : orgId;
                    long roundId = planRounds.stream().filter(round -> round.name().equals(entry.dossier().round()))
                            .mapToLong(PlanRound::id).findFirst().orElse(1L);
                    return new DossierItem(id, roundId, entry.owner(), entry.owner(), entry.dossier().student(),
                            "SV" + String.format("%04d", entry.owner()), entry.dossier().round(), nullableOrg,
                            entry.dossier().organisation(), entry.dossier().position(), entry.dossier().description(),
                            entry.dossier().status(), advisorId < 0 ? null : advisorId,
                            advisor == null ? "" : advisor.name(), LocalDateTime.now());
                }).toList();
    }

    @Override
    public List<UserSummary> listAdvisors() {
        Account advisor = accounts.get("demo_gv");
        Account advisor2 = accounts.get("demo_gv2");
        return List.of(new UserSummary(advisor.id(), advisor.name(), advisor.role()),
                new UserSummary(advisor2.id(), advisor2.name(), advisor2.role()));
    }

    public List<ClassRosterStudent> classRosterStudents() {
        return accounts.values().stream().filter(Account::student).distinct()
                .sorted(java.util.Comparator.comparingLong(Account::id))
                .map(account -> {
                    boolean onLeave = account.id() == 17;
                    long studentId = onLeave ? 11 : account.id();
                    String code = onLeave ? "SV20259999"
                            : "SV2025" + String.format("%04d", studentId);
                    return new ClassRosterStudent(studentId, code, account.name(),
                            onLeave ? "CTK-BL" : "CTK" + studentId, "Công nghệ thông tin",
                            onLeave ? "BAO_LUU" : "DANG_HOC", true);
                }).toList();
    }

    @Override
    public synchronized void assignAdvisor(long actorAccountId, long dossierId, long advisorAccountId)
            throws BusinessException {
        requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        Account advisor = byId(advisorAccountId);
        if (advisor == null || !advisor.role().equals("GIANG_VIEN_HUONG_DAN"))
            throw new BusinessException("Tài khoản được chọn không có vai trò GVHD.");
        if (records.stream().noneMatch(e -> e.dossier().id() == dossierId))
            throw new BusinessException("Không tìm thấy hồ sơ.");
        advisorByDossier.put(dossierId, advisorAccountId);
    }

    @Override
    public synchronized void assignOrganisation(long actorAccountId, long dossierId, long organisationId)
            throws BusinessException {
        requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        if (organisationId != 1) throw new BusinessException("Đơn vị thực tập không hợp lệ.");
        for (int i = 0; i < records.size(); i++) {
            Entry old = records.get(i);
            if (old.dossier().id() != dossierId) continue;
            if (!old.dossier().status().equals("CHO_GOI_DON_VI"))
                throw new BusinessException("Chỉ hồ sơ đang chờ hỗ trợ đơn vị mới được xử lý.");
            Dossier item = old.dossier();
            records.set(i, new Entry(old.owner(), new Dossier(item.id(), item.student(), item.round(),
                    organisations()[0].name(), item.position(), item.description(), "CHO_DUYET")));
            organisationByDossier.put(dossierId, organisationId);
            return;
        }
        throw new BusinessException("Không tìm thấy hồ sơ.");
    }

    @Override public synchronized void receiveDossier(long actorAccountId, long dossierId) throws BusinessException {
        requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        for (int i = 0; i < records.size(); i++) {
            Entry entry = records.get(i);
            if (entry.dossier().id() != dossierId) continue;
            Dossier old = entry.dossier();
            if (!old.status().equals("CHO_TIEP_NHAN"))
                throw new BusinessException("Chỉ hồ sơ đã được Trưởng khoa duyệt mới được xác nhận tiếp nhận.");
            records.set(i, new Entry(entry.owner(), new Dossier(old.id(), old.student(), old.round(),
                    old.organisation(), old.position(), old.description(), "DA_TIEP_NHAN")));
            return;
        }
        throw new BusinessException("Không tìm thấy hồ sơ.");
    }

    private void requireRole(long accountId, String... roles) throws BusinessException {
        Account account = byId(accountId);
        if (account == null || java.util.Arrays.stream(roles).noneMatch(account.role()::equals))
            throw new BusinessException("Bạn không có quyền thực hiện thao tác này.");
    }
}
