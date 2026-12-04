package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.api.SocketClient;

/**
 * Functional Swing UI for Course Class Grading (CourseGradeApiController) and Lecturer TRA-01 submission
 * (/api/lop-hoc-phan/{classId}/bang-diem/*, /api/bang-diem/*, /api/duyet-cong-bo/bang-diem/gui-duyet).
 */
final class CourseGradeWindow extends JFrame {
    private record ClassEntry(long id, String label) {
        @Override public String toString() { return label; }
    }

    private final Session actor;
    private final SocketClient socket;
    private final boolean isLecturer;
    private final boolean isPdt;

    private final JComboBox<ClassEntry> classBox = new JComboBox<>();
    private final JButton refresh = new JButton("Làm mới");
    private final JButton configure = new JButton("Cấu hình thành phần");
    private final JButton saveDraft = new JButton("Lưu nháp điểm");
    private final JButton submitSheet = new JButton("Gửi duyệt điểm HP");
    private final JButton submitTra = new JButton("Gửi hàng chờ TRA-01");
    private final JButton requestAdjust = new JButton("Đề nghị điều chỉnh");
    private final JButton approveBtn = new JButton("Duyệt bảng điểm");
    private final JButton returnBtn = new JButton("Trả lại (nhập lý do)");
    private final JButton publishBtn = new JButton("Công bố điểm");
    private final JButton statsBtn = new JButton("Thống kê lớp");
    private final JLabel status = new JLabel(" ");

    private final DefaultTableModel model = new DefaultTableModel() {
        @Override public boolean isCellEditable(int r, int c) {
            return isLecturer && currentSheet != null && !busy
                    && List.of("NHAP", "TRA_LAI").contains(SocketSwingSupport.text(currentSheet, "status"))
                    && c >= 2 && c < getColumnCount() - 1;
        }
    };
    private final JTable table = new JTable(model);
    private final JTextArea historyArea = new JTextArea(6, 50);

    private JsonNode currentSheet;
    private List<JsonNode> currentComponents = List.of();
    private List<JsonNode> currentRows = List.of();
    private boolean busy;
    private boolean loadingClasses;

    CourseGradeWindow(Session actor, String host, int port) {
        this(actor, host, port, -1);
    }

