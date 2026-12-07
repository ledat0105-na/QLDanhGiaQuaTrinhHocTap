package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.InternshipStore.Account;
import vn.quanlythuctap.server.model.WorkflowStore.CreditHistoryEntry;
import vn.quanlythuctap.server.model.WorkflowStore.CreditThreshold;
import vn.quanlythuctap.server.model.WorkflowStore.HandoffNotification;
import vn.quanlythuctap.server.model.WorkflowStore.StudentCreditRecord;
import vn.quanlythuctap.server.model.WorkflowStore.StudentProfile;

/**
 * Bounded context in-memory store cho ngưỡng tín chỉ ngành, hồ sơ tín chỉ sinh viên và thông báo bàn giao (profile demo).
 * Đối xứng với {@link MysqlCreditNotificationDao}, tách từ {@link DemoStore}.
 */
final class DemoCreditNotificationStore {
    private final DemoStore parent;
    private final Map<String, CreditThreshold> creditThresholds = new HashMap<>();
    private final Map<Long, StudentCreditRecord> studentCredits = new HashMap<>();
    private final Map<Long, ArrayList<CreditHistoryEntry>> creditHistories = new HashMap<>();
    private final ArrayList<HandoffNotification> notifications = new ArrayList<>();
    private long nextCreditHistoryId = 1;
    private long nextNotificationId = 1;

    DemoCreditNotificationStore(DemoStore parent) {
        this.parent = parent;
    }

    List<CreditThreshold> listCreditThresholds() {
        return creditThresholds.values().stream()
                .sorted(Comparator.comparing(CreditThreshold::major))
                .toList();
    }

    CreditThreshold saveCreditThreshold(long actorAccountId, String major, int requiredCredits)
            throws BusinessException {
        parent.requireRole(actorAccountId, "PHO_PHONG_DAO_TAO");
        if (major == null || major.isBlank()) throw new BusinessException("Chọn ngành cần cấu hình ngưỡng tín chỉ.");
        if (requiredCredits <= 0 || requiredCredits > 500) {
            throw new BusinessException("Ngưỡng tín chỉ yêu cầu phải từ 1 đến 500.");
        }
        String cleanMajor = major.trim();
        Account actor = parent.byId(actorAccountId);
        CreditThreshold saved = new CreditThreshold(cleanMajor, requiredCredits, actor.name(), LocalDateTime.now());
        creditThresholds.put(cleanMajor, saved);
        return saved;
    }

    List<StudentCreditRecord> listStudentCredits(String major, String className) {
        String m = major == null ? "" : major.trim();
        String c = className == null ? "" : className.trim();
        return parent.studentProfiles().values().stream()
                .filter(p -> "DANG_HOC".equals(p.studyStatus()))
                .filter(p -> m.isEmpty() || p.major().equalsIgnoreCase(m))
                .filter(p -> c.isEmpty() || p.className().equalsIgnoreCase(c))
                .sorted(Comparator.comparing(StudentProfile::className).thenComparing(StudentProfile::studentCode))
                .map(p -> {
                    StudentCreditRecord existing = studentCredits.get(p.id());
                    Integer threshold = resolveThreshold(p.major());
                    if (existing == null) {
                        return new StudentCreditRecord(p.id(), p.studentCode(), p.fullName(), p.major(), p.className(),
                                null, threshold, "CHUA_NHAP", "CHUA_XAC_MINH", "", "", null, "", null, 0);
                    }
                    String eval = existing.credits() == null ? "CHUA_NHAP"
                            : threshold == null ? "CAN_KIEM_TRA"
                            : existing.credits() >= threshold ? "DAT" : "KHONG_DAT";
                    return new StudentCreditRecord(p.id(), p.studentCode(), p.fullName(), p.major(), p.className(),
                            existing.credits(), threshold, eval, existing.verificationStatus(), existing.note(),
                            existing.enteredBy(), existing.enteredAt(), existing.verifiedBy(), existing.verifiedAt(),
                            existing.version());
                })
                .toList();
    }

