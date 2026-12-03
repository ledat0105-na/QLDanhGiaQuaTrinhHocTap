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
import java.util.Optional;

public final class DemoStore implements WorkflowStore {
    public record ClassRosterStudent(long studentId, String code, String fullName, String studentClass,
                                     String major, String studyStatus, boolean accountActive) {}

    private record Entry(long owner, Dossier dossier) {
    }

    private final Map<String, Account> accounts;
    private final Map<Long, ManagedAccount> managedAccounts = new HashMap<>();
    private final Map<Long, StudentProfile> studentProfiles = new HashMap<>();
    private final Map<Long, ManagedOrganisation> managedOrganisations = new HashMap<>();
    private final ArrayList<Entry> records = new ArrayList<>();
    private final ArrayList<PlanRound> planRounds = new ArrayList<>();
    private final Map<String, EligibilityResult> eligibility = new HashMap<>();
    private final Map<Long, Long> advisorByDossier = new HashMap<>();
    private final Map<Long, Long> organisationByDossier = new HashMap<>();
    private final Map<Long, String> dossierReviewNotes = new HashMap<>();
    private final Map<Long, Long> hostManagerByDossier = new HashMap<>();
    private final Map<Long, Long> hostInstructorByDossier = new HashMap<>();
    private final Map<Long, ArrayList<DossierVerification>> dossierVerifications = new HashMap<>();
    private long nextId = 1;
    private long nextRoundId = 2;
    private long nextOrganisationId = 2;
    private long nextVerificationId = 1;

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
        sampleAccounts.put("demo_phokhoa", new Account(18, "Phó khoa mẫu", hash,
                "PHO_KHOA", false, false));
        sampleAccounts.put("demo_admin", new Account(15, "Quản trị viên mẫu", hash,
                "QUAN_TRI", false, false));
        sampleAccounts.put("demo_donvi", new Account(19, "Đơn vị thực tập mẫu", hash,
                "DON_VI_THUC_TAP", false, false));
        sampleAccounts.put("demo_tiepnhan", new Account(20, "Người tiếp nhận mẫu", hash,
                "NGUOI_TIEP_NHAN", false, false));
        sampleAccounts.put("demo_quanlytt", new Account(21, "Quản lý thực tập mẫu", hash,
                "NGUOI_QUAN_LY_THUC_TAP", false, false));
        sampleAccounts.put("demo_huongdan", new Account(22, "Người hướng dẫn tại đơn vị mẫu", hash,
                "NGUOI_HUONG_DAN", false, false));
        sampleAccounts.put("demo_baoluu", new Account(17, "Sinh viên bảo lưu mẫu", hash,
                "SINH_VIEN", true, false));
        sampleAccounts.put("sv01", sampleAccounts.get("demo01"));
        sampleAccounts.put("sv02", sampleAccounts.get("demo02"));
        sampleAccounts.put("truongkhoa", sampleAccounts.get("demo_truongkhoa"));
        accounts = new HashMap<>(sampleAccounts);
        for (String username : List.of("demo01","demo02","demo03","demo04","demo05","demo06","demo07","demo08","demo09","demo10",
                "demo_gv","demo_gv2","demo_pdt","demo_ctsv","demo_truongkhoa","demo_phokhoa","demo_admin","demo_baoluu",
                "demo_donvi","demo_tiepnhan","demo_quanlytt","demo_huongdan")) {
            Account account = accounts.get(username);
            managedAccounts.put(account.id(), new ManagedAccount(account.id(), username, account.name(), username + "@example.edu.vn",
                    account.role(), "HOAT_DONG", account.student() || account.facultyHead() ? 1L : null,
                    List.of("DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN").contains(account.role()) ? 1L : null));
        }
        for (int i=1; i<=10; i++) {
            Account account=accounts.get("demo"+String.format("%02d",i));
            studentProfiles.put((long)i,new StudentProfile(i,account.id(),"demo"+String.format("%02d",i),account.name(),
                    "demo"+String.format("%02d",i)+"@example.edu.vn","SV2025"+String.format("%04d",i),1,
                    "Khoa mẫu","CTK"+String.format("%02d",i),"Công nghệ thông tin",LocalDate.of(2005,1,1).plusDays(i),
                    "DANG_HOC","HOAT_DONG"));
        }
        managedOrganisations.put(1L,new ManagedOrganisation(1,"Đơn vị thực tập minh họa","Đường mẫu, TP. Hồ Chí Minh",
                "Nguyễn Văn A","0900000000","HOAT_DONG"));
        LocalDate now = LocalDate.now();
        planRounds.add(new PlanRound(1, 1, "Đợt thực tập minh họa", "Học kỳ 1", "2026-2027",
                now, now.plusMonths(4), now.atStartOfDay(), now.plusDays(30).atTime(23, 59),
                now.plusMonths(4).atTime(8, 0), "Đợt mẫu cho chế độ demo", "MO_DANG_KY"));
    }

    @Override
    public synchronized Account byUsername(String username) {
        Account result=accounts.get(username);
        ManagedAccount record=result==null?null:managedAccounts.get(result.id());
        return record!=null && !record.status().equals("HOAT_DONG") ? null : result;
    }

    @Override
    public synchronized Account byId(long id) {
        ManagedAccount record=managedAccounts.get(id);
        if (record!=null && !record.status().equals("HOAT_DONG")) return null;
        return accounts.values().stream().filter(a -> a.id() == id).findFirst().orElse(null);
    }

    @Override public synchronized List<ManagedAccount> listManagedAccounts() {
        return managedAccounts.values().stream().sorted(java.util.Comparator.comparingLong(ManagedAccount::id)).toList();
    }

    @Override public synchronized ManagedAccount createManagedAccount(AccountDraft draft)
            throws BusinessException, vn.quanlythuctap.api.ConflictException {
        if (managedAccounts.values().stream().anyMatch(a -> a.username().equalsIgnoreCase(draft.username())))
            throw new vn.quanlythuctap.api.ConflictException("Tên đăng nhập đã tồn tại.");
        long id=managedAccounts.keySet().stream().mapToLong(Long::longValue).max().orElse(0)+1;
        String hash=Passwords.encode(draft.password().toCharArray());
        boolean student=draft.role().equals("SINH_VIEN");
        Account account=new Account(id,draft.fullName(),hash,draft.role(),student,draft.role().equals("TRUONG_KHOA"));
        accounts.put(draft.username(),account);
        ManagedAccount managed=new ManagedAccount(id,draft.username(),draft.fullName(),draft.email(),draft.role(),
                draft.status()==null?"HOAT_DONG":draft.status(),draft.facultyId(),draft.internshipUnitId());
        managedAccounts.put(id,managed);
        return managed;
    }

    @Override public synchronized ManagedAccount updateManagedAccount(long id, AccountDraft draft)
            throws BusinessException, vn.quanlythuctap.api.ConflictException {
        ManagedAccount old=managedAccounts.get(id);
        if(old==null) throw new BusinessException("Không tìm thấy tài khoản.");
        if(old.role().equals("QUAN_TRI")&&(!draft.role().equals("QUAN_TRI")||!draft.status().equals("HOAT_DONG"))
                &&managedAccounts.values().stream().noneMatch(a->a.id()!=id&&a.role().equals("QUAN_TRI")&&a.status().equals("HOAT_DONG")))
            throw new BusinessException("Không thể hạ quyền hoặc khóa quản trị viên cuối cùng đang hoạt động.");
        if(studentProfiles.values().stream().anyMatch(s->s.accountId()==id) && !draft.role().equals("SINH_VIEN"))
            throw new BusinessException("Tài khoản đang gắn với hồ sơ sinh viên nên không thể đổi vai trò.");
        if(managedAccounts.values().stream().anyMatch(a->a.id()!=id && a.username().equalsIgnoreCase(draft.username())))
            throw new vn.quanlythuctap.api.ConflictException("Tên đăng nhập đã tồn tại.");
        Account previous=accounts.values().stream().filter(a->a.id()==id).findFirst().orElse(null);
        if(previous==null) throw new BusinessException("Không tìm thấy tài khoản.");
        String hash=draft.password()==null||draft.password().isBlank()?previous.hash():Passwords.encode(draft.password().toCharArray());
        Account updated=new Account(id,draft.fullName(),hash,draft.role(),draft.role().equals("SINH_VIEN"),draft.role().equals("TRUONG_KHOA"));
        accounts.entrySet().removeIf(e->e.getValue().id()==id);
        accounts.put(draft.username(),updated);
        ManagedAccount managed=new ManagedAccount(id,draft.username(),draft.fullName(),draft.email(),draft.role(),draft.status(),draft.facultyId(),draft.internshipUnitId());
        managedAccounts.put(id,managed);
        studentProfiles.replaceAll((studentId,profile)->profile.accountId()==id
                ? new StudentProfile(profile.id(),profile.accountId(),profile.username(),profile.fullName(),profile.email(),profile.studentCode(),profile.facultyId(),profile.facultyName(),profile.className(),profile.major(),profile.birthDate(),profile.studyStatus(),draft.status())
                : profile);
        return managed;
    }

    @Override public synchronized List<StudentProfile> listStudentProfiles(String search, Long facultyId) {
        String needle=search==null?"":search.trim().toLowerCase(java.util.Locale.ROOT);
        return studentProfiles.values().stream().filter(s->facultyId==null||s.facultyId()==facultyId)
                .filter(s->needle.isBlank()||String.join(" ",s.username(),s.fullName(),s.email(),s.studentCode(),s.className(),s.major()).toLowerCase(java.util.Locale.ROOT).contains(needle))
                .sorted(java.util.Comparator.comparing(StudentProfile::studentCode)).toList();
    }

    @Override public synchronized StudentProfile createStudentProfile(StudentDraft draft)
            throws BusinessException, vn.quanlythuctap.api.ConflictException {
        if(studentProfiles.values().stream().anyMatch(s->s.studentCode().equalsIgnoreCase(draft.studentCode())))
            throw new vn.quanlythuctap.api.ConflictException("Mã sinh viên đã tồn tại.");
        ManagedAccount account=createManagedAccount(new AccountDraft(draft.username(),draft.password(),draft.fullName(),draft.email(),
                "SINH_VIEN",draft.facultyId(),null,"HOAT_DONG"));
        long id=studentProfiles.keySet().stream().mapToLong(Long::longValue).max().orElse(0)+1;
        StudentProfile student=new StudentProfile(id,account.id(),draft.username(),draft.fullName(),draft.email(),draft.studentCode(),
                draft.facultyId(),"Khoa mẫu",draft.className(),draft.major(),draft.birthDate(),draft.studyStatus(),"HOAT_DONG");
        studentProfiles.put(id,student); return student;
    }

    @Override public synchronized StudentProfile updateStudentProfile(long id, StudentDraft draft)
            throws BusinessException, vn.quanlythuctap.api.ConflictException {
        StudentProfile old=studentProfiles.get(id);
        if(old==null) throw new BusinessException("Không tìm thấy hồ sơ sinh viên.");
        if(studentProfiles.values().stream().anyMatch(s->s.id()!=id&&s.studentCode().equalsIgnoreCase(draft.studentCode())))
            throw new vn.quanlythuctap.api.ConflictException("Mã sinh viên đã tồn tại.");
        Account existing=accounts.values().stream().filter(a->a.id()==old.accountId()).findFirst().orElse(null);
        if(existing==null) throw new BusinessException("Không tìm thấy tài khoản sinh viên.");
        String hash=draft.password()==null||draft.password().isBlank()?existing.hash():Passwords.encode(draft.password().toCharArray());
        Account changed=new Account(existing.id(),draft.fullName(),hash,existing.role(),true,existing.facultyHead());
        accounts.replaceAll((key,value)->value.id()==existing.id()?changed:value);
        ManagedAccount managed=managedAccounts.get(existing.id());
        managedAccounts.put(existing.id(),new ManagedAccount(managed.id(),managed.username(),draft.fullName(),draft.email(),managed.role(),managed.status(),draft.facultyId(),null));
        StudentProfile result=new StudentProfile(id,old.accountId(),old.username(),draft.fullName(),draft.email(),draft.studentCode(),draft.facultyId(),
                "Khoa mẫu",draft.className(),draft.major(),draft.birthDate(),draft.studyStatus(),old.accountStatus());
        studentProfiles.put(id,result);return result;
    }

    @Override
    public Round[] rounds(long accountId) {
        Account account = byId(accountId);
        var active = planRounds.stream().filter(round -> round.status().equals("MO_DANG_KY")
                        && !LocalDateTime.now().isBefore(round.opensAt()) && !LocalDateTime.now().isAfter(round.closesAt()))
                .max(java.util.Comparator.comparingLong(PlanRound::id)).orElse(null);
        if (active == null || account == null || !account.student()) return new Round[0];
        var checked = eligibility.get(active.id() + ":" + accountId);
        String result = checked == null ? (accountId == 2 ? "KHONG_DAT" : "DAT") : checked.conclusion();
        return new Round[]{new Round(active.id(), active.name(), result)};
    }

    @Override
    public synchronized Organisation[] organisations() {
        return managedOrganisations.values().stream().filter(o->o.status().equals("HOAT_DONG"))
                .sorted(java.util.Comparator.comparingLong(ManagedOrganisation::id))
                .map(o->new Organisation(o.id(),o.name())).toArray(Organisation[]::new);
    }

    @Override public synchronized List<ManagedOrganisation> listManagedOrganisations() {
        return managedOrganisations.values().stream().sorted(java.util.Comparator.comparingLong(ManagedOrganisation::id)).toList();
    }

    @Override public synchronized ManagedOrganisation createManagedOrganisation(OrganisationDraft draft)
            throws vn.quanlythuctap.api.ConflictException {
        if(managedOrganisations.values().stream().anyMatch(o->o.name().equalsIgnoreCase(draft.name())))
            throw new vn.quanlythuctap.api.ConflictException("Tên đơn vị thực tập đã tồn tại.");
        ManagedOrganisation result=new ManagedOrganisation(nextOrganisationId++,draft.name(),draft.address(),draft.representative(),draft.phone(),"HOAT_DONG");
        managedOrganisations.put(result.id(),result);return result;
    }

    @Override public synchronized ManagedOrganisation updateManagedOrganisation(long id,OrganisationDraft draft)
            throws BusinessException,vn.quanlythuctap.api.ConflictException {
        ManagedOrganisation old=managedOrganisations.get(id);if(old==null)throw new BusinessException("Không tìm thấy đơn vị thực tập.");
        if(managedOrganisations.values().stream().anyMatch(o->o.id()!=id&&o.name().equalsIgnoreCase(draft.name())))
            throw new vn.quanlythuctap.api.ConflictException("Tên đơn vị thực tập đã tồn tại.");
        ManagedOrganisation changed=new ManagedOrganisation(id,draft.name(),draft.address(),draft.representative(),draft.phone(),old.status());
        managedOrganisations.put(id,changed);return changed;
    }

    @Override public synchronized ManagedOrganisation changeManagedOrganisationStatus(long id,String status)throws BusinessException {
        ManagedOrganisation old=managedOrganisations.get(id);if(old==null)throw new BusinessException("Không tìm thấy đơn vị thực tập.");
        ManagedOrganisation changed=new ManagedOrganisation(id,old.name(),old.address(),old.representative(),old.phone(),status);
        managedOrganisations.put(id,changed);return changed;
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
        ManagedOrganisation selected=managedOrganisations.get(organisationId);
        if (organisationId < 0 || (organisationId != 0 && (selected==null||!selected.status().equals("HOAT_DONG"))))
            throw new BusinessException("Đơn vị không hợp lệ hoặc đã ngừng hoạt động.");
        if (records.stream().anyMatch(e -> e.owner == accountId && e.dossier.round().equals(active.name())))
            throw new BusinessException("Đã có hồ sơ trong đợt.");
        String organisation = organisationId == 0 ? "Chưa có đơn vị" : selected.name();
        String status = organisationId == 0 ? "CHO_GOI_DON_VI" : "CHO_DUYET";
        long dossierId = nextId++;
        records.add(new Entry(accountId, new Dossier(dossierId, byId(accountId).name(), active.name(),
                organisation, position, description, status)));
        if (organisationId > 0) organisationByDossier.put(dossierId, organisationId);
        addVerification(dossierId, "SINH_VIEN", "NOP_LAI", "", "Nộp hồ sơ lần đầu", accountId);
    }

    @Override
    public synchronized void reviewDossier(long accountId, long dossierId, String comment)
            throws BusinessException {
        requireRole(accountId, "PHO_KHOA");
        for (Entry entry : records) {
            if (entry.dossier().id() != dossierId) continue;
            if (!entry.dossier().status().equals("CHO_DUYET"))
                throw new BusinessException("Chỉ rà soát hồ sơ đang chờ Khoa duyệt.");
            if (!hasBothCurrentVerifications(dossierId))
                throw new BusinessException("Phòng Đào tạo và CTSV phải hoàn tất hai xác minh độc lập trước khi Phó khoa rà soát.");
            dossierReviewNotes.put(dossierId, comment);
            return;
        }
        throw new BusinessException("Không tìm thấy hồ sơ.");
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
            if (!dossierReviewNotes.containsKey(id))
                throw new BusinessException("Phó khoa phải ghi ý kiến rà soát chuyên môn trước khi Trưởng khoa ra quyết định.");
            if (!hasBothCurrentVerifications(id))
                throw new BusinessException("Phòng Đào tạo và CTSV phải xác minh đạt hồ sơ trước khi Trưởng khoa ra quyết định.");
            records.set(i, new Entry(entry.owner, new Dossier(id, old.student(), old.round(), old.organisation(),
                    old.position(), old.description(), approve ? "CHO_TIEP_NHAN" : "TU_CHOI")));
            dossierReviewNotes.remove(id);
            return;
        }
        throw new BusinessException("Không tìm thấy hồ sơ.");
    }

    @Override
    public synchronized List<PlanRound> listPlanRounds(long accountId) {
        return List.copyOf(planRounds);
    }

    @Override
    public synchronized List<PublishedGrade> listPublishedGrades(long studentAccountId) {
        if (studentAccountId != 1) return List.of();
        return List.of(new PublishedGrade(1, "Học kỳ 1", "2026-2027", "Học phần mẫu",
                java.math.BigDecimal.ZERO, "CHUA_DAT", "Điểm mẫu đã công bố.",
                LocalDateTime.of(2026, 1, 10, 9, 0)));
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
        return studentProfiles.values().stream().filter(s->s.studyStatus().equals("DANG_HOC") && s.accountStatus().equals("HOAT_DONG"))
                .filter(s->departmentId<=0||s.facultyId()==departmentId).sorted(java.util.Comparator.comparing(StudentProfile::studentCode))
                .map(s -> new StudentSummary(s.id(), s.accountId(), s.facultyId(), s.username(), s.fullName(),s.studentCode(),s.studyStatus()))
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
                || account.role().equals("PHO_KHOA")
                || account.role().equals("NHAN_VIEN_CTSV") || account.role().equals("PHO_PHONG_CTSV")
                || account.role().equals("HANH_CHINH")
                || account.role().equals("QUAN_TRI");
        ManagedAccount managedActor = managedAccounts.get(accountId);
        boolean hostUnitAccount = managedActor != null && managedActor.internshipUnitId() != null;
        return records.stream().filter(entry -> entry.owner() == accountId || staff
                        || hostUnitAccount && java.util.Objects.equals(organisationByDossier.get(entry.dossier().id()), managedActor.internshipUnitId())
                        || hostManagerByDossier.getOrDefault(entry.dossier().id(), -1L) == accountId
                        || hostInstructorByDossier.getOrDefault(entry.dossier().id(), -1L) == accountId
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
                            displayDossierStatus(id, entry.dossier().status()), advisorId < 0 ? null : advisorId,
                            advisor == null ? "" : advisor.name(), LocalDateTime.now());
                }).toList();
    }

    @Override public synchronized Optional<PublicDossierStatus> findPublicDossierByStudentCode(String studentCode) {
        StudentProfile student = studentProfiles.values().stream()
                .filter(profile -> profile.studentCode().equalsIgnoreCase(studentCode))
                .findFirst().orElse(null);
        if (student == null) return Optional.empty();
        for (int i = records.size() - 1; i >= 0; i--) {
            Entry entry = records.get(i);
            if (entry.owner() != student.accountId()) continue;
            Dossier dossier = entry.dossier();
            return Optional.of(new PublicDossierStatus(dossier.round(), dossier.status(), null));
        }
        return Optional.empty();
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
        ManagedOrganisation selected=managedOrganisations.get(organisationId);
        if (selected==null||!selected.status().equals("HOAT_DONG")) throw new BusinessException("Đơn vị thực tập không hợp lệ hoặc đã ngừng hoạt động.");
        for (int i = 0; i < records.size(); i++) {
            Entry old = records.get(i);
            if (old.dossier().id() != dossierId) continue;
            if (!old.dossier().status().equals("CHO_GOI_DON_VI"))
                throw new BusinessException("Chỉ hồ sơ đang chờ hỗ trợ đơn vị mới được xử lý.");
            Dossier item = old.dossier();
            records.set(i, new Entry(old.owner(), new Dossier(item.id(), item.student(), item.round(),
                    selected.name(), item.position(), item.description(), "CHO_DUYET")));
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

    @Override public synchronized List<UnitContactSummary> listUnitContacts(long actorAccountId, long dossierId)
            throws BusinessException {
        ManagedAccount actor = managedAccounts.get(actorAccountId);
        if (actor == null || actor.internshipUnitId() == null
                || !List.of("DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP").contains(actor.role()))
            throw new BusinessException("Tài khoản không có quyền xử lý tại đơn vị thực tập.");
        Entry entry = records.stream().filter(e -> e.dossier().id() == dossierId).findFirst()
                .orElseThrow(() -> new BusinessException("Không tìm thấy hồ sơ."));
        if (!"DA_TIEP_NHAN".equals(entry.dossier().status()))
            throw new BusinessException("Hồ sơ chưa được Phòng Đào tạo chuyển đến đơn vị thực tập.");
        if (!java.util.Objects.equals(organisationByDossier.get(dossierId), actor.internshipUnitId()))
            throw new BusinessException("Hồ sơ không thuộc đơn vị của tài khoản này.");
        return managedAccounts.values().stream()
                .filter(a -> java.util.Objects.equals(a.internshipUnitId(), actor.internshipUnitId())
                        && List.of("NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN").contains(a.role())
                        && a.status().equals("HOAT_DONG"))
                .sorted(java.util.Comparator.comparing(ManagedAccount::fullName))
                .map(a -> new UnitContactSummary(a.id(), a.fullName(), a.role())).toList();
    }

    @Override public synchronized void decideByHostUnit(long actorAccountId, long dossierId, UnitDecisionDraft decision)
            throws BusinessException {
        ManagedAccount actor = managedAccounts.get(actorAccountId);
        if (actor == null || actor.internshipUnitId() == null
                || !List.of("DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP").contains(actor.role()))
            throw new BusinessException("Tài khoản không có quyền phản hồi hồ sơ tại đơn vị thực tập.");
        for (int i = 0; i < records.size(); i++) {
            Entry entry = records.get(i);
            if (entry.dossier().id() != dossierId) continue;
            Dossier old = entry.dossier();
            if (!"DA_TIEP_NHAN".equals(old.status()))
                throw new BusinessException("Chỉ xử lý hồ sơ đã được Phòng Đào tạo tiếp nhận.");
            if (!java.util.Objects.equals(organisationByDossier.get(dossierId), actor.internshipUnitId()))
                throw new BusinessException("Hồ sơ không thuộc đơn vị của tài khoản này.");
            if (decision.accepted()) {
                ManagedAccount manager = decision.managerAccountId() == null ? null : managedAccounts.get(decision.managerAccountId());
                ManagedAccount instructor = decision.instructorAccountId() == null ? null : managedAccounts.get(decision.instructorAccountId());
                if (manager == null || !manager.role().equals("NGUOI_QUAN_LY_THUC_TAP")
                        || !java.util.Objects.equals(manager.internshipUnitId(), actor.internshipUnitId()))
                    throw new BusinessException("Chọn quản lý thực tập thuộc đơn vị này.");
                if (instructor == null || !instructor.role().equals("NGUOI_HUONG_DAN")
                        || !java.util.Objects.equals(instructor.internshipUnitId(), actor.internshipUnitId()))
                    throw new BusinessException("Chọn người hướng dẫn thuộc đơn vị này.");
                records.set(i, new Entry(entry.owner(), new Dossier(old.id(), old.student(), old.round(), old.organisation(),
                        old.position(), old.description(), "DANG_THUC_TAP")));
                hostManagerByDossier.put(dossierId, manager.id());
                hostInstructorByDossier.put(dossierId, instructor.id());
            } else {
                records.set(i, new Entry(entry.owner(), new Dossier(old.id(), old.student(), old.round(), "Chưa có đơn vị",
                        old.position(), old.description(), "CHO_GOI_DON_VI")));
                organisationByDossier.remove(dossierId);
            }
            return;
        }
        throw new BusinessException("Không tìm thấy hồ sơ.");
    }

    @Override public synchronized List<DossierVerification> listDossierVerifications(long actorAccountId, long dossierId)
            throws BusinessException {
        if (listWorkflowDossiers(actorAccountId).stream().noneMatch(item -> item.id() == dossierId))
            throw new BusinessException("Hồ sơ không thuộc phạm vi tài khoản này.");
        return List.copyOf(dossierVerifications.getOrDefault(dossierId, new ArrayList<>()));
    }

    @Override public synchronized void verifyDossier(long actorAccountId, long dossierId, String domain,
                                                      VerificationDraft verification) throws BusinessException {
        if ("DAO_TAO".equals(domain)) requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU");
        else if ("CTSV".equals(domain)) requireRole(actorAccountId, "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV");
        else throw new BusinessException("Đơn vị xác minh không hợp lệ.");
        Entry entry = records.stream().filter(e -> e.dossier().id() == dossierId).findFirst()
                .orElseThrow(() -> new BusinessException("Không tìm thấy hồ sơ."));
        if (!"CHO_DUYET".equals(entry.dossier().status()))
            throw new BusinessException("Chỉ xác minh hồ sơ đang trong vòng tiếp nhận và kiểm tra.");
        addVerification(dossierId, domain, verification.passed() ? "DAT" : "CAN_BO_SUNG",
                verification.reason(), verification.evidence(), actorAccountId);
    }

    @Override public synchronized void supplementDossier(long actorAccountId, long dossierId, String position,
                                                          String description, String evidence) throws BusinessException {
        Entry entry = records.stream().filter(e -> e.dossier().id() == dossierId && e.owner() == actorAccountId)
                .findFirst().orElseThrow(() -> new BusinessException("Hồ sơ không thuộc sinh viên đang đăng nhập."));
        if (!"CHO_DUYET".equals(entry.dossier().status()) || !hasCurrentSupplementRequest(dossierId))
            throw new BusinessException("Chưa có yêu cầu bổ sung còn hiệu lực từ Phòng Đào tạo hoặc CTSV.");
        Dossier old = entry.dossier();
        int index = records.indexOf(entry);
        records.set(index, new Entry(entry.owner(), new Dossier(old.id(), old.student(), old.round(), old.organisation(),
                position, description, old.status())));
        addVerification(dossierId, "SINH_VIEN", "NOP_LAI", "", evidence, actorAccountId);
    }

    private void addVerification(long dossierId, String domain, String result, String reason, String evidence, long actorAccountId) {
        Account actor = byId(actorAccountId);
        dossierVerifications.computeIfAbsent(dossierId, ignored -> new ArrayList<>()).add(new DossierVerification(
                nextVerificationId++, domain, result, reason, evidence, actor == null ? "" : actor.name(), LocalDateTime.now()));
    }

    private long latestSubmissionMarker(long dossierId) {
        return dossierVerifications.getOrDefault(dossierId, new ArrayList<>()).stream()
                .filter(item -> item.domain().equals("SINH_VIEN") && item.result().equals("NOP_LAI"))
                .mapToLong(DossierVerification::id).max().orElse(0);
    }

    private String latestDomainResult(long dossierId, String domain, long afterMarker) {
        return dossierVerifications.getOrDefault(dossierId, new ArrayList<>()).stream()
                .filter(item -> item.domain().equals(domain) && item.id() > afterMarker)
                .max(java.util.Comparator.comparingLong(DossierVerification::id))
                .map(DossierVerification::result).orElse("");
    }

    private boolean hasBothCurrentVerifications(long dossierId) {
        long marker = latestSubmissionMarker(dossierId);
        return "DAT".equals(latestDomainResult(dossierId, "DAO_TAO", marker))
                && "DAT".equals(latestDomainResult(dossierId, "CTSV", marker));
    }

    private boolean hasCurrentSupplementRequest(long dossierId) {
        long marker = latestSubmissionMarker(dossierId);
        return "CAN_BO_SUNG".equals(latestDomainResult(dossierId, "DAO_TAO", marker))
                || "CAN_BO_SUNG".equals(latestDomainResult(dossierId, "CTSV", marker));
    }

    private String displayDossierStatus(long dossierId, String storedStatus) {
        return "CHO_DUYET".equals(storedStatus) && hasCurrentSupplementRequest(dossierId) ? "CHO_BO_SUNG" : storedStatus;
    }

    private void requireRole(long accountId, String... roles) throws BusinessException {
        Account account = byId(accountId);
        if (account == null || java.util.Arrays.stream(roles).noneMatch(account.role()::equals))
            throw new BusinessException("Bạn không có quyền thực hiện thao tác này.");
    }
}
