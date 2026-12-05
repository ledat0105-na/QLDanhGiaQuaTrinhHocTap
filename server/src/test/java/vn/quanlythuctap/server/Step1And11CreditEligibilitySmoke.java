package vn.quanlythuctap.server;

import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import javax.net.ServerSocketFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * Smoke test for Phase 10.4A (Steps 1 & 11 only):
 * - Step 1: Class/major credit entry, configurable threshold, auto comparison, 2-level PDT verification, audit log, RBAC.
 * - Step 11: Student submission check & guard rejecting CHUA_NHAP, KHONG_DAT, unverified, and non-transferred students,
 *   while allowing qualified & transferred students without requiring credit transcript upload.
 */
public final class Step1And11CreditEligibilitySmoke {
    public static void main(String[] args) throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        TrackingStore tracking = TrackingConfig.create("demo", store, null, null, null);
        WorkflowProcessService process = new WorkflowProcessService(store, store.documents(), tracking);
        WorkflowExtensions extensions = new WorkflowExtensions(store, process);
        WorkflowEvidence evidence = new WorkflowEvidence(store, process);

        MonitoringEngine monitoring = new MonitoringEngine(Files.createTempDirectory("step1-11-").resolve("mon.log"));
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(
                new InternshipController(store), null, null, sm, monitoring, new LoginRateLimiter(100, 60_000, 60_000)
        ).withWorkflowServices(store, process, extensions, evidence, tracking);

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 50, 10_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring);
             UnifiedSocketClient pdtClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient deputyClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient ctsvClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient deputyCtsvClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient sv2Client = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient sv1Client = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient adminClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient gvClient = new UnifiedSocketClient("127.0.0.1", server.port())) {

            Session pdt = login(pdtClient, "demo_pdt");
            Session deputy = login(deputyClient, "demo_phophongpdt");
            Session ctsv = login(ctsvClient, "demo_ctsv");
            Session deputyCtsv = login(deputyCtsvClient, "demo_phophongctsv");
            Session sv2 = login(sv2Client, "demo02");
            Session sv1 = login(sv1Client, "demo01");
            Session admin = login(adminClient, "demo_admin");
            Session gv = login(gvClient, "demo_giaovu");

            // 1. View class CTK02 (demo02)
            var viewBefore = pdtClient.send("WF_CREDIT_CLASS_VIEW", pdt.token(),
                    Map.of("major", "Công nghệ thông tin", "className", "CTK02")).payload();
            var recsBefore = viewBefore.path("records");
            assertTrue(recsBefore.size() == 1, "Expected 1 student in CTK02");
            long sv2Id = recsBefore.get(0).path("studentId").asLong();
            assertTrue("CHUA_NHAP".equals(recsBefore.get(0).path("result").asText()), "Initial result must be CHUA_NHAP");

            // 2. Missing threshold -> CAN_KIEM_TRA (never auto DAT)
            var noThr = pdtClient.send("WF_CREDIT_SAVE", pdt.token(),
                    Map.of("studentId", sv2Id, "credits", 120, "note", "Chưa có ngưỡng")).payload();
            assertTrue("CAN_KIEM_TRA".equals(noThr.path("result").asText()), "Missing threshold must yield CAN_KIEM_TRA");
            assertRejected(() -> sv2Client.send("SUBMIT_DOSSIER", sv2.token(),
                    Map.of("roundId", 1L, "organisationId", 1L, "position", "Dev", "description", "Test")),
                    "CAN_KIEM_TRA student must be rejected at Step 11");

            // 3. Configure major threshold (110, not hardcoded 105): ONLY PHO_PHONG_DAO_TAO allowed
            assertRejected(() -> pdtClient.send("WF_CREDIT_THRESHOLD_SAVE", pdt.token(),
                    Map.of("major", "Công nghệ thông tin", "requiredCredits", 110)),
                    "NHAN_VIEN_DAO_TAO must be rejected from configuring threshold");
            assertRejected(() -> adminClient.send("WF_CREDIT_THRESHOLD_SAVE", admin.token(),
                    Map.of("major", "Công nghệ thông tin", "requiredCredits", 110)),
                    "QUAN_TRI must be rejected from configuring threshold");
            assertRejected(() -> gvClient.send("WF_CREDIT_THRESHOLD_SAVE", gv.token(),
                    Map.of("major", "Công nghệ thông tin", "requiredCredits", 110)),
                    "GIAO_VU must be rejected from configuring threshold");
            deputyClient.send("WF_CREDIT_THRESHOLD_SAVE", deputy.token(),
                    Map.of("major", "Công nghệ thông tin", "requiredCredits", 110));

            // 4. Negative credits rejected
            assertRejected(() -> pdtClient.send("WF_CREDIT_SAVE", pdt.token(),
                    Map.of("studentId", sv2Id, "credits", -5, "note", "Invalid")), "Negative credits must be rejected");

            // 5. Below threshold -> KHONG_DAT & Step 11 rejected
            var low = pdtClient.send("WF_CREDIT_SAVE", pdt.token(),
                    Map.of("studentId", sv2Id, "credits", 95, "note", "Thiếu tín chỉ")).payload();
            assertTrue("KHONG_DAT".equals(low.path("result").asText()), "95 < 110 must be KHONG_DAT");
            var checkLow = sv2Client.send("WF_STUDENT_SUBMISSION_CHECK", sv2.token(), null).payload();
            assertTrue(!checkLow.path("qualified").asBoolean(), "KHONG_DAT must fail submission check");
            assertRejected(() -> pdtClient.send("WF_CREDIT_PROPOSE", pdt.token(),
                    Map.of("studentIds", List.of(sv2Id), "note", "Try propose")), "Cannot propose KHONG_DAT student");

            // 6. Update to >= threshold -> DAT, CHO_XAC_MINH (not auto-verified), audit history recorded
            var high = pdtClient.send("WF_CREDIT_SAVE", pdt.token(),
                    Map.of("studentId", sv2Id, "credits", 115, "note", "Bổ sung bảng điểm giấy")).payload();
            assertTrue("DAT".equals(high.path("result").asText()), "115 >= 110 must be DAT");
            assertTrue("CHO_XAC_MINH".equals(high.path("verificationStatus").asText()), "Must not auto-verify");
            var checkUnverified = sv2Client.send("WF_STUDENT_SUBMISSION_CHECK", sv2.token(), null).payload();
            assertTrue(!checkUnverified.path("qualified").asBoolean(), "Unverified DAT must fail Step 11 check");
            var deputyNotifs = deputyClient.send("NOTIFICATIONS_LIST", deputy.token(), null).payload();
            assertTrue(deputyNotifs.path("unreadCount").asInt() >= 1,
                    "Deputy PDT must receive handoff notification when staff enters credits");
            assertRejected(() -> pdtClient.send("WF_CREDIT_PROPOSE", pdt.token(),
                    Map.of("studentIds", List.of(sv2Id), "note", "Unverified")), "Cannot propose unverified student");

            // 7. RBAC: admin, student, gv, and pdt staff cannot verify
            assertRejected(() -> adminClient.send("WF_CREDIT_SAVE", admin.token(),
                    Map.of("studentId", sv2Id, "credits", 120, "note", "Admin")), "Admin cannot enter credits");
            assertRejected(() -> adminClient.send("WF_CREDIT_VERIFY", admin.token(),
                    Map.of("studentId", sv2Id, "approved", true, "reason", "Admin")), "Admin cannot verify credits");
            assertRejected(() -> sv2Client.send("WF_CREDIT_SAVE", sv2.token(),
                    Map.of("studentId", sv2Id, "credits", 120, "note", "Self")), "Student cannot enter credits");
            assertRejected(() -> pdtClient.send("WF_CREDIT_VERIFY", pdt.token(),
                    Map.of("studentId", sv2Id, "approved", true, "reason", "Self")), "Staff cannot self-verify");
            assertRejected(() -> gvClient.send("WF_CREDIT_VERIFY", gv.token(),
                    Map.of("studentId", sv2Id, "approved", true, "reason", "GV")), "Giao vu cannot verify credits");

            // 8. Deputy returns with reason (TU_CHOI), staff updates, then Deputy verifies DAT -> DA_XAC_MINH
            assertRejected(() -> deputyClient.send("WF_CREDIT_VERIFY", deputy.token(),
                    Map.of("studentId", sv2Id, "approved", false, "reason", "")), "Reject without reason must fail");
            var returned = deputyClient.send("WF_CREDIT_VERIFY", deputy.token(),
                    Map.of("studentId", sv2Id, "approved", false, "reason", "Cần đối chiếu lại bảng điểm bản cứng")).payload();
            assertTrue("TU_CHOI".equals(returned.path("verificationStatus").asText()), "Deputy return must set TU_CHOI");
            var reentered = pdtClient.send("WF_CREDIT_SAVE", pdt.token(),
                    Map.of("studentId", sv2Id, "credits", 116, "note", "Đã bổ sung bảng điểm bản cứng")).payload();
            assertTrue("CHO_XAC_MINH".equals(reentered.path("verificationStatus").asText()), "Re-entry must reset to CHO_XAC_MINH");

            var verified = deputyClient.send("WF_CREDIT_VERIFY", deputy.token(),
                    Map.of("studentId", sv2Id, "approved", true, "reason", "Đã đối chiếu bảng điểm gốc")).payload();
            assertTrue("DA_XAC_MINH".equals(verified.path("verificationStatus").asText()), "Deputy must verify to DA_XAC_MINH");
            var deputyAfterVerify = deputyClient.send("NOTIFICATIONS_LIST", deputy.token(), null).payload();
            assertTrue(deputyAfterVerify.path("unreadCount").asInt() == 0,
                    "Deputy unread notifications for sv2 must auto-clear after completing verification");
            var pdtNotifs = pdtClient.send("NOTIFICATIONS_LIST", pdt.token(), null).payload();
            assertTrue(pdtNotifs.path("unreadCount").asInt() >= 1,
                    "PDT staff must receive notification after Deputy verifies");
            var readRes = pdtClient.send("NOTIFICATIONS_READ", pdt.token(), Map.of()).payload();
            assertTrue(readRes.path("unreadCount").asInt() == 0, "NOTIFICATIONS_READ must clear unread count");
            assertRejected(() -> pdtClient.send("WF_CREDIT_SAVE", pdt.token(),
                    Map.of("studentId", sv2Id, "credits", 100, "note", "Overwrite")), "Cannot overwrite verified credits");

            var hist = pdtClient.send("WF_CREDIT_HISTORY", pdt.token(), Map.of("studentId", sv2Id)).payload();
            assertTrue(hist.isArray() && hist.size() >= 6, "Audit history must record all entries/updates/returns/verifications");

            // 8b. Logout and re-login must preserve exact credit state
            pdtClient.send("LOGOUT", pdt.token(), null);
            Session pdt2 = login(pdtClient, "demo_pdt");
            var afterRelogin = pdtClient.send("WF_CREDIT_CLASS_VIEW", pdt2.token(),
                    Map.of("major", "Công nghệ thông tin", "className", "CTK02")).payload().path("records").get(0);
            assertTrue(afterRelogin.path("credits").asInt() == 116
                    && "DAT".equals(afterRelogin.path("result").asText())
                    && "DA_XAC_MINH".equals(afterRelogin.path("verificationStatus").asText()),
                    "Credit state must persist after logout/login");

            // 8c. B2 check: admin cannot approve faculty results
            assertRejected(() -> adminClient.send("TRACKING_FACULTY_APPROVE", admin.token(),
                    Map.of("dossierId", 1L, "approve", true, "reason", "")), "Admin cannot approve faculty results (B2)");

            // 9. Propose qualified student (Step 1) -> still cannot submit at Step 11 until CTSV + BAN_GIAO_KHOA complete
            var propResp = pdtClient.send("WF_CREDIT_PROPOSE", pdt2.token(),
                    Map.of("studentIds", List.of(sv2Id), "note", "Đề xuất xét sơ bộ")).payload();
            assertTrue(propResp.path("count").asInt() == 1, "Should propose 1 qualified student");
            var checkNotTransferred = sv2Client.send("WF_STUDENT_SUBMISSION_CHECK", sv2.token(), null).payload();
            assertTrue(!checkNotTransferred.path("qualified").asBoolean(), "Not yet transferred must fail Step 11");
            assertRejected(() -> sv2Client.send("SUBMIT_DOSSIER", sv2.token(),
                    Map.of("roundId", 1L, "organisationId", 1L, "position", "Dev", "description", "Test")),
                    "Not transferred student must be rejected at Step 11");

            // 10. Complete Steps 2-4 (PDT + CTSV + BAN_GIAO_KHOA) -> then Step 11 succeeds without transcript upload
            var uploaded = evidence.upload(pdt2.accountId(), "sinh-vien", sv2Id,
                    "minh-chung-ctsv.pdf", "CTSV", "PDF".getBytes(StandardCharsets.UTF_8));
            String evRef = "asset:" + uploaded.id();
            pdtClient.send("WF_PRELIMINARY", pdt2.token(), Map.of("studentId", sv2Id,
                    "command", Map.of("action", "SO_BO_DAO_TAO", "note", "HV dat", "evidence", evRef, "result", "DAT")));
            deputyClient.send("WF_PRELIMINARY", deputy.token(), Map.of("studentId", sv2Id,
                    "command", Map.of("action", "SO_BO_DAO_TAO", "note", "Pho phong duyet", "evidence", evRef, "result", "DAT")));
            ctsvClient.send("WF_PRELIMINARY", ctsv.token(), Map.of("studentId", sv2Id,
                    "command", Map.of("action", "SO_BO_CTSV", "note", "CTSV dat", "evidence", evRef, "result", "DAT")));
            deputyCtsvClient.send("WF_PRELIMINARY", deputyCtsv.token(), Map.of("studentId", sv2Id,
                    "command", Map.of("action", "SO_BO_CTSV", "note", "Pho CTSV duyet", "evidence", evRef, "result", "DAT")));
            pdtClient.send("WF_PRELIMINARY", pdt2.token(), Map.of("studentId", sv2Id,
                    "command", Map.of("action", "BAN_GIAO_KHOA", "note", "Ban giao Khoa", "evidence", evRef)));
            // Also seed round eligibility for round 1 (Step 10)
            store.saveEligibility(pdt2.accountId(), 1L, new vn.quanlythuctap.server.model.WorkflowStore.EligibilityDraft(
                    sv2Id, true, "Đạt điều kiện", List.of(new vn.quanlythuctap.server.model.WorkflowStore.CriterionDraft(
                            "Tín chỉ", ">=110", "116", "Đã xác minh", true))));

            var checkQualified = sv2Client.send("WF_STUDENT_SUBMISSION_CHECK", sv2.token(), null).payload();
            assertTrue(checkQualified.path("qualified").asBoolean(), "Qualified & transferred student must pass Step 11 check");
            Response subResp = sv2Client.send("SUBMIT_DOSSIER", sv2.token(),
                    Map.of("roundId", 1L, "organisationId", 1L, "position", "Java Intern", "description", "Thực tập"));
            assertTrue(subResp.success(), "Qualified student must submit dossier without uploading credit transcript");

            // 11. Pre-seeded demo01 must also pass Step 11 check and submit with external self-arranged unit (organisationId=0)
            var checkSv1 = sv1Client.send("WF_STUDENT_SUBMISSION_CHECK", sv1.token(), null).payload();
            assertTrue(checkSv1.path("qualified").asBoolean(), "Pre-qualified demo01 must pass Step 11 check");
            Response extSub = sv1Client.send("SUBMIT_DOSSIER", sv1.token(),
                    Map.of("roundId", 1L, "organisationId", 0L, "position", "Backend Intern",
                            "description", "[Đơn vị tự liên hệ: Công ty ABC - Đà Nẵng]\nThực tập tự tìm"));
            assertTrue(extSub.success(), "Submitting with organisationId=0 and external unit description must succeed");
            var sv1Dossiers = sv1Client.send("DOSSIERS", sv1.token(), null).payload();
            assertTrue(sv1Dossiers.size() >= 1 && "CHO_GOI_DON_VI".equals(sv1Dossiers.get(0).path("status").asText()),
                    "External unit dossier must enter CHO_GOI_DON_VI");

            System.out.println("PASS STEP 1 & 11 CREDIT ELIGIBILITY SMOKE: class credit entry, threshold comparison, 2-level PDT verification, audit log, RBAC, and Step 11 guard verified.");
        } finally {
            monitoring.close();
        }
    }

    private static Session login(UnifiedSocketClient client, String username) throws Exception {
        Response resp = client.send("LOGIN", "", Map.of("username", username, "password", "Demo@12345"));
        return ProtocolEnvelope.mapper().treeToValue(resp.payload(), Session.class);
    }

    @FunctionalInterface private interface ThrowingCall { void run() throws Exception; }

    private static void assertRejected(ThrowingCall call, String label) {
        try {
            call.run();
        } catch (Exception expected) {
            return;
        }
        throw new AssertionError("Expected rejection for: " + label);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
