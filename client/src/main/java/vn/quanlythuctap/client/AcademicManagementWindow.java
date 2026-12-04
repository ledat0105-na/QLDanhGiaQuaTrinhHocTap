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
 * Swing UI for HV-01, HV-02, HV-03 (Campus Units, Host Organisations, Student Profiles,
 * and Admin Accounts/Roles management) over TCP Socket.
 */
final class AcademicManagementWindow extends JFrame {
    private static final String[] ROLES = {
            "SINH_VIEN", "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA", "NHAN_VIEN_DAO_TAO",
            "PHO_PHONG_DAO_TAO", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "HANH_CHINH", "BAN_GIAM_HIEU",
            "GIANG_VIEN_HUONG_DAN", "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN",
            "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "QUAN_TRI"
    };

    private final Session actor;
    private final SocketClient socket;
    private final boolean isAdmin;
    private final JLabel status = new JLabel(" ");

    // Tab 1: Campus Units
    private final DefaultTableModel unitModel = new DefaultTableModel(
            new String[]{"Mã", "Ký hiệu", "Tên đơn vị", "Loại", "Trạng thái"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable unitTable = new JTable(unitModel);
    private List<JsonNode> units = List.of();

    // Tab 2: Host Organisations
    private final DefaultTableModel orgModel = new DefaultTableModel(
            new String[]{"Mã", "Tên đơn vị thực tập", "Địa chỉ", "Đại diện", "Điện thoại", "Trạng thái"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable orgTable = new JTable(orgModel);
    private List<JsonNode> orgs = List.of();

    // Tab 3: Student Profiles
    private final JTextField studentSearch = new JTextField(18);
    private final DefaultTableModel studentModel = new DefaultTableModel(
            new String[]{"ID", "Mã SV", "Họ tên", "Email", "Lớp", "Ngành", "Khoa ID", "Trạng thái"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable studentTable = new JTable(studentModel);
    private List<JsonNode> students = List.of();

    // Tab 4: Accounts (QUAN_TRI only)
    private final DefaultTableModel accountModel = new DefaultTableModel(
            new String[]{"ID", "Tên đăng nhập", "Họ tên", "Email", "Vai trò", "Khoa ID", "Đơn vị ID", "Trạng thái"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable accountTable = new JTable(accountModel);
    private List<JsonNode> accounts = List.of();

    AcademicManagementWindow(Session actor, String host, int port) {
        super("Quản lý học vụ (HV-01..03) — " + actor.name() + " (" + InternshipView.roleName(actor.role()) + ")");
        this.actor = actor;
        this.socket = new SocketClient(host, port);
        this.isAdmin = "QUAN_TRI".equals(actor.role());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1100, 650));
        setLayout(new BorderLayout(8, 8));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("1. Đơn vị nội bộ (HV-01)", buildUnitsTab());
        tabs.addTab("2. Đơn vị thực tập (HV-01)", buildOrgsTab());
        tabs.addTab("3. Hồ sơ sinh viên (HV-03)", buildStudentsTab());
        if (isAdmin) tabs.addTab("4. Tài khoản & Vai trò (HV-02)", buildAccountsTab());
        add(tabs, BorderLayout.CENTER);

        status.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        add(status, BorderLayout.SOUTH);

        pack();
        setLocationRelativeTo(null);
        loadUnits();
        loadOrgs();
        loadStudents();
        if (isAdmin) loadAccounts();
    }

    private JPanel buildUnitsTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton reload = new JButton("Làm mới");
        JButton create = new JButton("Thêm đơn vị");
        JButton edit = new JButton("Sửa đơn vị");
        JButton toggle = new JButton("Đổi trạng thái hoạt động");
        reload.addActionListener(e -> loadUnits());
        create.addActionListener(e -> openUnitDialog(null));
        edit.addActionListener(e -> {
            int r = unitTable.getSelectedRow();
            if (r >= 0) openUnitDialog(units.get(unitTable.convertRowIndexToModel(r)));
        });
        toggle.addActionListener(e -> toggleUnitStatus());
        bar.add(reload); bar.add(create); bar.add(edit); bar.add(toggle);
        p.add(bar, BorderLayout.NORTH);
        unitTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        p.add(new JScrollPane(unitTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildOrgsTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton reload = new JButton("Làm mới");
        JButton create = new JButton("Thêm đơn vị thực tập");
        JButton edit = new JButton("Sửa đơn vị thực tập");
        JButton toggle = new JButton("Đổi trạng thái hoạt động");
        reload.addActionListener(e -> loadOrgs());
        create.addActionListener(e -> openOrgDialog(null));
        edit.addActionListener(e -> {
            int r = orgTable.getSelectedRow();
            if (r >= 0) openOrgDialog(orgs.get(orgTable.convertRowIndexToModel(r)));
        });
        toggle.addActionListener(e -> toggleOrgStatus());
        bar.add(reload); bar.add(create); bar.add(edit); bar.add(toggle);
        p.add(bar, BorderLayout.NORTH);
        orgTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        p.add(new JScrollPane(orgTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildStudentsTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton search = new JButton("Tìm kiếm");
        JButton create = new JButton("Thêm hồ sơ SV");
        JButton edit = new JButton("Sửa hồ sơ SV");
        search.addActionListener(e -> loadStudents());
        create.addActionListener(e -> openStudentDialog(null));
        edit.addActionListener(e -> {
            int r = studentTable.getSelectedRow();
            if (r >= 0) openStudentDialog(students.get(studentTable.convertRowIndexToModel(r)));
        });
        bar.add(new JLabel("Từ khóa (MSSV/Họ tên):")); bar.add(studentSearch); bar.add(search); bar.add(create); bar.add(edit);
        p.add(bar, BorderLayout.NORTH);
        studentTable.setAutoCreateRowSorter(true);
        p.add(new JScrollPane(studentTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildAccountsTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton reload = new JButton("Làm mới");
        JButton create = new JButton("Tạo tài khoản");
        JButton toggle = new JButton("Khóa / Mở khóa tài khoản");
        reload.addActionListener(e -> loadAccounts());
        create.addActionListener(e -> openCreateAccount());
        toggle.addActionListener(e -> toggleAccountStatus());
        bar.add(reload); bar.add(create); bar.add(toggle);
        p.add(bar, BorderLayout.NORTH);
        accountTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        p.add(new JScrollPane(accountTable), BorderLayout.CENTER);
        return p;
    }

    void loadUnits() {
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/hoc-vu/don-vi", null, null),
                data -> {
                    units = toList(data);
                    unitModel.setRowCount(0);
                    for (JsonNode u : units) {
                        unitModel.addRow(new Object[]{u.path("id").asLong(), SocketSwingSupport.text(u, "code"),
                                SocketSwingSupport.text(u, "name"), SocketSwingSupport.text(u, "type"),
                                SocketSwingSupport.text(u, "status")});
                    }
                });
    }

    void loadOrgs() {
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/hoc-vu/don-vi-thuc-tap", null, null),
                data -> {
                    orgs = toList(data);
                    orgModel.setRowCount(0);
                    for (JsonNode o : orgs) {
                        orgModel.addRow(new Object[]{o.path("id").asLong(), SocketSwingSupport.text(o, "name"),
                                SocketSwingSupport.text(o, "address"), SocketSwingSupport.text(o, "representative"),
                                SocketSwingSupport.text(o, "phone"), SocketSwingSupport.text(o, "status")});
                    }
                });
    }

    void loadStudents() {
        String q = studentSearch.getText().trim();
        Map<String, String> query = q.isEmpty() ? null : Map.of("q", q);
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/hoc-vu/sinh-vien", query, null),
                data -> {
                    students = toList(data);
                    studentModel.setRowCount(0);
                    for (JsonNode s : students) {
                        studentModel.addRow(new Object[]{s.path("id").asLong(), SocketSwingSupport.text(s, "studentCode"),
                                SocketSwingSupport.text(s, "fullName"), SocketSwingSupport.text(s, "email"),
                                SocketSwingSupport.text(s, "className"), SocketSwingSupport.text(s, "major"),
                                s.path("facultyId").asLong(), SocketSwingSupport.text(s, "studyStatus")});
                    }
                });
    }

    void loadAccounts() {
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "READ", "/api/hoc-vu/tai-khoan", null, null),
                data -> {
                    accounts = toList(data);
                    accountModel.setRowCount(0);
                    for (JsonNode a : accounts) {
                        accountModel.addRow(new Object[]{a.path("id").asLong(), SocketSwingSupport.text(a, "username"),
                                SocketSwingSupport.text(a, "fullName"), SocketSwingSupport.text(a, "email"),
                                SocketSwingSupport.text(a, "role"), SocketSwingSupport.text(a, "facultyId"),
                                SocketSwingSupport.text(a, "internshipUnitId"), SocketSwingSupport.text(a, "status")});
                    }
                });
    }

    private void openUnitDialog(JsonNode existing) {
        JTextField code = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "code"), 16);
        JTextField name = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "name"), 26);
        JComboBox<String> type = new JComboBox<>(new String[]{"KHOA", "PHONG_DAO_TAO", "PHONG_CTSV", "HANH_CHINH", "BAN_GIAM_HIEU", "KHAC"});
        if (existing != null) type.setSelectedItem(SocketSwingSupport.text(existing, "type"));
        JPanel f = new JPanel(new GridLayout(0, 2, 8, 6));
        f.add(new JLabel("Mã đơn vị (bắt buộc với KHOA)")); f.add(code);
        f.add(new JLabel("Tên đơn vị")); f.add(name);
        f.add(new JLabel("Loại đơn vị")); f.add(type);
        String title = existing == null ? "Thêm đơn vị nội bộ" : "Sửa đơn vị nội bộ #" + existing.path("id").asLong();
        if (JOptionPane.showConfirmDialog(this, f, title, JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of("code", code.getText().trim(), "name", name.getText().trim(), "type", type.getSelectedItem());
        String op = existing == null ? "CREATE" : "UPDATE";
        String path = existing == null ? "/api/hoc-vu/don-vi" : "/api/hoc-vu/don-vi/" + existing.path("id").asLong();
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), op, path, null, body),
                res -> loadUnits());
    }

    private void toggleUnitStatus() {
        int r = unitTable.getSelectedRow();
        if (r < 0) return;
        JsonNode u = units.get(unitTable.convertRowIndexToModel(r));
        String next = "HOAT_DONG".equals(SocketSwingSupport.text(u, "status")) ? "NGUNG_HOAT_DONG" : "HOAT_DONG";
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "UPDATE",
                        "/api/hoc-vu/don-vi/" + u.path("id").asLong() + "/status", null, Map.of("status", next)),
                res -> loadUnits());
    }

    private void openOrgDialog(JsonNode existing) {
        JTextField name = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "name"), 26);
        JTextField addr = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "address"), 26);
        JTextField rep = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "representative"), 22);
        JTextField phone = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "phone"), 16);
        JPanel f = new JPanel(new GridLayout(0, 2, 8, 6));
        f.add(new JLabel("Tên đơn vị thực tập")); f.add(name);
        f.add(new JLabel("Địa chỉ")); f.add(addr);
        f.add(new JLabel("Người đại diện")); f.add(rep);
        f.add(new JLabel("Điện thoại")); f.add(phone);
        String title = existing == null ? "Thêm đơn vị thực tập" : "Sửa đơn vị thực tập #" + existing.path("id").asLong();
        if (JOptionPane.showConfirmDialog(this, f, title, JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = Map.of("name", name.getText().trim(), "address", addr.getText().trim(),
                "representative", rep.getText().trim(), "phone", phone.getText().trim());
        String op = existing == null ? "CREATE" : "UPDATE";
        String path = existing == null ? "/api/hoc-vu/don-vi-thuc-tap" : "/api/hoc-vu/don-vi-thuc-tap/" + existing.path("id").asLong();
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), op, path, null, body),
                res -> loadOrgs());
    }

    private void toggleOrgStatus() {
        int r = orgTable.getSelectedRow();
        if (r < 0) return;
        JsonNode o = orgs.get(orgTable.convertRowIndexToModel(r));
        String next = "HOAT_DONG".equals(SocketSwingSupport.text(o, "status")) ? "NGUNG_HOAT_DONG" : "HOAT_DONG";
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "UPDATE",
                        "/api/hoc-vu/don-vi-thuc-tap/" + o.path("id").asLong() + "/status", null, Map.of("status", next)),
                res -> loadOrgs());
    }

    private void openStudentDialog(JsonNode existing) {
        JTextField user = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "username"), 18);
        user.setEditable(existing == null);
        JTextField pass = new JTextField(existing == null ? "Demo@12345" : "", 18);
        JTextField full = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "fullName"), 22);
        JTextField email = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "email"), 22);
        JTextField code = new JTextField(existing == null ? "" : SocketSwingSupport.text(existing, "studentCode"), 16);
        JTextField facultyId = new JTextField(existing == null ? "1" : String.valueOf(existing.path("facultyId").asLong(1)), 8);
        JTextField cls = new JTextField(existing == null ? "CNTT01" : SocketSwingSupport.text(existing, "className"), 16);
        JTextField major = new JTextField(existing == null ? "Công nghệ thông tin" : SocketSwingSupport.text(existing, "major"), 22);
        JTextField birth = new JTextField(existing == null ? "2004-05-10" : SocketSwingSupport.text(existing, "birthDate"), 14);
        JComboBox<String> st = new JComboBox<>(new String[]{"DANG_HOC", "BAO_LUU", "THOI_HOC", "DA_TOT_NGHIEP"});
        if (existing != null) st.setSelectedItem(SocketSwingSupport.text(existing, "studyStatus"));
        JPanel f = new JPanel(new GridLayout(0, 2, 8, 5));
        f.add(new JLabel("Tên đăng nhập")); f.add(user);
        f.add(new JLabel(existing == null ? "Mật khẩu" : "Mật khẩu mới (để trống nếu giữ nguyên)")); f.add(pass);
        f.add(new JLabel("Họ và tên")); f.add(full);
        f.add(new JLabel("Email")); f.add(email);
        f.add(new JLabel("Mã sinh viên")); f.add(code);
        f.add(new JLabel("Mã Khoa (ID)")); f.add(facultyId);
        f.add(new JLabel("Lớp")); f.add(cls);
        f.add(new JLabel("Ngành")); f.add(major);
        f.add(new JLabel("Ngày sinh (yyyy-MM-dd)")); f.add(birth);
        f.add(new JLabel("Trạng thái học tập")); f.add(st);
        String title = existing == null ? "Tạo hồ sơ sinh viên" : "Sửa hồ sơ sinh viên #" + existing.path("id").asLong();
        if (JOptionPane.showConfirmDialog(this, f, title, JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        long fid;
        try { fid = Long.parseLong(facultyId.getText().trim()); }
        catch (NumberFormatException ex) { JOptionPane.showMessageDialog(this, "Mã Khoa phải là số nguyên."); return; }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", user.getText().trim()); body.put("password", pass.getText());
        body.put("fullName", full.getText().trim()); body.put("email", email.getText().trim());
        body.put("studentCode", code.getText().trim()); body.put("facultyId", fid);
        body.put("className", cls.getText().trim()); body.put("major", major.getText().trim());
        body.put("birthDate", birth.getText().trim()); body.put("studyStatus", st.getSelectedItem());
        String op = existing == null ? "CREATE" : "UPDATE";
        String path = existing == null ? "/api/hoc-vu/sinh-vien" : "/api/hoc-vu/sinh-vien/" + existing.path("id").asLong();
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), op, path, null, body),
                res -> loadStudents());
    }

    private void openCreateAccount() {
        JTextField user = new JTextField(18), pass = new JTextField("Demo@12345", 18), full = new JTextField(22),
                email = new JTextField(22), facultyId = new JTextField(8), unitId = new JTextField(8);
        JComboBox<String> role = new JComboBox<>(ROLES);
        JPanel f = new JPanel(new GridLayout(0, 2, 8, 5));
        f.add(new JLabel("Tên đăng nhập")); f.add(user);
        f.add(new JLabel("Mật khẩu")); f.add(pass);
        f.add(new JLabel("Họ và tên")); f.add(full);
        f.add(new JLabel("Email")); f.add(email);
        f.add(new JLabel("Vai trò")); f.add(role);
        f.add(new JLabel("Mã Khoa (để trống nếu không gắn Khoa)")); f.add(facultyId);
        f.add(new JLabel("Mã Đơn vị TT (để trống nếu không gắn ĐV)")); f.add(unitId);
        if (JOptionPane.showConfirmDialog(this, f, "Tạo tài khoản mới", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", user.getText().trim()); body.put("password", pass.getText());
        body.put("fullName", full.getText().trim()); body.put("email", email.getText().trim());
        body.put("role", role.getSelectedItem());
        body.put("facultyId", parseNullableLong(facultyId.getText()));
        body.put("internshipUnitId", parseNullableLong(unitId.getText()));
        body.put("status", "HOAT_DONG");
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "CREATE", "/api/hoc-vu/tai-khoan", null, body),
                res -> loadAccounts());
    }

    private void toggleAccountStatus() {
        int r = accountTable.getSelectedRow();
        if (r < 0) return;
        JsonNode a = accounts.get(accountTable.convertRowIndexToModel(r));
        String next = "HOAT_DONG".equals(SocketSwingSupport.text(a, "status")) ? "BI_KHOA" : "HOAT_DONG";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", SocketSwingSupport.text(a, "username"));
        body.put("password", "");
        body.put("fullName", SocketSwingSupport.text(a, "fullName"));
        body.put("email", SocketSwingSupport.text(a, "email"));
        body.put("role", SocketSwingSupport.text(a, "role"));
        body.put("facultyId", a.path("facultyId").isNumber() ? a.path("facultyId").asLong() : null);
        body.put("internshipUnitId", a.path("internshipUnitId").isNumber() ? a.path("internshipUnitId").asLong() : null);
        body.put("status", next);
        SocketSwingSupport.runAsync(this, status, null, null,
                () -> SocketSwingSupport.call(socket, actor.token(), "UPDATE",
                        "/api/hoc-vu/tai-khoan/" + a.path("id").asLong(), null, body),
                res -> loadAccounts());
    }

    private static Long parseNullableLong(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return Long.parseLong(raw.trim());
    }

    private static List<JsonNode> toList(JsonNode arr) {
        List<JsonNode> list = new ArrayList<>();
        if (arr != null && arr.isArray()) arr.forEach(list::add);
        return list;
    }
}
