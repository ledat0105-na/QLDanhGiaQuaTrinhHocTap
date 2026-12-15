package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.client.ui.Icons;
import vn.quanlythuctap.client.ui.PillBadge;
import vn.quanlythuctap.client.ui.RoundedPanel;
import vn.quanlythuctap.client.ui.UiDialog;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.List;

/**
 * Swing window for Phase 5 Tracking & Evaluation over Unified Socket (port 9443).
 * Covers: Rubric criteria, schedules, logs & attendance, comment sheet & score sheet.
 */
final class TrackingWindow extends JFrame {
    record Option(long id, String label, long extraId) {
        @Override public String toString() { return label; }
    }

    private static final Set<String> CRITERIA_EDIT_ROLES = Set.of(
            "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
    private static final Set<String> SCHEDULE_EDIT_ROLES = Set.of(
            "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP", "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
    private static final Set<String> LOG_CONFIRM_ROLES = Set.of(
            "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "GIANG_VIEN_HUONG_DAN");
    private static final Set<String> EVAL_EDIT_ROLES = Set.of(
            "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "DON_VI_THUC_TAP", "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");

    private final Session actor;
    private final UnifiedSocketClient socket;
    private final Runnable onChanged;

    private final JComboBox<Option> dossierCombo = new JComboBox<>();
    private final JComboBox<Option> roundCombo = new JComboBox<>();
    private final JButton refreshBtn = new JButton("Tải lại");
    final JButton viewEvidenceBtn = new JButton("Xem / Tải minh chứng");
    private final JButton backBtn = new JButton("\u2190 Quay lại");
    private final JLabel statusLabel = new JLabel("Sẵn sàng");
    final JTabbedPane tabs = new JTabbedPane();

    // Tab 1: Rubric criteria
    private final DefaultTableModel criteriaModel = new DefaultTableModel(
            new String[]{"Tên tiêu chí", "Điểm tối đa", "Trọng số (%)", "Thứ tự"}, 0) {
        @Override public boolean isCellEditable(int row, int col) { return CRITERIA_EDIT_ROLES.contains(actor.role()); }
    };
    private final JTable criteriaTable = new JTable(criteriaModel);
    private final JLabel totalWeightLabel = new JLabel("Tổng trọng số: 0%");
    final JButton addCriterionBtn = new JButton("Thêm tiêu chí");
    final JButton removeCriterionBtn = new JButton("Xóa dòng");
    final JButton saveCriteriaBtn = new JButton("Lưu tiêu chí (tổng 100%)");

    // Tab 2: Schedules
    private final DefaultTableModel scheduleModel = new DefaultTableModel(
            new String[]{"ID", "Từ ngày", "Đến ngày", "Nhiệm vụ", "Sản phẩm dự kiến", "Trạng thái", "Quá hạn"}, 0) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };
    private final JTable scheduleTable = new JTable(scheduleModel);
    final JButton addScheduleBtn = new JButton("Thêm lịch thực tập");
    final JButton updateScheduleBtn = new JButton("Cập nhật lịch");
    final JButton completeScheduleBtn = new JButton("Đánh dấu HOÀN THÀNH");

    // Tab 3: Logs & Attendance
    private final DefaultTableModel logModel = new DefaultTableModel(
            new String[]{"ID", "Ngày", "Nhiệm vụ lịch", "Nội dung", "Kết quả", "Minh chứng", "Chuyên cần", "Nhận xét", "Người xác nhận"}, 0) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };
    private final JTable logTable = new JTable(logModel);
    private final JLabel attendanceSummaryLabel = new JLabel("Chuyên cần: chưa có dữ liệu");
    final JButton addLogBtn = new JButton("Ghi nhật ký mới");
    final JButton confirmLogBtn = new JButton("Xác nhận & chấm chuyên cần");
    final JButton viewLogEvidenceBtn = new JButton("Xem minh chứng dòng chọn");

    // Tab 4: Comment & Score sheets
    private final JTextArea commentSheetArea = new JTextArea(4, 60);
    private final JLabel commentStatusLabel = new JLabel("Phiếu nhận xét: chưa có");
    final JButton saveCommentDraftBtn = new JButton("Lưu nháp nhận xét");
    final JButton submitCommentBtn = new JButton("Nộp phiếu nhận xét");
    private final DefaultTableModel scoreModel = new DefaultTableModel(
            new String[]{"ID", "Tiêu chí", "Điểm tối đa", "Trọng số (%)", "Điểm (trống ≠ 0)", "Nhận xét"}, 0) {
        @Override public boolean isCellEditable(int row, int col) {
            return EVAL_EDIT_ROLES.contains(actor.role()) && (col == 4 || col == 5);
        }
    };
    private final JTable scoreTable = new JTable(scoreModel);
    private final JTextField scoreCommentField = new JTextField(32);
    private final JLabel scoreStatusLabel = new JLabel("Phiếu điểm: chưa có");
    final JButton saveScoreDraftBtn = new JButton("Lưu nháp phiếu điểm");
    final JButton submitScoreBtn = new JButton("Nộp phiếu điểm");

    private boolean loadingSelectors;

    TrackingWindow(Session actor, UnifiedSocketClient socket, Runnable onChanged) {
        super("Theo dõi & Đánh giá thực tập · " + actor.name());
        this.actor = actor;
        this.socket = socket;
        this.onChanged = onChanged == null ? () -> {} : onChanged;

        UiTheme.installGlobalDefaults();
        getContentPane().setBackground(UiTheme.BG_APP);
        UiTheme.styleCombo(roundCombo);
        UiTheme.styleCombo(dossierCombo);
        UiTheme.styleSecondaryButton(refreshBtn);
        UiTheme.styleSecondaryButton(viewEvidenceBtn);
        UiTheme.styleSecondaryButton(backBtn);
        viewEvidenceBtn.setEnabled(false);
        backBtn.addActionListener(e -> dispose());

        var header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(UiTheme.BG_HEADER);
        header.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        var left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        left.add(backBtn);
        left.add(new JLabel(Icons.logo(28)));
        var title = new JLabel("Theo dõi & Đánh giá thực tập · " + actor.name());
        title.setFont(UiTheme.FONT_SUBTITLE);
        title.setForeground(Color.WHITE);
        left.add(title);
        header.add(left, BorderLayout.WEST);
        var right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(new PillBadge(actor.role(), vn.quanlythuctap.client.ui.UiTheme.Tone.INFO));
        header.add(right, BorderLayout.EAST);

        var bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        bar.setBackground(UiTheme.BG_CARD);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER));
        bar.add(new JLabel("Đợt:"));
        bar.add(roundCombo);
        bar.add(new JLabel("Hồ sơ:"));
        bar.add(dossierCombo);
        bar.add(refreshBtn);
        bar.add(viewEvidenceBtn);

        var north = new JPanel(new BorderLayout());
        north.add(header, BorderLayout.NORTH);
        north.add(bar, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        tabs.addTab("Tiêu chí chấm điểm", buildCriteriaTab());
        tabs.addTab("Lịch thực tập", buildSchedulesTab());
        tabs.addTab("Nhật ký & Chuyên cần", buildLogsTab());
        tabs.addTab("Đánh giá (Nhận xét & Điểm)", buildEvaluationsTab());
        add(tabs, BorderLayout.CENTER);

        statusLabel.setOpaque(true);
        statusLabel.setBackground(UiTheme.BG_CARD);
        statusLabel.setForeground(UiTheme.TEXT_SECONDARY);
        statusLabel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER),
                BorderFactory.createEmptyBorder(8, 16, 8, 16)));
        add(statusLabel, BorderLayout.SOUTH);

        setSize(1180, 720);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        refreshBtn.addActionListener(e -> loadSelectors());
        viewEvidenceBtn.addActionListener(e -> openDossierEvidence());
        roundCombo.addActionListener(e -> { if (!loadingSelectors) loadCriteria(); });
        dossierCombo.addActionListener(e -> { if (!loadingSelectors) onDossierSelected(); });

        loadSelectors();
    }

    private JPanel buildCriteriaTab() {
        var panel = new RoundedPanel(new BorderLayout(8, 8), UiTheme.SP_2);
        UiTheme.styleTable(criteriaTable, 7, 8);
        criteriaModel.addTableModelListener(e -> updateTotalWeight());
        boolean canEdit = CRITERIA_EDIT_ROLES.contains(actor.role());
        UiTheme.styleSecondaryButton(addCriterionBtn);
        UiTheme.styleDangerButton(removeCriterionBtn);
        UiTheme.stylePrimaryButton(saveCriteriaBtn);
        addCriterionBtn.setVisible(canEdit);
        removeCriterionBtn.setVisible(canEdit);
        saveCriteriaBtn.setVisible(canEdit);

        var top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.setOpaque(false);
        top.add(totalWeightLabel);
        top.add(addCriterionBtn);
        top.add(removeCriterionBtn);
        top.add(saveCriteriaBtn);
        panel.add(top, BorderLayout.NORTH);
        var scroll = new JScrollPane(criteriaTable);
        UiTheme.styleScroll(scroll);
        panel.add(scroll, BorderLayout.CENTER);

        addCriterionBtn.addActionListener(e -> criteriaModel.addRow(new Object[]{
                "Tiêu chí " + (criteriaModel.getRowCount() + 1), "10", "25", String.valueOf(criteriaModel.getRowCount() + 1)
        }));
        removeCriterionBtn.addActionListener(e -> {
            int row = criteriaTable.getSelectedRow();
            if (row >= 0) criteriaModel.removeRow(row);
        });
        saveCriteriaBtn.addActionListener(e -> saveCriteria());
        return panel;
    }

    private void updateTotalWeight() {
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < criteriaModel.getRowCount(); i++) {
            Object raw = criteriaModel.getValueAt(i, 2);
            if (raw != null && !raw.toString().trim().isEmpty()) {
                try { sum = sum.add(new BigDecimal(raw.toString().trim())); } catch (NumberFormatException ignored) {}
            }
        }
        totalWeightLabel.setText("Tổng trọng số: " + sum.stripTrailingZeros().toPlainString() + "%");
        totalWeightLabel.setForeground(sum.compareTo(new BigDecimal("100")) == 0
                ? new Color(22, 163, 74) : UiTheme.WARNING);
    }

    private long selectedRoundId() {
        var opt = (Option) roundCombo.getSelectedItem();
        return opt == null ? 0L : opt.id();
    }

    private long selectedDossierId() {
        var opt = (Option) dossierCombo.getSelectedItem();
        return opt == null ? 0L : opt.id();
    }

    private void loadSelectors() {
        work(() -> {
            JsonNode cases = socket.send("WF_CASES", actor.token(), null).payload();
            JsonNode rounds = null;
            try {
                rounds = socket.send("WF_ROUNDS", actor.token(), null).payload();
            } catch (Exception ignored) {
                // Some roles only have access to their dossiers
            }
            return Map.of("cases", cases, "rounds", rounds == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance() : rounds);
        }, data -> {
            loadingSelectors = true;
            long prevRound = selectedRoundId();
            long prevDossier = selectedDossierId();
            roundCombo.removeAllItems();
            dossierCombo.removeAllItems();
            var seenRounds = new LinkedHashMap<Long, String>();
            JsonNode roundsNode = data.get("rounds");
            if (roundsNode != null && roundsNode.isArray()) {
                for (JsonNode r : roundsNode) {
                    long rid = r.path("id").asLong();
                    if (rid > 0) seenRounds.put(rid, "#" + rid + " · " + r.path("name").asText());
                }
            }
            JsonNode casesNode = data.get("cases");
            if (casesNode != null && casesNode.isArray()) {
                for (JsonNode c : casesNode) {
                    JsonNode d = c.path("dossier");
                    long did = d.path("id").asLong();
                    long rid = d.path("roundId").asLong();
                    String label = "HS #" + did + " · " + d.path("studentCode").asText()
                            + " · " + d.path("studentName").asText() + " [" + d.path("status").asText() + "]";
                    dossierCombo.addItem(new Option(did, label, rid));
                    if (rid > 0 && !seenRounds.containsKey(rid)) {
                        seenRounds.put(rid, "#" + rid + " · " + d.path("roundName").asText("Đợt " + rid));
                    }
                }
            }
            for (var e : seenRounds.entrySet()) {
                roundCombo.addItem(new Option(e.getKey(), e.getValue(), 0));
            }
            selectById(roundCombo, prevRound);
            selectById(dossierCombo, prevDossier);
            loadingSelectors = false;
            loadCriteria();
            onDossierSelected();
        });
    }

    private static void selectById(JComboBox<Option> combo, long id) {
        if (id <= 0) return;
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (combo.getItemAt(i).id() == id) {
                combo.setSelectedIndex(i);
                return;
            }
        }
    }

    private void onDossierSelected() {
        var opt = (Option) dossierCombo.getSelectedItem();
        viewEvidenceBtn.setEnabled(opt != null && opt.id() > 0);
        if (opt != null && opt.extraId() > 0 && selectedRoundId() != opt.extraId()) {
            loadingSelectors = true;
            selectById(roundCombo, opt.extraId());
            loadingSelectors = false;
            loadCriteria();
        }
        loadSchedules();
        loadLogs();
        loadEvaluations();
    }

    private JPanel buildEvaluationsTab() {
        boolean canEdit = EVAL_EDIT_ROLES.contains(actor.role());
        var commentPanel = new RoundedPanel(new BorderLayout(6, 6), UiTheme.SP_2);
        commentSheetArea.setLineWrap(true);
        commentSheetArea.setWrapStyleWord(true);
        commentSheetArea.setEditable(canEdit);
        UiTheme.styleSecondaryButton(saveCommentDraftBtn);
        UiTheme.stylePrimaryButton(submitCommentBtn);
        saveCommentDraftBtn.setVisible(canEdit);
        submitCommentBtn.setVisible(canEdit);
        var commentTop = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        commentTop.setOpaque(false);
        commentTop.add(commentStatusLabel);
        commentTop.add(saveCommentDraftBtn);
        commentTop.add(submitCommentBtn);
        commentPanel.add(commentTop, BorderLayout.NORTH);
        commentPanel.add(new JScrollPane(commentSheetArea), BorderLayout.CENTER);

        var scorePanel = new RoundedPanel(new BorderLayout(6, 6), UiTheme.SP_2);
        UiTheme.styleTable(scoreTable, 7, 8);
        UiTheme.styleInput(scoreCommentField);
        scoreCommentField.setEditable(canEdit);
        UiTheme.styleSecondaryButton(saveScoreDraftBtn);
        UiTheme.styleSuccessButton(submitScoreBtn);
        saveScoreDraftBtn.setVisible(canEdit);
        submitScoreBtn.setVisible(canEdit);
        var scoreTop = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        scoreTop.setOpaque(false);
        scoreTop.add(scoreStatusLabel);
        scoreTop.add(new JLabel("Nhận xét chung:"));
        scoreTop.add(scoreCommentField);
        scoreTop.add(saveScoreDraftBtn);
        scoreTop.add(submitScoreBtn);
        scorePanel.add(scoreTop, BorderLayout.NORTH);
        var scoreScroll = new JScrollPane(scoreTable);
        UiTheme.styleScroll(scoreScroll);
        scorePanel.add(scoreScroll, BorderLayout.CENTER);

        saveCommentDraftBtn.addActionListener(e -> saveCommentSheet(false));
        submitCommentBtn.addActionListener(e -> saveCommentSheet(true));
        saveScoreDraftBtn.addActionListener(e -> saveScoreSheet(false));
        submitScoreBtn.addActionListener(e -> saveScoreSheet(true));

        var split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, commentPanel, scorePanel);
        split.setResizeWeight(0.35);
        split.setBorder(null);
        var wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.add(split, BorderLayout.CENTER);
        return wrap;
    }

    private void loadEvaluations() {
        long did = selectedDossierId();
        if (did <= 0) {
            commentSheetArea.setText("");
            commentStatusLabel.setText("Phiếu nhận xét: chưa chọn hồ sơ");
            scoreModel.setRowCount(0);
            scoreStatusLabel.setText("Phiếu điểm: chưa chọn hồ sơ");
            return;
        }
        work(() -> socket.send("TRACKING_EVALUATIONS_GET", actor.token(), Map.of("dossierId", did)).payload(), data -> {
            JsonNode commentSheets = data.path("commentSheets");
            if (commentSheets.isArray() && !commentSheets.isEmpty()) {
                JsonNode latest = commentSheets.get(commentSheets.size() - 1);
                commentSheetArea.setText(latest.path("generalComment").asText(""));
                commentStatusLabel.setText("Phiếu nhận xét: " + latest.path("status").asText()
                        + " · " + latest.path("evaluatorName").asText(""));
            } else {
                commentSheetArea.setText("");
                commentStatusLabel.setText("Phiếu nhận xét: chưa có");
            }

            var existingScores = new HashMap<Long, JsonNode>();
            JsonNode scoreSheets = data.path("scoreSheets");
            if (scoreSheets.isArray() && !scoreSheets.isEmpty()) {
                JsonNode latest = scoreSheets.get(scoreSheets.size() - 1);
                scoreCommentField.setText(latest.path("generalComment").asText(""));
                scoreStatusLabel.setText("Phiếu điểm: " + latest.path("status").asText()
                        + " · Tổng: " + latest.path("computedScore").asText("-"));
                for (JsonNode line : latest.path("scores")) {
                    existingScores.put(line.path("criterionId").asLong(), line);
                }
            } else {
                scoreCommentField.setText("");
                scoreStatusLabel.setText("Phiếu điểm: chưa có (Tổng trọng số: " + data.path("totalWeight").asText("0") + "%)");
            }

            scoreModel.setRowCount(0);
            for (JsonNode c : data.path("criteria")) {
                long cid = c.path("id").asLong();
                JsonNode prev = existingScores.get(cid);
                scoreModel.addRow(new Object[]{
                        cid,
                        c.path("name").asText(),
                        c.path("maxScore").asText(),
                        c.path("weight").asText(),
                        prev == null || prev.path("score").isNull() ? "" : prev.path("score").asText(),
                        prev == null ? "" : prev.path("comment").asText("")
                });
            }
        });
    }

    private void saveCommentSheet(boolean submit) {
        long did = selectedDossierId();
        if (did <= 0) { UiDialog.warn(this, "Thiếu hồ sơ", "Hãy chọn hồ sơ thực tập."); return; }
        String text = commentSheetArea.getText().trim();
        if (text.isEmpty()) { UiDialog.warn(this, "Thiếu nhận xét", "Cần nhập nội dung nhận xét."); return; }
        work(() -> socket.send("TRACKING_COMMENT_SAVE", actor.token(), Map.of(
                "dossierId", did, "generalComment", text, "submit", submit)).payload(), saved -> {
            statusLabel.setText(submit ? "Đã nộp phiếu nhận xét." : "Đã lưu nháp phiếu nhận xét.");
            loadEvaluations();
            onChanged.run();
        });
    }

    private void saveScoreSheet(boolean submit) {
        if (scoreTable.isEditing()) scoreTable.getCellEditor().stopCellEditing();
        long did = selectedDossierId();
        if (did <= 0) { UiDialog.warn(this, "Thiếu hồ sơ", "Hãy chọn hồ sơ thực tập."); return; }
        var lines = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < scoreModel.getRowCount(); i++) {
            long cid = ((Number) scoreModel.getValueAt(i, 0)).longValue();
            String rawScore = Objects.toString(scoreModel.getValueAt(i, 4), "").trim();
            if (rawScore.isEmpty()) {
                UiDialog.warn(this, "Thiếu điểm",
                        "Ô điểm của tiêu chí '" + scoreModel.getValueAt(i, 1) + "' đang trống (ô trống khác 0).");
                return;
            }
            String lineComment = Objects.toString(scoreModel.getValueAt(i, 5), "").trim();
            lines.add(Map.of("criterionId", cid, "score", rawScore, "comment", lineComment));
        }
        work(() -> socket.send("TRACKING_SCORE_SAVE", actor.token(), Map.of(
                "dossierId", did,
                "generalComment", scoreCommentField.getText().trim(),
                "submit", submit,
                "scores", lines)).payload(), saved -> {
            statusLabel.setText((submit ? "Đã nộp phiếu điểm" : "Đã lưu nháp phiếu điểm")
                    + " · Điểm tổng: " + saved.path("computedScore").asText());
            loadEvaluations();
            onChanged.run();
        });
    }

    private JPanel buildLogsTab() {
        var panel = new RoundedPanel(new BorderLayout(8, 8), UiTheme.SP_2);
        UiTheme.styleTable(logTable, 7, 8);
        UiTheme.stylePrimaryButton(addLogBtn);
        UiTheme.styleSuccessButton(confirmLogBtn);
        UiTheme.styleSecondaryButton(viewLogEvidenceBtn);
        addLogBtn.setVisible("SINH_VIEN".equals(actor.role()));
        confirmLogBtn.setVisible(LOG_CONFIRM_ROLES.contains(actor.role()));

        var top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.setOpaque(false);
        top.add(attendanceSummaryLabel);
        top.add(addLogBtn);
        top.add(confirmLogBtn);
        top.add(viewLogEvidenceBtn);
        panel.add(top, BorderLayout.NORTH);
        var scroll = new JScrollPane(logTable);
        UiTheme.styleScroll(scroll);
        panel.add(scroll, BorderLayout.CENTER);

        addLogBtn.addActionListener(e -> openCreateLogDialog());
        confirmLogBtn.addActionListener(e -> openConfirmLogDialog());
        viewLogEvidenceBtn.addActionListener(e -> openSelectedLogEvidence());
        return panel;
    }

    private void openDossierEvidence() {
        var opt = (Option) dossierCombo.getSelectedItem();
        if (opt == null || opt.id() <= 0) {
            UiDialog.warn(this, "Thiếu hồ sơ", "Hãy chọn hồ sơ thực tập trước khi xem minh chứng.");
            return;
        }
        EvidenceViewerDialog.showDialog(this, socket, actor.token(), "", "ho-so", opt.id(), opt.label());
    }

    private void openSelectedLogEvidence() {
        long did = selectedDossierId();
        if (did <= 0) {
            UiDialog.warn(this, "Thiếu hồ sơ", "Hãy chọn hồ sơ thực tập.");
            return;
        }
        int row = logTable.getSelectedRow();
        if (row >= 0) {
            String evText = String.valueOf(logModel.getValueAt(row, 5));
            String uuid = EvidenceViewerDialog.extractUuid(evText);
            if (uuid != null) {
                EvidenceViewerDialog.openDirect(this, socket, actor.token(), "", "ho-so", did, uuid, null);
                return;
            }
        }
        openDossierEvidence();
    }

    private void loadLogs() {
        long did = selectedDossierId();
        if (did <= 0) {
            logModel.setRowCount(0);
            attendanceSummaryLabel.setText("Chuyên cần: chưa chọn hồ sơ");
            return;
        }
        work(() -> socket.send("TRACKING_LOGS_LIST", actor.token(), Map.of("dossierId", did)).payload(), data -> {
            logModel.setRowCount(0);
            JsonNode logs = data.path("logs");
            if (logs.isArray()) {
                for (JsonNode l : logs) {
                    logModel.addRow(new Object[]{
                            l.path("id").asLong(),
                            l.path("date").asText(),
                            l.path("scheduleTask").asText(),
                            l.path("content").asText(),
                            l.path("result").asText(),
                            l.path("evidence").asText(),
                            l.path("attendanceStatus").asText(),
                            l.path("comment").asText(),
                            l.path("confirmedByName").asText("")
                    });
                }
            }
            JsonNode att = data.path("attendance");
            attendanceSummaryLabel.setText(String.format(
                    "Tổng %d ngày · Có mặt: %d · Vắng CP: %d · Vắng KP: %d · Chờ xác nhận: %d",
                    att.path("totalDistinctDays").asInt(),
                    att.path("presentDays").asInt(),
                    att.path("excusedDays").asInt(),
                    att.path("unexcusedDays").asInt(),
                    att.path("pendingDays").asInt()));
        });
    }

    private void openCreateLogDialog() {
        long did = selectedDossierId();
        if (did <= 0) { UiDialog.warn(this, "Thiếu hồ sơ", "Hãy chọn hồ sơ thực tập."); return; }
        work(() -> Map.of(
                "schedules", socket.send("TRACKING_SCHEDULES_LIST", actor.token(), Map.of("dossierId", did)).payload(),
                "evidences", socket.send("EVIDENCE_LIST", actor.token(), Map.of("resource", "ho-so", "id", did)).payload()
        ), data -> {
            var schedBox = new JComboBox<Option>();
            for (JsonNode s : data.get("schedules")) {
                schedBox.addItem(new Option(s.path("id").asLong(),
                        "#" + s.path("id").asLong() + " · " + s.path("task").asText() + " [" + s.path("status").asText() + "]", 0));
            }
            if (schedBox.getItemCount() == 0) {
                UiDialog.warn(this, "Chưa có lịch", "Cần có ít nhất một mốc lịch thực tập trước khi ghi nhật ký.");
                return;
            }
            var dateField = new JTextField(java.time.LocalDate.now().toString());
            var contentArea = new JTextArea(4, 38);
            var resultArea = new JTextArea(3, 38);
            var evidenceField = new JTextField();
            var uploadBtn = new JButton("Tải tệp minh chứng lên...");
            contentArea.setLineWrap(true); contentArea.setWrapStyleWord(true);
            resultArea.setLineWrap(true); resultArea.setWrapStyleWord(true);
            UiTheme.styleCombo(schedBox); UiTheme.styleInput(dateField); UiTheme.styleInput(evidenceField);
            UiTheme.styleSecondaryButton(uploadBtn);
            JsonNode evs = data.get("evidences");
            if (evs != null && evs.isArray() && !evs.isEmpty()) {
                JsonNode last = evs.get(evs.size() - 1);
                evidenceField.setText("asset:" + last.path("id").asText());
            }
            uploadBtn.addActionListener(ev -> {
                var chooser = new JFileChooser();
                if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
                var file = chooser.getSelectedFile().toPath();
                work(() -> vn.quanlythuctap.api.socket.UnifiedEvidenceClient.uploadFile(
                        socket, actor.token(), "ho-so", did, file, "SAN_PHAM"), uploaded -> {
                    evidenceField.setText("asset:" + uploaded.path("id").asText());
                    statusLabel.setText("Đã tải minh chứng: " + uploaded.path("filename").asText());
                });
            });
            var evRow = new JPanel(new BorderLayout(6, 0));
            evRow.setOpaque(false);
            evRow.add(evidenceField, BorderLayout.CENTER);
            evRow.add(uploadBtn, BorderLayout.EAST);

            var form = new JPanel();
            form.setOpaque(false);
            form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
            form.add(new vn.quanlythuctap.client.ui.LabeledField("Mốc lịch thực tập", schedBox));
            form.add(Box.createVerticalStrut(6));
            form.add(new vn.quanlythuctap.client.ui.LabeledField("Ngày thực hiện (yyyy-MM-dd)", dateField));
            form.add(Box.createVerticalStrut(6));
            form.add(new vn.quanlythuctap.client.ui.LabeledField("Nội dung công việc", new JScrollPane(contentArea)));
            form.add(Box.createVerticalStrut(6));
            form.add(new vn.quanlythuctap.client.ui.LabeledField("Kết quả đạt được", new JScrollPane(resultArea)));
            form.add(Box.createVerticalStrut(6));
            form.add(new vn.quanlythuctap.client.ui.LabeledField("Minh chứng (asset:... hoặc tải tệp)", evRow));
            var scroll = new JScrollPane(form);
            scroll.setBorder(null);
            scroll.setPreferredSize(new Dimension(500, 420));
            if (!UiDialog.form(this, "Ghi nhật ký thực tập", scroll, "Lưu nhật ký")) return;

            var chosen = (Option) schedBox.getSelectedItem();
            if (chosen == null) return;
            work(() -> socket.send("TRACKING_LOG_CREATE", actor.token(), Map.of(
                    "dossierId", did,
                    "scheduleId", chosen.id(),
                    "date", dateField.getText().trim(),
                    "content", contentArea.getText().trim(),
                    "result", resultArea.getText().trim(),
                    "evidence", evidenceField.getText().trim()
            )).payload(), saved -> {
                statusLabel.setText("Đã lưu nhật ký thực tập #" + saved.path("id").asLong() + ".");
                loadLogs();
                onChanged.run();
            });
        });
    }

    private void openConfirmLogDialog() {
        int row = logTable.getSelectedRow();
        if (row < 0) { UiDialog.warn(this, "Chưa chọn nhật ký", "Hãy chọn một dòng nhật ký cần xác nhận."); return; }
        long logId = ((Number) logModel.getValueAt(row, 0)).longValue();
        var statusBox = new JComboBox<>(new String[]{"CO_MAT", "VANG_CO_PHEP", "VANG_KHONG_PHEP"});
        var commentArea = new JTextArea(3, 36);
        commentArea.setLineWrap(true); commentArea.setWrapStyleWord(true);
        UiTheme.styleCombo(statusBox);
        var form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new vn.quanlythuctap.client.ui.LabeledField("Trạng thái chuyên cần", statusBox));
        form.add(Box.createVerticalStrut(6));
        form.add(new vn.quanlythuctap.client.ui.LabeledField("Nhận xét của người hướng dẫn", new JScrollPane(commentArea)));
        if (!UiDialog.form(this, "Xác nhận nhật ký #" + logId, form, "Xác nhận")) return;
        work(() -> socket.send("TRACKING_LOG_CONFIRM", actor.token(), Map.of(
                "logId", logId,
                "attendanceStatus", statusBox.getSelectedItem(),
                "comment", commentArea.getText().trim()
        )).payload(), confirmed -> {
            statusLabel.setText("Đã xác nhận nhật ký #" + logId + " (" + confirmed.path("attendanceStatus").asText() + ").");
            loadLogs();
            onChanged.run();
        });
    }

    private JPanel buildSchedulesTab() {
        var panel = new RoundedPanel(new BorderLayout(8, 8), UiTheme.SP_2);
        UiTheme.styleTable(scheduleTable, 7, 8);
        boolean canEdit = SCHEDULE_EDIT_ROLES.contains(actor.role());
        UiTheme.stylePrimaryButton(addScheduleBtn);
        UiTheme.styleSecondaryButton(updateScheduleBtn);
        UiTheme.styleSuccessButton(completeScheduleBtn);
        addScheduleBtn.setVisible(canEdit);
        updateScheduleBtn.setVisible(canEdit);
        completeScheduleBtn.setVisible(canEdit);

        var top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.setOpaque(false);
        top.add(addScheduleBtn);
        top.add(updateScheduleBtn);
        top.add(completeScheduleBtn);
        panel.add(top, BorderLayout.NORTH);
        var scroll = new JScrollPane(scheduleTable);
        UiTheme.styleScroll(scroll);
        panel.add(scroll, BorderLayout.CENTER);

        addScheduleBtn.addActionListener(e -> openScheduleDialog(null));
        updateScheduleBtn.addActionListener(e -> {
            int row = scheduleTable.getSelectedRow();
            if (row < 0) { UiDialog.warn(this, "Chưa chọn lịch", "Hãy chọn một dòng lịch thực tập."); return; }
            openScheduleDialog(row);
        });
        completeScheduleBtn.addActionListener(e -> markScheduleCompleted());
        return panel;
    }

    private void loadSchedules() {
        long did = selectedDossierId();
        if (did <= 0) { scheduleModel.setRowCount(0); return; }
        work(() -> socket.send("TRACKING_SCHEDULES_LIST", actor.token(), Map.of("dossierId", did)).payload(), arr -> {
            scheduleModel.setRowCount(0);
            if (arr != null && arr.isArray()) {
                for (JsonNode s : arr) {
                    scheduleModel.addRow(new Object[]{
                            s.path("id").asLong(),
                            s.path("startDate").asText(),
                            s.path("endDate").asText(),
                            s.path("task").asText(),
                            s.path("expectedDeliverable").asText(),
                            s.path("status").asText(),
                            s.path("overdue").asBoolean() ? "Quá hạn" : "Bình thường"
                    });
                }
            }
            statusLabel.setText("Đã tải " + scheduleModel.getRowCount() + " mốc lịch thực tập cho HS #" + did + ".");
        });
    }

    private void openScheduleDialog(Integer editRow) {
        long did = selectedDossierId();
        if (did <= 0) { UiDialog.warn(this, "Thiếu hồ sơ", "Hãy chọn hồ sơ thực tập."); return; }
        boolean editing = editRow != null;
        var startField = new JTextField(editing ? Objects.toString(scheduleModel.getValueAt(editRow, 1), "") : java.time.LocalDate.now().toString());
        var endField = new JTextField(editing ? Objects.toString(scheduleModel.getValueAt(editRow, 2), "") : java.time.LocalDate.now().plusDays(14).toString());
        var taskField = new JTextField(editing ? Objects.toString(scheduleModel.getValueAt(editRow, 3), "") : "");
        var deliverableField = new JTextField(editing ? Objects.toString(scheduleModel.getValueAt(editRow, 4), "") : "");
        var statusBox = new JComboBox<>(new String[]{"DU_KIEN", "DANG_THUC_HIEN", "HOAN_THANH", "HUY"});
        if (editing) statusBox.setSelectedItem(Objects.toString(scheduleModel.getValueAt(editRow, 5), "DANG_THUC_HIEN"));
        else statusBox.setSelectedItem("DANG_THUC_HIEN");
        UiTheme.styleInput(startField); UiTheme.styleInput(endField);
        UiTheme.styleInput(taskField); UiTheme.styleInput(deliverableField);
        UiTheme.styleCombo(statusBox);

        var form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new vn.quanlythuctap.client.ui.LabeledField("Ngày bắt đầu (yyyy-MM-dd)", startField));
        form.add(Box.createVerticalStrut(6));
        form.add(new vn.quanlythuctap.client.ui.LabeledField("Ngày kết thúc (yyyy-MM-dd)", endField));
        form.add(Box.createVerticalStrut(6));
        form.add(new vn.quanlythuctap.client.ui.LabeledField("Nhiệm vụ thực tập", taskField));
        form.add(Box.createVerticalStrut(6));
        form.add(new vn.quanlythuctap.client.ui.LabeledField("Sản phẩm dự kiến", deliverableField));
        form.add(Box.createVerticalStrut(6));
        form.add(new vn.quanlythuctap.client.ui.LabeledField("Trạng thái", statusBox));
        if (!UiDialog.form(this, editing ? "Cập nhật lịch thực tập" : "Thêm lịch thực tập", form, "Lưu lịch")) return;

        var payload = new LinkedHashMap<String, Object>();
        if (editing) payload.put("scheduleId", ((Number) scheduleModel.getValueAt(editRow, 0)).longValue());
        else payload.put("dossierId", did);
        payload.put("startDate", startField.getText().trim());
        payload.put("endDate", endField.getText().trim());
        payload.put("task", taskField.getText().trim());
        payload.put("expectedDeliverable", deliverableField.getText().trim());
        payload.put("status", statusBox.getSelectedItem());
        String action = editing ? "TRACKING_SCHEDULE_UPDATE" : "TRACKING_SCHEDULE_CREATE";
        work(() -> socket.send(action, actor.token(), payload).payload(), saved -> {
            statusLabel.setText(editing ? "Đã cập nhật lịch thực tập." : "Đã thêm lịch thực tập mới.");
            loadSchedules();
            onChanged.run();
        });
    }

    private void markScheduleCompleted() {
        int row = scheduleTable.getSelectedRow();
        if (row < 0) { UiDialog.warn(this, "Chưa chọn lịch", "Hãy chọn mốc lịch cần đánh dấu HOÀN THÀNH."); return; }
        var payload = Map.of(
                "scheduleId", ((Number) scheduleModel.getValueAt(row, 0)).longValue(),
                "startDate", Objects.toString(scheduleModel.getValueAt(row, 1), ""),
                "endDate", Objects.toString(scheduleModel.getValueAt(row, 2), ""),
                "task", Objects.toString(scheduleModel.getValueAt(row, 3), ""),
                "expectedDeliverable", Objects.toString(scheduleModel.getValueAt(row, 4), ""),
                "status", "HOAN_THANH"
        );
        work(() -> socket.send("TRACKING_SCHEDULE_UPDATE", actor.token(), payload).payload(), saved -> {
            statusLabel.setText("Đã cập nhật lịch thực tập sang HOAN_THANH.");
            loadSchedules();
            onChanged.run();
        });
    }

    private void loadCriteria() {
        long rid = selectedRoundId();
        if (rid <= 0) { criteriaModel.setRowCount(0); updateTotalWeight(); return; }
        work(() -> socket.send("TRACKING_CRITERIA_LIST", actor.token(), Map.of("roundId", rid)).payload(), arr -> {
            criteriaModel.setRowCount(0);
            if (arr != null && arr.isArray()) {
                for (JsonNode c : arr) {
                    criteriaModel.addRow(new Object[]{
                            c.path("name").asText(),
                            c.path("maxScore").asText(),
                            c.path("weight").asText(),
                            c.path("order").asInt()
                    });
                }
            }
            updateTotalWeight();
            statusLabel.setText("Đã tải " + criteriaModel.getRowCount() + " tiêu chí chấm điểm cho đợt #" + rid + ".");
        });
    }

    private void saveCriteria() {
        if (criteriaTable.isEditing()) criteriaTable.getCellEditor().stopCellEditing();
        long rid = selectedRoundId();
        if (rid <= 0) { UiDialog.warn(this, "Thiếu đợt", "Hãy chọn đợt thực tập."); return; }
        var list = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < criteriaModel.getRowCount(); i++) {
            String name = Objects.toString(criteriaModel.getValueAt(i, 0), "").trim();
            String maxScore = Objects.toString(criteriaModel.getValueAt(i, 1), "").trim();
            String weight = Objects.toString(criteriaModel.getValueAt(i, 2), "").trim();
            String orderRaw = Objects.toString(criteriaModel.getValueAt(i, 3), String.valueOf(i + 1)).trim();
            int order = i + 1;
            try { order = Integer.parseInt(orderRaw); } catch (NumberFormatException ignored) {}
            list.add(Map.of("name", name, "maxScore", maxScore, "weight", weight, "order", order));
        }
        work(() -> socket.send("TRACKING_CRITERIA_SAVE", actor.token(),
                Map.of("roundId", rid, "criteria", list)).payload(), saved -> {
            statusLabel.setText("Đã lưu " + saved.size() + " tiêu chí chấm điểm (tổng 100%).");
            loadCriteria();
            onChanged.run();
        });
    }

    private <T> void work(java.util.concurrent.Callable<T> task, java.util.function.Consumer<T> success) {
        statusLabel.setText("Đang xử lý...");
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.call(); }
            @Override protected void done() {
                try {
                    success.accept(get());
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    String friendly = vn.quanlythuctap.client.ui.SwingErrorMessages.toFriendlyMessage(cause);
                    UiDialog.error(TrackingWindow.this, "Không thực hiện được", friendly);
                    statusLabel.setText("Lỗi: " + friendly);
                }
            }
        }.execute();
    }
}
