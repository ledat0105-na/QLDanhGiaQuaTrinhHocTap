package vn.quanlythuctap.client;

import vn.quanlythuctap.api.InternshipRemote.Dossier;
import vn.quanlythuctap.api.InternshipRemote.Session;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

final class InternshipView extends JFrame {
    final JTextField username = new JTextField(20);
    final JPasswordField password = new JPasswordField(20);
    final JButton login = new JButton("Đăng nhập");
    final JButton logout = new JButton("Đăng xuất");
    final JButton refresh = new JButton("Làm mới");
    final JButton catalog = new JButton("Danh mục học vụ");
    final JButton courseClasses = new JButton("Lớp học phần");
    final JButton submit = new JButton("Nộp hồ sơ");
    final JButton approve = new JButton("Duyệt");
    final JButton reject = new JButton("Từ chối");
    final CardLayout layout = new CardLayout();
    final JPanel cards = new JPanel(layout);
    final JLabel account = new JLabel();
    final JLabel status = new JLabel(" ");
    final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Mã", "Sinh viên", "Đợt", "Đơn vị", "Vị trí", "Trạng thái"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    final JTable table = new JTable(model);
    private Dossier[] dossiers = new Dossier[0];

    InternshipView() {
        super("Quản lý thực tập sinh viên");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(790, 430));
        setLayout(new BorderLayout());

        var loginPanel = new JPanel(new GridBagLayout());
        var loginCard = new JPanel(new BorderLayout(8, 18));
        loginCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new java.awt.Color(218, 226, 237)),
                BorderFactory.createEmptyBorder(24, 28, 24, 28)));
        loginCard.setPreferredSize(new Dimension(440, 220));

        var heading = new JLabel("Đăng nhập hệ thống");
        heading.setFont(heading.getFont().deriveFont(java.awt.Font.BOLD, 20f));
        loginCard.add(heading, BorderLayout.NORTH);

        var fields = new JPanel(new GridBagLayout());
        var fieldConstraints = new GridBagConstraints();
        fieldConstraints.insets = new Insets(7, 4, 7, 10);
        fieldConstraints.gridy = 0;
        fieldConstraints.anchor = GridBagConstraints.LINE_START;
        fieldConstraints.gridx = 0;
        fields.add(new JLabel("Tên đăng nhập"), fieldConstraints);
        fieldConstraints.gridx = 1;
        fieldConstraints.weightx = 1;
        fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
        fields.add(username, fieldConstraints);
        fieldConstraints.gridy = 1;
        fieldConstraints.gridx = 0;
        fieldConstraints.weightx = 0;
        fieldConstraints.fill = GridBagConstraints.NONE;
        fields.add(new JLabel("Mật khẩu"), fieldConstraints);
        fieldConstraints.gridx = 1;
        fieldConstraints.weightx = 1;
        fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
        fields.add(passwordInput(password), fieldConstraints);
        fieldConstraints.gridy = 2;
        fieldConstraints.gridx = 1;
        fieldConstraints.weightx = 0;
        fieldConstraints.fill = GridBagConstraints.NONE;
        fieldConstraints.insets = new Insets(10, 4, 0, 10);
        fields.add(login, fieldConstraints);
        loginCard.add(fields, BorderLayout.CENTER);

        var cardConstraints = new GridBagConstraints();
        cardConstraints.anchor = GridBagConstraints.CENTER;
        cardConstraints.fill = GridBagConstraints.NONE;
        loginPanel.add(loginCard, cardConstraints);

        var screen = new JPanel(new BorderLayout(6, 6));
        var actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        for (var item : new JComponent[]{account, refresh, catalog, courseClasses, submit, approve, reject, logout})
            actions.add(item);
        screen.add(actions, BorderLayout.NORTH);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        screen.add(new JScrollPane(table));

        cards.add(loginPanel, "login");
        cards.add(screen, "dossiers");
        add(cards);
        status.setBorder(BorderFactory.createEmptyBorder(6, 12, 7, 12));
        add(status, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(login);
        pack();
        setLocationRelativeTo(null);
    }

    void showSession(Session session) {
        account.setText(session.name() + " — " + roleName(session.role()));
        submit.setVisible(session.student());
        approve.setVisible(session.facultyHead());
        reject.setVisible(session.facultyHead());
        catalog.setVisible(true);
        courseClasses.setVisible(List.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI",
                "GIANG_VIEN_HUONG_DAN").contains(session.role()));
        status.setText(session.student() || session.facultyHead() ? " "
                : "Chế độ xem hồ sơ. Tác vụ riêng cho vai trò này chưa được triển khai.");
        layout.show(cards, "dossiers");
        getRootPane().setDefaultButton(null);
    }

    void showLogin() {
        showRows(new Dossier[0]);
        layout.show(cards, "login");
        getRootPane().setDefaultButton(login);
        username.requestFocusInWindow();
    }

    void showRows(Dossier[] rows) {
        dossiers = rows;
        model.setRowCount(0);
        for (Dossier d : rows)
            model.addRow(new Object[]{d.id(), d.student(), d.round(), d.organisation(), d.position(), d.status()});
    }

    Dossier selection() {
        int row = table.getSelectedRow();
        return row < 0 ? null : dossiers[table.convertRowIndexToModel(row)];
    }

    void busy(boolean busy) {
        for (var button : new JButton[]{login, logout, refresh, catalog, courseClasses, submit, approve, reject})
            button.setEnabled(!busy);
    }

    private static JPanel passwordInput(JPasswordField field) {
        char masked = field.getEchoChar();
        var eye = new JToggleButton("👁");
        eye.setToolTipText("Hiện hoặc ẩn mật khẩu");
        eye.setFocusable(false);
        eye.addActionListener(event -> field.setEchoChar(eye.isSelected() ? (char) 0 : masked));
        var input = new JPanel(new BorderLayout(4, 0));
        input.add(field, BorderLayout.CENTER);
        input.add(eye, BorderLayout.EAST);
        return input;
    }

    private static String roleName(String role) {
        return switch (role) {
            case "SINH_VIEN" -> "Sinh viên";
            case "GIANG_VIEN_HUONG_DAN" -> "Giảng viên hướng dẫn";
            case "NHAN_VIEN_DAO_TAO", "GIAO_VU" -> "Phòng đào tạo";
            case "NHAN_VIEN_CTSV" -> "Phòng công tác sinh viên";
            case "TRUONG_KHOA" -> "Trưởng khoa";
            case "QUAN_TRI" -> "Quản trị viên";
            default -> role.replace('_', ' ');
        };
    }
}
