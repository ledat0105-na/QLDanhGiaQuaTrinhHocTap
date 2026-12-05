package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.MatteBorder;
import javax.swing.text.AttributeSet;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.api.SocketClient;

/** Giao diện Terminal màu tối cho Quản trị viên (demo_admin) theo dõi console log thao tác người dùng theo thời gian thực. */
final class ServerConsoleWindow extends JFrame {
    private static final Color TERM_BG = new Color(0x0B1220);
    private static final Color TERM_BAR = new Color(0x111C30);
    private static final Color TERM_BORDER = new Color(0x1E2E4A);
    private static final Color C_TIME = new Color(0x38BDF8);
    private static final Color C_PEER = new Color(0x94A3B8);
    private static final Color C_ACTION = new Color(0xF8FAFC);
    private static final Color C_OK = new Color(0x34D399);
    private static final Color C_ERR = new Color(0xF87171);
    private static final Color C_MS = new Color(0xFBBF24);

    private final Session actor;
    private final SocketClient socket;
    private final JTextPane terminal = new JTextPane();
    private final JTextField filterField = new JTextField(20);
    private final JCheckBox autoRefresh = new JCheckBox("Tự động cập nhật (1.5s)", true);
    private final JCheckBox autoScroll = new JCheckBox("Tự cuộn cuối", true);
    private final JLabel status = new JLabel("Đang kết nối console log Server...");
    private final List<JsonNode> allEntries = new ArrayList<>();
    private long lastSeq = 0;
    private boolean polling;
    private final Timer pollTimer;

    ServerConsoleWindow(Session actor, String host, int port) {
        super("Terminal Server Console · " + host + ":" + port + " (" + actor.name() + ")");
        this.actor = actor;
        this.socket = new SocketClient(host, port);

        setSize(1080, 640);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout());
        getContentPane().setBackground(TERM_BG);

