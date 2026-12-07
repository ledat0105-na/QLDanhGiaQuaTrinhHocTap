package vn.quanlythuctap.server.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.*;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutiveDashboardTest {

    @Test
    void dashboardReturnsStageCountsAndRoundComparisonsAndBlocksStudents() throws Exception {
        DemoAcademicCatalogStore catalog = new DemoAcademicCatalogStore();
        DemoStore store = new DemoStore(catalog);
        DemoWorkflowScenario.practicing(store, 1, 11);
        DemoWorkflowScenario.practicing(store, 3, 11);
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        TrackingStore tracking = TrackingConfig.create("demo", store, null, null, null);
        WorkflowProcessService process = new WorkflowProcessService(store, store.documents(), tracking);
        WorkflowExtensions extensions = new WorkflowExtensions(store, process);
        WorkflowEvidence evidence = new WorkflowEvidence(store, process);
        RequestDispatcher d = new RequestDispatcher(core, docSvc, gradeSvc, new ClientSessionManager(), SocketEventListener.NOOP)
                .withWorkflowServices(store, process, extensions, evidence, tracking);

        String bghToken = d.dispatch("c1", "127.0.0.1",
                Request.of("LOGIN", "", Map.of("username", "demo_bgh", "password", "Demo@12345"))).payload().path("token").asText();
        String headToken = d.dispatch("c1", "127.0.0.1",
                Request.of("LOGIN", "", Map.of("username", "demo_truongkhoa", "password", "Demo@12345"))).payload().path("token").asText();
        String svToken = d.dispatch("c1", "127.0.0.1",
                Request.of("LOGIN", "", Map.of("username", "demo01", "password", "Demo@12345"))).payload().path("token").asText();

        Response bgh = d.dispatch("c1", "127.0.0.1", Request.of("EXECUTIVE_DASHBOARD", bghToken, Map.of()));
        assertThat(bgh.success()).isTrue();
        assertThat(bgh.payload().path("totalDossiers").asInt()).isGreaterThanOrEqualTo(2);
        assertThat(bgh.payload().path("byStage").size()).isGreaterThanOrEqualTo(1);
        assertThat(bgh.payload().path("roundComparisons").size()).isGreaterThanOrEqualTo(1);

        Response head = d.dispatch("c1", "127.0.0.1", Request.of("EXECUTIVE_DASHBOARD", headToken, Map.of()));
        assertThat(head.success()).isTrue();

        Response sv = d.dispatch("c1", "127.0.0.1", Request.of("EXECUTIVE_DASHBOARD", svToken, Map.of()));
        assertThat(sv.success()).isFalse();
    }
}
