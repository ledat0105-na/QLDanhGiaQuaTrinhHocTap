package vn.quanlythuctap.client;

import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import javax.net.ServerSocketFactory;
import javax.swing.JComboBox;
import javax.swing.SwingUtilities;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * Phase 10.3A Swing UI test for WorkflowWindow backed by UnifiedSocketClient (zero HTTP server).
 */
public final class WorkflowWindowSocketUiSmoke {
    @FunctionalInterface private interface Condition { boolean check() throws Exception; }

    public static void main(String[] args) throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        TrackingStore tracking = TrackingConfig.create("demo", store, null, null, null);
        WorkflowProcessService process = new WorkflowProcessService(store, store.documents(), tracking);
        WorkflowExtensions extensions = new WorkflowExtensions(store, process);
        WorkflowEvidence evidence = new WorkflowEvidence(store, process);

        MonitoringEngine monitoring = new MonitoringEngine(Files.createTempDirectory("wf-ui-sock-").resolve("mon.log"));
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(
                new InternshipController(store), null, null, sm, monitoring
        ).withWorkflowServices(store, process, extensions, evidence, tracking);

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 20, 10_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring);
             UnifiedSocketClient socket = new UnifiedSocketClient("127.0.0.1", server.port())) {

            for (String username : List.of("demo_pdt", "demo_giaovu", "demo_truongkhoa", "demo01")) {
                Session session = ProtocolEnvelope.mapper().treeToValue(
                        socket.send("LOGIN", "", Map.of("username", username, "password", "Demo@12345")).payload(),
                        Session.class);

                // Pass closed HTTP base URL (port 1) to prove JSON loads purely via UnifiedSocketClient!
                WorkflowWindow win = edt(() -> {
                    var w = new WorkflowWindow(session, socket, "http://127.0.0.1:1");
                    w.setVisible(true);
                    return w;
                });
                try {
                    // Check mode=1 (Xét sơ bộ) for staff roles, and mode=2 (Kế hoạch) for all 4 roles
                    JComboBox<?> mode = field(win, "mode");
                    JComboBox<?> targets = field(win, "targets");

                    if (!"demo01".equals(username)) {
                        edt(() -> { mode.setSelectedIndex(1); return null; });
                        waitFor(() -> targets.getItemCount() > 0, username + ": Xét sơ bộ did not load via Socket");
                    }

                    edt(() -> { mode.setSelectedIndex(2); return null; });
                    waitFor(() -> targets.getItemCount() > 0, username + ": Kế hoạch did not load via Socket");
                } finally {
                    edt(() -> { win.dispose(); return null; });
                }
            }
            System.out.println("PASS WORKFLOW WINDOW SOCKET UI SMOKE: WorkflowWindow loaded JSON queues via UnifiedSocketClient with zero HTTP server.");
        } finally {
            monitoring.close();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(target);
    }

    private static <T> T edt(java.util.concurrent.Callable<T> task) throws Exception {
        final Object[] box = new Object[1];
        SwingUtilities.invokeAndWait(() -> {
            try { box[0] = task.call(); } catch (Exception e) { throw new RuntimeException(e); }
        });
        @SuppressWarnings("unchecked")
        T res = (T) box[0];
        return res;
    }

    private static void waitFor(Condition cond, String msg) throws Exception {
        long deadline = System.currentTimeMillis() + 6000L;
        while (System.currentTimeMillis() < deadline) {
            if (edt(cond::check)) return;
            Thread.sleep(60);
        }
        throw new AssertionError(msg);
    }
}
