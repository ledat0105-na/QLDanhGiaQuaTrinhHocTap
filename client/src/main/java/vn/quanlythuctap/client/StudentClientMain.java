package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.DocumentTypes.Signature;
import vn.quanlythuctap.api.DocumentTypes.Version;
import vn.quanlythuctap.api.InternshipRemote.Organisation;
import vn.quanlythuctap.api.InternshipRemote.Round;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.client.ui.BrandPanel;
import vn.quanlythuctap.client.ui.Icons;
import vn.quanlythuctap.client.ui.LabeledField;
import vn.quanlythuctap.client.ui.PillBadge;
import vn.quanlythuctap.client.ui.RoundedPanel;
import vn.quanlythuctap.client.ui.SideNav;
import vn.quanlythuctap.client.ui.StatusBar;
import vn.quanlythuctap.client.ui.StepProgressBar;
import vn.quanlythuctap.client.ui.UiDialog;
import vn.quanlythuctap.client.ui.UiTheme.Tone;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/**
 * Client Swing riêng cho SINH VIÊN. Mọi thao tác đi qua Unified Socket Gateway (TCP/TLS),
 * không dùng REST hay RMI. Giao diện dùng chung hệ thiết kế {@code vn.quanlythuctap.client.ui}.
 *
 * Chạy: gradle :client:studentRun   (tham số tuỳ chọn: host port)
 *
 * Phạm vi (đúng với những gì server socket đang hỗ trợ cho sinh viên):
 *   Tổng quan (WF_CASES) · Đăng ký đợt (ROUNDS, ORGANISATIONS, SUBMIT_DOSSIER)
 *   · Đề cương (DOC_VERSIONS, DOC_CREATE, DOC_SUBMIT, DOC_SIGN)
 * WF_STUDENT_SUBMISSION_CHECK chỉ được đọc để hiển thị lý do chưa đủ điều kiện nộp hồ sơ.
 */
public final class StudentClientMain {
    private static final ObjectMapper JSON = ProtocolEnvelope.mapper();
    private static final int POLL_MS = 15_000;
    private static final String P_OVERVIEW = "Tổng quan";
    private static final String P_REGISTER = "Đăng ký đợt";
    private static final String P_OUTLINE = "Đề cương";

    /** 8 bước vòng đời hồ sơ hiển thị trên thanh tiến trình. */
    private static final List<String> LIFECYCLE = List.of("Nháp", "Chờ kiểm tra", "Chờ Khoa", "Đã phê duyệt",
            "Đã phát hành", "Đang thực tập", "Hoàn thành tại ĐV", "Đã công nhận");

    private static final String[] STEP_HINTS = {
            "Vào mục Đăng ký đợt để nộp hồ sơ thực tập.",
            "Giáo vụ, Phòng Đào tạo và CTSV đang kiểm tra hồ sơ. Hãy bổ sung nếu được yêu cầu.",
            "Hồ sơ đang chờ Khoa thẩm định và phê duyệt.",
            "Hồ sơ đã được phê duyệt. Chờ nhà trường giới thiệu đơn vị và phát hành giấy giới thiệu.",
            "Giấy giới thiệu đã phát hành. Chờ đơn vị tiếp nhận; bạn có thể lập đề cương trong mục Đề cương.",
            "Bạn đang thực tập. Hãy hoàn thiện đề cương và nộp báo cáo khi kết thúc.",
            "Đơn vị đã xác nhận hoàn thành. Chờ Khoa và Phòng Đào tạo ghi nhận kết quả.",
            "Kết quả thực tập đã được công nhận."};

    private static final Map<String, String> STAGES = Map.ofEntries(
            Map.entry("CHO_DUYET", "Chờ kiểm tra"),
            Map.entry("CHO_GOI_DON_VI", "Chờ giới thiệu đơn vị"),
            Map.entry("CHO_BO_SUNG", "Cần bổ sung hồ sơ"),
            Map.entry("GIAO_VU_VONG_1", "Chờ Giáo vụ kiểm tra"),
            Map.entry("CHO_XAC_MINH", "Chờ xác minh"),
            Map.entry("CHO_PHO_PHONG_DAO_TAO", "Chờ Phó phòng Đào tạo duyệt"),
            Map.entry("CHO_PHO_PHONG_CTSV", "Chờ Phó phòng CTSV duyệt"),
            Map.entry("GIAO_VU_VONG_2", "Chờ Giáo vụ kiểm tra vòng 2"),
            Map.entry("CHO_PHO_KHOA", "Chờ Phó khoa thẩm định"),
            Map.entry("CHO_TRUONG_KHOA", "Chờ Trưởng khoa duyệt"),
            Map.entry("KHONG_DU_DIEU_KIEN", "Không đủ điều kiện"),
            Map.entry("CHO_XU_LY_NGOAI_LE", "Chờ xử lý ngoại lệ"),
            Map.entry("DA_DUNG", "Đã dừng"),
            Map.entry("TU_CHOI", "Từ chối"),
            Map.entry("CHO_TIEP_NHAN", "Chờ đơn vị tiếp nhận"),
            Map.entry("DA_TIEP_NHAN", "Đơn vị đã tiếp nhận"),
            Map.entry("DANG_THUC_TAP", "Đang thực tập"),
            Map.entry("CHO_DON_VI_XAC_NHAN", "Chờ đơn vị xác nhận"),
            Map.entry("GIAO_VU_KIEM_TRA_CUOI_KY", "Giáo vụ kiểm tra hồ sơ cuối kỳ"),
            Map.entry("CHO_BO_SUNG_CUOI_KY", "Cần bổ sung hồ sơ cuối kỳ"),
            Map.entry("CHO_GHI_NHAN", "Chờ Phòng Đào tạo ghi nhận"),
            Map.entry("DA_GHI_NHAN", "Đã ghi nhận kết quả"),
            Map.entry("HOAN_THANH", "Hoàn thành"),
            Map.entry("NHAP", "Nháp"),
            Map.entry("CHO_KY", "Chờ ký"),
            Map.entry("DA_KY", "Đã ký"));