        // Thanh công cụ màu tối
        JPanel top = new JPanel(new BorderLayout(10, 6));
        top.setBackground(TERM_BAR);
        top.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, TERM_BORDER),
                new EmptyBorder(10, 14, 10, 14)));

        JLabel title = new JLabel("● LIVE CONSOLE  ·  " + host + ":" + port);
        title.setFont(new Font("Consolas", Font.BOLD, 14));
        title.setForeground(C_OK);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        controls.setOpaque(false);

        JLabel filterLbl = new JLabel("Lọc:");
        filterLbl.setForeground(new Color(0xCBD5E1));
        filterField.setBackground(TERM_BG);
        filterField.setForeground(Color.WHITE);
        filterField.setCaretColor(Color.WHITE);
        filterField.setFont(new Font("Consolas", Font.PLAIN, 13));
        filterField.setBorder(new CompoundBorder(new LineBorder(TERM_BORDER, 1, true), new EmptyBorder(4, 8, 4, 8)));
        filterField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { renderAll(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { renderAll(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { renderAll(); }
        });

        for (JCheckBox cb : new JCheckBox[]{autoRefresh, autoScroll}) {
            cb.setOpaque(false);
            cb.setForeground(new Color(0xE2E8F0));
            cb.setFocusPainted(false);
        }

        JButton refreshBtn = new JButton("Làm mới");
        UiTheme.styleHeaderActionButton(refreshBtn);
        refreshBtn.addActionListener(e -> pollNow());

        JButton clearBtn = new JButton("Xóa log");
        UiTheme.styleDangerButton(clearBtn);
        clearBtn.addActionListener(e -> clearLog());

        controls.add(filterLbl);
        controls.add(filterField);
        controls.add(autoRefresh);
        controls.add(autoScroll);
        controls.add(refreshBtn);
        controls.add(clearBtn);

        top.add(title, BorderLayout.WEST);
        top.add(controls, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        // Vùng hiển thị Terminal
        terminal.setEditable(false);
        terminal.setBackground(TERM_BG);
        terminal.setForeground(C_ACTION);
        terminal.setFont(new Font("Consolas", Font.PLAIN, 13));
        terminal.setBorder(new EmptyBorder(10, 14, 10, 14));
        JScrollPane scroll = new JScrollPane(terminal);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(TERM_BG);
        add(scroll, BorderLayout.CENTER);

        // Footer
        status.setOpaque(true);
        status.setBackground(TERM_BAR);
        status.setForeground(new Color(0x94A3B8));
        status.setFont(new Font("Consolas", Font.PLAIN, 12));
        status.setBorder(new CompoundBorder(
                new MatteBorder(1, 0, 0, 0, TERM_BORDER),
                new EmptyBorder(6, 14, 6, 14)));
        add(status, BorderLayout.SOUTH);

        pollTimer = new Timer(1500, e -> {
            if (autoRefresh.isSelected()) pollNow();
        });
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { pollTimer.stop(); }
        });

        pollNow();
        pollTimer.start();
    }

    private void pollNow() {
        if (polling) return;
        polling = true;
        final long since = lastSeq;
        new SwingWorker<JsonNode, Void>() {
            @Override protected JsonNode doInBackground() throws Exception {
                return SocketSwingSupport.call(socket, actor.token(), "READ", "/api/hoc-vu/console-log",
                        Map.of("since", String.valueOf(since)), null);
            }
            @Override protected void done() {
                polling = false;
                try {
                    JsonNode arr = get();
                    if (arr != null && arr.isArray() && arr.size() > 0) {
                        boolean hasFilter = !filterField.getText().isBlank();
                        for (JsonNode item : arr) {
                            allEntries.add(item);
                            lastSeq = Math.max(lastSeq, item.path("seq").asLong());
                            if (!hasFilter) appendEntry(item);
                        }
                        if (hasFilter) renderAll();
                        if (autoScroll.isSelected()) {
                            terminal.setCaretPosition(terminal.getDocument().getLength());
                        }
                    }
                    status.setText("Tổng số dòng đã ghi: " + allEntries.size()
                            + "  |  Seq mới nhất: #" + lastSeq
                            + (autoRefresh.isSelected() ? "  |  Đang theo dõi trực tiếp..." : "  |  Đang tạm dừng"));
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    status.setText("Lỗi đọc log: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void clearLog() {
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE", "/api/hoc-vu/console-log/clear", null, null),
                res -> {
                    allEntries.clear();
                    terminal.setText("");
                    status.setText("Đã xóa sạch console log trên Server.");
                });
    }

    private void renderAll() {
        terminal.setText("");
        String needle = filterField.getText().trim().toLowerCase(Locale.ROOT);
        for (JsonNode e : allEntries) {
            if (needle.isEmpty() || matches(e, needle)) {
                appendEntry(e);
            }
        }
        if (autoScroll.isSelected()) {
            terminal.setCaretPosition(terminal.getDocument().getLength());
        }
    }

    private static boolean matches(JsonNode e, String needle) {
        String combined = (e.path("time").asText("") + " " + e.path("peer").asText("") + " "
                + e.path("action").asText("") + " " + e.path("statusText").asText("")).toLowerCase(Locale.ROOT);
        return combined.contains(needle);
    }

    private void appendEntry(JsonNode e) {
        StyledDocument doc = terminal.getStyledDocument();
        try {
            append(doc, "[" + e.path("time").asText() + "] ", style(C_TIME, true));
            append(doc, "[" + e.path("peer").asText() + "] ", style(C_PEER, false));
            append(doc, e.path("action").asText() + " -> ", style(C_ACTION, true));
            boolean ok = e.path("ok").asBoolean(true);
            append(doc, e.path("statusText").asText(), style(ok ? C_OK : C_ERR, true));
            append(doc, " (" + e.path("elapsedMs").asLong() + "ms)\n", style(C_MS, false));
        } catch (Exception ignored) {}
    }

    private static void append(StyledDocument doc, String text, AttributeSet attr) throws Exception {
        doc.insertString(doc.getLength(), text, attr);
    }

    private static SimpleAttributeSet style(Color color, boolean bold) {
        SimpleAttributeSet s = new SimpleAttributeSet();
        StyleConstants.setForeground(s, color);
        StyleConstants.setBold(s, bold);
        return s;
    }
}
