package vn.quanlythuctap.client;

import java.awt.*;
import java.awt.event.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import vn.quanlythuctap.api.DocumentTypes.*;
import vn.quanlythuctap.api.DocumentTypes.Event;
import vn.quanlythuctap.api.InternshipRemote.*;
import vn.quanlythuctap.api.socket.UnifiedDocumentClient;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.client.ui.BrandPanel;
import vn.quanlythuctap.client.ui.Icons;
import vn.quanlythuctap.client.ui.LabeledField;
import vn.quanlythuctap.client.ui.PillBadge;
import vn.quanlythuctap.client.ui.RoundedPanel;
import vn.quanlythuctap.client.ui.SwingErrorMessages;
import vn.quanlythuctap.client.ui.UiDialog;

/**
 * Synchronized Swing window for VB-01..03 (Giấy giới thiệu & Đề cương 3 chữ ký) over Unified Socket (9443).
 * Can be opened directly from the signed-in Client / 15-account bar via {@link #openForSession}
 * or launched standalone via {@link #main(String[])} (:client:vanbanRun).
 */
public final class DocumentClientMain extends JFrame {
    private final UnifiedDocumentClient socket;
    private final String endpoint;
    private final boolean embeddedSession;
    private final Runnable onChanged;
    private long pendingInitialDossierId;
    private Session session;
    private List<Version> versions = List.of();
    private List<Template> templates = List.of();

    private final JTextField username = new JTextField(18);
    private final JPasswordField password = new JPasswordField(18);
    private final JButton login = new JButton("Đăng nhập");
    private final JButton backBtn = new JButton("\u2190 Quay lại");
    private final JButton logout = new JButton("Đăng xuất");

    private final JButton refresh = new JButton("Làm mới");
    private final JButton create = new JButton("Tạo phiên bản");
    private final JButton submit = new JButton("Gửi ký");
    private final JButton sign = new JButton("Xác nhận ký");
    private final JButton checkAdmin = new JButton("Kiểm tra HC");
    private final JButton returnDoc = new JButton("Trả lại");
    private final JButton stamp = new JButton("Đóng dấu");
    private final JButton issue = new JButton("Phát hành");
    private final JButton receive = new JButton("Nhận lại");
    private final JButton print = new JButton("In văn bản");

