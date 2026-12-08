package vn.quanlythuctap.server;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Dossier;
import vn.quanlythuctap.api.InternshipRemote.Round;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import java.io.DataOutputStream;
import java.net.Socket;
import java.util.Map;
import java.util.UUID;

public final class UnifiedSocketSmoke {
    public static void main(String[] args) throws Exception {
        DemoAcademicCatalogStore catalog = new DemoAcademicCatalogStore();
        DemoStore store = new DemoStore(catalog);
        InternshipController controller = new InternshipController(store);
        DocumentService docService = new DocumentService(store, store.documents());
        GradeService gradeService = new GradeService(store, new GradeRepository(ProtocolEnvelope.mapper(), null, null, null));

        ClientSessionManager sessionManager = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(controller, docService, gradeService, sessionManager, SocketEventListener.NOOP);

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, sessionManager, dispatcher, SocketEventListener.NOOP);
             UnifiedSocketClient client1 = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient client2 = new UnifiedSocketClient("127.0.0.1", server.port())) {

            // 1. PING
            Response ping = client1.send("PING", "", null);
            assertTrue(ping.success() && ping.payload().get("pong").asBoolean(), "PING failed");

            // 2. LOGIN + Session tracking (use sv01 which has open eligible round in DemoStore)
            Response loginResp = client1.send("LOGIN", "", Map.of("username", "sv01", "password", "Demo@12345"));
            Session svSession = ProtocolEnvelope.mapper().treeToValue(loginResp.payload(), Session.class);
            assertTrue(svSession != null && !svSession.token().isBlank(), "Login token missing");
            assertTrue(sessionManager.onlineCount() >= 1, "Online count should be >= 1");

            // 3. Multi-client concurrent connection
            Response pdtLogin = client2.send("LOGIN", "", Map.of("username", "demo_pdt", "password", "Demo@12345"));
            Session pdtSession = ProtocolEnvelope.mapper().treeToValue(pdtLogin.payload(), Session.class);
            assertTrue(pdtSession != null && pdtSession.role().equals("NHAN_VIEN_DAO_TAO"), "PDT login failed");
            assertTrue(sessionManager.onlineCount() == 2, "Expected 2 concurrent clients online");

            // 4. RBAC check (student calling PLAN_ROUNDS must fail)
            boolean rbacBlocked = false;
            try {
                client1.send("PLAN_ROUNDS", svSession.token(), null);
            } catch (BusinessException expected) {
                rbacBlocked = true;
            }
            assertTrue(rbacBlocked, "Student should be blocked from PLAN_ROUNDS");

            // 5. Unsupported action
            boolean unsupportedBlocked = false;
            try {
                client1.send("NON_EXISTENT_ACTION", svSession.token(), null);
            } catch (BusinessException expected) {
                unsupportedBlocked = true;
            }
            assertTrue(unsupportedBlocked, "Unsupported action should fail");

            // 6. Idempotency check for mutating request
            Round[] rounds = ProtocolEnvelope.mapper().treeToValue(
                    client1.send("ROUNDS", svSession.token(), null).payload(), Round[].class);
            assertTrue(rounds.length > 0, "Expected at least 1 round for sv01");
            Dossier[] before = ProtocolEnvelope.mapper().treeToValue(
                    client1.send("DOSSIERS", svSession.token(), null).payload(), Dossier[].class);
            String fixedReqId = UUID.randomUUID().toString();
            Map<String, Object> dossierPayload = Map.of(
                    "roundId", rounds[0].id(),
                    "organisationId", 1L,
                    "position", "Backend Java Intern",
                    "description", "Idempotency test"
            );
            client1.sendWithRequestId(fixedReqId, "SUBMIT_DOSSIER", svSession.token(), dossierPayload);
            client1.sendWithRequestId(fixedReqId, "SUBMIT_DOSSIER", svSession.token(), dossierPayload);
            Dossier[] after = ProtocolEnvelope.mapper().treeToValue(
                    client1.send("DOSSIERS", svSession.token(), null).payload(), Dossier[].class);
            assertTrue(after.length == before.length + 1,
                    "Duplicate requestId should create exactly 1 dossier, got " + (after.length - before.length));

            // 7. Invalid framing packet should not crash server
            try (Socket raw = new Socket("127.0.0.1", server.port())) {
                DataOutputStream out = new DataOutputStream(raw.getOutputStream());
                out.writeInt(999_999_999); // Oversized length
                out.flush();
            }
            Response stillAlive = client2.send("PING", pdtSession.token(), null);
            assertTrue(stillAlive.success(), "Server must stay healthy after invalid packet");

            // 8. Admin kick
            var cli1 = sessionManager.listAllClients().stream()
                    .filter(c -> "sv01".equals(c.username()) && c.status() == ClientSessionManager.ConnectionStatus.ONLINE)
                    .findFirst().orElseThrow();
            assertTrue(sessionManager.kickClient(cli1.clientId()), "Kick client1 failed");

            System.out.println("PASS UNIFIED SOCKET SMOKE: PING, LOGIN, multi-client, RBAC, unsupported action, idempotency, invalid framing, admin kick.");
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
