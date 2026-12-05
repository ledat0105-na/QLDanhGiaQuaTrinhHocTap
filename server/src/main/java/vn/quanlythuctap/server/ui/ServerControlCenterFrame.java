package vn.quanlythuctap.server.ui;

import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.monitoring.MonitoringEngine.DbQueryEntry;
import vn.quanlythuctap.server.monitoring.MonitoringEngine.ErrorEntry;
import vn.quanlythuctap.server.monitoring.MonitoringEngine.MetricsSnapshot;
import vn.quanlythuctap.server.monitoring.MonitoringEvent.Severity;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.ClientSessionManager.ActivityEntry;
import vn.quanlythuctap.server.socket.ClientSessionManager.ClientSnapshot;
import vn.quanlythuctap.server.ui.StatsBarChartPanel.Bar;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Timer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modern Dark Dashboard Server Control Center (Swing).
 * Hosts 3 real-time pages: Client Activity Monitor, Database Monitor, and Error Center.
 */
public final class ServerControlCenterFrame extends JFrame {
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final ClientSessionManager sessionManager;
    private final MonitoringEngine monitoring;
    private final boolean adminPrivilege;

    private final CardLayout pages = new CardLayout();
    private final JPanel pageContainer = new JPanel(pages);
    private final JButton navClients = navButton("1. Client Activity");
    private final JButton navDatabase = navButton("2. Database Monitor");
    private final JButton navErrors = navButton("3. Error Center");
    private final JLabel topStatusBadge = DarkTheme.label("GATEWAY ONLINE", DarkTheme.FONT_SUBTITLE, DarkTheme.SUCCESS);
    private final JLabel topRefreshInfo = DarkTheme.label("Cập nhật: --:--:--", DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED);
    private final JCheckBox autoRefresh = new JCheckBox("Tự động làm mới (2s)", true);

    // Page 1: Client Activity Monitor
    private final JLabel cTotalVal = metricLabel();
    private final JLabel cOnlineVal = metricLabel();
    private final JLabel cOfflineVal = metricLabel();
    private final JLabel cAuthVal = metricLabel();
    private final JTextField cSearch = new JTextField(16);
    private final JComboBox<String> cStatusFilter = new JComboBox<>(new String[]{"Tất cả", "ONLINE", "OFFLINE", "KICKED"});
    private final DefaultTableModel cModel = readOnlyModel(
            "Client ID", "IP Address", "Trạng thái", "Xác thực", "Username", "Role",
            "Kết nối lúc", "Hoạt động cuối", "Action gần nhất", "Request ID", "Độ trễ"
    );
    private final JTable cTable = new JTable(cModel);
    private final StatsBarChartPanel cChart = new StatsBarChartPanel("Phân bố Client & Phiên");
    private List<ClientSnapshot> visibleClients = List.of();

    // Page 2: Database Monitor
    private final JLabel dTotalVal = metricLabel();
    private final JLabel dSuccessVal = metricLabel();
    private final JLabel dFailedVal = metricLabel();
    private final JLabel dSlowVal = metricLabel();
    private final JTextField dSearch = new JTextField(16);
    private final JComboBox<String> dTypeFilter = new JComboBox<>(new String[]{"Tất cả", "SELECT", "INSERT", "UPDATE", "DELETE", "TX_COMMIT", "TX_ROLLBACK"});
    private final DefaultTableModel dModel = readOnlyModel(
            "Thời gian", "Request ID", "Module", "Loại SQL", "Thực thi (ms)",
            "Dòng ảnh hưởng", "Transaction", "Trạng thái", "Ghi chú"
    );
    private final JTable dTable = new JTable(dModel);
    private final StatsBarChartPanel dChart = new StatsBarChartPanel("Thống kê truy vấn JDBC");

