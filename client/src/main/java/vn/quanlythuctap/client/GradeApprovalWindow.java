package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.api.SocketClient;

/**
 * Swing UI for TRA-01, TRA-02, TRA-03 (Grade sheet queue, approve, return with mandatory reason,
 * publish, audit history, and statistics) over TCP Socket.
 */
final class GradeApprovalWindow extends JFrame {
    private final Session actor;
    private final SocketClient socket;
    private final JLabel status = new JLabel(" ");
    private final JComboBox<String> statusFilter = new JComboBox<>(
            new String[]{"ALL", "CHO_DUYET", "DA_DUYET", "DA_CONG_BO", "TRA_LAI", "NHAP"});
    private final JButton refreshQueue = new JButton("Làm mới hàng chờ");
    private final JButton approveBtn = new JButton("Duyệt bảng điểm");
    private final JButton returnBtn = new JButton("Trả lại (nhập lý do)");
    private final JButton publishBtn = new JButton("Công bố bảng điểm");

    private final DefaultTableModel queueModel = new DefaultTableModel(
            new String[]{"Mã phiếu", "Mã lớp", "Tên học phần", "Học kỳ", "Phiên bản", "Trạng thái", "SL SV"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable queueTable = new JTable(queueModel);
    private final JTextArea sheetDetail = new JTextArea(8, 50);

    // Tab 2: Statistics
    private final JTextField thresholdInput = new JTextField("5.0", 6);
    private final JButton refreshStats = new JButton("Tải thống kê");
    private final JTextArea statsArea = new JTextArea(12, 50);

    private List<JsonNode> sheets = List.of();
    private boolean busy;

    GradeApprovalWindow(Session actor, String host, int port) {
        super("Duyệt, Công bố & Thống kê điểm (TRA-01..03) — " + actor.name() + " (" + InternshipView.roleName(actor.role()) + ")");
        this.actor = actor;
        this.socket = new SocketClient(host, port);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1080, 650));
        setLayout(new BorderLayout(8, 8));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("1. Hàng chờ duyệt & Công bố (TRA-01/02)", buildQueueTab());
        tabs.addTab("2. Thống kê kết quả (TRA-03)", buildStatsTab());
        add(tabs, BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        add(status, BorderLayout.SOUTH);

        refreshQueue.addActionListener(e -> loadQueue());
        statusFilter.addActionListener(e -> loadQueue());
        approveBtn.addActionListener(e -> performAction("duyet", false));
        returnBtn.addActionListener(e -> performAction("tra-lai", true));
        publishBtn.addActionListener(e -> performAction("cong-bo", false));
        refreshStats.addActionListener(e -> loadStats());

        updateControls();
        pack();
        setLocationRelativeTo(null);
        loadQueue();
        loadStats();
    }

    private JPanel buildQueueTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(new JLabel("Trạng thái:"));
        bar.add(statusFilter);
        bar.add(refreshQueue);
        bar.add(approveBtn);
        bar.add(returnBtn);
        bar.add(publishBtn);
        p.add(bar, BorderLayout.NORTH);

        queueTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        queueTable.setAutoCreateRowSorter(true);
        queueTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) loadSelectedDetail();
        });
        sheetDetail.setEditable(false);
        sheetDetail.setLineWrap(true);
        sheetDetail.setWrapStyleWord(true);
        sheetDetail.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(queueTable), new JScrollPane(sheetDetail));
        split.setResizeWeight(0.55);
        p.add(split, BorderLayout.CENTER);
        return p;
    }

    private JPanel buildStatsTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(new JLabel("Ngưỡng đạt (0-10):"));
        bar.add(thresholdInput);
        bar.add(refreshStats);
        p.add(bar, BorderLayout.NORTH);
        statsArea.setEditable(false);
        statsArea.setLineWrap(true);
        statsArea.setWrapStyleWord(true);
        statsArea.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        p.add(new JScrollPane(statsArea), BorderLayout.CENTER);
        return p;
    }

    private JsonNode selectedSheet() {
        int r = queueTable.getSelectedRow();
        if (r < 0) return null;
        int idx = queueTable.convertRowIndexToModel(r);
        return idx >= 0 && idx < sheets.size() ? sheets.get(idx) : null;
    }

    private void updateControls() {
        boolean ready = !busy;
        JsonNode s = selectedSheet();
        String st = s == null ? "" : SocketSwingSupport.text(s, "status");
        boolean isPdt = "NHAN_VIEN_DAO_TAO".equals(actor.role()) || "PHO_PHONG_DAO_TAO".equals(actor.role());
        refreshQueue.setEnabled(ready);
        approveBtn.setVisible(isPdt);
        approveBtn.setEnabled(ready && isPdt && "CHO_DUYET".equals(st));
        returnBtn.setVisible(isPdt);
        returnBtn.setEnabled(ready && isPdt && "CHO_DUYET".equals(st));
        publishBtn.setVisible(isPdt);
        publishBtn.setEnabled(ready && isPdt && "DA_DUYET".equals(st));
    }

    void loadQueue() {
        String filter = String.valueOf(statusFilter.getSelectedItem());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/duyet-cong-bo/hang-cho",
                        Map.of("status", filter), null),
                data -> {
                    List<JsonNode> list = new ArrayList<>();
                    if (data != null && data.isArray()) data.forEach(list::add);
                    sheets = list;
                    queueModel.setRowCount(0);
                    for (JsonNode s : sheets) {
                        queueModel.addRow(new Object[]{
                                s.path("sheetId").asLong(),
                                SocketSwingSupport.text(s, "classCode"),
                                SocketSwingSupport.text(s, "courseName"),
                                SocketSwingSupport.text(s, "semesterName"),
                                s.path("version").asInt(),
                                SocketSwingSupport.text(s, "status"),
                                s.path("studentCount").asInt()
                        });
                    }
                    if (!sheets.isEmpty()) queueTable.setRowSelectionInterval(0, 0);
                    else sheetDetail.setText("Không có bảng điểm phù hợp bộ lọc.");
                    updateControls();
                    status.setText("Đã tải " + sheets.size() + " bảng điểm.");
                });
    }

    private void loadSelectedDetail() {
        updateControls();
        JsonNode s = selectedSheet();
        if (s == null) return;
        long sheetId = s.path("sheetId").asLong();
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ",
                        "/api/duyet-cong-bo/bang-diem/" + sheetId, null, null),
                detail -> {
                    StringBuilder sb = new StringBuilder();
                    sb.append("BẢNG ĐIỂM #").append(sheetId)
                            .append(" · Lớp ").append(SocketSwingSupport.text(detail, "classCode"))
                            .append(" · Trạng thái: ").append(SocketSwingSupport.text(detail, "status"))
                            .append(" · Phiên bản: ").append(detail.path("version").asInt()).append("\n\n");
                    sb.append("DANH SÁCH ĐIỂM SINH VIÊN:\n");
                    JsonNode rows = detail.path("rows");
                    if (rows.isArray()) {
                        for (JsonNode r : rows) {
                            sb.append(" - ").append(SocketSwingSupport.text(r, "studentCode"))
                                    .append(" | ").append(SocketSwingSupport.text(r, "studentName"))
                                    .append(" | Tổng: ").append(SocketSwingSupport.text(r, "totalScore"))
                                    .append(" | ").append(SocketSwingSupport.text(r, "comment")).append("\n");
                        }
                    }
                    sb.append("\nLỊCH SỬ XỬ LÝ:\n");
                    JsonNode hist = detail.path("history");
                    if (hist.isArray()) {
                        for (JsonNode h : hist) {
                            sb.append(" - ").append(SocketSwingSupport.text(h, "at"))
                                    .append(" · ").append(SocketSwingSupport.text(h, "actorName"))
                                    .append(" · ").append(SocketSwingSupport.text(h, "action"))
                                    .append(": ").append(SocketSwingSupport.text(h, "note")).append("\n");
                        }
                    }
                    sheetDetail.setText(sb.toString());
                    sheetDetail.setCaretPosition(0);
                });
    }

    private void performAction(String actionPath, boolean isReturn) {
        JsonNode s = selectedSheet();
        if (s == null) return;
        long sheetId = s.path("sheetId").asLong();
        String prompt = isReturn ? "Nhập lý do trả lại bảng điểm (bắt buộc):" : "Ghi chú thao tác (có thể để trống):";
        String input = JOptionPane.showInputDialog(this, prompt);
        if (input == null) return;
        Map<String, Object> body = isReturn ? Map.of("reason", input.trim()) : Map.of("note", input.trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/duyet-cong-bo/bang-diem/" + sheetId + "/" + actionPath, null, body),
                res -> {
                    JOptionPane.showMessageDialog(this, "Cập nhật thành công. Trạng thái mới: "
                            + SocketSwingSupport.text(res, "status"));
                    loadQueue();
                    loadStats();
                });
    }

    void loadStats() {
        Map<String, String> query = new LinkedHashMap<>();
        String th = thresholdInput.getText().trim();
        if (!th.isEmpty()) query.put("passThreshold", th);
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ",
                        "/api/duyet-cong-bo/thong-ke", query.isEmpty() ? null : query, null),
                data -> {
                    StringBuilder sb = new StringBuilder();
                    sb.append("THỐNG KÊ KẾT QUẢ ĐIỂM (Ngưỡng đạt: ").append(SocketSwingSupport.text(data, "passThreshold")).append(")\n");
                    sb.append(" - Tổng sinh viên có điểm công bố: ").append(data.path("totalStudents").asInt()).append("\n");
                    sb.append(" - Số đạt: ").append(data.path("passedCount").asInt())
                            .append(" · Tỷ lệ đạt: ").append(SocketSwingSupport.text(data, "passRate")).append("%\n");
                    sb.append(" - Điểm trung bình: ").append(SocketSwingSupport.text(data, "averageScore"))
                            .append(" · Thấp nhất: ").append(SocketSwingSupport.text(data, "minScore"))
                            .append(" · Cao nhất: ").append(SocketSwingSupport.text(data, "maxScore")).append("\n\n");
                    sb.append("CHI TIẾT THEO LỚP / NHÓM:\n");
                    JsonNode items = data.path("classBreakdown");
                    if (items.isArray()) {
                        for (JsonNode c : items) {
                            sb.append(" - ").append(SocketSwingSupport.text(c, "classCode"))
                                    .append(" (").append(SocketSwingSupport.text(c, "courseName")).append("): ")
                                    .append(c.path("passedCount").asInt()).append("/").append(c.path("totalStudents").asInt())
                                    .append(" đạt · TB: ").append(SocketSwingSupport.text(c, "averageScore")).append("\n");
                        }
                    }
                    statsArea.setText(sb.toString());
                    statsArea.setCaretPosition(0);
                });
    }
}