    CourseGradeWindow(Session actor, String host, int port, long preselectClassId) {
        super("Bảng điểm lớp học phần — " + actor.name() + " (" + InternshipView.roleName(actor.role()) + ")");
        this.actor = actor;
        this.socket = new SocketClient(host, port);
        this.isLecturer = "GIANG_VIEN_HUONG_DAN".equals(actor.role());
        this.isPdt = "NHAN_VIEN_DAO_TAO".equals(actor.role()) || "PHO_PHONG_DAO_TAO".equals(actor.role());

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1140, 680));
        setLayout(new BorderLayout(8, 8));

        JPanel top = new JPanel(new BorderLayout(6, 6));
        top.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));
        JPanel selector = new JPanel(new BorderLayout(6, 4));
        selector.add(new JLabel("Lớp học phần:"), BorderLayout.WEST);
        selector.add(classBox, BorderLayout.CENTER);
        selector.add(refresh, BorderLayout.EAST);
        top.add(selector, BorderLayout.NORTH);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        for (JButton b : List.of(configure, saveDraft, submitSheet, submitTra, requestAdjust,
                approveBtn, returnBtn, publishBtn, statsBtn)) {
            actions.add(b);
        }
        top.add(actions, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        table.setRowHeight(26);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        historyArea.setEditable(false);
        historyArea.setLineWrap(true);
        historyArea.setWrapStyleWord(true);
        historyArea.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), new JScrollPane(historyArea));
        split.setResizeWeight(0.72);
        add(split, BorderLayout.CENTER);

        status.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        add(status, BorderLayout.SOUTH);

        refresh.addActionListener(e -> loadClasses(selectedClassId()));
        classBox.addActionListener(e -> { if (!loadingClasses) loadSheet(); });
        configure.addActionListener(e -> openConfigure());
        saveDraft.addActionListener(e -> saveScores());
        submitSheet.addActionListener(e -> submitForApproval());
        submitTra.addActionListener(e -> submitToTraQueue());
        requestAdjust.addActionListener(e -> openRequestAdjustment());
        approveBtn.addActionListener(e -> decideSheet(true));
        returnBtn.addActionListener(e -> decideSheet(false));
        publishBtn.addActionListener(e -> publishSheet());
        statsBtn.addActionListener(e -> showClassStats());

        updateControls();
        pack();
        setLocationRelativeTo(null);
        loadClasses(preselectClassId);
    }

    private long selectedClassId() {
        ClassEntry entry = (ClassEntry) classBox.getSelectedItem();
        return entry == null ? -1 : entry.id();
    }

    void loadClasses(long targetId) {
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/lop-hoc-phan", null, null),
                data -> {
                    loadingClasses = true;
                    classBox.removeAllItems();
                    int pick = 0;
                    if (data != null && data.isArray()) {
                        int idx = 0;
                        for (JsonNode c : data) {
                            long id = c.path("id").asLong();
                            String label = "#" + id + " · " + SocketSwingSupport.text(c, "code")
                                    + " · " + SocketSwingSupport.text(c.path("course"), "name")
                                    + " (" + SocketSwingSupport.text(c.path("semester"), "code") + ")";
                            classBox.addItem(new ClassEntry(id, label));
                            if (id == targetId) pick = idx;
                            idx++;
                        }
                    }
                    if (classBox.getItemCount() > 0) classBox.setSelectedIndex(pick);
                    loadingClasses = false;
                    loadSheet();
                });
    }

    private record SheetBundle(JsonNode sheet, JsonNode history) {}

    void loadSheet() {
        long classId = selectedClassId();
        if (classId <= 0) {
            currentSheet = null; currentComponents = List.of(); currentRows = List.of();
            model.setRowCount(0); model.setColumnCount(0);
            historyArea.setText("Chưa có lớp học phần trong phạm vi quyền.");
            updateControls();
            return;
        }
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> new SheetBundle(
                        SocketSwingSupport.call(socket, actor.token(), "READ", "/api/lop-hoc-phan/" + classId + "/bang-diem", null, null),
                        SocketSwingSupport.call(socket, actor.token(), "READ", "/api/bang-diem/" + classId + "/lich-su", null, null)),
                bundle -> {
                    renderSheet(bundle.sheet());
                    renderHistory(bundle.history());
                });
    }

    private void renderSheet(JsonNode sheet) {
        currentSheet = sheet;
        List<JsonNode> comps = new ArrayList<>();
        if (sheet != null && sheet.path("components").isArray()) sheet.path("components").forEach(comps::add);
        currentComponents = comps;
        List<JsonNode> rows = new ArrayList<>();
        if (sheet != null && sheet.path("rows").isArray()) sheet.path("rows").forEach(rows::add);
        currentRows = rows;

        List<String> cols = new ArrayList<>(List.of("Mã SV", "Họ tên"));
        for (JsonNode c : currentComponents) {
            cols.add(SocketSwingSupport.text(c, "name") + " /" + SocketSwingSupport.text(c, "maximum")
                    + " (" + SocketSwingSupport.text(c, "weight") + "%)");
        }
        cols.add("Chuyên cần");
        cols.add("Lý do vắng");
        cols.add("Nhận xét");
        cols.add("Tổng / 10");
        model.setColumnIdentifiers(cols.toArray());
        model.setRowCount(0);

        for (JsonNode r : currentRows) {
            List<Object> cells = new ArrayList<>();
            cells.add(SocketSwingSupport.text(r, "studentCode"));
            cells.add(SocketSwingSupport.text(r, "fullName"));
            JsonNode scores = r.path("scores");
            for (int i = 0; i < currentComponents.size(); i++) {
                JsonNode val = scores.isArray() && i < scores.size() ? scores.get(i) : null;
                cells.add(val == null || val.isNull() ? "" : val.asText());
            }
            cells.add(SocketSwingSupport.text(r, "attendanceStatus"));
            cells.add(SocketSwingSupport.text(r, "absenceReason"));
            cells.add(SocketSwingSupport.text(r, "comments"));
            JsonNode total = r.path("total");
            cells.add(total == null || total.isNull() ? "" : total.asText());
            model.addRow(cells.toArray());
        }
        status.setText("Trạng thái bảng điểm: " + SocketSwingSupport.text(sheet, "status")
                + " · Phiên bản: " + sheet.path("revision").asLong()
                + " · Sĩ số: " + currentRows.size());
        updateControls();
    }

    private void renderHistory(JsonNode hist) {
        StringBuilder sb = new StringBuilder();
        if (currentSheet != null) {
            sb.append("Trạng thái: ").append(SocketSwingSupport.text(currentSheet, "status"))
                    .append(" · Phiên bản: ").append(currentSheet.path("revision").asLong());
            String review = SocketSwingSupport.text(currentSheet, "reviewComment");
            if (!review.isBlank()) sb.append(" · Ý kiến duyệt: ").append(review);
            sb.append("\n\nLỊCH SỬ BẢNG ĐIỂM:\n");
        }
        if (hist != null && hist.isArray() && !hist.isEmpty()) {
            for (JsonNode h : hist) {
                JsonNode snap = h.path("snapshot");
                sb.append(" - ").append(SocketSwingSupport.text(h, "at"))
                        .append(" · ").append(SocketSwingSupport.text(h, "action"))
                        .append(" (v").append(h.path("revision").asLong())
                        .append(", user #").append(h.path("actorId").asLong()).append(")");
                String snapStatus = SocketSwingSupport.text(snap, "status");
                if (!snapStatus.isBlank()) sb.append(" -> ").append(snapStatus);
                String note = SocketSwingSupport.text(snap, "reviewComment");
                if (note.isBlank()) note = SocketSwingSupport.text(snap, "adjustmentReason");
                if (!note.isBlank()) sb.append(": ").append(note);
                sb.append("\n");
            }
        } else {
            sb.append(" (Chưa có lịch sử)\n");
        }
        historyArea.setText(sb.toString());
        historyArea.setCaretPosition(0);
    }

    private void updateControls() {
        boolean ready = !busy && currentSheet != null;
        String st = currentSheet == null ? "" : SocketSwingSupport.text(currentSheet, "status");
        boolean editable = ready && isLecturer && List.of("NHAP", "TRA_LAI").contains(st);
        boolean hasComps = !currentComponents.isEmpty();

        refresh.setEnabled(!busy);
        configure.setVisible(isLecturer);
        configure.setEnabled(editable);
        saveDraft.setVisible(isLecturer);
        saveDraft.setEnabled(editable && hasComps);
        submitSheet.setVisible(isLecturer);
        submitSheet.setEnabled(editable && hasComps);
        submitTra.setVisible(isLecturer);
        submitTra.setEnabled(ready && isLecturer && hasComps && !currentRows.isEmpty());
        requestAdjust.setVisible(isLecturer);
        requestAdjust.setEnabled(ready && isLecturer && "DA_CONG_BO".equals(st));

        approveBtn.setVisible(isPdt);
        approveBtn.setEnabled(ready && isPdt && "CHO_DUYET".equals(st));
        returnBtn.setVisible(isPdt);
        returnBtn.setEnabled(ready && isPdt && "CHO_DUYET".equals(st));
        publishBtn.setVisible(isPdt);
        publishBtn.setEnabled(ready && isPdt && "DA_DUYET".equals(st));
        statsBtn.setVisible(isPdt);
        statsBtn.setEnabled(ready && isPdt);
    }

    private void openConfigure() {
        if (currentSheet == null) return;
        DefaultTableModel compModel = new DefaultTableModel(new String[]{"Tên thành phần", "Điểm tối đa", "Trọng số (%)"}, 0);
        if (currentComponents.isEmpty()) {
            compModel.addRow(new Object[]{"Chuyên cần", "10", "10"});
            compModel.addRow(new Object[]{"Bài tập", "10", "20"});
            compModel.addRow(new Object[]{"Giữa kỳ", "10", "30"});
            compModel.addRow(new Object[]{"Cuối kỳ", "10", "40"});
        } else {
            for (JsonNode c : currentComponents) {
                compModel.addRow(new Object[]{SocketSwingSupport.text(c, "name"),
                        SocketSwingSupport.text(c, "maximum"), SocketSwingSupport.text(c, "weight")});
            }
        }
        JTable editor = new JTable(compModel);
        editor.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.add(new JScrollPane(editor), BorderLayout.CENTER);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton add = new JButton("Thêm"), rem = new JButton("Xóa dòng");
        add.addActionListener(e -> compModel.addRow(new Object[]{"Thành phần mới", "10", "0"}));
        rem.addActionListener(e -> { int r = editor.getSelectedRow(); if (r >= 0) compModel.removeRow(r); });
        btns.add(add); btns.add(rem);
        p.add(btns, BorderLayout.SOUTH);
        p.setPreferredSize(new Dimension(600, 260));
        if (JOptionPane.showConfirmDialog(this, p, "Cấu hình thành phần điểm (tổng 100%)",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        if (editor.isEditing()) editor.getCellEditor().stopCellEditing();
        List<Map<String, Object>> comps = new ArrayList<>();
        try {
            for (int i = 0; i < compModel.getRowCount(); i++) {
                comps.add(Map.of(
                        "name", String.valueOf(compModel.getValueAt(i, 0)).trim(),
                        "maximum", new BigDecimal(String.valueOf(compModel.getValueAt(i, 1)).trim()),
                        "weight", new BigDecimal(String.valueOf(compModel.getValueAt(i, 2)).trim())));
            }
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Điểm tối đa và trọng số phải là số hợp lệ.", "Lỗi nhập liệu", JOptionPane.ERROR_MESSAGE);
            return;
        }
        long classId = selectedClassId();
        Map<String, Object> body = Map.of("revision", currentSheet.path("revision").asLong(), "components", comps);
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "UPDATE",
                        "/api/lop-hoc-phan/" + classId + "/bang-diem/thanh-phan", null, body),
                res -> loadSheet());
    }

    private List<Map<String, Object>> collectRowDrafts() {
        if (table.isEditing()) table.getCellEditor().stopCellEditing();
        int compCount = currentComponents.size();
        List<Map<String, Object>> drafts = new ArrayList<>();
        for (int i = 0; i < currentRows.size(); i++) {
            long studentId = currentRows.get(i).path("studentId").asLong();
            List<BigDecimal> scores = new ArrayList<>();
            for (int c = 0; c < compCount; c++) {
                String raw = String.valueOf(model.getValueAt(i, 2 + c)).trim();
                scores.add(raw.isEmpty() ? null : new BigDecimal(raw.replace(',', '.')));
            }
            String att = String.valueOf(model.getValueAt(i, 2 + compCount)).trim();
            String absReason = String.valueOf(model.getValueAt(i, 3 + compCount)).trim();
            String comments = String.valueOf(model.getValueAt(i, 4 + compCount)).trim();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("studentId", studentId);
            row.put("scores", scores);
            row.put("comments", comments);
            row.put("attendanceStatus", att.isEmpty() ? "CO_DIEM" : att);
            row.put("absenceReason", absReason);
            drafts.add(row);
        }
        return drafts;
    }

    private void saveScores() {
        if (currentSheet == null) return;
        List<Map<String, Object>> rows;
        try { rows = collectRowDrafts(); }
        catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Điểm số phải là chữ số hợp lệ (hoặc để trống).", "Lỗi nhập liệu", JOptionPane.ERROR_MESSAGE);
            return;
        }
        long classId = selectedClassId();
        Map<String, Object> body = Map.of("revision", currentSheet.path("revision").asLong(), "rows", rows);
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "UPDATE",
                        "/api/lop-hoc-phan/" + classId + "/bang-diem", null, body),
                res -> loadSheet());
    }

    private void submitForApproval() {
        if (currentSheet == null) return;
        long classId = selectedClassId();
        Map<String, Object> body = Map.of("revision", currentSheet.path("revision").asLong());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/lop-hoc-phan/" + classId + "/bang-diem/gui-duyet", null, body),
                res -> {
                    JOptionPane.showMessageDialog(this, "Đã gửi duyệt bảng điểm lớp học phần.");
                    loadSheet();
                });
    }

    private void submitToTraQueue() {
        if (currentSheet == null) return;
        List<Map<String, Object>> rows;
        try {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            rows = new ArrayList<>();
            int compCount = currentComponents.size();
            for (int i = 0; i < currentRows.size(); i++) {
                long studentId = currentRows.get(i).path("studentId").asLong();
                List<BigDecimal> scores = new ArrayList<>();
                for (int c = 0; c < compCount; c++) {
                    String raw = String.valueOf(model.getValueAt(i, 2 + c)).trim();
                    scores.add(raw.isEmpty() ? null : new BigDecimal(raw.replace(',', '.')));
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("studentId", studentId);
                row.put("scores", scores);
                row.put("comment", String.valueOf(model.getValueAt(i, 4 + compCount)).trim());
                rows.add(row);
            }
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Điểm số phải hợp lệ trước khi gửi hàng chờ TRA-01.", "Lỗi nhập liệu", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String note = JOptionPane.showInputDialog(this, "Ghi chú gửi duyệt sang hàng chờ TRA-01:", "Gửi duyệt bảng điểm");
        if (note == null) return;
        List<Map<String, Object>> comps = new ArrayList<>();
        for (JsonNode c : currentComponents) {
            comps.add(Map.of("name", SocketSwingSupport.text(c, "name"),
                    "maxScore", c.path("maximum").decimalValue(),
                    "weight", c.path("weight").decimalValue()));
        }
        Map<String, Object> body = Map.of("classId", selectedClassId(), "components", comps, "rows", rows, "note", note.trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/duyet-cong-bo/bang-diem/gui-duyet", null, body),
                res -> JOptionPane.showMessageDialog(this, "Đã gửi bảng điểm #"
                        + res.path("summary").path("id").asLong() + " sang hàng chờ duyệt TRA-01."));
    }

    private void openRequestAdjustment() {
        if (currentSheet == null) return;
        String reason = JOptionPane.showInputDialog(this, "Nhập lý do đề nghị điều chỉnh điểm sau công bố:");
        if (reason == null || reason.isBlank()) return;
        long classId = selectedClassId();
        Map<String, Object> body = Map.of("revision", currentSheet.path("revision").asLong(), "reason", reason.trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/lop-hoc-phan/" + classId + "/bang-diem/dieu-chinh", null, body),
                res -> loadSheet());
    }

    private void decideSheet(boolean approve) {
        if (currentSheet == null) return;
        String reason = approve ? "" : JOptionPane.showInputDialog(this, "Nhập lý do trả lại bảng điểm (bắt buộc):");
        if (reason == null) return;
        long classId = selectedClassId();
        Map<String, Object> body = Map.of("revision", currentSheet.path("revision").asLong(),
                "approve", approve, "reason", reason.trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/bang-diem/" + classId + "/quyet-dinh", null, body),
                res -> loadSheet());
    }

    private void publishSheet() {
        if (currentSheet == null) return;
        long classId = selectedClassId();
        Map<String, Object> body = Map.of("revision", currentSheet.path("revision").asLong());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/bang-diem/" + classId + "/cong-bo", null, body),
                res -> {
                    JOptionPane.showMessageDialog(this, "Đã công bố bảng điểm lớp học phần.");
                    loadSheet();
                });
    }

    private void showClassStats() {
        long classId = selectedClassId();
        if (classId <= 0) return;
        String th = JOptionPane.showInputDialog(this, "Ngưỡng đạt (0-10, để trống nếu không tính tỷ lệ đạt):", "5.0");
        if (th == null) return;
        Map<String, String> query = th.isBlank() ? null : Map.of("nguongDat", th.trim());
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ",
                        "/api/bang-diem/" + classId + "/thong-ke", query, null),
                st -> JOptionPane.showMessageDialog(this,
                        "Tổng SV: " + st.path("totalStudents").asInt()
                                + "\nCó điểm: " + st.path("withGrade").asInt()
                                + " · Chưa có điểm: " + st.path("withoutGrade").asInt()
                                + " · Vắng có phép: " + st.path("excusedAbsent").asInt()
                                + "\nĐạt: " + st.path("passed").asInt()
                                + " · Tỷ lệ đạt: " + SocketSwingSupport.text(st, "passRate") + "%",
                        "Thống kê bảng điểm lớp #" + classId, JOptionPane.INFORMATION_MESSAGE));
    }
}
