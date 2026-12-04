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
 * Swing UI for Student Official Results (/api/me/ket-qua), Executive Dashboard (/api/quy-trinh/dieu-hanh),
 * Notices (/api/thong-bao), and Public Dossier Lookup (/api/tra-cuu/ho-so) over TCP Socket.
 */
final class ResultsAndDashboardWindow extends JFrame {
    private final Session actor;
    private final SocketClient socket;
    private final JLabel status = new JLabel(" ");
    private final JTabbedPane tabs = new JTabbedPane();

    // Tab: Student Results
    private final DefaultTableModel resultModel = new DefaultTableModel(
            new String[]{"Học kỳ", "Năm học", "Đợt / Học phần", "Mã lớp", "Điểm", "Kết luận", "Nhận xét", "Công bố"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable resultTable = new JTable(resultModel);
    private final JButton refreshResults = new JButton("Tải kết quả của tôi");

    // Tab: Executive Dashboard
    private final JTextField roundFilter = new JTextField(8);
    private final JButton refreshDashboard = new JButton("Tải báo cáo điều hành");
    private final JTextArea dashboardMetrics = new JTextArea(6, 50);
    private final DefaultTableModel riskModel = new DefaultTableModel(
            new String[]{"Mã HS", "Mã SV", "Sinh viên", "Loại cảnh báo", "Chi tiết"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable riskTable = new JTable(riskModel);

    // Tab: Notices & Public Lookup
    private final DefaultTableModel noticeModel = new DefaultTableModel(
            new String[]{"Mã", "Phân loại", "Tiêu đề", "Người đăng", "Thời gian"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable noticeTable = new JTable(noticeModel);
    private final JTextArea noticeBody = new JTextArea(5, 40);
    private final JButton refreshNotices = new JButton("Làm mới thông báo");
    private final JButton publishNotice = new JButton("Đăng thông báo");
    private final JTextField lookupMssv = new JTextField(16);
    private final JButton lookupBtn = new JButton("Tra cứu MSSV");
    private final JLabel lookupResult = new JLabel(" ");
    private List<JsonNode> notices = List.of();

    private final boolean isStudent;
    private final boolean canViewExecutive;
    private final boolean canPublishNotice;

    ResultsAndDashboardWindow(Session actor, String host, int port) {
        super("Kết quả, Điều hành & Thông báo — " + actor.name() + " (" + InternshipView.roleName(actor.role()) + ")");
        this.actor = actor;
        this.socket = new SocketClient(host, port);
        this.isStudent = "SINH_VIEN".equals(actor.role());
        this.canViewExecutive = List.of("BAN_GIAM_HIEU", "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU",
                "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "QUAN_TRI")
                .contains(actor.role());
        this.canPublishNotice = List.of("QUAN_TRI", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV",
                "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO").contains(actor.role());

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1060, 640));
        setLayout(new BorderLayout(8, 8));

        if (isStudent) tabs.addTab("Kết quả thực tập & học phần", buildResultsTab());
        if (canViewExecutive) tabs.addTab("Báo cáo điều hành", buildExecutiveTab());
        tabs.addTab("Thông báo & Tra cứu công khai", buildNoticesTab());
        add(tabs, BorderLayout.CENTER);

        status.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        add(status, BorderLayout.SOUTH);

        refreshResults.addActionListener(e -> loadStudentResults());
        refreshDashboard.addActionListener(e -> loadExecutiveDashboard());
        refreshNotices.addActionListener(e -> loadNotices());
        publishNotice.addActionListener(e -> openPublishNotice());
        lookupBtn.addActionListener(e -> performPublicLookup());

        pack();
        setLocationRelativeTo(null);
        if (isStudent) loadStudentResults();
        else if (canViewExecutive) loadExecutiveDashboard();
        loadNotices();
    }

    private JPanel buildResultsTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(refreshResults);
        p.add(bar, BorderLayout.NORTH);
        resultTable.setAutoCreateRowSorter(true);
        p.add(new JScrollPane(resultTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildExecutiveTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(new JLabel("Lọc theo Mã đợt (để trống = tất cả):"));
        bar.add(roundFilter);
        bar.add(refreshDashboard);
        p.add(bar, BorderLayout.NORTH);

        dashboardMetrics.setEditable(false);
        dashboardMetrics.setLineWrap(true);
        dashboardMetrics.setWrapStyleWord(true);
        dashboardMetrics.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(dashboardMetrics), new JScrollPane(riskTable));
        split.setResizeWeight(0.4);
        p.add(split, BorderLayout.CENTER);
        return p;
    }

    private JPanel buildNoticesTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel top = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(refreshNotices);
        publishNotice.setVisible(canPublishNotice);
        bar.add(publishNotice);
        top.add(bar, BorderLayout.WEST);

        JPanel lookupBar = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        lookupBar.add(new JLabel("Tra cứu hồ sơ theo MSSV:"));
        lookupBar.add(lookupMssv);
        lookupBar.add(lookupBtn);
        top.add(lookupBar, BorderLayout.EAST);
        top.add(lookupResult, BorderLayout.SOUTH);
        p.add(top, BorderLayout.NORTH);

        noticeTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        noticeTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int r = noticeTable.getSelectedRow();
                if (r >= 0 && r < notices.size()) {
                    JsonNode n = notices.get(noticeTable.convertRowIndexToModel(r));
                    noticeBody.setText(SocketSwingSupport.text(n, "title") + "\n\n" + SocketSwingSupport.text(n, "content"));
                    noticeBody.setCaretPosition(0);
                }
            }
        });
        noticeBody.setEditable(false);
        noticeBody.setLineWrap(true);
        noticeBody.setWrapStyleWord(true);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(noticeTable), new JScrollPane(noticeBody));
        split.setResizeWeight(0.55);
        p.add(split, BorderLayout.CENTER);
        return p;
    }

