package vn.quanlythuctap.client;

import java.awt.Window;
import java.lang.reflect.Field;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import vn.quanlythuctap.api.InternshipSocketClient;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.ServerConfig;
import vn.quanlythuctap.server.ServerRuntime;
import vn.quanlythuctap.server.UnifiedSocketServer;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DemoWorkflowScenario;

/**
 * Real Swing UI integration test for BUG-03 and BUG-04 against live UnifiedSocketServer over TCP Socket.
 */
public final class DesktopSuiteSmoke {
    private static int assertions;
    @FunctionalInterface private interface Condition { boolean test() throws Exception; }

    public static void main(String[] args) throws Exception {
        DemoStore store = new DemoStore();
        DemoWorkflowScenario.practicing(store, 1, 11);
        ServerConfig config = ServerConfig.demo(0);
        ServerRuntime runtime = new ServerRuntime(config, store);

        try (UnifiedSocketServer server = new UnifiedSocketServer(config, runtime.dispatcher)) {
            int port = server.port();
            InternshipSocketClient auth = new InternshipSocketClient("127.0.0.1", port);

            // 1. BUG-03 + Hub role visibility on InternshipView
            Session pdt = auth.login("demo_pdt", "Demo@12345".toCharArray());
            Session gv = auth.login("demo_giaovu", "Demo@12345".toCharArray());
            Session hc = auth.login("demo_hanhchinh", "Demo@12345".toCharArray());
            Session student = auth.login("demo01", "Demo@12345".toCharArray());
            Session unit = auth.login("demo_donvi", "Demo@12345".toCharArray());
            Session mgr = auth.login("demo_quanlytt", "Demo@12345".toCharArray());
            Session bgh = auth.login("demo_bgh", "Demo@12345".toCharArray());
            Session admin = auth.login("demo_admin", "Demo@12345".toCharArray());

            InternshipView hub = edt(() -> {
                InternshipView v = new InternshipView();
                v.showSession(pdt);
                return v;
            });
            check(!edt(() -> hub.createRound.isVisible()), "BUG-03: PĐT must NOT see createRound button");
            check(edt(() -> hub.account.getText()).contains("Nhân viên Phòng Đào tạo"), "BUG-03: PĐT Vietnamese role label");
            check(edt(() -> hub.gradeApproval.isVisible() && hub.academicMgmt.isVisible() && !hub.gradeEntry.isVisible()),
                    "BUG-04: PĐT module visibility");

            check(edt(() -> hub.sessionTabs.isEnabledAt(2)), "AUDIT-12: PĐT has Eligibility tab enabled");
            edt(() -> { hub.showSession(gv); return null; });
            check(edt(() -> hub.createRound.isVisible() && hub.createRound.isEnabled()), "BUG-03: GIAO_VU sees createRound");
            check(edt(() -> !hub.sessionTabs.isEnabledAt(2) && !hub.saveEligibility.isVisible()),
                    "AUDIT-12: GIAO_VU must NOT have Eligibility edit tab enabled");
            try {
                auth.saveEligibility(gv.token(), 1L, new vn.quanlythuctap.api.InternshipTypes.EligibilityDraft(
                        2L, true, "Test", new vn.quanlythuctap.api.InternshipTypes.CriterionDraft[]{
                                new vn.quanlythuctap.api.InternshipTypes.CriterionDraft("TC", ">=90", "100", "BD", true)}));
                throw new AssertionError("AUDIT-12: Server must reject GIAO_VU on INTERNSHIP.SAVE_ELIGIBILITY");
            } catch (vn.quanlythuctap.api.BusinessException expected) {
                check(expected.getMessage().contains("không được phép"), "AUDIT-12: Server rejected GIAO_VU saveEligibility");
            }
            check(edt(() -> hub.account.getText()).contains("Giáo vụ Khoa"), "BUG-03: GIAO_VU Vietnamese role label");
            check(edt(() -> hub.dossierOps.isVisible() && hub.documents.isVisible() && hub.tracking.isVisible()),
                    "BUG-04: GIAO_VU module visibility");

            edt(() -> { hub.showSession(hc); return null; });
            check(edt(() -> hub.documents.isVisible() && !hub.workflow.isVisible()), "BUG-04: HANH_CHINH sees documents only");
            check(edt(() -> hub.account.getText()).contains("Phòng Hành chính"), "BUG-03: HANH_CHINH label");
            edt(() -> { hub.dispose(); return null; });

            // 2. DossierOperationsWindow
            DossierOperationsWindow opsGv = edt(() -> {
                DossierOperationsWindow w = new DossierOperationsWindow(gv, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> !field(opsGv, "busy", Boolean.class) && field(opsGv, "model", DefaultTableModel.class).getRowCount() > 0),
                    "DossierOperationsWindow load for GIAO_VU");
            check(edt(() -> field(opsGv, "assignAdvisor", JButton.class).isVisible()
                    && field(opsGv, "intake", JButton.class).isVisible()
                    && !field(opsGv, "unitDecision", JButton.class).isVisible()), "DossierOperationsWindow GIAO_VU buttons");
            edt(() -> { opsGv.dispose(); return null; });

            DossierOperationsWindow opsUnit = edt(() -> {
                DossierOperationsWindow w = new DossierOperationsWindow(unit, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> !field(opsUnit, "busy", Boolean.class) && field(opsUnit, "model", DefaultTableModel.class).getRowCount() > 0),
                    "DossierOperationsWindow load for DON_VI_THUC_TAP");
            check(edt(() -> field(opsUnit, "unitDecision", JButton.class).isVisible()
                    && !field(opsUnit, "assignAdvisor", JButton.class).isVisible()), "DossierOperationsWindow unit buttons");
            edt(() -> { opsUnit.dispose(); return null; });

            // 3. TrackingWindow (TD-01..03)
            TrackingWindow trMgr = edt(() -> {
                TrackingWindow w = new TrackingWindow(mgr, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> !field(trMgr, "busy", Boolean.class)
                    && field(trMgr, "dossierBox", JComboBox.class).getItemCount() > 0),
                    "TrackingWindow load for manager");
            check(edt(() -> field(trMgr, "addSchedule", JButton.class).isVisible()
                    && field(trMgr, "confirmLog", JButton.class).isVisible()
                    && field(trMgr, "submitScoreSheet", JButton.class).isVisible()
                    && !field(trMgr, "addLog", JButton.class).isVisible()
                    && !field(trMgr, "configureCriteria", JButton.class).isVisible()), "TrackingWindow manager RBAC");
            edt(() -> { trMgr.dispose(); return null; });

            TrackingWindow trStu = edt(() -> {
                TrackingWindow w = new TrackingWindow(student, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> !field(trStu, "busy", Boolean.class)
                    && field(trStu, "dossierBox", JComboBox.class).getItemCount() > 0),
                    "TrackingWindow load for student");
            check(edt(() -> field(trStu, "addLog", JButton.class).isVisible()
                    && !field(trStu, "confirmLog", JButton.class).isVisible()
                    && !field(trStu, "submitScoreSheet", JButton.class).isVisible()), "TrackingWindow student RBAC");
            edt(() -> { trStu.dispose(); return null; });

            // 4. ResultsAndDashboardWindow
            ResultsAndDashboardWindow resStu = edt(() -> {
                ResultsAndDashboardWindow w = new ResultsAndDashboardWindow(student, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> field(resStu, "status", JLabel.class).getText().contains("kết quả")),
                    "ResultsAndDashboardWindow student load");
            check(edt(() -> field(resStu, "tabs", JTabbedPane.class).getTabCount()) == 2,
                    "Student sees Results + Notices tabs (not Executive)");
            edt(() -> { resStu.dispose(); return null; });

            ResultsAndDashboardWindow resBgh = edt(() -> {
                ResultsAndDashboardWindow w = new ResultsAndDashboardWindow(bgh, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> field(resBgh, "dashboardMetrics", JTextArea.class).getText().contains("TỔNG HỢP ĐIỀU HÀNH")
                    && field(resBgh, "noticeModel", DefaultTableModel.class).getRowCount() > 0),
                    "ResultsAndDashboardWindow BGH load");
            String bghMetrics = edt(() -> field(resBgh, "dashboardMetrics", JTextArea.class).getText());
            check(!bghMetrics.contains("Đủ điều kiện sơ bộ / đợt: 0") && bghMetrics.contains("Đang thực tập: 1"),
                    "AUDIT-08: BGH dashboard must read eligible & inProgress (not qualified/practicing)");
            String noticeAuthor = edt(() -> String.valueOf(field(resBgh, "noticeModel", DefaultTableModel.class).getValueAt(0, 3)));
            String noticeCreated = edt(() -> String.valueOf(field(resBgh, "noticeModel", DefaultTableModel.class).getValueAt(0, 4)));
            check(!noticeAuthor.isBlank() && !noticeCreated.isBlank(),
                    "AUDIT-08: Notices table must read authorName & createdAt");
            check(edt(() -> field(resBgh, "tabs", JTabbedPane.class).getTabCount()) == 2,
                    "BGH sees Executive + Notices tabs");
            edt(() -> { resBgh.dispose(); return null; });

            // 5. GradeApprovalWindow (TRA-01..03) — verify AUDIT-05 real IDs, summary, rows, history, stats
            GradeApprovalWindow traPdt = edt(() -> {
                GradeApprovalWindow w = new GradeApprovalWindow(pdt, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> !field(traPdt, "busy", Boolean.class)
                    && field(traPdt, "queueModel", DefaultTableModel.class).getRowCount() > 0
                    && field(traPdt, "sheetDetail", JTextArea.class).getText().contains("DANH SÁCH ĐIỂM SINH VIÊN:")
                    && field(traPdt, "statsArea", JTextArea.class).getText().contains("TỔNG HỢP THEO HỌC KỲ:")),
                    "GradeApprovalWindow PĐT load with real sheet detail and stats");
            long firstSheetId = edt(() -> ((Number) field(traPdt, "queueModel", DefaultTableModel.class).getValueAt(0, 0)).longValue());
            String detailText = edt(() -> field(traPdt, "sheetDetail", JTextArea.class).getText());
            String statsText = edt(() -> field(traPdt, "statsArea", JTextArea.class).getText());
            check(firstSheetId > 0, "AUDIT-05: sheetId must be > 0 (was reading sheetId instead of id)");
            check(detailText.contains("BẢNG ĐIỂM #" + firstSheetId) && detailText.contains("Sinh viên"),
                    "AUDIT-05: GradeSheetDetail must render summary and student fullName");
            check(statsText.contains("CHI TIẾT THEO LỚP HỌC PHẦN:"), "AUDIT-05: Stats must render semesters & classes");
            check(edt(() -> field(traPdt, "approveBtn", JButton.class).isVisible()
                    && field(traPdt, "returnBtn", JButton.class).isVisible()
                    && field(traPdt, "publishBtn", JButton.class).isVisible()), "GradeApprovalWindow PĐT actions visible");
            edt(() -> { traPdt.dispose(); return null; });

            GradeApprovalWindow traAdmin = edt(() -> {
                GradeApprovalWindow w = new GradeApprovalWindow(admin, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> !field(traAdmin, "busy", Boolean.class)), "GradeApprovalWindow Admin load");
            check(edt(() -> !field(traAdmin, "approveBtn", JButton.class).isVisible()
                    && !field(traAdmin, "publishBtn", JButton.class).isVisible()), "GradeApprovalWindow Admin cannot approve/publish");
            edt(() -> { traAdmin.dispose(); return null; });

            // 6. AcademicManagementWindow (HV-01..03)
            AcademicManagementWindow hvAdmin = edt(() -> {
                AcademicManagementWindow w = new AcademicManagementWindow(admin, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> field(hvAdmin, "unitModel", DefaultTableModel.class).getRowCount() > 0
                    && field(hvAdmin, "orgModel", DefaultTableModel.class).getRowCount() > 0
                    && field(hvAdmin, "studentModel", DefaultTableModel.class).getRowCount() > 0
                    && field(hvAdmin, "accountModel", DefaultTableModel.class).getRowCount() > 0),
                    "AcademicManagementWindow Admin load all 4 tabs");
            check(true, "HV-01..03 loaded all 4 tables for QUAN_TRI over TCP Socket");
            edt(() -> { hvAdmin.dispose(); return null; });

            AcademicManagementWindow hvPdt = edt(() -> {
                AcademicManagementWindow w = new AcademicManagementWindow(pdt, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> field(hvPdt, "unitModel", DefaultTableModel.class).getRowCount() > 0),
                    "AcademicManagementWindow PĐT load");
            check(edt(() -> !field(hvPdt, "isAdmin", Boolean.class)), "HV-02 Accounts tab restricted to QUAN_TRI");
            edt(() -> { hvPdt.dispose(); return null; });

            // 7. CourseGradeWindow (AUDIT-11: CourseGradeApiController + Lecturer TRA-01 submit)
            Session lecturer = auth.login("demo_gv", "Demo@12345".toCharArray());
            CourseGradeWindow cgGv = edt(() -> {
                CourseGradeWindow w = new CourseGradeWindow(lecturer, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> !field(cgGv, "busy", Boolean.class)
                    && field(cgGv, "classBox", JComboBox.class).getItemCount() > 0
                    && field(cgGv, "historyArea", JTextArea.class).getText().contains("LỊCH SỬ BẢNG ĐIỂM:")),
                    "CourseGradeWindow Lecturer load");
            check(edt(() -> field(cgGv, "configure", JButton.class).isVisible()
                    && field(cgGv, "submitTra", JButton.class).isVisible()
                    && !field(cgGv, "approveBtn", JButton.class).isVisible()), "AUDIT-11: CourseGradeWindow Lecturer RBAC");
            edt(() -> { cgGv.dispose(); return null; });

            CourseGradeWindow cgPdt = edt(() -> {
                CourseGradeWindow w = new CourseGradeWindow(pdt, "127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            await(() -> edt(() -> !field(cgPdt, "busy", Boolean.class)
                    && field(cgPdt, "classBox", JComboBox.class).getItemCount() > 0),
                    "CourseGradeWindow PĐT load");
            check(edt(() -> field(cgPdt, "approveBtn", JButton.class).isVisible()
                    && field(cgPdt, "publishBtn", JButton.class).isVisible()
                    && !field(cgPdt, "configure", JButton.class).isVisible()), "AUDIT-11: CourseGradeWindow PĐT RBAC");
            edt(() -> { cgPdt.dispose(); return null; });

            edt(() -> { for (Window w : Window.getWindows()) w.dispose(); return null; });
            System.out.println("DesktopSuiteSwing UI smoke OK (TCP Socket): " + assertions + " assertions passed.");
        }
    }

    private static <T> T field(Object target, String name, Class<T> type) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return type.cast(f.get(target));
    }

    private static <T> T edt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static void await(Condition condition, String label) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (System.nanoTime() < deadline) {
            if (condition.test()) return;
            Thread.sleep(40);
        }
        throw new AssertionError("Timeout: " + label);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        assertions++;
    }
}
