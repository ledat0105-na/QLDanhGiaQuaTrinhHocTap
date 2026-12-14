package vn.quanlythuctap.server.theodoi;

import java.math.BigDecimal;
import vn.quanlythuctap.server.model.WorkflowIntegrity;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.InternshipStore.Account;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowPipeline;
import vn.quanlythuctap.server.model.WorkflowFlow;

/** Kho dữ liệu mẫu trong bộ nhớ riêng cho phân hệ Theo dõi & Đánh giá (không sửa DemoStore chung). */
final class DemoTrackingDao implements TrackingStore {
    private record DossierRecord(long id, long roundId, String roundName, long studentAccountId,
                                 String studentCode, String studentName, Long orgId, String orgName,
                                 String position, String status, LocalDate actualStart, LocalDate actualEnd,
                                 LocalDate roundStart, LocalDate roundEnd, long outlineId, String outlineStatus) {}
    private record ScheduleRecord(long id, long dossierId, long outlineId, LocalDate startDate, LocalDate endDate,
                                  String task, String expectedDeliverable, String status) {}
    private record LogRecord(long id, long dossierId, long scheduleId, LocalDate date, String content, String result,
                             String attendanceStatus, LocalDateTime checkIn, LocalDateTime checkOut,
                             String evidence, String comment, Long confirmedById, LocalDateTime confirmedAt) {}
    private record IncidentRecord(long id, long dossierId, long reporterId, Long assigneeId, String eventType,
                                  String content, String resolution, String status, LocalDateTime recordedAt) {}
    private record EvaluationRecord(long id, long dossierId, long evaluatorId, String sheetType,
                                    String generalComment, LocalDateTime submittedAt, String status,
                                    List<ScoreLineDraft> rawScores) {}
    private record ResultRecord(long id, long dossierId, BigDecimal finalScore, String conclusion,
                                Long unitConfirmedById, LocalDateTime unitConfirmedAt,
                                Long facultyApprovedById, LocalDateTime facultyApprovedAt,
                                Long academicRecordedById, LocalDateTime academicRecordedAt, String status) {}

    private final WorkflowStore baseStore;
    private final Map<Long, DossierRecord> dossiers = new LinkedHashMap<>();
    private final Map<Long, Set<Long>> assigneesByDossier = new HashMap<>();
    private final Map<Long,Long> facultyByDossier=new HashMap<>();
    private final ArrayList<ScheduleRecord> schedules = new ArrayList<>();
    private final ArrayList<LogRecord> logs = new ArrayList<>();
    private final ArrayList<IncidentRecord> incidents = new ArrayList<>();
    private final Map<Long, List<RubricCriterion>> criteriaByRound = new HashMap<>();
    private final ArrayList<EvaluationRecord> evaluations = new ArrayList<>();
    private final Map<Long, ResultRecord> resultsByDossier = new HashMap<>();
    private final Map<Long, LocalDateTime> facultyReviewAt = new HashMap<>();
    private final ArrayList<HistoryItem> histories = new ArrayList<>();

    private long nextScheduleId = 200;
    private long nextLogId = 200;
    private long nextIncidentId = 200;
    private long nextCriterionId = 200;
    private long nextEvaluationId = 200;
    private long nextResultId = 200;
    private long nextHistoryId = 200;

    DemoTrackingDao(WorkflowStore baseStore) {
        this.baseStore = baseStore;
        LocalDate now = LocalDate.now();
        LocalDate rStart = now.minusDays(15);
        LocalDate rEnd = now.plusMonths(4);

        criteriaByRound.put(1L, new ArrayList<>(List.of(
                new RubricCriterion(101, 1, "Thái độ, kỷ luật và chuyên cần", new BigDecimal("10.00"), new BigDecimal("20.00"), 1),
                new RubricCriterion(102, 1, "Kỹ năng chuyên môn và tiếp thu", new BigDecimal("10.00"), new BigDecimal("30.00"), 2),
                new RubricCriterion(103, 1, "Chất lượng sản phẩm thực tập", new BigDecimal("10.00"), new BigDecimal("30.00"), 3),
                new RubricCriterion(104, 1, "Báo cáo và trình bày kết quả", new BigDecimal("10.00"), new BigDecimal("20.00"), 4)
        )));

    }

    @Override
    public synchronized ProgressReport getProgressReport(long actorAccountId, Long roundId)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        LocalDate today = LocalDate.now();
        List<TrackingDossier> items = new ArrayList<>();
        int inProgress = 0, completed = 0, overdueDossiers = 0, openIncidentDossiers = 0,
                readyForResult = 0, recordedResult = 0;

