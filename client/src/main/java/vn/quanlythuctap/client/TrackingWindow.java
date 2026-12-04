package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.api.SocketClient;

/**
 * Full Swing UI for TD-01, TD-02, TD-03 (Schedules, Logs & Attendance Confirmation, Incidents,
 * Rubric Criteria 100% weight configuration, Comment Sheet & Score Sheet) over TCP Socket.
 */
final class TrackingWindow extends JFrame {
    private record DossierEntry(long id, long roundId, String label) {
        @Override public String toString() { return label; }
    }

    private final Session actor;
    private final SocketClient socket;
    private final JComboBox<DossierEntry> dossierBox = new JComboBox<>();
    private final JButton reloadAll = new JButton("Làm mới");
    private final JLabel status = new JLabel(" ");
    private final JTabbedPane tabs = new JTabbedPane();

    // Tab 1: Schedules
    private final DefaultTableModel scheduleModel = new DefaultTableModel(
            new String[]{"Mã", "Từ ngày", "Đến ngày", "Nhiệm vụ", "Sản phẩm dự kiến", "Trạng thái", "Quá hạn"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable scheduleTable = new JTable(scheduleModel);
    private final JButton addSchedule = new JButton("Tạo lịch biểu");
    private final JButton editSchedule = new JButton("Cập nhật trạng thái lịch");
    private List<JsonNode> schedules = List.of();

    // Tab 2: Logs & Attendance
    private final DefaultTableModel logModel = new DefaultTableModel(
            new String[]{"Mã", "Ngày", "Nhiệm vụ", "Nội dung", "Kết quả", "Chuyên cần", "Nhận xét xác nhận"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable logTable = new JTable(logModel);
    private final JButton addLog = new JButton("Ghi nhật ký");
    private final JButton confirmLog = new JButton("Xác nhận chuyên cần");
    private List<JsonNode> logs = List.of();

    // Tab 3: Incidents
    private final DefaultTableModel incidentModel = new DefaultTableModel(
            new String[]{"Mã", "Loại", "Nội dung", "Trạng thái", "Hướng xử lý"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable incidentTable = new JTable(incidentModel);
    private final JButton addIncident = new JButton("Ghi nhận sự cố / giám sát");
    private final JButton updateIncident = new JButton("Cập nhật xử lý sự cố");
    private List<JsonNode> incidents = List.of();

    // Tab 4: Rubric Criteria & Evaluation Sheets
    private final DefaultTableModel criteriaModel = new DefaultTableModel(
            new String[]{"Mã", "Tiêu chí", "Điểm tối đa", "Trọng số (%)", "Thứ tự"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable criteriaTable = new JTable(criteriaModel);
    private final JButton configureCriteria = new JButton("Cấu hình bộ tiêu chí đợt");
    private final JButton submitCommentSheet = new JButton("Lưu / Nộp Phiếu nhận xét");
    private final JButton submitScoreSheet = new JButton("Lưu / Nộp Phiếu chấm điểm");
    private final JTextArea evalSummary = new JTextArea(8, 50);
    private List<JsonNode> criteria = List.of();

    private boolean busy;
    private boolean loadingDossiers;

    TrackingWindow(Session actor, String host, int port) {
        super("Theo dõi & Đánh giá thực tập (TD-01..03) — " + actor.name() + " (" + InternshipView.roleName(actor.role()) + ")");
        this.actor = actor;
        this.socket = new SocketClient(host, port);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1120, 680));
        setLayout(new BorderLayout(8, 8));

        JPanel top = new JPanel(new BorderLayout(8, 6));
        top.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));
        top.add(new JLabel("Hồ sơ thực tập:"), BorderLayout.WEST);
        top.add(dossierBox, BorderLayout.CENTER);
        top.add(reloadAll, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        tabs.addTab("1. Lịch biểu (TD-01)", buildScheduleTab());
        tabs.addTab("2. Nhật ký & Chuyên cần (TD-01)", buildLogTab());
        tabs.addTab("3. Sự cố & Giám sát (TD-02)", buildIncidentTab());
        tabs.addTab("4. Tiêu chí & Phiếu đánh giá (TD-03)", buildEvaluationTab());
        add(tabs, BorderLayout.CENTER);

        status.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        add(status, BorderLayout.SOUTH);

        reloadAll.addActionListener(e -> loadDossiers());
        dossierBox.addActionListener(e -> { if (!loadingDossiers) loadSelectedDossier(); });
        addSchedule.addActionListener(e -> openCreateSchedule());
        editSchedule.addActionListener(e -> openUpdateSchedule());
        addLog.addActionListener(e -> openCreateLog());
        confirmLog.addActionListener(e -> openConfirmLog());
        addIncident.addActionListener(e -> openCreateIncident());
        updateIncident.addActionListener(e -> openUpdateIncident());
        configureCriteria.addActionListener(e -> openConfigureCriteria());
        submitCommentSheet.addActionListener(e -> openCommentSheet());
        submitScoreSheet.addActionListener(e -> openScoreSheet());

        updateControls();
        pack();
        setLocationRelativeTo(null);
        loadDossiers();
    }

    private JPanel buildScheduleTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(addSchedule);
        bar.add(editSchedule);
        p.add(bar, BorderLayout.NORTH);
        scheduleTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        p.add(new JScrollPane(scheduleTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildLogTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(addLog);
        bar.add(confirmLog);
        p.add(bar, BorderLayout.NORTH);
        logTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        p.add(new JScrollPane(logTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildIncidentTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(addIncident);
        bar.add(updateIncident);
        p.add(bar, BorderLayout.NORTH);
        incidentTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        p.add(new JScrollPane(incidentTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildEvaluationTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(configureCriteria);
        bar.add(submitCommentSheet);
        bar.add(submitScoreSheet);
        p.add(bar, BorderLayout.NORTH);
        evalSummary.setEditable(false);
        evalSummary.setLineWrap(true);
        evalSummary.setWrapStyleWord(true);
        evalSummary.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(criteriaTable), new JScrollPane(evalSummary));
        split.setResizeWeight(0.42);
        p.add(split, BorderLayout.CENTER);
        return p;
    }

    private DossierEntry selectedDossier() {
        return (DossierEntry) dossierBox.getSelectedItem();
    }

    void loadDossiers() {
        long previousId = selectedDossier() == null ? -1 : selectedDossier().id();
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/dossiers", null, null),
                data -> {
                    loadingDossiers = true;
                    dossierBox.removeAllItems();
                    int pick = 0;
                    if (data != null && data.isArray()) {
                        int idx = 0;
                        for (JsonNode d : data) {
                            long id = d.path("id").asLong();
                            long roundId = d.path("roundId").asLong();
                            String label = "HS #" + id + " · " + SocketSwingSupport.text(d, "studentCode")
                                    + " " + SocketSwingSupport.text(d, "studentName")
                                    + " · " + SocketSwingSupport.text(d, "roundName")
                                    + " [" + SocketSwingSupport.text(d, "status") + "]";
                            dossierBox.addItem(new DossierEntry(id, roundId, label));
                            if (id == previousId) pick = idx;
                            idx++;
                        }
                    }
                    if (dossierBox.getItemCount() > 0) dossierBox.setSelectedIndex(pick);
                    loadingDossiers = false;
                    loadSelectedDossier();
                });
    }

    private record Bundle(JsonNode schedules, JsonNode logs, JsonNode incidents, JsonNode criteria, JsonNode evaluations) {}

    void loadSelectedDossier() {
        DossierEntry entry = selectedDossier();
        if (entry == null) {
            scheduleModel.setRowCount(0); logModel.setRowCount(0); incidentModel.setRowCount(0);
            criteriaModel.setRowCount(0); evalSummary.setText("Chưa có hồ sơ thực tập trong phạm vi tài khoản.");
            updateControls();
            return;
        }
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> new Bundle(
                        SocketSwingSupport.call(socket, actor.token(), "READ", "/api/tracking/dossiers/" + entry.id() + "/schedules", null, null),
                        SocketSwingSupport.call(socket, actor.token(), "READ", "/api/tracking/dossiers/" + entry.id() + "/logs", null, null),
                        SocketSwingSupport.call(socket, actor.token(), "READ", "/api/tracking/dossiers/" + entry.id() + "/incidents", null, null),
                        SocketSwingSupport.call(socket, actor.token(), "READ", "/api/tracking/rounds/" + entry.roundId() + "/criteria", null, null),
                        SocketSwingSupport.call(socket, actor.token(), "READ", "/api/tracking/dossiers/" + entry.id() + "/evaluations", null, null)),
                bundle -> {
                    schedules = toList(bundle.schedules());
                    scheduleModel.setRowCount(0);
                    for (JsonNode s : schedules) {
                        scheduleModel.addRow(new Object[]{
                                s.path("id").asLong(), SocketSwingSupport.text(s, "startDate"),
                                SocketSwingSupport.text(s, "endDate"), SocketSwingSupport.text(s, "task"),
                                SocketSwingSupport.text(s, "expectedDeliverable"), SocketSwingSupport.text(s, "status"),
                                s.path("overdue").asBoolean() ? "Quá hạn" : "Đúng hạn"
                        });
                    }

                    logs = toList(bundle.logs() == null ? null : bundle.logs().path("logs"));
                    logModel.setRowCount(0);
                    for (JsonNode l : logs) {
                        logModel.addRow(new Object[]{
                                l.path("id").asLong(), SocketSwingSupport.text(l, "date"),
                                SocketSwingSupport.text(l, "scheduleTask"), SocketSwingSupport.text(l, "content"),
                                SocketSwingSupport.text(l, "result"), SocketSwingSupport.text(l, "attendanceStatus"),
                                SocketSwingSupport.text(l, "confirmComment")
                        });
                    }

                    incidents = toList(bundle.incidents());
                    incidentModel.setRowCount(0);
                    for (JsonNode i : incidents) {
                        incidentModel.addRow(new Object[]{
                                i.path("id").asLong(), SocketSwingSupport.text(i, "eventType"),
                                SocketSwingSupport.text(i, "content"), SocketSwingSupport.text(i, "status"),
                                SocketSwingSupport.text(i, "resolution")
                        });
                    }

                    criteria = toList(bundle.criteria());
                    criteriaModel.setRowCount(0);
                    for (JsonNode c : criteria) {
                        criteriaModel.addRow(new Object[]{
                                c.path("id").asLong(), SocketSwingSupport.text(c, "name"),
                                SocketSwingSupport.text(c, "maxScore"), SocketSwingSupport.text(c, "weight"),
                                c.path("order").asInt()
                        });
                    }

                    evalSummary.setText(formatEvaluation(bundle.evaluations()));
                    evalSummary.setCaretPosition(0);
                    status.setText("Đã tải dữ liệu theo dõi & đánh giá cho hồ sơ #" + entry.id() + ".");
                });
    }

    private static List<JsonNode> toList(JsonNode arr) {
        List<JsonNode> list = new ArrayList<>();
        if (arr != null && arr.isArray()) arr.forEach(list::add);
        return list;
    }

    private static String formatEvaluation(JsonNode bundle) {
        if (bundle == null || bundle.isNull()) return "Chưa có dữ liệu đánh giá.";
        StringBuilder sb = new StringBuilder();
        sb.append("PHIẾU NHẬN XÉT:\n");
        JsonNode comments = bundle.path("commentSheets");
        if (comments.isArray() && !comments.isEmpty()) {
            for (JsonNode s : comments) {
                sb.append(" - #").append(s.path("id").asLong())
                        .append(" [").append(SocketSwingSupport.text(s, "status")).append("] ")
                        .append(SocketSwingSupport.text(s, "evaluatorName")).append(": ")
                        .append(SocketSwingSupport.text(s, "generalComment")).append("\n");
            }
        } else sb.append(" (Chưa có)\n");

        sb.append("\nPHIẾU CHẤM ĐIỂM:\n");
        JsonNode scores = bundle.path("scoreSheets");
        if (scores.isArray() && !scores.isEmpty()) {
            for (JsonNode s : scores) {
                sb.append(" - #").append(s.path("id").asLong())
                        .append(" [").append(SocketSwingSupport.text(s, "status")).append("] ")
                        .append(SocketSwingSupport.text(s, "evaluatorName"))
                        .append(" · Điểm quy đổi: ").append(SocketSwingSupport.text(s, "computedScore"))
                        .append(" · Nhận xét: ").append(SocketSwingSupport.text(s, "generalComment")).append("\n");
            }
        } else sb.append(" (Chưa có)\n");

        JsonNode result = bundle.path("result");
        sb.append("\nKẾT QUẢ TỔNG HỢP:\n");
        if (result != null && !result.isNull() && !result.isMissingNode()) {
            sb.append(" - Trạng thái: ").append(SocketSwingSupport.resultStatusLabel(SocketSwingSupport.text(result, "status")))
                    .append(" · Điểm cuối: ").append(SocketSwingSupport.text(result, "finalScore"))
                    .append(" · Kết luận: ").append(SocketSwingSupport.text(result, "conclusion")).append("\n");
        } else sb.append(" (Chưa tổng hợp)\n");
        return sb.toString();
    }

    private void updateControls() {
        boolean ready = !busy && selectedDossier() != null;
        String role = actor.role();
        reloadAll.setEnabled(!busy);

        boolean canSchedule = List.of("NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI").contains(role);
        addSchedule.setVisible(canSchedule);
        addSchedule.setEnabled(ready && canSchedule);
        editSchedule.setVisible(canSchedule);
        editSchedule.setEnabled(ready && canSchedule);

        boolean canLog = "SINH_VIEN".equals(role);
        addLog.setVisible(canLog);
        addLog.setEnabled(ready && canLog);

        boolean canConfirm = List.of("NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "GIANG_VIEN_HUONG_DAN").contains(role);
        confirmLog.setVisible(canConfirm);
        confirmLog.setEnabled(ready && canConfirm);

        addIncident.setEnabled(ready);
        boolean canUpdateIncident = List.of("NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "GIAO_VU", "PHO_KHOA",
                "TRUONG_KHOA", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI").contains(role);
        updateIncident.setVisible(canUpdateIncident);
        updateIncident.setEnabled(ready && canUpdateIncident);

        boolean canCriteria = List.of("TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "NHAN_VIEN_DAO_TAO",
                "PHO_PHONG_DAO_TAO", "QUAN_TRI").contains(role);
        configureCriteria.setVisible(canCriteria);
        configureCriteria.setEnabled(ready && canCriteria);

        boolean canEval = List.of("NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI").contains(role);
        submitCommentSheet.setVisible(canEval);
        submitCommentSheet.setEnabled(ready && canEval);
        submitScoreSheet.setVisible(canEval);
        submitScoreSheet.setEnabled(ready && canEval);
    }

    private void openCreateSchedule() {
        DossierEntry entry = selectedDossier();
        if (entry == null) return;
        JTextField start = new JTextField(LocalDate.now().toString());
        JTextField end = new JTextField(LocalDate.now().plusDays(7).toString());
        JTextField task = new JTextField(28);
        JTextField deliverable = new JTextField(28);
        JComboBox<String> st = new JComboBox<>(new String[]{"CHUA_BAT_DAU", "DANG_THUC_HIEN", "HOAN_THANH"});
        st.setSelectedItem("DANG_THUC_HIEN");
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Từ ngày (yyyy-MM-dd)")); form.add(start);
        form.add(new JLabel("Đến ngày (yyyy-MM-dd)")); form.add(end);
        form.add(new JLabel("Nhiệm vụ")); form.add(task);
        form.add(new JLabel("Sản phẩm dự kiến")); form.add(deliverable);
        form.add(new JLabel("Trạng thái")); form.add(st);
        if (JOptionPane.showConfirmDialog(this, form, "Tạo lịch biểu thực tập",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of(
                "startDate", start.getText().trim(), "endDate", end.getText().trim(),
                "task", task.getText().trim(), "expectedDeliverable", deliverable.getText().trim(),
                "status", st.getSelectedItem());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/tracking/dossiers/" + entry.id() + "/schedules", null, body),
                res -> loadSelectedDossier());
    }

    private void openUpdateSchedule() {
        int row = scheduleTable.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Chọn một dòng lịch biểu cần cập nhật."); return; }
        JsonNode s = schedules.get(scheduleTable.convertRowIndexToModel(row));
        long scheduleId = s.path("id").asLong();
        JComboBox<String> st = new JComboBox<>(new String[]{"CHUA_BAT_DAU", "DANG_THUC_HIEN", "HOAN_THANH", "HUY"});
        st.setSelectedItem(SocketSwingSupport.text(s, "status"));
        if (JOptionPane.showConfirmDialog(this, st, "Cập nhật trạng thái lịch #" + scheduleId,
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of(
                "startDate", SocketSwingSupport.text(s, "startDate"),
                "endDate", SocketSwingSupport.text(s, "endDate"),
                "task", SocketSwingSupport.text(s, "task"),
                "expectedDeliverable", SocketSwingSupport.text(s, "expectedDeliverable"),
                "status", st.getSelectedItem());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "UPDATE",
                        "/api/tracking/schedules/" + scheduleId, null, body),
                res -> loadSelectedDossier());
    }

    private void openCreateLog() {
        DossierEntry entry = selectedDossier();
        if (entry == null) return;
        if (schedules.isEmpty()) { JOptionPane.showMessageDialog(this, "Chưa có lịch biểu để ghi nhật ký."); return; }
        String[] scheduleLabels = schedules.stream()
                .map(s -> "#" + s.path("id").asLong() + " · " + SocketSwingSupport.text(s, "task"))
                .toArray(String[]::new);
        JComboBox<String> schBox = new JComboBox<>(scheduleLabels);
        JTextField date = new JTextField(LocalDate.now().toString());
        JTextArea content = new JTextArea(3, 28);
        JTextArea result = new JTextArea(2, 28);
        JTextField evidence = new JTextField("MinhChungNhatKy.pdf");
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Lịch biểu")); form.add(schBox);
        form.add(new JLabel("Ngày thực hiện (yyyy-MM-dd)")); form.add(date);
        form.add(new JLabel("Nội dung công việc")); form.add(new JScrollPane(content));
        form.add(new JLabel("Kết quả đạt được")); form.add(new JScrollPane(result));
        form.add(new JLabel("Minh chứng")); form.add(evidence);
        if (JOptionPane.showConfirmDialog(this, form, "Ghi nhật ký thực tập",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        long scheduleId = schedules.get(schBox.getSelectedIndex()).path("id").asLong();
        Map<String, Object> body = Map.of(
                "scheduleId", scheduleId, "date", date.getText().trim(),
                "content", content.getText().trim(), "result", result.getText().trim(),
                "evidence", evidence.getText().trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/tracking/dossiers/" + entry.id() + "/logs", null, body),
                res -> loadSelectedDossier());
    }

    private void openConfirmLog() {
        int row = logTable.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Chọn một dòng nhật ký cần xác nhận chuyên cần."); return; }
        JsonNode l = logs.get(logTable.convertRowIndexToModel(row));
        long logId = l.path("id").asLong();
        JComboBox<String> att = new JComboBox<>(new String[]{"CO_MAT", "DI_MUON", "VANG_CO_PHEP", "VANG_KHONG_PHEP"});
        JTextArea comment = new JTextArea("Hoàn thành tốt nhiệm vụ được giao.", 3, 28);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Trạng thái chuyên cần")); form.add(att);
        form.add(new JLabel("Nhận xét")); form.add(new JScrollPane(comment));
        if (JOptionPane.showConfirmDialog(this, form, "Xác nhận chuyên cần nhật ký #" + logId,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of("attendanceStatus", att.getSelectedItem(), "comment", comment.getText().trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/tracking/logs/" + logId + "/confirm", null, body),
                res -> loadSelectedDossier());
    }

    private void openCreateIncident() {
        DossierEntry entry = selectedDossier();
        if (entry == null) return;
        JComboBox<String> type = new JComboBox<>(new String[]{"SU_CO", "PHAN_ANH", "GIAM_SAT"});
        JTextArea content = new JTextArea(3, 28);
        JTextArea resolution = new JTextArea(2, 28);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Loại sự kiện")); form.add(type);
        form.add(new JLabel("Nội dung")); form.add(new JScrollPane(content));
        form.add(new JLabel("Đề xuất xử lý")); form.add(new JScrollPane(resolution));
        if (JOptionPane.showConfirmDialog(this, form, "Ghi nhận sự cố / giám sát",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of("eventType", type.getSelectedItem(),
                "content", content.getText().trim(), "resolution", resolution.getText().trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/tracking/dossiers/" + entry.id() + "/incidents", null, body),
                res -> loadSelectedDossier());
    }

    private void openUpdateIncident() {
        int row = incidentTable.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Chọn một sự cố cần cập nhật."); return; }
        JsonNode inc = incidents.get(incidentTable.convertRowIndexToModel(row));
        long incId = inc.path("id").asLong();
        JComboBox<String> st = new JComboBox<>(new String[]{"MOI_TAO", "DANG_XU_LY", "DA_XU_LY"});
        st.setSelectedItem(SocketSwingSupport.text(inc, "status"));
        JTextArea resolution = new JTextArea(SocketSwingSupport.text(inc, "resolution"), 3, 28);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Trạng thái xử lý")); form.add(st);
        form.add(new JLabel("Kết quả / Hướng xử lý")); form.add(new JScrollPane(resolution));
        if (JOptionPane.showConfirmDialog(this, form, "Cập nhật sự cố #" + incId,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of("status", st.getSelectedItem(), "resolution", resolution.getText().trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "UPDATE",
                        "/api/tracking/incidents/" + incId, null, body),
                res -> loadSelectedDossier());
    }

    private void openConfigureCriteria() {
        DossierEntry entry = selectedDossier();
        if (entry == null) return;
        DefaultTableModel draftModel = new DefaultTableModel(new String[]{"Tên tiêu chí", "Điểm tối đa", "Trọng số (%)"}, 0);
        if (criteria.isEmpty()) {
            draftModel.addRow(new Object[]{"Chuyên cần & kỷ luật", "10", "10"});
            draftModel.addRow(new Object[]{"Thái độ & phối hợp", "10", "20"});
            draftModel.addRow(new Object[]{"Kỹ năng chuyên môn", "10", "30"});
            draftModel.addRow(new Object[]{"Chất lượng sản phẩm", "10", "40"});
        } else {
            for (JsonNode c : criteria) {
                draftModel.addRow(new Object[]{SocketSwingSupport.text(c, "name"),
                        SocketSwingSupport.text(c, "maxScore"), SocketSwingSupport.text(c, "weight")});
            }
        }
        JTable editor = new JTable(draftModel);
        editor.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.add(new JScrollPane(editor), BorderLayout.CENTER);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton add = new JButton("Thêm tiêu chí"), rem = new JButton("Xóa dòng");
        add.addActionListener(e -> draftModel.addRow(new Object[]{"Tiêu chí mới", "10", "0"}));
        rem.addActionListener(e -> { int r = editor.getSelectedRow(); if (r >= 0) draftModel.removeRow(r); });
        btns.add(add); btns.add(rem);
        p.add(btns, BorderLayout.SOUTH);
        p.setPreferredSize(new Dimension(620, 260));
        if (JOptionPane.showConfirmDialog(this, p, "Cấu hình bộ tiêu chí (tổng trọng số 100%) — Đợt #" + entry.roundId(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        if (editor.isEditing()) editor.getCellEditor().stopCellEditing();
        List<Map<String, Object>> list = new ArrayList<>();
        try {
            for (int i = 0; i < draftModel.getRowCount(); i++) {
                list.add(Map.of(
                        "name", String.valueOf(draftModel.getValueAt(i, 0)).trim(),
                        "maxScore", new BigDecimal(String.valueOf(draftModel.getValueAt(i, 1)).trim()),
                        "weight", new BigDecimal(String.valueOf(draftModel.getValueAt(i, 2)).trim()),
                        "order", i + 1));
            }
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Điểm tối đa và trọng số phải là số hợp lệ.", "Dữ liệu không hợp lệ", JOptionPane.ERROR_MESSAGE);
            return;
        }
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/tracking/rounds/" + entry.roundId() + "/criteria", null, Map.of("criteria", list)),
                res -> loadSelectedDossier());
    }

    private void openCommentSheet() {
        DossierEntry entry = selectedDossier();
        if (entry == null) return;
        JTextArea comment = new JTextArea(5, 36);
        comment.setLineWrap(true);
        JCheckBox submit = new JCheckBox("Nộp chính thức (DA_NOP)", true);
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.add(new JLabel("Nhận xét quá trình thực tập (thái độ, kỹ năng, chất lượng công việc):"), BorderLayout.NORTH);
        p.add(new JScrollPane(comment), BorderLayout.CENTER);
        p.add(submit, BorderLayout.SOUTH);
        if (JOptionPane.showConfirmDialog(this, p, "Phiếu nhận xét — Hồ sơ #" + entry.id(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of("generalComment", comment.getText().trim(), "submit", submit.isSelected());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/tracking/dossiers/" + entry.id() + "/evaluations/comment", null, body),
                res -> loadSelectedDossier());
    }

    private void openScoreSheet() {
        DossierEntry entry = selectedDossier();
        if (entry == null) return;
        if (criteria.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Đợt thực tập chưa có bộ tiêu chí chấm điểm. Giáo vụ cần cấu hình trước.");
            return;
        }
        DefaultTableModel scoreModel = new DefaultTableModel(
                new String[]{"Mã tiêu chí", "Tên tiêu chí", "Tối đa", "Trọng số (%)", "Điểm chấm", "Nhận xét"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return c >= 4; }
        };
        for (JsonNode c : criteria) {
            scoreModel.addRow(new Object[]{c.path("id").asLong(), SocketSwingSupport.text(c, "name"),
                    SocketSwingSupport.text(c, "maxScore"), SocketSwingSupport.text(c, "weight"), "", ""});
        }
        JTable editor = new JTable(scoreModel);
        editor.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        JTextField generalComment = new JTextField("Đạt yêu cầu chuyên môn.", 36);
        JCheckBox submit = new JCheckBox("Nộp chính thức (DA_NOP)", true);
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.add(new JScrollPane(editor), BorderLayout.CENTER);
        JPanel south = new JPanel(new GridLayout(0, 1, 4, 4));
        south.add(new JLabel("Nhận xét chung:"));
        south.add(generalComment);
        south.add(submit);
        p.add(south, BorderLayout.SOUTH);
        p.setPreferredSize(new Dimension(740, 320));
        if (JOptionPane.showConfirmDialog(this, p, "Phiếu chấm điểm — Hồ sơ #" + entry.id(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        if (editor.isEditing()) editor.getCellEditor().stopCellEditing();
        List<Map<String, Object>> lines = new ArrayList<>();
        try {
            for (int i = 0; i < scoreModel.getRowCount(); i++) {
                lines.add(Map.of(
                        "criterionId", ((Number) scoreModel.getValueAt(i, 0)).longValue(),
                        "score", new BigDecimal(String.valueOf(scoreModel.getValueAt(i, 4)).trim()),
                        "comment", String.valueOf(scoreModel.getValueAt(i, 5)).trim()));
            }
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập điểm số hợp lệ cho tất cả tiêu chí.", "Dữ liệu không hợp lệ", JOptionPane.ERROR_MESSAGE);
            return;
        }
        Map<String, Object> body = Map.of("generalComment", generalComment.getText().trim(),
                "submit", submit.isSelected(), "scores", lines);
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/tracking/dossiers/" + entry.id() + "/evaluations/score", null, body),
                res -> {
                    JOptionPane.showMessageDialog(this, "Đã lưu phiếu chấm điểm. Điểm quy đổi: "
                            + SocketSwingSupport.text(res, "computedScore"));
                    loadSelectedDossier();
                });
    }
}
