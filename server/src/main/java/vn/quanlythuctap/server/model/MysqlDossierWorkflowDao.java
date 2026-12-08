package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Dossier;
import vn.quanlythuctap.server.model.WorkflowStore.*;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static vn.quanlythuctap.server.model.MysqlStore.ACTIVE;
import static vn.quanlythuctap.server.model.MysqlStore.DOSSIER;
import static vn.quanlythuctap.server.model.MysqlStore.HEAD_SCOPE;
import static vn.quanlythuctap.server.model.MysqlStore.history;
import static vn.quanlythuctap.server.model.MysqlStore.nullableLong;
import static vn.quanlythuctap.server.model.MysqlStore.requireDepartmentRole;
import static vn.quanlythuctap.server.model.MysqlStore.requireRole;
import static vn.quanlythuctap.server.model.MysqlStore.scalarLong;
import static vn.quanlythuctap.server.model.MysqlStore.statement;

/**
 * Package-private DAO extracted from {@link MysqlStore} handling eligibility evaluation
 * and the full internship dossier workflow (submit, verify, supplement, review, decide,
 * receive, host unit decision, advisor/organisation assignment).
 */
final class MysqlDossierWorkflowDao {
    private final MysqlStore store;

    MysqlDossierWorkflowDao(MysqlStore store) {
        this.store = store;
    }