    private interface Job<T> { T run() throws Exception; }

    private final UnifiedSocketClient socket;
    private final UnifiedRemoteAdapter remote;
    private final JFrame frame = new JFrame("Cổng sinh viên – Quản lý thực tập");
    private final CardLayout pages = new CardLayout();
    private final JPanel root = new JPanel(pages);
    private final CardLayout contentLayout = new CardLayout();
    private final JPanel content = new JPanel(contentLayout);
    private final StatusBar statusBar = new StatusBar();
    private SideNav nav;

    // login
    private final JTextField loginUser = new JTextField("demo01", 18);
    private final JPasswordField loginPass = new JPasswordField(18);
    private LabeledField loginUserField;
    private LabeledField loginPassField;

    // overview
    private final JLabel greeting = new JLabel("Xin chào");
    private final JLabel accountLabel = new JLabel(" ");
    private final JLabel stageHint = new JLabel(" ");
    private final JPanel stageBadgeHost = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final JButton bellButton = new JButton("Thông báo (0)");
    private final JLabel emptyCases = UiTheme.caption("Bạn chưa có hồ sơ nào. Vào mục “Đăng ký đợt” để nộp hồ sơ.");
    private final StepProgressBar progress = new StepProgressBar(LIFECYCLE);
    private final DefaultTableModel caseModel = new DefaultTableModel(
            new String[]{"Mã hồ sơ", "Đợt", "Đơn vị", "Giai đoạn"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable caseTable = new JTable(caseModel);

    // outline
    private final DefaultTableModel versionModel = new DefaultTableModel(
            new String[]{"Mã", "Phiên bản", "Trạng thái", "Số chữ ký"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable versionTable = new JTable(versionModel);
    private final List<Version> versions = new ArrayList<>();
    private final JButton btnSubmitSign = new JButton("Gửi ký");
    private final JButton btnSign = new JButton("Ký xác nhận");
    private final SignatureCard[] signatureCards = {
            new SignatureCard("Sinh viên"), new SignatureCard("CTSV"), new SignatureCard("Người hướng dẫn")};

    // register
    private final JComboBox<Round> rounds = new JComboBox<>();
    private final JComboBox<Organisation> orgs = new JComboBox<>();
    private final JComboBox<Long> dossierPick = new JComboBox<>();
    private final JTextField position = new JTextField(28);
    private final JTextField externalOrg = new JTextField(28);
    private final JTextArea description = new JTextArea(4, 28);
    private final JButton sendButton = new JButton("Nộp hồ sơ");
    private final JPanel notice = new JPanel(new BorderLayout(UiTheme.SP_1, 0));
    private final JLabel noticeText = new JLabel(" ");
    private LabeledField positionField;
    private LabeledField externalOrgField;
    private boolean submissionAllowed = true;
    private String submissionReason = "";

    private final Timer poller = new Timer(POLL_MS, e -> refreshCases(true));
    private Session session;

    private StudentClientMain(ClientConfig config) throws Exception {
        socket = config.createSocketClient();
        socket.setStateListener(s -> SwingUtilities.invokeLater(() -> {
            switch (s) {
                case CONNECTED -> statusBar.setConnection("Đã kết nối máy chủ", UiTheme.SUCCESS);
                case CONNECTING -> statusBar.setConnection("Đang kết nối…", UiTheme.WARNING);
                case RECONNECTING -> statusBar.setConnection("Mất kết nối, đang kết nối lại…", UiTheme.WARNING);
                case DISCONNECTED -> statusBar.setConnection("Mất kết nối máy chủ", UiTheme.DANGER);
            }
        }));
        remote = new UnifiedRemoteAdapter(socket);
        buildFrame();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            UiTheme.installGlobalDefaults();
            try {
                new StudentClientMain(ClientConfig.load(args)).frame.setVisible(true);
            } catch (Exception e) {
                UiDialog.error(null, "Lỗi khởi động", "Không thể khởi động client sinh viên: " + e.getMessage());
            }
        });
    }

    // ---------------------------------------------------------------- khung chính
    private void buildFrame() {
        root.setBackground(UiTheme.BG_APP);
        root.add(loginPage(), "login");
        root.add(mainPage(), "main");
        frame.setLayout(new BorderLayout());
        frame.getContentPane().setBackground(UiTheme.BG_APP);
        frame.add(root, BorderLayout.CENTER);
        frame.add(statusBar, BorderLayout.SOUTH);
        frame.setSize(1180, 760);
        frame.setMinimumSize(new Dimension(980, 640));
        frame.setLocationRelativeTo(null);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { exit(); }
        });
    }

