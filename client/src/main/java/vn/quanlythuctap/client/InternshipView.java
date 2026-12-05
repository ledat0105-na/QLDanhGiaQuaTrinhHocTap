package vn.quanlythuctap.client;

import vn.quanlythuctap.api.InternshipTypes.*;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

final class InternshipView extends JFrame {
    final JTextField username = new JTextField(22);
    final JPasswordField password = new JPasswordField(22);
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
    final JButton consoleLog = new JButton("Terminal Server");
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
    final JButton uploadCriterionEvidence = new JButton("Tải file minh chứng");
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
        UiTheme.install();
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(920, 560));
        setPreferredSize(new Dimension(1140, 680));
        setLayout(new BorderLayout());
        getContentPane().setBackground(UiTheme.BG_APP);

        // ==================== MÀN HÌNH ĐĂNG NHẬP HIỆN ĐẠI ====================
        var loginPanel = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setPaint(new GradientPaint(0, 0, new Color(0xEEF4FC), 0, getHeight(), new Color(0xDCE8F8)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };

        var loginCard = new JPanel(new BorderLayout(0, 16));
        loginCard.setBackground(UiTheme.BG_SURFACE);
        loginCard.setBorder(new CompoundBorder(
                new CompoundBorder(
                        new MatteBorder(4, 0, 0, 0, UiTheme.PRIMARY),
                        new LineBorder(UiTheme.BORDER, 1)
                ),
                new EmptyBorder(26, 32, 24, 32)));
        loginCard.setPreferredSize(new Dimension(450, 320));

        var loginHeader = new JPanel(new GridLayout(2, 1, 0, 4));
        loginHeader.setBackground(UiTheme.BG_SURFACE);
        var heading = new JLabel("QUẢN LÝ THỰC TẬP SINH VIÊN");
        heading.setFont(new Font("Segoe UI", Font.BOLD, 19));
        heading.setForeground(UiTheme.BG_HEADER);
        var subHeading = new JLabel("Hệ thống Client–Server TCP Socket · Đăng nhập theo vai trò");
        subHeading.setFont(UiTheme.FONT_SUBTITLE);
        subHeading.setForeground(UiTheme.TEXT_MUTED);
        loginHeader.add(heading);
        loginHeader.add(subHeading);
        loginCard.add(loginHeader, BorderLayout.NORTH);

        UiTheme.styleInput(username);
        UiTheme.styleInput(password);
        UiTheme.stylePrimaryButton(login);
        login.setPreferredSize(new Dimension(140, 38));

        var fields = new JPanel(new GridBagLayout());
        fields.setBackground(UiTheme.BG_SURFACE);
        var fc = new GridBagConstraints();
        fc.gridx = 0;
        fc.weightx = 1;
        fc.fill = GridBagConstraints.HORIZONTAL;
        fc.anchor = GridBagConstraints.LINE_START;

        var lblUser = new JLabel("Tên đăng nhập");
        lblUser.setFont(UiTheme.FONT_BOLD);
        lblUser.setForeground(UiTheme.TEXT_PRIMARY);
        fc.gridy = 0;
        fc.insets = new Insets(2, 0, 4, 0);
        fields.add(lblUser, fc);

        fc.gridy = 1;
        fc.insets = new Insets(0, 0, 12, 0);
        fields.add(username, fc);

        var lblPass = new JLabel("Mật khẩu");
        lblPass.setFont(UiTheme.FONT_BOLD);
        lblPass.setForeground(UiTheme.TEXT_PRIMARY);
        fc.gridy = 2;
        fc.insets = new Insets(0, 0, 4, 0);
        fields.add(lblPass, fc);

        fc.gridy = 3;
        fc.insets = new Insets(0, 0, 16, 0);
        fields.add(passwordInput(password), fc);

        fc.gridy = 4;
        fc.insets = new Insets(2, 0, 0, 0);
        fields.add(login, fc);
        loginCard.add(fields, BorderLayout.CENTER);

        var loginHint = new JLabel("Mật khẩu tài khoản mẫu: Demo@12345 (demo01, demo_pdt, demo_giaovu...)");
        loginHint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        loginHint.setForeground(UiTheme.TEXT_MUTED);
        loginHint.setHorizontalAlignment(SwingConstants.CENTER);
        loginCard.add(loginHint, BorderLayout.SOUTH);

        var cardConstraints = new GridBagConstraints();
        cardConstraints.anchor = GridBagConstraints.CENTER;
        cardConstraints.fill = GridBagConstraints.NONE;
        loginPanel.add(loginCard, cardConstraints);

        // ==================== MÀN HÌNH LÀM VIỆC CHÍNH ====================
        var screen = new JPanel(new BorderLayout(0, 0));
        screen.setBackground(UiTheme.BG_APP);

        // Thanh Header xanh đậm (Brand + Tên tài khoản + Tác vụ nhanh)
        var headerBar = new JPanel(new BorderLayout(12, 0));
        headerBar.setBackground(UiTheme.BG_HEADER);
        headerBar.setBorder(new EmptyBorder(10, 16, 10, 16));

        var brandPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        brandPanel.setOpaque(false);
        var brandTitle = new JLabel("QL THỰC TẬP");
        brandTitle.setFont(new Font("Segoe UI", Font.BOLD, 15));
        brandTitle.setForeground(Color.WHITE);

        account.setFont(new Font("Segoe UI", Font.BOLD, 12));
        account.setForeground(new Color(0xE0ECFF));
        account.setOpaque(true);
        account.setBackground(UiTheme.BG_HEADER_SUB);
        account.setBorder(new CompoundBorder(
                new LineBorder(new Color(0x3B6AA0), 1, true),
                new EmptyBorder(4, 10, 4, 10)));
        brandPanel.add(brandTitle);
        brandPanel.add(account);

        UiTheme.styleHeaderActionButton(refresh);
        UiTheme.styleSuccessButton(submit);
        UiTheme.styleSuccessButton(approve);
        UiTheme.styleDangerButton(reject);
        UiTheme.styleDangerButton(logout);

        var primaryActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        primaryActions.setOpaque(false);
        for (var item : new JComponent[]{refresh, submit, approve, reject, logout})
            primaryActions.add(item);

        headerBar.add(brandPanel, BorderLayout.WEST);
        headerBar.add(primaryActions, BorderLayout.EAST);

        // Thanh điều hướng phân hệ (Ribbon trắng sạch sẽ, tự xuống dòng không cắt nút)
        var moduleActions = new JPanel(new UiTheme.WrapLayout(FlowLayout.LEFT, 8, 6));
        moduleActions.setBackground(UiTheme.BG_SURFACE);
        moduleActions.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, UiTheme.BORDER),
                new EmptyBorder(4, 10, 4, 10)));
        for (var item : new JButton[]{workflow, dossierOps, documents, tracking, resultsDashboard,
                gradeEntry, courseGrades, gradeApproval, academicMgmt, consoleLog, catalog, courseClasses}) {
            UiTheme.styleNavButton(item);
            moduleActions.add(item);
        }

        var topBar = new JPanel(new BorderLayout());
        topBar.add(headerBar, BorderLayout.NORTH);
        topBar.add(moduleActions, BorderLayout.CENTER);
        screen.add(topBar, BorderLayout.NORTH);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                moduleActions.revalidate();
                topBar.revalidate();
            }
        });

        // Tab 1: Hồ sơ
        var dossierPage = new JPanel(new BorderLayout(8, 8));
        dossierPage.setBackground(UiTheme.BG_APP);
        dossierPage.setBorder(new EmptyBorder(10, 12, 10, 12));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        UiTheme.styleTable(table, 5);
        dossierPage.add(UiTheme.wrapTable(table), BorderLayout.CENTER);

        // Tab 2: Đợt thực tập
        var roundPage = new JPanel(new BorderLayout(8, 8));
        roundPage.setBackground(UiTheme.BG_APP);
        roundPage.setBorder(new EmptyBorder(10, 12, 10, 12));
        UiTheme.styleSecondaryButton(refreshRounds);
        UiTheme.styleSuccessButton(createRound);
        UiTheme.styleSecondaryButton(previousRoundPage);
        UiTheme.styleSecondaryButton(nextRoundPage);
        var roundActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        roundActions.setOpaque(false);
        for (var item : new JButton[]{refreshRounds, createRound})
            roundActions.add(item);
        roundPage.add(roundActions, BorderLayout.NORTH);
        roundTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        roundTable.setAutoCreateRowSorter(true);
        UiTheme.styleTable(roundTable, 5);
        roundPage.add(UiTheme.wrapTable(roundTable), BorderLayout.CENTER);
        var roundPaging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        roundPaging.setOpaque(false);
        roundPageInfo.setForeground(UiTheme.TEXT_MUTED);
        roundPaging.add(previousRoundPage);
        roundPaging.add(roundPageInfo);
        roundPaging.add(nextRoundPage);
        roundPage.add(roundPaging, BorderLayout.SOUTH);
        previousRoundPage.addActionListener(event -> setRoundPage(roundPageIndex - 1));
        nextRoundPage.addActionListener(event -> setRoundPage(roundPageIndex + 1));

        // Tab 3: Xét điều kiện
        var eligibilityPage = new JPanel(new BorderLayout(8, 8));
        eligibilityPage.setBackground(UiTheme.BG_APP);
        eligibilityPage.setBorder(new EmptyBorder(10, 12, 10, 12));
        var eligibilitySelection = new JPanel(new GridLayout(2, 2, 10, 8));
        eligibilitySelection.setBackground(UiTheme.BG_SURFACE);
        eligibilitySelection.setBorder(new CompoundBorder(
                new LineBorder(UiTheme.BORDER, 1),
                new EmptyBorder(10, 14, 10, 14)));
        eligibilitySelection.add(new JLabel("Đợt thực tập"));
        eligibilitySelection.add(eligibilityRound);
        eligibilitySelection.add(new JLabel("Sinh viên"));
        eligibilitySelection.add(eligibilityStudent);
        eligibilityPage.add(eligibilitySelection, BorderLayout.NORTH);

        UiTheme.styleTable(criteriaTable, -1);
        criteriaTable.getColumnModel().getColumn(4).setPreferredWidth(60);
        UiTheme.styleSecondaryButton(addCriterion);
        UiTheme.styleSecondaryButton(removeCriterion);
        UiTheme.styleNavButton(uploadCriterionEvidence);
        UiTheme.styleSuccessButton(saveEligibility);
        UiTheme.styleSecondaryButton(refreshEligibility);

        var criteriaActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        criteriaActions.setOpaque(false);
        criteriaActions.add(addCriterion);
        criteriaActions.add(removeCriterion);
        criteriaActions.add(uploadCriterionEvidence);
        criteriaActions.add(saveEligibility);
        criteriaActions.add(refreshEligibility);

        var reasonPanel = new JPanel(new BorderLayout(4, 4));
        reasonPanel.setBackground(UiTheme.BG_SURFACE);
        reasonPanel.setBorder(BorderFactory.createTitledBorder("Lý do kết luận"));
        eligibilityReason.setLineWrap(true);
        eligibilityReason.setWrapStyleWord(true);
        eligibilityReason.setFont(UiTheme.FONT_BASE);
        reasonPanel.add(new JScrollPane(eligibilityReason), BorderLayout.CENTER);

        var criteriaPage = new JPanel(new BorderLayout(6, 6));
        criteriaPage.setOpaque(false);
        criteriaPage.add(criteriaActions, BorderLayout.NORTH);
        criteriaPage.add(UiTheme.wrapTable(criteriaTable), BorderLayout.CENTER);
        criteriaPage.add(reasonPanel, BorderLayout.SOUTH);

        var resultsPage = new JPanel(new BorderLayout());
        resultsPage.setBackground(UiTheme.BG_SURFACE);
        resultsPage.setBorder(BorderFactory.createTitledBorder("Kết quả đã lưu cho đợt"));
        eligibilityTable.setAutoCreateRowSorter(true);
        UiTheme.styleTable(eligibilityTable, 2);
        resultsPage.add(UiTheme.wrapTable(eligibilityTable));

        var eligibilitySplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, criteriaPage, resultsPage);
        eligibilitySplit.setResizeWeight(0.65);
        eligibilitySplit.setBorder(null);
        eligibilityPage.add(eligibilitySplit, BorderLayout.CENTER);

        sessionTabs.setBorder(new EmptyBorder(6, 8, 4, 8));
        sessionTabs.addTab("Hồ sơ thực tập", dossierPage);
        sessionTabs.addTab("Đợt thực tập", roundPage);
        sessionTabs.addTab("Xét điều kiện", eligibilityPage);
        screen.add(sessionTabs, BorderLayout.CENTER);

        cards.add(loginPanel, "login");
        cards.add(screen, "dossiers");
        add(cards, BorderLayout.CENTER);

        status.setOpaque(true);
        status.setBackground(UiTheme.BG_SURFACE);
        status.setForeground(UiTheme.TEXT_MUTED);
        status.setFont(UiTheme.FONT_SUBTITLE);
        status.setBorder(new CompoundBorder(
                new MatteBorder(1, 0, 0, 0, UiTheme.BORDER),
                new EmptyBorder(7, 16, 7, 16)));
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
        consoleLog.setVisible("QUAN_TRI".equals(role));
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
        uploadCriterionEvidence.setVisible(canEditElig);
        uploadCriterionEvidence.setEnabled(canEditElig);
        sessionTabs.setEnabledAt(1, canManageRounds || session.facultyHead());
        sessionTabs.setEnabledAt(2, canEditElig);
        sessionTabs.setSelectedIndex(0);
        status.setText("Sẵn sàng · Chọn tác vụ theo vai trò ở thanh điều hướng phía trên hoặc các tab bên dưới.");
        layout.show(cards, "dossiers");
        getRootPane().setDefaultButton(null);
        revalidate();
        repaint();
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
                documents, tracking, resultsDashboard, gradeEntry, courseGrades, gradeApproval, academicMgmt, consoleLog, submit, approve, reject})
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
        var eye = new JToggleButton("Hiện");
        eye.setToolTipText("Hiện hoặc ẩn mật khẩu");
        eye.setFocusable(false);
        UiTheme.styleSecondaryButton(eye);
        eye.setBorder(new CompoundBorder(new LineBorder(new Color(0xCBD5E1), 1, true), new EmptyBorder(6, 10, 6, 10)));
        eye.addActionListener(event -> {
            field.setEchoChar(eye.isSelected() ? (char) 0 : masked);
            eye.setText(eye.isSelected() ? "Ẩn" : "Hiện");
        });
        var input = new JPanel(new BorderLayout(6, 0));
        input.setBackground(UiTheme.BG_SURFACE);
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
