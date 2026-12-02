package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.ClassRosterStore.Enrollment;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;
import vn.quanlythuctap.server.model.WorkflowStore.StudentSummary;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Validates the course-grade lifecycle from draft entry through publication. */
public final class CourseGradeService {
    public record Component(String name, BigDecimal maximum, BigDecimal weight) { }
    public record Row(long studentId, String studentCode, String fullName, List<BigDecimal> scores,
                      String attendanceStatus, String absenceReason, String comments, BigDecimal total) {
        public Row {
            scores = scores == null ? List.of() : java.util.Collections.unmodifiableList(new ArrayList<>(scores));
            attendanceStatus = normalizeAttendance(attendanceStatus);
            absenceReason = absenceReason == null ? "" : absenceReason;
            comments = comments == null ? "" : comments;
        }
    }
    public record RowDraft(long studentId, List<BigDecimal> scores, String comments,
                           String attendanceStatus, String absenceReason) { }
    public record Sheet(long classId, long revision, String status, List<Component> components,
                        List<Row> rows, String reviewComment, long updatedBy, LocalDateTime updatedAt,
                        LocalDateTime publishedAt, Sheet publishedSnapshot, String adjustmentReason) {
        public Sheet {
            components = components == null ? List.of() : List.copyOf(components);
            rows = rows == null ? List.of() : List.copyOf(rows);
            adjustmentReason = adjustmentReason == null ? "" : adjustmentReason;
        }
        public Sheet withRevision(long value) {
            return new Sheet(classId, value, status, components, rows, reviewComment, updatedBy,
                    LocalDateTime.now(), publishedAt, publishedSnapshot, adjustmentReason);
        }
    }
    public record Stats(long classId, int totalStudents, int withGrade, int withoutGrade,
                        int excusedAbsent, int passed, BigDecimal passRate, BigDecimal passingThreshold) { }
    public record ComponentScore(String name, BigDecimal score, BigDecimal maximum, BigDecimal weight) { }
    public record StudentResult(long classId, String classCode, String courseCode, String courseName,
                                String semester, String schoolYear, BigDecimal score, String comments,
                                String attendanceStatus, String absenceReason, List<ComponentScore> components,
                                LocalDateTime publishedAt) {
        public StudentResult { components = components == null ? List.of() : List.copyOf(components); }
    }

    private final CourseGradeRepository repository;
    private final CourseClassStore classes;
    private final ClassRosterStore roster;
    private final WorkflowStore workflow;

    public CourseGradeService(CourseGradeRepository repository, CourseClassStore classes,
                              ClassRosterStore roster, WorkflowStore workflow) {
        this.repository = repository;
        this.classes = classes;
        this.roster = roster;
        this.workflow = workflow;
    }

    public Sheet get(long classId) throws SQLException, BusinessException {
        CourseClass courseClass = requireClass(classId);
        Sheet saved = repository.read(classId);
        List<Component> components = saved == null ? List.of() : saved.components();
        Map<Long, Row> previous = new HashMap<>();
        if (saved != null) for (Row row : saved.rows()) previous.put(row.studentId(), row);
        List<Row> rows = new ArrayList<>();
        for (Enrollment student : roster.listActiveRegistrations(classId)) {
            Row old = previous.get(student.studentId());
            List<BigDecimal> scores = old == null || old.scores().size() != components.size()
                    ? emptyScores(components.size()) : old.scores();
            String comments = old == null ? "" : old.comments();
            rows.add(makeRow(student.studentId(), student.studentCode(), student.fullName(), scores,
                    old == null ? "CO_DIEM" : old.attendanceStatus(), old == null ? "" : old.absenceReason(),
                    comments, components));
        }
        if (saved == null) return new Sheet(courseClass.id(), 0, "NHAP", components, rows, "", 0,
                null, null, null, "");
        return new Sheet(saved.classId(), saved.revision(), saved.status(), components, rows,
                saved.reviewComment(), saved.updatedBy(), saved.updatedAt(), saved.publishedAt(),
                saved.publishedSnapshot(), saved.adjustmentReason());
    }