    // Page 3: Error Center
    private final JLabel eTotalVal = metricLabel();
    private final JLabel eCritVal = metricLabel();
    private final JLabel eSecVal = metricLabel();
    private final JLabel eDroppedVal = metricLabel();
    private final JTextField eSearch = new JTextField(16);
    private final JComboBox<String> eSevFilter = new JComboBox<>(new String[]{"Tất cả", "INFO", "WARNING", "ERROR", "CRITICAL"});
    private final DefaultTableModel eModel = readOnlyModel(
            "Error ID", "Thời gian", "Mức độ", "Module", "Error Code",
            "Request ID", "Client ID", "Username", "Loại lỗi", "Xử lý", "Thông điệp"
    );
    private final JTable eTable = new JTable(eModel);
    private final StatsBarChartPanel eChart = new StatsBarChartPanel("Phân loại sự cố");
    private List<ErrorEntry> visibleErrors = List.of();

    private final Timer refreshTimer;

    public ServerControlCenterFrame(
            String endpointSummary,
            boolean tlsEnabled,
            String mode,
            ClientSessionManager sessionManager,
            MonitoringEngine monitoring,
            boolean adminPrivilege
    ) {
        super("QLDanhGiaQuaTrinhHocTap · Server Control Center");
        this.sessionManager = sessionManager;
        this.monitoring = monitoring;
        this.adminPrivilege = adminPrivilege;

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1220, 760));
        getContentPane().setBackground(DarkTheme.BG_APP);
        setLayout(new BorderLayout());

        add(buildSidebar(endpointSummary, tlsEnabled, mode), BorderLayout.WEST);
        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(DarkTheme.BG_APP);
        main.add(buildTopBar(), BorderLayout.NORTH);

        pageContainer.setBackground(DarkTheme.BG_APP);
        pageContainer.add(buildClientPage(), "CLIENTS");
        pageContainer.add(buildDatabasePage(), "DATABASE");
        pageContainer.add(buildErrorPage(), "ERRORS");
        main.add(pageContainer, BorderLayout.CENTER);
        add(main, BorderLayout.CENTER);

        wireNavigation();
        refreshAll();

        this.refreshTimer = new Timer(2000, e -> {
            if (autoRefresh.isSelected()) refreshAll();
        });
        this.refreshTimer.start();
    }

    private JPanel buildSidebar(String endpointSummary, boolean tlsEnabled, String mode) {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(DarkTheme.BG_SIDEBAR);
        sidebar.setPreferredSize(new Dimension(240, 0));
        sidebar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, DarkTheme.BORDER),
                BorderFactory.createEmptyBorder(20, 14, 20, 14)
        ));

        JLabel brand = DarkTheme.label("CONTROL CENTER", DarkTheme.FONT_TITLE, DarkTheme.ACCENT);
        JLabel sub = DarkTheme.label("TCP/TLS Gateway Admin", DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED);
        brand.setAlignmentX(LEFT_ALIGNMENT);
        sub.setAlignmentX(LEFT_ALIGNMENT);

        sidebar.add(brand);
        sidebar.add(Box.createVerticalStrut(4));
        sidebar.add(sub);
        sidebar.add(Box.createVerticalStrut(24));

        for (JButton btn : List.of(navClients, navDatabase, navErrors)) {
            btn.setAlignmentX(LEFT_ALIGNMENT);
            btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
            sidebar.add(btn);
            sidebar.add(Box.createVerticalStrut(8));
        }

        sidebar.add(Box.createVerticalGlue());

        JPanel infoCard = DarkTheme.card();
        infoCard.setLayout(new GridLayout(0, 1, 4, 6));
        infoCard.setAlignmentX(LEFT_ALIGNMENT);
        infoCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
        infoCard.add(DarkTheme.label("Endpoint: " + endpointSummary, DarkTheme.FONT_MONO, DarkTheme.TEXT_PRIMARY));
        infoCard.add(DarkTheme.label("TLS: " + (tlsEnabled ? "ENABLED (Strict)" : "OFF (Dev)"),
                DarkTheme.FONT_MONO, tlsEnabled ? DarkTheme.SUCCESS : DarkTheme.WARNING));
        infoCard.add(DarkTheme.label("Mode: " + mode.toUpperCase(Locale.ROOT), DarkTheme.FONT_MONO, DarkTheme.TEXT_MUTED));
        sidebar.setPreferredSize(new Dimension(256, 0));
        sidebar.add(infoCard);

        return sidebar;
    }

    private JPanel buildTopBar() {
        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(DarkTheme.BG_SIDEBAR);
        top.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DarkTheme.BORDER),
                BorderFactory.createEmptyBorder(10, 18, 10, 18)
        ));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(topStatusBadge);
        left.add(topRefreshInfo);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        autoRefresh.setOpaque(false);
        autoRefresh.setForeground(DarkTheme.TEXT_PRIMARY);
        autoRefresh.setFont(DarkTheme.FONT_BODY);
        JButton refreshNow = DarkTheme.button("Làm mới ngay", DarkTheme.BG_SURFACE);
        refreshNow.addActionListener(e -> refreshAll());
        right.add(autoRefresh);
        right.add(refreshNow);

        top.add(left, BorderLayout.WEST);
        top.add(right, BorderLayout.EAST);
        return top;
    }

    private JPanel buildClientPage() {
        JPanel page = new JPanel(new BorderLayout(14, 14));
        page.setBackground(DarkTheme.BG_APP);
        page.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        JPanel header = new JPanel(new BorderLayout(12, 12));
        header.setOpaque(false);
        JPanel cards = new JPanel(new GridLayout(1, 4, 12, 12));
        cards.setOpaque(false);
        cards.add(metricCard("Tổng kết nối ghi nhận", cTotalVal, DarkTheme.ACCENT));
        cards.add(metricCard("Client Online", cOnlineVal, DarkTheme.SUCCESS));
        cards.add(metricCard("Client Offline / Kick", cOfflineVal, DarkTheme.TEXT_MUTED));
        cards.add(metricCard("Đã xác thực", cAuthVal, DarkTheme.ACCENT));
        header.add(cards, BorderLayout.CENTER);
        header.add(cChart, BorderLayout.EAST);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        toolbar.setOpaque(false);
        DarkTheme.styleField(cSearch);
        DarkTheme.styleCombo(cStatusFilter);
        cSearch.addActionListener(e -> refreshClients());
        cStatusFilter.addActionListener(e -> refreshClients());

        JButton detailBtn = DarkTheme.button("Chi tiết Session", DarkTheme.BG_SURFACE);
        JButton historyBtn = DarkTheme.button("Lịch sử hoạt động", DarkTheme.BG_SURFACE);
        JButton kickBtn = DarkTheme.button("Ngắt kết nối Client", DarkTheme.DANGER);
        kickBtn.setEnabled(adminPrivilege);

        detailBtn.addActionListener(e -> showClientDetail());
        historyBtn.addActionListener(e -> showActivityHistory());
        kickBtn.addActionListener(e -> kickSelectedClient());

        toolbar.add(DarkTheme.label("Tìm kiếm:", DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED));
        toolbar.add(cSearch);
        toolbar.add(DarkTheme.label("Trạng thái:", DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED));
        toolbar.add(cStatusFilter);
        toolbar.add(detailBtn);
        toolbar.add(historyBtn);
        toolbar.add(kickBtn);

        DarkTheme.styleTable(cTable);
        setColumnWidths(cTable, 120, 140, 90, 130, 145, 175, 95, 110, 175, 145, 80);
        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setOpaque(false);
        body.add(toolbar, BorderLayout.NORTH);
        body.add(DarkTheme.darkScroll(cTable), BorderLayout.CENTER);

        page.add(header, BorderLayout.NORTH);
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private JPanel buildDatabasePage() {
        JPanel page = new JPanel(new BorderLayout(14, 14));
        page.setBackground(DarkTheme.BG_APP);
        page.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        JPanel header = new JPanel(new BorderLayout(12, 12));
        header.setOpaque(false);
        JPanel cards = new JPanel(new GridLayout(1, 4, 12, 12));
        cards.setOpaque(false);
        cards.add(metricCard("Tổng truy vấn", dTotalVal, DarkTheme.ACCENT));
        cards.add(metricCard("Thành công", dSuccessVal, DarkTheme.SUCCESS));
        cards.add(metricCard("Thất bại", dFailedVal, DarkTheme.DANGER));
        cards.add(metricCard("Truy vấn chậm (≥250ms)", dSlowVal, DarkTheme.WARNING));
        header.add(cards, BorderLayout.CENTER);
        header.add(dChart, BorderLayout.EAST);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        toolbar.setOpaque(false);
        DarkTheme.styleField(dSearch);
        DarkTheme.styleCombo(dTypeFilter);
        dSearch.addActionListener(e -> refreshDatabase());
        dTypeFilter.addActionListener(e -> refreshDatabase());

        toolbar.add(DarkTheme.label("Tìm Request/Module:", DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED));
        toolbar.add(dSearch);
        toolbar.add(DarkTheme.label("Loại SQL:", DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED));
        toolbar.add(dTypeFilter);

        DarkTheme.styleTable(dTable);
        setColumnWidths(dTable, 95, 145, 120, 95, 100, 115, 110, 95, 240);
        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setOpaque(false);
        body.add(toolbar, BorderLayout.NORTH);
        body.add(DarkTheme.darkScroll(dTable), BorderLayout.CENTER);

        page.add(header, BorderLayout.NORTH);
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private JPanel buildErrorPage() {
        JPanel page = new JPanel(new BorderLayout(14, 14));
        page.setBackground(DarkTheme.BG_APP);
        page.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        JPanel header = new JPanel(new BorderLayout(12, 12));
        header.setOpaque(false);
        JPanel cards = new JPanel(new GridLayout(1, 4, 12, 12));
        cards.setOpaque(false);
        cards.add(metricCard("Tổng sự cố", eTotalVal, DarkTheme.DANGER));
        cards.add(metricCard("Lỗi CRITICAL", eCritVal, DarkTheme.DANGER));
        cards.add(metricCard("Sự kiện bảo mật", eSecVal, DarkTheme.WARNING));
        cards.add(metricCard("Event bị drop", eDroppedVal, DarkTheme.TEXT_MUTED));
        header.add(cards, BorderLayout.CENTER);
        header.add(eChart, BorderLayout.EAST);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        toolbar.setOpaque(false);
        DarkTheme.styleField(eSearch);
        DarkTheme.styleCombo(eSevFilter);
        eSearch.addActionListener(e -> refreshErrors());
        eSevFilter.addActionListener(e -> refreshErrors());

        JButton detailBtn = DarkTheme.button("Chi tiết & Stack Trace", DarkTheme.BG_SURFACE);
        JButton resolveBtn = DarkTheme.button("Đánh dấu đã xử lý", DarkTheme.SUCCESS);
        JButton exportBtn = DarkTheme.button("Xuất báo cáo CSV", DarkTheme.ACCENT);
        exportBtn.setForeground(DarkTheme.BG_APP);

        detailBtn.addActionListener(e -> showErrorDetail());
        resolveBtn.addActionListener(e -> resolveSelectedError());
        exportBtn.addActionListener(e -> exportErrorsCsv());

        toolbar.add(DarkTheme.label("Tìm lỗi:", DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED));
        toolbar.add(eSearch);
        toolbar.add(DarkTheme.label("Mức độ:", DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED));
        toolbar.add(eSevFilter);
        toolbar.add(detailBtn);
        toolbar.add(resolveBtn);
        toolbar.add(exportBtn);

        DarkTheme.styleTable(eTable);
        setColumnWidths(eTable, 95, 95, 95, 110, 130, 140, 120, 130, 130, 120, 260);
        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setOpaque(false);
        body.add(toolbar, BorderLayout.NORTH);
        body.add(DarkTheme.darkScroll(eTable), BorderLayout.CENTER);

        page.add(header, BorderLayout.NORTH);
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private void wireNavigation() {
        navClients.addActionListener(e -> selectPage("CLIENTS", navClients));
        navDatabase.addActionListener(e -> selectPage("DATABASE", navDatabase));
        navErrors.addActionListener(e -> selectPage("ERRORS", navErrors));
        selectPage("CLIENTS", navClients);
    }

    private void selectPage(String key, JButton active) {
        pages.show(pageContainer, key);
        for (JButton b : List.of(navClients, navDatabase, navErrors)) {
            b.setBackground(b == active ? new Color(14, 116, 144) : DarkTheme.BG_CARD);
        }
    }

    public void refreshAll() {
        refreshClients();
        refreshDatabase();
        refreshErrors();
        topRefreshInfo.setText("Cập nhật: " + TIME_FMT.format(java.time.Instant.now()));
    }

    private void refreshClients() {
        List<ClientSnapshot> all = sessionManager.listAllClients();
        long online = all.stream().filter(c -> c.status() == ClientSessionManager.ConnectionStatus.ONLINE).count();
        long offline = all.size() - online;
        long authed = all.stream().filter(c -> c.status() == ClientSessionManager.ConnectionStatus.ONLINE && c.authenticated()).count();

        cTotalVal.setText(String.valueOf(all.size()));
        cOnlineVal.setText(String.valueOf(online));
        cOfflineVal.setText(String.valueOf(offline));
        cAuthVal.setText(String.valueOf(authed));
        cChart.setBars(List.of(
                new Bar("Online", online, DarkTheme.SUCCESS),
                new Bar("Đã xác thực", authed, DarkTheme.ACCENT),
                new Bar("Offline/Kick", offline, DarkTheme.TEXT_MUTED)
        ));

        String q = cSearch.getText().trim().toLowerCase(Locale.ROOT);
        String st = String.valueOf(cStatusFilter.getSelectedItem());
        List<ClientSnapshot> filtered = new ArrayList<>();
        cModel.setRowCount(0);
        for (ClientSnapshot c : all) {
            if (!"Tất cả".equals(st) && !c.status().name().equals(st)) continue;
            if (!q.isEmpty()) {
                String blob = (c.clientId() + " " + c.remoteIp() + " " + safe(c.username()) + " " + safe(c.role())).toLowerCase(Locale.ROOT);
                if (!blob.contains(q)) continue;
            }
            filtered.add(c);
            cModel.addRow(new Object[]{
                    c.clientId(),
                    c.remoteIp() + ":" + c.remotePort(),
                    c.status().name(),
                    c.authenticated() ? "AUTHENTICATED" : "ANONYMOUS",
                    safe(c.username()),
                    safe(c.role()),
                    TIME_FMT.format(c.connectedAt()),
                    TIME_FMT.format(c.lastActivityAt()),
                    safe(c.lastAction()),
                    safe(c.lastRequestId()),
                    c.lastLatencyMs() + " ms"
            });
        }
        visibleClients = filtered;
    }

    private void refreshDatabase() {
        MetricsSnapshot m = monitoring.snapshot();
        dTotalVal.setText(String.valueOf(m.totalDbQueries()));
        dSuccessVal.setText(String.valueOf(m.successDbQueries()));
        dFailedVal.setText(String.valueOf(m.failedDbQueries()));
        dSlowVal.setText(String.valueOf(m.slowDbQueries()));

        dChart.setBars(List.of(
                new Bar("Thành công", m.successDbQueries(), DarkTheme.SUCCESS),
                new Bar("Truy vấn chậm", m.slowDbQueries(), DarkTheme.WARNING),
                new Bar("Thất bại", m.failedDbQueries(), DarkTheme.DANGER)
        ));

        String q = dSearch.getText().trim().toLowerCase(Locale.ROOT);
        String type = String.valueOf(dTypeFilter.getSelectedItem());
        dModel.setRowCount(0);
        for (DbQueryEntry entry : monitoring.recentDbQueries()) {
            if (!"Tất cả".equals(type) && !entry.queryType().equals(type)) continue;
            if (!q.isEmpty()) {
                String blob = (entry.requestId() + " " + entry.module() + " " + entry.queryType()).toLowerCase(Locale.ROOT);
                if (!blob.contains(q)) continue;
            }
            String status = !entry.success() ? "FAILED" : (entry.slow() ? "SLOW" : "OK");
            dModel.addRow(new Object[]{
                    TIME_FMT.format(entry.timestamp()),
                    entry.requestId(),
                    entry.module(),
                    entry.queryType(),
                    entry.durationMs() + " ms",
                    entry.affectedRows(),
                    entry.txStatus(),
                    status,
                    entry.safeError()
            });
        }
    }

    private void refreshErrors() {
        MetricsSnapshot m = monitoring.snapshot();
        List<ErrorEntry> all = monitoring.recentErrors();
        long critCount = all.stream().filter(e -> e.severity == Severity.CRITICAL).count();
        long errCount = all.stream().filter(e -> e.severity == Severity.ERROR).count();
        long warnCount = all.stream().filter(e -> e.severity == Severity.WARNING).count();

        eTotalVal.setText(String.valueOf(m.totalErrors()));
        eCritVal.setText(String.valueOf(critCount));
        eSecVal.setText(String.valueOf(m.securityEvents()));
        eDroppedVal.setText(String.valueOf(m.droppedEvents()));

        eChart.setBars(List.of(
                new Bar("CRITICAL", critCount, DarkTheme.DANGER),
                new Bar("ERROR", errCount, new Color(248, 113, 113)),
                new Bar("WARNING", warnCount, DarkTheme.WARNING)
        ));

        String q = eSearch.getText().trim().toLowerCase(Locale.ROOT);
        String sev = String.valueOf(eSevFilter.getSelectedItem());
        List<ErrorEntry> filtered = new ArrayList<>();
        eModel.setRowCount(0);
        for (ErrorEntry entry : all) {
            if (!"Tất cả".equals(sev) && !entry.severity.name().equals(sev)) continue;
            if (!q.isEmpty()) {
                String blob = (entry.errorId + " " + entry.module + " " + entry.errorCode + " " + entry.safeMessage + " " + entry.username)
                        .toLowerCase(Locale.ROOT);
                if (!blob.contains(q)) continue;
            }
            filtered.add(entry);
            eModel.addRow(new Object[]{
                    entry.errorId,
                    TIME_FMT.format(entry.timestamp),
                    entry.severity.name(),
                    entry.module,
                    entry.errorCode,
                    entry.requestId,
                    entry.clientId,
                    entry.username,
                    entry.exceptionType,
                    entry.resolved ? "RESOLVED" : "OPEN",
                    entry.safeMessage
            });
        }
        visibleErrors = filtered;
    }

    private void showClientDetail() {
        int row = cTable.getSelectedRow();
        if (row < 0 || row >= visibleClients.size()) return;
        ClientSnapshot c = visibleClients.get(row);
        String text = String.format(
                "Client ID: %s%nIP/Port: %s:%d%nTrạng thái: %s%nXác thực: %s%nUsername: %s%nHọ tên: %s%nRole: %s%nKết nối lúc: %s%nHoạt động cuối: %s%nAction gần nhất: %s%nRequest ID: %s%nĐộ trễ: %d ms",
                c.clientId(), c.remoteIp(), c.remotePort(), c.status(),
                c.authenticated() ? "Đã xác thực" : "Chưa xác thực",
                safe(c.username()), safe(c.displayName()), safe(c.role()),
                c.connectedAt(), c.lastActivityAt(), safe(c.lastAction()), safe(c.lastRequestId()), c.lastLatencyMs()
        );
        showTextDialog("Chi tiết Session Client", text);
    }

    private void showActivityHistory() {
        StringBuilder sb = new StringBuilder();
        for (ActivityEntry a : sessionManager.listActivityHistory()) {
            sb.append(String.format("%s | %s | user=%s | ip=%s | action=%s | req=%s | %dms | %s (%s)%n",
                    TIME_FMT.format(a.timestamp()), a.clientId(), safe(a.username()), a.remoteIp(),
                    a.action(), a.requestId(), a.latencyMs(), a.success() ? "OK" : "FAIL", a.detail()));
        }
        if (sb.isEmpty()) sb.append("Chưa có lịch sử hoạt động.");
        showTextDialog("Lịch sử hoạt động Client (gần nhất)", sb.toString());
    }

    private void kickSelectedClient() {
        if (!adminPrivilege) {
            JOptionPane.showMessageDialog(this, "Không có quyền quản trị để ngắt kết nối Client.", "Từ chối", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int row = cTable.getSelectedRow();
        if (row < 0 || row >= visibleClients.size()) return;
        ClientSnapshot c = visibleClients.get(row);
        if (sessionManager.kickClient(c.clientId())) {
            refreshClients();
        } else {
            JOptionPane.showMessageDialog(this, "Client đã ngắt kết nối trước đó.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void showErrorDetail() {
        int row = eTable.getSelectedRow();
        if (row < 0 || row >= visibleErrors.size()) return;
        ErrorEntry e = visibleErrors.get(row);
        StringBuilder sb = new StringBuilder();
        sb.append("Error ID: ").append(e.errorId)
          .append("\nTimestamp: ").append(e.timestamp)
          .append("\nSeverity: ").append(e.severity)
          .append("\nModule: ").append(e.module)
          .append("\nError Code: ").append(e.errorCode)
          .append("\nRequest ID: ").append(e.requestId)
          .append("\nClient ID: ").append(e.clientId)
          .append("\nUsername: ").append(e.username)
          .append("\nResolved: ").append(e.resolved)
          .append("\nMessage: ").append(e.safeMessage);
        if (adminPrivilege && e.stackTrace != null && !e.stackTrace.isBlank()) {
            sb.append("\n\n--- STACK TRACE (Admin Only) ---\n").append(e.stackTrace);
        } else if (!adminPrivilege) {
            sb.append("\n\n[Stack trace bị ẩn vì thiếu quyền quản trị]");
        }
        showTextDialog("Chi tiết sự cố: " + e.errorId, sb.toString());
    }

    private void resolveSelectedError() {
        int row = eTable.getSelectedRow();
        if (row < 0 || row >= visibleErrors.size()) return;
        ErrorEntry e = visibleErrors.get(row);
        monitoring.markErrorResolved(e.errorId);
        refreshErrors();
    }

    private void exportErrorsCsv() {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File("error-center-report.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.writeString(chooser.getSelectedFile().toPath(), monitoring.exportErrorsCsv(), StandardCharsets.UTF_8);
            JOptionPane.showMessageDialog(this, "Đã xuất báo cáo lỗi thành công.", "Hoàn tất", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Không thể ghi file: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void showTextDialog(String title, String content) {
        JTextArea area = new JTextArea(content, 20, 72);
        area.setEditable(false);
        area.setFont(DarkTheme.FONT_MONO);
        area.setBackground(DarkTheme.BG_APP);
        area.setForeground(DarkTheme.TEXT_PRIMARY);
        JScrollPane sp = DarkTheme.darkScroll(area);
        JOptionPane.showMessageDialog(this, sp, title, JOptionPane.PLAIN_MESSAGE);
    }

    private static JButton navButton(String text) {
        JButton b = DarkTheme.button(text, DarkTheme.BG_CARD);
        b.setHorizontalAlignment(JButton.LEFT);
        return b;
    }

    private static JLabel metricLabel() {
        return DarkTheme.label("0", DarkTheme.FONT_METRIC, DarkTheme.TEXT_PRIMARY);
    }

    private static JPanel metricCard(String title, JLabel valueLabel, Color accent) {
        JPanel card = DarkTheme.card();
        card.setLayout(new BorderLayout(4, 6));
        card.add(DarkTheme.label(title, DarkTheme.FONT_BODY, DarkTheme.TEXT_MUTED), BorderLayout.NORTH);
        valueLabel.setForeground(accent);
        card.add(valueLabel, BorderLayout.CENTER);
        return card;
    }

    private static void setColumnWidths(JTable table, int... widths) {
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        for (int i = 0; i < widths.length && i < table.getColumnModel().getColumnCount(); i++) {
            var col = table.getColumnModel().getColumn(i);
            col.setPreferredWidth(widths[i]);
            col.setMinWidth(Math.min(widths[i], 70));
        }
    }

    private static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private static String safe(String s) {
        return (s == null || s.isBlank()) ? "-" : s;
    }
}
