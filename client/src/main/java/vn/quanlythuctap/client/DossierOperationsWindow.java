package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.api.SocketClient;

/**
 * Swing UI for dossier assignment, handover, host-unit intake decision, organisation update,
 * and student supplement (B13 advisor, B20 intake, B21 unit-decision, /organisation, /supplement).
 */
final class DossierOperationsWindow extends JFrame {
    private record Option(long id, String label) {
        @Override public String toString() { return label; }
    }

    private final Session actor;
    private final SocketClient socket;
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Mã HS", "Mã SV", "Sinh viên", "Đợt", "Đơn vị", "Vị trí", "GVHD", "Trạng thái"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JTextArea detail = new JTextArea(5, 40);
    private final JLabel status = new JLabel(" ");
    private final JButton refresh = new JButton("Làm mới");
    private final JButton assignAdvisor = new JButton("Phân công GVHD");
    private final JButton assignOrg = new JButton("Bổ sung đơn vị");
    private final JButton intake = new JButton("Bàn giao sang đơn vị");
    private final JButton unitDecision = new JButton("Đơn vị tiếp nhận / Từ chối");
    private final JButton supplement = new JButton("Sinh viên bổ sung hồ sơ");
    private List<JsonNode> dossiers = List.of();
    private boolean busy;

    DossierOperationsWindow(Session actor, String host, int port) {
        super("Xử lý hồ sơ, Phân công & Tiếp nhận — " + actor.name() + " (" + InternshipView.roleName(actor.role()) + ")");
        this.actor = actor;
        this.socket = new SocketClient(host, port);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1080, 620));
        setLayout(new BorderLayout(8, 8));

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        for (JButton btn : List.of(refresh, assignAdvisor, assignOrg, intake, unitDecision, supplement)) {
            toolbar.add(btn);
        }
        add(toolbar, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) renderSelection();
        });
        detail.setEditable(false);
        detail.setLineWrap(true);
        detail.setWrapStyleWord(true);
        detail.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), new JScrollPane(detail));
        split.setResizeWeight(0.68);
        add(split, BorderLayout.CENTER);

        status.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        add(status, BorderLayout.SOUTH);

        refresh.addActionListener(e -> loadDossiers());
        assignAdvisor.addActionListener(e -> openAssignAdvisor());
        assignOrg.addActionListener(e -> openAssignOrg());
        intake.addActionListener(e -> performIntake());
        unitDecision.addActionListener(e -> openUnitDecision());
        supplement.addActionListener(e -> openSupplement());

        updateControls();
        pack();
        setLocationRelativeTo(null);
        loadDossiers();
    }

    private JsonNode selected() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = table.convertRowIndexToModel(viewRow);
        return modelRow >= 0 && modelRow < dossiers.size() ? dossiers.get(modelRow) : null;
    }

    void loadDossiers() {
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/dossiers", null, null),
                data -> {
                    List<JsonNode> list = new ArrayList<>();
                    if (data != null && data.isArray()) data.forEach(list::add);
                    dossiers = list;
                    model.setRowCount(0);
                    for (JsonNode d : dossiers) {
                        model.addRow(new Object[]{
                                d.path("id").asLong(),
                                SocketSwingSupport.text(d, "studentCode"),
                                SocketSwingSupport.text(d, "studentName"),
                                SocketSwingSupport.text(d, "roundName"),
                                SocketSwingSupport.text(d, "organisationName"),
                                SocketSwingSupport.text(d, "position"),
                                SocketSwingSupport.text(d, "advisorName"),
                                SocketSwingSupport.text(d, "status")
                        });
                    }
                    if (!dossiers.isEmpty()) table.setRowSelectionInterval(0, 0);
                    renderSelection();
                    status.setText("Đã tải " + dossiers.size() + " hồ sơ qua TCP Socket.");
                });
    }

    private void renderSelection() {
        JsonNode d = selected();
        if (d == null) {
            detail.setText("Chọn một hồ sơ trong bảng để xem chi tiết và thao tác.");
        } else {
            detail.setText("Hồ sơ #" + d.path("id").asLong()
                    + " · SV: " + SocketSwingSupport.text(d, "studentCode") + " - " + SocketSwingSupport.text(d, "studentName")
                    + "\nĐợt: " + SocketSwingSupport.text(d, "roundName")
                    + " · Trạng thái: " + SocketSwingSupport.text(d, "status")
                    + "\nĐơn vị: " + SocketSwingSupport.text(d, "organisationName")
                    + " · Vị trí: " + SocketSwingSupport.text(d, "position")
                    + "\nGVHD: " + SocketSwingSupport.text(d, "advisorName")
                    + "\nMô tả: " + SocketSwingSupport.text(d, "description"));
            detail.setCaretPosition(0);
        }
        updateControls();
    }

    private void updateControls() {
        boolean ready = !busy;
        JsonNode d = selected();
        String role = actor.role();
        String st = d == null ? "" : SocketSwingSupport.text(d, "status");

        refresh.setEnabled(ready);
        boolean canAdvisorOrg = List.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI").contains(role);
        assignAdvisor.setVisible(canAdvisorOrg);
        assignAdvisor.setEnabled(ready && d != null && canAdvisorOrg);

        assignOrg.setVisible(canAdvisorOrg);
        assignOrg.setEnabled(ready && d != null && canAdvisorOrg);

        boolean canIntake = "GIAO_VU".equals(role);
        intake.setVisible(canIntake);
        intake.setEnabled(ready && d != null && canIntake && "CHO_TIEP_NHAN".equals(st));

        boolean canUnitDecide = List.of("DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP").contains(role);
        unitDecision.setVisible(canUnitDecide);
        unitDecision.setEnabled(ready && d != null && canUnitDecide && "DA_TIEP_NHAN".equals(st));

        boolean isStudent = "SINH_VIEN".equals(role);
        supplement.setVisible(isStudent);
        supplement.setEnabled(ready && d != null && isStudent);
    }

    private void openAssignAdvisor() {
        JsonNode d = selected();
        if (d == null) return;
        long dossierId = d.path("id").asLong();
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/advisors", null, null),
                data -> {
                    List<Option> options = new ArrayList<>();
                    if (data != null && data.isArray()) {
                        for (JsonNode item : data) {
                            options.add(new Option(item.path("accountId").asLong(),
                                    item.path("accountId").asLong() + " · " + SocketSwingSupport.text(item, "fullName")
                                            + " (" + InternshipView.roleName(SocketSwingSupport.text(item, "role")) + ")"));
                        }
                    }
                    if (options.isEmpty()) {
                        JOptionPane.showMessageDialog(this, "Chưa có giảng viên hướng dẫn hoạt động.");
                        return;
                    }
                    JComboBox<Option> combo = new JComboBox<>(options.toArray(Option[]::new));
                    if (JOptionPane.showConfirmDialog(this, combo, "Phân công GVHD cho hồ sơ #" + dossierId,
                            JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
                    Option chosen = (Option) combo.getSelectedItem();
                    if (chosen == null) return;
                    SocketSwingSupport.runAsync(this, status,
                            () -> { busy = true; updateControls(); },
                            () -> { busy = false; updateControls(); },
                            () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                                    "/api/dossiers/" + dossierId + "/advisor", null,
                                    Map.of("advisorAccountId", chosen.id())),
                            res -> {
                                JOptionPane.showMessageDialog(this, SocketSwingSupport.text(res, "message"));
                                loadDossiers();
                            });
                });
    }

    private void openAssignOrg() {
        JsonNode d = selected();
        if (d == null) return;
        long dossierId = d.path("id").asLong();
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/organisations", null, null),
                data -> {
                    List<Option> options = new ArrayList<>();
                    if (data != null && data.isArray()) {
                        for (JsonNode item : data) {
                            options.add(new Option(item.path("id").asLong(),
                                    item.path("id").asLong() + " · " + SocketSwingSupport.text(item, "name")));
                        }
                    }
                    if (options.isEmpty()) {
                        JOptionPane.showMessageDialog(this, "Chưa có đơn vị thực tập hoạt động.");
                        return;
                    }
                    JComboBox<Option> combo = new JComboBox<>(options.toArray(Option[]::new));
                    if (JOptionPane.showConfirmDialog(this, combo, "Bổ sung đơn vị cho hồ sơ #" + dossierId,
                            JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
                    Option chosen = (Option) combo.getSelectedItem();
                    if (chosen == null) return;
                    SocketSwingSupport.runAsync(this, status,
                            () -> { busy = true; updateControls(); },
                            () -> { busy = false; updateControls(); },
                            () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                                    "/api/dossiers/" + dossierId + "/organisation", null,
                                    Map.of("organisationId", chosen.id())),
                            res -> {
                                JOptionPane.showMessageDialog(this, SocketSwingSupport.text(res, "message"));
                                loadDossiers();
                            });
                });
    }

    private void performIntake() {
        JsonNode d = selected();
        if (d == null) return;
        long dossierId = d.path("id").asLong();
        if (JOptionPane.showConfirmDialog(this,
                "Xác nhận bàn giao hồ sơ #" + dossierId + " sang đơn vị thực tập?",
                "Xác nhận bàn giao", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                        "/api/dossiers/" + dossierId + "/intake", null, null),
                res -> {
                    JOptionPane.showMessageDialog(this, SocketSwingSupport.text(res, "message"));
                    loadDossiers();
                });
    }

    private void openUnitDecision() {
        JsonNode d = selected();
        if (d == null) return;
        long dossierId = d.path("id").asLong();
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "READ",
                        "/api/dossiers/" + dossierId + "/unit-contacts", null, null),
                contacts -> {
                    List<Option> managers = new ArrayList<>();
                    List<Option> instructors = new ArrayList<>();
                    if (contacts != null && contacts.isArray()) {
                        for (JsonNode c : contacts) {
                            Option opt = new Option(c.path("accountId").asLong(),
                                    c.path("accountId").asLong() + " · " + SocketSwingSupport.text(c, "fullName")
                                            + " (" + SocketSwingSupport.text(c, "role") + ")");
                            String role = SocketSwingSupport.text(c, "role");
                            if ("NGUOI_QUAN_LY_THUC_TAP".equals(role) || "DON_VI_THUC_TAP".equals(role)) managers.add(opt);
                            if ("NGUOI_HUONG_DAN".equals(role)) instructors.add(opt);
                        }
                    }
                    JComboBox<String> decisionBox = new JComboBox<>(new String[]{"Tiếp nhận thực tập", "Từ chối tiếp nhận"});
                    JComboBox<Option> managerBox = new JComboBox<>(managers.toArray(Option[]::new));
                    JComboBox<Option> instructorBox = new JComboBox<>(instructors.toArray(Option[]::new));
                    JTextField startDate = new JTextField(LocalDate.now().toString());
                    JTextField endDate = new JTextField(LocalDate.now().plusMonths(2).toString());
                    JTextField location = new JTextField("Phòng Kỹ thuật");
                    JTextArea rules = new JTextArea("Tuân thủ nội quy, bảo mật và chấm công đầy đủ.", 3, 30);
                    JTextArea reason = new JTextArea("Đơn vị đồng ý tiếp nhận sinh viên.", 2, 30);
                    rules.setLineWrap(true);
                    reason.setLineWrap(true);

                    JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
                    form.add(new JLabel("Quyết định")); form.add(decisionBox);
                    form.add(new JLabel("Người quản lý thực tập")); form.add(managerBox);
                    form.add(new JLabel("Người hướng dẫn trực tiếp")); form.add(instructorBox);
                    form.add(new JLabel("Ngày bắt đầu (yyyy-MM-dd)")); form.add(startDate);
                    form.add(new JLabel("Ngày kết thúc (yyyy-MM-dd)")); form.add(endDate);
                    form.add(new JLabel("Địa điểm làm việc")); form.add(location);
                    form.add(new JLabel("Nội quy & yêu cầu")); form.add(new JScrollPane(rules));
                    form.add(new JLabel("Ghi chú / Lý do")); form.add(new JScrollPane(reason));

                    if (JOptionPane.showConfirmDialog(this, form, "Quyết định tiếp nhận — Hồ sơ #" + dossierId,
                            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;

                    boolean accepted = decisionBox.getSelectedIndex() == 0;
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("accepted", accepted);
                    body.put("reason", reason.getText().trim());
                    if (accepted) {
                        Option mgr = (Option) managerBox.getSelectedItem();
                        Option ins = (Option) instructorBox.getSelectedItem();
                        if (mgr == null || ins == null) {
                            JOptionPane.showMessageDialog(this, "Cần chọn cả Người quản lý và Người hướng dẫn.",
                                    "Thiếu thông tin", JOptionPane.ERROR_MESSAGE);
                            return;
                        }
                        body.put("managerAccountId", mgr.id());
                        body.put("instructorAccountId", ins.id());
                        body.put("startDate", startDate.getText().trim());
                        body.put("endDate", endDate.getText().trim());
                        body.put("location", location.getText().trim());
                        body.put("rules", rules.getText().trim());
                    }
                    SocketSwingSupport.runAsync(this, status,
                            () -> { busy = true; updateControls(); },
                            () -> { busy = false; updateControls(); },
                            () -> SocketSwingSupport.call(socket, actor.token(), "CREATE",
                                    "/api/dossiers/" + dossierId + "/unit-decision", null, body),
                            res -> {
                                JOptionPane.showMessageDialog(this, SocketSwingSupport.text(res, "message"));
                                loadDossiers();
                            });
                });
    }

    private void openSupplement() {
        JsonNode d = selected();
        if (d == null) return;
        long dossierId = d.path("id").asLong();
        JTextField position = new JTextField(SocketSwingSupport.text(d, "position"), 28);
        JTextArea description = new JTextArea(SocketSwingSupport.text(d, "description"), 4, 28);
        JTextField evidence = new JTextField(28);
        description.setLineWrap(true);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Vị trí thực tập")); form.add(position);
        form.add(new JLabel("Mô tả cập nhật")); form.add(new JScrollPane(description));
        form.add(new JLabel("Minh chứng bổ sung (bắt buộc)")); form.add(evidence);
        if (JOptionPane.showConfirmDialog(this, form, "Bổ sung hồ sơ #" + dossierId,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of(
                "position", position.getText().trim(),
                "description", description.getText().trim(),
                "evidence", evidence.getText().trim());
        SocketSwingSupport.runAsync(this, status,
                () -> { busy = true; updateControls(); },
                () -> { busy = false; updateControls(); },
                () -> SocketSwingSupport.call(socket, actor.token(), "UPDATE",
                        "/api/dossiers/" + dossierId + "/supplement", null, body),
                res -> {
                    JOptionPane.showMessageDialog(this, SocketSwingSupport.text(res, "message"));
                    loadDossiers();
                });
    }
}
