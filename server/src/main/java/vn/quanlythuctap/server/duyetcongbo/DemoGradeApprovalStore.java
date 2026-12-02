package vn.quanlythuctap.server.duyetcongbo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.duyetcongbo.GradeApprovalCalculations.ScoreDistribution;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.ClassRosterStore.Enrollment;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;
import vn.quanlythuctap.server.model.InternshipStore.Account;
import vn.quanlythuctap.server.model.WorkflowStore;

/** Kho dữ liệu mẫu trong bộ nhớ cho TRA-01..03, kết nối trực tiếp với CourseClassStore và ClassRosterStore. */
final class DemoGradeApprovalStore implements GradeApprovalStore {
    private record SheetRecord(
            long id, long classId, int version, String status,
            List<GradeComponent> components, List<StudentResultRow> rows,
            long submittedById, LocalDateTime submittedAt,
            Long approvedById, LocalDateTime approvedAt,
            Long publishedById, LocalDateTime publishedAt,
            String returnReason, String note) {}

    private final AcademicCatalogStore catalogStore;
    private final CourseClassStore courseClassStore;
    private final ClassRosterStore classRosterStore;
    private final WorkflowStore workflowStore;

    private final Map<Long, SheetRecord> sheets = new LinkedHashMap<>();
    private final List<GradeHistoryEntry> history = new ArrayList<>();
    private long nextSheetId = 1;
    private long nextResultId = 1;
    private long nextHistoryId = 1;

    DemoGradeApprovalStore(AcademicCatalogStore catalogStore, CourseClassStore courseClassStore,
                           ClassRosterStore classRosterStore, WorkflowStore workflowStore) {
        this.catalogStore = catalogStore;
        this.courseClassStore = courseClassStore;
        this.classRosterStore = classRosterStore;
        this.workflowStore = workflowStore;
        seedInitialData();
    }

    private void seedInitialData() {
        List<GradeComponent> defaultComponents = List.of(
                new GradeComponent("Chuyên cần", new BigDecimal("10.00"), new BigDecimal("10.00")),
                new GradeComponent("Bài tập", new BigDecimal("10.00"), new BigDecimal("20.00")),
                new GradeComponent("Giữa kỳ", new BigDecimal("10.00"), new BigDecimal("30.00")),
                new GradeComponent("Cuối kỳ", new BigDecimal("10.00"), new BigDecimal("40.00"))
        );
        LocalDateTime now = LocalDateTime.now();

        // Lớp #1 (CS101-2026-01, demo_gv=11, SV0001): 8, 7, 6, 9 với trọng số 10/20/30/40 = 7.60 -> CHO_DUYET
        try {
            List<Enrollment> roster1 = classRosterStore.listActiveRegistrations(1L);
            if (!roster1.isEmpty()) {
                Enrollment e = roster1.get(0);
                List<BigDecimal> sc = List.of(new BigDecimal("8.00"), new BigDecimal("7.00"),
                        new BigDecimal("6.00"), new BigDecimal("9.00"));
                BigDecimal total = GradeApprovalCalculations.computeTotalScore(defaultComponents, sc, true);
                long sid = nextSheetId++;
                StudentResultRow row = new StudentResultRow(nextResultId++, e.registrationId(), e.studentId(),
                        e.studentCode(), e.fullName(), sc, total, "Hoàn thành tốt các bài tập và thi cuối kỳ");
                sheets.put(sid, new SheetRecord(sid, 1L, 1, "CHO_DUYET", defaultComponents, List.of(row),
                        11L, now.minusHours(3), null, null, null, null, "", "Bảng điểm học kỳ 1 chờ Phòng Đào tạo duyệt"));
                addHistory(sid, 1L, 1, 11L, "GUI_DUYET", "NHAP", "CHO_DUYET", "Giảng viên gửi duyệt bảng điểm v1", now.minusHours(3));
            }
        } catch (Exception ignored) {}

        // Lớp #2 (CS101-2026-02, demo_gv2=16, SV0003): 9, 8.5, 8, 9 = 8.60 -> DA_CONG_BO
        try {
            List<Enrollment> roster2 = classRosterStore.listActiveRegistrations(2L);
            if (!roster2.isEmpty()) {
                Enrollment e = roster2.get(0);
                List<BigDecimal> sc = List.of(new BigDecimal("9.00"), new BigDecimal("8.50"),
                        new BigDecimal("8.00"), new BigDecimal("9.00"));
                BigDecimal total = GradeApprovalCalculations.computeTotalScore(defaultComponents, sc, true);
                long sid = nextSheetId++;
                StudentResultRow row = new StudentResultRow(nextResultId++, e.registrationId(), e.studentId(),
                        e.studentCode(), e.fullName(), sc, total, "Kết quả học tập xuất sắc");
                sheets.put(sid, new SheetRecord(sid, 2L, 1, "DA_CONG_BO", defaultComponents, List.of(row),
                        16L, now.minusDays(2), 12L, now.minusDays(1), 12L, now.minusHours(12),
                        "", "Đã công bố chính thức học kỳ 1"));
                addHistory(sid, 2L, 1, 16L, "GUI_DUYET", "NHAP", "CHO_DUYET", "Giảng viên gửi duyệt bảng điểm v1", now.minusDays(2));
                addHistory(sid, 2L, 1, 12L, "DUYET", "CHO_DUYET", "DA_DUYET", "Phòng Đào tạo đã kiểm tra và duyệt", now.minusDays(1));
                addHistory(sid, 2L, 1, 12L, "CONG_BO", "DA_DUYET", "DA_CONG_BO", "Công bố bảng điểm chính thức v1", now.minusHours(12));
            }
        } catch (Exception ignored) {}
    }

