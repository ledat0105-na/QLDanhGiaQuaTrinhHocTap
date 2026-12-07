package vn.quanlythuctap.server.socket;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.ErrorCode;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.*;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step E: Exercises error, validation, protocol, idempotency, and RBAC branches across
 * RequestDispatcher, WorkflowSocketHandlers, and AcademicSocketHandlers.
 */
class SocketErrorAndRbacBranchTest {

    private RequestDispatcher buildDispatcher(boolean withOptionalHandlers) throws Exception {
        DemoAcademicCatalogStore catalog = new DemoAcademicCatalogStore();
        DemoStore store = new DemoStore(catalog);
        DemoWorkflowScenario.practicing(store, 1, 11);
        DemoCourseClassStore classes = new DemoCourseClassStore(catalog, store);
        DemoClassRosterStore roster = new DemoClassRosterStore(classes, store);
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, SocketEventListener.NOOP);
        if (withOptionalHandlers) {
            TrackingStore tracking = TrackingConfig.create("demo", store, null, null, null);
            WorkflowProcessService process = new WorkflowProcessService(store, store.documents(), tracking);
            WorkflowExtensions extensions = new WorkflowExtensions(store, process);
            WorkflowEvidence evidence = new WorkflowEvidence(store, process);
            dispatcher.withAcademicStores(catalog, classes, roster)
                    .withWorkflowServices(store, process, extensions, evidence, tracking);
        }
        return dispatcher;
    }

    private String login(RequestDispatcher d, String user) {
        Response r = d.dispatch("cli-e", "127.0.0.1", Request.of("LOGIN", "", Map.of("username", user, "password", "Demo@12345")));
        assertThat(r.success()).isTrue();
        return r.payload().path("token").asText();
    }

    @Test
    void requestDispatcherProtocolAuthValidationAndServiceGuards() throws Exception {
        RequestDispatcher bare = buildDispatcher(false);

        // Null / empty action -> INVALID_REQUEST
        assertThat(bare.dispatch("c1", "127.0.0.1", null).errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST.name());
        assertThat(bare.dispatch("c1", "127.0.0.1", new Request("r1", "1.0", "   ", "", null)).errorCode())
                .isEqualTo(ErrorCode.INVALID_REQUEST.name());

        // Unsupported protocol version
        assertThat(bare.dispatch("c1", "127.0.0.1", new Request("r2", "9.9", "PING", "", null)).errorCode())
                .isEqualTo(ErrorCode.UNSUPPORTED_VERSION.name());

        // Missing or invalid token -> UNAUTHORIZED
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("ME", "", null)).errorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED.name());
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("ME", "invalid-token", null)).errorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED.name());

        // Empty login credentials -> UNAUTHORIZED
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("LOGIN", "", Map.of("username", "", "password", ""))).errorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED.name());

        String svToken = login(bare, "demo01");

        // Unsupported action -> UNSUPPORTED_ACTION
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("NO_SUCH_ACTION", svToken, Map.of())).errorCode())
                .isEqualTo(ErrorCode.UNSUPPORTED_ACTION.name());

        // Optional handlers disabled -> clear error
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("CATALOG_LIST", svToken, Map.of())).success()).isFalse();
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("WF_CASES", svToken, Map.of())).success()).isFalse();
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("FORGOT_PASSWORD_REQUEST", "", Map.of("username", "demo01", "email", "a@b.c"))).success()).isFalse();

        // Missing required numeric fields on core actions
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("DOC_VERSIONS", svToken, Map.of())).success()).isFalse();
        assertThat(bare.dispatch("c1", "127.0.0.1", Request.of("GRADE_VIEW", svToken, Map.of())).success()).isFalse();
    }

    @Test
    void workflowAndAcademicSocketHandlersEnforceRbacAndValidationBranches() throws Exception {
        RequestDispatcher d = buildDispatcher(true);
        String svToken = login(d, "demo01");
        String gvToken = login(d, "demo_gv");
        String pdtToken = login(d, "demo_pdt");
        String adminToken = login(d, "demo_admin");

        // Forgot password socket routes (request / verify / reset error branches)
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("FORGOT_PASSWORD_REQUEST", "",
                Map.of("username", "demo01", "email", "demo01@example.invalid"))).success()).isTrue();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("FORGOT_PASSWORD_VERIFY", "",
                Map.of("username", "demo01", "otp", "000000"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("FORGOT_PASSWORD_RESET", "",
                Map.of("username", "demo01", "resetToken", "bad", "newPassword", "NewPass123!"))).success()).isFalse();

        // RBAC denials on WorkflowSocketHandlers (student trying admin/staff actions)
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("ACCOUNT_LIST", svToken, Map.of())).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("ACCOUNT_CREATE", svToken, Map.of())).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("ACCOUNT_UPDATE", svToken, Map.of())).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("STUDENT_CREATE", svToken, Map.of())).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("STUDENT_UPDATE", svToken, Map.of())).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("WF_CREDIT_THRESHOLD_SAVE", svToken,
                Map.of("major", "CNTT", "requiredCredits", 90))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("WF_CREDIT_SAVE", svToken,
                Map.of("studentId", 1, "credits", 100))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("WF_CREDIT_VERIFY", svToken,
                Map.of("studentId", 1, "approved", true))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("WF_CREDIT_PROPOSE", svToken,
                Map.of("studentIds", List.of(1)))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("WF_STUDENT_SUBMISSION_CHECK", svToken, Map.of())).success()).isTrue();

        // Tracking approval & dossier verification error branches via socket
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("TRACKING_UNIT_CONFIRM", svToken,
                Map.of("dossierId", 1, "note", "test"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("TRACKING_FACULTY_REVIEW", svToken,
                Map.of("dossierId", 1, "comment", "test"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("TRACKING_FACULTY_APPROVE", svToken,
                Map.of("dossierId", 1, "approve", true, "reason", "ok"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("TRACKING_ACADEMIC_RECORD", svToken,
                Map.of("dossierId", 1, "note", "ok"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("WF_DOSSIER_VERIFY", svToken,
                Map.of("dossierId", 1, "domain", "DAO_TAO", "passed", true))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("WF_DOSSIER_FACULTY_REVIEW", svToken,
                Map.of("dossierId", 1, "comment", "test"))).success()).isFalse();

        // Validation errors for missing/bad fields on admin actions
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("ACCOUNT_CREATE", adminToken, Map.of("username", ""))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("STUDENT_CREATE", adminToken, Map.of("username", ""))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("WF_CREDIT_HISTORY", pdtToken, Map.of("studentId", -1))).success()).isFalse();

        // AcademicSocketHandlers RBAC & validation branches (student & teacher trying staff-only CRUD)
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("CATALOG_LIST", svToken, Map.of("kind", "HOC_KY"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("CATALOG_CREATE", gvToken, Map.of("kind", "HOC_KY"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("CATALOG_UPDATE", gvToken, Map.of("kind", "HOC_KY", "id", 1))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("CATALOG_CHANGE_STATUS", gvToken, Map.of("kind", "HOC_KY", "id", 1, "status", "TAM_DUNG"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("CATALOG_LIST", pdtToken, Map.of("kind", "INVALID_KIND"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("COURSE_CLASS_CREATE", gvToken, Map.of())).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("COURSE_CLASS_UPDATE", gvToken, Map.of("id", 1))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("COURSE_CLASS_ASSIGN_TEACHER", gvToken, Map.of("id", 1))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("COURSE_CLASS_CHANGE_STATUS", gvToken, Map.of("id", 1, "status", "NGUNG_HOAT_DONG"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("CLASS_ROSTER_ADD", gvToken, Map.of("classId", 1, "studentCodes", List.of("SV01")))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("CLASS_ROSTER_CHANGE_STATUS", gvToken, Map.of("classId", 1, "studentId", 1, "status", "DA_RUT"))).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("TEACHER_LIST", svToken, Map.of())).success()).isFalse();
        assertThat(d.dispatch("c1", "127.0.0.1", Request.of("COURSE_CLASS_LIST", gvToken, Map.of())).success()).isTrue();
    }
}