    StudentCreditRecord saveStudentCredit(long actorAccountId, long studentId, Integer credits, String note)
            throws SQLException, BusinessException {
        parent.requireRole(actorAccountId, "NHAN_VIEN_DAO_TAO");
        StudentProfile student = parent.studentProfiles().get(studentId);
        if (student == null || !"DANG_HOC".equals(student.studyStatus())) {
            throw new BusinessException("Sinh viên không tồn tại hoặc không còn đang học.");
        }
        if (credits != null && credits < 0) {
            throw new BusinessException("Số tín chỉ tích lũy không được âm.");
        }
        StudentCreditRecord old = studentCredits.get(studentId);
        if (old != null && "DA_XAC_MINH".equals(old.verificationStatus())) {
            throw new BusinessException("Kết quả tín chỉ đã được Phó phòng Đào tạo xác minh; không thể ghi đè trực tiếp.");
        }
        Integer threshold = resolveThreshold(student.major());
        String result = credits == null ? "CHUA_NHAP"
                : threshold == null ? "CAN_KIEM_TRA"
                : credits >= threshold ? "DAT" : "KHONG_DAT";
        String verStatus = credits == null ? "CHUA_XAC_MINH" : "CHO_XAC_MINH";
        String cleanNote = note == null ? "" : note.trim();
        Account actor = parent.byId(actorAccountId);
        LocalDateTime now = LocalDateTime.now();
        int nextVersion = old == null ? 1 : old.version() + 1;
        StudentCreditRecord updated = new StudentCreditRecord(
                student.id(), student.studentCode(), student.fullName(), student.major(), student.className(),
                credits, threshold, result, verStatus, cleanNote, actor.name(), now, "", null, nextVersion);
        studentCredits.put(studentId, updated);
        String action = old == null ? "NHAP_TIN_CHI" : "CAP_NHAT_TIN_CHI";
        creditHistories.computeIfAbsent(studentId, k -> new ArrayList<>())
                .add(new CreditHistoryEntry(nextCreditHistoryId++, studentId, action,
                        old == null ? null : old.credits(), credits, result, verStatus, cleanNote, actor.name(), now));
        syncCreditPipeline(actorAccountId, student, updated);
        return updated;
    }

    StudentCreditRecord verifyStudentCredit(long actorAccountId, long studentId, boolean approved, String reason)
            throws SQLException, BusinessException {
        parent.requireRole(actorAccountId, "PHO_PHONG_DAO_TAO");
        StudentProfile student = parent.studentProfiles().get(studentId);
        if (student == null) throw new BusinessException("Không tìm thấy sinh viên.");
        StudentCreditRecord old = studentCredits.get(studentId);
        if (old == null || old.credits() == null || "CHUA_NHAP".equals(old.result())) {
            throw new BusinessException("Chưa có dữ liệu tín chỉ để xác minh.");
        }
        Integer threshold = resolveThreshold(student.major());
        String currentResult = threshold == null ? "CAN_KIEM_TRA"
                : old.credits() >= threshold ? "DAT" : "KHONG_DAT";
        if (approved && !"DAT".equals(currentResult)) {
            throw new BusinessException("Chỉ được xác minh đạt khi kết quả đối chiếu là ĐẠT.");
        }
        String cleanReason = reason == null ? "" : reason.trim();
        if (!approved && cleanReason.isBlank()) {
            throw new BusinessException("Nhập lý do khi trả lại kết quả tín chỉ.");
        }
        Account actor = parent.byId(actorAccountId);
        LocalDateTime now = LocalDateTime.now();
        String verStatus = approved ? "DA_XAC_MINH" : "TU_CHOI";
        String mergedNote = cleanReason.isBlank() ? old.note() : cleanReason;
        StudentCreditRecord updated = new StudentCreditRecord(
                student.id(), student.studentCode(), student.fullName(), student.major(), student.className(),
                old.credits(), threshold, currentResult, verStatus, mergedNote,
                old.enteredBy(), old.enteredAt(), actor.name(), now, old.version() + 1);
        studentCredits.put(studentId, updated);
        creditHistories.computeIfAbsent(studentId, k -> new ArrayList<>())
                .add(new CreditHistoryEntry(nextCreditHistoryId++, studentId,
                        approved ? "XAC_MINH_DAT" : "TU_CHOI_XAC_MINH",
                        old.credits(), old.credits(), currentResult, verStatus, mergedNote, actor.name(), now));
        syncCreditPipeline(actorAccountId, student, updated);
        return updated;
    }

