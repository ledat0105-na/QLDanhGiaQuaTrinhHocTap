package vn.quanlythuctap.client;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote;
import vn.quanlythuctap.api.InternshipRemote.*;
import vn.quanlythuctap.api.InternshipRemote.Dossier;
import vn.quanlythuctap.api.InternshipRemote.Organisation;
import vn.quanlythuctap.api.InternshipRemote.Round;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.api.socket.UnifiedSocketClient.ConnectionState;

import javax.swing.*;
import java.awt.*;
import java.rmi.RemoteException;
import java.util.Arrays;
import java.util.ArrayList;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class ClientController {
    private record Login(UnifiedRemoteAdapter remote, Session session, UnifiedRemoteAdapter.LoginMeta meta) {
    }

    private record Options(Round[] rounds, Organisation[] organisations) {
    }

    private record PdtCatalog(DepartmentSummary[] departments, PlanRound[] rounds) { }
    private record EligibilityPage(StudentSummary[] students, EligibilityResult[] results) { }
    private record RoundAction(String label, String status, String successMessage) { }

    private final InternshipView view;
    private final ClientConfig config;
    private final String apiUrl;
    private final boolean quietLoginWelcome;
    private final Consumer<Session> onLoginSuccess;
    private UnifiedSocketClient socketClient;
    private InternshipRemote remote;
    private Session session;
    private boolean updatingPdtOptions;

    ClientController(InternshipView view, ClientConfig config) {
        this(view, config, false, null);
    }

    ClientController(InternshipView view, ClientConfig config, boolean quietLoginWelcome, Consumer<Session> onLoginSuccess) {
        this.view = view;
        this.config = config;
        this.apiUrl = config.apiUrl();
        this.quietLoginWelcome = quietLoginWelcome;
        this.onLoginSuccess = onLoginSuccess;
        updateConnectionBadge(ConnectionState.DISCONNECTED);
        view.login.addActionListener(e -> signIn());
        view.forgotPassword.addActionListener(e -> openForgotPassword());
        view.changePasswordBtn.addActionListener(e -> openChangePassword(false));
        view.logout.addActionListener(e -> signOut());
        view.refresh.addActionListener(e -> refresh());
        view.notificationsBtn.addActionListener(e -> openNotifications());
        view.catalog.addActionListener(e -> openAcademicCatalog());
        view.courseClasses.addActionListener(e -> openCourseClasses());
        view.accountsBtn.addActionListener(e -> openAccountManagement());
        view.workflow.addActionListener(e -> openWorkflow());
        view.documentsBtn.addActionListener(e -> openDocuments());
        view.submit.addActionListener(e -> openSubmission());
        view.approve.addActionListener(e -> decide(true));
        view.reject.addActionListener(e -> decide(false));
        view.createRound.addActionListener(e -> createRound());
        view.refreshRounds.addActionListener(e -> refreshPdtCatalog());
        view.addCriterion.addActionListener(e -> view.addCriterionRow());
        view.addCriterionPreset.addActionListener(e -> view.addSelectedCriterionPreset());
        view.removeCriterion.addActionListener(e -> {
            int row = view.criteriaTable.getSelectedRow();
            if (row >= 0) view.criteriaModel.removeRow(view.criteriaTable.convertRowIndexToModel(row));
        });
        view.refreshEligibility.addActionListener(e -> refreshEligibility());
        view.saveEligibility.addActionListener(e -> saveEligibility());
        view.eligibilityRound.addActionListener(e -> {
            if (!updatingPdtOptions) {
                view.clearEligibilityDraft();
                refreshEligibility();
            }
        });
        view.eligibilityStudent.addActionListener(e -> {
            if (!updatingPdtOptions) view.clearEligibilityDraft();
        });
        view.roundTable.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getButton() != java.awt.event.MouseEvent.BUTTON1 || event.getClickCount() != 1) return;
                int row = view.roundTable.rowAtPoint(event.getPoint());
                if (row < 0) return;
                if (!view.roundTable.isRowSelected(row)) view.roundTable.setRowSelectionInterval(row, row);
                showRoundDetails(view.selectedPlanRound());
            }
        });
        view.table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 2 && view.selection() != null) {
                    var details = new JTextArea(view.selection().description(), 8, 40);
                    details.setEditable(false);
                    details.setLineWrap(true);
                    details.setWrapStyleWord(true);
                    JOptionPane.showMessageDialog(view, new JScrollPane(details), "Mô tả hồ sơ",
                            JOptionPane.INFORMATION_MESSAGE);
                }
            }
        });
    }

    private void openAcademicCatalog() {
        if (session == null || socketClient == null || !InternshipView.canViewCatalog(session.role())) return;
        new AcademicCatalogWindow(view, new AcademicCatalogApi(socketClient), session).setVisible(true);
    }

    private void openWorkflow() {
        if (session == null || socketClient == null || !InternshipView.canViewWorkflow(session.role())) return;
        new WorkflowWindow(session, socketClient, apiUrl, this::refreshAfterWorkflowAction).setVisible(true);
    }

    private void openDocuments() {
        if (session == null || socketClient == null) return;
        Dossier selected = view.selection();
        long dossierId = selected == null ? 0L : selected.id();
        DocumentClientMain.openForSession(session, socketClient, dossierId, this::refreshAfterWorkflowAction);
    }

    private void refreshAfterWorkflowAction() {
        if (session == null || remote == null) return;
        refresh();
        if (session != null && InternshipView.canViewRoundsTab(session.role())) {
            refreshPdtCatalog();
        }
    }

    private void signIn() {
        String username = view.username.getText();
        char[] password = view.password.getPassword();
        view.password.setText("");
        work(() -> {
            try {
                var socket = ensureSocketConnected();
                var service = new UnifiedRemoteAdapter(socket);
                Session s = service.login(username, password);
                return new Login(service, s, service.lastLoginMeta());
            } finally {
                Arrays.fill(password, '\0');
            }
        }, login -> {
            remote = login.remote;
            session = login.session;
            if (login.meta.mustChangePassword() || login.meta.restrictedSession()) {
                var dialog = new ChangePasswordDialog(view, socketClient, session.token(), true);
                dialog.setVisible(true);
                if (!dialog.isChanged()) {
                    signOutAfterCanceledForcedChange();
                    return;
                }
            }
            enterMainSession(session, login.meta);
        });
    }

    private void enterMainSession(Session activeSession, UnifiedRemoteAdapter.LoginMeta meta) {
        view.showSession(activeSession);
        view.showLoginInfo(meta.lastLoginAt(), meta.lastLoginIp(), meta.failedSinceLastLogin(),
                meta.loginDelayed(), meta.loginDelayMs());
        String welcome = "Đăng nhập thành công. Xin chào " + activeSession.name() + ".";
        if (meta.loginDelayed() && meta.loginDelayMs() > 0L) {
            welcome += "\n\n" + vn.quanlythuctap.client.ui.SwingErrorMessages.formatLoginDelayedNotice(meta.loginDelayMs());
        }
        if (!quietLoginWelcome) {
            showInfo(welcome);
        } else {
            view.status.setText("Đã đăng nhập: " + activeSession.name() + " (" + activeSession.role() + ").");
        }
        if (onLoginSuccess != null) {
            onLoginSuccess.accept(activeSession);
        }
        if (InternshipView.canViewRoundsTab(activeSession.role()))
            refreshPdtCatalog();
        refresh();
    }

    private void openChangePassword(boolean forced) {
        if (session == null || socketClient == null) return;
        var dialog = new ChangePasswordDialog(view, socketClient, session.token(), forced);
        dialog.setVisible(true);
    }

    private void signOutAfterCanceledForcedChange() {
        work(() -> {
            if (remote != null && session != null) remote.logout(session.token());
            if (socketClient != null) {
                socketClient.close();
                socketClient = null;
            }
            return null;
        }, result -> {
            session = null;
            remote = null;
            view.showLogin();
            view.status.setText("Bạn chưa hoàn tất đổi mật khẩu bắt buộc. Phiên đã được đăng xuất.");
        });
    }

    private UnifiedSocketClient ensureSocketConnected() throws Exception {
        if (socketClient == null) {
            socketClient = config.createSocketClient();
            socketClient.setStateListener(state -> SwingUtilities.invokeLater(() -> updateConnectionBadge(state)));
        }
        socketClient.connect();
        return socketClient;
    }

    private void openForgotPassword() {
        var dialog = new ForgotPasswordDialog(view, view.username.getText(), this::ensureSocketConnected);
        dialog.setVisible(true);
        if (dialog.completedUsername() != null) {
            view.username.setText(dialog.completedUsername());
            view.password.setText("");
            view.password.requestFocusInWindow();
        }
    }

    private void signOut() {
        work(() -> {
            if (remote != null && session != null) remote.logout(session.token());
            if (socketClient != null) {
                socketClient.close();
                socketClient = null;
            }
            return null;
        }, result -> {
            session = null;
            remote = null;
            view.showLogin();
            showInfo("Đã đăng xuất.");
        });
    }

    private void updateConnectionBadge(ConnectionState state) {
        String envTag = "[" + config.environment().name() + (config.tlsEnabled() ? " · TLS" : " · TCP") + "] ";
        switch (state) {
            case CONNECTED -> view.setConnectionStatus(envTag + "Đã kết nối (" + config.serverHost() + ":" + config.serverPort() + ")", new Color(22, 163, 74));
            case CONNECTING -> view.setConnectionStatus(envTag + "Đang kết nối...", new Color(217, 119, 6));
            case RECONNECTING -> {
                view.setConnectionStatus(envTag + "Mất kết nối, đang thử kết nối lại...", new Color(217, 119, 6));
                view.status.setText("Cảnh báo: Mất kết nối tới server, đang tự động kết nối lại...");
            }
            case DISCONNECTED -> view.setConnectionStatus(envTag + "Chưa kết nối", new Color(100, 116, 139));
        }
    }

    private record DossierViewData(Dossier[] rows, java.util.Map<Long, String> facMap,
                                   java.util.Map<Long, String> clsMap, boolean ctsvFilters) {}

    private void refresh() {
        boolean isCtsv = session != null && socketClient != null
                && ("NHAN_VIEN_CTSV".equals(session.role()) || "PHO_PHONG_CTSV".equals(session.role()));
        work(() -> {
            Dossier[] rows = remote.dossiers(session.token());
            var facMap = new java.util.HashMap<Long, String>();
            var clsMap = new java.util.HashMap<Long, String>();
            if (isCtsv) {
                var classByCode = new java.util.HashMap<String, String>();
                try {
                    var creditView = socketClient.send("WF_CREDIT_CLASS_VIEW", session.token(), java.util.Map.of()).payload();
                    for (var rec : creditView.path("records")) {
                        classByCode.put(rec.path("studentCode").asText(), rec.path("className").asText());
                    }
                } catch (Exception ignored) {}
                try {
                    var cases = socketClient.send("WF_CASES", session.token(), null).payload();
                    for (var item : cases) {
                        long did = item.path("dossier").path("id").asLong();
                        String code = item.path("dossier").path("studentCode").asText();
                        facMap.put(did, item.path("facultyName").asText(""));
                        clsMap.put(did, classByCode.getOrDefault(code, ""));
                    }
                } catch (Exception ignored) {}
            }
            return new DossierViewData(rows, facMap, clsMap, isCtsv);
        }, data -> {
            view.showFilteredDossiers(data.rows(), data.facMap(), data.clsMap(), data.ctsvFilters());
            refreshNotifications();
            if (!session.student() && !session.facultyHead()) {
                String role = session.role();
                if (InternshipView.canViewEligibilityTab(role)) {
                    view.status.setText("Phòng Đào tạo: theo dõi đợt và xét điều kiện trong các tab bên cạnh Hồ sơ.");
                } else if (InternshipView.isAcademicPlanner(role)) {
                    view.status.setText("Giáo vụ Khoa: tạo, gửi duyệt và quản lý đợt trong tab Đợt thực tập.");
                } else if ("HANH_CHINH".equals(role)) {
                    view.status.setText("Tài khoản Hành chính: sử dụng phân hệ Văn bản để đóng dấu và phát hành.");
                } else {
                    view.status.setText("Đang đăng nhập với vai trò " + role + ".");
                }
            }
        });
    }

    private void refreshPdtCatalog() {
        if (remote == null || session == null || !InternshipView.canViewRoundsTab(session.role())) return;
        String role = session.role();
        boolean loadDepartments = InternshipView.canViewEligibilityTab(role) || InternshipView.canCreateRound(role);
        boolean loadEligibility = InternshipView.canViewEligibilityTab(role);
        work(() -> new PdtCatalog(loadDepartments ? remote.departments(session.token()) : new DepartmentSummary[0],
                        remote.planRounds(session.token())), catalog -> {
            updatingPdtOptions = true;
            view.showDepartments(catalog.departments());
            view.showPlanRounds(catalog.rounds());
            updatingPdtOptions = false;
            if (loadEligibility) refreshEligibility();
        });
    }

    private void refreshEligibility() {
        if (remote == null || session == null || updatingPdtOptions ||
                !InternshipView.canViewEligibilityTab(session.role())) return;
        PlanRound round = view.selectedEligibilityRound();
        if (round == null) {
            view.showStudents(new StudentSummary[0]);
            view.showEligibility(new EligibilityResult[0]);
            return;
        }
        work(() -> new EligibilityPage(remote.students(session.token(), round.departmentId()),
                        remote.eligibility(session.token(), round.id())), page -> {
            updatingPdtOptions = true;
            view.showStudents(page.students());
            view.showEligibility(page.results());
            updatingPdtOptions = false;
        });
    }

    private void saveEligibility() {
        PlanRound round = view.selectedEligibilityRound();
        StudentSummary student = view.selectedEligibilityStudent();
        if (round == null || student == null) {
            showError("Hãy chọn đợt thực tập và sinh viên cần xét.");
            return;
        }
        if (view.criteriaTable.isEditing()) view.criteriaTable.getCellEditor().stopCellEditing();
        if (view.criteriaModel.getRowCount() < 1 || view.criteriaModel.getRowCount() > 25) {
            showError("Cần nhập từ 1 đến 25 tiêu chí kèm minh chứng.");
            return;
        }
        var criteria = new ArrayList<CriterionDraft>();
        boolean eligible = true;
        for (int i = 0; i < view.criteriaModel.getRowCount(); i++) {
            String name = cellText(i, 0);
            String threshold = cellText(i, 1);
            String compared = cellText(i, 2);
            String evidence = cellText(i, 3);
            Object passedValue = view.criteriaModel.getValueAt(i, 4);
            if (name.isBlank() || threshold.isBlank() || compared.isBlank() || evidence.isBlank()
                    || !(passedValue instanceof Boolean)) {
                showError("Mỗi tiêu chí cần tên, ngưỡng, kết quả đối chiếu, minh chứng và kết luận.");
                return;
            }
            boolean passed = (Boolean) passedValue;
            eligible &= passed;
            criteria.add(new CriterionDraft(name, threshold, compared, evidence, passed));
        }
        String reason = view.eligibilityReason.getText().trim();
        if (reason.isBlank()) {
            showError("Nhập lý do kết luận.");
            return;
        }
        var draft = new EligibilityDraft(student.studentId(), eligible, reason,
                criteria.toArray(CriterionDraft[]::new));
        final boolean finalEligible = eligible;
        work(() -> remote.saveEligibility(session.token(), round.id(), draft), result -> {
            showInfo("Da luu ket qua xet dieu kien: " + (finalEligible ? "Dat" : "Khong dat") + ".");
            view.clearEligibilityDraft();
            refreshEligibility();
        });
    }

    private String cellText(int row, int column) {
        Object value = view.criteriaModel.getValueAt(row, column);
        return value == null ? "" : value.toString().trim();
    }

    private void createRound() {
        if (view.roundDepartment.getItemCount() == 0) {
            showError("Chưa có Khoa hoạt động để tạo đợt.");
            return;
        }
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end = start.plusMonths(4);
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        var name = new JTextField("Đợt thực tập " + LocalDate.now().getYear());
        var semester = new JTextField("Học kỳ 1");
        var schoolYear = new JTextField(LocalDate.now().getYear() + "-" + (LocalDate.now().getYear() + 1));
        var startDate = new vn.quanlythuctap.client.ui.DatePickerField(start);
        var endDate = new vn.quanlythuctap.client.ui.DatePickerField(end);
        var opensAt = new vn.quanlythuctap.client.ui.DateTimePickerField(now);
        var closesAt = new vn.quanlythuctap.client.ui.DateTimePickerField(now.plusDays(30));
        var reportAt = new vn.quanlythuctap.client.ui.DateTimePickerField(end.atTime(8, 0));
        var proposal = new JTextArea(3, 28);
        proposal.setLineWrap(true);
        proposal.setWrapStyleWord(true);
        var form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Khoa")); form.add(view.roundDepartment);
        form.add(new JLabel("Tên đợt")); form.add(name);
        form.add(new JLabel("Học kỳ")); form.add(semester);
        form.add(new JLabel("Năm học")); form.add(schoolYear);
        form.add(new JLabel("Ngày bắt đầu")); form.add(startDate);
        form.add(new JLabel("Ngày kết thúc")); form.add(endDate);
        form.add(new JLabel("Mở đăng ký · ngày và giờ")); form.add(opensAt);
        form.add(new JLabel("Đóng đăng ký · ngày và giờ")); form.add(closesAt);
        form.add(new JLabel("Lịch báo cáo · ngày và giờ")); form.add(reportAt);
        form.add(new JLabel("Nội dung kế hoạch")); form.add(new JScrollPane(proposal));
        if (JOptionPane.showConfirmDialog(view, form, "Tạo kế hoạch và đợt thực tập",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        DepartmentSummary department = view.selectedRoundDepartment();
        if (department == null) {
            showError("Hãy chọn Khoa.");
            return;
        }
        if (startDate.getDate() == null || endDate.getDate() == null) {
            showError("Hãy chọn ngày bắt đầu và ngày kết thúc từ lịch.");
            return;
        }
        if (endDate.getDate().isBefore(startDate.getDate())) {
            showError("Ngày kết thúc phải từ ngày bắt đầu trở đi.");
            return;
        }
        LocalDateTime openTime = opensAt.getDateTime();
        LocalDateTime closeTime = closesAt.getDateTime();
        if (openTime == null || closeTime == null || !closeTime.isAfter(openTime)) {
            showError("Thời điểm đóng đăng ký phải sau thời điểm mở đăng ký.");
            return;
        }
        if (reportAt.getDateTime() == null) {
            showError("Hãy chọn lịch báo cáo từ lịch.");
            return;
        }
        var draft = new RoundDraft(department.id(), name.getText(), semester.getText(), schoolYear.getText(),
                startDate.getIsoDate(), endDate.getIsoDate(), opensAt.getIsoDateTime(), closesAt.getIsoDateTime(),
                reportAt.getIsoDateTime(), proposal.getText());
        work(() -> remote.createPlanRound(session.token(), draft), created -> {
            showInfo("Đã tạo đợt '" + created.name() + "' ở trạng thái "
                    + InternshipView.roundStatusName(created.status())
                    + ". Bấm vào dòng đợt để xem chi tiết và chọn thao tác tiếp theo.");
            refreshPdtCatalog();
            refreshNotifications();
        });
    }

    private void refreshNotifications() {
        if (socketClient == null || session == null) return;
        view.notificationsBtn.setVisible(true);
        new SwingWorker<com.fasterxml.jackson.databind.JsonNode, Void>() {
            @Override protected com.fasterxml.jackson.databind.JsonNode doInBackground() throws Exception {
                return socketClient.send("NOTIFICATIONS_LIST", session.token(), null).payload();
            }
            @Override protected void done() {
                try {
                    var res = get();
                    int unread = res.path("unreadCount").asInt(0);
                    view.notificationsBtn.setText("Thông báo (" + unread + ")");
                    view.notificationsBtn.setForeground(unread > 0 ? UiTheme.WARNING : UiTheme.TEXT_PRIMARY);
                } catch (Exception ignored) {}
            }
        }.execute();
    }

    private void openNotifications() {
        if (socketClient == null || session == null) return;
        work(() -> socketClient.send("NOTIFICATIONS_LIST", session.token(), null).payload(), res -> {
            var items = new ArrayList<vn.quanlythuctap.client.ui.UiDialog.NotificationItem>();
            for (var item : res.path("items")) {
                items.add(new vn.quanlythuctap.client.ui.UiDialog.NotificationItem(
                        item.path("title").asText(),
                        item.path("message").asText(),
                        displayDateTime(item.path("createdAt").asText()),
                        item.path("read").asBoolean()));
            }
            vn.quanlythuctap.client.ui.UiDialog.notifications(view, "Thông báo bàn giao", items);
            if (res.path("unreadCount").asInt(0) > 0) {
                work(() -> socketClient.send("NOTIFICATIONS_READ", session.token(), java.util.Map.of()).payload(),
                        r -> refreshNotifications());
            }
        });
    }

    private void changeRoundStatus(PlanRound round, String status, String successMessage) {
        if (round == null || remote == null || session == null) return;
        work(() -> remote.changePlanRoundStatus(session.token(), round.id(), status), changed -> {
            showInfo(successMessage);
            refreshPdtCatalog();
            refreshNotifications();
        });
    }

    private void showRoundDetails(PlanRound round) {
        if (round == null || session == null) return;
        var detailModel = new javax.swing.table.DefaultTableModel(new String[]{"Thông tin", "Chi tiết"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        detailModel.addRow(new Object[]{"Mã đợt", round.id()});
        detailModel.addRow(new Object[]{"Khoa", view.departmentName(round.departmentId())});
        detailModel.addRow(new Object[]{"Tên đợt", round.name()});
        detailModel.addRow(new Object[]{"Học kỳ", round.semester()});
        detailModel.addRow(new Object[]{"Năm học", round.schoolYear()});
        detailModel.addRow(new Object[]{"Ngày bắt đầu", displayDate(round.startDate())});
        detailModel.addRow(new Object[]{"Ngày kết thúc", displayDate(round.endDate())});
        detailModel.addRow(new Object[]{"Mở đăng ký", displayDateTime(round.opensAt())});
        detailModel.addRow(new Object[]{"Đóng đăng ký", displayDateTime(round.closesAt())});
        detailModel.addRow(new Object[]{"Lịch báo cáo", displayDateTime(round.reportAt())});
        detailModel.addRow(new Object[]{"Trạng thái", InternshipView.roundStatusName(round.status())});
        var detailTable = new JTable(detailModel);
        detailTable.setRowHeight(25);
        detailTable.setFillsViewportHeight(true);
        detailTable.getColumnModel().getColumn(0).setPreferredWidth(150);
        detailTable.getColumnModel().getColumn(1).setPreferredWidth(390);

        var proposal = new JTextArea(round.proposal() == null || round.proposal().isBlank()
                ? "Chưa có nội dung kế hoạch." : round.proposal(), 4, 48);
        proposal.setEditable(false);
        proposal.setLineWrap(true);
        proposal.setWrapStyleWord(true);
        var proposalPanel = new JPanel(new GridLayout(1, 1));
        proposalPanel.setBorder(BorderFactory.createTitledBorder("Nội dung kế hoạch"));
        proposalPanel.add(new JScrollPane(proposal));
        var content = new JPanel(new BorderLayout(8, 8));
        content.add(new JScrollPane(detailTable), BorderLayout.CENTER);
        content.add(proposalPanel, BorderLayout.SOUTH);
        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 10));

        boolean pdt = InternshipView.isPdt(session.role()) || "QUAN_TRI".equals(session.role());
        boolean head = session.facultyHead() || "QUAN_TRI".equals(session.role());
        var actions = new ArrayList<RoundAction>();
        if (pdt && "NHAP".equals(round.status()))
            actions.add(new RoundAction("Gửi Trưởng khoa duyệt", "CHO_PHE_DUYET", "Đã gửi đợt cho Trưởng khoa duyệt."));
        if (head && "CHO_PHE_DUYET".equals(round.status())) {
            actions.add(new RoundAction("Duyệt đợt", "DA_PHE_DUYET", "Đã duyệt đợt thực tập."));
            actions.add(new RoundAction("Từ chối đợt", "TU_CHOI", "Đã từ chối kế hoạch thực tập."));
        }
        if (pdt && "DA_PHE_DUYET".equals(round.status()))
            actions.add(new RoundAction("Mở đăng ký", "MO_DANG_KY", "Đã mở đăng ký cho đợt."));
        if (pdt && "MO_DANG_KY".equals(round.status()))
            actions.add(new RoundAction("Đóng đăng ký", "DONG_DANG_KY", "Đã đóng đăng ký cho đợt."));
        if (pdt && "DONG_DANG_KY".equals(round.status()))
            actions.add(new RoundAction("Kết thúc đợt", "KET_THUC", "Đợt thực tập đã kết thúc."));
        if (pdt && ("NHAP".equals(round.status()) || "CHO_PHE_DUYET".equals(round.status())
                || "DA_PHE_DUYET".equals(round.status())))
            actions.add(new RoundAction("Hủy đợt", "HUY", "Đã hủy đợt thực tập."));

        var dialog = new JDialog(view, "Chi tiết đợt thực tập", true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setLayout(new BorderLayout());
        dialog.add(content, BorderLayout.CENTER);
        var actionButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        if (pdt && !head && "CHO_PHE_DUYET".equals(round.status()))
            actionButtons.add(new JLabel("Đang chờ Trưởng khoa duyệt đợt này."));
        if (pdt && !"HUY".equals(round.status()) && !"TU_CHOI".equals(round.status())) {
            var eligibility = new JButton("Xét điều kiện sinh viên");
            eligibility.addActionListener(event -> {
                dialog.dispose();
                for (int i = 0; i < view.eligibilityRound.getItemCount(); i++) {
                    if (view.eligibilityRound.getItemAt(i).id() == round.id()) {
                        view.eligibilityRound.setSelectedIndex(i);
                        break;
                    }
                }
                view.sessionTabs.setSelectedIndex(2);
                refreshEligibility();
            });
            actionButtons.add(eligibility);
        }
        for (RoundAction action : actions) {
            var button = new JButton(action.label());
            button.addActionListener(event -> {
                dialog.dispose();
                changeRoundStatus(round, action.status(), action.successMessage());
            });
            actionButtons.add(button);
        }
        var close = new JButton("Đóng");
        close.addActionListener(event -> dialog.dispose());
        actionButtons.add(close);
        dialog.add(actionButtons, BorderLayout.SOUTH);
        dialog.getRootPane().setDefaultButton(close);
        dialog.setSize(690, 550);
        dialog.setLocationRelativeTo(view);
        dialog.setVisible(true);
    }

    private static String displayDate(String value) {
        try {
            return LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (RuntimeException ignored) {
            return value == null || value.isBlank() ? "Chưa có" : value;
        }
    }

    private static String displayDateTime(String value) {
        try {
            return LocalDateTime.parse(value.replace(' ', 'T'))
                    .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        } catch (RuntimeException ignored) {
            return value == null || value.isBlank() ? "Chưa có" : value;
        }
    }

    private void openCourseClasses() {
        if (session == null || socketClient == null || !InternshipView.canViewCourseClasses(session.role())) return;
        var window = new CourseClassWindow(view, new AcademicCatalogApi(socketClient), session);
        window.setVisible(true);
    }

    private void openAccountManagement() {
        if (session == null || socketClient == null || !InternshipView.canViewCatalog(session.role())) return;
        var window = new AccountManagementWindow(view, new AcademicCatalogApi(socketClient), session);
        window.setVisible(true);
    }

    private void openSubmission() {
        work(() -> {
            if (socketClient != null) {
                var check = socketClient.send("WF_STUDENT_SUBMISSION_CHECK", session.token(), null).payload();
                if (!check.path("qualified").asBoolean(false)) {
                    throw new IllegalStateException(check.path("reason").asText("Sinh viên chưa đủ điều kiện nộp hồ sơ."));
                }
            }
            return new Options(remote.rounds(session.token()), remote.organisations(session.token()));
        }, options -> {
            var eligibleRounds = Arrays.stream(options.rounds)
                    .filter(round -> "DAT".equals(round.eligibility())).toArray(Round[]::new);
            if (eligibleRounds.length == 0) {
                showError("Chưa có đợt đang mở mà bạn đã đủ điều kiện đăng ký.");
                return;
            }
            var round = new JComboBox<>(eligibleRounds);
            var organisation = new JComboBox<Organisation>();
            organisation.addItem(new Organisation(0, "Chưa có đơn vị / Tự liên hệ nơi khác"));
            for (Organisation item : options.organisations) organisation.addItem(item);
            var externalOrgLabel = new JLabel("Nơi thực tập khác (tên & địa chỉ)");
            var externalOrg = new JTextField(24);
            organisation.addActionListener(e -> {
                var sel = (Organisation) organisation.getSelectedItem();
                boolean custom = sel != null && sel.id() == 0;
                externalOrgLabel.setVisible(custom);
                externalOrg.setVisible(custom);
            });
            var position = new JTextField(24);
            var description = new JTextField(24);
            var form = new JPanel(new GridLayout(0, 2, 8, 8));
            form.add(new JLabel("Đợt và điều kiện"));
            form.add(round);
            form.add(new JLabel("Đơn vị"));
            form.add(organisation);
            form.add(externalOrgLabel);
            form.add(externalOrg);
            form.add(new JLabel("Vị trí dự kiến"));
            form.add(position);
            form.add(new JLabel("Mô tả"));
            form.add(description);
            if (JOptionPane.showConfirmDialog(view, form, "Nộp hồ sơ", JOptionPane.OK_CANCEL_OPTION)
                    != JOptionPane.OK_OPTION) return;
            var selectedRound = (Round) round.getSelectedItem();
            var selectedOrg = (Organisation) organisation.getSelectedItem();
            String title = position.getText();
            String rawDetail = description.getText() == null ? "" : description.getText().trim();
            String ext = selectedOrg.id() == 0 ? externalOrg.getText().trim() : "";
            String detail = ext.isEmpty() ? rawDetail
                    : "[Đơn vị tự liên hệ: " + ext + "]" + (rawDetail.isEmpty() ? "" : "\n" + rawDetail);
            String finalDetail = detail.length() > 4000 ? detail.substring(0, 4000) : detail;
            work(() -> {
                remote.submit(session.token(), selectedRound.id(), selectedOrg.id(), title, finalDetail);
                return null;
            }, result -> {
                showInfo("Đã nộp hồ sơ thành công.");
                refresh();
            });
        });
    }

    private void decide(boolean approve) {
        Dossier row = view.selection();
        if (row == null || !row.status().equals("CHO_DUYET")) {
            showError("Hãy chọn một hồ sơ đang chờ duyệt.");
            return;
        }
        String reason = approve ? "" : JOptionPane.showInputDialog(view, "Nhập lý do từ chối");
        if (reason == null) return;
        if (approve && JOptionPane.showConfirmDialog(view, "Duyệt hồ sơ số " + row.id() + "?",
                "Xác nhận", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        work(() -> {
            remote.decide(session.token(), row.id(), approve, reason);
            return null;
        }, result -> {
            showInfo(approve ? "Đã duyệt hồ sơ." : "Đã từ chối hồ sơ.");
            refresh();
        });
    }

    private <T> void work(Callable<T> action, Consumer<T> success) {
        view.busy(true);
        view.status.setText("Đang xử lý...");
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return action.call();
            }

            @Override
            protected void done() {
                view.busy(false);
                try {
                    T result = get();
                    view.status.setText(" ");
                    success.accept(result);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError("Thao tác bị gián đoạn.");
                } catch (ExecutionException e) {
                    var cause = e.getCause();
                    if (cause instanceof BusinessException) {
                        showError(cause.getMessage());
                        if (cause.getMessage().startsWith("Phiên đã hết hạn") || cause.getMessage().startsWith("Tài khoản không còn")) {
                            session = null;
                            remote = null;
                            view.showLogin();
                        }
                    } else {
                        System.getLogger(ClientController.class.getName()).log(System.Logger.Level.ERROR,
                                "Client request failed", cause);
                        showError("Lỗi kết nối hoặc xử lý. Kiểm tra Socket Server tại "
                                + config.serverHost() + ":" + config.serverPort() + ".");
                        if (cause instanceof RemoteException) {
                            session = null;
                            remote = null;
                            view.showLogin();
                        }
                    }
                } catch (RuntimeException e) {
                    System.getLogger(ClientController.class.getName()).log(System.Logger.Level.ERROR,
                            "Client UI callback failed", e);
                    String detail = e.getMessage();
                    showError(detail == null || detail.isBlank()
                            ? "Lỗi giao diện khi xử lý thao tác. Dữ liệu không bị xác nhận là đã lưu."
                            : "Lỗi giao diện: " + detail);
                }
            }
        }.execute();
    }

    private void showInfo(String message) {
        JOptionPane.showMessageDialog(view, message, "Thông báo", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(String message) {
        view.status.setText(" ");
        JOptionPane.showMessageDialog(view, message, "Thông báo lỗi", JOptionPane.ERROR_MESSAGE);
    }
}