    @Override
    public synchronized List<GradeSheetSummary> listSheets(long actorAccountId, String actorRole, String status,
                                                           Long semesterId, Long classId)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        List<GradeSheetSummary> out = new ArrayList<>();
        for (SheetRecord rec : sheets.values()) {
            CourseClass cc = courseClassStore.find(rec.classId());
            if (cc == null) continue;
            if (isTeacherOnly(actorRole) && (cc.teacher() == null || cc.teacher().accountId() != actorAccountId)) {
                continue;
            }
            if (status != null && !status.isBlank() && !status.equalsIgnoreCase("ALL") && !rec.status().equals(status)) {
                continue;
            }
            if (semesterId != null && semesterId > 0 && cc.semester().id() != semesterId) continue;
            if (classId != null && classId > 0 && cc.id() != classId) continue;
            out.add(toSummary(rec, cc));
        }
        out.sort(Comparator.comparing(GradeSheetSummary::submittedAt).reversed()
                .thenComparing(GradeSheetSummary::id).reversed());
        return List.copyOf(out);
    }

    @Override
    public synchronized GradeSheetDetail getSheetDetail(long actorAccountId, String actorRole, long sheetId)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        SheetRecord rec = findSheet(sheetId);
        CourseClass cc = requireClass(rec.classId());
        if (isTeacherOnly(actorRole) && (cc.teacher() == null || cc.teacher().accountId() != actorAccountId)) {
            throw new BusinessException("Giảng viên chỉ được xem bảng điểm của lớp mình phụ trách.");
        }
        return toDetail(rec, cc);
    }

    @Override
    public synchronized GradeSheetDetail submitForApproval(long actorAccountId, String actorRole, SubmitSheetDraft draft)
            throws SQLException, BusinessException {
        if (!"GIANG_VIEN_HUONG_DAN".equals(actorRole)) {
            throw new BusinessException("Chỉ giảng viên phụ trách lớp mới được gửi duyệt bảng điểm.");
        }
        CourseClass cc = requireClass(draft.classId());
        if (cc.teacher() == null || cc.teacher().accountId() != actorAccountId) {
            throw new BusinessException("Bạn không phải giảng viên phụ trách lớp " + cc.code() + ".");
        }
        boolean hasOpenPending = sheets.values().stream()
                .anyMatch(s -> s.classId() == cc.id() && ("CHO_DUYET".equals(s.status()) || "DA_DUYET".equals(s.status())));
        if (hasOpenPending) {
            throw new BusinessException("Lớp " + cc.code() + " đang có bảng điểm chờ duyệt hoặc chờ công bố; chưa thể gửi phiên bản mới.");
        }

        List<GradeComponent> cleanComponents = draft.components().stream()
                .map(c -> new GradeComponent(c.name().trim(),
                        c.maxScore().setScale(2, RoundingMode.HALF_UP),
                        c.weight().setScale(2, RoundingMode.HALF_UP)))
                .toList();
        GradeApprovalCalculations.validateComponents(cleanComponents);

        List<Enrollment> activeRoster = classRosterStore.listActiveRegistrations(cc.id());
        if (activeRoster.isEmpty()) {
            throw new BusinessException("Lớp học phần chưa có sinh viên đang học để gửi bảng điểm.");
        }
        Map<Long, Enrollment> rosterByStudentId = new LinkedHashMap<>();
        for (Enrollment e : activeRoster) rosterByStudentId.put(e.studentId(), e);

        if (draft.rows() == null || draft.rows().isEmpty()) {
            throw new BusinessException("Danh sách điểm sinh viên không được trống.");
        }
        Set<Long> seenStudents = new HashSet<>();
        List<StudentResultRow> resultRows = new ArrayList<>();
        for (StudentScoreInput input : draft.rows()) {
            Enrollment e = rosterByStudentId.get(input.studentId());
            if (e == null) {
                throw new BusinessException("Sinh viên #" + input.studentId() + " không nằm trong danh sách đang học của lớp " + cc.code() + ".");
            }
            if (!seenStudents.add(input.studentId())) {
                throw new BusinessException("Trùng sinh viên trong bảng điểm gửi duyệt: " + e.studentCode() + ".");
            }
            List<BigDecimal> normalizedScores = input.scores().stream()
                    .map(v -> v == null ? null : v.setScale(2, RoundingMode.HALF_UP))
                    .toList();
            BigDecimal total = GradeApprovalCalculations.computeTotalScore(cleanComponents, normalizedScores, true);
            resultRows.add(new StudentResultRow(nextResultId++, e.registrationId(), e.studentId(),
                    e.studentCode(), e.fullName(), normalizedScores, total,
                    input.comment() == null ? "" : input.comment().trim()));
        }
        if (seenStudents.size() != activeRoster.size()) {
            throw new BusinessException("Cần nhập đủ điểm cho tất cả " + activeRoster.size() + " sinh viên đang học trong lớp trước khi gửi duyệt.");
        }

        int nextVersion = sheets.values().stream()
                .filter(s -> s.classId() == cc.id())
                .mapToInt(SheetRecord::version).max().orElse(0) + 1;
        long sid = nextSheetId++;
        LocalDateTime now = LocalDateTime.now();
        String note = draft.note() == null ? "" : draft.note().trim();
        SheetRecord rec = new SheetRecord(sid, cc.id(), nextVersion, "CHO_DUYET",
                List.copyOf(cleanComponents), List.copyOf(resultRows),
                actorAccountId, now, null, null, null, null, "", note);
        sheets.put(sid, rec);
        addHistory(sid, cc.id(), nextVersion, actorAccountId, nextVersion == 1 ? "GUI_DUYET" : "GUI_LAI",
                "NHAP", "CHO_DUYET", note.isBlank() ? "Gửi bảng điểm phiên bản " + nextVersion : note, now);
        return toDetail(rec, cc);
    }

    @Override
    public synchronized GradeSheetDetail approveSheet(long actorAccountId, String actorRole, long sheetId, String note)
            throws SQLException, BusinessException {
        requireAcademicOffice(actorRole);
        SheetRecord old = findSheet(sheetId);
        if (!"CHO_DUYET".equals(old.status())) {
            throw new BusinessException("Chỉ được duyệt bảng điểm đang ở trạng thái CHO_DUYET (hiện tại: " + old.status() + ").");
        }
        GradeApprovalCalculations.validateComponents(old.components());
        for (StudentResultRow row : old.rows()) {
            if (row.totalScore() == null) {
                throw new BusinessException("Bảng điểm còn sinh viên thiếu điểm tổng kết (" + row.studentCode() + "), không thể duyệt.");
            }
        }
        LocalDateTime now = LocalDateTime.now();
        String cleanNote = note == null || note.isBlank() ? old.note() : note.trim();
        SheetRecord updated = new SheetRecord(old.id(), old.classId(), old.version(), "DA_DUYET",
                old.components(), old.rows(), old.submittedById(), old.submittedAt(),
                actorAccountId, now, null, null, "", cleanNote);
        sheets.put(sheetId, updated);
        addHistory(sheetId, old.classId(), old.version(), actorAccountId, "DUYET", "CHO_DUYET", "DA_DUYET",
                cleanNote.isBlank() ? "Phòng Đào tạo đã duyệt bảng điểm" : cleanNote, now);
        return toDetail(updated, requireClass(updated.classId()));
    }

    @Override
    public synchronized GradeSheetDetail returnSheet(long actorAccountId, String actorRole, long sheetId, String reason)
            throws SQLException, BusinessException {
        requireAcademicOffice(actorRole);
        if (reason == null || reason.isBlank()) {
            throw new BusinessException("Khi trả lại bảng điểm bắt buộc phải ghi rõ lý do.");
        }
        SheetRecord old = findSheet(sheetId);
        if (!"CHO_DUYET".equals(old.status())) {
            throw new BusinessException("Chỉ được trả lại bảng điểm đang ở trạng thái CHO_DUYET (hiện tại: " + old.status() + ").");
        }
        LocalDateTime now = LocalDateTime.now();
        String cleanReason = reason.trim();
        SheetRecord updated = new SheetRecord(old.id(), old.classId(), old.version(), "TRA_LAI",
                old.components(), old.rows(), old.submittedById(), old.submittedAt(),
                null, null, null, null, cleanReason, old.note());
        sheets.put(sheetId, updated);
        addHistory(sheetId, old.classId(), old.version(), actorAccountId, "TRA_LAI", "CHO_DUYET", "TRA_LAI", cleanReason, now);
        return toDetail(updated, requireClass(updated.classId()));
    }

    @Override
    public synchronized GradeSheetDetail publishSheet(long actorAccountId, String actorRole, long sheetId, String note)
            throws SQLException, BusinessException {
        requireAcademicOffice(actorRole);
        SheetRecord old = findSheet(sheetId);
        if (!"DA_DUYET".equals(old.status())) {
            throw new BusinessException("Chỉ được công bố bảng điểm đã ở trạng thái DA_DUYET (hiện tại: " + old.status() + ").");
        }
        LocalDateTime now = LocalDateTime.now();
        String cleanNote = note == null || note.isBlank() ? old.note() : note.trim();
        SheetRecord updated = new SheetRecord(old.id(), old.classId(), old.version(), "DA_CONG_BO",
                old.components(), old.rows(), old.submittedById(), old.submittedAt(),
                old.approvedById(), old.approvedAt(), actorAccountId, now, old.returnReason(), cleanNote);
        sheets.put(sheetId, updated);
        addHistory(sheetId, old.classId(), old.version(), actorAccountId, "CONG_BO", "DA_DUYET", "DA_CONG_BO",
                cleanNote.isBlank() ? "Công bố bảng điểm phiên bản " + old.version() : cleanNote, now);
        return toDetail(updated, requireClass(updated.classId()));
    }

    @Override
    public synchronized List<GradeHistoryEntry> listSheetHistory(long actorAccountId, String actorRole, long sheetId)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        SheetRecord rec = findSheet(sheetId);
        CourseClass cc = requireClass(rec.classId());
        if (isTeacherOnly(actorRole) && (cc.teacher() == null || cc.teacher().accountId() != actorAccountId)) {
            throw new BusinessException("Bạn không có quyền xem lịch sử bảng điểm của lớp này.");
        }
        return history.stream().filter(h -> h.sheetId() == sheetId)
                .sorted(Comparator.comparing(GradeHistoryEntry::timestamp).reversed()
                        .thenComparing(GradeHistoryEntry::id).reversed())
                .toList();
    }

    @Override
    public synchronized List<GradeHistoryEntry> listClassHistory(long actorAccountId, String actorRole, long classId)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        CourseClass cc = requireClass(classId);
        if (isTeacherOnly(actorRole) && (cc.teacher() == null || cc.teacher().accountId() != actorAccountId)) {
            throw new BusinessException("Bạn không có quyền xem lịch sử bảng điểm của lớp này.");
        }
        return history.stream().filter(h -> h.classId() == classId)
                .sorted(Comparator.comparing(GradeHistoryEntry::timestamp).reversed()
                        .thenComparing(GradeHistoryEntry::id).reversed())
                .toList();
    }

    @Override
    public synchronized List<GradeSheetDetail> listPublishedSheets(long actorAccountId, String actorRole,
                                                                   Long semesterId, Long classId)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        List<GradeSheetDetail> out = new ArrayList<>();
        for (SheetRecord rec : sheets.values()) {
            if (!"DA_CONG_BO".equals(rec.status())) continue;
            CourseClass cc = courseClassStore.find(rec.classId());
            if (cc == null) continue;
            if (isTeacherOnly(actorRole) && (cc.teacher() == null || cc.teacher().accountId() != actorAccountId)) {
                continue;
            }
            if (semesterId != null && semesterId > 0 && cc.semester().id() != semesterId) continue;
            if (classId != null && classId > 0 && cc.id() != classId) continue;
            out.add(toDetail(rec, cc));
        }
        out.sort(Comparator.comparing(d -> d.summary().publishedAt(), Comparator.nullsLast(Comparator.reverseOrder())));
        return List.copyOf(out);
    }

    @Override
    public synchronized List<StudentPublishedGrade> listStudentPublishedGrades(long studentAccountId)
            throws SQLException, BusinessException {
        Account account = workflowStore.byId(studentAccountId);
        if (account == null || !account.student()) {
            throw new BusinessException("Chỉ sinh viên mới được tra cứu kết quả cá nhân.");
        }
        // Lấy bản DA_CONG_BO phiên bản mới nhất của từng lớp
        Map<Long, SheetRecord> latestPublishedByClass = latestPublishedPerClass();
        List<StudentPublishedGrade> out = new ArrayList<>();
        for (SheetRecord rec : latestPublishedByClass.values()) {
            CourseClass cc = courseClassStore.find(rec.classId());
            if (cc == null) continue;
            for (StudentResultRow row : rec.rows()) {
                if (row.studentId() != studentAccountId) continue;
                out.add(new StudentPublishedGrade(
                        rec.id(), rec.version(), cc.id(), cc.code(),
                        cc.semester().code(), cc.semester().name(),
                        cc.course().code(), cc.course().name(), cc.course().credits(),
                        rec.components(), row.componentScores(), row.totalScore(), row.comment(),
                        rec.publishedAt(), nameOf(rec.publishedById())));
            }
        }
        out.sort(Comparator.comparing(StudentPublishedGrade::publishedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return List.copyOf(out);
    }

    @Override
    public synchronized StatisticsReport getStatistics(long actorAccountId, String actorRole,
                                                       Long semesterId, Long classId, BigDecimal passThreshold)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        Long teacherScope = isTeacherOnly(actorRole) ? actorAccountId : null;
        List<CourseClass> classes = courseClassStore.list(semesterId, null, null, null, null, teacherScope);
        if (classId != null && classId > 0) {
            classes = classes.stream().filter(c -> c.id() == classId).toList();
        }
        Map<Long, SheetRecord> latestPublishedByClass = latestPublishedPerClass();

        List<ClassStatistics> classStats = new ArrayList<>();
        Map<Long, List<BigDecimal>> scoresBySemester = new LinkedHashMap<>();
        Map<Long, int[]> countsBySemester = new LinkedHashMap<>(); // [totalClasses, publishedClasses, totalStudents, graded, ungraded]
        Map<Long, CourseClassStore.Semester> semesterMeta = new LinkedHashMap<>();

        for (CourseClass cc : classes) {
            List<Enrollment> activeRoster = classRosterStore.listActiveRegistrations(cc.id());
            int totalStudents = activeRoster.size();
            SheetRecord published = latestPublishedByClass.get(cc.id());

            Map<Long, BigDecimal> scoreByStudent = new HashMap<>();
            if (published != null) {
                for (StudentResultRow row : published.rows()) {
                    if (row.totalScore() != null) scoreByStudent.put(row.studentId(), row.totalScore());
                }
            }
            List<BigDecimal> matchedScores = new ArrayList<>();
            for (Enrollment e : activeRoster) {
                BigDecimal s = scoreByStudent.get(e.studentId());
                if (s != null) matchedScores.add(s);
            }
            ScoreDistribution dist = GradeApprovalCalculations.summarizeScores(matchedScores, passThreshold);
            int ungradedCount = totalStudents - dist.gradedCount();

            classStats.add(new ClassStatistics(
                    cc.id(), cc.code(), cc.semester().id(), cc.semester().code(), cc.semester().name(),
                    cc.course().code(), cc.course().name(), cc.teacher() == null ? "Chưa phân công" : cc.teacher().fullName(),
                    published == null ? null : published.id(),
                    published == null ? null : published.version(),
                    published == null ? null : published.publishedAt(),
                    totalStudents, dist.gradedCount(), ungradedCount,
                    dist.averageScore(), dist.minScore(), dist.maxScore(),
                    dist.excellentCount(), dist.goodCount(), dist.averageCount(), dist.weakCount(), dist.poorCount(),
                    passThreshold, dist.passedCount(), dist.failedCount(), dist.passRate()));

            long semId = cc.semester().id();
            semesterMeta.putIfAbsent(semId, cc.semester());
            int[] agg = countsBySemester.computeIfAbsent(semId, k -> new int[5]);
            agg[0] += 1;
            if (published != null) agg[1] += 1;
            agg[2] += totalStudents;
            agg[3] += dist.gradedCount();
            agg[4] += ungradedCount;
            scoresBySemester.computeIfAbsent(semId, k -> new ArrayList<>()).addAll(matchedScores);
        }

        List<SemesterStatistics> semesterStats = new ArrayList<>();
        for (var entry : semesterMeta.entrySet()) {
            long semId = entry.getKey();
            CourseClassStore.Semester sem = entry.getValue();
            int[] agg = countsBySemester.get(semId);
            ScoreDistribution dist = GradeApprovalCalculations.summarizeScores(scoresBySemester.get(semId), passThreshold);
            semesterStats.add(new SemesterStatistics(
                    semId, sem.code(), sem.name(),
                    agg[0], agg[1], agg[2], agg[3], agg[4],
                    dist.averageScore(), passThreshold, dist.passedCount(), dist.failedCount(), dist.passRate()));
        }
        return new StatisticsReport(passThreshold, List.copyOf(semesterStats), List.copyOf(classStats));
    }

    // ==================== HELPERS ====================

    private Map<Long, SheetRecord> latestPublishedPerClass() {
        Map<Long, SheetRecord> map = new LinkedHashMap<>();
        for (SheetRecord rec : sheets.values()) {
            if (!"DA_CONG_BO".equals(rec.status())) continue;
            SheetRecord prev = map.get(rec.classId());
            if (prev == null || rec.version() > prev.version()) {
                map.put(rec.classId(), rec);
            }
        }
        return map;
    }

    private GradeSheetSummary toSummary(SheetRecord rec, CourseClass cc) {
        List<BigDecimal> totals = rec.rows().stream().map(StudentResultRow::totalScore).filter(Objects::nonNull).toList();
        ScoreDistribution dist = GradeApprovalCalculations.summarizeScores(totals, null);
        return new GradeSheetSummary(
                rec.id(), cc.id(), cc.code(), cc.semester().id(), cc.semester().code(), cc.semester().name(),
                cc.course().id(), cc.course().code(), cc.course().name(), cc.course().credits(),
                cc.teacher() == null ? null : cc.teacher().accountId(),
                cc.teacher() == null ? "Chưa phân công" : cc.teacher().fullName(),
                rec.version(), rec.status(), rec.rows().size(), dist.gradedCount(), dist.averageScore(),
                rec.submittedById(), nameOf(rec.submittedById()), rec.submittedAt(),
                rec.approvedById(), nameOf(rec.approvedById()), rec.approvedAt(),
                rec.publishedById(), nameOf(rec.publishedById()), rec.publishedAt(),
                rec.returnReason(), rec.note());
    }

    private GradeSheetDetail toDetail(SheetRecord rec, CourseClass cc) {
        List<GradeHistoryEntry> sheetHistory = history.stream()
                .filter(h -> h.sheetId() == rec.id())
                .sorted(Comparator.comparing(GradeHistoryEntry::timestamp).reversed()
                        .thenComparing(GradeHistoryEntry::id).reversed())
                .toList();
        return new GradeSheetDetail(toSummary(rec, cc), rec.components(), rec.rows(), sheetHistory);
    }

    private SheetRecord findSheet(long sheetId) throws BusinessException {
        SheetRecord rec = sheets.get(sheetId);
        if (rec == null) throw new BusinessException("Không tìm thấy bảng điểm #" + sheetId + ".");
        return rec;
    }

    private CourseClass requireClass(long classId) throws SQLException, BusinessException {
        CourseClass cc = courseClassStore.find(classId);
        if (cc == null) throw new BusinessException("Không tìm thấy lớp học phần #" + classId + ".");
        return cc;
    }

    private String nameOf(Long accountId) {
        if (accountId == null) return "";
        try {
            Account a = workflowStore.byId(accountId);
            return a == null ? "" : a.name();
        } catch (SQLException e) {
            return "";
        }
    }

    private void addHistory(long sheetId, long classId, int version, long actorId, String action,
                            String oldStatus, String newStatus, String reason, LocalDateTime at) {
        history.add(new GradeHistoryEntry(nextHistoryId++, sheetId, classId, version, actorId,
                nameOf(actorId), action, oldStatus, newStatus, reason == null ? "" : reason, at));
    }

    private static void requireAcademicOffice(String role) throws BusinessException {
        if (!"NHAN_VIEN_DAO_TAO".equals(role) && !"PHO_PHONG_DAO_TAO".equals(role)) {
            throw new BusinessException("Chỉ Phòng Đào tạo mới được duyệt, trả lại hoặc công bố bảng điểm.");
        }
    }

    private static void requireStaffOrTeacher(String role) throws BusinessException {
        if (!Set.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI").contains(role)) {
            throw new BusinessException("Vai trò hiện tại không có quyền xem quản lý bảng điểm.");
        }
    }

    private static boolean isTeacherOnly(String role) {
        return "GIANG_VIEN_HUONG_DAN".equals(role);
    }
}
