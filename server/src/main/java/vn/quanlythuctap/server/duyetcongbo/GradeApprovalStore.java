package vn.quanlythuctap.server.duyetcongbo;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;

/** Hợp đồng lưu trữ cho phân hệ Duyệt và Công bố bảng điểm (TRA-01, TRA-02, TRA-03 - Trương Văn Trà). */
public interface GradeApprovalStore {
    record GradeComponent(String name, BigDecimal maxScore, BigDecimal weight) {}

    record StudentScoreInput(long studentId, List<BigDecimal> scores, String comment) {}

    record StudentResultRow(
            long resultId, long registrationId, long studentId, String studentCode, String fullName,
            List<BigDecimal> componentScores, BigDecimal totalScore, String comment) {}

    record GradeSheetSummary(
            long id, long classId, String classCode, long semesterId, String semesterCode, String semesterName,
            long courseId, String courseCode, String courseName, int credits,
            Long teacherAccountId, String teacherName,
            int version, String status, int studentCount, int gradedCount, BigDecimal averageScore,
            long submittedById, String submittedByName, LocalDateTime submittedAt,
            Long approvedById, String approvedByName, LocalDateTime approvedAt,
            Long publishedById, String publishedByName, LocalDateTime publishedAt,
            String returnReason, String note) {}

    record GradeHistoryEntry(
            long id, long sheetId, long classId, int version, long actorId, String actorName,
            String action, String oldStatus, String newStatus, String reason, LocalDateTime timestamp) {}

    record GradeSheetDetail(
            GradeSheetSummary summary,
            List<GradeComponent> components,
            List<StudentResultRow> rows,
            List<GradeHistoryEntry> history) {}

    record SubmitSheetDraft(
            long classId,
            List<GradeComponent> components,
            List<StudentScoreInput> rows,
            String note) {}

    record StudentPublishedGrade(
            long sheetId, int version, long classId, String classCode,
            String semesterCode, String semesterName, String courseCode, String courseName, int credits,
            List<GradeComponent> components, List<BigDecimal> componentScores,
            BigDecimal totalScore, String comment, LocalDateTime publishedAt, String publishedByName) {}

    record ClassStatistics(
            long classId, String classCode, long semesterId, String semesterCode, String semesterName,
            String courseCode, String courseName, String teacherName,
            Long publishedSheetId, Integer publishedVersion, LocalDateTime publishedAt,
            int totalStudents, int gradedCount, int ungradedCount,
            BigDecimal averageScore, BigDecimal minScore, BigDecimal maxScore,
            int excellentCount, int goodCount, int averageCount, int weakCount, int poorCount,
            BigDecimal passThreshold, Integer passedCount, Integer failedCount, BigDecimal passRate) {}

    record SemesterStatistics(
            long semesterId, String semesterCode, String semesterName,
            int totalClasses, int publishedClasses,
            int totalStudents, int gradedCount, int ungradedCount,
            BigDecimal averageScore,
            BigDecimal passThreshold, Integer passedCount, Integer failedCount, BigDecimal passRate) {}

    record StatisticsReport(
            BigDecimal passThreshold,
            List<SemesterStatistics> semesters,
            List<ClassStatistics> classes) {}

    List<GradeSheetSummary> listSheets(long actorAccountId, String actorRole, String status,
                                       Long semesterId, Long classId) throws SQLException, BusinessException;

    GradeSheetDetail getSheetDetail(long actorAccountId, String actorRole, long sheetId)
            throws SQLException, BusinessException;

    GradeSheetDetail submitForApproval(long actorAccountId, String actorRole, SubmitSheetDraft draft)
            throws SQLException, BusinessException;

    GradeSheetDetail approveSheet(long actorAccountId, String actorRole, long sheetId, String note)
            throws SQLException, BusinessException;

    GradeSheetDetail returnSheet(long actorAccountId, String actorRole, long sheetId, String reason)
            throws SQLException, BusinessException;

    GradeSheetDetail publishSheet(long actorAccountId, String actorRole, long sheetId, String note)
            throws SQLException, BusinessException;

    List<GradeHistoryEntry> listSheetHistory(long actorAccountId, String actorRole, long sheetId)
            throws SQLException, BusinessException;

    List<GradeHistoryEntry> listClassHistory(long actorAccountId, String actorRole, long classId)
            throws SQLException, BusinessException;

    List<GradeSheetDetail> listPublishedSheets(long actorAccountId, String actorRole,
                                               Long semesterId, Long classId) throws SQLException, BusinessException;

    List<StudentPublishedGrade> listStudentPublishedGrades(long studentAccountId)
            throws SQLException, BusinessException;

    StatisticsReport getStatistics(long actorAccountId, String actorRole,
                                   Long semesterId, Long classId, BigDecimal passThreshold)
            throws SQLException, BusinessException;
}
