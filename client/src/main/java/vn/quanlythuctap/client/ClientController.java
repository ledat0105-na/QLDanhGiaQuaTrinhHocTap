package vn.quanlythuctap.client;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipSocketClient;
import vn.quanlythuctap.api.InternshipTypes.*;
import vn.quanlythuctap.api.SocketClient;
import vn.quanlythuctap.api.SocketProtocol;
import vn.quanlythuctap.api.SocketResponse;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.util.Arrays;
import java.util.ArrayList;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class ClientController {
    private record Login(InternshipSocketClient remote, Session session) {
    }

    private record Options(Round[] rounds, Organisation[] organisations) {
    }

    private record PdtCatalog(DepartmentSummary[] departments, PlanRound[] rounds) { }
    private record EligibilityPage(StudentSummary[] students, EligibilityResult[] results) { }
    private record RoundAction(String label, String status, String successMessage) { }

    private final InternshipView view;
    private final String host;
    private final int port;
    private InternshipSocketClient remote;
    private Session session;
    private boolean updatingPdtOptions;

    ClientController(InternshipView view, String host, int port) {
        this.view = view;
        this.host = host;
        this.port = port;
        view.login.addActionListener(e -> signIn());
        view.logout.addActionListener(e -> signOut());
        view.refresh.addActionListener(e -> refresh());
        view.catalog.addActionListener(e -> openAcademicCatalog());
        view.courseClasses.addActionListener(e -> openCourseClasses());
        view.workflow.addActionListener(e -> openWorkflow());
        view.dossierOps.addActionListener(e -> openDossierOperations());
        view.documents.addActionListener(e -> openDocuments());
        view.tracking.addActionListener(e -> openTracking());
        view.resultsDashboard.addActionListener(e -> openResultsAndDashboard());
        view.gradeEntry.addActionListener(e -> openGradeEntry());
        view.courseGrades.addActionListener(e -> openCourseGrades());
        view.gradeApproval.addActionListener(e -> openGradeApproval());
        view.academicMgmt.addActionListener(e -> openAcademicManagement());
        view.consoleLog.addActionListener(e -> openServerConsole());
        view.submit.addActionListener(e -> openSubmission());
        view.approve.addActionListener(e -> decide(true));
        view.reject.addActionListener(e -> decide(false));
        view.createRound.addActionListener(e -> createRound());
        view.refreshRounds.addActionListener(e -> refreshPdtCatalog());
        view.addCriterion.addActionListener(e -> view.addCriterionRow());
        view.uploadCriterionEvidence.addActionListener(e -> uploadCriterionEvidence());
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
        if (session == null) return;
        new AcademicCatalogWindow(view, new AcademicCatalogApi(host, port), session).setVisible(true);
    }

    private void openWorkflow() {
        if (session == null) return;
        new WorkflowWindow(session, host, port).setVisible(true);
    }

    private void openDossierOperations() {
        if (session == null) return;
        new DossierOperationsWindow(session, host, port).setVisible(true);
    }

    private void openDocuments() {
        if (session == null) return;
        new DocumentClientMain(host, port, session).setVisible(true);
    }

    private void openTracking() {
        if (session == null) return;
        new TrackingWindow(session, host, port).setVisible(true);
    }

    private void openResultsAndDashboard() {
        if (session == null) return;
        new ResultsAndDashboardWindow(session, host, port).setVisible(true);
    }

    private void openGradeEntry() {
        if (session == null) return;
        new GradeClientMain(host, port, session).setVisible(true);
    }

    private void openCourseGrades() {
        if (session == null) return;
        new CourseGradeWindow(session, host, port).setVisible(true);
    }

    private void openGradeApproval() {
        if (session == null) return;
        new GradeApprovalWindow(session, host, port).setVisible(true);
    }

    private void openAcademicManagement() {
        if (session == null) return;
        new AcademicManagementWindow(session, host, port).setVisible(true);
    }

    private void openServerConsole() {
        if (session == null) return;
        new ServerConsoleWindow(session, host, port).setVisible(true);
    }

    private void signIn() {
        String username = view.username.getText();
        char[] password = view.password.getPassword();
        view.password.setText("");
        work(() -> {
            try {
                var service = new InternshipSocketClient(host, port);
                return new Login(service, service.login(username, password));
            } finally {
                Arrays.fill(password, '\0');
            }
        }, login -> {
            remote = login.remote;
            session = login.session;
            view.showSession(session);
            showInfo("Đăng nhập thành công. Xin chào " + session.name() + ".");
            if (InternshipView.canManageRoundsAndEligibility(session.role()) || session.facultyHead())
                refreshPdtCatalog();
            refresh();
        });
    }

    private void signOut() {
        work(() -> {
            remote.logout(session.token());
            return null;
        }, result -> {
            session = null;
            remote = null;
            view.showLogin();
            showInfo("Đã đăng xuất.");
        });
    }

    private void refresh() {
        work(() -> remote.dossiers(session.token()), rows -> {
            view.showRows(rows);
            if (!session.student() && !session.facultyHead()) {
                view.status.setText(InternshipView.canCreateRound(session.role())
                        ? InternshipView.roleName(session.role()) + ": tạo đợt, gửi duyệt, xét điều kiện và xử lý quy trình."
                        : InternshipView.isPdt(session.role())
                                ? InternshipView.roleName(session.role()) + ": xem đợt, xét điều kiện, xác minh hồ sơ và duyệt điểm."
                                : "Đang đăng nhập với vai trò " + InternshipView.roleName(session.role()) + ".");
            }
        });
    }

    private void refreshPdtCatalog() {
        if (remote == null || session == null) return;
        boolean canManage = InternshipView.canManageRoundsAndEligibility(session.role());
        boolean canElig = InternshipView.canEditEligibility(session.role());
        work(() -> new PdtCatalog(canManage ? remote.departments(session.token()) : new DepartmentSummary[0],
                        remote.planRounds(session.token())), catalog -> {
            updatingPdtOptions = true;
            view.showDepartments(catalog.departments());
            view.showPlanRounds(catalog.rounds());
            updatingPdtOptions = false;
            if (canElig) refreshEligibility();
        });
    }

    private void refreshEligibility() {
        if (remote == null || session == null || updatingPdtOptions ||
                !InternshipView.canEditEligibility(session.role())) return;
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
            showInfo("Đã lưu kết quả xét điều kiện: " + (finalEligible ? "Đạt" : "Không đạt") + ".");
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
        var startDate = new JTextField(start.toString());
        var endDate = new JTextField(end.toString());
        var opensAt = new JTextField(now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")));
        var closesAt = new JTextField(now.plusDays(30).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")));
        var reportAt = new JTextField(end.atTime(8, 0).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")));
        var proposal = new JTextArea(3, 28);
        proposal.setLineWrap(true);
        proposal.setWrapStyleWord(true);
        var form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Khoa")); form.add(view.roundDepartment);
        form.add(new JLabel("Tên đợt")); form.add(name);
        form.add(new JLabel("Học kỳ")); form.add(semester);
        form.add(new JLabel("Năm học")); form.add(schoolYear);
        form.add(new JLabel("Ngày bắt đầu (yyyy-MM-dd)")); form.add(startDate);
        form.add(new JLabel("Ngày kết thúc (yyyy-MM-dd)")); form.add(endDate);
        form.add(new JLabel("Mở đăng ký (yyyy-MM-ddTHH:mm:ss)")); form.add(opensAt);
        form.add(new JLabel("Đóng đăng ký (yyyy-MM-ddTHH:mm:ss)")); form.add(closesAt);
        form.add(new JLabel("Lịch báo cáo (yyyy-MM-ddTHH:mm:ss)")); form.add(reportAt);
        form.add(new JLabel("Nội dung kế hoạch")); form.add(new JScrollPane(proposal));
        if (JOptionPane.showConfirmDialog(view, form, "Tạo kế hoạch và đợt thực tập",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        DepartmentSummary department = view.selectedRoundDepartment();
        if (department == null) {
            showError("Hãy chọn Khoa.");
            return;
        }
        var draft = new RoundDraft(department.id(), name.getText(), semester.getText(), schoolYear.getText(),
                startDate.getText(), endDate.getText(), opensAt.getText(), closesAt.getText(),
                reportAt.getText(), proposal.getText());
        work(() -> remote.createPlanRound(session.token(), draft), created -> {
            showInfo("Đã tạo đợt '" + created.name() + "' ở trạng thái "
                    + InternshipView.roundStatusName(created.status())
                    + ". Bấm vào dòng đợt để xem chi tiết và chọn thao tác tiếp theo.");
            refreshPdtCatalog();
        });
    }

    private void changeRoundStatus(PlanRound round, String status, String successMessage) {
        if (round == null || remote == null || session == null) return;
        work(() -> remote.changePlanRoundStatus(session.token(), round.id(), status), changed -> {
            showInfo(successMessage);
            refreshPdtCatalog();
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

        boolean canManage = InternshipView.canManageRoundsAndEligibility(session.role());
        boolean head = session.facultyHead() || "QUAN_TRI".equals(session.role());
        var actions = new ArrayList<RoundAction>();
        if (canManage && "NHAP".equals(round.status()))
            actions.add(new RoundAction("Gửi Trưởng khoa duyệt", "CHO_PHE_DUYET", "Đã gửi đợt cho Trưởng khoa duyệt."));
        if (head && "CHO_PHE_DUYET".equals(round.status())) {
            actions.add(new RoundAction("Duyệt đợt", "DA_PHE_DUYET", "Đã duyệt đợt thực tập."));
            actions.add(new RoundAction("Từ chối đợt", "TU_CHOI", "Đã từ chối kế hoạch thực tập."));
        }
        if (canManage && "DA_PHE_DUYET".equals(round.status()))
            actions.add(new RoundAction("Mở đăng ký", "MO_DANG_KY", "Đã mở đăng ký cho đợt."));
        if (canManage && "MO_DANG_KY".equals(round.status()))
            actions.add(new RoundAction("Đóng đăng ký", "DONG_DANG_KY", "Đã đóng đăng ký cho đợt."));
        if (canManage && "DONG_DANG_KY".equals(round.status()))
            actions.add(new RoundAction("Kết thúc đợt", "KET_THUC", "Đợt thực tập đã kết thúc."));
        if (canManage && ("NHAP".equals(round.status()) || "CHO_PHE_DUYET".equals(round.status())
                || "DA_PHE_DUYET".equals(round.status())))
            actions.add(new RoundAction("Hủy đợt", "HUY", "Đã hủy đợt thực tập."));

        var dialog = new JDialog(view, "Chi tiết đợt thực tập", true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setLayout(new BorderLayout());
        dialog.add(content, BorderLayout.CENTER);
        var actionButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        if (canManage && !head && "CHO_PHE_DUYET".equals(round.status()))
            actionButtons.add(new JLabel("Đang chờ Trưởng khoa duyệt đợt này."));
        if (InternshipView.canEditEligibility(session.role()) && !"HUY".equals(round.status()) && !"TU_CHOI".equals(round.status())) {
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
        var window = new CourseClassWindow(view, new AcademicCatalogApi(host, port), session);
        window.setVisible(true);
    }

    private void openSubmission() {
        work(() -> new Options(remote.rounds(session.token()), remote.organisations(session.token())), options -> {
            var eligibleRounds = Arrays.stream(options.rounds)
                    .filter(round -> "DAT".equals(round.eligibility())).toArray(Round[]::new);
            if (eligibleRounds.length == 0) {
                showError("Chưa có đợt đang mở mà bạn đã đủ điều kiện đăng ký.");
                return;
            }
            var round = new JComboBox<>(eligibleRounds);
            var organisation = new JComboBox<Organisation>();
            organisation.addItem(new Organisation(0, "Chưa có đơn vị"));
            for (Organisation item : options.organisations) organisation.addItem(item);
            var position = new JTextField(24);
            var description = new JTextField(24);
            var form = new JPanel(new GridLayout(0, 2, 8, 8));
            form.add(new JLabel("Đợt và điều kiện"));
            form.add(round);
            form.add(new JLabel("Đơn vị"));
            form.add(organisation);
            form.add(new JLabel("Vị trí dự kiến"));
            form.add(position);
            form.add(new JLabel("Mô tả"));
            form.add(description);
            if (JOptionPane.showConfirmDialog(view, form, "Nộp hồ sơ", JOptionPane.OK_CANCEL_OPTION)
                    != JOptionPane.OK_OPTION) return;
            var selectedRound = (Round) round.getSelectedItem();
            var selectedOrg = (Organisation) organisation.getSelectedItem();
            String title = position.getText();
            String detail = description.getText();
            work(() -> {
                remote.submit(session.token(), selectedRound.id(), selectedOrg.id(), title, detail);
                return null;
            }, result -> {
                showInfo("Đã nộp hồ sơ thành công.");
                refresh();
            });
        });
    }

    private void uploadCriterionEvidence() {
        if (session == null) return;
        StudentSummary student = view.selectedEligibilityStudent();
        if (student == null) {
            showError("Hãy chọn sinh viên cần tải file minh chứng.");
            return;
        }
        if (view.criteriaTable.isEditing()) {
            view.criteriaTable.getCellEditor().stopCellEditing();
        }
        if (view.criteriaModel.getRowCount() == 0) {
            view.addCriterionRow();
        }
        int selectedRow = view.criteriaTable.getSelectedRow();
        int modelRow = selectedRow >= 0
                ? view.criteriaTable.convertRowIndexToModel(selectedRow)
                : view.criteriaModel.getRowCount() - 1;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Chọn tệp minh chứng xét điều kiện");
        if (chooser.showOpenDialog(view) != JFileChooser.APPROVE_OPTION) return;
        java.nio.file.Path file = chooser.getSelectedFile().toPath();
        work(() -> {
            byte[] bytes = java.nio.file.Files.readAllBytes(file);
            if (bytes.length == 0 || bytes.length > SocketProtocol.MAX_BINARY_BYTES) {
                throw new BusinessException("Tệp minh chứng cần từ 1 byte đến 20 MB.");
            }
            SocketClient sc = new SocketClient(host, port);
            SocketResponse resp = sc.upload(
                    "/api/minh-chung/sinh-vien/" + student.studentId(),
                    session.token(),
                    java.util.Map.of("category", "HOC_VU"),
                    file.getFileName().toString(),
                    "application/octet-stream",
                    bytes).response();
            if (!resp.ok()) {
                throw new BusinessException(resp.message() == null ? "Không tải được tệp minh chứng." : resp.message());
            }
            String fname = resp.data().path("filename").asText(file.getFileName().toString());
            int ver = resp.data().path("version").asInt(1);
            String id = resp.data().path("id").asText("");
            return fname + " (v" + ver + " · asset:" + id + ")";
        }, ref -> {
            if (modelRow < view.criteriaModel.getRowCount()) {
                view.criteriaModel.setValueAt(ref, modelRow, 3);
            }
            view.status.setText("Đã tải tệp minh chứng lên Server: " + ref);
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
                        showError("Lỗi kết nối hoặc xử lý. Kiểm tra TCP Socket Server tại " + host + ":" + port + ".");
                        if (cause instanceof IOException) {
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