    public Sheet configure(long actorId, long classId, long revision, List<Component> components)
            throws SQLException, BusinessException {
        Sheet old = editable(classId);
        validateComponents(components);
        List<Row> rows = remapRows(old.rows(), old.components(), components);
        Sheet next = new Sheet(classId, old.revision(), editableDraftStatus(old.status()), List.copyOf(components), rows,
                "", actorId, LocalDateTime.now(), old.publishedAt(), old.publishedSnapshot(), old.adjustmentReason());
        return repository.save(classId, revision, next, actorId, "CAU_HINH_THANH_PHAN");
    }

    public Sheet saveDraft(long actorId, long classId, long revision, List<RowDraft> drafts)
            throws SQLException, BusinessException {
        Sheet old = editable(classId);
        if (old.components().isEmpty()) throw new BusinessException("Hãy cấu hình thành phần và trọng số trước khi nhập điểm.");
        Map<Long, RowDraft> byStudent = indexDrafts(drafts);
        Set<Long> expected = new HashSet<>();
        for (Row current : old.rows()) expected.add(current.studentId());
        if (!byStudent.keySet().equals(expected))
            throw new BusinessException("Danh sách sinh viên đã thay đổi. Tải lại bảng điểm trước khi lưu.");
        List<Row> rows = new ArrayList<>();
        for (Row current : old.rows()) {
            RowDraft draft = byStudent.get(current.studentId());
            validateScores(old.components(), draft.scores());
            String comments = draft.comments() == null ? "" : draft.comments().trim();
            if (comments.length() > 4000) throw new BusinessException("Nhận xét tối đa 4.000 ký tự.");
            String attendance = normalizeAttendance(draft.attendanceStatus());
            String absenceReason = draft.absenceReason() == null ? "" : draft.absenceReason().trim();
            if (attendance.equals("VANG_CO_PHEP")) {
                if (absenceReason.isBlank()) throw new BusinessException("Ghi lý do vắng có phép cho " + current.studentCode() + ".");
                if (absenceReason.length() > 1000) throw new BusinessException("Lý do vắng tối đa 1.000 ký tự.");
                if (draft.scores().stream().anyMatch(Objects::nonNull))
                    throw new BusinessException("Sinh viên vắng có lý do không thể đồng thời có điểm thành phần.");
            } else {
                if (!attendance.equals("CO_DIEM")) throw new BusinessException("Trạng thái điểm không hợp lệ.");
                if (!absenceReason.isBlank()) throw new BusinessException("Chỉ nhập lý do khi chọn vắng có phép.");
            }
            rows.add(makeRow(current.studentId(), current.studentCode(), current.fullName(), draft.scores(),
                    attendance, absenceReason, comments, old.components()));
        }
        Sheet next = new Sheet(classId, old.revision(), editableDraftStatus(old.status()), old.components(), rows, "", actorId,
                LocalDateTime.now(), old.publishedAt(), old.publishedSnapshot(), old.adjustmentReason());
        return repository.save(classId, revision, next, actorId, "LUU_NHAP");
    }

    public Sheet submit(long actorId, long classId, long revision) throws SQLException, BusinessException {
        Sheet old = get(classId);
        if (!editableStatus(old.status())) throw new BusinessException("Chỉ bảng điểm nháp hoặc được trả lại mới được gửi duyệt.");
        if (old.components().isEmpty()) throw new BusinessException("Chưa cấu hình thành phần đánh giá.");
        validateComponents(old.components());
        for (Row row : old.rows()) {
            if (row.attendanceStatus().equals("VANG_CO_PHEP")) {
                if (row.absenceReason().isBlank()) throw new BusinessException("Thiếu lý do vắng có phép: " + row.studentCode());
            } else if (row.total() == null) {
                throw new BusinessException("Còn sinh viên chưa đủ điểm. Ô trống không phải là điểm 0: " + row.studentCode());
            }
        }
        String nextStatus = isAdjustmentStatus(old.status()) ? "CHO_DUYET_DIEU_CHINH" : "CHO_DUYET";
        Sheet next = new Sheet(classId, old.revision(), nextStatus, old.components(), old.rows(), "",
                actorId, LocalDateTime.now(), old.publishedAt(), old.publishedSnapshot(), old.adjustmentReason());
        return repository.save(classId, revision, next, actorId, "GUI_DUYET");
    }

