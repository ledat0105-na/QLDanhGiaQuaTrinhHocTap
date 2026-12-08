package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

/** Runs the shared StoreContractTestBase against DemoStore + DemoTrackingDao. */
class DemoStoreContractTest extends StoreContractTestBase {
    private DemoStore demoStore;
    private TrackingStore trackingDao;
    private WorkflowEvidence workflowEvidence;
    private RequestDispatcher requestDispatcher;

    @BeforeEach
    void setUp() throws Exception {
        var catalog = new DemoAcademicCatalogStore();
        demoStore = new DemoStore(catalog);
        long dossier1 = DemoWorkflowScenario.practicing(demoStore, 1L, 11L);
        DemoWorkflowScenario.outline(demoStore, dossier1, 1L);
        var classes = new DemoCourseClassStore(catalog, demoStore);
        var roster = new DemoClassRosterStore(classes, demoStore);
        trackingDao = TrackingConfig.create("demo", demoStore, null, null, null);
        var process = new WorkflowProcessService(demoStore, demoStore.documents(), trackingDao);
        var extensions = new WorkflowExtensions(demoStore, process);
        workflowEvidence = new WorkflowEvidence(demoStore, process);
        var grades = new GradeService(demoStore, new GradeRepository(new ObjectMapper(), null, null, null));
        var docs = new DocumentService(demoStore, demoStore.documents());
        requestDispatcher = new RequestDispatcher(
                new InternshipController(demoStore), docs, grades,
                new ClientSessionManager(), SocketEventListener.NOOP, new LoginRateLimiter(50, 60_000, 60_000))
                .withAcademicStores(catalog, classes, roster)
                .withWorkflowServices(demoStore, process, extensions, workflowEvidence, trackingDao);
    }

    @Override protected WorkflowStore store() { return demoStore; }
    @Override protected TrackingStore tracking() { return trackingDao; }
    @Override protected WorkflowEvidence evidence() { return workflowEvidence; }
    @Override protected RequestDispatcher dispatcher() { return requestDispatcher; }
}