    private final JComboBox<Dossier> dossiers = new JComboBox<>();
    private final JLabel winTitle = new JLabel("Văn bản & Ký duyệt");
    private final PillBadge roleBadge = new PillBadge("Sẵn sàng", vn.quanlythuctap.client.ui.UiTheme.Tone.INFO);
    private final JLabel status = new JLabel("Sẵn sàng");
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);

    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Mã văn bản", "Phiên bản", "Loại", "Tiêu đề", "Trạng thái", "Chữ ký", "Ngày phát", "Ngày nhận lại"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JTextArea details = new JTextArea();
    private boolean busy, loadingDossiers;

    /** Opens the Văn bản window reusing the active logged-in session and socket (no re-login needed). */
    public static DocumentClientMain openForSession(Session session, UnifiedSocketClient sharedSocket,
                                                    long initialDossierId, Runnable onChanged) {
        UiTheme.installGlobalDefaults();
        DocumentClientMain win = new DocumentClientMain(
                new UnifiedDocumentClient(sharedSocket),
                "Unified Socket 9443",
                true,
                session,
                initialDossierId,
                onChanged
        );
        win.setVisible(true);
        return win;
    }

    private DocumentClientMain(String host, int port) {
        this(new UnifiedDocumentClient(host, port), host + ":" + port, false, null, 0L, null);
    }

    private DocumentClientMain(UnifiedDocumentClient docClient, String endpoint, boolean embeddedSession,
                               Session initialSession, long initialDossierId, Runnable onChanged) {
        super(initialSession != null
                ? "Văn bản & Ký duyệt · " + initialSession.name()
                : "DAU · Văn bản và ký duyệt · Unified Socket");
        this.socket = docClient;
        this.endpoint = endpoint;
        this.embeddedSession = embeddedSession;
        this.onChanged = onChanged == null ? () -> {} : onChanged;
        this.pendingInitialDossierId = initialDossierId;

        UiTheme.installGlobalDefaults();
        getContentPane().setBackground(UiTheme.BG_APP);
        setLayout(new BorderLayout());
        setMinimumSize(new Dimension(1080, 700));
        setPreferredSize(new Dimension(1180, 740));

        if (embeddedSession) {
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        } else {
            setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
            addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent e) {
                    if (busy) return;
                    if (session == null) { socket.close(); dispose(); }
                    else work(() -> {
                        try { socket.logout(session.token()); } catch (Exception ignored) {} finally { socket.close(); }
                        return null;
                    }, ignored -> dispose());
                }
            });
        }

        // ---- Standalone Login Card (matches InternshipView DAU theme) ----
        var loginPanel = new JPanel(new GridLayout(1, 2));
        loginPanel.add(new BrandPanel("Văn bản & Ký duyệt", "Phát hành Giấy giới thiệu & Ký Đề cương thực tập (VB-01..03)"));
        var loginCard = new RoundedPanel(new GridBagLayout(), UiTheme.SP_3 + 6);
        UiTheme.styleInput(username);
        UiTheme.styleInput(password);
        UiTheme.stylePrimaryButton(login);
        login.setPreferredSize(new Dimension(280, 40));
        var lc = new GridBagConstraints();
        lc.gridx = 0; lc.weightx = 1; lc.fill = GridBagConstraints.HORIZONTAL;
        var heading = new JLabel("Đăng nhập phân hệ Văn bản");
        heading.setFont(UiTheme.FONT_TITLE);
        heading.setForeground(UiTheme.TEXT_PRIMARY);
        lc.gridy = 0; lc.insets = new Insets(0, 0, 4, 0); loginCard.add(heading, lc);
        lc.gridy = 1; lc.insets = new Insets(0, 0, UiTheme.SP_3, 0);
        loginCard.add(UiTheme.caption("Kết nối TCP/TLS · " + endpoint), lc);
        lc.gridy = 2; lc.insets = new Insets(0, 0, UiTheme.SP_2, 0);
        loginCard.add(new LabeledField("Tên đăng nhập", username), lc);
        lc.gridy = 3; lc.insets = new Insets(0, 0, UiTheme.SP_3, 0);
        loginCard.add(new LabeledField("Mật khẩu", password), lc);
        lc.gridy = 4; lc.insets = new Insets(0, 0, 0, 0);
        loginCard.add(login, lc);
        var rightWrap = new JPanel(new GridBagLayout());
        rightWrap.setBackground(UiTheme.BG_APP);
        var holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.setPreferredSize(new Dimension(390, 360));
        holder.add(loginCard, BorderLayout.CENTER);
        rightWrap.add(holder);
        loginPanel.add(rightWrap);
        body.add(loginPanel, "login");

        // ---- Main Synchronized DAU Documents Screen ----
        UiTheme.styleSecondaryButton(backBtn);
        UiTheme.styleSecondaryButton(logout);
        UiTheme.styleCombo(dossiers);
        UiTheme.styleSecondaryButton(refresh);
        UiTheme.stylePrimaryButton(create);
        UiTheme.stylePrimaryButton(submit);
        UiTheme.stylePrimaryButton(sign);
        UiTheme.stylePrimaryButton(checkAdmin);
        UiTheme.styleDangerButton(returnDoc);
        UiTheme.stylePrimaryButton(stamp);
        UiTheme.styleSuccessButton(issue);
        UiTheme.styleSecondaryButton(receive);
        UiTheme.styleSecondaryButton(print);

        backBtn.setVisible(embeddedSession);
        logout.setVisible(!embeddedSession);
        backBtn.addActionListener(e -> dispose());

        var header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(UiTheme.BG_HEADER);
        header.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        var titleBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        titleBox.setOpaque(false);
        if (embeddedSession) titleBox.add(backBtn);
        titleBox.add(new JLabel(Icons.logo(28)));
        winTitle.setFont(UiTheme.FONT_SUBTITLE);
        winTitle.setForeground(Color.WHITE);
        titleBox.add(winTitle);
        header.add(titleBox, BorderLayout.WEST);
        var badgeBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        badgeBox.setOpaque(false);
        badgeBox.add(roleBadge);
        if (!embeddedSession) badgeBox.add(logout);
        header.add(badgeBox, BorderLayout.EAST);

        dossiers.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list,
                        value instanceof Dossier d
                                ? "HS #" + d.id() + " · " + d.student() + " · " + d.round() + " [" + d.status() + "]"
                                : "Chưa có hồ sơ trong phạm vi",
                        index, selected, focus);
            }
        });

        var row1 = new JPanel(new BorderLayout(10, 0));
        row1.setBackground(UiTheme.BG_CARD);
        row1.setBorder(BorderFactory.createEmptyBorder(8, 14, 6, 14));
        var lblHs = new JLabel("Hồ sơ thực tập:");
        lblHs.setFont(UiTheme.FONT_BOLD);
        lblHs.setForeground(UiTheme.TEXT_PRIMARY);
        row1.add(lblHs, BorderLayout.WEST);
        row1.add(dossiers, BorderLayout.CENTER);
        row1.add(refresh, BorderLayout.EAST);

        var row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        row2.setBackground(UiTheme.BG_CARD);
        row2.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 1, 0, UiTheme.BORDER),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        for (JButton button : List.of(create, submit, sign, checkAdmin, stamp, issue, receive, returnDoc, print)) {
            row2.add(button);
        }

        var northWrap = new JPanel(new BorderLayout());
        northWrap.add(header, BorderLayout.NORTH);
        var toolWrap = new JPanel(new BorderLayout());
        toolWrap.add(row1, BorderLayout.NORTH);
        toolWrap.add(row2, BorderLayout.SOUTH);
        northWrap.add(toolWrap, BorderLayout.SOUTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        UiTheme.styleTable(table, 4);
        var tableScroll = new JScrollPane(table);
        UiTheme.styleScroll(tableScroll);
        var tableCard = new RoundedPanel(new BorderLayout(0, 6), UiTheme.SP_2);
        var tableHeading = new JLabel("Danh sách phiên bản văn bản (Giấy giới thiệu / Đề cương)");
        tableHeading.setFont(UiTheme.FONT_BOLD);
        tableHeading.setForeground(UiTheme.TEXT_PRIMARY);
        tableCard.add(tableHeading, BorderLayout.NORTH);
        tableCard.add(tableScroll, BorderLayout.CENTER);

        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setFont(UiTheme.FONT_BODY);
        details.setBackground(UiTheme.BG_CARD);
        details.setForeground(UiTheme.TEXT_PRIMARY);
        details.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        var detailScroll = new JScrollPane(details);
        UiTheme.styleScroll(detailScroll);
        var detailCard = new RoundedPanel(new BorderLayout(0, 6), UiTheme.SP_2);
        var detailHeading = new JLabel("Chi tiết nội dung, chữ ký xác nhận & SHA-256");
        detailHeading.setFont(UiTheme.FONT_BOLD);
        detailHeading.setForeground(UiTheme.TEXT_PRIMARY);
        detailCard.add(detailHeading, BorderLayout.NORTH);
        detailCard.add(detailScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableCard, detailCard);
        split.setResizeWeight(.42);
        split.setOpaque(false);
        split.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        var screen = new JPanel(new BorderLayout());
        screen.setBackground(UiTheme.BG_APP);
        screen.add(northWrap, BorderLayout.NORTH);
        screen.add(split, BorderLayout.CENTER);
        body.add(screen, "documents");
        add(body, BorderLayout.CENTER);

        status.setOpaque(true);
        status.setBackground(UiTheme.BG_CARD);
        status.setForeground(UiTheme.TEXT_SECONDARY);
        status.setFont(UiTheme.FONT_SMALL);
        status.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER),
                BorderFactory.createEmptyBorder(8, 16, 8, 16)));
        add(status, BorderLayout.SOUTH);

        login.addActionListener(e -> login());
        password.addActionListener(e -> login.doClick());
        logout.addActionListener(e -> work(() -> { socket.logout(session.token()); return null; }, value -> reset()));
        refresh.addActionListener(e -> loadDossiers());
        dossiers.addActionListener(e -> { if (!loadingDossiers) loadVersions(); });
        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showDetails(); });
        create.addActionListener(e -> createVersion());
        submit.addActionListener(e -> act("SUBMIT"));
        sign.addActionListener(e -> act("SIGN"));
        checkAdmin.addActionListener(e -> act("CHECK_ADMIN"));
        returnDoc.addActionListener(e -> act("RETURN"));
        stamp.addActionListener(e -> act("STAMP"));
        issue.addActionListener(e -> act("ISSUE"));
        receive.addActionListener(e -> act("RECEIVE"));
        print.addActionListener(e -> {
            JTextArea paper = new JTextArea(documentText(selected()));
            paper.setLineWrap(true);
            paper.setWrapStyleWord(true);
            work(() -> paper.print(), ignored -> status.setText("Đã gửi lệnh in văn bản."));
        });

        pack();
        setLocationRelativeTo(null);

        if (initialSession != null) {
            applySession(initialSession);
        } else {
            updateActions();
        }
    }

    private void applySession(Session value) {
        this.session = value;
        setTitle("Văn bản & Ký duyệt · " + session.name());
        winTitle.setText("Văn bản & Ký duyệt · " + session.name());
        roleBadge.setText(session.role());
        roleBadge.setTone(vn.quanlythuctap.client.ui.UiTheme.Tone.INFO);
        cards.show(body, "documents");
        updateRoleButtonVisibility();
        loadDossiers();
    }

    private void updateRoleButtonVisibility() {
        String r = session == null ? "" : session.role();
        boolean canCreate = "GIAO_VU".equals(r) || "SINH_VIEN".equals(r);
        boolean canSign = Set.of("SINH_VIEN", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV",
                "GIANG_VIEN_HUONG_DAN", "NGUOI_HUONG_DAN", "TRUONG_KHOA").contains(r);
        boolean isAdmin = "HANH_CHINH".equals(r);
        create.setVisible(canCreate);
        submit.setVisible(canCreate);
        sign.setVisible(canSign);
        checkAdmin.setVisible(isAdmin);
        stamp.setVisible(isAdmin);
        issue.setVisible(isAdmin);
        receive.setVisible(isAdmin);
        returnDoc.setVisible(isAdmin);
    }

    private void login() {
        String user = username.getText().trim();
        char[] secret = password.getPassword();
        password.setText("");
        work(() -> socket.login(user, secret), this::applySession);
    }

    private void reset() {
        if (embeddedSession) {
            dispose();
            return;
        }
        session = null;
        versions = List.of();
        templates = List.of();
        model.setRowCount(0);
        details.setText("");
        loadingDossiers = true;
        dossiers.removeAllItems();
        loadingDossiers = false;
        cards.show(body, "login");
        updateActions();
    }

    private record Loaded(Dossier[] dossiers, List<Template> templates) {}

    private void loadDossiers() {
        long oldId = pendingInitialDossierId > 0 ? pendingInitialDossierId : dossierId();
        pendingInitialDossierId = 0L;
        work(() -> new Loaded(socket.dossiers(session.token()), socket.templates(session.token())), loaded -> {
            templates = loaded.templates();
            loadingDossiers = true;
            dossiers.removeAllItems();
            for (Dossier d : loaded.dossiers()) dossiers.addItem(d);
            for (int i = 0; i < dossiers.getItemCount(); i++) {
                if (dossiers.getItemAt(i).id() == oldId) {
                    dossiers.setSelectedIndex(i);
                    break;
                }
            }
            loadingDossiers = false;
            loadVersions();
        });
    }

    private long dossierId() { return dossiers.getSelectedItem() instanceof Dossier d ? d.id() : 0; }

    private void loadVersions() {
        long id = dossierId();
        if (id == 0) {
            versions = List.of();
            renderVersions();
            status.setText("Chưa có hồ sơ trong phạm vi quyền.");
            return;
        }
        work(() -> socket.versions(session.token(), id), rows -> {
            versions = rows;
            renderVersions();
            status.setText("Đã tải " + rows.size() + " phiên bản văn bản của hồ sơ #" + id + ".");
        });
    }

    private void renderVersions() {
        model.setRowCount(0);
        for (Version v : versions) {
            model.addRow(new Object[]{
                    v.code(), "v" + v.revision(), v.type(), v.title(), v.status(),
                    v.signatures().size() + "/" + (v.type().equals("DE_CUONG") ? 3 : 1),
                    v.issuedAt() == null ? "" : v.issuedAt(),
                    v.returnedAt() == null ? "" : v.returnedAt()
            });
        }
        if (!versions.isEmpty()) {
            int row = table.convertRowIndexToView(versions.size() - 1);
            table.setRowSelectionInterval(row, row);
        }
        showDetails();
    }

    private Version selected() {
        int row = table.getSelectedRow();
        return row < 0 ? null : versions.get(table.convertRowIndexToModel(row));
    }

    private static String documentText(Version v) {
        if (v == null) return "Chọn một phiên bản văn bản ở bảng phía trên để xem chi tiết nội dung và chữ ký.";
        StringBuilder b = new StringBuilder(v.title()).append("\n").append(v.code()).append(" / v").append(v.revision())
                .append("\nTrạng thái: ").append(v.status()).append("\nNơi nhận: ").append(v.recipient())
                .append("\n\nMỤC TIÊU\n").append(v.objectives()).append("\n\nNỘI DUNG\n").append(v.content())
                .append("\n\nKẾT QUẢ DỰ KIẾN\n").append(v.expectedResults())
                .append("\n\nXÁC NHẬN BẰNG TÀI KHOẢN\n");
        for (Signature s : v.signatures()) {
            b.append("• ").append(s.role()).append(": ").append(s.name()).append(" (#").append(s.accountId()).append(") · ").append(s.signedAt()).append("\n");
        }
        b.append("\nĐóng dấu: ").append(v.stampedAt()).append(" · tài khoản #").append(v.stampedBy())
                .append("\nNgày phát: ").append(v.issuedAt()).append("\nNgày nhận lại: ").append(v.returnedAt())
                .append("\nSHA-256 nội dung: ").append(v.contentHash()).append("\n\nLỊCH SỬ XỬ LÝ\n");
        for (Event event : v.history()) {
            b.append("• ").append(event.at()).append(" · ").append(event.name()).append(" · ").append(event.action()).append("\n");
        }
        return b.toString().replace("null", "Chưa ghi nhận");
    }

    private void showDetails() {
        details.setText(documentText(selected()));
        details.setCaretPosition(0);
        updateActions();
    }

    private boolean clerical() { return session != null && "GIAO_VU".equals(session.role()); }
    private boolean adminOffice() { return session != null && "HANH_CHINH".equals(session.role()); }

    private void updateActions() {
        boolean ready = session != null && !busy;
        Version v = selected();
        login.setEnabled(!busy);
        logout.setEnabled(ready);
        refresh.setEnabled(ready);
        dossiers.setEnabled(ready);
        create.setEnabled(ready && dossierId() > 0 && (clerical() || session.student()));
        boolean latest = v != null && versions.stream().noneMatch(row -> row.type().equals(v.type()) && row.revision() > v.revision());
        boolean outline = v != null && v.type().equals("DE_CUONG");
        submit.setEnabled(ready && latest && v.status().equals("NHAP") && (outline ? session.student() : clerical()));
        String signingRole = session == null ? "" : switch (session.role()) {
            case "SINH_VIEN" -> "SINH_VIEN";
            case "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV" -> "CTSV";
            case "GIANG_VIEN_HUONG_DAN", "NGUOI_HUONG_DAN" -> "NGUOI_HUONG_DAN";
            case "TRUONG_KHOA" -> "TRUONG_KHOA";
            default -> "";
        };
        boolean roleCanSignType = outline ? !signingRole.equals("TRUONG_KHOA") : signingRole.equals("TRUONG_KHOA");
        sign.setEnabled(ready && latest && v.status().equals("CHO_KY") && !signingRole.isEmpty()
                && roleCanSignType && v.signatures().stream().noneMatch(s -> s.role().equals(signingRole)));
        boolean adminChecked = v != null && v.history().stream().anyMatch(e -> "CHECK_ADMIN".equals(e.action()));
        checkAdmin.setEnabled(ready && latest && !outline && adminOffice() && v.status().equals("DA_KY") && !adminChecked);
        returnDoc.setEnabled(ready && latest && !outline && adminOffice() && List.of("CHO_KY", "DA_KY").contains(v.status()));
        stamp.setEnabled(ready && latest && !outline && adminOffice() && v.status().equals("DA_KY") && adminChecked);
        issue.setEnabled(ready && latest && !outline && adminOffice() && v.status().equals("DA_DONG_DAU"));
        receive.setEnabled(ready && v != null && !outline && adminOffice() && v.status().equals("DA_PHAT_HANH") && v.returnedAt() == null);
        print.setEnabled(ready && v != null);
    }

    private void createVersion() {
        List<Template> available = templates.stream()
                .filter(t -> session.student() ? t.type().equals("DE_CUONG") : t.type().equals("GIAY_GIOI_THIEU"))
                .toList();
        if (available.isEmpty()) return;
        Template template = available.get(0);
        Version previous = selected();
        JTextField title = new JTextField(template.title());
        String defaultRecipient = dossiers.getSelectedItem() instanceof Dossier d && d.organisation() != null && !d.organisation().isBlank()
                ? d.organisation() : "Đơn vị thực tập";
        JTextField recipient = new JTextField(defaultRecipient);
        String defaultContent = (template.content() == null || template.content().isBlank())
                ? "Kính đề nghị Quý đơn vị tiếp nhận sinh viên đến thực tập theo kế hoạch của Nhà trường."
                : template.content();
        JTextArea objectives = area(template.objectives(), 3), content = area(defaultContent, 7), results = area(template.expectedResults(), 3);
        UiTheme.styleInput(title);
        UiTheme.styleInput(recipient);

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        var hint = UiTheme.caption(template.name() + " · Tạo phiên bản mới, chữ ký sẽ được thực hiện lại.");
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(hint);
        form.add(Box.createVerticalStrut(8));
        if (previous != null && previous.type().equals(template.type())) {
            JButton copy = new JButton("Sao chép nội dung phiên bản đang chọn");
            UiTheme.styleSecondaryButton(copy);
            copy.setAlignmentX(Component.LEFT_ALIGNMENT);
            copy.addActionListener(e -> {
                title.setText(previous.title());
                recipient.setText(previous.recipient());
                objectives.setText(previous.objectives());
                content.setText(previous.content());
                results.setText(previous.expectedResults());
            });
            form.add(copy);
            form.add(Box.createVerticalStrut(8));
        }
        form.add(new LabeledField("Tiêu đề", title));
        form.add(Box.createVerticalStrut(8));
        if (template.type().equals("DE_CUONG")) {
            form.add(new LabeledField("Mục tiêu", new JScrollPane(objectives)));
            form.add(Box.createVerticalStrut(8));
        }
        form.add(new LabeledField("Nội dung", new JScrollPane(content)));
        form.add(Box.createVerticalStrut(8));
        if (template.type().equals("DE_CUONG")) {
            form.add(new LabeledField("Kết quả dự kiến", new JScrollPane(results)));
        } else {
            form.add(new LabeledField("Nơi nhận (bắt buộc)", recipient));
        }
        JScrollPane scroll = new JScrollPane(form);
        scroll.setBorder(null);
        scroll.setPreferredSize(new Dimension(600, 480));
        if (!UiDialog.form(this, "Tạo phiên bản " + template.type(), scroll, "Tạo phiên bản")) return;
        Draft draft = new Draft(template.type(), title.getText(), objectives.getText(), content.getText(), results.getText(), recipient.getText());
        long id = dossierId();
        work(() -> socket.create(session.token(), id, draft), ignored -> {
            loadVersions();
            onChanged.run();
        });
    }

    private static JTextArea area(String text, int rows) {
        JTextArea area = new JTextArea(text, rows, 46);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(UiTheme.FONT_BODY);
        return area;
    }

    private void act(String action) {
        Version v = selected();
        if (v == null) return;
        String detail = "";
        if (action.equals("RECEIVE")) {
            var returnedDate = new vn.quanlythuctap.client.ui.DatePickerField(LocalDate.now());
            if (!UiDialog.form(this, "Ghi nhận ngày nhận lại", new LabeledField("Ngày nhận lại bản gốc", returnedDate), "Xác nhận")) return;
            detail = returnedDate.getIsoDate();
            if (detail.isBlank()) {
                UiDialog.warn(this, "Thiếu ngày", "Hãy chọn ngày nhận lại từ lịch.");
                return;
            }
        } else if (action.equals("CHECK_ADMIN")) {
            String[][] items = {
                    {"THAM_QUYEN", "Đúng thẩm quyền ký (Trưởng khoa)"},
                    {"THE_THUC", "Đúng thể thức văn bản"},
                    {"SO_VAN_BAN", "Đã cấp số văn bản"},
                    {"PHU_LUC", "Đầy đủ phụ lục kèm theo"},
                    {"DANH_SACH", "Khớp danh sách sinh viên"},
                    {"HIEU_LUC", "Quyết định phê duyệt còn hiệu lực"}
            };
            JPanel panel = new JPanel(new GridLayout(0, 1, 6, 6));
            panel.setOpaque(false);
            JCheckBox[] boxes = new JCheckBox[items.length];
            for (int i = 0; i < items.length; i++) {
                boxes[i] = new JCheckBox(items[i][1] + " (" + items[i][0] + ")", true);
                boxes[i].setOpaque(false);
                boxes[i].setFont(UiTheme.FONT_BODY);
                panel.add(boxes[i]);
            }
            if (!UiDialog.form(this, "Checklist kiểm tra hành chính (đủ 6 mục)", panel, "Xác nhận kiểm tra")) return;
            var checked = new java.util.ArrayList<String>();
            for (int i = 0; i < items.length; i++) if (boxes[i].isSelected()) checked.add(items[i][0]);
            detail = String.join(",", checked);
        } else if (action.equals("RETURN")) {
            JTextArea reasonArea = area("", 4);
            if (!UiDialog.form(this, "Trả lại văn bản", new LabeledField("Lý do trả lại văn bản", new JScrollPane(reasonArea)), "Xác nhận trả lại")) return;
            detail = reasonArea.getText().trim();
            if (detail.isBlank()) {
                UiDialog.warn(this, "Thiếu lý do", "Cần nhập lý do trả lại văn bản.");
                return;
            }
        } else {
            String label = switch (action) {
                case "SUBMIT" -> "gửi ký";
                case "SIGN" -> "xác nhận ký";
                case "STAMP" -> "đóng dấu nhà trường";
                case "ISSUE" -> "phát hành chính thức";
                default -> action;
            };
            if (!UiDialog.confirm(this, "Xác nhận thao tác", "Xác nhận " + label + " cho " + v + "?", "Xác nhận", false)) return;
        }
        String finalDetail = detail;
        work(() -> socket.act(session.token(), v.dossierId(), v.type(), v.revision(), action, finalDetail), ignored -> {
            loadVersions();
            onChanged.run();
        });
    }

    private <T> void work(Callable<T> task, Consumer<T> success) {
        if (busy) return;
        busy = true;
        updateActions();
        status.setText("Đang xử lý qua Socket " + endpoint + "…");
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.call(); }
            @Override protected void done() {
                busy = false;
                try {
                    success.accept(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    status.setText("Thao tác bị gián đoạn.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String friendly = SwingErrorMessages.toFriendlyMessage(cause);
                    status.setText(friendly);
                    if (friendly != null && (friendly.startsWith("Phiên đã hết hạn") || friendly.startsWith("Tài khoản không còn"))) reset();
                    UiDialog.error(DocumentClientMain.this, "Không thực hiện được", friendly);
                } finally {
                    updateActions();
                }
            }
        }.execute();
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port;
        try {
            port = args.length > 1 ? Integer.parseInt(args[1]) : 9443;
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            System.err.println("Cổng Socket phải từ 1 đến 65535.");
            return;
        }
        int selectedPort = port;
        SwingUtilities.invokeLater(() -> {
            UiTheme.installGlobalDefaults();
            new DocumentClientMain(host, selectedPort).setVisible(true);
        });
    }
}
