package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Executive & Faculty Dashboard in Swing over socket 9443 ({@code EXECUTIVE_DASHBOARD}).
 * Renders KPI summary cards, a custom Swing Graphics2D BarChart by stage, and round comparisons.
 */
public final class ExecutiveDashboardWindow extends JFrame {
    private final Session actor;
    private final UnifiedSocketClient socket;
    private final JLabel kpiTotal = new JLabel("0");
    private final JLabel kpiPending = new JLabel("0");
    private final JLabel kpiInProgress = new JLabel("0");
    private final JLabel kpiCompleted = new JLabel("0");
    private final JLabel kpiOverdue = new JLabel("0");
    private final StageBarChartPanel chartPanel = new StageBarChartPanel();
    private final DefaultTableModel roundModel = new DefaultTableModel(
            new String[]{"Mã đợt", "Tên đợt", "Học kỳ", "Năm học", "Tổng HS", "Đang TT", "Hoàn thành", "Tồn đọng"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };

    public ExecutiveDashboardWindow(Session actor, UnifiedSocketClient socket) {
        super("Bảng điều khiển Điều hành · " + actor.name() + " (" + actor.role() + ")");
        this.actor = actor;
        this.socket = socket;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(10, 10));

        JPanel kpiRow = new JPanel(new GridLayout(1, 5, 8, 8));
        kpiRow.setBorder(BorderFactory.createEmptyBorder(10, 10, 0, 10));
        kpiRow.add(kpiCard("Tổng hồ sơ", kpiTotal, new Color(30, 64, 130)));
        kpiRow.add(kpiCard("Tồn đọng / Chờ xử lý", kpiPending, new Color(180, 110, 20)));
        kpiRow.add(kpiCard("Đang thực tập", kpiInProgress, new Color(25, 115, 165)));
        kpiRow.add(kpiCard("Hoàn thành", kpiCompleted, new Color(30, 130, 75)));
        kpiRow.add(kpiCard("Quá hạn", kpiOverdue, new Color(185, 45, 45)));
        add(kpiRow, BorderLayout.NORTH);

        JTable roundTable = new JTable(roundModel);
        roundTable.setRowHeight(24);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, chartPanel, new JScrollPane(roundTable));
        split.setResizeWeight(0.55);
        add(split, BorderLayout.CENTER);

        JButton refresh = new JButton("Làm mới số liệu");
        refresh.addActionListener(e -> load());
        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        south.add(refresh);
        add(south, BorderLayout.SOUTH);

        setSize(1020, 660);
        setLocationRelativeTo(null);
        load();
    }

    public void load() {
        new SwingWorker<JsonNode, Void>() {
            @Override protected JsonNode doInBackground() throws Exception {
                return socket.send("EXECUTIVE_DASHBOARD", actor.token(), Map.of()).payload();
            }
            @Override protected void done() {
                try {
                    JsonNode data = get();
                    kpiTotal.setText(String.valueOf(data.path("totalDossiers").asInt()));
                    kpiPending.setText(String.valueOf(data.path("pendingCount").asInt()));
                    kpiInProgress.setText(String.valueOf(data.path("inProgressCount").asInt()));
                    kpiCompleted.setText(String.valueOf(data.path("completedCount").asInt()));
                    kpiOverdue.setText(String.valueOf(data.path("overdueCount").asInt()));

                    Map<String, Integer> stages = new LinkedHashMap<>();
                    data.path("byStage").fields().forEachRemaining(e -> stages.put(e.getKey(), e.getValue().asInt()));
                    chartPanel.setData(stages);

                    roundModel.setRowCount(0);
                    for (JsonNode r : data.path("roundComparisons")) {
                        roundModel.addRow(new Object[]{
                                r.path("roundId").asLong(), r.path("roundName").asText(),
                                r.path("semester").asText(), r.path("schoolYear").asText(),
                                r.path("total").asInt(), r.path("inProgress").asInt(),
                                r.path("completed").asInt(), r.path("pending").asInt()
                        });
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    JOptionPane.showMessageDialog(ExecutiveDashboardWindow.this, cause.getMessage(),
                            "Lỗi bảng điều khiển", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private static JPanel kpiCard(String title, JLabel value, Color accent) {
        JPanel p = new JPanel(new BorderLayout(4, 4));
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(accent, 1),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        JLabel t = new JLabel(title);
        t.setForeground(Color.DARK_GRAY);
        value.setFont(value.getFont().deriveFont(Font.BOLD, 22f));
        value.setForeground(accent);
        p.add(t, BorderLayout.NORTH);
        p.add(value, BorderLayout.CENTER);
        return p;
    }

    static final class StageBarChartPanel extends JPanel {
        private Map<String, Integer> data = Map.of();

        StageBarChartPanel() {
            setBackground(Color.WHITE);
            setBorder(BorderFactory.createTitledBorder("Phân bố hồ sơ theo giai đoạn"));
        }

        void setData(Map<String, Integer> data) {
            this.data = data == null ? Map.of() : data;
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (data.isEmpty()) {
                g.drawString("Chưa có dữ liệu hồ sơ.", 24, 50);
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - 60, h = getHeight() - 80;
            int max = data.values().stream().mapToInt(Integer::intValue).max().orElse(1);
            int n = data.size();
            int barW = Math.max(24, Math.min(80, w / Math.max(1, n * 2)));
            int gap = Math.max(12, (w - barW * n) / Math.max(1, n + 1));
            int x = 30 + gap;
            int baseY = getHeight() - 40;
            for (var entry : data.entrySet()) {
                int barH = (int) Math.round((entry.getValue() * 1.0 / max) * Math.max(20, h - 20));
                g2.setColor(new Color(45, 105, 195));
                g2.fillRect(x, baseY - barH, barW, barH);
                g2.setColor(Color.DARK_GRAY);
                g2.drawString(String.valueOf(entry.getValue()), x + barW / 3, baseY - barH - 5);
                String lbl = entry.getKey().length() > 14 ? entry.getKey().substring(0, 14) : entry.getKey();
                g2.drawString(lbl, x, baseY + 15);
                x += barW + gap;
            }
            g2.dispose();
        }
    }
}