        for (DossierRecord d : dossiers.values()) {
            if (!canViewDossier(actor, d)) continue;
            if (roundId != null && roundId > 0 && d.roundId() != roundId) continue;

            List<ScheduleRecord> dSchedules = schedules.stream().filter(s -> s.dossierId() == d.id()).toList();
            int totalSch = dSchedules.size();
            int compSch = (int) dSchedules.stream().filter(s -> "HOAN_THANH".equals(s.status())).count();
            int overdueSch = (int) dSchedules.stream().filter(s -> TrackingCalculations.isOverdue(s.endDate(), s.status(), today)).count();

            List<LogItem> dLogs = mapLogs(d.id());
            AttendanceSummary att = TrackingCalculations.summarizeAttendance(dLogs);

            List<IncidentRecord> dInc = incidents.stream().filter(i -> i.dossierId() == d.id()).toList();
            int openInc = (int) dInc.stream().filter(i -> "MO".equals(i.status())).count();
            int inProgInc = (int) dInc.stream().filter(i -> "DANG_XU_LY".equals(i.status())).count();
            int resInc = (int) dInc.stream().filter(i -> "DA_XU_LY".equals(i.status())).count();

            boolean hasComment = latestSubmittedSheet(d.id(), "NHAN_XET") != null;
            boolean hasScore = latestSubmittedSheet(d.id(), "CHAM_DIEM") != null;
            ResultRecord res = resultsByDossier.get(d.id());
            String resStatus = res == null ? "" : res.status();

            List<String> alerts = TrackingCalculations.buildAlerts(
                    d.status(), totalSch, overdueSch, att.totalEntries(), att.pendingDays(),
                    att.unexcusedDays(), openInc, inProgInc, hasComment, hasScore, resStatus);

            items.add(new TrackingDossier(
                    d.id(), d.roundId(), d.roundName(), d.studentAccountId(), d.studentAccountId(),
                    d.studentCode(), d.studentName(), d.orgId(), d.orgName(), d.position(), d.status(),
                    d.actualStart(), d.actualEnd(), d.roundStart(), d.roundEnd(),
                    d.outlineId(), d.outlineStatus(), totalSch, compSch, overdueSch,
                    att.totalEntries(), att.presentDays(), att.pendingDays(),
                    openInc, inProgInc, resInc, hasComment, hasScore,
                    resStatus, res == null ? null : res.finalScore(), res == null ? "" : res.conclusion(), alerts));

            if ("DANG_THUC_TAP".equals(d.status())) inProgress++;
            if ("HOAN_THANH".equals(d.status())) completed++;
            if (overdueSch > 0) overdueDossiers++;
            if (openInc + inProgInc > 0) openIncidentDossiers++;
            if (hasComment && hasScore && res == null) readyForResult++;
            if ("DA_GHI_NHAN".equals(resStatus)) recordedResult++;
        }
        return new ProgressReport(items.size(), inProgress, completed, overdueDossiers,
                openIncidentDossiers, readyForResult, recordedResult, List.copyOf(items));
    }

    @Override
    public synchronized List<AssigneeOption> listTrackingAssignees(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanView(actor, d);
        List<AssigneeOption> options = new ArrayList<>();
        for (long id : new long[]{11, 12, 13, 14, 15}) {
            Account a = baseStore.byId(id);
            if (a != null && !a.student()) options.add(new AssigneeOption(a.id(), a.name(), a.role()));
        }
        return List.copyOf(options);
    }

    @Override
    public synchronized List<ScheduleItem> listSchedules(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanView(actor, d);
        LocalDate today = LocalDate.now();
        return schedules.stream().filter(s -> s.dossierId() == dossierId)
                .sorted(Comparator.comparing(ScheduleRecord::startDate).thenComparingLong(ScheduleRecord::id))
                .map(s -> new ScheduleItem(s.id(), s.dossierId(), s.outlineId(), s.startDate(), s.endDate(),
                        s.task(), s.expectedDeliverable(), s.status(),
                        TrackingCalculations.isOverdue(s.endDate(), s.status(), today)))
                .toList();
    }

    @Override
    public synchronized ScheduleItem createSchedule(long actorAccountId, long dossierId, ScheduleDraft draft)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanManageSchedule(actor, d);
        WorkflowIntegrity.editable(baseStore,null,d.id());
        if (!"DA_XAC_NHAN".equals(d.outlineStatus())) {
            throw new BusinessException("Hồ sơ chưa có đề cương được xác nhận để lập lịch biểu.");
        }
        validateScheduleWindow(d, draft.startDate(), draft.endDate());
        String status = draft.status() == null || draft.status().isBlank() ? "DU_KIEN" : draft.status();
        if (!TrackingCalculations.VALID_SCHEDULE_STATUS.contains(status)) {
            throw new BusinessException("Trạng thái mốc lịch không hợp lệ.");
        }
        ScheduleRecord rec = new ScheduleRecord(nextScheduleId++, dossierId, d.outlineId(),
                draft.startDate(), draft.endDate(), draft.task(), draft.expectedDeliverable(), status);
        schedules.add(rec);
        recordHistory(dossierId, d.roundId(), actorAccountId, "LICH_BIEU", "TAO_LICH_BIEU", "", status, rec.task());
        return new ScheduleItem(rec.id(), rec.dossierId(), rec.outlineId(), rec.startDate(), rec.endDate(),
                rec.task(), rec.expectedDeliverable(), rec.status(),
                TrackingCalculations.isOverdue(rec.endDate(), rec.status(), LocalDate.now()));
    }

    @Override
    public synchronized ScheduleItem updateSchedule(long actorAccountId, long scheduleId, ScheduleDraft draft)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        for (int i = 0; i < schedules.size(); i++) {
            ScheduleRecord old = schedules.get(i);
            if (old.id() != scheduleId) continue;
            DossierRecord d = findDossier(old.dossierId());
            requireCanManageSchedule(actor, d);
            validateScheduleWindow(d, draft.startDate(), draft.endDate());
            String status = draft.status() == null || draft.status().isBlank() ? old.status() : draft.status();
            if (!TrackingCalculations.VALID_SCHEDULE_STATUS.contains(status)) {
                throw new BusinessException("Trạng thái mốc lịch không hợp lệ.");
            }
            ScheduleRecord updated = new ScheduleRecord(old.id(), old.dossierId(), old.outlineId(),
                    draft.startDate(), draft.endDate(), draft.task(), draft.expectedDeliverable(), status);
            schedules.set(i, updated);
            recordHistory(old.dossierId(), d.roundId(), actorAccountId, "LICH_BIEU",
                    "CAP_NHAT_LICH_BIEU", old.status(), status, updated.task());
            return new ScheduleItem(updated.id(), updated.dossierId(), updated.outlineId(), updated.startDate(),
                    updated.endDate(), updated.task(), updated.expectedDeliverable(), updated.status(),
                    TrackingCalculations.isOverdue(updated.endDate(), updated.status(), LocalDate.now()));
        }
        throw new BusinessException("Không tìm thấy mốc lịch biểu.");
    }

    @Override
    public synchronized DossierLogsView listLogsAndAttendance(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanView(actor, d);
        List<LogItem> items = mapLogs(dossierId);
        return new DossierLogsView(items, TrackingCalculations.summarizeAttendance(items));
    }

    @Override
    public synchronized LogItem createLog(long actorAccountId, long dossierId, LogDraft draft)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        WorkflowIntegrity.editable(baseStore,null,d.id());
        if (!actor.student() || d.studentAccountId() != actor.id()) {
            throw new BusinessException("Chỉ sinh viên sở hữu hồ sơ mới được ghi nhật ký thực tập.");
        }
        ScheduleRecord schedule = findSchedule(draft.scheduleId());
        if (schedule.dossierId() != dossierId) {
            throw new BusinessException("Mục lịch biểu không thuộc hồ sơ này.");
        }
        validateLogDates(schedule, draft);
        boolean duplicate = logs.stream().anyMatch(l -> l.scheduleId() == draft.scheduleId() && l.date().equals(draft.date()));
        if (duplicate) {
            throw new BusinessException("Đã có nhật ký cho mục lịch này trong ngày " + draft.date() + ". Hãy chỉnh sửa bản ghi hiện có.");
        }
        LogRecord rec = new LogRecord(nextLogId++, dossierId, draft.scheduleId(), draft.date(),
                draft.content(), draft.result(), "CHO_XAC_NHAN", draft.checkIn(), draft.checkOut(),
                draft.evidence(), "", null, null);
        logs.add(rec);
        recordHistory(dossierId, d.roundId(), actorAccountId, "NHAT_KY", "GHI_NHAT_KY",
                "", "CHO_XAC_NHAN", "Ngày " + draft.date());
        return mapLog(rec);
    }

    @Override
    public synchronized LogItem updateLog(long actorAccountId, long logId, LogDraft draft)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        for (int i = 0; i < logs.size(); i++) {
            LogRecord old = logs.get(i);
            if (old.id() != logId) continue;
            DossierRecord d = findDossier(old.dossierId());
        WorkflowIntegrity.editable(baseStore,null,d.id());
            if (!actor.student() || d.studentAccountId() != actor.id()) {
                throw new BusinessException("Sinh viên khác không được chỉnh sửa nhật ký này.");
            }
            if (!"CHO_XAC_NHAN".equals(old.attendanceStatus())) {
                throw new BusinessException("Nhật ký đã được xác nhận, không thể tự chỉnh sửa.");
            }
            ScheduleRecord schedule = findSchedule(old.scheduleId());
            validateLogDates(schedule, new LogDraft(old.scheduleId(), old.date(), draft.content(), draft.result(),
                    draft.checkIn(), draft.checkOut(), draft.evidence()));
            LogRecord updated = new LogRecord(old.id(), old.dossierId(), old.scheduleId(), old.date(),
                    draft.content(), draft.result(), old.attendanceStatus(), draft.checkIn(), draft.checkOut(),
                    draft.evidence(), old.comment(), old.confirmedById(), old.confirmedAt());
            logs.set(i, updated);
            recordHistory(old.dossierId(), d.roundId(), actorAccountId, "NHAT_KY", "CAP_NHAT_NHAT_KY",
                    old.attendanceStatus(), updated.attendanceStatus(), "Ngày " + old.date());
            return mapLog(updated);
        }
        throw new BusinessException("Không tìm thấy bản ghi nhật ký.");
    }

    @Override
    public synchronized LogItem confirmLog(long actorAccountId, long logId, String attendanceStatus, String comment)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        if (!TrackingCalculations.VALID_CONFIRM_ATTENDANCE.contains(attendanceStatus)) {
            throw new BusinessException("Trạng thái chuyên cần xác nhận phải là CO_MAT, VANG_CO_PHEP hoặc VANG_KHONG_PHEP.");
        }
        for (int i = 0; i < logs.size(); i++) {
            LogRecord old = logs.get(i);
            if (old.id() != logId) continue;
            DossierRecord d = findDossier(old.dossierId());
        WorkflowIntegrity.editable(baseStore,null,d.id());
            if (!isAssignedSupervisor(actor, d.id())) {
                throw new BusinessException("Chỉ người được phân công phụ trách hồ sơ mới được xác nhận nhật ký.");
            }
            LogRecord updated = new LogRecord(old.id(), old.dossierId(), old.scheduleId(), old.date(),
                    old.content(), old.result(), attendanceStatus, old.checkIn(), old.checkOut(),
                    old.evidence(), comment, actorAccountId, LocalDateTime.now());
            logs.set(i, updated);
            recordHistory(old.dossierId(), d.roundId(), actorAccountId, "NHAT_KY", "XAC_NHAN_NHAT_KY",
                    old.attendanceStatus(), attendanceStatus, comment);
            return mapLog(updated);
        }
        throw new BusinessException("Không tìm thấy bản ghi nhật ký.");
    }

    @Override
    public synchronized List<IncidentItem> listIncidents(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanView(actor, d);
        return incidents.stream().filter(i -> i.dossierId() == dossierId)
                .sorted(Comparator.comparing(IncidentRecord::recordedAt).reversed().thenComparingLong(IncidentRecord::id).reversed())
                .map(this::mapIncident).toList();
    }

    @Override
    public synchronized IncidentItem createIncident(long actorAccountId, long dossierId, IncidentDraft draft)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanView(actor, d);
        if (!TrackingCalculations.VALID_INCIDENT_TYPE.contains(draft.eventType())) {
            throw new BusinessException("Loại sự kiện phải là GIAM_SAT hoặc SU_CO.");
        }
        if (draft.assigneeAccountId() != null) {
            Account assignee = baseStore.byId(draft.assigneeAccountId());
            if (assignee == null || assignee.student()) {
                throw new BusinessException("Người được giao xử lý không hợp lệ.");
            }
        }
        String status = draft.assigneeAccountId() != null ? "DANG_XU_LY" : "MO";
        IncidentRecord rec = new IncidentRecord(nextIncidentId++, dossierId, actorAccountId,
                draft.assigneeAccountId(), draft.eventType(), draft.content(),
                draft.resolution() == null ? "" : draft.resolution(), status, LocalDateTime.now());
        incidents.add(rec);
        recordHistory(dossierId, d.roundId(), actorAccountId, "GIAM_SAT_SU_CO", "GHI_NHAN_" + draft.eventType(),
                "", status, draft.content());
        return mapIncident(rec);
    }

    @Override
    public synchronized IncidentItem updateIncident(long actorAccountId, long incidentId, IncidentUpdate update)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        if (actor.student()) {
            throw new BusinessException("Sinh viên không có quyền cập nhật trạng thái xử lý sự cố.");
        }
        if (!TrackingCalculations.VALID_INCIDENT_STATUS.contains(update.status())) {
            throw new BusinessException("Trạng thái sự cố phải là MO, DANG_XU_LY hoặc DA_XU_LY.");
        }
        for (int i = 0; i < incidents.size(); i++) {
            IncidentRecord old = incidents.get(i);
            if (old.id() != incidentId) continue;
            DossierRecord d = findDossier(old.dossierId());
            requireCanView(actor, d);
            String resolution = update.resolution() == null ? old.resolution() : update.resolution();
            if ("DA_XU_LY".equals(update.status()) && resolution.isBlank()) {
                throw new BusinessException("Không thể đóng sự cố khi chưa ghi hướng xử lý.");
            }
            Long assigneeId = update.assigneeAccountId() != null ? update.assigneeAccountId() : old.assigneeId();
            if (assigneeId != null) {
                Account assignee = baseStore.byId(assigneeId);
                if (assignee == null || assignee.student()) {
                    throw new BusinessException("Người được giao xử lý không hợp lệ.");
                }
            }
            IncidentRecord updated = new IncidentRecord(old.id(), old.dossierId(), old.reporterId(), assigneeId,
                    old.eventType(), old.content(), resolution, update.status(), old.recordedAt());
            incidents.set(i, updated);
            recordHistory(old.dossierId(), d.roundId(), actorAccountId, "GIAM_SAT_SU_CO",
                    "CAP_NHAT_SU_CO", old.status(), updated.status(), resolution);
            return mapIncident(updated);
        }
        throw new BusinessException("Không tìm thấy phản ánh hoặc sự cố.");
    }

    @Override
    public synchronized List<HistoryItem> listDossierHistory(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanView(actor, d);
        return histories.stream().filter(h -> h.dossierId() != null && h.dossierId() == dossierId)
                .sorted(Comparator.comparing(HistoryItem::timestamp).reversed().thenComparingLong(HistoryItem::id).reversed())
                .toList();
    }

    @Override
    public synchronized List<RubricCriterion> listRubricCriteria(long actorAccountId, long roundId)
            throws SQLException, BusinessException {
        requireAccount(actorAccountId);
        return List.copyOf(criteriaByRound.getOrDefault(roundId, List.of()));
    }

    @Override
    public synchronized List<RubricCriterion> saveRubricCriteria(long actorAccountId, long roundId,
                                                                 List<RubricCriterionDraft> criteria)
            throws SQLException, BusinessException {
        requireRole(actorAccountId, "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
        var round = baseStore.listPlanRounds(actorAccountId).stream()
                .filter(r -> r.id() == roundId).findFirst()
                .orElseThrow(() -> new BusinessException("Không có quyền cấu hình tiêu chí cho đợt thực tập này."));
        baseStore.requireFacultyScope(actorAccountId, round.departmentId());
        boolean usedInScores = evaluations.stream()
                .filter(e -> "CHAM_DIEM".equals(e.sheetType()) && dossiers.get(e.dossierId()).roundId() == roundId)
                .anyMatch(e -> !e.rawScores().isEmpty());
        if (usedInScores) {
            throw new BusinessException("Bộ tiêu chí của đợt đã được dùng chấm điểm, không thể ghi đè.");
        }
        List<RubricCriterion> saved = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        int idx = 1;
        for (RubricCriterionDraft item : criteria) {
            BigDecimal maxScore = item.maxScore().setScale(2, RoundingMode.HALF_UP);
            BigDecimal weight = item.weight().setScale(2, RoundingMode.HALF_UP);
            sum = sum.add(weight);
            saved.add(new RubricCriterion(nextCriterionId++, roundId, item.name(), maxScore, weight,
                    item.order() > 0 ? item.order() : idx));
            idx++;
        }
        if (sum.compareTo(TrackingCalculations.HUNDRED) != 0) {
            throw new BusinessException("Tổng trọng số các tiêu chí phải bằng đúng 100% (hiện tại: " + sum + "%).");
        }
        criteriaByRound.put(roundId, saved);
        recordHistory(null, roundId, actorAccountId, "DANH_GIA", "CAU_HINH_TIEU_CHI", "", "HIEU_LUC",
                "Cấu hình " + saved.size() + " tiêu chí");
        return List.copyOf(saved);
    }

    @Override
    public synchronized EvaluationBundle getEvaluationBundle(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanView(actor, d);
        List<RubricCriterion> criteria = List.copyOf(criteriaByRound.getOrDefault(d.roundId(), List.of()));
        List<EvaluationSheet> commentSheets = new ArrayList<>();
        List<EvaluationSheet> scoreSheets = new ArrayList<>();
        for (EvaluationRecord rec : evaluations) {
            if (rec.dossierId() != dossierId) continue;
            EvaluationSheet sheet = mapEvaluation(rec, criteria);
            if ("NHAN_XET".equals(rec.sheetType())) commentSheets.add(sheet);
            else scoreSheets.add(sheet);
        }
        ResultRecord result = resultsByDossier.get(dossierId);
        return new EvaluationBundle(dossierId, d.roundId(), criteria, TrackingCalculations.totalWeight(criteria),
                List.copyOf(commentSheets), List.copyOf(scoreSheets), result == null ? null : mapResult(result));
    }

    @Override
    public synchronized EvaluationSheet saveCommentSheet(long actorAccountId, long dossierId,
                                                         String generalComment, boolean submit)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanEvaluate(actor, d);
        ensureResultEditable(dossierId);
        String status = submit ? "DA_NOP" : "NHAP";
        EvaluationRecord rec = new EvaluationRecord(nextEvaluationId++, dossierId, actorAccountId, "NHAN_XET",
                generalComment, LocalDateTime.now(), status, List.of());
        evaluations.removeIf(e -> e.dossierId() == dossierId && "NHAN_XET".equals(e.sheetType())
                && e.evaluatorId() == actorAccountId && !"DA_XAC_NHAN".equals(e.status()));
        evaluations.add(rec);
        recordHistory(dossierId, d.roundId(), actorAccountId, "DANH_GIA", "LAP_PHIEU_NHAN_XET",
                "", status, generalComment);
        return mapEvaluation(rec, List.of());
    }

    @Override
    public synchronized EvaluationSheet saveScoreSheet(long actorAccountId, long dossierId,
                                                       String generalComment, boolean submit,
                                                       List<ScoreLineDraft> scores)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanEvaluate(actor, d);
        ensureResultEditable(dossierId);
        List<RubricCriterion> criteria = criteriaByRound.getOrDefault(d.roundId(), List.of());
        if (criteria.isEmpty()) {
            throw new BusinessException("Đợt thực tập chưa cấu hình bộ tiêu chí chấm điểm.");
        }
        Map<Long, RubricCriterion> byIdMap = new LinkedHashMap<>();
        for (RubricCriterion c : criteria) byIdMap.put(c.id(), c);

        Set<Long> seen = new HashSet<>();
        for (ScoreLineDraft line : scores) {
            RubricCriterion c = byIdMap.get(line.criterionId());
            if (c == null) {
                throw new BusinessException("Tiêu chí chấm điểm không thuộc đợt thực tập của hồ sơ.");
            }
            if (!seen.add(line.criterionId())) {
                throw new BusinessException("Trùng tiêu chí chấm điểm trong cùng phiếu.");
            }
            if (line.score() == null || line.score().compareTo(BigDecimal.ZERO) < 0
                    || line.score().compareTo(c.maxScore()) > 0) {
                throw new BusinessException("Điểm của tiêu chí '" + c.name() + "' phải nằm trong khoảng 0 đến " + c.maxScore() + ".");
            }
        }
        if (submit) {
            if (TrackingCalculations.totalWeight(criteria).compareTo(TrackingCalculations.HUNDRED) != 0) {
                throw new BusinessException("Tổng trọng số tiêu chí của đợt chưa bằng 100%, không thể nộp phiếu điểm.");
            }
            if (seen.size() != criteria.size()) {
                throw new BusinessException("Cần chấm đủ tất cả " + criteria.size() + " tiêu chí trước khi nộp phiếu điểm.");
            }
        }
        String status = submit ? "DA_NOP" : "NHAP";
        EvaluationRecord rec = new EvaluationRecord(nextEvaluationId++, dossierId, actorAccountId, "CHAM_DIEM",
                generalComment, LocalDateTime.now(), status, List.copyOf(scores));
        evaluations.removeIf(e -> e.dossierId() == dossierId && "CHAM_DIEM".equals(e.sheetType())
                && e.evaluatorId() == actorAccountId && !"DA_XAC_NHAN".equals(e.status()));
        evaluations.add(rec);
        EvaluationSheet sheet = mapEvaluation(rec, criteria);
        recordHistory(dossierId, d.roundId(), actorAccountId, "DANH_GIA", "LAP_PHIEU_DIEM",
                "", status, "Điểm quy đổi: " + sheet.computedScore());
        return sheet;
    }

    @Override
    public synchronized InternshipResult unitConfirmResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException {
        Account actor = requireAccount(actorAccountId);
        DossierRecord d = findDossier(dossierId);
        requireCanUnitConfirm(actor, d);
        var summary=baseStore.pipeline().read(WorkflowPipeline.dossier(dossierId));if(summary.get("managerSummary").isBlank())throw new BusinessException("Người quản lý phải tổng hợp đánh giá trước khi đơn vị xác nhận.");
        vn.quanlythuctap.server.model.WorkflowEvidence.require(baseStore,null,WorkflowPipeline.dossier(dossierId),note);
        if(!d.outlineStatus().equals("DA_XAC_NHAN"))throw new BusinessException("Đề cương chưa đủ chữ ký.");
        var schedule=schedules.stream().filter(s->s.dossierId()==dossierId&&!s.status().equals("HUY")).toList();
        if(schedule.isEmpty()||schedule.stream().anyMatch(s->!s.status().equals("HOAN_THANH")))throw new BusinessException("Lịch biểu phải hoàn thành trước khi đơn vị xác nhận kết quả.");
        var entries=logs.stream().filter(l->l.dossierId()==dossierId).toList();if(entries.isEmpty()||entries.stream().anyMatch(l->l.confirmedById()==null))throw new BusinessException("Nhật ký phải được xác nhận đầy đủ trước khi đơn vị xác nhận kết quả.");
        EvaluationRecord commentSheet = latestSubmittedSheet(dossierId, "NHAN_XET");
        EvaluationRecord scoreSheet = latestSubmittedSheet(dossierId, "CHAM_DIEM");
        if (commentSheet == null || scoreSheet == null) {
            throw new BusinessException("Cần đủ cả Phiếu nhận xét và Phiếu chấm điểm đã nộp trước khi đơn vị xác nhận hoàn thành.");
        }
        List<RubricCriterion> criteria = criteriaByRound.getOrDefault(d.roundId(), List.of());
        if (scoreSheet.rawScores().size() != criteria.size()
                || TrackingCalculations.totalWeight(criteria).compareTo(TrackingCalculations.HUNDRED) != 0) {
            throw new BusinessException("Phiếu chấm điểm chưa đầy đủ tiêu chí hợp lệ của đợt.");
        }
        BigDecimal finalScore = mapEvaluation(scoreSheet, criteria).computedScore();
        String conclusion = TrackingCalculations.conclusion(finalScore);

        ResultRecord existing = resultsByDossier.get(dossierId);
        if (existing != null && ("CHO_GHI_NHAN".equals(existing.status()) || "DA_GHI_NHAN".equals(existing.status()))) {
            throw new BusinessException("Kết quả đã qua bước duyệt Khoa hoặc đã ghi nhận, không thể xác nhận lại tại đơn vị.");
        }
        markSheetConfirmed(commentSheet.id());
        markSheetConfirmed(scoreSheet.id());

        String oldStatus = existing == null ? "" : existing.status();
        facultyReviewAt.remove(dossierId);
        long resId = existing == null ? nextResultId++ : existing.id();
        ResultRecord saved = new ResultRecord(resId, dossierId, finalScore, conclusion,
                actorAccountId, LocalDateTime.now(), null, null, null, null, "CHO_PHE_DUYET_KHOA");
        resultsByDossier.put(dossierId, saved);
        var process=baseStore.pipeline().read(WorkflowPipeline.dossier(dossierId));
        baseStore.pipeline().save(null,WorkflowPipeline.dossier(dossierId),WorkflowFlow.move(baseStore,process,actorAccountId,"DON_VI_XAC_NHAN","GIAO_VU",facultyByDossier.getOrDefault(dossierId,1L),null,note,"",Map.of("confirmation",java.util.UUID.randomUUID().toString(),"finalChecklistFor","","specialistFinalFor","","stage","GIAO_VU_KIEM_TRA_CUOI_KY")));
        recordHistory(dossierId, d.roundId(), actorAccountId, "KET_QUA", "DON_VI_XAC_NHAN",
                oldStatus, "CHO_PHE_DUYET_KHOA", note == null ? "" : note);
        return mapResult(saved);
    }

    @Override
    public synchronized void facultyReviewResult(long actorAccountId, long dossierId, String comment)
            throws SQLException, BusinessException {
        requireRole(actorAccountId, "PHO_KHOA");
        DossierRecord d = findDossier(dossierId);
        ResultRecord existing = resultsByDossier.get(dossierId);
        if (existing == null || !"CHO_PHE_DUYET_KHOA".equals(existing.status())) {
            throw new BusinessException("Chỉ rà soát chuyên môn khi kết quả đang chờ Khoa phê duyệt.");
        }
        baseStore.requireFacultyScope(actorAccountId,facultyByDossier.getOrDefault(dossierId,1L));
        var process=baseStore.pipeline().read(WorkflowPipeline.dossier(dossierId));
        WorkflowIntegrity.finalSnapshot(baseStore,dossierId,process);
        if(process.get("confirmation").isBlank()||!process.get("confirmation").equals(process.get("finalChecklistFor")))throw new BusinessException("Giáo vụ phải xác nhận đủ checklist hồ sơ cuối kỳ của lần xác nhận đơn vị hiện tại.");
        facultyReviewAt.put(dossierId, LocalDateTime.now());
        baseStore.pipeline().save(null,WorkflowPipeline.dossier(dossierId),WorkflowFlow.move(baseStore,process,actorAccountId,"PHO_KHOA_THAM_DINH_KET_QUA","TRUONG_KHOA",facultyByDossier.getOrDefault(dossierId,1L),null,comment,"",Map.of("specialistFinalFor",process.get("confirmation"),"stage","CHO_KHOA_PHE_DUYET_KET_QUA")));
        recordHistory(dossierId, d.roundId(), actorAccountId, "KET_QUA", "RA_SOAT_CHUYEN_MON",
                existing.status(), existing.status(), comment);
    }

    @Override
    public synchronized InternshipResult facultyApproveResult(long actorAccountId, long dossierId,
                                                              boolean approve, String reason)
            throws SQLException, BusinessException {
        requireRole(actorAccountId, "TRUONG_KHOA");
        DossierRecord d = findDossier(dossierId);
        ResultRecord existing = resultsByDossier.get(dossierId);
        if (existing == null || existing.unitConfirmedById() == null || !"CHO_PHE_DUYET_KHOA".equals(existing.status())) {
            throw new BusinessException("Chỉ được phê duyệt sau khi đơn vị thực tập đã xác nhận hoàn thành.");
        }
        LocalDateTime reviewedAt = facultyReviewAt.get(dossierId);
        if (reviewedAt == null || existing.unitConfirmedAt() == null
                || reviewedAt.isBefore(existing.unitConfirmedAt())) {
            throw new BusinessException("Phó khoa phải rà soát chuyên môn sau khi đơn vị xác nhận trước khi Trưởng khoa phê duyệt.");
        }
        String nextStatus = approve ? "CHO_GHI_NHAN" : "TRA_LAI";
        baseStore.requireFacultyScope(actorAccountId,facultyByDossier.getOrDefault(dossierId,1L));
        var process=baseStore.pipeline().read(WorkflowPipeline.dossier(dossierId));
        WorkflowIntegrity.finalSnapshot(baseStore,dossierId,process);
        if(process.get("confirmation").isBlank()||!process.get("confirmation").equals(process.get("specialistFinalFor")))throw new BusinessException("Bộ hồ sơ cuối kỳ chưa được Giáo vụ kiểm tra và Phó khoa thẩm định theo lần xác nhận hiện tại.");
        ResultRecord saved = new ResultRecord(existing.id(), dossierId, existing.finalScore(), existing.conclusion(),
                existing.unitConfirmedById(), existing.unitConfirmedAt(),
                approve ? actorAccountId : null, approve ? LocalDateTime.now() : null,
                null, null, nextStatus);
        resultsByDossier.put(dossierId, saved);
        recordHistory(dossierId, d.roundId(), actorAccountId, "KET_QUA",
                approve ? "KHOA_PHE_DUYET" : "KHOA_TRA_LAI", existing.status(), nextStatus, reason == null ? "" : reason);
        baseStore.pipeline().save(null,WorkflowPipeline.dossier(dossierId),WorkflowFlow.move(baseStore,process,actorAccountId,approve?"KHOA_PHE_DUYET_KET_QUA":"KHOA_TRA_LAI_KET_QUA",approve?"NHAN_VIEN_DAO_TAO":"GIAO_VU",approve?null:facultyByDossier.getOrDefault(dossierId,1L),null,reason,"",Map.of("stage",approve?"CHO_DAO_TAO_GHI_NHAN":"GIAO_VU_KIEM_TRA_CUOI_KY","managerSummary",approve?process.get("managerSummary"):"","confirmation",approve?process.get("confirmation"):"","finalChecklistFor",approve?process.get("finalChecklistFor"):"","specialistFinalFor",approve?process.get("specialistFinalFor"):"")));
        return mapResult(saved);
    }

    @Override
    public synchronized InternshipResult academicRecordResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException {
        requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
        DossierRecord d = findDossier(dossierId);
        ResultRecord existing = resultsByDossier.get(dossierId);
        if (existing == null || existing.unitConfirmedById() == null
                || existing.facultyApprovedById() == null || !"CHO_GHI_NHAN".equals(existing.status())) {
            throw new BusinessException("Không thể ghi nhận kết quả học vụ khi chưa có xác nhận đơn vị và phê duyệt của Khoa.");
        }
        ResultRecord saved = new ResultRecord(existing.id(), dossierId, existing.finalScore(), existing.conclusion(),
                existing.unitConfirmedById(), existing.unitConfirmedAt(),
                existing.facultyApprovedById(), existing.facultyApprovedAt(),
                actorAccountId, LocalDateTime.now(), "DA_GHI_NHAN");
        resultsByDossier.put(dossierId, saved);
        dossiers.put(dossierId, new DossierRecord(d.id(), d.roundId(), d.roundName(), d.studentAccountId(),
                d.studentCode(), d.studentName(), d.orgId(), d.orgName(), d.position(), "HOAN_THANH",
                d.actualStart(), d.actualEnd(), d.roundStart(), d.roundEnd(), d.outlineId(), d.outlineStatus()));
        recordHistory(dossierId, d.roundId(), actorAccountId, "KET_QUA", "DAO_TAO_GHI_NHAN",
                "CHO_GHI_NHAN", "DA_GHI_NHAN", note == null ? "" : note);
        var process=baseStore.pipeline().read(WorkflowPipeline.dossier(dossierId));
        baseStore.pipeline().save(null,WorkflowPipeline.dossier(dossierId),WorkflowFlow.move(baseStore,process,actorAccountId,"DAO_TAO_GHI_NHAN","SINH_VIEN",null,d.studentAccountId(),note,"",Map.of("stage","DA_CONG_NHAN")));
        if(baseStore instanceof vn.quanlythuctap.server.model.DemoStore demo)demo.recordOfficialResult(dossierId,d.studentAccountId(),d.roundId(),saved.finalScore(),saved.conclusion(),note);
        return mapResult(saved);
    }

    // ==================== HELPERS ====================

    private boolean canViewDossier(Account account,DossierRecord dossier) {
        if(account==null)return false;
        try{return baseStore.listWorkflowDossiers(account.id()).stream().anyMatch(d->d.id()==dossier.id());}catch(SQLException e){return false;}
    }

    private boolean isAssignedSupervisor(Account account, long dossierId) {
        return account != null && assigneesByDossier.getOrDefault(dossierId, Set.of()).contains(account.id());
    }

    private void requireCanView(Account actor, DossierRecord d) throws BusinessException {
        if (!canViewDossier(actor, d)) {
            throw new BusinessException("Bạn không có quyền truy cập hồ sơ này.");
        }
    }

    private void requireCanManageSchedule(Account actor, DossierRecord d) throws BusinessException {
        requireCanView(actor,d);requireActivePractice(d);
        String r = actor.role();
        if (r.equals("QUAN_TRI") || r.equals("DON_VI_THUC_TAP")) return;
        if ((r.equals("NGUOI_QUAN_LY_THUC_TAP") || r.equals("NGUOI_HUONG_DAN") || r.equals("GIANG_VIEN_HUONG_DAN"))
                && isAssignedSupervisor(actor, d.id())) return;
        throw new BusinessException("Chỉ người quản lý thực tập hoặc người hướng dẫn được phân công mới được lập lịch biểu.");
    }

    private void requireCanEvaluate(Account actor, DossierRecord d) throws BusinessException {
        requireCanView(actor,d);requireActivePractice(d);
        String r = actor.role();
        if (r.equals("QUAN_TRI") || r.equals("DON_VI_THUC_TAP")) return;
        if ((r.equals("NGUOI_HUONG_DAN") || r.equals("NGUOI_QUAN_LY_THUC_TAP") || r.equals("GIANG_VIEN_HUONG_DAN"))
                && isAssignedSupervisor(actor, d.id())) return;
        throw new BusinessException("Chỉ người được phân công đánh giá thuộc đơn vị/hồ sơ mới được lập phiếu.");
    }

    private void requireCanUnitConfirm(Account actor, DossierRecord d) throws BusinessException {
        requireCanView(actor,d);requireActivePractice(d);
        String r = actor.role();
        if (r.equals("DON_VI_THUC_TAP")) return;
        throw new BusinessException("Chỉ đại diện có thẩm quyền của đơn vị thực tập mới được xác nhận hoàn thành.");
    }

    private void ensureResultEditable(long dossierId) throws BusinessException {
        ResultRecord res = resultsByDossier.get(dossierId);
        if (res != null && !"TRA_LAI".equals(res.status())) {
            throw new BusinessException("Hồ sơ đã được Khoa phê duyệt kết quả, không thể sửa phiếu đánh giá.");
        }
    }

    private void validateScheduleWindow(DossierRecord d, LocalDate start, LocalDate end) throws BusinessException {
        if (end.isBefore(start)) throw new BusinessException("Ngày kết thúc không được trước ngày bắt đầu.");
        LocalDate minDate = d.actualStart() != null ? d.actualStart() : d.roundStart();
        LocalDate maxDate = d.actualEnd() != null ? d.actualEnd() : d.roundEnd();
        if (start.isBefore(minDate) || end.isAfter(maxDate)) {
            throw new BusinessException("Mốc lịch biểu phải nằm trong thời gian thực tập (" + minDate + " đến " + maxDate + ").");
        }
    }

    private void validateLogDates(ScheduleRecord schedule, LogDraft draft) throws BusinessException {
        if (draft.date().isBefore(schedule.startDate()) || draft.date().isAfter(schedule.endDate())) {
            throw new BusinessException("Ngày nhật ký phải nằm trong khoảng thời gian của mục lịch ("
                    + schedule.startDate() + " đến " + schedule.endDate() + ").");
        }
        if (draft.checkIn() != null && draft.checkOut() != null && draft.checkOut().isBefore(draft.checkIn())) {
            throw new BusinessException("Giờ ra không được trước giờ vào.");
        }
    }

    private Account requireAccount(long accountId) throws SQLException, BusinessException {
        syncDossiers();
        Account a = baseStore.byId(accountId);
        if (a == null) throw new BusinessException("Tài khoản không hợp lệ.");
        return a;
    }

    private void requireRole(long accountId, String... roles) throws SQLException, BusinessException {
        Account a = requireAccount(accountId);
        for (String role : roles) if (role.equals(a.role())) return;
        throw new BusinessException("Bạn không có quyền thực hiện thao tác này.");
    }

    private DossierRecord findDossier(long dossierId) throws BusinessException {
        DossierRecord d = dossiers.get(dossierId);
        if (d == null) throw new BusinessException("Không tìm thấy hồ sơ.");
        return d;
    }

    private ScheduleRecord findSchedule(long scheduleId) throws BusinessException {
        return schedules.stream().filter(s -> s.id() == scheduleId).findFirst()
                .orElseThrow(() -> new BusinessException("Không tìm thấy mục lịch biểu."));
    }

    private List<LogItem> mapLogs(long dossierId) {
        return logs.stream().filter(l -> l.dossierId() == dossierId)
                .sorted(Comparator.comparing(LogRecord::date).reversed().thenComparingLong(LogRecord::id).reversed())
                .map(this::mapLog).toList();
    }

    private LogItem mapLog(LogRecord rec) {
        String task = schedules.stream().filter(s -> s.id() == rec.scheduleId())
                .map(ScheduleRecord::task).findFirst().orElse("");
        return new LogItem(rec.id(), rec.dossierId(), rec.scheduleId(), task, rec.date(),
                rec.content(), rec.result(), rec.attendanceStatus(), rec.checkIn(), rec.checkOut(),
                rec.evidence(), rec.comment(), rec.confirmedById(), nameOf(rec.confirmedById()), rec.confirmedAt());
    }

    private IncidentItem mapIncident(IncidentRecord rec) {
        return new IncidentItem(rec.id(), rec.dossierId(), rec.reporterId(), nameOf(rec.reporterId()),
                rec.assigneeId(), nameOf(rec.assigneeId()), rec.eventType(), rec.content(),
                rec.resolution(), rec.status(), rec.recordedAt());
    }

    private EvaluationSheet mapEvaluation(EvaluationRecord rec, List<RubricCriterion> criteria) {
        if ("NHAN_XET".equals(rec.sheetType())) {
            return new EvaluationSheet(rec.id(), rec.dossierId(), rec.evaluatorId(), nameOf(rec.evaluatorId()),
                    rec.sheetType(), rec.generalComment(), rec.submittedAt(), rec.status(), null, List.of());
        }
        Map<Long, RubricCriterion> byIdMap = new LinkedHashMap<>();
        for (RubricCriterion c : criteria) byIdMap.put(c.id(), c);
        List<ScoreLine> lines = new ArrayList<>();
        for (ScoreLineDraft line : rec.rawScores()) {
            RubricCriterion c = byIdMap.get(line.criterionId());
            if (c != null) {
                lines.add(new ScoreLine(c.id(), c.name(), c.maxScore(), c.weight(),
                        line.score().setScale(2, RoundingMode.HALF_UP), line.comment() == null ? "" : line.comment()));
            }
        }
        return new EvaluationSheet(rec.id(), rec.dossierId(), rec.evaluatorId(), nameOf(rec.evaluatorId()),
                rec.sheetType(), rec.generalComment(), rec.submittedAt(), rec.status(),
                TrackingCalculations.computeWeightedScore(lines), List.copyOf(lines));
    }

    private InternshipResult mapResult(ResultRecord rec) {
        return new InternshipResult(rec.id(), rec.dossierId(), rec.finalScore(), rec.conclusion(),
                rec.unitConfirmedById(), nameOf(rec.unitConfirmedById()), rec.unitConfirmedAt(),
                rec.facultyApprovedById(), nameOf(rec.facultyApprovedById()), rec.facultyApprovedAt(),
                rec.academicRecordedById(), nameOf(rec.academicRecordedById()), rec.academicRecordedAt(),
                rec.status());
    }

    private String nameOf(Long accountId) {
        if (accountId == null) return "";
        try {
            Account a = baseStore.byId(accountId);
            return a == null ? "" : a.name();
        } catch (SQLException e) {
            return "";
        }
    }

    private EvaluationRecord latestSubmittedSheet(long dossierId, String type) {
        EvaluationRecord latest = null;
        for (EvaluationRecord rec : evaluations) {
            if (rec.dossierId() == dossierId && type.equals(rec.sheetType())
                    && ("DA_NOP".equals(rec.status()) || "DA_XAC_NHAN".equals(rec.status()))) {
                latest = rec;
            }
        }
        return latest;
    }

    private void markSheetConfirmed(long evaluationId) {
        for (int i = 0; i < evaluations.size(); i++) {
            EvaluationRecord old = evaluations.get(i);
            if (old.id() == evaluationId) {
                evaluations.set(i, new EvaluationRecord(old.id(), old.dossierId(), old.evaluatorId(), old.sheetType(),
                        old.generalComment(), old.submittedAt(), "DA_XAC_NHAN", old.rawScores()));
                return;
            }
        }
    }

    private void recordHistory(Long dossierId, Long roundId, long actorId, String step, String action,
                               String oldStatus, String newStatus, String reason) {
        histories.add(new HistoryItem(nextHistoryId++, dossierId, roundId, actorId, nameOf(actorId),
                step, action, oldStatus, newStatus, reason == null ? "" : reason, LocalDateTime.now()));
    }
    private void syncDossiers()throws SQLException {
        long admin=baseStore.listManagedAccounts().stream().filter(a->a.role().equals("QUAN_TRI")&&a.status().equals("HOAT_DONG")).mapToLong(a->a.id()).findFirst().orElseThrow();
        var rounds=baseStore.listPlanRounds(admin);
        for(var d:baseStore.listWorkflowDossiers(admin)) {
            var round=rounds.stream().filter(r->r.id()==d.roundId()).findFirst().orElse(null);if(round==null)continue;
            var outline=baseStore.documents().read(d.id()).stream().filter(v->v.type().equals("DE_CUONG")).max(java.util.Comparator.comparingInt(v->v.revision()));
            var state=baseStore.pipeline().read(WorkflowPipeline.dossier(d.id()));
            LocalDate start=state.get("hostStart").isBlank()?round.startDate():LocalDate.parse(state.get("hostStart")),end=state.get("hostEnd").isBlank()?round.endDate():LocalDate.parse(state.get("hostEnd"));
            dossiers.put(d.id(),new DossierRecord(d.id(),d.roundId(),d.roundName(),d.studentAccountId(),d.studentCode(),d.studentName(),d.organisationId(),d.organisationName(),d.position(),d.status(),start,end,round.startDate(),round.endDate(),d.id(),outline.isPresent()&&outline.get().status().equals("DA_KY")?"DA_XAC_NHAN":"CHUA_XAC_NHAN"));
            facultyByDossier.put(d.id(),round.departmentId());var assigned=new HashSet<Long>();if(d.advisorAccountId()!=null)assigned.add(d.advisorAccountId());
            for(String key:List.of("hostManager","hostInstructor"))if(!state.get(key).isBlank())assigned.add(Long.parseLong(state.get(key)));assigneesByDossier.put(d.id(),assigned);
        }
    }
    private static void requireActivePractice(DossierRecord dossier)throws BusinessException {
        if(!dossier.status().equals("DANG_THUC_TAP"))throw new BusinessException("Hồ sơ phải được đơn vị tiếp nhận trước khi ghi nhận quá trình và đánh giá.");
    }
}