    public List<Sheet> pending() throws SQLException {
        return repository.list().stream().filter(s -> Set.of("CHO_DUYET", "DA_DUYET", "CHO_DUYET_DIEU_CHINH",
                        "DA_DUYET_DIEU_CHINH").contains(s.status()))
                .toList();
    }

    public Sheet decide(long actorId, long classId, long revision, boolean approve, String reason)
            throws SQLException, BusinessException {
        Sheet old = get(classId);
        boolean adjustment = old.status().equals("CHO_DUYET_DIEU_CHINH");
        if (!old.status().equals("CHO_DUYET") && !adjustment)
            throw new BusinessException("Bảng điểm không còn ở trạng thái chờ duyệt.");
        String cleanReason = reason == null ? "" : reason.trim();
        if (!approve && cleanReason.isBlank()) throw new BusinessException("Nhập lý do trả lại bảng điểm.");
        if (cleanReason.length() > 4000) throw new BusinessException("Lý do tối đa 4.000 ký tự.");
        String nextStatus = approve ? (adjustment ? "DA_DUYET_DIEU_CHINH" : "DA_DUYET")
                : (adjustment ? "TRA_LAI_DIEU_CHINH" : "TRA_LAI");
        Sheet next = new Sheet(classId, old.revision(), nextStatus,
                old.components(), old.rows(), cleanReason, actorId, LocalDateTime.now(), old.publishedAt(),
                old.publishedSnapshot(), old.adjustmentReason());
        return repository.save(classId, revision, next, actorId, approve ? "DUYET" : "TRA_LAI");
    }

    public Sheet publish(long actorId, long classId, long revision) throws SQLException, BusinessException {
        Sheet old = get(classId);
        boolean adjustment = old.status().equals("DA_DUYET_DIEU_CHINH");
        if (!old.status().equals("DA_DUYET") && !adjustment)
            throw new BusinessException("Chỉ bảng điểm đã duyệt mới được công bố.");
        Sheet next = new Sheet(classId, old.revision(), "DA_CONG_BO", old.components(), old.rows(),
                old.reviewComment(), actorId, LocalDateTime.now(), LocalDateTime.now(), null,
                adjustment ? old.adjustmentReason() : "");
        return repository.save(classId, revision, next, actorId, "CONG_BO");
    }