    List<EligibilityResult> listEligibility(long roundId) throws SQLException {
        record Partial(long id, long studentId, String code, String name, String conclusion, String reason,
                       LocalDateTime checkedAt, Criterion criterion) {}
        var rows = store.query("""
            SELECT x.id_xet,s.id_sinh_vien,s.ma_sinh_vien,t.ho_ten,x.ket_luan,x.ly_do,x.thoi_gian_xet,
                   c.id_chi_tiet,c.ten_tieu_chi,c.nguong_ap_dung,c.gia_tri_doi_chieu,c.nguon_minh_chung,
                   c.ket_qua,c.thoi_gian_xac_nhan
            FROM xet_dieu_kien x JOIN sinh_vien s ON s.id_sinh_vien=x.id_sinh_vien
            JOIN tai_khoan t ON t.id_tai_khoan=s.id_tai_khoan
            LEFT JOIN chi_tiet_xet_dieu_kien c ON c.id_xet=x.id_xet
            WHERE x.id_dot=? ORDER BY s.ma_sinh_vien,c.thoi_gian_xac_nhan,c.id_chi_tiet
            """, r -> new Partial(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4),
                    r.getString(5), r.getString(6), r.getTimestamp(7).toLocalDateTime(),
                    r.getObject(8) == null ? null : new Criterion(r.getLong(8), r.getString(9), r.getString(10),
                            r.getString(11), r.getString(12), "DAT".equals(r.getString(13)),
                            r.getTimestamp(14).toLocalDateTime())), roundId);
        Map<Long, EligibilityResult> grouped = new LinkedHashMap<>();
        for (var row : rows) {
            var old = grouped.get(row.studentId());
            var criteria = old == null ? new ArrayList<Criterion>() : new ArrayList<>(old.criteria());
            if (row.criterion() != null) criteria.add(row.criterion());
            grouped.put(row.studentId(), new EligibilityResult(row.id(), roundId, row.studentId(), row.code(),
                    row.name(), row.conclusion(), row.reason(), row.checkedAt(), List.copyOf(criteria)));
        }
        return List.copyOf(grouped.values());
    }

    EligibilityResult saveEligibility(long actorAccountId, long roundId, EligibilityDraft draft)
            throws SQLException, BusinessException {
        long id = saveEligibilityRow(actorAccountId, roundId, draft);
        return listEligibility(roundId).stream().filter(row -> row.id() == id).findFirst()
                .orElseThrow(() -> new SQLException("Không đọc được kết quả xét vừa lưu."));
    }

    private long saveEligibilityRow(long actorAccountId, long roundId, EligibilityDraft draft)
            throws SQLException, BusinessException {
        final long[] resultId = new long[1];
        store.transaction(c -> {
            requireRole(c, actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
            long departmentId;
            try (var p = statement(c, "SELECT id_khoa FROM sinh_vien WHERE id_sinh_vien=? AND trang_thai_hoc='DANG_HOC' FOR UPDATE",
                    draft.studentId()); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy sinh viên đang học.");
                departmentId = r.getLong(1);
            }
            try (var p = statement(c, "SELECT 1 FROM ke_hoach_va_dot_thuc_tap WHERE id_dot=? AND id_khoa=? FOR UPDATE",
                    roundId, departmentId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Sinh viên và đợt không cùng Khoa.");
            }
            try (var p = statement(c, """
                    SELECT h.id_ho_so FROM xet_dieu_kien x
                    JOIN ho_so_thuc_tap h ON h.id_xet=x.id_xet
                    WHERE x.id_dot=? AND x.id_sinh_vien=? FOR UPDATE
                    """, roundId, draft.studentId()); var r = p.executeQuery()) {
                if (r.next()) throw new BusinessException("Không thể sửa kết quả xét sau khi sinh viên đã nộp hồ sơ.");
            }
            try (var p = statement(c, """
                    INSERT INTO xet_dieu_kien(id_dot,id_sinh_vien,ket_luan,ly_do,thoi_gian_xet)
                    VALUES (?,?,?,?,CURRENT_TIMESTAMP)
                    ON DUPLICATE KEY UPDATE ket_luan=VALUES(ket_luan),ly_do=VALUES(ly_do),thoi_gian_xet=CURRENT_TIMESTAMP
                    """, roundId, draft.studentId(), draft.eligible() ? "DAT" : "KHONG_DAT", draft.reason())) {
                p.executeUpdate();
            }
            try (var p = statement(c, "SELECT id_xet FROM xet_dieu_kien WHERE id_dot=? AND id_sinh_vien=?",
                    roundId, draft.studentId()); var r = p.executeQuery()) {
                if (!r.next()) throw new SQLException("Không đọc được mã xét điều kiện.");
                resultId[0] = r.getLong(1);
            }
            try (var p = statement(c, "DELETE FROM chi_tiet_xet_dieu_kien WHERE id_xet=?", resultId[0])) {
                p.executeUpdate();
            }
            for (var criterion : draft.criteria()) {
                try (var p = statement(c, """
                        INSERT INTO chi_tiet_xet_dieu_kien
                        (id_xet,id_nguoi_xac_nhan,ten_tieu_chi,nguong_ap_dung,gia_tri_doi_chieu,
                         nguon_minh_chung,ket_qua,thoi_gian_xac_nhan)
                        VALUES (?,?,?,?,?,?,?,CURRENT_TIMESTAMP)
                        """, resultId[0], actorAccountId, criterion.name(), criterion.threshold(),
                        criterion.comparedValue(), criterion.evidence(), criterion.passed() ? "DAT" : "KHONG_DAT")) {
                    p.executeUpdate();
                }
            }
        });
        return resultId[0];
    }

    Dossier[] dossiers(long accountId) throws SQLException {
        return listWorkflowDossiers(accountId).stream()
                .map(d -> new Dossier(d.id(), d.studentName(), d.roundName(), d.organisationName(),
                        d.position(), d.description(), d.status()))
                .toArray(Dossier[]::new);
    }

    List<DossierItem> listWorkflowDossiers(long accountId) throws SQLException {
        var rows = store.query("""
            SELECT h.id_ho_so,d.id_dot,s.id_sinh_vien,s.id_tai_khoan,t.ho_ten,s.ma_sinh_vien,d.ten_dot,
                   h.id_don_vi_tt,COALESCE(dv.ten_don_vi,'Chưa có đơn vị'),h.vi_tri_cong_viec,h.mo_ta_cong_viec,h.trang_thai,
                   h.id_gvhd,COALESCE(gv.ho_ten,''),h.ngay_nop
            """ + DOSSIER + " LEFT JOIN tai_khoan gv ON gv.id_tai_khoan=h.id_gvhd WHERE s.id_tai_khoan=? OR EXISTS (" + """
                SELECT 1 FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=? AND v.id_don_vi=d.id_khoa
                AND v.ma_vai_tro IN ('GIAO_VU','PHO_KHOA','TRUONG_KHOA')
            """ + ACTIVE + ") OR EXISTS (" + """
                SELECT 1 FROM nguoi_phu_trach_ho_so p WHERE p.id_ho_so=h.id_ho_so AND p.id_tai_khoan=?
                AND p.trang_thai='HIEU_LUC' AND p.ngay_bat_dau<=CURRENT_DATE AND (p.ngay_ket_thuc IS NULL OR p.ngay_ket_thuc>=CURRENT_DATE)
            ) OR EXISTS (
                SELECT 1 FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=? AND v.id_don_vi_tt=h.id_don_vi_tt
                AND v.ma_vai_tro IN ('DON_VI_THUC_TAP','NGUOI_TIEP_NHAN')
            """ + ACTIVE + ") OR EXISTS (" + """
                SELECT 1 FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=?
                AND v.ma_vai_tro IN ('NHAN_VIEN_DAO_TAO','PHO_PHONG_DAO_TAO','NHAN_VIEN_CTSV','PHO_PHONG_CTSV','HANH_CHINH','BAN_GIAM_HIEU','QUAN_TRI')
            """ + ACTIVE + ") ORDER BY h.id_ho_so DESC",
            r -> new DossierItem(r.getLong(1), r.getLong(2), r.getLong(3), r.getLong(4), r.getString(5),
                    r.getString(6), r.getString(7), nullableLong(r, 8), r.getString(9), r.getString(10),
                    r.getString(11), r.getString(12), nullableLong(r, 13), r.getString(14),
                    r.getTimestamp(15).toLocalDateTime()), accountId, accountId, accountId, accountId, accountId);
        var result = new ArrayList<DossierItem>();
        for (var d : rows) {
            String phase = store.pipeline().read(WorkflowPipeline.dossier(d.id())).get("stage");
            String status = java.util.Set.of("CHO_BO_SUNG", "KHONG_DU_DIEU_KIEN", "CHO_XU_LY_NGOAI_LE").contains(phase)
                    ? phase : d.status();
            result.add(new DossierItem(d.id(), d.roundId(), d.studentId(), d.studentAccountId(), d.studentName(),
                    d.studentCode(), d.roundName(), d.organisationId(), d.organisationName(), d.position(),
                    d.description(), status, d.advisorAccountId(), d.advisorName(), d.submittedAt()));
        }
        return List.copyOf(result);
    }

    Optional<PublicDossierStatus> findPublicDossierByStudentCode(String studentCode) throws SQLException {
        List<PublicDossierStatus> matches = store.query("""
            SELECT d.ten_dot,h.trang_thai,h.ngay_nop
            """ + DOSSIER + " WHERE UPPER(s.ma_sinh_vien)=UPPER(?) " +
                "ORDER BY h.ngay_nop DESC,h.id_ho_so DESC LIMIT 1",
            r -> new PublicDossierStatus(r.getString(1), r.getString(2),
                    r.getTimestamp(3) == null ? null : r.getTimestamp(3).toLocalDateTime()), studentCode);
        return matches.stream().findFirst();
    }

    List<UserSummary> listAdvisors() throws SQLException {
        return store.query("""
            SELECT DISTINCT t.id_tai_khoan,t.ho_ten,v.ma_vai_tro
            FROM tai_khoan t JOIN vai_tro_theo_pham_vi v ON v.id_tai_khoan=t.id_tai_khoan
            WHERE t.trang_thai='HOAT_DONG' AND v.ma_vai_tro='GIANG_VIEN_HUONG_DAN'
              AND v.hieu_luc_tu<=CURRENT_DATE AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE)
            ORDER BY t.ho_ten LIMIT 500
            """, r -> new UserSummary(r.getLong(1), r.getString(2), r.getString(3)));
    }

    void assignAdvisor(long actorAccountId, long dossierId, long advisorAccountId)
            throws SQLException, BusinessException {
        store.transaction(c -> {
            requireDossierManager(c, actorAccountId, dossierId);
            try (var p = statement(c, """
                    SELECT 1 FROM vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan=v.id_tai_khoan
                    WHERE v.id_tai_khoan=? AND t.trang_thai='HOAT_DONG'
                      AND v.ma_vai_tro='GIANG_VIEN_HUONG_DAN'
                      AND v.hieu_luc_tu<=CURRENT_DATE AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE)
                    """, advisorAccountId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Tài khoản được chọn không có vai trò GVHD đang hoạt động.");
            }
            long roundId;
            try (var p = statement(c, """
                    SELECT x.id_dot FROM ho_so_thuc_tap h JOIN xet_dieu_kien x ON x.id_xet=h.id_xet
                    WHERE h.id_ho_so=? FOR UPDATE
                    """, dossierId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
                roundId = r.getLong(1);
            }
            try (var p = statement(c, """
                    UPDATE nguoi_phu_trach_ho_so SET trang_thai='KET_THUC',ngay_ket_thuc=CURRENT_DATE
                    WHERE id_ho_so=? AND vai_tro_thuc_tap='GIANG_VIEN_HUONG_DAN' AND trang_thai='HIEU_LUC'
                    """, dossierId)) { p.executeUpdate(); }
            try (var p = statement(c, "UPDATE ho_so_thuc_tap SET id_gvhd=? WHERE id_ho_so=?", advisorAccountId, dossierId)) {
                p.executeUpdate();
            }
            try (var p = statement(c, """
                    INSERT INTO nguoi_phu_trach_ho_so(id_ho_so,id_tai_khoan,vai_tro_thuc_tap,ngay_bat_dau,trang_thai)
                    VALUES (?,?,'GIANG_VIEN_HUONG_DAN',CURRENT_DATE,'HIEU_LUC')
                    """, dossierId, advisorAccountId)) { p.executeUpdate(); }
            long faculty = scalarLong(c, "SELECT d.id_khoa " + DOSSIER + " WHERE h.id_ho_so=?", dossierId);
            store.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    WorkflowFlow.reassign(store, store.pipeline().read(c, WorkflowPipeline.dossier(dossierId)),
                            actorAccountId, faculty, advisorAccountId));
            history(c, dossierId, roundId, actorAccountId, "PHAN_CONG_GVHD", "", "DA_PHAN_CONG", "");
        });
    }

    void assignOrganisation(long actorAccountId, long dossierId, long organisationId)
            throws SQLException, BusinessException {
        store.transaction(c -> {
            requireDossierManager(c, actorAccountId, dossierId);
            try (var p = statement(c, """
                    SELECT 1 FROM don_vi_thuc_tap WHERE id_don_vi_tt=? AND trang_thai='HOAT_DONG' FOR UPDATE
                    """, organisationId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Đơn vị thực tập không tồn tại hoặc đã ngừng hoạt động.");
            }
            long roundId;
            String oldStatus;
            try (var p = statement(c, """
                    SELECT x.id_dot,h.trang_thai FROM ho_so_thuc_tap h
                    JOIN xet_dieu_kien x ON x.id_xet=h.id_xet WHERE h.id_ho_so=? FOR UPDATE
                    """, dossierId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
                roundId = r.getLong(1); oldStatus = r.getString(2);
            }
            if (!oldStatus.equals("CHO_GOI_DON_VI"))
                throw new BusinessException("Chỉ hồ sơ đang chờ hỗ trợ đơn vị mới được xử lý.");
            try (var p = statement(c, "UPDATE ho_so_thuc_tap SET id_don_vi_tt=?,trang_thai='CHO_DUYET' WHERE id_ho_so=?",
                    organisationId, dossierId)) { p.executeUpdate(); }
            history(c, dossierId, roundId, actorAccountId, "BO_SUNG_DON_VI", oldStatus, "CHO_DUYET", "");
        });
    }

    void receiveDossier(long actorAccountId, long dossierId) throws SQLException, BusinessException {
        store.transaction(c -> {
            requireRole(c, actorAccountId, "GIAO_VU");
            long roundId;
            try (var p = statement(c, "SELECT d.id_dot,h.trang_thai,d.id_khoa " + DOSSIER
                    + " WHERE h.id_ho_so=? FOR UPDATE", dossierId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
                roundId = r.getLong(1);
                if (!"CHO_TIEP_NHAN".equals(r.getString(2)))
                    throw new BusinessException("Chỉ hồ sơ đã được Trưởng khoa duyệt mới được xác nhận tiếp nhận.");
            }
            try (var p = statement(c, "UPDATE ho_so_thuc_tap SET trang_thai='DA_TIEP_NHAN' WHERE id_ho_so=?", dossierId)) {
                p.executeUpdate();
            }
            history(c, dossierId, roundId, actorAccountId, "TIEP_NHAN_HO_SO", "CHO_TIEP_NHAN", "DA_TIEP_NHAN", "");
            long faculty = scalarLong(c, "SELECT d.id_khoa " + DOSSIER + " WHERE h.id_ho_so=?", dossierId);
            store.requireFacultyScope(actorAccountId, faculty);
            var state = store.pipeline().read(c, WorkflowPipeline.dossier(dossierId));
            WorkflowPipeline.stage(state, "DA_PHAT_HANH");
            long unit = scalarLong(c, "SELECT id_don_vi_tt FROM ho_so_thuc_tap WHERE id_ho_so=?", dossierId);
            var people = new ArrayList<WorkflowPipeline.Recipient>();
            for (var a : store.listManagedAccounts()) {
                if (a.role().equals("DON_VI_THUC_TAP") && a.status().equals("HOAT_DONG")
                        && java.util.Objects.equals(a.internshipUnitId(), unit)) {
                    people.add(new WorkflowPipeline.Recipient(a.id(), a.fullName(), a.role(), a.facultyId(), a.internshipUnitId()));
                }
            }
            if (people.isEmpty()) throw new BusinessException("Chưa có tài khoản đại diện đơn vị nhận hồ sơ.");
            store.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    state.transfer(store.activeActor(actorAccountId), "CHUYEN_DON_VI", people,
                            "Giáo vụ bàn giao giấy giới thiệu đã phát hành.", "",
                            Map.of("stage", "CHO_DON_VI_TIEP_NHAN")));
        });
    }

    List<UnitContactSummary> listUnitContacts(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        try (var c = store.open(); var p = statement(c, """
                SELECT h.id_don_vi_tt,h.trang_thai FROM ho_so_thuc_tap h WHERE h.id_ho_so=?
                """, dossierId); var r = p.executeQuery()) {
            if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
            if (!"DA_TIEP_NHAN".equals(r.getString(2)))
                throw new BusinessException("Hồ sơ chưa được Phòng Đào tạo chuyển đến đơn vị thực tập.");
            Long unitId = nullableLong(r, 1);
            if (unitId == null) throw new BusinessException("Hồ sơ chưa được gán đơn vị thực tập.");
            requireUnitScope(c, actorAccountId, unitId, "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP");
            return store.query("""
                    SELECT DISTINCT t.id_tai_khoan,t.ho_ten,v.ma_vai_tro
                    FROM vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan=v.id_tai_khoan
                    WHERE v.id_don_vi_tt=? AND t.trang_thai='HOAT_DONG'
                      AND v.ma_vai_tro IN ('NGUOI_QUAN_LY_THUC_TAP','NGUOI_HUONG_DAN')
                    """ + ACTIVE + " ORDER BY t.ho_ten LIMIT 200",
                    x -> new UnitContactSummary(x.getLong(1), x.getString(2), x.getString(3)), unitId);
        }
    }

    void decideByHostUnit(long actorAccountId, long dossierId, UnitDecisionDraft decision)
            throws SQLException, BusinessException {
        store.transaction(c -> {
            long roundId;
            long unitId;
            try (var p = statement(c, "SELECT d.id_dot,h.id_don_vi_tt,h.trang_thai " + DOSSIER
                    + " WHERE h.id_ho_so=? FOR UPDATE", dossierId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
                roundId = r.getLong(1);
                unitId = r.getLong(2);
                if (r.wasNull()) throw new BusinessException("Hồ sơ chưa được gán đơn vị thực tập.");
                if (!"DA_TIEP_NHAN".equals(r.getString(3)))
                    throw new BusinessException("Chỉ xử lý hồ sơ đã được Phòng Đào tạo tiếp nhận.");
            }
            requireUnitScope(c, actorAccountId, unitId, "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP");
            if (decision.accepted()) {
                requireUnitAccountRole(c, decision.managerAccountId(), unitId, "NGUOI_QUAN_LY_THUC_TAP");
                requireUnitAccountRole(c, decision.instructorAccountId(), unitId, "NGUOI_HUONG_DAN");
            }
            try (var p = statement(c, """
                    INSERT INTO phan_hoi_don_vi_thuc_tap
                      (id_ho_so,id_don_vi_tt,id_nguoi_phan_hoi,ket_qua,id_nguoi_quan_ly,id_nguoi_huong_dan,
                       ngay_bat_dau,ngay_ket_thuc,dia_diem,quy_dinh,ly_do,thoi_gian_phan_hoi)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP)
                    """, dossierId, unitId, actorAccountId, decision.accepted() ? "CHAP_NHAN" : "TU_CHOI",
                    decision.accepted() ? decision.managerAccountId() : null,
                    decision.accepted() ? decision.instructorAccountId() : null,
                    decision.accepted() ? decision.startDate() : null, decision.accepted() ? decision.endDate() : null,
                    decision.accepted() ? decision.location() : "", decision.accepted() ? decision.rules() : "", decision.reason())) {
                p.executeUpdate();
            }
            if (decision.accepted()) {
                try (var p = statement(c, """
                        UPDATE nguoi_phu_trach_ho_so SET trang_thai='KET_THUC',ngay_ket_thuc=CURRENT_DATE
                        WHERE id_ho_so=? AND vai_tro_thuc_tap IN ('NGUOI_QUAN_LY_THUC_TAP','NGUOI_HUONG_DAN')
                          AND trang_thai='HIEU_LUC'
                        """, dossierId)) { p.executeUpdate(); }
                try (var p = statement(c, """
                        UPDATE ho_so_thuc_tap SET trang_thai='DANG_THUC_TAP',ngay_tiep_nhan=CURRENT_DATE,
                          ngay_bat_dau_thuc_te=?,ngay_ket_thuc_thuc_te=? WHERE id_ho_so=?
                        """, decision.startDate(), decision.endDate(), dossierId)) { p.executeUpdate(); }
                try (var p = statement(c, """
                        INSERT INTO nguoi_phu_trach_ho_so(id_ho_so,id_tai_khoan,vai_tro_thuc_tap,ngay_bat_dau,trang_thai)
                        VALUES (?,?,'NGUOI_QUAN_LY_THUC_TAP',?,'HIEU_LUC'),(?,?,'NGUOI_HUONG_DAN',?,'HIEU_LUC')
                        """, dossierId, decision.managerAccountId(), decision.startDate(),
                        dossierId, decision.instructorAccountId(), decision.startDate())) { p.executeUpdate(); }
                history(c, dossierId, roundId, actorAccountId, "DON_VI_CHAP_NHAN", "DA_TIEP_NHAN", "DANG_THUC_TAP",
                        "Địa điểm: " + decision.location() + "; Quy định: " + decision.rules());
                var manager = store.activeActor(decision.managerAccountId());
                var instructor = store.activeActor(decision.instructorAccountId());
                var people = List.of(
                        new WorkflowPipeline.Recipient(manager.id(), manager.fullName(), manager.role(), manager.facultyId(), manager.internshipUnitId()),
                        new WorkflowPipeline.Recipient(instructor.id(), instructor.fullName(), instructor.role(), instructor.facultyId(), instructor.internshipUnitId()));
                var state = store.pipeline().read(c, WorkflowPipeline.dossier(dossierId));
                store.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                        state.transfer(store.activeActor(actorAccountId), "DON_VI_CHAP_NHAN", people,
                                decision.reason(), decision.location(),
                                Map.of("stage", "DANG_THUC_TAP", "hostManager", "" + manager.id(),
                                        "hostInstructor", "" + instructor.id(),
                                        "hostStart", decision.startDate().toString(),
                                        "hostEnd", decision.endDate().toString())));
            } else {
                try (var p = statement(c, "UPDATE ho_so_thuc_tap SET id_don_vi_tt=NULL,trang_thai='CHO_GOI_DON_VI' WHERE id_ho_so=?", dossierId)) {
                    p.executeUpdate();
                }
                history(c, dossierId, roundId, actorAccountId, "DON_VI_TU_CHOI", "DA_TIEP_NHAN", "CHO_GOI_DON_VI", decision.reason());
                long faculty = scalarLong(c, "SELECT d.id_khoa " + DOSSIER + " WHERE h.id_ho_so=?", dossierId);
                store.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                        WorkflowFlow.move(store, store.pipeline().read(c, WorkflowPipeline.dossier(dossierId)),
                                actorAccountId, "DON_VI_TU_CHOI", "TRUONG_KHOA", faculty, null, decision.reason(), "",
                                Map.of("stage", "GIAO_VU_VONG_1", "DAO_TAO", "", "CTSV", "", "unitChecklist", "false", "specialistReviewed", "false")));
            }
        });
    }

    List<DossierVerification> listDossierVerifications(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        if (listWorkflowDossiers(actorAccountId).stream().noneMatch(item -> item.id() == dossierId))
            throw new BusinessException("Hồ sơ không thuộc phạm vi tài khoản này.");
        return store.query("""
                SELECT v.id_xac_minh,v.ma_don_vi_xac_minh,v.ket_qua,v.nhan_xet,v.minh_chung,
                       t.ho_ten,v.thoi_gian
                FROM xet_duyet_ho_so_thuc_tap v JOIN tai_khoan t ON t.id_tai_khoan=v.id_nguoi_xac_nhan
                WHERE v.id_ho_so=? ORDER BY v.id_xac_minh
                """, r -> new DossierVerification(r.getLong(1), r.getString(2), r.getString(3),
                r.getString(4), r.getString(5), r.getString(6), r.getTimestamp(7).toLocalDateTime()), dossierId);
    }

    void verifyDossier(long actorAccountId, long dossierId, String domain, VerificationDraft verification)
            throws SQLException, BusinessException {
        store.transaction(c -> {
            String role = "CTSV".equals(domain) ? "NHAN_VIEN_CTSV" : "NHAN_VIEN_DAO_TAO";
            String deputyRole = "CTSV".equals(domain) ? "PHO_PHONG_CTSV" : "PHO_PHONG_DAO_TAO";
            if ("DAO_TAO".equals(domain)) requireRole(c, actorAccountId, role, deputyRole);
            else if ("CTSV".equals(domain)) requireRole(c, actorAccountId, role, deputyRole);
            else throw new BusinessException("Đơn vị xác minh không hợp lệ.");
            try (var p = statement(c, "SELECT trang_thai FROM ho_so_thuc_tap WHERE id_ho_so=? FOR UPDATE", dossierId);
                 var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
                if (!"CHO_DUYET".equals(r.getString(1))) throw new BusinessException("Chỉ xác minh hồ sơ đang trong vòng tiếp nhận và kiểm tra.");
            }
            long faculty = scalarLong(c, "SELECT d.id_khoa " + DOSSIER + " WHERE h.id_ho_so=?", dossierId);
            long owner = scalarLong(c, "SELECT s.id_tai_khoan " + DOSSIER + " WHERE h.id_ho_so=?", dossierId);
            WorkflowEvidence.require(store, c, WorkflowPipeline.dossier(dossierId), verification.evidence());
            var next = WorkflowFlow.verified(store, store.pipeline().read(c, WorkflowPipeline.dossier(dossierId)),
                    actorAccountId, faculty, owner, domain, verification);
            try (var p = statement(c, """
                    INSERT INTO xet_duyet_ho_so_thuc_tap
                      (id_ho_so,ma_don_vi_xac_minh,ket_qua,nhan_xet,minh_chung,id_nguoi_xac_nhan,thoi_gian)
                    VALUES (?,?,?,?,?,?,CURRENT_TIMESTAMP)
                    """, dossierId, domain, next.get(domain),
                    verification.reason(), verification.evidence(), actorAccountId)) { p.executeUpdate(); }
            long roundId = scalarLong(c, "SELECT x.id_dot FROM ho_so_thuc_tap h JOIN xet_dieu_kien x ON x.id_xet=h.id_xet WHERE h.id_ho_so=?", dossierId);
            history(c, dossierId, roundId, actorAccountId, "XAC_MINH_" + domain,
                    verification.passed() ? "CHO_DUYET" : "CAN_BO_SUNG", verification.passed() ? "DAT" : "CAN_BO_SUNG",
                    verification.reason() + (verification.evidence().isBlank() ? "" : " | Minh chứng: " + verification.evidence()));
            store.pipeline().save(c, WorkflowPipeline.dossier(dossierId), next);
        });
    }

    void supplementDossier(long actorAccountId, long dossierId, String position, String description, String evidence)
            throws SQLException, BusinessException {
        store.transaction(c -> {
            long roundId;
            try (var p = statement(c, """
                    SELECT x.id_dot,h.trang_thai FROM ho_so_thuc_tap h
                    JOIN xet_dieu_kien x ON x.id_xet=h.id_xet
                    JOIN sinh_vien s ON s.id_sinh_vien=x.id_sinh_vien
                    WHERE h.id_ho_so=? AND s.id_tai_khoan=? FOR UPDATE
                    """, dossierId, actorAccountId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Hồ sơ không thuộc sinh viên đang đăng nhập.");
                roundId = r.getLong(1);
                if (!"CHO_DUYET".equals(r.getString(2))) throw new BusinessException("Hồ sơ không ở bước chờ bổ sung.");
            }
            var process = store.pipeline().read(c, WorkflowPipeline.dossier(dossierId));
            WorkflowPipeline.stage(process, "CHO_BO_SUNG");
            if (!process.get("deadline").isBlank() && java.time.LocalDate.parse(process.get("deadline")).isBefore(java.time.LocalDate.now()))
                throw new BusinessException("Đã hết hạn bổ sung; cần Giáo vụ gia hạn.");
            try (var p = statement(c, "UPDATE ho_so_thuc_tap SET vi_tri_cong_viec=?,mo_ta_cong_viec=? WHERE id_ho_so=?",
                    position, description, dossierId)) { p.executeUpdate(); }
            try (var p = statement(c, """
                    INSERT INTO xet_duyet_ho_so_thuc_tap
                      (id_ho_so,ma_don_vi_xac_minh,ket_qua,nhan_xet,minh_chung,id_nguoi_xac_nhan,thoi_gian)
                    VALUES (?,'SINH_VIEN','NOP_LAI','',?,?,CURRENT_TIMESTAMP)
                    """, dossierId, evidence, actorAccountId)) { p.executeUpdate(); }
            history(c, dossierId, roundId, actorAccountId, "BO_SUNG_HO_SO", "CAN_BO_SUNG", "CHO_DUYET", evidence);
            long faculty = scalarLong(c, "SELECT d.id_khoa " + DOSSIER + " WHERE h.id_ho_so=?", dossierId);
            store.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    WorkflowFlow.move(store, process, actorAccountId, "BO_SUNG_HO_SO", "GIAO_VU", faculty, null,
                            "Sinh viên nộp lại hồ sơ.", evidence,
                            Map.of("stage", "GIAO_VU_VONG_1", "DAO_TAO", "", "CTSV", "", "unitChecklist", "false", "specialistReviewed", "false")));
        });
    }

    void submit(long accountId, long roundId, long organisationId, String position, String description)
            throws SQLException, BusinessException {
        store.transaction(c -> {
            long reviewId;
            try (var p = statement(c, """
                SELECT x.id_xet FROM xet_dieu_kien x JOIN sinh_vien s ON s.id_sinh_vien=x.id_sinh_vien
                JOIN ke_hoach_va_dot_thuc_tap d ON d.id_dot=x.id_dot
                WHERE s.id_tai_khoan=? AND d.id_dot=? AND d.id_khoa=s.id_khoa
                  AND x.ket_luan='DAT' AND d.trang_thai='MO_DANG_KY'
                  AND CURRENT_TIMESTAMP BETWEEN d.mo_dang_ky AND d.dong_dang_ky
                FOR UPDATE
                """, accountId, roundId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Đợt đóng hoặc sinh viên chưa đủ điều kiện.");
                reviewId = r.getLong(1);
            }
            long student = scalarLong(c, "SELECT id_sinh_vien FROM sinh_vien WHERE id_tai_khoan=?", accountId);
            WorkflowFlow.requireQualified(store, student);
            if (organisationId > 0) {
                try (var p = statement(c, """
                    SELECT 1 FROM don_vi_thuc_tap WHERE id_don_vi_tt=? AND trang_thai='HOAT_DONG' FOR UPDATE
                    """, organisationId); var r = p.executeQuery()) {
                    if (!r.next()) throw new BusinessException("Đơn vị không hợp lệ.");
                }
            }
            String status = organisationId == 0 ? "CHO_GOI_DON_VI" : "CHO_DUYET";
            long id;
            try (var p = c.prepareStatement("""
                INSERT INTO ho_so_thuc_tap (id_xet,id_don_vi_tt,vi_tri_cong_viec,mo_ta_cong_viec,
                    trang_thai,ly_do_ngoai_le,ngay_nop) VALUES (?,?,?,?,?,'',CURRENT_TIMESTAMP)
                """, Statement.RETURN_GENERATED_KEYS)) {
                p.setLong(1, reviewId);
                if (organisationId == 0) p.setNull(2, Types.BIGINT); else p.setLong(2, organisationId);
                p.setString(3, position); p.setString(4, description); p.setString(5, status);
                try {
                    p.executeUpdate();
                } catch (SQLIntegrityConstraintViolationException e) {
                    if (e.getErrorCode() == 1062) throw new BusinessException("Đã có hồ sơ trong đợt.");
                    throw e;
                }
                try (var keys = p.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không đọc được mã hồ sơ.");
                    id = keys.getLong(1);
                }
            }
            history(c, id, roundId, accountId, "NOP_HO_SO", "", status, "");
            try (var p = statement(c, """
                    INSERT INTO xet_duyet_ho_so_thuc_tap
                      (id_ho_so,ma_don_vi_xac_minh,ket_qua,nhan_xet,minh_chung,id_nguoi_xac_nhan,thoi_gian)
                    VALUES (?,'SINH_VIEN','NOP_LAI','','Nộp hồ sơ lần đầu',?,CURRENT_TIMESTAMP)
                    """, id, accountId)) { p.executeUpdate(); }
            long faculty = scalarLong(c, "SELECT id_khoa FROM ke_hoach_va_dot_thuc_tap WHERE id_dot=?", roundId);
            store.pipeline().save(c, WorkflowPipeline.dossier(id), WorkflowFlow.submitted(store, accountId, faculty, description));
        });
    }

    void reviewDossier(long accountId, long dossierId, String comment)
            throws SQLException, BusinessException {
        store.transaction(c -> {
            long roundId;
            long departmentId;
            try (var p = statement(c, "SELECT d.id_dot,d.id_khoa,h.trang_thai " + DOSSIER
                    + " WHERE h.id_ho_so=? FOR UPDATE", dossierId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
                roundId = r.getLong(1);
                departmentId = r.getLong(2);
                if (!"CHO_DUYET".equals(r.getString(3)))
                    throw new BusinessException("Chỉ rà soát hồ sơ đang chờ Khoa duyệt.");
            }
            if (!hasBothCurrentVerifications(c, dossierId))
                throw new BusinessException("Phòng Đào tạo và CTSV phải hoàn tất hai xác minh độc lập trước khi Phó khoa rà soát.");
            try (var p = statement(c, """
                    SELECT 1 FROM vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan=v.id_tai_khoan
                    WHERE v.id_tai_khoan=? AND v.id_don_vi=? AND v.ma_vai_tro='PHO_KHOA'
                      AND t.trang_thai='HOAT_DONG' AND v.hieu_luc_tu<=CURRENT_DATE
                      AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE)
                    LIMIT 1
                    """, accountId, departmentId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Phó khoa chỉ được rà soát hồ sơ trong Khoa được phân công.");
            }
            history(c, dossierId, roundId, accountId, "RA_SOAT_DUYET_HO_SO", "CHO_DUYET", "CHO_DUYET", comment);
            store.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    WorkflowFlow.specialist(store, store.pipeline().read(c, WorkflowPipeline.dossier(dossierId)),
                            accountId, departmentId, comment));
        });
    }

    void decide(long accountId, long dossierId, boolean approve, String reason)
            throws SQLException, BusinessException {
        store.transaction(c -> {
            long roundId;
            long departmentId;
            try (var p = statement(c, "SELECT d.id_dot,h.trang_thai,d.id_khoa " + DOSSIER
                    + " WHERE h.id_ho_so=? AND " + HEAD_SCOPE + " FOR UPDATE", dossierId, accountId);
                 var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Hồ sơ không thuộc phạm vi duyệt.");
                if (!"CHO_DUYET".equals(r.getString(2)))
                    throw new BusinessException("Hồ sơ chưa ở trạng thái chờ duyệt.");
                roundId = r.getLong(1);
                departmentId = r.getLong(3);
            }
            if (!hasDeputyDeanDossierReview(c, dossierId, roundId, departmentId))
                throw new BusinessException("Phó khoa phải ghi ý kiến rà soát chuyên môn trước khi Trưởng khoa ra quyết định.");
            if (!hasBothCurrentVerifications(c, dossierId))
                throw new BusinessException("Phòng Đào tạo và CTSV phải xác minh đạt hồ sơ trước khi Trưởng khoa ra quyết định.");
            String status = approve ? "CHO_TIEP_NHAN" : "TU_CHOI";
            try (var p = statement(c, "UPDATE ho_so_thuc_tap SET trang_thai=?,ly_do_ngoai_le=? WHERE id_ho_so=?",
                    status, approve ? "" : reason, dossierId)) {
                p.executeUpdate();
            }
            history(c, dossierId, roundId, accountId, approve ? "PHE_DUYET" : "TU_CHOI", "CHO_DUYET", status, reason);
            long owner = scalarLong(c, "SELECT s.id_tai_khoan " + DOSSIER + " WHERE h.id_ho_so=?", dossierId);
            store.pipeline().save(c, WorkflowPipeline.dossier(dossierId),
                    WorkflowFlow.decided(store, store.pipeline().read(c, WorkflowPipeline.dossier(dossierId)),
                            accountId, departmentId, owner, approve, reason));
        });
    }

    private static void requireUnitScope(Connection c, long accountId, long unitId, String... roles)
            throws SQLException, BusinessException {
        String marks = String.join(",", java.util.Collections.nCopies(roles.length, "?"));
        try (var p = c.prepareStatement("""
                SELECT 1 FROM vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan=v.id_tai_khoan
                WHERE v.id_tai_khoan=? AND v.id_don_vi_tt=? AND t.trang_thai='HOAT_DONG'
                  AND v.ma_vai_tro IN (%s) AND v.hieu_luc_tu<=CURRENT_DATE
                  AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE) LIMIT 1
                """.formatted(marks))) {
            p.setLong(1, accountId); p.setLong(2, unitId);
            for (int i = 0; i < roles.length; i++) p.setString(i + 3, roles[i]);
            try (var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Tài khoản không thuộc đơn vị thực tập của hồ sơ này.");
            }
        }
    }

    private static void requireUnitAccountRole(Connection c, Long accountId, long unitId, String role)
            throws SQLException, BusinessException {
        if (accountId == null) throw new BusinessException("Chưa chọn người phụ trách.");
        try (var p = statement(c, """
                SELECT 1 FROM vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan=v.id_tai_khoan
                WHERE v.id_tai_khoan=? AND v.id_don_vi_tt=? AND v.ma_vai_tro=? AND t.trang_thai='HOAT_DONG'
                  AND v.hieu_luc_tu<=CURRENT_DATE AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE) LIMIT 1
                """, accountId, unitId, role); var r = p.executeQuery()) {
            if (!r.next()) throw new BusinessException("Người được chọn không có vai trò phù hợp trong đơn vị này.");
        }
    }

    private static long latestSubmissionMarker(Connection c, long dossierId) throws SQLException {
        return scalarLong(c, "SELECT COALESCE(MAX(id_xac_minh),0) FROM xet_duyet_ho_so_thuc_tap WHERE id_ho_so=? AND ma_don_vi_xac_minh='SINH_VIEN'", dossierId);
    }

    private static boolean hasBothCurrentVerifications(Connection c, long dossierId) throws SQLException {
        long marker = latestSubmissionMarker(c, dossierId);
        return scalarLong(c, """
                SELECT COUNT(*) FROM (
                  SELECT latest.ma_don_vi_xac_minh,latest.id_xac_minh FROM xet_duyet_ho_so_thuc_tap latest
                  WHERE latest.id_ho_so=? AND latest.ma_don_vi_xac_minh IN ('DAO_TAO','CTSV')
                    AND latest.id_xac_minh>? AND latest.id_xac_minh=(
                      SELECT MAX(v.id_xac_minh) FROM xet_duyet_ho_so_thuc_tap v
                      WHERE v.id_ho_so=latest.id_ho_so AND v.ma_don_vi_xac_minh=latest.ma_don_vi_xac_minh
                        AND v.id_xac_minh>?) AND latest.ket_qua='DAT'
                ) current_checks
                """, dossierId, marker, marker) == 2;
    }

    private static void requireDossierManager(Connection c, long accountId, long dossierId)
            throws SQLException, BusinessException {
        try {
            requireRole(c, accountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
            return;
        } catch (BusinessException ignored) {
            // A faculty head may manage dossiers only inside their active department scope.
        }
        try (var p = statement(c, """
                SELECT d.id_khoa FROM ho_so_thuc_tap h JOIN xet_dieu_kien x ON x.id_xet=h.id_xet
                JOIN ke_hoach_va_dot_thuc_tap d ON d.id_dot=x.id_dot WHERE h.id_ho_so=? FOR UPDATE
                """, dossierId); var r = p.executeQuery()) {
            if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
            requireDepartmentRole(c, accountId, r.getLong(1), "TRUONG_KHOA", "GIAO_VU");
        }
    }

    private boolean hasDeputyDeanDossierReview(Connection c, long dossierId, long roundId, long departmentId)
            throws SQLException {
        try (var p = statement(c, """
                SELECT 1 FROM lich_su_xu_ly l
                JOIN vai_tro_theo_pham_vi v ON v.id_tai_khoan=l.id_nguoi_xu_ly
                WHERE l.id_ho_so=? AND l.id_dot=? AND l.buoc_xu_ly='HO_SO'
                  AND l.hanh_dong='RA_SOAT_DUYET_HO_SO' AND v.ma_vai_tro='PHO_KHOA' AND v.id_don_vi=?
                  AND v.hieu_luc_tu<=DATE(l.thoi_gian)
                  AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=DATE(l.thoi_gian))
                LIMIT 1
                """, dossierId, roundId, departmentId); var r = p.executeQuery()) {
            return r.next();
        }
    }
}
