package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.InternshipRemote.Session;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import java.util.concurrent.ExecutionException;

final class AccountManagementWindow extends JDialog {
    private static final int PAGE_SIZE = 5;
    private static final List<RoleChoice> ROLE_CHOICES = List.of(
            new RoleChoice("NHAN_VIEN_DAO_TAO", "Nhân viên phòng đào tạo"),
            new RoleChoice("PHO_PHONG_DAO_TAO", "Phó phòng đào tạo"),
            new RoleChoice("NHAN_VIEN_CTSV", "Nhân viên công tác sinh viên"),
            new RoleChoice("PHO_PHONG_CTSV", "Phó phòng công tác sinh viên"),
            new RoleChoice("GIAO_VU", "Giáo vụ khoa"),
            new RoleChoice("TRUONG_KHOA", "Trưởng khoa"),
            new RoleChoice("PHO_KHOA", "Phó khoa"),
            new RoleChoice("GIANG_VIEN_HUONG_DAN", "Giảng viên hướng dẫn"),
            new RoleChoice("HANH_CHINH", "Hành chính / Văn thư"),
            new RoleChoice("BAN_GIAM_HIEU", "Ban giám hiệu"),
            new RoleChoice("DON_VI_THUC_TAP", "Đơn vị thực tập"),
            new RoleChoice("NGUOI_TIEP_NHAN", "Người tiếp nhận tại đơn vị"),
            new RoleChoice("NGUOI_QUAN_LY_THUC_TAP", "Quản lý thực tập tại đơn vị"),
            new RoleChoice("NGUOI_HUONG_DAN", "Người hướng dẫn tại đơn vị"),
            new RoleChoice("QUAN_TRI", "Quản trị viên"),
            new RoleChoice("SINH_VIEN", "Sinh viên")
    );
    private static final Set<String> FACULTY_ROLES = Set.of("SINH_VIEN", "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU");
    private static final Set<String> UNIT_ROLES = Set.of(
            "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN"
    );

    private record RoleChoice(String code, String label) {
        @Override
        public String toString() {
            return label + " (" + code + ")";
        }
    }

