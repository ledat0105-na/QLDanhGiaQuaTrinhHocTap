package vn.quanlythuctap.server.model;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.WorkflowStore.CreditHistoryEntry;
import vn.quanlythuctap.server.model.WorkflowStore.CreditThreshold;
import vn.quanlythuctap.server.model.WorkflowStore.HandoffNotification;
import vn.quanlythuctap.server.model.WorkflowStore.StudentCreditRecord;

/**
 * Bounded context DAO cho quản lý ngưỡng tín chỉ ngành, hồ sơ tín chỉ sinh viên và thông báo bàn giao.
 * Tách từ {@link MysqlStore}, giữ nguyên toàn bộ quy tắc nghiệp vụ và SQL giao dịch.
 */
final class MysqlCreditNotificationDao {
    private final MysqlStore parent;

    MysqlCreditNotificationDao(MysqlStore parent) {
        this.parent = parent;
    }

    List<CreditThreshold> listCreditThresholds() throws SQLException {
        try (var c = parent.open(); var p = MysqlStore.statement(c, """
                SELECT c.nganh, c.so_tin_chi_yeu_cau, COALESCE(t.ho_ten, ''), c.cap_nhat_luc
                FROM cau_hinh_tin_chi_nganh c
                LEFT JOIN tai_khoan t ON t.id_tai_khoan = c.nguoi_cap_nhat
                ORDER BY c.nganh
                """); var r = p.executeQuery()) {
            var out = new ArrayList<CreditThreshold>();
            while (r.next()) {
                out.add(new CreditThreshold(r.getString(1), r.getInt(2), r.getString(3), MysqlStore.timestamp(r, 4)));
            }
            return List.copyOf(out);
        }
    }

    CreditThreshold saveCreditThreshold(long actorAccountId, String major, int requiredCredits)
            throws SQLException, BusinessException {
        var actor = parent.activeActor(actorAccountId);
        if (!"PHO_PHONG_DAO_TAO".equals(actor.role())) {
            throw new BusinessException("Chỉ Phó phòng Đào tạo mới có quyền cấu hình ngưỡng tín chỉ.");
        }
        if (major == null || major.isBlank()) throw new BusinessException("Chọn ngành cần cấu hình ngưỡng tín chỉ.");
        if (requiredCredits <= 0 || requiredCredits > 500) {
            throw new BusinessException("Ngưỡng tín chỉ yêu cầu phải từ 1 đến 500.");
        }
        String cleanMajor = major.trim();
        parent.transaction(c -> {
            try (var p = MysqlStore.statement(c, """
                    INSERT INTO cau_hinh_tin_chi_nganh (nganh, so_tin_chi_yeu_cau, nguoi_cap_nhat, cap_nhat_luc)
                    VALUES (?, ?, ?, CURRENT_TIMESTAMP)
                    ON DUPLICATE KEY UPDATE
                      so_tin_chi_yeu_cau = VALUES(so_tin_chi_yeu_cau),
                      nguoi_cap_nhat = VALUES(nguoi_cap_nhat),
                      cap_nhat_luc = CURRENT_TIMESTAMP
                    """, cleanMajor, requiredCredits, actorAccountId)) {
                p.executeUpdate();
            }
        });
        return new CreditThreshold(cleanMajor, requiredCredits, actor.fullName(), LocalDateTime.now());
    }

