package vn.quanlythuctap.server.theodoi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowFlow;
import vn.quanlythuctap.server.model.WorkflowIntegrity;
import vn.quanlythuctap.server.model.WorkflowPipeline;
import vn.quanlythuctap.server.theodoi.MysqlTrackingDao.DossierContext;
import vn.quanlythuctap.server.theodoi.TrackingStore.EvaluationBundle;
import vn.quanlythuctap.server.theodoi.TrackingStore.EvaluationSheet;
import vn.quanlythuctap.server.theodoi.TrackingStore.InternshipResult;
import vn.quanlythuctap.server.theodoi.TrackingStore.RubricCriterion;
import vn.quanlythuctap.server.theodoi.TrackingStore.RubricCriterionDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore.ScoreLine;
import vn.quanlythuctap.server.theodoi.TrackingStore.ScoreLineDraft;

/**
 * Bounded context DAO cho tiêu chí chấm điểm, phiếu nhận xét/chấm điểm và duyệt kết quả 3 cấp (TD-02, TD-03).
 * Tách từ {@link MysqlTrackingDao}, giữ nguyên toàn bộ quy tắc nghiệp vụ và SQL giao dịch.
 */
final class MysqlTrackingEvaluationDao {
    private final MysqlTrackingDao parent;
    private final MysqlTrackingScheduleLogDao scheduleLogDao;

    MysqlTrackingEvaluationDao(MysqlTrackingDao parent, MysqlTrackingScheduleLogDao scheduleLogDao) {
        this.parent = parent;
        this.scheduleLogDao = scheduleLogDao;
    }

    List<RubricCriterion> listRubricCriteria(long actorAccountId, long roundId)
            throws SQLException, BusinessException {
        try (var c = parent.open()) {
            parent.requireActiveAccount(c, actorAccountId);
            return fetchCriteria(c, roundId);
        }
    }