    private record RefItem(long id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private final AcademicCatalogApi api;
    private final String token;
    private final boolean isAdmin;
    final JTabbedPane tabs = new JTabbedPane();

    private final DefaultTableModel accountModel = new DefaultTableModel(
            new String[]{"ID", "Tên đăng nhập", "Họ tên", "Email", "Vai trò", "Phạm vi", "Trạng thái"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable accountTable = new JTable(accountModel);
    private final JTextField accountSearch = new JTextField(18);
    private final JButton accountRefresh = new JButton("Làm mới");
    private final JButton accountCreate = new JButton("Thêm tài khoản");
    private final JButton accountEdit = new JButton("Sửa tài khoản");
    final JButton accountResetPassword = new JButton("Đặt lại mật khẩu");
    private final JButton accountPreviousPage = new JButton("‹ Trước");
    private final JButton accountNextPage = new JButton("Sau ›");
    private final JLabel accountPageInfo = new JLabel("Trang 1/1");
    private final JLabel accountStatus = new JLabel("Đang tải danh sách tài khoản...");

    private final DefaultTableModel lockedModel = new DefaultTableModel(
            new String[]{"Tên đăng nhập", "Địa chỉ IP", "Số lần sai", "Cấp khóa", "Hết khóa lúc", "Còn lại (giây)"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    final JTable lockedTable = new JTable(lockedModel);
    final JButton lockedRefresh = new JButton("Làm mới");
    final JButton lockedUnlock = new JButton("Mở khóa đăng nhập");
    private final JLabel lockedStatus = new JLabel(" ");
    private List<JsonNode> lockedEntries = List.of();

    private final DefaultTableModel studentModel = new DefaultTableModel(
            new String[]{"ID", "MSSV", "Họ tên", "Khoa", "Lớp", "Ngành", "Ngày sinh", "Email", "Tài khoản", "Học tập", "TK"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable studentTable = new JTable(studentModel);
    private final JComboBox<RefItem> studentFacultyFilter = new JComboBox<>();
    private final JTextField studentSearch = new JTextField(18);
    private final JButton studentRefresh = new JButton("Lọc / Làm mới");
    private final JButton studentCreate = new JButton("Thêm sinh viên");
    private final JButton studentEdit = new JButton("Sửa sinh viên");
    private final JButton studentPreviousPage = new JButton("‹ Trước");
    private final JButton studentNextPage = new JButton("Sau ›");
    private final JLabel studentPageInfo = new JLabel("Trang 1/1");
    private final JLabel studentStatus = new JLabel("Đang tải danh sách sinh viên...");

    private List<JsonNode> accounts = List.of();
    private List<JsonNode> students = List.of();
    private List<RefItem> activeFaculties = List.of();
    private List<RefItem> activeUnits = List.of();
    private int accountPage;
    private int studentPage;

    AccountManagementWindow(Frame owner, AcademicCatalogApi api, Session session) {
        super(owner, "Quản lý tài khoản & Sinh viên", ModalityType.APPLICATION_MODAL);
        UiTheme.installGlobalDefaults();
        this.api = api;
        this.token = session.token();
        this.isAdmin = "QUAN_TRI".equals(session.role());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        getContentPane().setBackground(UiTheme.BG_APP);
        setMinimumSize(new Dimension(1080, 640));

        if (isAdmin) {
            tabs.addTab("Tài khoản nhân viên / hệ thống", buildAccountPanel());
        }
        tabs.addTab("Sinh viên (Khoa / Lớp / Tài khoản)", buildStudentPanel());
        if (isAdmin) {
            tabs.addTab("Tài khoản bị khóa", buildLockedPanel());
        }
        tabs.addChangeListener(e -> reloadSelectedTab());
        add(tabs, BorderLayout.CENTER);

        pack();
        setSize(1140, 680);
        setLocationRelativeTo(owner);
        reloadSelectedTab();
    }

    private JPanel buildAccountPanel() {
        var panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(UiTheme.BG_APP);
        panel.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        UiTheme.styleInput(accountSearch);
        UiTheme.styleSecondaryButton(accountRefresh);
        UiTheme.stylePrimaryButton(accountCreate);
        UiTheme.styleSecondaryButton(accountEdit);
        UiTheme.styleDangerButton(accountResetPassword);
        UiTheme.styleSecondaryButton(accountPreviousPage);
        UiTheme.styleSecondaryButton(accountNextPage);

        var top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.setOpaque(false);
        top.add(new JLabel("Tìm nhanh:"));
        top.add(accountSearch);
        top.add(accountRefresh);
        top.add(accountCreate);
        top.add(accountEdit);
        top.add(accountResetPassword);
        panel.add(top, BorderLayout.NORTH);

        accountTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        accountTable.setAutoCreateRowSorter(true);
        UiTheme.styleTable(accountTable, 6);
        styleIdColumn(accountTable);
        var scroll = new JScrollPane(accountTable);
        UiTheme.styleScroll(scroll);
        panel.add(scroll, BorderLayout.CENTER);

        var bottom = new JPanel(new BorderLayout(8, 6));
        bottom.setOpaque(false);
        accountStatus.setForeground(UiTheme.TEXT_SECONDARY);
        bottom.add(accountStatus, BorderLayout.WEST);
        var paging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        paging.setOpaque(false);
        paging.add(accountPreviousPage);
        paging.add(accountPageInfo);
        paging.add(accountNextPage);
        bottom.add(paging, BorderLayout.EAST);
        panel.add(bottom, BorderLayout.SOUTH);

        accountSearch.addActionListener(e -> { accountPage = 0; renderAccounts(); });
        accountRefresh.addActionListener(e -> { accountPage = 0; reloadAccounts(); });
        accountCreate.addActionListener(e -> openAccountDialog(null));
        accountEdit.addActionListener(e -> {
            JsonNode selected = selectedItem(accountTable, accounts);
            if (selected != null) openAccountDialog(selected);
        });
        accountResetPassword.addActionListener(e -> {
            JsonNode selected = selectedItem(accountTable, accounts);
            if (selected != null) resetAccountPassword(selected);
        });
        accountTable.getSelectionModel().addListSelectionListener(e -> {
            boolean hasSel = accountTable.getSelectedRow() >= 0;
            accountEdit.setEnabled(hasSel);
            accountResetPassword.setEnabled(hasSel);
        });
        accountTable.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getButton() != java.awt.event.MouseEvent.BUTTON1 || event.getClickCount() != 1) return;
                int row = accountTable.rowAtPoint(event.getPoint());
                if (row < 0) return;
                accountTable.setRowSelectionInterval(row, row);
                JsonNode selected = selectedItem(accountTable, accounts);
                if (selected != null) showAccountDetails(selected);
            }
        });
        accountPreviousPage.addActionListener(e -> { accountPage--; renderAccounts(); });
        accountNextPage.addActionListener(e -> { accountPage++; renderAccounts(); });
        accountEdit.setEnabled(false);
        accountResetPassword.setEnabled(false);
        return panel;
    }

    private JPanel buildLockedPanel() {
        var panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(UiTheme.BG_APP);
        panel.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        UiTheme.styleSecondaryButton(lockedRefresh);
        UiTheme.stylePrimaryButton(lockedUnlock);

        var top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.setOpaque(false);
        top.add(new JLabel("Danh sách các cặp (tài khoản, IP) đang bị tạm khóa đăng nhập:"));
        top.add(lockedRefresh);
        panel.add(top, BorderLayout.NORTH);

        lockedTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        lockedTable.setAutoCreateRowSorter(true);
        UiTheme.styleTable(lockedTable);
        var scroll = new JScrollPane(lockedTable);
        UiTheme.styleScroll(scroll);
        panel.add(scroll, BorderLayout.CENTER);

        var bottom = new JPanel(new BorderLayout(8, 6));
        bottom.setOpaque(false);
        var btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        btns.setOpaque(false);
        btns.add(lockedUnlock);
        bottom.add(btns, BorderLayout.WEST);
        lockedStatus.setForeground(UiTheme.TEXT_SECONDARY);
        bottom.add(lockedStatus, BorderLayout.EAST);
        panel.add(bottom, BorderLayout.SOUTH);

        lockedRefresh.addActionListener(e -> reloadLockedAccounts());
        lockedUnlock.addActionListener(e -> unlockSelectedAccount());
        lockedTable.getSelectionModel().addListSelectionListener(e ->
                lockedUnlock.setEnabled(lockedTable.getSelectedRow() >= 0));
        lockedUnlock.setEnabled(false);
        return panel;
    }

    private JPanel buildStudentPanel() {
        var panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(UiTheme.BG_APP);
        panel.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        UiTheme.styleCombo(studentFacultyFilter);
        UiTheme.styleInput(studentSearch);
        UiTheme.styleSecondaryButton(studentRefresh);
        UiTheme.stylePrimaryButton(studentCreate);
        UiTheme.styleSecondaryButton(studentEdit);
        UiTheme.styleSecondaryButton(studentPreviousPage);
        UiTheme.styleSecondaryButton(studentNextPage);

        var top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.setOpaque(false);
        top.add(new JLabel("Khoa:"));
        top.add(studentFacultyFilter);
        top.add(new JLabel("Từ khóa (MSSV / Tên / Lớp):"));
        top.add(studentSearch);
        top.add(studentRefresh);
        top.add(studentCreate);
        top.add(studentEdit);
        panel.add(top, BorderLayout.NORTH);

        studentTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        studentTable.setAutoCreateRowSorter(true);
        UiTheme.styleTable(studentTable, 10);
        styleIdColumn(studentTable);
        var scroll = new JScrollPane(studentTable);
        UiTheme.styleScroll(scroll);
        panel.add(scroll, BorderLayout.CENTER);

        var bottom = new JPanel(new BorderLayout(8, 6));
        bottom.setOpaque(false);
        studentStatus.setForeground(UiTheme.TEXT_SECONDARY);
        bottom.add(studentStatus, BorderLayout.WEST);
        var paging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        paging.setOpaque(false);
        paging.add(studentPreviousPage);
        paging.add(studentPageInfo);
        paging.add(studentNextPage);
        bottom.add(paging, BorderLayout.EAST);
        panel.add(bottom, BorderLayout.SOUTH);

        studentSearch.addActionListener(e -> { studentPage = 0; reloadStudents(); });
        studentRefresh.addActionListener(e -> { studentPage = 0; reloadStudents(); });
        studentCreate.addActionListener(e -> openStudentDialog(null));
        studentEdit.addActionListener(e -> {
            JsonNode selected = selectedItem(studentTable, students);
            if (selected != null) openStudentDialog(selected);
        });
        studentTable.getSelectionModel().addListSelectionListener(e ->
                studentEdit.setEnabled(studentTable.getSelectedRow() >= 0));
        studentTable.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getButton() != java.awt.event.MouseEvent.BUTTON1 || event.getClickCount() != 1) return;
                int row = studentTable.rowAtPoint(event.getPoint());
                if (row < 0) return;
                studentTable.setRowSelectionInterval(row, row);
                JsonNode selected = selectedItem(studentTable, students);
                if (selected != null) showStudentDetails(selected);
            }
        });
        studentPreviousPage.addActionListener(e -> { studentPage--; renderStudents(); });
        studentNextPage.addActionListener(e -> { studentPage++; renderStudents(); });
        studentEdit.setEnabled(false);
        return panel;
    }

    private void reloadSelectedTab() {
        if (!isAdmin) {
            reloadStudents();
            return;
        }
        int idx = tabs.getSelectedIndex();
        if (idx == 0) {
            reloadAccounts();
        } else if (idx == 1) {
            reloadStudents();
        } else {
            reloadLockedAccounts();
        }
    }

    private void reloadLockedAccounts() {
        lockedStatus.setText("Đang tải danh sách tài khoản bị khóa...");
        lockedRefresh.setEnabled(false);
        lockedUnlock.setEnabled(false);
        new SwingWorker<List<JsonNode>, Void>() {
            @Override
            protected List<JsonNode> doInBackground() throws Exception {
                return api.listLockedAccounts(token);
            }

            @Override
            protected void done() {
                lockedRefresh.setEnabled(true);
                try {
                    lockedEntries = get();
                    lockedModel.setRowCount(0);
                    for (JsonNode item : lockedEntries) {
                        lockedModel.addRow(new Object[]{
                                text(item, "username"),
                                text(item, "remoteIp"),
                                item.path("failures").asInt(0),
                                item.path("lockoutCount").asInt(1),
                                text(item, "lockedUntil"),
                                item.path("remainingSeconds").asLong(0)
                        });
                    }
                    lockedStatus.setText(lockedEntries.isEmpty()
                            ? "Hiện không có tài khoản nào đang bị khóa đăng nhập."
                            : "Đang bị khóa: " + lockedEntries.size() + " mục");
                    lockedUnlock.setEnabled(lockedTable.getSelectedRow() >= 0);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    lockedStatus.setText("Lỗi tải danh sách khóa: "
                            + vn.quanlythuctap.client.ui.SwingErrorMessages.toFriendlyMessage(ex.getCause()));
                }
            }
        }.execute();
    }

    private void unlockSelectedAccount() {
        int viewRow = lockedTable.getSelectedRow();
        if (viewRow < 0) return;
        int modelRow = lockedTable.convertRowIndexToModel(viewRow);
        String targetUser = String.valueOf(lockedModel.getValueAt(modelRow, 0));
        String targetIp = String.valueOf(lockedModel.getValueAt(modelRow, 1));
        if (JOptionPane.showConfirmDialog(this,
                "Mở khóa đăng nhập cho tài khoản '" + targetUser + "' (IP: " + targetIp + ")?",
                "Xác nhận mở khóa", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        lockedRefresh.setEnabled(false);
        lockedUnlock.setEnabled(false);
        new SwingWorker<JsonNode, Void>() {
            @Override
            protected JsonNode doInBackground() throws Exception {
                return api.unlockAccount(targetUser, targetIp, token);
            }

            @Override
            protected void done() {
                lockedRefresh.setEnabled(true);
                try {
                    get();
                    JOptionPane.showMessageDialog(AccountManagementWindow.this,
                            "Đã mở khóa đăng nhập cho tài khoản '" + targetUser + "'.",
                            "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    reloadLockedAccounts();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    JOptionPane.showMessageDialog(AccountManagementWindow.this,
                            vn.quanlythuctap.client.ui.SwingErrorMessages.toFriendlyMessage(ex.getCause()),
                            "Không thể mở khóa", JOptionPane.ERROR_MESSAGE);
                    reloadLockedAccounts();
                }
            }
        }.execute();
    }

    private void resetAccountPassword(JsonNode selected) {
        long targetId = selected.path("id").asLong();
        String targetUsername = text(selected, "username");
        int confirm = JOptionPane.showConfirmDialog(this,
                "Đặt lại mật khẩu tạm ngẫu nhiên cho tài khoản '" + targetUsername + "'?\n"
                        + "• Toàn bộ phiên đang đăng nhập của tài khoản này sẽ bị thu hồi.\n"
                        + "• Người dùng bắt buộc đổi mật khẩu ở lần đăng nhập kế tiếp.\n"
                        + "• Mật khẩu tạm chỉ hiển thị MỘT LẦN và không được ghi vào log.",
                "Xác nhận đặt lại mật khẩu", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) return;
        setAccountButtonsEnabled(false);
        new SwingWorker<JsonNode, Void>() {
            @Override
            protected JsonNode doInBackground() throws Exception {
                return api.adminResetPassword(targetId, token);
            }

            @Override
            protected void done() {
                setAccountButtonsEnabled(true);
                try {
                    JsonNode res = get();
                    String tempPwd = text(res, "temporaryPassword");
                    showTemporaryPasswordOnceDialog(targetUsername, tempPwd);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    JOptionPane.showMessageDialog(AccountManagementWindow.this,
                            vn.quanlythuctap.client.ui.SwingErrorMessages.toFriendlyMessage(ex.getCause()),
                            "Không thể đặt lại mật khẩu", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void showTemporaryPasswordOnceDialog(String targetUsername, String tempPwd) {
        var panel = new JPanel(new BorderLayout(8, 8));
        var warn = new JLabel("<html><body style='width:380px'>"
                + "<b>Mật khẩu tạm cho tài khoản " + targetUsername + ":</b><br>"
                + "Mật khẩu này chỉ hiển thị <b>MỘT LẦN</b> duy nhất và không lưu vào nhật ký. "
                + "Hãy sao chép và gửi qua kênh an toàn cho người dùng (bắt buộc đổi ở lần đăng nhập kế tiếp)."
                + "</body></html>");
        var pwdField = new JTextField(tempPwd, 24);
        pwdField.setEditable(false);
        pwdField.setFont(new Font(Font.MONOSPACED, Font.BOLD, 14));
        var copyBtn = new JButton("Sao chép");
        copyBtn.addActionListener(e -> {
            var sel = new java.awt.datatransfer.StringSelection(pwdField.getText());
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
            copyBtn.setText("Đã sao chép");
        });
        var row = new JPanel(new BorderLayout(6, 0));
        row.add(pwdField, BorderLayout.CENTER);
        row.add(copyBtn, BorderLayout.EAST);
        panel.add(warn, BorderLayout.NORTH);
        panel.add(row, BorderLayout.CENTER);
        JOptionPane.showMessageDialog(this, panel, "Mật khẩu tạm (hiển thị một lần)", JOptionPane.INFORMATION_MESSAGE);
        pwdField.setText("");
    }

    private void reloadAccounts() {
        accountStatus.setText("Đang tải tài khoản...");
        setAccountButtonsEnabled(false);
        new SwingWorker<AccountSnapshot, Void>() {
            @Override
            protected AccountSnapshot doInBackground() throws Exception {
                var refs = loadRefs();
                var list = api.listAccounts(token);
                return new AccountSnapshot(refs.faculties, refs.units, list);
            }

            @Override
            protected void done() {
                setAccountButtonsEnabled(true);
                try {
                    var data = get();
                    activeFaculties = data.faculties;
                    activeUnits = data.units;
                    accounts = data.accounts;
                    renderAccounts();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    accountStatus.setText("Lỗi tải tài khoản: " + rootMessage(ex));
                }
            }
        }.execute();
    }

    private void renderAccounts() {
        String q = accountSearch.getText().trim().toLowerCase(Locale.ROOT);
        Map<Long, String> facMap = new HashMap<>();
        for (RefItem f : activeFaculties) facMap.put(f.id(), f.label());
        Map<Long, String> unitMap = new HashMap<>();
        for (RefItem u : activeUnits) unitMap.put(u.id(), u.label());

        List<JsonNode> filtered = accounts.stream().filter(row -> {
            String blob = text(row, "username") + " " + text(row, "fullName") + " "
                    + text(row, "email") + " " + text(row, "role");
            return q.isBlank() || blob.toLowerCase(Locale.ROOT).contains(q);
        }).toList();
        int pageCount = Math.max(1, (filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        accountPage = Math.max(0, Math.min(accountPage, pageCount - 1));
        int from = accountPage * PAGE_SIZE;
        int to = Math.min(from + PAGE_SIZE, filtered.size());
        accountModel.setRowCount(0);
        for (JsonNode row : filtered.subList(from, to)) {
            String username = text(row, "username");
            String fullName = text(row, "fullName");
            String email = text(row, "email");
            String role = text(row, "role");
            String scope = "-";
            if (row.has("facultyId") && !row.get("facultyId").isNull()) {
                long fid = row.get("facultyId").asLong(0);
                scope = facMap.getOrDefault(fid, "Khoa #" + fid);
            } else if (row.has("internshipUnitId") && !row.get("internshipUnitId").isNull()) {
                long uid = row.get("internshipUnitId").asLong(0);
                scope = unitMap.getOrDefault(uid, "Đơn vị #" + uid);
            }
            accountModel.addRow(new Object[]{
                    row.path("id").asLong(),
                    username,
                    fullName,
                    email,
                    role,
                    scope,
                    text(row, "status")
            });
        }
        boolean hasSel = accountTable.getSelectedRow() >= 0;
        accountEdit.setEnabled(hasSel);
        accountResetPassword.setEnabled(hasSel);
        accountPreviousPage.setEnabled(accountPage > 0);
        accountNextPage.setEnabled(accountPage + 1 < pageCount);
        accountPageInfo.setText("Trang " + (accountPage + 1) + "/" + pageCount);
        accountStatus.setText(filtered.isEmpty() ? "Không có tài khoản phù hợp."
                : "Hiển thị " + (from + 1) + "–" + to + " / " + filtered.size() + " tài khoản.");
    }

    private void reloadStudents() {
        studentStatus.setText("Đang tải sinh viên...");
        setStudentButtonsEnabled(false);
        RefItem selectedFac = (RefItem) studentFacultyFilter.getSelectedItem();
        Long filterFacultyId = selectedFac != null && selectedFac.id() > 0 ? selectedFac.id() : null;
        String query = studentSearch.getText().trim();
        new SwingWorker<StudentSnapshot, Void>() {
            @Override
            protected StudentSnapshot doInBackground() throws Exception {
                var refs = loadRefs();
                var list = api.listStudents(token, query, filterFacultyId);
                return new StudentSnapshot(refs.faculties, refs.units, list);
            }

            @Override
            protected void done() {
                setStudentButtonsEnabled(true);
                try {
                    var data = get();
                    activeFaculties = data.faculties;
                    activeUnits = data.units;
                    refreshStudentFacultyFilter(filterFacultyId);
                    students = data.students;
                    renderStudents();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    studentStatus.setText("Lỗi tải sinh viên: " + rootMessage(ex));
                }
            }
        }.execute();
    }

    private void refreshStudentFacultyFilter(Long keepId) {
        studentFacultyFilter.removeAllItems();
        studentFacultyFilter.addItem(new RefItem(0, "Tất cả các khoa"));
        int selectedIndex = 0;
        for (int i = 0; i < activeFaculties.size(); i++) {
            RefItem item = activeFaculties.get(i);
            studentFacultyFilter.addItem(item);
            if (keepId != null && item.id() == keepId) {
                selectedIndex = i + 1;
            }
        }
        studentFacultyFilter.setSelectedIndex(selectedIndex);
    }

    private void renderStudents() {
        int pageCount = Math.max(1, (students.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        studentPage = Math.max(0, Math.min(studentPage, pageCount - 1));
        int from = studentPage * PAGE_SIZE;
        int to = Math.min(from + PAGE_SIZE, students.size());
        studentModel.setRowCount(0);
        for (JsonNode row : students.subList(from, to)) {
            studentModel.addRow(new Object[]{
                    row.path("id").asLong(),
                    text(row, "studentCode"),
                    text(row, "fullName"),
                    text(row, "facultyName"),
                    text(row, "className"),
                    text(row, "major"),
                    displayDate(text(row, "birthDate")),
                    text(row, "email"),
                    text(row, "username"),
                    text(row, "studyStatus"),
                    text(row, "accountStatus")
            });
        }
        studentEdit.setEnabled(studentTable.getSelectedRow() >= 0);
        studentPreviousPage.setEnabled(studentPage > 0);
        studentNextPage.setEnabled(studentPage + 1 < pageCount);
        studentPageInfo.setText("Trang " + (studentPage + 1) + "/" + pageCount);
        studentStatus.setText(students.isEmpty() ? "Không có sinh viên phù hợp."
                : "Hiển thị " + (from + 1) + "–" + to + " / " + students.size() + " sinh viên.");
    }

    private void showAccountDetails(JsonNode row) {
        String roleCode = text(row, "role");
        String role = ROLE_CHOICES.stream().filter(choice -> choice.code().equals(roleCode))
                .map(RoleChoice::label).findFirst().orElse(roleCode.replace('_', ' '));
        showDetailsDialog("Chi tiết tài khoản", new String[][]{
                {"Mã tài khoản", text(row, "id")},
                {"Tên đăng nhập", text(row, "username")},
                {"Họ và tên", text(row, "fullName")},
                {"Email", text(row, "email")},
                {"Vai trò", role},
                {"Phạm vi", accountScope(row)},
                {"Trạng thái", readableAccountStatus(text(row, "status"))}
        });
    }

    private void showStudentDetails(JsonNode row) {
        showDetailsDialog("Chi tiết sinh viên", new String[][]{
                {"Mã hồ sơ", text(row, "id")},
                {"Mã sinh viên", text(row, "studentCode")},
                {"Họ và tên", text(row, "fullName")},
                {"Khoa", text(row, "facultyName")},
                {"Lớp", text(row, "className")},
                {"Ngành", text(row, "major")},
                {"Ngày sinh", displayDate(text(row, "birthDate"))},
                {"Email", text(row, "email")},
                {"Tên tài khoản", text(row, "username")},
                {"Trạng thái học tập", readableStudyStatus(text(row, "studyStatus"))},
                {"Trạng thái tài khoản", readableAccountStatus(text(row, "accountStatus"))}
        });
    }

    private void showDetailsDialog(String title, String[][] rows) {
        var detailModel = new DefaultTableModel(new String[]{"Thông tin", "Chi tiết"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        for (String[] row : rows) detailModel.addRow(row);
        var detailTable = new JTable(detailModel);
        UiTheme.styleTable(detailTable);
        detailTable.setRowHeight(34);
        detailTable.getColumnModel().getColumn(0).setPreferredWidth(165);
        detailTable.getColumnModel().getColumn(1).setPreferredWidth(360);
        var scroll = new JScrollPane(detailTable);
        UiTheme.styleScroll(scroll);
        scroll.setPreferredSize(new Dimension(560, Math.min(390, 64 + rows.length * 35)));
        JOptionPane.showMessageDialog(this, scroll, title, JOptionPane.INFORMATION_MESSAGE);
    }

    private String accountScope(JsonNode row) {
        if (row.has("facultyId") && !row.get("facultyId").isNull()) {
            long id = row.get("facultyId").asLong();
            return activeFaculties.stream().filter(item -> item.id() == id).map(RefItem::label)
                    .findFirst().orElse("Khoa #" + id);
        }
        if (row.has("internshipUnitId") && !row.get("internshipUnitId").isNull()) {
            long id = row.get("internshipUnitId").asLong();
            return activeUnits.stream().filter(item -> item.id() == id).map(RefItem::label)
                    .findFirst().orElse("Đơn vị #" + id);
        }
        return "Toàn hệ thống";
    }

    private static String displayDate(String value) {
        if (value == null || value.isBlank()) return "-";
        try {
            return LocalDate.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy"));
        } catch (RuntimeException ignored) {
            return value;
        }
    }

    private static String readableStudyStatus(String value) {
        return switch (value) {
            case "DANG_HOC" -> "Đang học";
            case "BAO_LUU" -> "Bảo lưu";
            case "THOI_HOC" -> "Thôi học";
            case "DA_TOT_NGHIEP" -> "Đã tốt nghiệp";
            default -> value.isBlank() ? "-" : value.replace('_', ' ');
        };
    }

    private static String readableAccountStatus(String value) {
        return switch (value) {
            case "HOAT_DONG" -> "Hoạt động";
            case "BI_KHOA" -> "Bị khóa";
            default -> value.isBlank() ? "-" : value.replace('_', ' ');
        };
    }

    private void openAccountDialog(JsonNode existing) {
        boolean creating = existing == null;
        var usernameField = new JTextField(creating ? "" : text(existing, "username"), 22);
        var passwordField = new JPasswordField(22);
        var fullNameField = new JTextField(creating ? "" : text(existing, "fullName"), 22);
        var emailField = new JTextField(creating ? "" : text(existing, "email"), 22);

        var roleCombo = new JComboBox<>(ROLE_CHOICES.toArray(RoleChoice[]::new));
        if (!creating) {
            String currentRole = text(existing, "role");
            for (int i = 0; i < ROLE_CHOICES.size(); i++) {
                if (ROLE_CHOICES.get(i).code().equals(currentRole)) {
                    roleCombo.setSelectedIndex(i);
                    break;
                }
            }
        }

        var facultyCombo = new JComboBox<RefItem>();
        for (RefItem f : activeFaculties) facultyCombo.addItem(f);
        if (!creating && existing.has("facultyId") && !existing.get("facultyId").isNull()) {
            selectRefItem(facultyCombo, existing.get("facultyId").asLong());
        }

        var unitCombo = new JComboBox<RefItem>();
        for (RefItem u : activeUnits) unitCombo.addItem(u);
        if (!creating && existing.has("internshipUnitId") && !existing.get("internshipUnitId").isNull()) {
            selectRefItem(unitCombo, existing.get("internshipUnitId").asLong());
        }

        var statusCombo = new JComboBox<>(new String[]{"HOAT_DONG", "BI_KHOA"});
        if (!creating) statusCombo.setSelectedItem(text(existing, "status"));

        Runnable syncScope = () -> {
            RoleChoice selected = (RoleChoice) roleCombo.getSelectedItem();
            String code = selected == null ? "" : selected.code();
            facultyCombo.setEnabled(FACULTY_ROLES.contains(code));
            unitCombo.setEnabled(UNIT_ROLES.contains(code));
        };
        roleCombo.addActionListener(e -> syncScope.run());
        syncScope.run();

        var form = new JPanel(new GridLayout(0, 2, 8, 8));
        form.add(new JLabel("Tên đăng nhập:"));
        form.add(usernameField);
        form.add(new JLabel(creating ? "Mật khẩu (tối thiểu 8 ký tự, Hoa/thường/số):" : "Mật khẩu mới (để trống nếu giữ nguyên):"));
        form.add(passwordField);
        form.add(new JLabel("Họ và tên:"));
        form.add(fullNameField);
        form.add(new JLabel("Email:"));
        form.add(emailField);
        form.add(new JLabel("Vai trò:"));
        form.add(roleCombo);
        form.add(new JLabel("Phạm vi Khoa (nếu vai trò thuộc Khoa/SV):"));
        form.add(facultyCombo);
        form.add(new JLabel("Phạm vi Đơn vị thực tập (nếu thuộc Đơn vị):"));
        form.add(unitCombo);
        if (!creating) {
            form.add(new JLabel("Trạng thái:"));
            form.add(statusCombo);
        }

        int choice = JOptionPane.showConfirmDialog(
                this, form, creating ? "Thêm tài khoản mới" : "Cập nhật tài khoản",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) return;

        RoleChoice selectedRole = (RoleChoice) roleCombo.getSelectedItem();
        String roleCode = selectedRole == null ? "" : selectedRole.code();
        Long facultyId = FACULTY_ROLES.contains(roleCode) && facultyCombo.getSelectedItem() != null
                ? ((RefItem) facultyCombo.getSelectedItem()).id() : null;
        Long unitId = UNIT_ROLES.contains(roleCode) && unitCombo.getSelectedItem() != null
                ? ((RefItem) unitCombo.getSelectedItem()).id() : null;

        Map<String, Object> values = new LinkedHashMap<>();
        values.put("username", usernameField.getText().trim());
        values.put("password", new String(passwordField.getPassword()));
        values.put("fullName", fullNameField.getText().trim());
        values.put("email", emailField.getText().trim());
        values.put("role", roleCode);
        values.put("facultyId", facultyId);
        values.put("internshipUnitId", unitId);
        if (!creating) {
            values.put("status", statusCombo.getSelectedItem());
        }

        Long id = creating ? null : existing.path("id").asLong();
        saveAsync(() -> api.saveAccount(id, token, values), this::reloadAccounts, accountStatus);
    }

    private void openStudentDialog(JsonNode existing) {
        boolean creating = existing == null;
        var usernameField = new JTextField(creating ? "" : text(existing, "username"), 22);
        usernameField.setEnabled(creating);
        var passwordField = new JPasswordField(22);
        var fullNameField = new JTextField(creating ? "" : text(existing, "fullName"), 22);
        var emailField = new JTextField(creating ? "" : text(existing, "email"), 22);
        var codeField = new JTextField(creating ? "" : text(existing, "studentCode"), 22);
        var facultyCombo = new JComboBox<RefItem>();
        for (RefItem f : activeFaculties) facultyCombo.addItem(f);
        if (!creating) selectRefItem(facultyCombo, existing.path("facultyId").asLong());
        var classField = new JTextField(creating ? "" : text(existing, "className"), 22);
        var majorField = new JTextField(creating ? "" : text(existing, "major"), 22);
        var birthField = new vn.quanlythuctap.client.ui.DatePickerField();
        birthField.setIsoDate(creating ? "2004-01-01" : text(existing, "birthDate"));
        var studyCombo = new JComboBox<>(new String[]{"DANG_HOC", "BAO_LUU", "THOI_HOC", "DA_TOT_NGHIEP"});
        if (!creating) studyCombo.setSelectedItem(text(existing, "studyStatus"));

        var form = new JPanel(new GridLayout(0, 2, 8, 8));
        form.add(new JLabel("Tên đăng nhập:"));
        form.add(usernameField);
        form.add(new JLabel(creating ? "Mật khẩu (tối thiểu 8 ký tự, Hoa/thường/số):" : "Mật khẩu mới (để trống nếu giữ nguyên):"));
        form.add(passwordField);
        form.add(new JLabel("Mã sinh viên (MSSV):"));
        form.add(codeField);
        form.add(new JLabel("Họ và tên:"));
        form.add(fullNameField);
        form.add(new JLabel("Email:"));
        form.add(emailField);
        form.add(new JLabel("Khoa:"));
        form.add(facultyCombo);
        form.add(new JLabel("Lớp hành chính (VD: CTK04):"));
        form.add(classField);
        form.add(new JLabel("Ngành học:"));
        form.add(majorField);
        form.add(new JLabel("Ngày sinh:"));
        form.add(birthField);
        form.add(new JLabel("Trạng thái học tập:"));
        form.add(studyCombo);

        int choice = JOptionPane.showConfirmDialog(
                this, form, creating ? "Thêm sinh viên mới" : "Cập nhật thông tin sinh viên",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) return;

        LocalDate birthDate = birthField.getDate();
        if (birthDate == null) {
            JOptionPane.showMessageDialog(this, "Hãy chọn ngày sinh từ lịch.",
                    "Dữ liệu không hợp lệ", JOptionPane.ERROR_MESSAGE);
            return;
        }
        RefItem selectedFaculty = (RefItem) facultyCombo.getSelectedItem();
        if (selectedFaculty == null) {
            JOptionPane.showMessageDialog(this, "Chưa có Khoa hoạt động để gán cho sinh viên.",
                    "Thiếu Khoa", JOptionPane.ERROR_MESSAGE);
            return;
        }

        Map<String, Object> values = new LinkedHashMap<>();
        values.put("username", usernameField.getText().trim());
        values.put("password", new String(passwordField.getPassword()));
        values.put("fullName", fullNameField.getText().trim());
        values.put("email", emailField.getText().trim());
        values.put("studentCode", codeField.getText().trim());
        values.put("facultyId", selectedFaculty.id());
        values.put("className", classField.getText().trim());
        values.put("major", majorField.getText().trim());
        values.put("birthDate", birthDate.toString());
        values.put("studyStatus", studyCombo.getSelectedItem());

        Long id = creating ? null : existing.path("id").asLong();
        saveAsync(() -> api.saveStudent(id, token, values), this::reloadStudents, studentStatus);
    }

    private void saveAsync(ThrowingTask action, Runnable onSuccess, JLabel statusLabel) {
        statusLabel.setText("Đang lưu...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                action.run();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    onSuccess.run();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    String msg = rootMessage(ex);
                    statusLabel.setText("Lỗi: " + msg);
                    JOptionPane.showMessageDialog(AccountManagementWindow.this, msg,
                            "Không thể lưu", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private Refs loadRefs() throws Exception {
        var faculties = new ArrayList<RefItem>();
        for (JsonNode f : api.list("khoa", token)) {
            if ("HOAT_DONG".equals(text(f, "status"))) {
                faculties.add(new RefItem(f.path("id").asLong(), text(f, "code") + " - " + text(f, "name")));
            }
        }
        var units = new ArrayList<RefItem>();
        for (JsonNode u : api.listManagedOrganisations(token)) {
            if ("HOAT_DONG".equals(text(u, "status"))) {
                units.add(new RefItem(u.path("id").asLong(), text(u, "name")));
            }
        }
        return new Refs(faculties, units);
    }

    private static void selectRefItem(JComboBox<RefItem> combo, long id) {
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (combo.getItemAt(i).id() == id) {
                combo.setSelectedIndex(i);
                return;
            }
        }
    }

    private JsonNode selectedItem(JTable table, List<JsonNode> items) {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = table.convertRowIndexToModel(viewRow);
        long id = ((Number) table.getModel().getValueAt(modelRow, 0)).longValue();
        for (JsonNode item : items) {
            if (item.path("id").asLong() == id) return item;
        }
        return null;
    }

    private static void styleIdColumn(JTable table) {
        var col = table.getColumnModel().getColumn(0);
        col.setMinWidth(45);
        col.setPreferredWidth(55);
        col.setMaxWidth(80);
    }

    private void setAccountButtonsEnabled(boolean enabled) {
        accountRefresh.setEnabled(enabled);
        accountCreate.setEnabled(enabled);
        boolean hasSel = enabled && accountTable.getSelectedRow() >= 0;
        accountEdit.setEnabled(hasSel);
        accountResetPassword.setEnabled(hasSel);
    }

    private void setStudentButtonsEnabled(boolean enabled) {
        studentRefresh.setEnabled(enabled);
        studentCreate.setEnabled(enabled);
        studentEdit.setEnabled(enabled && studentTable.getSelectedRow() >= 0);
    }

    private static String text(JsonNode node, String field) {
        return node == null || node.path(field).isMissingNode() || node.path(field).isNull()
                ? "" : node.path(field).asText("");
    }

    private static String rootMessage(Throwable ex) {
        Throwable cur = ex;
        while (cur.getCause() != null) cur = cur.getCause();
        return cur.getMessage() == null ? cur.toString() : cur.getMessage();
    }

    private record Refs(List<RefItem> faculties, List<RefItem> units) {}
    private record AccountSnapshot(List<RefItem> faculties, List<RefItem> units, List<JsonNode> accounts) {}
    private record StudentSnapshot(List<RefItem> faculties, List<RefItem> units, List<JsonNode> students) {}

    @FunctionalInterface
    private interface ThrowingTask {
        void run() throws Exception;
    }
}