    List<CreditHistoryEntry> listCreditHistory(long studentId) {
        return List.copyOf(creditHistories.getOrDefault(studentId, new ArrayList<>()));
    }

    void recordTransferNotification(String key, WorkflowPipeline.Transfer t) {
        String targetType = key.startsWith("student:") ? "SINH_VIEN" : key.startsWith("round:") ? "DOT" : "HO_SO";
        long targetId = Long.parseLong(key.substring(key.indexOf(':') + 1));
        for (int i = 0; i < notifications.size(); i++) {
            var n = notifications.get(i);
            if (!n.read() && n.recipientAccountId() == t.senderId()
                    && n.targetType().equals(targetType) && n.targetId() == targetId) {
                notifications.set(i, new HandoffNotification(n.id(), n.recipientAccountId(), n.recipientRole(),
                        n.senderAccountId(), n.senderName(), n.targetType(), n.targetId(), n.action(),
                        n.title(), n.message(), true, n.createdAt()));
            }
        }
        String stageText = t.toStage().isBlank() ? t.action() : t.toStage();
        String title = "Cần xử lý (" + targetType + " #" + targetId + "): " + stageText;
        String msg = t.senderName() + " đã chuyển bước " + t.action()
                + (t.note().isBlank() ? "" : " — " + t.note());
        LocalDateTime now = LocalDateTime.now();
        for (var r : t.recipients()) {
            if (r.accountId() == t.senderId()) continue;
            notifications.add(new HandoffNotification(nextNotificationId++, r.accountId(), r.role(),
                    t.senderId(), t.senderName(), targetType, targetId, t.action(), title, msg, false, now));
        }
    }

    List<HandoffNotification> listNotifications(long accountId) {
        return notifications.stream()
                .filter(n -> n.recipientAccountId() == accountId)
                .sorted(Comparator.comparingLong(HandoffNotification::id).reversed())
                .limit(50)
                .toList();
    }

    void markNotificationsRead(long accountId, Long notificationId) {
        for (int i = 0; i < notifications.size(); i++) {
            var n = notifications.get(i);
            if (n.recipientAccountId() == accountId && !n.read()
                    && (notificationId == null || n.id() == notificationId)) {
                notifications.set(i, new HandoffNotification(n.id(), n.recipientAccountId(), n.recipientRole(),
                        n.senderAccountId(), n.senderName(), n.targetType(), n.targetId(), n.action(),
                        n.title(), n.message(), true, n.createdAt()));
            }
        }
    }

    private Integer resolveThreshold(String major) {
        if (major != null) {
            CreditThreshold cfg = creditThresholds.get(major.trim());
            if (cfg != null) return cfg.requiredCredits();
        }
        String env = System.getenv("INTERNSHIP_DEFAULT_MIN_CREDITS");
        if (env != null && !env.isBlank()) {
            try {
                int v = Integer.parseInt(env.trim());
                if (v > 0) return v;
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private void syncCreditPipeline(long actorId, StudentProfile student, StudentCreditRecord rec)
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
        parent.pipeline().change(WorkflowPipeline.student(student.id()), (c, old) -> {
            var values = new HashMap<String, String>();
            values.put("credits", rec.credits() == null ? "" : Integer.toString(rec.credits()));
            values.put("creditThreshold", rec.requiredCredits() == null ? "" : Integer.toString(rec.requiredCredits()));
            values.put("creditResult", rec.result());
            values.put("creditVerified", rec.verificationStatus());
            return old.transfer(actor, "CAP_NHAT_TIN_CHI", finalRecipients, rec.note(), "", values);
        });
    }
}