    public Sheet requestAdjustment(long actorId, long classId, long revision, String reason)
            throws SQLException, BusinessException {
        Sheet old = get(classId);
        if (!old.status().equals("DA_CONG_BO"))
            throw new BusinessException("Chỉ bảng điểm đã công bố mới được đề nghị điều chỉnh.");
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.isBlank()) throw new BusinessException("Nhập lý do đề nghị điều chỉnh.");
        if (cleanReason.length() > 4000) throw new BusinessException("Lý do đề nghị tối đa 4.000 ký tự.");
        Sheet next = new Sheet(classId, old.revision(), "DIEU_CHINH_NHAP", old.components(), old.rows(), "",
                actorId, LocalDateTime.now(), old.publishedAt(), old, cleanReason);
        return repository.save(classId, revision, next, actorId, "DE_NGHI_DIEU_CHINH");
    }

    public Stats stats(long classId, BigDecimal threshold) throws SQLException, BusinessException {
        Sheet sheet = get(classId);
        if (threshold != null && (threshold.scale() > 2 || threshold.signum() < 0
                || threshold.compareTo(BigDecimal.TEN) > 0))
            throw new BusinessException("Ngưỡng đạt phải nằm trong khoảng 0 đến 10.");
        int withGrade = (int) sheet.rows().stream().filter(row -> row.total() != null).count();
        int excusedAbsent = (int) sheet.rows().stream().filter(row -> row.attendanceStatus().equals("VANG_CO_PHEP")).count();
        int withoutGrade = sheet.rows().size() - withGrade - excusedAbsent;
        int passed = threshold == null ? 0 : (int) sheet.rows().stream()
                .filter(row -> row.total() != null && row.total().compareTo(threshold) >= 0).count();
        BigDecimal rate = threshold == null || withGrade == 0 ? null
                : BigDecimal.valueOf(passed * 100L).divide(BigDecimal.valueOf(withGrade), 2, RoundingMode.HALF_UP);
        return new Stats(classId, sheet.rows().size(), withGrade, withoutGrade, excusedAbsent, passed, rate, threshold);
    }

    public List<CourseGradeRepository.History> history(long classId) throws SQLException {
        return repository.history(classId);
    }

    public List<StudentResult> publishedFor(long studentAccountId) throws SQLException {
        long studentId = workflow.listStudents(0).stream().filter(s -> s.accountId() == studentAccountId)
                .mapToLong(StudentSummary::studentId).findFirst().orElse(-1);
        if (studentId <= 0) return List.of();
        List<StudentResult> results = new ArrayList<>();
        for (Sheet current : repository.list()) {
            Sheet stored = current.status().equals("DA_CONG_BO") ? current : current.publishedSnapshot();
            if (stored == null || !stored.status().equals("DA_CONG_BO")) continue;
            Row row = stored.rows().stream().filter(r -> r.studentId() == studentId).findFirst().orElse(null);
            if (row == null || (row.total() == null && !row.attendanceStatus().equals("VANG_CO_PHEP"))) continue;
            CourseClass courseClass = classes.find(stored.classId());
            if (courseClass == null) continue;
            List<ComponentScore> components = new ArrayList<>();
            for (int index = 0; index < stored.components().size(); index++) {
                Component component = stored.components().get(index);
                BigDecimal score = index < row.scores().size() ? row.scores().get(index) : null;
                components.add(new ComponentScore(component.name(), score, component.maximum(), component.weight()));
            }
            results.add(new StudentResult(courseClass.id(), courseClass.code(), courseClass.course().code(),
                    courseClass.course().name(), courseClass.semester().name(), courseClass.semester().schoolYear(),
                    row.total(), row.comments(), row.attendanceStatus(), row.absenceReason(), components, stored.publishedAt()));
        }
        results.sort((a, b) -> Objects.compare(b.publishedAt(), a.publishedAt(),
                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
        return List.copyOf(results);
    }

    private Sheet editable(long classId) throws SQLException, BusinessException {
        Sheet sheet = get(classId);
        if (!editableStatus(sheet.status())) throw new BusinessException("Bảng điểm đã gửi duyệt hoặc công bố, không thể sửa.");
        return sheet;
    }

    private CourseClass requireClass(long classId) throws SQLException, BusinessException {
        if (classId <= 0) throw new BusinessException("Mã lớp học phần không hợp lệ.");
        CourseClass courseClass = classes.find(classId);
        if (courseClass == null) throw new BusinessException("Không tìm thấy lớp học phần.");
        return courseClass;
    }

    private static boolean editableStatus(String status) {
        return status.equals("NHAP") || status.equals("TRA_LAI")
                || status.equals("DIEU_CHINH_NHAP") || status.equals("TRA_LAI_DIEU_CHINH");
    }

    private static boolean isAdjustmentStatus(String status) {
        return status.equals("DIEU_CHINH_NHAP") || status.equals("TRA_LAI_DIEU_CHINH");
    }

    private static String editableDraftStatus(String status) {
        return isAdjustmentStatus(status) ? status : "NHAP";
    }

    private static String normalizeAttendance(String status) {
        return status == null || status.isBlank() ? "CO_DIEM" : status;
    }

    private static Map<Long, RowDraft> indexDrafts(List<RowDraft> drafts) throws BusinessException {
        if (drafts == null) throw new BusinessException("Thiếu danh sách điểm sinh viên.");
        Map<Long, RowDraft> result = new HashMap<>();
        for (RowDraft row : drafts) {
            if (row == null || row.studentId() <= 0 || result.putIfAbsent(row.studentId(), row) != null)
                throw new BusinessException("Danh sách điểm có sinh viên không hợp lệ hoặc bị lặp.");
        }
        return result;
    }

    private static void validateComponents(List<Component> components) throws BusinessException {
        if (components == null || components.isEmpty() || components.size() > 20)
            throw new BusinessException("Cần từ 1 đến 20 thành phần đánh giá.");
        BigDecimal total = BigDecimal.ZERO;
        Set<String> names = new HashSet<>();
        for (Component component : components) {
            if (component == null || component.name() == null || component.name().isBlank()
                    || component.name().trim().length() > 100 || component.maximum() == null
                    || component.maximum().signum() <= 0 || component.maximum().compareTo(BigDecimal.TEN) > 0
                    || component.maximum().scale() > 2 || component.weight() == null
                    || component.weight().signum() <= 0 || component.weight().compareTo(new BigDecimal("100")) > 0
                    || component.weight().scale() > 2)
                throw new BusinessException("Tên thành phần, điểm tối đa hoặc trọng số không hợp lệ.");
            if (!names.add(component.name().trim().toLowerCase(java.util.Locale.ROOT)))
                throw new BusinessException("Tên thành phần đánh giá không được trùng.");
            total = total.add(component.weight());
        }
        if (total.compareTo(new BigDecimal("100")) != 0)
            throw new BusinessException("Tổng trọng số phải bằng 100%.");
    }

    private static void validateScores(List<Component> components, List<BigDecimal> scores) throws BusinessException {
        if (scores == null || scores.size() != components.size())
            throw new BusinessException("Số điểm thành phần không khớp cấu hình.");
        for (int i = 0; i < scores.size(); i++) {
            BigDecimal score = scores.get(i);
            if (score != null && (score.scale() > 2 || score.signum() < 0
                    || score.compareTo(components.get(i).maximum()) > 0))
                throw new BusinessException("Điểm thành phần phải từ 0 đến điểm tối đa đã cấu hình.");
        }
    }

    private static List<BigDecimal> emptyScores(int count) {
        return new ArrayList<>(java.util.Collections.nCopies(count, null));
    }

    private static List<Row> remapRows(List<Row> rows, List<Component> oldComponents,
                                       List<Component> nextComponents) throws BusinessException {
        Map<String, Integer> oldByName = new HashMap<>();
        for (int index = 0; index < oldComponents.size(); index++)
            oldByName.put(oldComponents.get(index).name().trim().toLowerCase(java.util.Locale.ROOT), index);
        int[] sourceIndex = new int[nextComponents.size()];
        java.util.Arrays.fill(sourceIndex, -1);
        Set<Integer> used = new HashSet<>();
        for (int index = 0; index < nextComponents.size(); index++) {
            Integer named = oldByName.get(nextComponents.get(index).name().trim().toLowerCase(java.util.Locale.ROOT));
            if (named != null && !used.contains(named)) sourceIndex[index] = named;
            else if (index < oldComponents.size() && !used.contains(index)) sourceIndex[index] = index;
            if (sourceIndex[index] >= 0) used.add(sourceIndex[index]);
        }
        List<Row> result = new ArrayList<>();
        for (Row row : rows) {
            List<BigDecimal> scores = emptyScores(nextComponents.size());
            for (int index = 0; index < nextComponents.size(); index++) {
                int source = sourceIndex[index];
                if (source < 0 || source >= row.scores().size()) continue;
                BigDecimal score = row.scores().get(source);
                if (score != null && score.compareTo(nextComponents.get(index).maximum()) > 0)
                    throw new BusinessException("Điểm " + row.studentCode() + " ở thành phần “"
                            + nextComponents.get(index).name() + "” vượt thang mới. Hãy sửa điểm trước khi giảm điểm tối đa.");
                scores.set(index, score);
            }
            result.add(makeRow(row.studentId(), row.studentCode(), row.fullName(), scores,
                    row.attendanceStatus(), row.absenceReason(), row.comments(), nextComponents));
        }
        return List.copyOf(result);
    }

    private static Row makeRow(long id, String code, String name, List<BigDecimal> scores,
                               String attendanceStatus, String absenceReason, String comments,
                               List<Component> components) {
        BigDecimal total = null;
        if ("CO_DIEM".equals(normalizeAttendance(attendanceStatus))
                && scores != null && scores.size() == components.size() && !components.isEmpty()
                && scores.stream().noneMatch(Objects::isNull)) {
            BigDecimal weighted = BigDecimal.ZERO;
            for (int i = 0; i < scores.size(); i++) {
                Component c = components.get(i);
                weighted = weighted.add(scores.get(i).multiply(c.weight())
                        .divide(c.maximum(), 20, RoundingMode.HALF_UP));
            }
            total = weighted.divide(BigDecimal.TEN, 2, RoundingMode.HALF_UP);
        }
        return new Row(id, code, name, scores == null ? List.of() : scores,
                attendanceStatus, absenceReason, comments, total);
    }
}
