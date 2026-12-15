package vn.quanlythuctap.client;

import vn.quanlythuctap.api.InternshipRemote.*;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

final class InternshipView extends JFrame {
    private record CriterionPreset(String name, String threshold) {
        @Override public String toString() { return name + " · " + threshold; }
    }

    final JTextField username = new JTextField(20);
    final JPasswordField password = new JPasswordField(20);
    final JButton login = new JButton("Đăng nhập");
    final JButton forgotPassword = new JButton("Quên mật khẩu?");
    final JButton logout = new JButton("Đăng xuất");
    final JButton changePasswordBtn = new JButton("Đổi mật khẩu");
    final JButton refresh = new JButton("Làm mới");
    final JButton notificationsBtn = new JButton("Thông báo (0)");
    final JButton catalog = new JButton("Danh mục học vụ");
    final JButton courseClasses = new JButton("Lớp học phần");
    final JButton accountsBtn = new JButton("Tài khoản & SV");
    final JButton workflow = new JButton("Quy trình & bàn giao");
    final JButton documentsBtn = new JButton("Văn bản & Ký duyệt");
    final JButton submit = new JButton("Nộp hồ sơ");
    final JButton approve = new JButton("Duyệt");
    final JButton reject = new JButton("Từ chối");
    final JButton createRound = new JButton("Tạo đợt");
    final JButton refreshRounds = new JButton("Làm mới danh sách đợt");
    final JButton previousRoundPage = new JButton("‹ Trước");
    final JButton nextRoundPage = new JButton("Sau ›");
    final JLabel roundPageInfo = new JLabel("Trang 1/1 · 0 đợt");
    final JButton addCriterion = new JButton("Thêm tiêu chí");
    final JComboBox<CriterionPreset> criterionPreset = new JComboBox<>(new CriterionPreset[]{
            new CriterionPreset("Tín chỉ tích lũy", "Theo ngưỡng đã cấu hình theo ngành"),
            new CriterionPreset("Điểm trung bình tích lũy", "Theo quy chế đào tạo áp dụng"),
            new CriterionPreset("Học phần tiên quyết", "Đã hoàn thành theo chương trình đào tạo"),
            new CriterionPreset("Tình trạng học tập", "Đang học, không thuộc diện đình chỉ"),
            new CriterionPreset("Hồ sơ đăng ký", "Đầy đủ theo checklist của đợt")
    });
    final JButton addCriterionPreset = new JButton("Thêm mẫu đã chọn");
    final JButton removeCriterion = new JButton("Xóa tiêu chí");
    final JButton refreshEligibility = new JButton("Tải kết quả");
    final JButton saveEligibility = new JButton("Lưu kết quả xét");
    final CardLayout layout = new CardLayout();
    final JPanel cards = new JPanel(layout);
    final JLabel account = new JLabel();
    final JLabel loginInfoLabel = new JLabel(" ");
    final JLabel status = new JLabel(" ");
    final JLabel connectionStatus = new JLabel("Chưa kết nối");
    final JTabbedPane sessionTabs = new JTabbedPane();
    private final JPanel dossierPage = new JPanel(new BorderLayout(6, 6));
    private final JPanel roundPage = new JPanel(new BorderLayout(6, 6));
    private final JPanel eligibilityPage = new JPanel(new BorderLayout(6, 6));
    final JComboBox<DepartmentSummary> roundDepartment = new JComboBox<>();
    final JComboBox<PlanRound> eligibilityRound = new JComboBox<>();
    final JComboBox<StudentSummary> eligibilityStudent = new JComboBox<>();
    final JPanel dossierFilterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
    final JComboBox<String> dossierFacultyFilter = new JComboBox<>();
    final JComboBox<String> dossierClassFilter = new JComboBox<>();
    private final java.util.Map<Long, String> facultyByDossier = new java.util.HashMap<>();
    private final java.util.Map<Long, String> classByDossier = new java.util.HashMap<>();
    private Dossier[] allDossiers = new Dossier[0];
    private boolean updatingDossierFilters = false;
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
        super("DAU · Cổng quản lý thực tập sinh viên");
        UiTheme.installGlobalDefaults();
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(920, 540));
        setPreferredSize(new Dimension(1120, 680));
        setLayout(new BorderLayout());
        getContentPane().setBackground(UiTheme.BG_APP);

        var loginPanel = new JPanel(new GridLayout(1, 2));
        loginPanel.add(new vn.quanlythuctap.client.ui.BrandPanel(
                "Quản lý thực tập",
                "Hệ thống quản lý & đánh giá quá trình thực tập"));

        var loginCard = new vn.quanlythuctap.client.ui.RoundedPanel(new GridBagLayout(), UiTheme.SP_3 + 6);
        UiTheme.styleInput(username);
        UiTheme.styleInput(password);
        UiTheme.stylePrimaryButton(login);
        login.setFont(UiTheme.FONT_BOLD.deriveFont(14f));
        login.setPreferredSize(new Dimension(300, 42));
        UiTheme.styleSecondaryButton(forgotPassword);

        var lc = new GridBagConstraints();
        lc.gridx = 0; lc.weightx = 1; lc.fill = GridBagConstraints.HORIZONTAL;
        var heading = new JLabel("Đăng nhập hệ thống");
        heading.setFont(UiTheme.FONT_TITLE);
        heading.setForeground(UiTheme.TEXT_PRIMARY);
        lc.gridy = 0; lc.insets = new Insets(0, 0, 4, 0); loginCard.add(heading, lc);
        lc.gridy = 1; lc.insets = new Insets(0, 0, UiTheme.SP_3, 0);
        loginCard.add(UiTheme.caption("Sử dụng tài khoản nhà trường, đơn vị hoặc sinh viên"), lc);
        lc.gridy = 2; lc.insets = new Insets(0, 0, UiTheme.SP_2, 0);
        loginCard.add(new vn.quanlythuctap.client.ui.LabeledField("Tên đăng nhập", username), lc);
        lc.gridy = 3;
        loginCard.add(new vn.quanlythuctap.client.ui.LabeledField("Mật khẩu", passwordInput(password)), lc);
        lc.gridy = 4; lc.insets = new Insets(UiTheme.SP_1, 0, 0, 0);
        loginCard.add(login, lc);
        lc.gridy = 5; lc.insets = new Insets(UiTheme.SP_1, 0, 0, 0);
        loginCard.add(forgotPassword, lc);

        var rightWrap = new JPanel(new GridBagLayout());
        rightWrap.setBackground(UiTheme.BG_APP);
        var holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(loginCard, BorderLayout.CENTER);
        holder.setPreferredSize(new Dimension(400, 420));
        rightWrap.add(holder);
        loginPanel.add(rightWrap);

        UiTheme.styleSecondaryButton(refresh);
        UiTheme.styleSecondaryButton(notificationsBtn);
        notificationsBtn.setVisible(false);
        UiTheme.styleSecondaryButton(catalog);
        UiTheme.styleSecondaryButton(courseClasses);
        UiTheme.styleSecondaryButton(accountsBtn);
        UiTheme.stylePrimaryButton(workflow);
        UiTheme.styleSecondaryButton(documentsBtn);
        UiTheme.stylePrimaryButton(submit);
        UiTheme.styleSuccessButton(approve);
        UiTheme.styleDangerButton(reject);
        UiTheme.styleSecondaryButton(changePasswordBtn);
        UiTheme.styleSecondaryButton(logout);

        var screen = new JPanel(new BorderLayout(0, 8));
        screen.setBackground(UiTheme.BG_APP);
        var headerBar = new JPanel();
        headerBar.setLayout(new BoxLayout(headerBar, BoxLayout.Y_AXIS));
        headerBar.setBackground(UiTheme.BG_HEADER);
        headerBar.setBorder(BorderFactory.createEmptyBorder(10, 18, 10, 18));
        var identityRow = new JPanel(new BorderLayout(12, 0));
        identityRow.setOpaque(false);
        var brandLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        brandLeft.setOpaque(false);
        var logoTile = new vn.quanlythuctap.client.ui.RoundedPanel(new GridBagLayout(), 2, 10).fill(Color.WHITE);
        logoTile.setPreferredSize(new Dimension(48, 48));
        logoTile.add(new JLabel(vn.quanlythuctap.client.ui.Icons.logo(34)));
        brandLeft.add(logoTile);
        var schoolLabels = new JPanel();
        schoolLabels.setOpaque(false);
        schoolLabels.setLayout(new BoxLayout(schoolLabels, BoxLayout.Y_AXIS));
        var schoolName = new JLabel("TRƯỜNG ĐẠI HỌC KIẾN TRÚC ĐÀ NẴNG");
        schoolName.setFont(UiTheme.FONT_BOLD.deriveFont(13f));
        schoolName.setForeground(UiTheme.ACCENT_GOLD);
        var portalName = new JLabel("CỔNG QUẢN LÝ THỰC TẬP SINH VIÊN · DAU");
        portalName.setFont(UiTheme.FONT_SMALL);
        portalName.setForeground(new Color(220, 231, 239));
        schoolLabels.add(schoolName);
        schoolLabels.add(Box.createVerticalStrut(3));
        schoolLabels.add(portalName);
        brandLeft.add(schoolLabels);

        var identityCol = new JPanel();
        identityCol.setOpaque(false);
        identityCol.setLayout(new BoxLayout(identityCol, BoxLayout.Y_AXIS));
        account.setFont(UiTheme.FONT_SUBTITLE);
        account.setForeground(Color.WHITE);
        account.setAlignmentX(Component.RIGHT_ALIGNMENT);
        loginInfoLabel.setFont(UiTheme.FONT_SMALL);
        loginInfoLabel.setForeground(new Color(203, 213, 225));
        loginInfoLabel.setAlignmentX(Component.RIGHT_ALIGNMENT);
        identityCol.add(account);
        identityCol.add(Box.createVerticalStrut(2));
        identityCol.add(loginInfoLabel);

        identityRow.add(brandLeft, BorderLayout.WEST);
        identityRow.add(identityCol, BorderLayout.EAST);
        headerBar.add(identityRow);

        var actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        actions.setOpaque(false);
        actions.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(255, 255, 255, 35)),
                BorderFactory.createEmptyBorder(9, 0, 0, 0)));
        for (var item : new JComponent[]{notificationsBtn, refresh, catalog, courseClasses, accountsBtn, workflow, documentsBtn, submit, approve, reject, changePasswordBtn, logout})
            actions.add(item);
        headerBar.add(Box.createVerticalStrut(9));
        headerBar.add(actions);
        screen.add(headerBar, BorderLayout.NORTH);

        dossierPage.setBackground(UiTheme.BG_APP);
        dossierPage.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        UiTheme.styleTable(table, 5);
        var dossierScroll = new JScrollPane(table);
        UiTheme.styleScroll(dossierScroll);
        var dossierCard = new vn.quanlythuctap.client.ui.RoundedPanel(new BorderLayout(0, UiTheme.SP_1), UiTheme.SP_2);
        var dossierHeader = new JPanel(new BorderLayout(8, 6));
        dossierHeader.setOpaque(false);
        var dossierTitle = new JLabel("Danh sách hồ sơ thực tập");
        dossierTitle.setFont(UiTheme.FONT_SUBTITLE);
        dossierTitle.setForeground(UiTheme.TEXT_PRIMARY);
        UiTheme.styleCombo(dossierFacultyFilter);
        UiTheme.styleCombo(dossierClassFilter);
        dossierFilterBar.setOpaque(false);
        dossierFilterBar.add(new JLabel("Khoa:"));
        dossierFilterBar.add(dossierFacultyFilter);
        dossierFilterBar.add(new JLabel("Lớp:"));
        dossierFilterBar.add(dossierClassFilter);
        dossierFilterBar.setVisible(false);
        dossierFacultyFilter.addActionListener(e -> { if (!updatingDossierFilters) updateDossierClassChoices(); });
        dossierClassFilter.addActionListener(e -> { if (!updatingDossierFilters) applyDossierFilters(); });
        dossierHeader.add(dossierTitle, BorderLayout.NORTH);
        dossierHeader.add(dossierFilterBar, BorderLayout.SOUTH);
        dossierCard.add(dossierHeader, BorderLayout.NORTH);
        dossierCard.add(dossierScroll, BorderLayout.CENTER);
        dossierPage.add(dossierCard, BorderLayout.CENTER);

        roundPage.setBackground(UiTheme.BG_APP);
        roundPage.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        UiTheme.styleSecondaryButton(refreshRounds);
        UiTheme.stylePrimaryButton(createRound);
        UiTheme.styleSecondaryButton(previousRoundPage);
        UiTheme.styleSecondaryButton(nextRoundPage);
        var roundActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        roundActions.setOpaque(false);
        for (var item : new JButton[]{refreshRounds, createRound})
            roundActions.add(item);
        roundTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        roundTable.setAutoCreateRowSorter(true);
        UiTheme.styleTable(roundTable, 5);
        var roundScroll = new JScrollPane(roundTable);
        UiTheme.styleScroll(roundScroll);
        var roundPaging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        roundPaging.setOpaque(false);
        roundPaging.add(previousRoundPage);
        roundPaging.add(roundPageInfo);
        roundPaging.add(nextRoundPage);
        var roundCard = new vn.quanlythuctap.client.ui.RoundedPanel(new BorderLayout(0, UiTheme.SP_1), UiTheme.SP_2);
        roundCard.add(roundActions, BorderLayout.NORTH);
        roundCard.add(roundScroll, BorderLayout.CENTER);
        roundCard.add(roundPaging, BorderLayout.SOUTH);
        roundPage.add(roundCard, BorderLayout.CENTER);
        previousRoundPage.addActionListener(event -> setRoundPage(roundPageIndex - 1));
        nextRoundPage.addActionListener(event -> setRoundPage(roundPageIndex + 1));

        eligibilityPage.setBackground(UiTheme.BG_APP);
        eligibilityPage.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        UiTheme.styleCombo(eligibilityRound);
        UiTheme.styleCombo(eligibilityStudent);
        UiTheme.styleSecondaryButton(addCriterion);
        UiTheme.styleSecondaryButton(addCriterionPreset);
        criterionPreset.setToolTipText("Mẫu chỉ điền nhanh; hãy sửa ngưỡng theo quy chế và ngành áp dụng.");
        UiTheme.styleCombo(criterionPreset);
        criterionPreset.setPreferredSize(new Dimension(360, 36));
        UiTheme.styleDangerButton(removeCriterion);
        UiTheme.stylePrimaryButton(saveEligibility);
        UiTheme.styleSecondaryButton(refreshEligibility);

        var eligibilitySelection = UiTheme.styleCard(new JPanel(new GridLayout(2, 2, 10, 8)));
        eligibilitySelection.add(new JLabel("Đợt thực tập"));
        eligibilitySelection.add(eligibilityRound);
        eligibilitySelection.add(new JLabel("Sinh viên"));
        eligibilitySelection.add(eligibilityStudent);
        eligibilityPage.add(eligibilitySelection, BorderLayout.NORTH);

        UiTheme.styleTable(criteriaTable);
        criteriaTable.getColumnModel().getColumn(4).setPreferredWidth(60);
        var criteriaActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        criteriaActions.setBackground(UiTheme.BG_APP);
        criteriaActions.add(criterionPreset);
        criteriaActions.add(addCriterionPreset);
        criteriaActions.add(addCriterion);
        criteriaActions.add(removeCriterion);
        criteriaActions.add(saveEligibility);
        criteriaActions.add(refreshEligibility);
        var reasonPanel = new JPanel(new BorderLayout(4, 4));
        reasonPanel.setBackground(UiTheme.BG_CARD);
        reasonPanel.setBorder(UiTheme.cardBorder("Lý do kết luận"));
        eligibilityReason.setLineWrap(true);
        eligibilityReason.setWrapStyleWord(true);
        UiTheme.styleInput(eligibilityReason);
        var reasonScroll = new JScrollPane(eligibilityReason);
        UiTheme.styleScroll(reasonScroll);
        reasonPanel.add(reasonScroll, BorderLayout.CENTER);
        var criteriaPage = new JPanel(new BorderLayout(6, 6));
        criteriaPage.setBackground(UiTheme.BG_APP);
        criteriaPage.add(criteriaActions, BorderLayout.NORTH);
        var criteriaScroll = new JScrollPane(criteriaTable);
        UiTheme.styleScroll(criteriaScroll);
        criteriaPage.add(criteriaScroll, BorderLayout.CENTER);
        criteriaPage.add(reasonPanel, BorderLayout.SOUTH);
        var resultsPage = new JPanel(new BorderLayout());
        resultsPage.setBackground(UiTheme.BG_CARD);
        resultsPage.setBorder(UiTheme.cardBorder("Kết quả đã lưu cho đợt"));
        eligibilityTable.setAutoCreateRowSorter(true);
        UiTheme.styleTable(eligibilityTable, 2);
        var eligScroll = new JScrollPane(eligibilityTable);
        UiTheme.styleScroll(eligScroll);
        resultsPage.add(eligScroll);
        var eligibilitySplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, criteriaPage, resultsPage);
        eligibilitySplit.setResizeWeight(0.65);
        eligibilitySplit.setBorder(null);
        eligibilityPage.add(eligibilitySplit, BorderLayout.CENTER);

        sessionTabs.addTab("Hồ sơ", dossierPage);
        sessionTabs.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        screen.add(sessionTabs, BorderLayout.CENTER);

        cards.add(loginPanel, "login");
        cards.add(screen, "dossiers");
        add(cards);
        var footer = new JPanel(new BorderLayout(8, 0));
        footer.setBackground(UiTheme.BG_CARD);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER),
                BorderFactory.createEmptyBorder(7, 14, 7, 14)));
        status.setForeground(UiTheme.TEXT_SECONDARY);
        connectionStatus.setFont(UiTheme.FONT_BOLD);
        footer.add(status, BorderLayout.CENTER);
        footer.add(connectionStatus, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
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
        catalog.setVisible(canViewCatalog(role));
        courseClasses.setVisible(canViewCourseClasses(role));
        accountsBtn.setVisible(canViewCatalog(role));
        workflow.setVisible(canViewWorkflow(role));
        documentsBtn.setVisible(true);
        if ("HANH_CHINH".equals(role)) {
            UiTheme.stylePrimaryButton(documentsBtn);
        } else {
            UiTheme.styleSecondaryButton(documentsBtn);
        }
        createRound.setVisible(canCreateRound(role));
        changePasswordBtn.setVisible(true);

        sessionTabs.removeAll();
        sessionTabs.addTab("Hồ sơ", dossierPage);
        if (canViewRoundsTab(role)) {
            sessionTabs.addTab("Đợt thực tập", roundPage);
        }
        if (canViewEligibilityTab(role)) {
            sessionTabs.addTab("Xét điều kiện", eligibilityPage);
        }
        sessionTabs.setSelectedIndex(0);

        status.setText("HANH_CHINH".equals(role)
                ? "Tài khoản Hành chính: sử dụng phân hệ Văn bản để đóng dấu và phát hành."
                : "Tác vụ theo vai trò nằm trong Quy trình & bàn giao.");
        layout.show(cards, "dossiers");
        getRootPane().setDefaultButton(null);
    }

    void showLoginInfo(String lastLoginAt, String lastLoginIp, int failedSinceLastLogin) {
        showLoginInfo(lastLoginAt, lastLoginIp, failedSinceLastLogin, false, 0L);
    }

    void showLoginInfo(String lastLoginAt, String lastLoginIp, int failedSinceLastLogin,
                       boolean loginDelayed, long loginDelayMs) {
        if ((lastLoginAt == null || lastLoginAt.isBlank()) && failedSinceLastLogin <= 0 && !loginDelayed) {
            loginInfoLabel.setText("Lần đăng nhập đầu tiên được ghi nhận");
            loginInfoLabel.setForeground(new Color(203, 213, 225));
            return;
        }
        String formattedTime = formatInstantLocal(lastLoginAt);
        String ipText = (lastLoginIp == null || lastLoginIp.isBlank()) ? "không rõ" : lastLoginIp;
        StringBuilder sb = new StringBuilder();
        if (!formattedTime.isEmpty()) {
            sb.append("Đăng nhập gần nhất: ").append(formattedTime).append(" · IP: ").append(ipText);
        } else {
            sb.append("Chưa có lần đăng nhập trước đó");
        }
        if (failedSinceLastLogin > 0) {
            sb.append(" · Cảnh báo: ").append(failedSinceLastLogin).append(" lần nhập sai kể từ đó");
            loginInfoLabel.setForeground(new Color(253, 224, 71));
        } else {
            sb.append(" · Sai mật khẩu: 0");
            loginInfoLabel.setForeground(new Color(203, 213, 225));
        }
        if (loginDelayed && loginDelayMs > 0L) {
            sb.append(" · ").append(vn.quanlythuctap.client.ui.SwingErrorMessages.formatLoginDelayedNotice(loginDelayMs));
            loginInfoLabel.setForeground(new Color(253, 224, 71));
        }
        loginInfoLabel.setText(sb.toString());
    }

    private static String formatInstantLocal(String raw) {
        if (raw == null || raw.isBlank()) return "";
        try {
            var zdt = java.time.Instant.parse(raw.trim()).atZone(java.time.ZoneId.systemDefault());
            return zdt.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"));
        } catch (Exception ignored) {
            return raw.trim();
        }
    }

    void showLogin() {
        account.setText("");
        loginInfoLabel.setText(" ");
        showRows(new Dossier[0]);
        clearWorkflowData();
        sessionTabs.removeAll();
        sessionTabs.addTab("Hồ sơ", dossierPage);
        submit.setVisible(false);
        approve.setVisible(false);
        reject.setVisible(false);
        catalog.setVisible(false);
        courseClasses.setVisible(false);
        accountsBtn.setVisible(false);
        workflow.setVisible(false);
        createRound.setVisible(false);
        changePasswordBtn.setVisible(false);
        dossierFilterBar.setVisible(false);
        notificationsBtn.setVisible(false);
        layout.show(cards, "login");
        getRootPane().setDefaultButton(login);
        username.requestFocusInWindow();
    }

    void setConnectionStatus(String text, Color color) {
        connectionStatus.setText(text);
        connectionStatus.setForeground(color);
        connectionStatus.setIcon(vn.quanlythuctap.client.ui.Icons.dot(10, color));
        connectionStatus.setIconTextGap(8);
    }

    void showFilteredDossiers(Dossier[] rows, java.util.Map<Long, String> facMap,
                              java.util.Map<Long, String> clsMap, boolean showFilters) {
        allDossiers = rows == null ? new Dossier[0] : rows;
        facultyByDossier.clear();
        if (facMap != null) facultyByDossier.putAll(facMap);
        classByDossier.clear();
        if (clsMap != null) classByDossier.putAll(clsMap);
        dossierFilterBar.setVisible(showFilters);
        if (!showFilters) {
            showRows(allDossiers);
            return;
        }
        updatingDossierFilters = true;
        String prevFac = (String) dossierFacultyFilter.getSelectedItem();
        dossierFacultyFilter.removeAllItems();
        dossierFacultyFilter.addItem("Tất cả");
        var faculties = new java.util.TreeSet<String>();
        for (Dossier d : allDossiers) {
            String f = facultyByDossier.getOrDefault(d.id(), "");
            if (!f.isBlank()) faculties.add(f);
        }
        faculties.forEach(dossierFacultyFilter::addItem);
        if (prevFac != null && faculties.contains(prevFac)) dossierFacultyFilter.setSelectedItem(prevFac);
        updatingDossierFilters = false;
        updateDossierClassChoices();
    }

    private void updateDossierClassChoices() {
        updatingDossierFilters = true;
        String selFac = (String) dossierFacultyFilter.getSelectedItem();
        String prevCls = (String) dossierClassFilter.getSelectedItem();
        dossierClassFilter.removeAllItems();
        dossierClassFilter.addItem("Tất cả");
        var classes = new java.util.TreeSet<String>();
        for (Dossier d : allDossiers) {
            String f = facultyByDossier.getOrDefault(d.id(), "");
            if (selFac == null || "Tất cả".equals(selFac) || selFac.equals(f)) {
                String c = classByDossier.getOrDefault(d.id(), "");
                if (!c.isBlank()) classes.add(c);
            }
        }
        classes.forEach(dossierClassFilter::addItem);
        if (prevCls != null && classes.contains(prevCls)) dossierClassFilter.setSelectedItem(prevCls);
        updatingDossierFilters = false;
        applyDossierFilters();
    }

    private void applyDossierFilters() {
        String selFac = (String) dossierFacultyFilter.getSelectedItem();
        String selCls = (String) dossierClassFilter.getSelectedItem();
        var filtered = new java.util.ArrayList<Dossier>();
        for (Dossier d : allDossiers) {
            String f = facultyByDossier.getOrDefault(d.id(), "");
            String c = classByDossier.getOrDefault(d.id(), "");
            if (selFac != null && !"Tất cả".equals(selFac) && !selFac.equals(f)) continue;
            if (selCls != null && !"Tất cả".equals(selCls) && !selCls.equals(c)) continue;
            filtered.add(d);
        }
        showRows(filtered.toArray(Dossier[]::new));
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
        if (criteriaModel.getRowCount() >= 25) {
            JOptionPane.showMessageDialog(this, "Mỗi lần xét tối đa 25 tiêu chí.", "Giới hạn tiêu chí", JOptionPane.WARNING_MESSAGE);
            return;
        }
        criteriaModel.addRow(new Object[]{"", "", "", "", Boolean.FALSE});
    }

    void addSelectedCriterionPreset() {
        if (criteriaModel.getRowCount() >= 25) {
            JOptionPane.showMessageDialog(this, "Mỗi lần xét tối đa 25 tiêu chí.", "Giới hạn tiêu chí", JOptionPane.WARNING_MESSAGE);
            return;
        }
        CriterionPreset preset = (CriterionPreset) criterionPreset.getSelectedItem();
        if (preset == null) return;
        int row = criteriaModel.getRowCount();
        criteriaModel.addRow(new Object[]{preset.name(), preset.threshold(), "", "", Boolean.FALSE});
        criteriaTable.setRowSelectionInterval(row, row);
        criteriaTable.scrollRectToVisible(criteriaTable.getCellRect(row, 0, true));
        criteriaTable.editCellAt(row, 1);
        if (criteriaTable.getEditorComponent() != null) criteriaTable.getEditorComponent().requestFocusInWindow();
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
        for (var button : new JButton[]{login, logout, changePasswordBtn, refresh, catalog, courseClasses, workflow, documentsBtn, submit, approve, reject,
                addCriterion, addCriterionPreset, removeCriterion, refreshEligibility, saveEligibility})
            button.setEnabled(!busy);
        criterionPreset.setEnabled(!busy);
    }

    static boolean isPdt(String role) {
        return "NHAN_VIEN_DAO_TAO".equals(role) || "PHO_PHONG_DAO_TAO".equals(role);
    }

    static boolean isAcademicPlanner(String role) {
        return "GIAO_VU".equals(role);
    }

    static boolean canViewRoundsTab(String role) {
        return List.of("GIAO_VU", "TRUONG_KHOA", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI").contains(role);
    }

    static boolean canCreateRound(String role) {
        return "GIAO_VU".equals(role) || "QUAN_TRI".equals(role);
    }

    static boolean canViewEligibilityTab(String role) {
        return "NHAN_VIEN_DAO_TAO".equals(role) || "PHO_PHONG_DAO_TAO".equals(role) || "QUAN_TRI".equals(role);
    }

    static boolean canViewCatalog(String role) {
        return List.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI").contains(role);
    }

    static boolean canViewCourseClasses(String role) {
        return List.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI",
                "GIANG_VIEN_HUONG_DAN").contains(role);
    }

    static boolean canViewWorkflow(String role) {
        return role != null && !role.isBlank() && !"HANH_CHINH".equals(role);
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