    List<StudentCreditRecord> listStudentCredits(String major, String className) throws SQLException {
        String m = major == null ? "" : major.trim();
        String cl = className == null ? "" : className.trim();
        try (var c = parent.open(); var p = MysqlStore.statement(c, """
                SELECT s.id_sinh_vien, s.ma_sinh_vien, tk.ho_ten, s.nganh, s.lop,
                       h.so_tin_chi, cfg.so_tin_chi_yeu_cau, h.trang_thai_xac_minh,
                       COALESCE(h.ghi_chu, ''), COALESCE(h.ten_nguoi_nhap, ''), h.thoi_gian_nhap,
                       COALESCE(h.ten_nguoi_xac_minh, ''), h.thoi_gian_xac_minh, COALESCE(h.phien_ban, 0)
                FROM sinh_vien s
                JOIN tai_khoan tk ON tk.id_tai_khoan = s.id_tai_khoan
                LEFT JOIN ho_so_tin_chi_sv h ON h.id_sinh_vien = s.id_sinh_vien
                LEFT JOIN cau_hinh_tin_chi_nganh cfg ON cfg.nganh = s.nganh
                WHERE s.trang_thai_hoc = 'DANG_HOC'
                  AND (? = '' OR LOWER(s.nganh) = LOWER(?))
                  AND (? = '' OR LOWER(s.lop) = LOWER(?))
                ORDER BY s.lop, s.ma_sinh_vien
                """, m, m, cl, cl); var r = p.executeQuery()) {
            var out = new ArrayList<StudentCreditRecord>();
            Integer envDefault = defaultEnvThreshold();
            while (r.next()) {
                Integer credits = r.getObject(6) == null ? null : Integer.valueOf(r.getInt(6));
                Integer threshold = r.getObject(7) == null ? envDefault : Integer.valueOf(r.getInt(7));
                String eval = credits == null ? "CHUA_NHAP"
                        : threshold == null ? "CAN_KIEM_TRA"
                        : credits >= threshold ? "DAT" : "KHONG_DAT";
                String verStatus = r.getString(8) == null ? "CHUA_XAC_MINH" : r.getString(8);
                out.add(new StudentCreditRecord(
                        r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5),
                        credits, threshold, eval, verStatus, r.getString(9), r.getString(10),
                        MysqlStore.timestamp(r, 11), r.getString(12), MysqlStore.timestamp(r, 13), r.getInt(14)
                ));
            }
            return List.copyOf(out);
        }
    }

    StudentCreditRecord saveStudentCredit(long actorAccountId, long studentId, Integer credits, String note)
            throws SQLException, BusinessException {
        var actor = parent.activeActor(actorAccountId);
        if (!"NHAN_VIEN_DAO_TAO".equals(actor.role())) {
            throw new BusinessException("Chỉ nhân viên Phòng Đào tạo mới được nhập số tín chỉ tích lũy.");
        }
        if (credits != null && credits < 0) {
            throw new BusinessException("Số tín chỉ tích lũy không được âm.");
        }
        String cleanNote = note == null ? "" : note.trim();
        final StudentCreditRecord[] holder = new StudentCreditRecord[1];
        parent.transaction(c -> {
            String studentCode, fullName, major, className;
            try (var p = MysqlStore.statement(c, """
                    SELECT s.ma_sinh_vien, tk.ho_ten, s.nganh, s.lop
                    FROM sinh_vien s
                    JOIN tai_khoan tk ON tk.id_tai_khoan = s.id_tai_khoan
                    WHERE s.id_sinh_vien = ? AND s.trang_thai_hoc = 'DANG_HOC'
                    FOR UPDATE
                    """, studentId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Sinh viên không tồn tại hoặc không còn đang học.");
                studentCode = r.getString(1); fullName = r.getString(2); major = r.getString(3); className = r.getString(4);
            }
            Integer oldCredits = null;
            int oldVersion = 0;
            String oldVerStatus = null;
            try (var p = MysqlStore.statement(c, "SELECT so_tin_chi, trang_thai_xac_minh, phien_ban FROM ho_so_tin_chi_sv WHERE id_sinh_vien = ? FOR UPDATE", studentId);
                 var r = p.executeQuery()) {
                if (r.next()) {
                    oldCredits = r.getObject(1) == null ? null : r.getInt(1);
                    oldVerStatus = r.getString(2);
                    oldVersion = r.getInt(3);
                }
            }
            if ("DA_XAC_MINH".equals(oldVerStatus)) {
                throw new BusinessException("Kết quả tín chỉ đã được Phó phòng Đào tạo xác minh; không thể ghi đè trực tiếp.");
            }
            Integer threshold = resolveDbThreshold(c, major);
            String result = credits == null ? "CHUA_NHAP"
                    : threshold == null ? "CAN_KIEM_TRA"
                    : credits >= threshold ? "DAT" : "KHONG_DAT";
            String verStatus = credits == null ? "CHUA_XAC_MINH" : "CHO_XAC_MINH";
            int nextVersion = oldVersion + 1;
            try (var p = MysqlStore.statement(c, """
                    INSERT INTO ho_so_tin_chi_sv
                      (id_sinh_vien, so_tin_chi, nguong_ap_dung, ket_qua_doi_chieu, trang_thai_xac_minh,
                       ghi_chu, nguoi_nhap, ten_nguoi_nhap, thoi_gian_nhap, nguoi_xac_minh, ten_nguoi_xac_minh, thoi_gian_xac_minh, phien_ban)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, NULL, '', NULL, ?)
                    ON DUPLICATE KEY UPDATE
                      so_tin_chi = VALUES(so_tin_chi),
                      nguong_ap_dung = VALUES(nguong_ap_dung),
                      ket_qua_doi_chieu = VALUES(ket_qua_doi_chieu),
                      trang_thai_xac_minh = VALUES(trang_thai_xac_minh),
                      ghi_chu = VALUES(ghi_chu),
                      nguoi_nhap = VALUES(nguoi_nhap),
                      ten_nguoi_nhap = VALUES(ten_nguoi_nhap),
                      thoi_gian_nhap = CURRENT_TIMESTAMP,
                      nguoi_xac_minh = NULL,
                      ten_nguoi_xac_minh = '',
                      thoi_gian_xac_minh = NULL,
                      phien_ban = phien_ban + 1
                    """, studentId, credits, threshold, result, verStatus, cleanNote, actorAccountId, actor.fullName(), nextVersion)) {
                p.executeUpdate();
            }
            String action = oldVersion == 0 ? "NHAP_TIN_CHI" : "CAP_NHAT_TIN_CHI";
            try (var p = MysqlStore.statement(c, """
                    INSERT INTO lich_su_tin_chi_sv
                      (id_sinh_vien, hanh_dong, so_tin_chi_cu, so_tin_chi_moi, ket_qua, trang_thai_xac_minh,
                       ghi_chu, id_nguoi_thuc_hien, ten_nguoi_thuc_hien, thoi_gian)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                    """, studentId, action, oldCredits, credits, result, verStatus, cleanNote, actorAccountId, actor.fullName())) {
                p.executeUpdate();
            }
            holder[0] = new StudentCreditRecord(studentId, studentCode, fullName, major, className, credits, threshold,
                    result, verStatus, cleanNote, actor.fullName(), LocalDateTime.now(), "", null, nextVersion);
        });
        syncCreditPipeline(actorAccountId, studentId, holder[0]);
        return holder[0];
    }

    StudentCreditRecord verifyStudentCredit(long actorAccountId, long studentId, boolean approved, String reason)
            throws SQLException, BusinessException {
        var actor = parent.activeActor(actorAccountId);
        if (!"PHO_PHONG_DAO_TAO".equals(actor.role())) {
            throw new BusinessException("Chỉ Phó phòng Đào tạo mới có quyền xác minh kết quả tín chỉ.");
        }
        String cleanReason = reason == null ? "" : reason.trim();
        if (!approved && cleanReason.isBlank()) {
            throw new BusinessException("Nhập lý do khi trả lại kết quả tín chỉ.");
        }
        final StudentCreditRecord[] holder = new StudentCreditRecord[1];
        parent.transaction(c -> {
            String studentCode, fullName, major, className;
            try (var p = MysqlStore.statement(c, """
                    SELECT s.ma_sinh_vien, tk.ho_ten, s.nganh, s.lop
                    FROM sinh_vien s JOIN tai_khoan tk ON tk.id_tai_khoan = s.id_tai_khoan
                    WHERE s.id_sinh_vien = ? FOR UPDATE
                    """, studentId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy sinh viên.");
                studentCode = r.getString(1); fullName = r.getString(2); major = r.getString(3); className = r.getString(4);
            }
            Integer credits;
            String note, enteredBy;
            LocalDateTime enteredAt;
            int version;
            try (var p = MysqlStore.statement(c, """
                    SELECT so_tin_chi, ghi_chu, ten_nguoi_nhap, thoi_gian_nhap, phien_ban
                    FROM ho_so_tin_chi_sv WHERE id_sinh_vien = ? FOR UPDATE
                    """, studentId); var r = p.executeQuery()) {
                if (!r.next() || r.getObject(1) == null) {
                    throw new BusinessException("Chưa có dữ liệu tín chỉ để xác minh.");
                }
                credits = r.getInt(1); note = r.getString(2); enteredBy = r.getString(3);
                enteredAt = MysqlStore.timestamp(r, 4); version = r.getInt(5);
            }
            Integer threshold = resolveDbThreshold(c, major);
            String result = threshold == null ? "CAN_KIEM_TRA" : credits >= threshold ? "DAT" : "KHONG_DAT";
            if (approved && !"DAT".equals(result)) {
                throw new BusinessException("Chỉ được xác minh đạt khi kết quả đối chiếu là ĐẠT.");
            }
            String verStatus = approved ? "DA_XAC_MINH" : "TU_CHOI";
            String mergedNote = cleanReason.isBlank() ? note : cleanReason;
            try (var p = MysqlStore.statement(c, """
                    UPDATE ho_so_tin_chi_sv
                    SET nguong_ap_dung = ?, ket_qua_doi_chieu = ?, trang_thai_xac_minh = ?, ghi_chu = ?,
                        nguoi_xac_minh = ?, ten_nguoi_xac_minh = ?, thoi_gian_xac_minh = CURRENT_TIMESTAMP,
                        phien_ban = phien_ban + 1
                    WHERE id_sinh_vien = ?
                    """, threshold, result, verStatus, mergedNote, actorAccountId, actor.fullName(), studentId)) {
                p.executeUpdate();
            }
            try (var p = MysqlStore.statement(c, """
                    INSERT INTO lich_su_tin_chi_sv
                      (id_sinh_vien, hanh_dong, so_tin_chi_cu, so_tin_chi_moi, ket_qua, trang_thai_xac_minh,
                       ghi_chu, id_nguoi_thuc_hien, ten_nguoi_thuc_hien, thoi_gian)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                    """, studentId, approved ? "XAC_MINH_DAT" : "TU_CHOI_XAC_MINH",
                    credits, credits, result, verStatus, mergedNote, actorAccountId, actor.fullName())) {
                p.executeUpdate();
            }
            holder[0] = new StudentCreditRecord(studentId, studentCode, fullName, major, className, credits, threshold,
                    result, verStatus, mergedNote, enteredBy, enteredAt, actor.fullName(), LocalDateTime.now(), version + 1);
        });
        syncCreditPipeline(actorAccountId, studentId, holder[0]);
        return holder[0];
    }

    List<CreditHistoryEntry> listCreditHistory(long studentId) throws SQLException {
        try (var c = parent.open(); var p = MysqlStore.statement(c, """
                SELECT id_lich_su, id_sinh_vien, hanh_dong, so_tin_chi_cu, so_tin_chi_moi, ket_qua,
                       trang_thai_xac_minh, ghi_chu, ten_nguoi_thuc_hien, thoi_gian
                FROM lich_su_tin_chi_sv
                WHERE id_sinh_vien = ?
                ORDER BY id_lich_su DESC
                """, studentId); var r = p.executeQuery()) {
            var out = new ArrayList<CreditHistoryEntry>();
            while (r.next()) {
                out.add(new CreditHistoryEntry(
                        r.getLong(1), r.getLong(2), r.getString(3),
                        r.getObject(4) == null ? null : r.getInt(4),
                        r.getObject(5) == null ? null : r.getInt(5),
                        r.getString(6), r.getString(7), r.getString(8), r.getString(9), MysqlStore.timestamp(r, 10)
                ));
            }
            return List.copyOf(out);
        }
    }

    void recordTransferNotification(Connection c, String key, WorkflowPipeline.Transfer t) throws SQLException {
        if (c == null) return;
        String targetType = key.startsWith("student:") ? "SINH_VIEN" : key.startsWith("round:") ? "DOT" : "HO_SO";
        long targetId = Long.parseLong(key.substring(key.indexOf(':') + 1));
        try (var p = MysqlStore.statement(c, """
                UPDATE thong_bao_ban_giao
                SET da_doc = 1, doc_luc = CURRENT_TIMESTAMP
                WHERE id_nguoi_nhan = ? AND loai_doi_tuong = ? AND id_doi_tuong = ? AND da_doc = 0
                """, t.senderId(), targetType, targetId)) {
            p.executeUpdate();
        }
        String stageText = t.toStage().isBlank() ? t.action() : t.toStage();
        String title = "Cần xử lý (" + targetType + " #" + targetId + "): " + stageText;
        String msg = t.senderName() + " đã chuyển bước " + t.action()
                + (t.note().isBlank() ? "" : " — " + t.note());
        for (var r : t.recipients()) {
            if (r.accountId() == t.senderId()) continue;
            try (var p = MysqlStore.statement(c, """
                    INSERT INTO thong_bao_ban_giao
                      (id_nguoi_nhan, vai_tro_nhan, id_nguoi_gui, ten_nguoi_gui, loai_doi_tuong,
                       id_doi_tuong, hanh_dong, tieu_de, noi_dung, da_doc, tao_luc)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, CURRENT_TIMESTAMP)
                    """, r.accountId(), r.role(), t.senderId(), t.senderName(), targetType, targetId, t.action(), title, msg)) {
                p.executeUpdate();
            }
        }
    }

    List<HandoffNotification> listNotifications(long accountId) throws SQLException {
        try (var c = parent.open(); var p = MysqlStore.statement(c, """
                SELECT id_thong_bao, id_nguoi_nhan, vai_tro_nhan, id_nguoi_gui, ten_nguoi_gui,
                       loai_doi_tuong, id_doi_tuong, hanh_dong, tieu_de, noi_dung, da_doc, tao_luc
                FROM thong_bao_ban_giao
                WHERE id_nguoi_nhan = ?
                ORDER BY id_thong_bao DESC
                LIMIT 50
                """, accountId); var r = p.executeQuery()) {
            var out = new ArrayList<HandoffNotification>();
            while (r.next()) {
                out.add(new HandoffNotification(
                        r.getLong(1), r.getLong(2), r.getString(3), r.getLong(4), r.getString(5),
                        r.getString(6), r.getLong(7), r.getString(8), r.getString(9), r.getString(10),
                        r.getBoolean(11), MysqlStore.timestamp(r, 12)
                ));
            }
            return List.copyOf(out);
        }
    }

    void markNotificationsRead(long accountId, Long notificationId) throws SQLException {
        try (var c = parent.open()) {
            if (notificationId == null) {
                try (var p = MysqlStore.statement(c, "UPDATE thong_bao_ban_giao SET da_doc=1, doc_luc=CURRENT_TIMESTAMP WHERE id_nguoi_nhan=? AND da_doc=0", accountId)) {
                    p.executeUpdate();
                }
            } else {
                try (var p = MysqlStore.statement(c, "UPDATE thong_bao_ban_giao SET da_doc=1, doc_luc=CURRENT_TIMESTAMP WHERE id_nguoi_nhan=? AND id_thong_bao=?", accountId, notificationId)) {
                    p.executeUpdate();
                }
            }
        }
    }

    private Integer resolveDbThreshold(Connection c, String major) throws SQLException {
        if (major != null && !major.isBlank()) {
            try (var p = MysqlStore.statement(c, "SELECT so_tin_chi_yeu_cau FROM cau_hinh_tin_chi_nganh WHERE LOWER(nganh) = LOWER(?)", major.trim());
                 var r = p.executeQuery()) {
                if (r.next()) return r.getInt(1);
            }
        }
        return defaultEnvThreshold();
    }

    private static Integer defaultEnvThreshold() {
        String env = System.getenv("INTERNSHIP_DEFAULT_MIN_CREDITS");
        if (env != null && !env.isBlank()) {
            try {
                int v = Integer.parseInt(env.trim());
                if (v > 0) return v;
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private void syncCreditPipeline(long actorId, long studentId, StudentCreditRecord rec)
            throws SQLException, BusinessException {
        var actor = parent.activeActor(actorId);
        String targetRole = "CHO_XAC_MINH".equals(rec.verificationStatus()) ? "PHO_PHONG_DAO_TAO" : "NHAN_VIEN_DAO_TAO";
        List<WorkflowPipeline.Recipient> recipients;
        try {
            recipients = WorkflowFlow.recipients(parent, targetRole, null, null);
        } catch (BusinessException ignored) {
            recipients = List.of(new WorkflowPipeline.Recipient(actor.id(), actor.fullName(), actor.role(), actor.facultyId(), actor.internshipUnitId()));
        }
        final List<WorkflowPipeline.Recipient> finalRecipients = recipients;
        parent.pipeline().change(WorkflowPipeline.student(studentId), (c, old) -> {
            var values = new HashMap<String, String>();
            values.put("credits", rec.credits() == null ? "" : Integer.toString(rec.credits()));
            values.put("creditThreshold", rec.requiredCredits() == null ? "" : Integer.toString(rec.requiredCredits()));
            values.put("creditResult", rec.result());
            values.put("creditVerified", rec.verificationStatus());
            return old.transfer(actor, "CAP_NHAT_TIN_CHI", finalRecipients, rec.note(), "", values);
        });
    }
}