    // ---------------------------------------------------------------- A. đăng nhập
    private JPanel loginPage() {
        JPanel page = new JPanel(new GridLayout(1, 2));
        page.add(new BrandPanel("Quản lý thực tập", "Cổng dành cho sinh viên",
                "Theo dõi tiến độ hồ sơ theo thời gian thực",
                "Đăng ký đợt thực tập trực tuyến",
                "Lập và ký đề cương điện tử"));

        loginUserField = new LabeledField("Tài khoản", loginUser);
        loginPassField = new LabeledField("Mật khẩu", loginPass);
        JButton go = UiTheme.stylePrimaryButton(new JButton("Đăng nhập"));
        go.setFont(UiTheme.FONT_BOLD.deriveFont(14f));
        go.setPreferredSize(new Dimension(300, 44));
        Runnable doLogin = () -> {
            loginUserField.clearError();
            loginPassField.clearError();
            String name = loginUser.getText().trim();
            char[] pw = loginPass.getPassword();
            if (name.isEmpty()) { loginUserField.setError("Hãy nhập tài khoản."); return; }
            if (pw.length == 0) { loginPassField.setError("Hãy nhập mật khẩu."); return; }
            go.setEnabled(false);
            async(() -> remote.login(name, pw), s -> {
                go.setEnabled(true);
                if (!s.student()) {
                    async(() -> { remote.logout(s.token()); return true; }, ok -> { });
                    loginPassField.setError("Ứng dụng này chỉ dành cho tài khoản sinh viên.");
                    return;
                }
                session = s;
                loginPass.setText("");
                startSession();
            }, message -> {
                go.setEnabled(true);
                loginPassField.setError(message);
            }, false);
        };
        go.addActionListener(e -> doLogin.run());
        loginPass.addActionListener(e -> doLogin.run());

        RoundedPanel card = new RoundedPanel(new GridBagLayout(), UiTheme.SP_3 + 8);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
        JLabel title = new JLabel("Chào mừng trở lại");
        title.setFont(UiTheme.FONT_TITLE);
        title.setForeground(UiTheme.TEXT_PRIMARY);
        c.gridy = 0; c.insets = new Insets(0, 0, 4, 0); card.add(title, c);
        c.gridy = 1; c.insets = new Insets(0, 0, UiTheme.SP_3, 0);
        card.add(UiTheme.caption("Đăng nhập bằng tài khoản sinh viên của bạn"), c);
        c.gridy = 2; c.insets = new Insets(0, 0, UiTheme.SP_2, 0); card.add(loginUserField, c);
        c.gridy = 3; card.add(loginPassField, c);
        c.gridy = 4; c.insets = new Insets(UiTheme.SP_1, 0, 0, 0); card.add(go, c);

        JPanel right = new JPanel(new GridBagLayout());
        right.setBackground(UiTheme.BG_APP);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(card, BorderLayout.CENTER);
        holder.setPreferredSize(new Dimension(400, 380));
        right.add(holder);
        page.add(right);
        return page;
    }

    // ---------------------------------------------------------------- khung sau đăng nhập
    private JPanel mainPage() {
        content.setBackground(UiTheme.BG_APP);
        content.add(overviewPage(), P_OVERVIEW);
        content.add(scrollPage(registerPage()), P_REGISTER);
        content.add(outlinePage(), P_OUTLINE);

        nav = new SideNav("Thực tập SV", "Cổng sinh viên", List.of(P_OVERVIEW, P_REGISTER, P_OUTLINE), this::showPage);
        accountLabel.setFont(UiTheme.FONT_BOLD);
        accountLabel.setForeground(Color.WHITE);
        JButton out = UiTheme.styleSecondaryButton(new JButton("Đăng xuất"));
        out.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        out.addActionListener(e -> logout());
        nav.addFooter(accountLabel);
        nav.addFooter((JComponent) Box.createVerticalStrut(UiTheme.SP_1));
        nav.addFooter(out);
        nav.select(P_OVERVIEW, false);

        JPanel page = new JPanel(new BorderLayout());
        page.add(nav, BorderLayout.WEST);
        page.add(content, BorderLayout.CENTER);
        return page;
    }

    private void showPage(String name) {
        contentLayout.show(content, name);
        if (P_REGISTER.equals(name)) loadRegistration();
        if (P_OUTLINE.equals(name)) loadVersions();
    }

    private static JScrollPane scrollPage(JComponent view) {
        JScrollPane s = new JScrollPane(view);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.getViewport().setBackground(UiTheme.BG_APP);
        s.getVerticalScrollBar().setUnitIncrement(16);
        return s;
    }

    private static JPanel pageShell() {
        JPanel p = new JPanel(new BorderLayout(0, UiTheme.SP_2));
        p.setBackground(UiTheme.BG_APP);
        p.setBorder(BorderFactory.createEmptyBorder(UiTheme.SP_3, UiTheme.SP_3, UiTheme.SP_2, UiTheme.SP_3));
        return p;
    }