    List<RubricCriterion> saveRubricCriteria(long actorAccountId, long roundId, List<RubricCriterionDraft> criteria)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            long departmentId;
            try (var p = MysqlTrackingDao.stmt(c, "SELECT id_khoa FROM ke_hoach_va_dot_thuc_tap WHERE id_dot=? FOR UPDATE", roundId);
                 var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy đợt thực tập.");
                departmentId = r.getLong(1);
            }
            parent.requireFacultyOrAcademicRole(c, actorAccountId, departmentId);
            try (var p = MysqlTrackingDao.stmt(c, """
                SELECT 1 FROM diem_theo_tieu_chi dt
                JOIN tieu_chi_cham_diem tc ON tc.id_tieu_chi = dt.id_tieu_chi
                WHERE tc.id_dot = ? LIMIT 1
                """, roundId); var r = p.executeQuery()) {
                if (r.next()) {
                    throw new BusinessException("Bộ tiêu chí của đợt đã được dùng chấm điểm, không thể ghi đè.");
                }
            }
            BigDecimal sum = BigDecimal.ZERO;
            for (RubricCriterionDraft item : criteria) {
                sum = sum.add(item.weight().setScale(2, RoundingMode.HALF_UP));
            }
            if (sum.compareTo(TrackingCalculations.HUNDRED) != 0) {
                throw new BusinessException("Tổng trọng số các tiêu chí phải bằng đúng 100% (hiện tại: " + sum + "%).");
            }
            List<RubricCriterion> existing = fetchCriteria(c, roundId);
            if (criteria.size() < existing.size()) {
                throw new BusinessException("Không thể giảm số tiêu chí đã tạo; hãy điều chỉnh trọng số hoặc giữ đúng số lượng tiêu chí.");
            }
            for (int i = 0; i < criteria.size(); i++) {
                RubricCriterionDraft item = criteria.get(i);
                BigDecimal maxScore = item.maxScore().setScale(2, RoundingMode.HALF_UP);
                BigDecimal weight = item.weight().setScale(2, RoundingMode.HALF_UP);
                int order = item.order() > 0 ? item.order() : (i + 1);
                if (i < existing.size()) {
                    try (var p = MysqlTrackingDao.stmt(c, """
                        UPDATE tieu_chi_cham_diem SET ten_tieu_chi=?, diem_toi_da=?, trong_so=?, thu_tu=?
                        WHERE id_tieu_chi=?
                        """, item.name(), maxScore, weight, order, existing.get(i).id())) {
                        p.executeUpdate();
                    }
                } else {
                    try (var p = MysqlTrackingDao.stmt(c, """
                        INSERT INTO tieu_chi_cham_diem (id_dot, ten_tieu_chi, diem_toi_da, trong_so, thu_tu)
                        VALUES (?, ?, ?, ?, ?)
                        """, roundId, item.name(), maxScore, weight, order)) {
                        p.executeUpdate();
                    }
                }
            }
            MysqlTrackingDao.writeHistory(c, null, roundId, actorAccountId, "DANH_GIA", "CAU_HINH_TIEU_CHI",
                    "", "HIEU_LUC", "Cấu hình " + criteria.size() + " tiêu chí");
            return fetchCriteria(c, roundId);
        });
    }

    EvaluationBundle getEvaluationBundle(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        try (var c = parent.open()) {
            DossierContext ctx = parent.loadDossier(c, dossierId, false);
            parent.requireCanView(c, actorAccountId, ctx);
            List<RubricCriterion> criteria = fetchCriteria(c, ctx.roundId());
            List<EvaluationSheet> all = fetchEvaluations(c, dossierId);
            List<EvaluationSheet> commentSheets = all.stream().filter(s -> "NHAN_XET".equals(s.sheetType())).toList();
            List<EvaluationSheet> scoreSheets = all.stream().filter(s -> "CHAM_DIEM".equals(s.sheetType())).toList();
            InternshipResult result = fetchResult(c, dossierId);
            return new EvaluationBundle(dossierId, ctx.roundId(), criteria, TrackingCalculations.totalWeight(criteria),
                    commentSheets, scoreSheets, result);
        }
    }

    EvaluationSheet saveCommentSheet(long actorAccountId, long dossierId, String generalComment, boolean submit)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireCanEvaluate(c, actorAccountId, ctx);
            ensureResultEditable(c, dossierId);
            String status = submit ? "DA_NOP" : "NHAP";
            Long existingId = findEditableSheetId(c, dossierId, actorAccountId, "NHAN_XET");
            long sheetId;
            if (existingId != null) {
                sheetId = existingId;
                try (var p = MysqlTrackingDao.stmt(c, """
                    UPDATE phieu_danh_gia SET nhan_xet_chung=?, ngay_nop=CURRENT_TIMESTAMP, trang_thai=?
                    WHERE id_phieu=?
                    """, generalComment, status, sheetId)) {
                    p.executeUpdate();
                }
            } else {
                try (var p = c.prepareStatement("""
                    INSERT INTO phieu_danh_gia (id_ho_so, id_nguoi_danh_gia, loai_phieu, nhan_xet_chung, ngay_nop, trang_thai)
                    VALUES (?, ?, 'NHAN_XET', ?, CURRENT_TIMESTAMP, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                    p.setLong(1, dossierId);
                    p.setLong(2, actorAccountId);
                    p.setString(3, generalComment);
                    p.setString(4, status);
                    p.executeUpdate();
                    try (var keys = p.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Không đọc được mã phiếu nhận xét.");
                        sheetId = keys.getLong(1);
                    }
                }
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "DANH_GIA", "LAP_PHIEU_NHAN_XET",
                    "", status, generalComment);
            return fetchEvaluations(c, dossierId).stream().filter(s -> s.id() == sheetId).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được phiếu nhận xét."));
        });
    }

    EvaluationSheet saveScoreSheet(long actorAccountId, long dossierId, String generalComment,
                                   boolean submit, List<ScoreLineDraft> scores)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireCanEvaluate(c, actorAccountId, ctx);
            ensureResultEditable(c, dossierId);
            List<RubricCriterion> criteria = fetchCriteria(c, ctx.roundId());
            if (criteria.isEmpty()) {
                throw new BusinessException("Đợt thực tập chưa cấu hình bộ tiêu chí chấm điểm.");
            }
            Map<Long, RubricCriterion> byId = new LinkedHashMap<>();
            for (RubricCriterion tc : criteria) byId.put(tc.id(), tc);

            Set<Long> seen = new HashSet<>();
            for (ScoreLineDraft line : scores) {
                RubricCriterion tc = byId.get(line.criterionId());
                if (tc == null) throw new BusinessException("Tiêu chí chấm điểm không thuộc đợt thực tập của hồ sơ.");
                if (!seen.add(line.criterionId())) throw new BusinessException("Trùng tiêu chí chấm điểm trong cùng phiếu.");
                if (line.score() == null || line.score().compareTo(BigDecimal.ZERO) < 0
                        || line.score().compareTo(tc.maxScore()) > 0) {
                    throw new BusinessException("Điểm của tiêu chí '" + tc.name() + "' phải nằm trong khoảng 0 đến " + tc.maxScore() + ".");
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
            Long existingId = findEditableSheetId(c, dossierId, actorAccountId, "CHAM_DIEM");
            long sheetId;
            if (existingId != null) {
                sheetId = existingId;
                try (var p = MysqlTrackingDao.stmt(c, """
                    UPDATE phieu_danh_gia SET nhan_xet_chung=?, ngay_nop=CURRENT_TIMESTAMP, trang_thai=?
                    WHERE id_phieu=?
                    """, generalComment, status, sheetId)) {
                    p.executeUpdate();
                }
            } else {
                try (var p = c.prepareStatement("""
                    INSERT INTO phieu_danh_gia (id_ho_so, id_nguoi_danh_gia, loai_phieu, nhan_xet_chung, ngay_nop, trang_thai)
                    VALUES (?, ?, 'CHAM_DIEM', ?, CURRENT_TIMESTAMP, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                    p.setLong(1, dossierId);
                    p.setLong(2, actorAccountId);
                    p.setString(3, generalComment);
                    p.setString(4, status);
                    p.executeUpdate();
                    try (var keys = p.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Không đọc được mã phiếu chấm điểm.");
                        sheetId = keys.getLong(1);
                    }
                }
            }
            for (ScoreLineDraft line : scores) {
                try (var p = MysqlTrackingDao.stmt(c, """
                    INSERT INTO diem_theo_tieu_chi (id_phieu, id_tieu_chi, diem, nhan_xet)
                    VALUES (?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE diem=VALUES(diem), nhan_xet=VALUES(nhan_xet)
                    """, sheetId, line.criterionId(), line.score().setScale(2, RoundingMode.HALF_UP),
                        line.comment() == null ? "" : line.comment())) {
                    p.executeUpdate();
                }
            }
            EvaluationSheet saved = fetchEvaluations(c, dossierId).stream().filter(s -> s.id() == sheetId).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được phiếu chấm điểm."));
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "DANH_GIA", "LAP_PHIEU_DIEM",
                    "", status, "Điểm quy đổi: " + saved.computedScore());
            return saved;
        });
    }

    InternshipResult unitConfirmResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireCanUnitConfirm(c, actorAccountId, ctx);
            var summary = parent.pipeline().read(c, WorkflowPipeline.dossier(dossierId));
            if (summary.get("managerSummary").isBlank()) {
                throw new BusinessException("Người quản lý phải tổng hợp đánh giá trước khi đơn vị xác nhận.");
            }
            WorkflowEvidence.require(parent.workflow(), c, WorkflowPipeline.dossier(dossierId), note);
            scheduleLogDao.requireConfirmedOutline(c, dossierId);
            var schedule = scheduleLogDao.fetchSchedules(c, dossierId, LocalDate.now()).stream()
                    .filter(s -> !s.status().equals("HUY")).toList();
            if (schedule.isEmpty() || schedule.stream().anyMatch(s -> !s.status().equals("HOAN_THANH"))) {
                throw new BusinessException("Lịch biểu phải hoàn thành trước khi đơn vị xác nhận kết quả.");
            }
            var logs = scheduleLogDao.fetchLogs(c, dossierId);
            if (logs.isEmpty() || logs.stream().anyMatch(l -> l.confirmedById() == null)) {
                throw new BusinessException("Nhật ký phải được xác nhận đầy đủ trước khi đơn vị xác nhận kết quả.");
            }
            List<EvaluationSheet> all = fetchEvaluations(c, dossierId);
            EvaluationSheet commentSheet = all.stream()
                    .filter(s -> "NHAN_XET".equals(s.sheetType()) && ("DA_NOP".equals(s.status()) || "DA_XAC_NHAN".equals(s.status())))
                    .findFirst().orElse(null);
            EvaluationSheet scoreSheet = all.stream()
                    .filter(s -> "CHAM_DIEM".equals(s.sheetType()) && ("DA_NOP".equals(s.status()) || "DA_XAC_NHAN".equals(s.status())))
                    .findFirst().orElse(null);
            if (commentSheet == null || scoreSheet == null) {
                throw new BusinessException("Cần đủ cả Phiếu nhận xét và Phiếu chấm điểm đã nộp trước khi đơn vị xác nhận hoàn thành.");
            }
            List<RubricCriterion> criteria = fetchCriteria(c, ctx.roundId());
            if (scoreSheet.scores().size() != criteria.size()
                    || TrackingCalculations.totalWeight(criteria).compareTo(TrackingCalculations.HUNDRED) != 0) {
                throw new BusinessException("Phiếu chấm điểm chưa đầy đủ tiêu chí hợp lệ của đợt.");
            }
            BigDecimal finalScore = scoreSheet.computedScore();
            String conclusion = TrackingCalculations.conclusion(finalScore);

            InternshipResult existing = fetchResult(c, dossierId);
            if (existing != null && ("CHO_GHI_NHAN".equals(existing.status()) || "DA_GHI_NHAN".equals(existing.status()))) {
                throw new BusinessException("Kết quả đã qua bước duyệt Khoa hoặc đã ghi nhận, không thể xác nhận lại tại đơn vị.");
            }
            try (var p = MysqlTrackingDao.stmt(c, "UPDATE phieu_danh_gia SET trang_thai='DA_XAC_NHAN' WHERE id_phieu IN (?, ?)",
                    commentSheet.id(), scoreSheet.id())) {
                p.executeUpdate();
            }
            String oldStatus = existing == null ? "" : existing.status();
            try (var p = MysqlTrackingDao.stmt(c, """
                INSERT INTO ket_qua_thuc_tap
                  (id_ho_so, diem_tong_ket, ket_luan, id_don_vi_xac_nhan, ngay_xac_nhan, trang_thai)
                VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, 'CHO_PHE_DUYET_KHOA')
                ON DUPLICATE KEY UPDATE
                  diem_tong_ket=VALUES(diem_tong_ket), ket_luan=VALUES(ket_luan),
                  id_don_vi_xac_nhan=VALUES(id_don_vi_xac_nhan), ngay_xac_nhan=CURRENT_TIMESTAMP,
                  id_khoa_phe_duyet=NULL, ngay_phe_duyet=NULL, id_dt_ghi_nhan=NULL, ngay_ghi_nhan=NULL,
                  trang_thai='CHO_PHE_DUYET_KHOA'
                """, dossierId, finalScore, conclusion, actorAccountId)) {
                p.executeUpdate();
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "KET_QUA", "DON_VI_XAC_NHAN",
                    oldStatus, "CHO_PHE_DUYET_KHOA", note == null ? "" : note);
            var process = parent.pipeline().read(c, WorkflowPipeline.dossier(dossierId));
            parent.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    WorkflowFlow.move(parent.workflow(), process, actorAccountId, "DON_VI_XAC_NHAN", "GIAO_VU",
                            ctx.departmentId(), null, note, "",
                            Map.of("confirmation", java.util.UUID.randomUUID().toString(),
                                    "finalChecklistFor", "", "specialistFinalFor", "",
                                    "stage", "GIAO_VU_KIEM_TRA_CUOI_KY")));
            return fetchResult(c, dossierId);
        });
    }

    void facultyReviewResult(long actorAccountId, long dossierId, String comment)
            throws SQLException, BusinessException {
        parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireDepartmentRole(c, actorAccountId, ctx.departmentId(), "PHO_KHOA");
            InternshipResult existing = fetchResult(c, dossierId);
            if (existing == null || !"CHO_PHE_DUYET_KHOA".equals(existing.status())) {
                throw new BusinessException("Chỉ rà soát chuyên môn khi kết quả đang chờ Khoa phê duyệt.");
            }
            var process = parent.pipeline().read(c, WorkflowPipeline.dossier(dossierId));
            WorkflowIntegrity.finalSnapshot(parent.workflow(), dossierId, process);
            if (process.get("confirmation").isBlank() || !process.get("confirmation").equals(process.get("finalChecklistFor"))) {
                throw new BusinessException("Giáo vụ phải xác nhận đủ checklist hồ sơ cuối kỳ của lần xác nhận đơn vị hiện tại.");
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "KET_QUA", "RA_SOAT_CHUYEN_MON",
                    existing.status(), existing.status(), comment);
            parent.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    WorkflowFlow.move(parent.workflow(), process, actorAccountId, "PHO_KHOA_THAM_DINH_KET_QUA",
                            "TRUONG_KHOA", ctx.departmentId(), null, comment, "",
                            Map.of("specialistFinalFor", process.get("confirmation"),
                                    "stage", "CHO_KHOA_PHE_DUYET_KET_QUA")));
            return null;
        });
    }

    InternshipResult facultyApproveResult(long actorAccountId, long dossierId, boolean approve, String reason)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireDepartmentRole(c, actorAccountId, ctx.departmentId(), "TRUONG_KHOA");
            InternshipResult existing = fetchResult(c, dossierId);
            if (existing == null || existing.unitConfirmedById() == null || !"CHO_PHE_DUYET_KHOA".equals(existing.status())) {
                throw new BusinessException("Chỉ được phê duyệt sau khi đơn vị thực tập đã xác nhận hoàn thành.");
            }
            if (existing.unitConfirmedAt() == null
                    || !hasDeputyDeanReview(c, dossierId, ctx.departmentId(), existing.unitConfirmedAt())) {
                throw new BusinessException("Phó khoa phải rà soát chuyên môn sau khi đơn vị xác nhận trước khi Trưởng khoa phê duyệt.");
            }
            var process = parent.pipeline().read(c, WorkflowPipeline.dossier(dossierId));
            WorkflowIntegrity.finalSnapshot(parent.workflow(), dossierId, process);
            if (process.get("confirmation").isBlank() || !process.get("confirmation").equals(process.get("specialistFinalFor"))) {
                throw new BusinessException("Bộ hồ sơ cuối kỳ chưa được Giáo vụ kiểm tra và Phó khoa thẩm định theo lần xác nhận hiện tại.");
            }
            String nextStatus = approve ? "CHO_GHI_NHAN" : "TRA_LAI";
            if (approve) {
                try (var p = MysqlTrackingDao.stmt(c, """
                    UPDATE ket_qua_thuc_tap
                    SET id_khoa_phe_duyet=?, ngay_phe_duyet=CURRENT_TIMESTAMP, trang_thai='CHO_GHI_NHAN'
                    WHERE id_ho_so=?
                    """, actorAccountId, dossierId)) {
                    p.executeUpdate();
                }
            } else {
                try (var p = MysqlTrackingDao.stmt(c, """
                    UPDATE ket_qua_thuc_tap
                    SET id_khoa_phe_duyet=NULL, ngay_phe_duyet=NULL, trang_thai='TRA_LAI'
                    WHERE id_ho_so=?
                    """, dossierId)) {
                    p.executeUpdate();
                }
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "KET_QUA",
                    approve ? "KHOA_PHE_DUYET" : "KHOA_TRA_LAI", existing.status(), nextStatus, reason == null ? "" : reason);
            parent.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    WorkflowFlow.move(parent.workflow(), process, actorAccountId,
                            approve ? "KHOA_PHE_DUYET_KET_QUA" : "KHOA_TRA_LAI_KET_QUA",
                            approve ? "NHAN_VIEN_DAO_TAO" : "GIAO_VU",
                            approve ? null : ctx.departmentId(), null, reason, "",
                            Map.of("stage", approve ? "CHO_DAO_TAO_GHI_NHAN" : "GIAO_VU_KIEM_TRA_CUOI_KY",
                                    "managerSummary", approve ? process.get("managerSummary") : "",
                                    "confirmation", approve ? process.get("confirmation") : "",
                                    "finalChecklistFor", approve ? process.get("finalChecklistFor") : "",
                                    "specialistFinalFor", approve ? process.get("specialistFinalFor") : "")));
            return fetchResult(c, dossierId);
        });
    }

    InternshipResult academicRecordResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireGlobalRole(c, actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
            InternshipResult existing = fetchResult(c, dossierId);
            if (existing == null || existing.unitConfirmedById() == null
                    || existing.facultyApprovedById() == null || !"CHO_GHI_NHAN".equals(existing.status())) {
                throw new BusinessException("Không thể ghi nhận kết quả học vụ khi chưa có xác nhận đơn vị và phê duyệt của Khoa.");
            }
            try (var p = MysqlTrackingDao.stmt(c, """
                UPDATE ket_qua_thuc_tap
                SET id_dt_ghi_nhan=?, ngay_ghi_nhan=CURRENT_TIMESTAMP, trang_thai='DA_GHI_NHAN'
                WHERE id_ho_so=?
                """, actorAccountId, dossierId)) {
                p.executeUpdate();
            }
            try (var p = MysqlTrackingDao.stmt(c, "UPDATE ho_so_thuc_tap SET trang_thai='HOAN_THANH' WHERE id_ho_so=?", dossierId)) {
                p.executeUpdate();
            }
            var process = parent.pipeline().read(c, WorkflowPipeline.dossier(dossierId));
            parent.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    WorkflowFlow.move(parent.workflow(), process, actorAccountId, "DAO_TAO_GHI_NHAN",
                            "SINH_VIEN", null, ctx.studentAccountId(), note, "", Map.of("stage", "DA_CONG_NHAN")));
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "KET_QUA", "DAO_TAO_GHI_NHAN",
                    "CHO_GHI_NHAN", "DA_GHI_NHAN", note == null ? "" : note);
            return fetchResult(c, dossierId);
        });
    }

    boolean hasSubmittedSheet(Connection c, long dossierId, String sheetType) throws SQLException {
        try (var p = MysqlTrackingDao.stmt(c, """
            SELECT 1 FROM phieu_danh_gia
            WHERE id_ho_so=? AND loai_phieu=? AND trang_thai IN ('DA_NOP','DA_XAC_NHAN') LIMIT 1
            """, dossierId, sheetType); var r = p.executeQuery()) {
            return r.next();
        }
    }

    private boolean hasDeputyDeanReview(Connection c, long dossierId, long departmentId, LocalDateTime after)
            throws SQLException {
        try (var p = MysqlTrackingDao.stmt(c, """
                SELECT 1
                FROM lich_su_xu_ly l
                JOIN vai_tro_theo_pham_vi v ON v.id_tai_khoan = l.id_nguoi_xu_ly
                WHERE l.id_ho_so = ? AND l.buoc_xu_ly = 'KET_QUA'
                  AND l.hanh_dong = 'RA_SOAT_CHUYEN_MON'
                  AND l.thoi_gian >= ? AND v.ma_vai_tro = 'PHO_KHOA' AND v.id_don_vi = ?
                  AND v.hieu_luc_tu <= DATE(l.thoi_gian)
                  AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den >= DATE(l.thoi_gian))
                LIMIT 1
                """, dossierId, Timestamp.valueOf(after), departmentId); var r = p.executeQuery()) {
            return r.next();
        }
    }

    private List<RubricCriterion> fetchCriteria(Connection c, long roundId) throws SQLException {
        return parent.query(c, """
            SELECT id_tieu_chi, id_dot, ten_tieu_chi, diem_toi_da, trong_so, thu_tu
            FROM tieu_chi_cham_diem WHERE id_dot = ? ORDER BY thu_tu ASC, id_tieu_chi ASC
            """, r -> new RubricCriterion(r.getLong(1), r.getLong(2), r.getString(3),
                r.getBigDecimal(4), r.getBigDecimal(5), r.getInt(6)), roundId);
    }

    private List<EvaluationSheet> fetchEvaluations(Connection c, long dossierId) throws SQLException {
        record SheetRow(long id, long dossierId, long evaluatorId, String evaluatorName,
                        String sheetType, String comment, LocalDateTime submittedAt, String status) {}
        List<SheetRow> rows = parent.query(c, """
            SELECT p.id_phieu, p.id_ho_so, p.id_nguoi_danh_gia, t.ho_ten,
                   p.loai_phieu, p.nhan_xet_chung, p.ngay_nop, p.trang_thai
            FROM phieu_danh_gia p
            JOIN tai_khoan t ON t.id_tai_khoan = p.id_nguoi_danh_gia
            WHERE p.id_ho_so = ?
            ORDER BY p.ngay_nop DESC, p.id_phieu DESC
            """, r -> new SheetRow(r.getLong(1), r.getLong(2), r.getLong(3), r.getString(4),
                r.getString(5), r.getString(6), r.getTimestamp(7).toLocalDateTime(), r.getString(8)), dossierId);

        List<EvaluationSheet> out = new ArrayList<>();
        for (SheetRow row : rows) {
            if ("NHAN_XET".equals(row.sheetType())) {
                out.add(new EvaluationSheet(row.id(), row.dossierId(), row.evaluatorId(), row.evaluatorName(),
                        row.sheetType(), row.comment(), row.submittedAt(), row.status(), null, List.of()));
            } else {
                List<ScoreLine> lines = parent.query(c, """
                    SELECT dt.id_tieu_chi, tc.ten_tieu_chi, tc.diem_toi_da, tc.trong_so, dt.diem, dt.nhan_xet
                    FROM diem_theo_tieu_chi dt
                    JOIN tieu_chi_cham_diem tc ON tc.id_tieu_chi = dt.id_tieu_chi
                    WHERE dt.id_phieu = ?
                    ORDER BY tc.thu_tu ASC, tc.id_tieu_chi ASC
                    """, r -> new ScoreLine(r.getLong(1), r.getString(2), r.getBigDecimal(3),
                        r.getBigDecimal(4), r.getBigDecimal(5), r.getString(6)), row.id());
                out.add(new EvaluationSheet(row.id(), row.dossierId(), row.evaluatorId(), row.evaluatorName(),
                        row.sheetType(), row.comment(), row.submittedAt(), row.status(),
                        TrackingCalculations.computeWeightedScore(lines), List.copyOf(lines)));
            }
        }
        return List.copyOf(out);
    }

    private InternshipResult fetchResult(Connection c, long dossierId) throws SQLException {
        return parent.query(c, """
            SELECT k.id_ket_qua, k.id_ho_so, k.diem_tong_ket, k.ket_luan,
                   k.id_don_vi_xac_nhan, COALESCE(tdv.ho_ten, ''), k.ngay_xac_nhan,
                   k.id_khoa_phe_duyet, COALESCE(tkh.ho_ten, ''), k.ngay_phe_duyet,
                   k.id_dt_ghi_nhan, COALESCE(tdt.ho_ten, ''), k.ngay_ghi_nhan,
                   k.trang_thai
            FROM ket_qua_thuc_tap k
            LEFT JOIN tai_khoan tdv ON tdv.id_tai_khoan = k.id_don_vi_xac_nhan
            LEFT JOIN tai_khoan tkh ON tkh.id_tai_khoan = k.id_khoa_phe_duyet
            LEFT JOIN tai_khoan tdt ON tdt.id_tai_khoan = k.id_dt_ghi_nhan
            WHERE k.id_ho_so = ?
            """, r -> new InternshipResult(
                r.getLong(1), r.getLong(2), r.getBigDecimal(3), r.getString(4),
                MysqlTrackingDao.nullableLong(r, 5), r.getString(6), MysqlTrackingDao.toLocalDateTime(r.getTimestamp(7)),
                MysqlTrackingDao.nullableLong(r, 8), r.getString(9), MysqlTrackingDao.toLocalDateTime(r.getTimestamp(10)),
                MysqlTrackingDao.nullableLong(r, 11), r.getString(12), MysqlTrackingDao.toLocalDateTime(r.getTimestamp(13)),
                r.getString(14)), dossierId).stream().findFirst().orElse(null);
    }

    private Long findEditableSheetId(Connection c, long dossierId, long evaluatorId, String sheetType) throws SQLException {
        try (var p = MysqlTrackingDao.stmt(c, """
            SELECT id_phieu FROM phieu_danh_gia
            WHERE id_ho_so=? AND id_nguoi_danh_gia=? AND loai_phieu=? AND trang_thai <> 'DA_XAC_NHAN'
            ORDER BY id_phieu DESC LIMIT 1 FOR UPDATE
            """, dossierId, evaluatorId, sheetType); var r = p.executeQuery()) {
            return r.next() ? r.getLong(1) : null;
        }
    }

    private void ensureResultEditable(Connection c, long dossierId) throws SQLException, BusinessException {
        InternshipResult res = fetchResult(c, dossierId);
        if (res != null && !"TRA_LAI".equals(res.status())) {
            throw new BusinessException("Hồ sơ đã được Khoa phê duyệt kết quả, không thể sửa phiếu đánh giá.");
        }
    }
}
