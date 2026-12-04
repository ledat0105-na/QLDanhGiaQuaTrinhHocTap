package vn.quanlythuctap.client;

import vn.quanlythuctap.api.InternshipTypes.*;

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
    final JButton workflow = new JButton("Quy trình & bàn giao");
    final JButton dossierOps = new JButton("Xử lý hồ sơ & Tiếp nhận");
    final JButton documents = new JButton("Văn bản & Ký duyệt");
    final JButton tracking = new JButton("Theo dõi & Đánh giá");
    final JButton resultsDashboard = new JButton("Kết quả & Điều hành");
    final JButton gradeEntry = new JButton("Nhập điểm thực tập");
    final JButton courseGrades = new JButton("Bảng điểm lớp HP");
    final JButton gradeApproval = new JButton("Duyệt & Công bố điểm");
    final JButton academicMgmt = new JButton("Quản lý học vụ (HV)");
    final JButton submit = new JButton("Nộp hồ sơ");
    final JButton approve = new JButton("Duyệt");
    final JButton reject = new JButton("Từ chối");
    final JButton createRound = new JButton("Tạo đợt");
    final JButton refreshRounds = new JButton("Làm mới danh sách đợt");
    final JButton previousRoundPage = new JButton("‹ Trước");
    final JButton nextRoundPage = new JButton("Sau ›");
    final JLabel roundPageInfo = new JLabel("Trang 1/1 · 0 đợt");
    final JButton addCriterion = new JButton("Thêm tiêu chí");
    final JButton removeCriterion = new JButton("Xóa tiêu chí");
    final JButton refreshEligibility = new JButton("Tải kết quả");
    final JButton saveEligibility = new JButton("Lưu kết quả xét");
    final CardLayout layout = new CardLayout();
    final JPanel cards = new JPanel(layout);
    final JLabel account = new JLabel();
    final JLabel status = new JLabel(" ");
    final JTabbedPane sessionTabs = new JTabbedPane();
    final JComboBox<DepartmentSummary> roundDepartment = new JComboBox<>();
    final JComboBox<PlanRound> eligibilityRound = new JComboBox<>();
    final JComboBox<StudentSummary> eligibilityStudent = new JComboBox<>();
    final JTextArea eligibilityReason = new JTextArea(3, 45);
    final DefaultTableModel roundModel = new DefaultTableModel(
            new String[]{"Mã", "Khoa", "Tên đợt", "Học kỳ", "Năm học", "Trạng thái"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    final JTable roundTable = new JTable(roundModel);
    final DefaultTableModel criteriaModel = new DefaultTableModel(
            new String[]{"Tiêu chí", "Ngưỡng", "Kết quả đối chiếu", "Minh chứng", "Đạt"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return true; }
        @Override public Class<?> getColumnClass(int column) { return column == 4 ? Boolean.class : String.class; }
    };
    final JTable criteriaTable = new JTable(criteriaModel);
    final DefaultTableModel eligibilityModel = new DefaultTableModel(
            new String[]{"Mã SV", "Sinh viên", "Kết luận", "Lý do", "Thời gian xét"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    final JTable eligibilityTable = new JTable(eligibilityModel);
    final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Mã", "Sinh viên", "Đợt", "Đơn vị", "Vị trí", "Trạng thái"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    final JTable table = new JTable(model);
    private Dossier[] dossiers = new Dossier[0];
    private static final int ROUND_PAGE_SIZE = 10;
    private int roundPageIndex;
    private PlanRound[] planRoundCache = new PlanRound[0];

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
        var dossierPage = new JPanel(new BorderLayout(6, 6));
        var topBar = new JPanel(new GridLayout(2, 1, 2, 2));
        var primaryActions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        for (var item : new JComponent[]{account, refresh, submit, approve, reject, logout})
            primaryActions.add(item);
        var moduleActions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        for (var item : new JComponent[]{workflow, dossierOps, documents, tracking, resultsDashboard,
                gradeEntry, courseGrades, gradeApproval, academicMgmt, catalog, courseClasses})
            moduleActions.add(item);
        topBar.add(primaryActions);
        topBar.add(moduleActions);
        screen.add(topBar, BorderLayout.NORTH);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        dossierPage.add(new JScrollPane(table));

        var roundPage = new JPanel(new BorderLayout(6, 6));
        var roundActions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        for (var item : new JButton[]{refreshRounds, createRound})
            roundActions.add(item);
        roundPage.add(roundActions, BorderLayout.NORTH);
        roundTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        roundTable.setAutoCreateRowSorter(true);
        roundPage.add(new JScrollPane(roundTable), BorderLayout.CENTER);
        var roundPaging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        roundPaging.add(previousRoundPage);
        roundPaging.add(roundPageInfo);
        roundPaging.add(nextRoundPage);
        roundPage.add(roundPaging, BorderLayout.SOUTH);
        previousRoundPage.addActionListener(event -> setRoundPage(roundPageIndex - 1));
        nextRoundPage.addActionListener(event -> setRoundPage(roundPageIndex + 1));

        var eligibilityPage = new JPanel(new BorderLayout(6, 6));
        var eligibilitySelection = new JPanel(new GridLayout(2, 2, 8, 6));
        eligibilitySelection.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));
        eligibilitySelection.add(new JLabel("Đợt thực tập"));
        eligibilitySelection.add(eligibilityRound);
        eligibilitySelection.add(new JLabel("Sinh viên"));
        eligibilitySelection.add(eligibilityStudent);
        eligibilityPage.add(eligibilitySelection, BorderLayout.NORTH);

        criteriaTable.setFillsViewportHeight(true);
        criteriaTable.getColumnModel().getColumn(4).setPreferredWidth(55);
        var criteriaActions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        criteriaActions.add(addCriterion);
        criteriaActions.add(removeCriterion);
        criteriaActions.add(saveEligibility);
        criteriaActions.add(refreshEligibility);
        var reasonPanel = new JPanel(new BorderLayout(4, 4));
        reasonPanel.setBorder(BorderFactory.createTitledBorder("Lý do kết luận"));
        eligibilityReason.setLineWrap(true);
        eligibilityReason.setWrapStyleWord(true);
        reasonPanel.add(new JScrollPane(eligibilityReason), BorderLayout.CENTER);
        var criteriaPage = new JPanel(new BorderLayout(4, 4));
        criteriaPage.add(criteriaActions, BorderLayout.NORTH);
        criteriaPage.add(new JScrollPane(criteriaTable), BorderLayout.CENTER);
        criteriaPage.add(reasonPanel, BorderLayout.SOUTH);
        var resultsPage = new JPanel(new BorderLayout());
        resultsPage.setBorder(BorderFactory.createTitledBorder("Kết quả đã lưu cho đợt"));
        eligibilityTable.setAutoCreateRowSorter(true);
        resultsPage.add(new JScrollPane(eligibilityTable));
        var eligibilitySplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, criteriaPage, resultsPage);
        eligibilitySplit.setResizeWeight(0.68);
        eligibilityPage.add(eligibilitySplit, BorderLayout.CENTER);

        sessionTabs.addTab("Hồ sơ", dossierPage);
        sessionTabs.addTab("Đợt thực tập", roundPage);
        sessionTabs.addTab("Xét điều kiện", eligibilityPage);
        screen.add(sessionTabs, BorderLayout.CENTER);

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
        String role = session.role();
        account.setText(session.name() + " — " + roleName(role));
        submit.setVisible(session.student());
        approve.setVisible(session.facultyHead());
        reject.setVisible(session.facultyHead());
        workflow.setVisible(!"HANH_CHINH".equals(role));
        dossierOps.setVisible(List.of("SINH_VIEN", "GIAO_VU", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO",
                "TRUONG_KHOA", "QUAN_TRI", "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP").contains(role));
        documents.setVisible(List.of("SINH_VIEN", "GIAO_VU", "TRUONG_KHOA", "HANH_CHINH",
                "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "GIANG_VIEN_HUONG_DAN", "NGUOI_HUONG_DAN", "QUAN_TRI").contains(role));
        tracking.setVisible(List.of("SINH_VIEN", "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA", "NHAN_VIEN_DAO_TAO",
                "PHO_PHONG_DAO_TAO", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "GIANG_VIEN_HUONG_DAN",
                "DON_VI_THUC_TAP", "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "QUAN_TRI").contains(role));
        resultsDashboard.setVisible(true);
        gradeEntry.setVisible("GIANG_VIEN_HUONG_DAN".equals(role));
        courseGrades.setVisible(List.of("GIANG_VIEN_HUONG_DAN", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO").contains(role));
        gradeApproval.setVisible(List.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI").contains(role));
        academicMgmt.setVisible(List.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI").contains(role));
        catalog.setVisible(true);
        courseClasses.setVisible(List.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI",
                "GIANG_VIEN_HUONG_DAN").contains(role));
        boolean canCreate = canCreateRound(role);
        boolean canManageRounds = canManageRoundsAndEligibility(role);
        boolean canEditElig = canEditEligibility(role);
        createRound.setVisible(canCreate);
        createRound.setEnabled(canCreate);
        saveEligibility.setVisible(canEditElig);
        saveEligibility.setEnabled(canEditElig);
        sessionTabs.setEnabledAt(1, canManageRounds || session.facultyHead());
        sessionTabs.setEnabledAt(2, canEditElig);
        sessionTabs.setSelectedIndex(0);
        status.setText("Tác vụ theo vai trò nằm trong thanh công cụ và các tab bên dưới.");
        layout.show(cards, "dossiers");
        getRootPane().setDefaultButton(null);
    }

    void showLogin() {
        showRows(new Dossier[0]);
        clearWorkflowData();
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

    void showPlanRounds(PlanRound[] rounds) {
        planRoundCache = rounds.clone();
        roundPageIndex = 0;
        renderRoundPage();
        long selectedId = selectedEligibilityRound() == null ? -1 : selectedEligibilityRound().id();
        eligibilityRound.removeAllItems();
        for (PlanRound round : rounds) eligibilityRound.addItem(round);
        if (selectedId > 0) {
            for (int i = 0; i < eligibilityRound.getItemCount(); i++)
                if (eligibilityRound.getItemAt(i).id() == selectedId) eligibilityRound.setSelectedIndex(i);
        }
    }

    private void setRoundPage(int page) {
        int pageCount = Math.max(1, (planRoundCache.length + ROUND_PAGE_SIZE - 1) / ROUND_PAGE_SIZE);
        if (page < 0 || page >= pageCount || page == roundPageIndex) return;
        roundPageIndex = page;
        renderRoundPage();
    }

    private void renderRoundPage() {
        roundModel.setRowCount(0);
        int start = roundPageIndex * ROUND_PAGE_SIZE;
        int end = Math.min(start + ROUND_PAGE_SIZE, planRoundCache.length);
        for (int i = start; i < end; i++) {
            PlanRound round = planRoundCache[i];
            roundModel.addRow(new Object[]{round.id(), departmentName(round.departmentId()), round.name(),
                    round.semester(), round.schoolYear(), roundStatusName(round.status())});
        }
        roundTable.clearSelection();
        int pageCount = Math.max(1, (planRoundCache.length + ROUND_PAGE_SIZE - 1) / ROUND_PAGE_SIZE);
        roundPageInfo.setText("Trang " + (roundPageIndex + 1) + "/" + pageCount
                + " · " + planRoundCache.length + " đợt");
        previousRoundPage.setEnabled(roundPageIndex > 0);
        nextRoundPage.setEnabled(roundPageIndex + 1 < pageCount);
    }

    void showDepartments(DepartmentSummary[] departments) {
        roundDepartment.removeAllItems();
        for (DepartmentSummary department : departments) roundDepartment.addItem(department);
    }

    void showStudents(StudentSummary[] students) {
        long selectedId = selectedEligibilityStudent() == null ? -1 : selectedEligibilityStudent().studentId();
        eligibilityStudent.removeAllItems();
        int selectedIndex = -1;
        for (int i = 0; i < students.length; i++) {
            eligibilityStudent.addItem(students[i]);
            if (students[i].studentId() == selectedId) selectedIndex = i;
        }
        if (selectedIndex >= 0) eligibilityStudent.setSelectedIndex(selectedIndex);
    }

    void showEligibility(EligibilityResult[] results) {
        eligibilityModel.setRowCount(0);
        for (EligibilityResult result : results)
            eligibilityModel.addRow(new Object[]{result.studentCode(), result.fullName(), result.conclusion(),
                    result.reason(), result.checkedAt()});
    }

    PlanRound selectedPlanRound() {
        int row = roundTable.getSelectedRow();
        if (row < 0) return null;
        long id = ((Number) roundModel.getValueAt(roundTable.convertRowIndexToModel(row), 0)).longValue();
        for (PlanRound round : planRoundCache) if (round.id() == id) return round;
        return null;
    }

    PlanRound selectedEligibilityRound() { return (PlanRound) eligibilityRound.getSelectedItem(); }
    StudentSummary selectedEligibilityStudent() { return (StudentSummary) eligibilityStudent.getSelectedItem(); }

    DepartmentSummary selectedRoundDepartment() { return (DepartmentSummary) roundDepartment.getSelectedItem(); }

    String departmentName(long departmentId) {
        for (int i = 0; i < roundDepartment.getItemCount(); i++) {
            DepartmentSummary department = roundDepartment.getItemAt(i);
            if (department.id() == departmentId) return department.name();
        }
        return "Khoa " + departmentId;
    }

    static String roundStatusName(String status) {
        return switch (status == null ? "" : status) {
            case "NHAP" -> "Bản nháp";
            case "CHO_PHE_DUYET" -> "Chờ Trưởng khoa duyệt";
            case "DA_PHE_DUYET" -> "Đã được duyệt";
            case "TU_CHOI" -> "Bị từ chối";
            case "MO_DANG_KY" -> "Đang mở đăng ký";
            case "DONG_DANG_KY" -> "Đã đóng đăng ký";
            case "KET_THUC" -> "Đã kết thúc";
            case "HUY" -> "Đã hủy";
            default -> status == null || status.isBlank() ? "Chưa xác định" : status.replace('_', ' ');
        };
    }

    void addCriterionRow() {
        criteriaModel.addRow(new Object[]{"", "", "", "", Boolean.FALSE});
    }

    void clearEligibilityDraft() {
        criteriaModel.setRowCount(0);
        eligibilityReason.setText("");
    }

    void clearWorkflowData() {
        roundModel.setRowCount(0);
        planRoundCache = new PlanRound[0];
        roundPageIndex = 0;
        renderRoundPage();
        roundDepartment.removeAllItems();
        eligibilityRound.removeAllItems();
        eligibilityStudent.removeAllItems();
        clearEligibilityDraft();
        eligibilityModel.setRowCount(0);
    }

    Dossier selection() {
        int row = table.getSelectedRow();
        return row < 0 ? null : dossiers[table.convertRowIndexToModel(row)];
    }

    void busy(boolean busy) {
        for (var button : new JButton[]{login, logout, refresh, catalog, courseClasses, workflow, dossierOps,
                documents, tracking, resultsDashboard, gradeEntry, courseGrades, gradeApproval, academicMgmt, submit, approve, reject})
            button.setEnabled(!busy);
    }

    static boolean isGiaoVu(String role) {
        return "GIAO_VU".equals(role);
    }

    static boolean isPdt(String role) {
        return "NHAN_VIEN_DAO_TAO".equals(role) || "PHO_PHONG_DAO_TAO".equals(role);
    }

    static boolean canCreateRound(String role) {
        return "GIAO_VU".equals(role) || "QUAN_TRI".equals(role);
    }

    static boolean canEditEligibility(String role) {
        return isPdt(role) || "QUAN_TRI".equals(role);
    }

    static boolean canManageRoundsAndEligibility(String role) {
        return isGiaoVu(role) || isPdt(role) || "QUAN_TRI".equals(role);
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

    static String roleName(String role) {
        return switch (role == null ? "" : role) {
            case "SINH_VIEN" -> "Sinh viên";
            case "GIANG_VIEN_HUONG_DAN" -> "Giảng viên hướng dẫn";
            case "GIAO_VU" -> "Giáo vụ Khoa";
            case "PHO_KHOA" -> "Phó trưởng khoa";
            case "TRUONG_KHOA" -> "Trưởng khoa";
            case "NHAN_VIEN_DAO_TAO" -> "Nhân viên Phòng Đào tạo";
            case "PHO_PHONG_DAO_TAO" -> "Phó phòng Đào tạo";
            case "NHAN_VIEN_CTSV" -> "Nhân viên Phòng CTSV";
            case "PHO_PHONG_CTSV" -> "Phó phòng CTSV";
            case "HANH_CHINH" -> "Phòng Hành chính";
            case "BAN_GIAM_HIEU" -> "Ban Giám hiệu";
            case "DON_VI_THUC_TAP" -> "Đơn vị thực tập";
            case "NGUOI_QUAN_LY_THUC_TAP" -> "Người quản lý thực tập";
            case "NGUOI_HUONG_DAN" -> "Người hướng dẫn tại đơn vị";
            case "QUAN_TRI" -> "Quản trị viên";
            default -> role == null || role.isBlank() ? "Chưa xác định" : role.replace('_', ' ');
        };
    }
}
