package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.client.ui.SwingErrorMessages;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoClassRosterStore;
import vn.quanlythuctap.server.model.DemoCourseClassStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DemoWorkflowScenario;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.theodoi.TrackingConfig;

import javax.net.ServerSocketFactory;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Swing UI smoke test for Phase 5 (TrackingWindow & WorkflowWindow over Unified Socket 9443).
 * Verifies that TrackingWindow opens cleanly and shows/hides controls accurately for each role.
 */
class Phase5TrackingUiSmokeTest {

    private static Session login(UnifiedSocketClient client, String username) throws Exception {
        var payload = client.send("LOGIN", "", Map.of("username", username, "password", "Demo@12345")).payload();
        return ProtocolEnvelope.mapper().treeToValue(payload, Session.class);
    }

    @Test
    void trackingWindowShowsAndHidesControlsByRoleOverUnifiedSocket() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Swing UI test requires non-headless environment");

        Path tempDir = Files.createTempDirectory("phase5-ui-");
        var catalog = new DemoAcademicCatalogStore();
        var store = new DemoStore(catalog);
        DemoWorkflowScenario.practicing(store, 1L, 11L);
        var classes = new DemoCourseClassStore(catalog, store);
        var roster = new DemoClassRosterStore(classes, store);
        var tracking = TrackingConfig.create("demo", store, null, null, null);
        var process = new WorkflowProcessService(store, store.documents(), tracking);
        var extensions = new WorkflowExtensions(store, process);
        var evidence = new WorkflowEvidence(store, process);
        var docs = new DocumentService(store, store.documents());
        var grades = new GradeService(store, new GradeRepository(new ObjectMapper(), null, null, null));
        var monitoring = new MonitoringEngine(tempDir.resolve("mon.log"));
        var sessions = new ClientSessionManager();
        var dispatcher = new RequestDispatcher(
                new InternshipController(store), docs, grades, sessions, monitoring, new LoginRateLimiter(200, 60_000, 60_000))
                .withAcademicStores(catalog, classes, roster)
                .withWorkflowServices(store, process, extensions, evidence, tracking);

        try (var server = new UnifiedSocketServer("127.0.0.1", 0, 50, 15_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sessions, dispatcher, monitoring);
             var client = new UnifiedSocketClient("127.0.0.1", server.port())) {
            client.connect();

            // 1. GIAO_VU: can edit criteria, CANNOT edit schedules/logs/evaluations
            assertRoleVisibility(client, "demo_giaovu", true, false, false, false, false);
            // 2. SINH_VIEN: can add log, CANNOT edit criteria/schedules/confirm-log/evaluations
            assertRoleVisibility(client, "demo01", false, false, true, false, false);
            // 3. NGUOI_QUAN_LY_THUC_TAP: can manage schedules, confirm logs, evaluate; CANNOT edit criteria or add student log
            assertRoleVisibility(client, "demo_quanlytt", false, true, false, true, true);
            // 4. NGUOI_HUONG_DAN: can manage schedules, confirm logs, evaluate; CANNOT edit criteria or add student log
            assertRoleVisibility(client, "demo_huongdan", false, true, false, true, true);
            // 5. DON_VI_THUC_TAP: can manage schedules & evaluate; CANNOT edit criteria, add log, or confirm log
            assertRoleVisibility(client, "demo_donvi", false, true, false, false, true);

            // Friendly error message sanity check (used by WorkflowWindow & TrackingWindow)
            assertThat(SwingErrorMessages.toFriendlyMessage("RATE_LIMITED", "vượt giới hạn"))
                    .isEqualTo(SwingErrorMessages.MSG_RATE_LIMITED);
        } finally {
            monitoring.close();
        }
    }

    private static void assertRoleVisibility(
            UnifiedSocketClient client,
            String username,
            boolean expectCriteriaEdit,
            boolean expectScheduleEdit,
            boolean expectAddLog,
            boolean expectConfirmLog,
            boolean expectEvalEdit
    ) throws Exception {
        Session session = login(client, username);
        var ref = new AtomicReference<TrackingWindow>();
        SwingUtilities.invokeAndWait(() -> {
            TrackingWindow w = new TrackingWindow(session, client, () -> {});
            w.setVisible(true);
            ref.set(w);
        });
        TrackingWindow w = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                assertThat(w.tabs.getTabCount()).isEqualTo(4);
                assertThat(w.saveCriteriaBtn.isVisible()).as("%s saveCriteriaBtn", username).isEqualTo(expectCriteriaEdit);
                assertThat(w.addScheduleBtn.isVisible()).as("%s addScheduleBtn", username).isEqualTo(expectScheduleEdit);
                assertThat(w.completeScheduleBtn.isVisible()).as("%s completeScheduleBtn", username).isEqualTo(expectScheduleEdit);
                assertThat(w.addLogBtn.isVisible()).as("%s addLogBtn", username).isEqualTo(expectAddLog);
                assertThat(w.confirmLogBtn.isVisible()).as("%s confirmLogBtn", username).isEqualTo(expectConfirmLog);
                assertThat(w.submitCommentBtn.isVisible()).as("%s submitCommentBtn", username).isEqualTo(expectEvalEdit);
                assertThat(w.submitScoreBtn.isVisible()).as("%s submitScoreBtn", username).isEqualTo(expectEvalEdit);
            });
        } finally {
            SwingUtilities.invokeAndWait(w::dispose);
        }
    }
}
