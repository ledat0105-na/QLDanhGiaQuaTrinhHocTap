package vn.quanlythuctap.server.theodoi;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;

/** Hợp đồng lưu trữ riêng cho phân hệ Theo dõi & Đánh giá (TD-01, TD-02, TD-03 - Trương Văn Trà). */
public interface TrackingStore {
    record TrackingDossier(
            long dossierId, long roundId, String roundName, long studentId, long studentAccountId,
            String studentCode, String studentName, Long organisationId, String organisationName,
            String position, String dossierStatus, LocalDate actualStartDate, LocalDate actualEndDate,
            LocalDate roundStartDate, LocalDate roundEndDate, Long outlineId, String outlineStatus,
            int totalSchedules, int completedSchedules, int overdueSchedules,
            int totalLogEntries, int distinctPresentDays, int pendingLogCount,
            int openIncidentCount, int inProgressIncidentCount, int resolvedIncidentCount,
            boolean hasCommentSheet, boolean hasScoreSheet,
            String resultStatus, BigDecimal finalScore, String conclusion,
            List<String> alerts) {}

    record ProgressReport(
            int totalDossiers, int inProgressCount, int completedCount,
            int overdueDossierCount, int openIncidentDossierCount,
            int readyForResultCount, int recordedResultCount,
            List<TrackingDossier> items) {}

    record ScheduleItem(
            long id, long dossierId, long outlineId, LocalDate startDate, LocalDate endDate,
            String task, String expectedDeliverable, String status, boolean overdue) {}

    record ScheduleDraft(LocalDate startDate, LocalDate endDate, String task, String expectedDeliverable, String status) {}

    record LogItem(
            long id, long dossierId, long scheduleId, String scheduleTask, LocalDate date,
            String content, String result, String attendanceStatus,
            LocalDateTime checkIn, LocalDateTime checkOut, String evidence, String comment,
            Long confirmedById, String confirmedByName, LocalDateTime confirmedAt) {}

    record LogDraft(
            long scheduleId, LocalDate date, String content, String result,
            LocalDateTime checkIn, LocalDateTime checkOut, String evidence) {}

    record DailyAttendance(LocalDate date, int entryCount, String effectiveStatus, List<String> tasks) {}

    record AttendanceSummary(
            int totalEntries, int totalDistinctDays, int presentDays, int excusedDays,
            int unexcusedDays, int pendingDays, List<DailyAttendance> dailyBreakdown) {}

    record DossierLogsView(List<LogItem> logs, AttendanceSummary attendance) {}

    record IncidentItem(
            long id, long dossierId, long reporterId, String reporterName,
            Long assigneeId, String assigneeName, String eventType, String content,
            String resolution, String status, LocalDateTime recordedAt) {}

    record IncidentDraft(String eventType, String content, Long assigneeAccountId, String resolution) {}

    record IncidentUpdate(Long assigneeAccountId, String resolution, String status) {}

    record HistoryItem(
            long id, Long dossierId, Long roundId, long actorId, String actorName,
            String step, String action, String oldStatus, String newStatus,
            String reason, LocalDateTime timestamp) {}

    record RubricCriterion(
            long id, long roundId, String name, BigDecimal maxScore, BigDecimal weight, int order) {}

    record RubricCriterionDraft(String name, BigDecimal maxScore, BigDecimal weight, int order) {}

    record ScoreLine(
            long criterionId, String criterionName, BigDecimal maxScore, BigDecimal weight,
            BigDecimal score, String comment) {}

    record ScoreLineDraft(long criterionId, BigDecimal score, String comment) {}

    record EvaluationSheet(
            long id, long dossierId, long evaluatorId, String evaluatorName,
            String sheetType, String generalComment, LocalDateTime submittedAt, String status,
            BigDecimal computedScore, List<ScoreLine> scores) {}

    record EvaluationBundle(
            long dossierId, long roundId, List<RubricCriterion> criteria, BigDecimal totalWeight,
            List<EvaluationSheet> commentSheets, List<EvaluationSheet> scoreSheets,
            InternshipResult result) {}

    record InternshipResult(
            long id, long dossierId, BigDecimal finalScore, String conclusion,
            Long unitConfirmedById, String unitConfirmedByName, LocalDateTime unitConfirmedAt,
            Long facultyApprovedById, String facultyApprovedByName, LocalDateTime facultyApprovedAt,
            Long academicRecordedById, String academicRecordedByName, LocalDateTime academicRecordedAt,
            String status) {}

    record AssigneeOption(long accountId, String fullName, String role) {}

    ProgressReport getProgressReport(long actorAccountId, Long roundId) throws SQLException, BusinessException;
    List<AssigneeOption> listTrackingAssignees(long actorAccountId, long dossierId) throws SQLException, BusinessException;

    List<ScheduleItem> listSchedules(long actorAccountId, long dossierId) throws SQLException, BusinessException;
    ScheduleItem createSchedule(long actorAccountId, long dossierId, ScheduleDraft draft)
            throws SQLException, BusinessException;
    ScheduleItem updateSchedule(long actorAccountId, long scheduleId, ScheduleDraft draft)
            throws SQLException, BusinessException;

    DossierLogsView listLogsAndAttendance(long actorAccountId, long dossierId) throws SQLException, BusinessException;
    LogItem createLog(long actorAccountId, long dossierId, LogDraft draft) throws SQLException, BusinessException;
    LogItem updateLog(long actorAccountId, long logId, LogDraft draft) throws SQLException, BusinessException;
    LogItem confirmLog(long actorAccountId, long logId, String attendanceStatus, String comment)
            throws SQLException, BusinessException;

    List<IncidentItem> listIncidents(long actorAccountId, long dossierId) throws SQLException, BusinessException;
    IncidentItem createIncident(long actorAccountId, long dossierId, IncidentDraft draft)
            throws SQLException, BusinessException;
    IncidentItem updateIncident(long actorAccountId, long incidentId, IncidentUpdate update)
            throws SQLException, BusinessException;
    List<HistoryItem> listDossierHistory(long actorAccountId, long dossierId) throws SQLException, BusinessException;

    List<RubricCriterion> listRubricCriteria(long actorAccountId, long roundId) throws SQLException, BusinessException;
    List<RubricCriterion> saveRubricCriteria(long actorAccountId, long roundId, List<RubricCriterionDraft> criteria)
            throws SQLException, BusinessException;

    EvaluationBundle getEvaluationBundle(long actorAccountId, long dossierId) throws SQLException, BusinessException;
    EvaluationSheet saveCommentSheet(long actorAccountId, long dossierId, String generalComment, boolean submit)
            throws SQLException, BusinessException;
    EvaluationSheet saveScoreSheet(long actorAccountId, long dossierId, String generalComment,
                                   boolean submit, List<ScoreLineDraft> scores)
            throws SQLException, BusinessException;

    InternshipResult unitConfirmResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException;
    void facultyReviewResult(long actorAccountId, long dossierId, String comment)
            throws SQLException, BusinessException;
    InternshipResult facultyApproveResult(long actorAccountId, long dossierId, boolean approve, String reason)
            throws SQLException, BusinessException;
    InternshipResult academicRecordResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException;
}