    private static JPanel pageHeader(String title, String caption, JComponent... actions) {
        JPanel h = new JPanel(new BorderLayout(UiTheme.SP_2, 0));
        h.setOpaque(false);
        JPanel text = new JPanel(new GridLayout(0, 1, 0, 2));
        text.setOpaque(false);
        JLabel t = new JLabel(title);
        t.setFont(UiTheme.FONT_TITLE);
        t.setForeground(UiTheme.TEXT_PRIMARY);
        text.add(t);
        text.add(UiTheme.caption(caption));
        h.add(text, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, UiTheme.SP_1, 0));
        right.setOpaque(false);
        for (JComponent a : actions) right.add(a);
        h.add(right, BorderLayout.EAST);
        return h;
    }

    // ---------------------------------------------------------------- B. tổng quan
    private JPanel overviewPage() {
        JPanel p = pageShell();

        greeting.setFont(UiTheme.FONT_TITLE);
        greeting.setForeground(UiTheme.TEXT_PRIMARY);
        JButton refresh = UiTheme.styleSecondaryButton(new JButton("Làm mới"));
        refresh.addActionListener(e -> refreshCases(false));
        UiTheme.styleSecondaryButton(bellButton);
        bellButton.addActionListener(e -> openStudentNotifications());

        RoundedPanel hello = new RoundedPanel(new BorderLayout(0, UiTheme.SP_1), UiTheme.SP_2);
        JPanel helloText = new JPanel(new GridLayout(0, 1, 0, 4));
        helloText.setOpaque(false);
        helloText.add(greeting);
        helloText.add(UiTheme.caption("Theo dõi tiến độ hồ sơ thực tập của bạn tại đây."));
        hello.add(helloText, BorderLayout.CENTER);
        JPanel helloActions = new JPanel(new FlowLayout(FlowLayout.LEFT, UiTheme.SP_1, 0));
        helloActions.setOpaque(false);
        helloActions.add(refresh);
        helloActions.add(bellButton);
        hello.add(helloActions, BorderLayout.SOUTH);

        RoundedPanel current = new RoundedPanel(new BorderLayout(0, UiTheme.SP_1), UiTheme.SP_2);
        JLabel capCurrent = new JLabel("BƯỚC HIỆN TẠI");
        capCurrent.setFont(UiTheme.FONT_CAPTION);
        capCurrent.setForeground(UiTheme.TEXT_MUTED);
        stageBadgeHost.setOpaque(false);
        stageHint.setFont(UiTheme.FONT_SMALL);
        stageHint.setForeground(UiTheme.TEXT_SECONDARY);
        JPanel currentBody = new JPanel(new GridLayout(0, 1, 0, 6));
        currentBody.setOpaque(false);
        currentBody.add(stageBadgeHost);
        currentBody.add(stageHint);
        current.add(capCurrent, BorderLayout.NORTH);
        current.add(currentBody, BorderLayout.CENTER);
        setStageBadge("Chưa có hồ sơ", Tone.NEUTRAL);

        JPanel top = new JPanel(new GridBagLayout());
        top.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH; g.weighty = 1;
        g.gridx = 0; g.weightx = 1.6; g.insets = new Insets(0, 0, 0, UiTheme.SP_2); top.add(hello, g);
        g.gridx = 1; g.weightx = 1.0; g.insets = new Insets(0, 0, 0, 0); top.add(current, g);

        RoundedPanel steps = new RoundedPanel(new BorderLayout(0, UiTheme.SP_1), UiTheme.SP_2);
        JLabel stepsTitle = new JLabel("Tiến trình hồ sơ");
        stepsTitle.setFont(UiTheme.FONT_SUBTITLE);
        stepsTitle.setForeground(UiTheme.TEXT_PRIMARY);
        steps.add(stepsTitle, BorderLayout.NORTH);
        steps.add(progress, BorderLayout.CENTER);

        JPanel upper = new JPanel(new BorderLayout(0, UiTheme.SP_2));
        upper.setOpaque(false);
        upper.add(top, BorderLayout.NORTH);
        upper.add(steps, BorderLayout.CENTER);

        UiTheme.styleTable(caseTable, 3);
        caseTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane tableScroll = new JScrollPane(caseTable);
        UiTheme.styleScroll(tableScroll);
        RoundedPanel list = new RoundedPanel(new BorderLayout(0, UiTheme.SP_1), UiTheme.SP_2);
        JPanel listHead = new JPanel(new BorderLayout());
        listHead.setOpaque(false);
        JLabel listTitle = new JLabel("Hồ sơ của bạn");
        listTitle.setFont(UiTheme.FONT_SUBTITLE);
        listTitle.setForeground(UiTheme.TEXT_PRIMARY);
        listHead.add(listTitle, BorderLayout.WEST);
        listHead.add(emptyCases, BorderLayout.EAST);
        list.add(listHead, BorderLayout.NORTH);
        list.add(tableScroll, BorderLayout.CENTER);

        p.add(upper, BorderLayout.NORTH);
        p.add(list, BorderLayout.CENTER);
        return p;
    }

    private void setStageBadge(String text, Tone tone) {
        stageBadgeHost.removeAll();
        PillBadge b = new PillBadge(text, tone);
        b.setFont(b.getFont().deriveFont(Font.BOLD, 14f));
        stageBadgeHost.add(b);
        stageBadgeHost.revalidate();
        stageBadgeHost.repaint();
    }

    // ---------------------------------------------------------------- C. đăng ký đợt
    private JPanel registerPage() {
        JPanel p = pageShell();
        JButton back = UiTheme.styleSecondaryButton(new JButton("\u2190 Quay lại"));
        back.addActionListener(e -> nav.select(P_OVERVIEW, true));
        p.add(pageHeader("Đăng ký đợt thực tập", "Chọn đợt đang mở, đơn vị và mô tả công việc dự kiến.", back), BorderLayout.NORTH);

        notice.setBackground(Tone.WARNING.bg);
        notice.setBorder(new vn.quanlythuctap.client.ui.RoundedBorder(new Color(253, 230, 138), 1, 10,
                new Insets(UiTheme.SP_1 + 4, UiTheme.SP_2, UiTheme.SP_1 + 4, UiTheme.SP_2)));
        noticeText.setFont(UiTheme.FONT_BODY);
        noticeText.setForeground(Tone.WARNING.fg);
        noticeText.setIcon(Icons.warning(22, UiTheme.WARNING));
        noticeText.setIconTextGap(12);
        notice.add(noticeText, BorderLayout.CENTER);
        notice.setVisible(false);

        UiTheme.styleCombo(rounds);
        UiTheme.styleCombo(orgs);
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        positionField = new LabeledField("Vị trí dự kiến", position);
        externalOrgField = new LabeledField("Nơi thực tập tự liên hệ (tên & địa chỉ, nếu thực tập chỗ khác)", externalOrg);
        JScrollPane descScroll = new JScrollPane(description);
        descScroll.setPreferredSize(new Dimension(300, 110));

        RoundedPanel card = new RoundedPanel(new GridBagLayout(), UiTheme.SP_3);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 1; c.anchor = GridBagConstraints.NORTHWEST;
        c.insets = new Insets(0, 0, UiTheme.SP_2, UiTheme.SP_3);
        c.gridx = 0; c.gridy = 0; card.add(new LabeledField("Đợt thực tập", rounds), c);
        c.gridx = 1; c.insets = new Insets(0, 0, UiTheme.SP_2, 0); card.add(new LabeledField("Đơn vị thực tập", orgs), c);
        c.gridx = 0; c.gridy = 1; c.insets = new Insets(0, 0, UiTheme.SP_2, UiTheme.SP_3); card.add(positionField, c);
        c.gridx = 1; c.insets = new Insets(0, 0, UiTheme.SP_2, 0); card.add(externalOrgField, c);
        c.gridx = 0; c.gridy = 2; c.gridwidth = 2; c.insets = new Insets(0, 0, UiTheme.SP_2, 0);
        card.add(new LabeledField("Mô tả công việc", descScroll), c);
        c.gridy = 3; c.insets = new Insets(0, 0, UiTheme.SP_2, 0);
        card.add(hint("Chọn đơn vị trường đang hợp tác, hoặc chọn “Tự liên hệ nơi khác” và ghi tên/địa chỉ để Khoa xem xét tiếp nhận."), c);
        UiTheme.stylePrimaryButton(sendButton);
        sendButton.setFont(UiTheme.FONT_BOLD.deriveFont(14f));
        sendButton.addActionListener(e -> submitDossier());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setOpaque(false);
        actions.add(sendButton);
        c.gridy = 4; c.insets = new Insets(0, 0, 0, 0); card.add(actions, c);

        rounds.addActionListener(e -> updateRegisterState());
        orgs.addActionListener(e -> updateRegisterState());
        JPanel body = new JPanel(new BorderLayout(0, UiTheme.SP_2));
        body.setOpaque(false);
        body.add(notice, BorderLayout.NORTH);
        body.add(card, BorderLayout.CENTER);
        p.add(body, BorderLayout.CENTER);
        return p;
    }

    private void updateRegisterState() {
        Round r = (Round) rounds.getSelectedItem();
        Organisation o = (Organisation) orgs.getSelectedItem();
        if (externalOrgField != null) externalOrgField.setVisible(o != null && o.id() == 0);
        boolean roundOk = r != null && "DAT".equals(r.eligibility());
        String message = null;
        if (!submissionAllowed) message = submissionReason;
        else if (rounds.getItemCount() == 0) message = "Hiện chưa có đợt đăng ký nào đang mở.";
        else if (!roundOk) message = "Bạn chưa đủ điều kiện đăng ký đợt này.";
        notice.setVisible(message != null);
        noticeText.setText("<html><body style='width:560px'>" + (message == null ? "" : escape(message)) + "</body></html>");
        sendButton.setVisible(message == null);
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ---------------------------------------------------------------- D. đề cương
    private JPanel outlinePage() {
        JPanel p = pageShell();
        JButton load = UiTheme.styleSecondaryButton(new JButton("Tải phiên bản"));
        JButton create = UiTheme.styleSecondaryButton(new JButton("Lập đề cương mới"));
        UiTheme.stylePrimaryButton(btnSubmitSign);
        UiTheme.stylePrimaryButton(btnSign);
        load.addActionListener(e -> loadVersions());
        create.addActionListener(e -> createOutline());
        btnSubmitSign.addActionListener(e -> docAct("DOC_SUBMIT"));
        btnSign.addActionListener(e -> docAct("DOC_SIGN"));
        btnSubmitSign.setVisible(false);
        btnSign.setVisible(false);

        UiTheme.styleCombo(dossierPick);
        JPanel pick = new JPanel(new FlowLayout(FlowLayout.LEFT, UiTheme.SP_1, 0));
        pick.setOpaque(false);
        pick.add(UiTheme.caption("Hồ sơ"));
        pick.add(dossierPick);

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JButton back = UiTheme.styleSecondaryButton(new JButton("\u2190 Quay lại"));
        back.addActionListener(e -> nav.select(P_OVERVIEW, true));
        head.add(pageHeader("Đề cương thực tập", "Đề cương cần 3 chữ ký: Sinh viên, CTSV và Người hướng dẫn.",
                back, load, create), BorderLayout.NORTH);
        head.add(pick, BorderLayout.SOUTH);

        JPanel sigRow = new JPanel(new GridLayout(1, 3, UiTheme.SP_2, 0));
        sigRow.setOpaque(false);
        for (SignatureCard s : signatureCards) sigRow.add(s);

        UiTheme.styleTable(versionTable, 2);
        versionTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        versionTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateOutlineState();
        });
        JScrollPane tableScroll = new JScrollPane(versionTable);
        UiTheme.styleScroll(tableScroll);
        RoundedPanel table = new RoundedPanel(new BorderLayout(0, UiTheme.SP_1), UiTheme.SP_2);
        JPanel tableHead = new JPanel(new BorderLayout());
        tableHead.setOpaque(false);
        JLabel tt = new JLabel("Các phiên bản đề cương");
        tt.setFont(UiTheme.FONT_SUBTITLE);
        tt.setForeground(UiTheme.TEXT_PRIMARY);
        JPanel signActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, UiTheme.SP_1, 0));
        signActions.setOpaque(false);
        signActions.add(btnSubmitSign);
        signActions.add(btnSign);
        tableHead.add(tt, BorderLayout.WEST);
        tableHead.add(signActions, BorderLayout.EAST);
        table.add(tableHead, BorderLayout.NORTH);
        table.add(tableScroll, BorderLayout.CENTER);

        JPanel upper = new JPanel(new BorderLayout(0, UiTheme.SP_2));
        upper.setOpaque(false);
        upper.add(head, BorderLayout.NORTH);
        upper.add(sigRow, BorderLayout.CENTER);
        p.add(upper, BorderLayout.NORTH);
        p.add(table, BorderLayout.CENTER);
        return p;
    }

    /** Ẩn nút không hợp lệ với phiên bản đang chọn; cập nhật 3 thẻ chữ ký. */
    private void updateOutlineState() {
        int row = versionTable.getSelectedRow();
        Version v = row < 0 || row >= versions.size() ? null : versions.get(versionTable.convertRowIndexToModel(row));
        boolean mySigned = false;
        for (SignatureCard s : signatureCards) s.setSigned(null);
        if (v != null && v.signatures() != null) {
            for (Signature sig : v.signatures()) {
                String role = sig.role() == null ? "" : sig.role().toUpperCase();
                int idx = role.contains("SINH_VIEN") ? 0 : role.contains("CTSV") ? 1 : role.contains("HUONG_DAN") ? 2 : -1;
                if (idx >= 0) signatureCards[idx].setSigned(sig);
                if (idx == 0 && session != null && sig.accountId() == session.accountId()) mySigned = true;
            }
        }
        btnSubmitSign.setVisible(v != null && "NHAP".equals(v.status()));
        btnSign.setVisible(v != null && "CHO_KY".equals(v.status()) && !mySigned);
    }

    /** Thẻ chữ ký: dấu tick xanh khi đã ký. */
    private static final class SignatureCard extends RoundedPanel {
        private final JLabel state = new JLabel("Chưa ký");
        private final JLabel icon = new JLabel(Icons.tick(22, UiTheme.BORDER_INPUT));

        SignatureCard(String role) {
            super(new BorderLayout(UiTheme.SP_1 + 4, 0), UiTheme.SP_2 - 4);
            JLabel title = new JLabel(role);
            title.setFont(UiTheme.FONT_BOLD);
            title.setForeground(UiTheme.TEXT_PRIMARY);
            state.setFont(UiTheme.FONT_SMALL);
            state.setForeground(UiTheme.TEXT_MUTED);
            JPanel text = new JPanel(new GridLayout(0, 1, 0, 2));
            text.setOpaque(false);
            text.add(title);
            text.add(state);
            add(icon, BorderLayout.WEST);
            add(text, BorderLayout.CENTER);
        }

        void setSigned(Signature sig) {
            boolean signed = sig != null;
            icon.setIcon(signed ? Icons.checkCircle(24, UiTheme.SUCCESS) : Icons.tick(24, UiTheme.BORDER_INPUT));
            state.setText(signed ? "Đã ký" + (sig.name() == null ? "" : " · " + sig.name()) : "Chưa ký");
            state.setForeground(signed ? Tone.SUCCESS.fg : UiTheme.TEXT_MUTED);
        }
    }

    // ---------------------------------------------------------------- phiên làm việc
    private void startSession() {
        greeting.setText("Xin chào, " + session.name());
        accountLabel.setText(session.name());
        pages.show(root, "main");
        nav.select(P_OVERVIEW, true);
        refreshCases(false);
        poller.start();
    }

    private void logout() {
        poller.stop();
        Session s = session;
        session = null;
        caseModel.setRowCount(0);
        versionModel.setRowCount(0);
        versions.clear();
        updateOutlineState();
        submissionAllowed = true;
        loginUserField.clearError();
        loginPassField.clearError();
        pages.show(root, "login");
        if (s != null) async(() -> { remote.logout(s.token()); return true; }, ok -> { }, null, true);
    }

    private void exit() {
        poller.stop();
        if (session != null) {
            try { remote.logout(session.token()); } catch (Exception ignored) { }
        }
        socket.close();
        frame.dispose();
        System.exit(0);
    }

    // ---------------------------------------------------------------- nghiệp vụ
    /** Tải danh sách hồ sơ + giai đoạn hiện tại (WF_CASES). quiet = true khi chạy nền. */
    private void refreshCases(boolean quiet) {
        if (session == null) return;
        String token = session.token();
        async(() -> socket.send("WF_CASES", token, null).payload(), cases -> {
            caseModel.setRowCount(0);
            List<Long> ids = new ArrayList<>();
            String lastStatus = "", lastStage = "";
            for (JsonNode n : cases) {
                JsonNode d = n.path("dossier");
                String stage = n.path("process").path("values").path("stage").asText("");
                String status = d.path("status").asText("");
                caseModel.addRow(new Object[]{
                        "#" + d.path("id").asLong(), d.path("roundName").asText(""),
                        d.path("organisationName").asText(""), stageLabel(stage, status)});
                ids.add(d.path("id").asLong());
                lastStatus = status;
                lastStage = stage;
            }
            emptyCases.setVisible(ids.isEmpty());
            Object keep = dossierPick.getSelectedItem();
            dossierPick.removeAllItems();
            ids.forEach(dossierPick::addItem);
            if (keep != null && ids.contains(keep)) dossierPick.setSelectedItem(keep);
            if (ids.isEmpty()) {
                progress.setCurrent(0);
                setStageBadge("Chưa có hồ sơ", Tone.NEUTRAL);
                stageHint.setText("<html><body style='width:240px'>" + escape(STEP_HINTS[0]) + "</body></html>");
            } else {
                int step = lifecycleStep(lastStatus, lastStage);
                progress.setCurrent(step);
                String label = stageLabel(lastStage, lastStatus);
                setStageBadge(label, UiTheme.toneOf(label));
                String hint = STEP_HINTS[Math.min(step, STEP_HINTS.length - 1)];
                stageHint.setText("<html><body style='width:240px'>" + escape(hint) + "</body></html>");
            }
            statusBar.touch();
            refreshStudentNotifications();
        }, null, quiet);
    }

    private void refreshStudentNotifications() {
        if (session == null) return;
        String token = session.token();
        async(() -> socket.send("NOTIFICATIONS_LIST", token, null).payload(), res -> {
            int unread = res.path("unreadCount").asInt(0);
            bellButton.setText("Thông báo (" + unread + ")");
            bellButton.setForeground(unread > 0 ? UiTheme.WARNING : UiTheme.TEXT_PRIMARY);
        }, null, true);
    }

    private void openStudentNotifications() {
        if (session == null) return;
        String token = session.token();
        async(() -> socket.send("NOTIFICATIONS_LIST", token, null).payload(), res -> {
            var items = new ArrayList<UiDialog.NotificationItem>();
            for (JsonNode item : res.path("items")) {
                String rawTime = item.path("createdAt").asText("");
                String niceTime = rawTime;
                try {
                    var dt = java.time.LocalDateTime.parse(rawTime.length() > 19 ? rawTime.substring(0, 19) : rawTime);
                    niceTime = dt.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
                } catch (Exception ignored) {}
                items.add(new UiDialog.NotificationItem(
                        item.path("title").asText(),
                        item.path("message").asText(),
                        niceTime,
                        item.path("read").asBoolean()));
            }
            UiDialog.notifications(frame, "Thông báo tiến độ hồ sơ", items);
            if (res.path("unreadCount").asInt(0) > 0) {
                async(() -> socket.send("NOTIFICATIONS_READ", token, Map.of()).payload(),
                        r -> refreshStudentNotifications());
            }
        });
    }

    private static String stageLabel(String stage, String status) {
        if (!stage.isBlank() && STAGES.containsKey(stage)) return STAGES.get(stage);
        if (STAGES.containsKey(status)) return STAGES.get(status);
        return stage.isBlank() ? status : stage;
    }

    /** Ánh xạ trạng thái hồ sơ sang 1 trong 8 bước hiển thị; chỉ phục vụ trình bày. */
    static int lifecycleStep(String status, String stage) {
        if ("DA_GHI_NHAN".equals(stage) || "DA_CONG_NHAN".equals(stage)) return LIFECYCLE.size();
        if (Set.of("CHO_PHO_KHOA", "CHO_TRUONG_KHOA", "CHO_PHO_KHOA_DIEU_CHINH", "CHO_TRUONG_KHOA_DIEU_CHINH")
                .contains(stage)) return 2;
        if (Set.of("GIAO_VU_VONG_1", "CHO_XAC_MINH", "CHO_PHO_PHONG_DAO_TAO", "CHO_PHO_PHONG_CTSV",
                "GIAO_VU_VONG_2", "CHO_BO_SUNG", "CHO_XU_LY_NGOAI_LE", "KHONG_DU_DIEU_KIEN").contains(stage)) return 1;
        if (Set.of("GIAO_VU_KIEM_TRA_CUOI_KY", "CHO_BO_SUNG_CUOI_KY", "CHO_PHO_KHOA_KET_QUA",
                "CHO_KHOA_PHE_DUYET_KET_QUA", "CHO_DAO_TAO_GHI_NHAN", "CHO_GHI_NHAN").contains(stage)) return 6;
        if ("HOAN_THANH".equals(status)) return LIFECYCLE.size();
        if ("DANG_THUC_TAP".equals(stage) || "CHO_DON_VI_XAC_NHAN".equals(stage) || "DANG_THUC_TAP".equals(status)) return 5;
        if (Set.of("CHO_TIEP_NHAN", "DA_TIEP_NHAN").contains(status)) return 4;
        if ("CHO_GOI_DON_VI".equals(status)) return 3;
        if ("CHO_DUYET".equals(status) || "CHO_BO_SUNG".equals(status)) return 1;
        return 0;
    }

    private void loadRegistration() {
        if (session == null) return;
        String token = session.token();
        async(() -> remote.rounds(token), list -> {
            rounds.removeAllItems();
            for (Round r : list) rounds.addItem(r);
            updateRegisterState();
        });
        async(() -> remote.organisations(token), list -> {
            orgs.removeAllItems();
            orgs.addItem(new Organisation(0, "Chưa có đơn vị / Tự liên hệ nơi khác"));
            for (Organisation o : list) orgs.addItem(o);
            updateRegisterState();
        });
        // Chỉ đọc để hiển thị lý do chưa đủ điều kiện; việc chặn nộp hồ sơ vẫn do Server quyết định.
        async(() -> socket.send("WF_STUDENT_SUBMISSION_CHECK", token, null).payload(), check -> {
            submissionAllowed = check.path("qualified").asBoolean(true);
            submissionReason = check.path("reason").asText("");
            updateRegisterState();
        }, null, true);
    }

    private void submitDossier() {
        Round r = (Round) rounds.getSelectedItem();
        Organisation o = (Organisation) orgs.getSelectedItem();
        positionField.clearError();
        if (r == null || o == null) { UiDialog.warn(frame, "Thiếu thông tin", "Hãy chọn đợt và đơn vị thực tập."); return; }
        if (!"DAT".equals(r.eligibility())) { updateRegisterState(); return; }
        if (position.getText().isBlank()) { positionField.setError("Hãy nhập vị trí thực tập."); return; }
        String token = session.token();
        String pos = position.getText().trim(), rawDesc = description.getText().trim();
        String ext = o.id() == 0 ? externalOrg.getText().trim() : "";
        String desc = ext.isEmpty() ? rawDesc : "[Đơn vị tự liên hệ: " + ext + "]" + (rawDesc.isEmpty() ? "" : "\n" + rawDesc);
        if (desc.length() > 4000) desc = desc.substring(0, 4000);
        String finalDesc = desc;
        async(() -> { remote.submit(token, r.id(), o.id(), pos, finalDesc); return true; }, ok -> {
            UiDialog.info(frame, "Đã nộp hồ sơ", "Đã nộp hồ sơ. Giáo vụ sẽ kiểm tra vòng 1.");
            position.setText("");
            externalOrg.setText("");
            description.setText("");
            refreshCases(false);
        });
    }

    private void loadVersions() {
        Long id = (Long) dossierPick.getSelectedItem();
        if (session == null || id == null) return;
        String token = session.token();
        async(() -> JSON.treeToValue(socket.send("DOC_VERSIONS", token, Map.of("dossierId", id)).payload(),
                Version[].class), list -> {
            versionModel.setRowCount(0);
            versions.clear();
            for (Version v : list) {
                if (!"DE_CUONG".equals(v.type())) continue;
                versions.add(v);
                versionModel.addRow(new Object[]{v.code(), v.revision(), stageLabel("", v.status()),
                        v.signatures() == null ? 0 : v.signatures().size()});
            }
            if (!versions.isEmpty()) versionTable.setRowSelectionInterval(versions.size() - 1, versions.size() - 1);
            updateOutlineState();
        });
    }

    private void createOutline() {
        Long id = (Long) dossierPick.getSelectedItem();
        if (id == null) { UiDialog.warn(frame, "Chưa có hồ sơ", "Chưa có hồ sơ nào để lập đề cương."); return; }
        JTextField title = new JTextField("Đề cương thực tập", 30);
        JTextArea objectives = new JTextArea(3, 30), body = new JTextArea(5, 30), expected = new JTextArea(3, 30);
        for (JTextArea a : List.of(objectives, body, expected)) { a.setLineWrap(true); a.setWrapStyleWord(true); }
        JPanel f = new JPanel(new GridLayout(0, 1, 0, UiTheme.SP_1));
        f.setOpaque(false);
        f.add(new LabeledField("Tiêu đề", title));
        f.add(new LabeledField("Mục tiêu", new JScrollPane(objectives)));
        f.add(new LabeledField("Nội dung", new JScrollPane(body)));
        f.add(new LabeledField("Kết quả dự kiến", new JScrollPane(expected)));
        if (!UiDialog.form(frame, "Lập đề cương", f, "Lập đề cương")) return;
        String token = session.token();
        Map<String, Object> draft = Map.of("type", "DE_CUONG", "title", title.getText().trim(),
                "objectives", objectives.getText().trim(), "content", body.getText().trim(),
                "expectedResults", expected.getText().trim(), "recipient", "");
        async(() -> socket.send("DOC_CREATE", token, Map.of("dossierId", id, "draft", draft)), r -> loadVersions());
    }

    /** DOC_SUBMIT (gửi ký) hoặc DOC_SIGN (ký) trên phiên bản đang chọn. */
    private void docAct(String action) {
        Long id = (Long) dossierPick.getSelectedItem();
        int row = versionTable.getSelectedRow();
        if (id == null || row < 0) { UiDialog.warn(frame, "Chưa chọn phiên bản", "Hãy chọn một phiên bản đề cương trong bảng."); return; }
        int revision = (Integer) versionModel.getValueAt(versionTable.convertRowIndexToModel(row), 1);
        String token = session.token();
        async(() -> socket.send(action, token,
                Map.of("dossierId", id, "type", "DE_CUONG", "revision", revision, "detail", "")), r -> loadVersions());
    }

    private static JLabel hint(String text) {
        JLabel l = UiTheme.caption("<html><body style='width:300px'>" + text + "</body></html>");
        l.setVerticalAlignment(SwingConstants.BOTTOM);
        return l;
    }

    // ---------------------------------------------------------------- tiện ích bất đồng bộ
    private <T> void async(Job<T> job, Consumer<T> ok) { async(job, ok, null, false); }

    /** Chạy lệnh socket ngoài luồng giao diện (SwingWorker); lỗi hiện hộp thoại hoặc gọi onError. */
    private <T> void async(Job<T> job, Consumer<T> ok, Consumer<String> onError, boolean quiet) {
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return job.run(); }
            @Override protected void done() {
                try {
                    ok.accept(get());
                } catch (ExecutionException e) {
                    Throwable c = e.getCause() == null ? e : e.getCause();
                    String message = c instanceof BusinessException ? c.getMessage() : "Lỗi kết nối: " + c.getMessage();
                    if (onError != null) onError.accept(message);
                    else if (quiet) statusBar.setMessage("Lỗi: " + c.getMessage());
                    else UiDialog.warn(frame, "Không thực hiện được", message);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }
}
