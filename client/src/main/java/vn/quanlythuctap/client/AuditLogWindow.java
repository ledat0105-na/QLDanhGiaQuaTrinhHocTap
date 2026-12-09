package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;

/**
 * Admin-only paginated Audit Log viewer in Swing (via socket 9443 action {@code AUDIT_LOG_LIST}).
 */
public final class AuditLogWindow extends JFrame {
    private final Session actor;
    private final UnifiedSocketClient socket;
    private final JTextField actorField = new JTextField(12);
    private final JTextField categoryField = new JTextField(12);
    private final vn.quanlythuctap.client.ui.DatePickerField fromDateField = new vn.quanlythuctap.client.ui.DatePickerField();
    private final vn.quanlythuctap.client.ui.DatePickerField toDateField = new vn.quanlythuctap.client.ui.DatePickerField();
    private final JButton searchBtn = new JButton("Lọc");
    private final JButton prevBtn = new JButton("← Trang trước");
    private final JButton nextBtn = new JButton("Trang sau →");
    private final JLabel pageLabel = new JLabel("Trang 1/1");
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"ID", "Thời gian", "Người thao tác", "Loại", "Hành động", "Trước", "Sau", "Chi tiết"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private int currentPage = 0;
    private int totalPages = 1;

    public AuditLogWindow(Session actor, UnifiedSocketClient socket) {
        super("Nhật ký thao tác hệ thống (Quản trị) · " + actor.name());
        this.actor = actor;
        this.socket = socket;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        filters.add(new JLabel("Người:")); filters.add(actorField);
        filters.add(new JLabel("Loại/Hành động:")); filters.add(categoryField);
        filters.add(new JLabel("Từ ngày:")); filters.add(fromDateField);
        filters.add(new JLabel("Đến ngày:")); filters.add(toDateField);
        filters.add(searchBtn);
        add(filters, BorderLayout.NORTH);

        JTable table = new JTable(model);
        table.setRowHeight(24);
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel pager = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        pager.add(prevBtn);
        pager.add(pageLabel);
        pager.add(nextBtn);
        add(pager, BorderLayout.SOUTH);

        searchBtn.addActionListener(e -> { currentPage = 0; loadPage(); });
        prevBtn.addActionListener(e -> { if (currentPage > 0) { currentPage--; loadPage(); } });
        nextBtn.addActionListener(e -> { if (currentPage + 1 < totalPages) { currentPage++; loadPage(); } });

        setSize(1080, 620);
        setLocationRelativeTo(null);
        loadPage();
    }

    public void loadPage() {
        searchBtn.setEnabled(false);
        new SwingWorker<JsonNode, Void>() {
            @Override protected JsonNode doInBackground() throws Exception {
                Map<String, Object> payload = new HashMap<>();
                payload.put("actor", actorField.getText().trim());
                payload.put("category", categoryField.getText().trim());
                payload.put("fromDate", fromDateField.getIsoDate());
                payload.put("toDate", toDateField.getIsoDate());
                payload.put("page", currentPage);
                payload.put("pageSize", 20);
                return socket.send("AUDIT_LOG_LIST", actor.token(), payload).payload();
            }
            @Override protected void done() {
                searchBtn.setEnabled(true);
                try {
                    JsonNode res = get();
                    model.setRowCount(0);
                    for (JsonNode item : res.path("items")) {
                        model.addRow(new Object[]{
                                item.path("id").asLong(),
                                item.path("timestamp").asText(),
                                item.path("actor").asText(),
                                item.path("category").asText(),
                                item.path("action").asText(),
                                item.path("beforeValue").asText(),
                                item.path("afterValue").asText(),
                                item.path("detail").asText()
                        });
                    }
                    totalPages = Math.max(1, res.path("totalPages").asInt(1));
                    long total = res.path("total").asLong(0);
                    pageLabel.setText("Trang " + (currentPage + 1) + "/" + totalPages + " (" + total + " bản ghi)");
                    prevBtn.setEnabled(currentPage > 0);
                    nextBtn.setEnabled(currentPage + 1 < totalPages);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    JOptionPane.showMessageDialog(AuditLogWindow.this, cause.getMessage(), "Không tải được nhật ký", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }
}