    void loadStudentResults() {
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/me/ket-qua", null, null),
                data -> {
                    resultModel.setRowCount(0);
                    if (data != null && data.isArray()) {
                        for (JsonNode r : data) {
                            resultModel.addRow(new Object[]{
                                    SocketSwingSupport.text(r, "semester"),
                                    SocketSwingSupport.text(r, "schoolYear"),
                                    SocketSwingSupport.text(r, "roundName"),
                                    SocketSwingSupport.text(r, "classCode"),
                                    SocketSwingSupport.text(r, "score"),
                                    SocketSwingSupport.text(r, "conclusion"),
                                    SocketSwingSupport.text(r, "comments"),
                                    SocketSwingSupport.text(r, "publishedAt")
                            });
                        }
                    }
                    status.setText("Đã tải " + resultModel.getRowCount() + " kết quả công bố.");
                });
    }

    void loadExecutiveDashboard() {
        Map<String, String> query = new LinkedHashMap<>();
        String rf = roundFilter.getText().trim();
        if (!rf.isEmpty()) query.put("roundId", rf);
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/quy-trinh/dieu-hanh",
                        query.isEmpty() ? null : query, null),
                data -> {
                    StringBuilder sb = new StringBuilder();
                    sb.append("TỔNG HỢP ĐIỀU HÀNH THỰC TẬP\n");
                    sb.append(" - Tổng hồ sơ trong phạm vi: ").append(data.path("total").asLong()).append("\n");
                    sb.append(" - Đủ điều kiện sơ bộ / đợt: ").append(data.path("qualified").asLong()).append("\n");
                    sb.append(" - Đang thực tập: ").append(data.path("practicing").asLong())
                            .append(" · Đã hoàn thành: ").append(data.path("completed").asLong())
                            .append(" · Quá hạn xử lý: ").append(data.path("overdue").asLong()).append("\n");
                    JsonNode metrics = data.path("metrics");
                    if (metrics.isObject()) {
                        sb.append(" - Đạt (đã ghi nhận): ").append(metrics.path("passed").asLong())
                                .append(" · Không đạt: ").append(metrics.path("failed").asLong())
                                .append(" · Đã duyệt cho đi: ").append(metrics.path("approved").asLong())
                                .append(" · Đã tiếp nhận: ").append(metrics.path("received").asLong()).append("\n");
                    }
                    dashboardMetrics.setText(sb.toString());
                    dashboardMetrics.setCaretPosition(0);

                    riskModel.setRowCount(0);
                    JsonNode risks = data.path("risks");
                    if (risks.isArray()) {
                        for (JsonNode r : risks) {
                            riskModel.addRow(new Object[]{
                                    r.path("dossierId").asLong(),
                                    SocketSwingSupport.text(r, "studentCode"),
                                    SocketSwingSupport.text(r, "studentName"),
                                    SocketSwingSupport.text(r, "type"),
                                    SocketSwingSupport.text(r, "message")
                            });
                        }
                    }
                    status.setText("Đã cập nhật báo cáo điều hành.");
                });
    }

    void loadNotices() {
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/thong-bao", null, null),
                data -> {
                    List<JsonNode> list = new ArrayList<>();
                    if (data != null && data.isArray()) data.forEach(list::add);
                    notices = list;
                    noticeModel.setRowCount(0);
                    for (JsonNode n : notices) {
                        noticeModel.addRow(new Object[]{
                                n.path("id").asLong(),
                                SocketSwingSupport.text(n, "category"),
                                SocketSwingSupport.text(n, "title"),
                                SocketSwingSupport.text(n, "publishedByName"),
                                SocketSwingSupport.text(n, "publishedAt")
                        });
                    }
                });
    }

    private void openPublishNotice() {
        JTextField title = new JTextField(32);
        JTextField category = new JTextField("THÔNG BÁO", 20);
        JTextArea content = new JTextArea(5, 32);
        content.setLineWrap(true);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Tiêu đề")); form.add(title);
        form.add(new JLabel("Phân loại")); form.add(category);
        form.add(new JLabel("Nội dung")); form.add(new JScrollPane(content));
        if (JOptionPane.showConfirmDialog(this, form, "Đăng thông báo mới",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of("title", title.getText().trim(),
                "category", category.getText().trim(), "content", content.getText().trim());
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE", "/api/thong-bao", null, body),
                res -> loadNotices());
    }

    private void performPublicLookup() {
        String mssv = lookupMssv.getText().trim();
        if (mssv.isEmpty()) return;
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, null, "READ", "/api/tra-cuu/ho-so", Map.of("mssv", mssv), null),
                res -> {
                    if (res.path("found").asBoolean()) {
                        lookupResult.setText("Tìm thấy hồ sơ " + mssv + " · Đợt: "
                                + SocketSwingSupport.text(res, "roundName")
                                + " · Trạng thái: " + SocketSwingSupport.text(res, "status"));
                    } else {
                        lookupResult.setText("Không tìm thấy hồ sơ cho MSSV " + mssv + ".");
                    }
                });
    }
}
