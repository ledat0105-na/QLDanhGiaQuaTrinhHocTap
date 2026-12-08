package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DemoWorkflowScenario;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.InMemorySessionStore;
import vn.quanlythuctap.server.monitoring.AuditLogService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.monitoring.MonitoringEvent;
import vn.quanlythuctap.server.notification.AsyncEmailNotificationService;
import vn.quanlythuctap.server.report.BulkExcelImportService;
import vn.quanlythuctap.server.report.ReportExportService;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;

import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Step 4 security audit tests covering all newly added features (4a through 4g).
 */
class NewFeaturesSecurityAuditTest {

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());

    // 4a) Excel import: zip bomb, XXE DOCTYPE/ENTITY, max sheets, max columns, max cell length
    @Test
    void excelImportGuardsZipBombXxeSheetsColumnsAndCellLength() throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        GradeService grades = new GradeService(store, new GradeRepository(new ObjectMapper(), null, null, null));
        BulkExcelImportService svc = new BulkExcelImportService(store, grades);
        Session admin = new InternshipController(store).login("demo_admin", "Demo@12345".toCharArray());

        // 1. Zip bomb: 11 MB of zeros compresses to ~12 KB (< 5 MB compressed limit) but exceeds 10 MB entry limit
        ByteArrayOutputStream bombOut = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bombOut)) {
            zos.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            byte[] zeros = new byte[1024 * 1024];
            for (int i = 0; i < 11; i++) zos.write(zeros);
            zos.closeEntry();
        }
        String bombB64 = Base64.getEncoder().encodeToString(bombOut.toByteArray());
        assertThatThrownBy(() -> svc.importStudents(admin, bombB64, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("zip bomb");

        // 2a. XXE payload inside sheet XML (UTF-8)
        ByteArrayOutputStream xxeUtf8Out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(xxeUtf8Out)) {
            zos.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zos.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><worksheet/>"
                    .getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        String xxeUtf8B64 = Base64.getEncoder().encodeToString(xxeUtf8Out.toByteArray());
        assertThatThrownBy(() -> svc.importStudents(admin, xxeUtf8B64, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("DOCTYPE/ENTITY");

        // 2b. XXE payload inside sheet XML (UTF-16LE with BOM)
        ByteArrayOutputStream xxeUtf16LeOut = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(xxeUtf16LeOut)) {
            zos.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zos.write(new byte[]{(byte) 0xFF, (byte) 0xFE});
            zos.write("<?xml version=\"1.0\" encoding=\"UTF-16\"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><worksheet/>"
                    .getBytes(StandardCharsets.UTF_16LE));
            zos.closeEntry();
        }
        String xxeUtf16LeB64 = Base64.getEncoder().encodeToString(xxeUtf16LeOut.toByteArray());
        assertThatThrownBy(() -> svc.importStudents(admin, xxeUtf16LeB64, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("DOCTYPE/ENTITY");

        // 2c. XXE payload inside sheet XML (UTF-16BE with BOM)
        ByteArrayOutputStream xxeUtf16BeOut = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(xxeUtf16BeOut)) {
            zos.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zos.write(new byte[]{(byte) 0xFE, (byte) 0xFF});
            zos.write("<?xml version=\"1.0\" encoding=\"UTF-16\"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><worksheet/>"
                    .getBytes(StandardCharsets.UTF_16BE));
            zos.closeEntry();
        }
        String xxeUtf16BeB64 = Base64.getEncoder().encodeToString(xxeUtf16BeOut.toByteArray());
        assertThatThrownBy(() -> svc.importStudents(admin, xxeUtf16BeB64, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("DOCTYPE/ENTITY");

        // 3. Too many sheets (> 5)
        String manySheetsB64;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            for (int i = 0; i < 6; i++) wb.createSheet("S" + i);
            wb.write(bos);
            manySheetsB64 = Base64.getEncoder().encodeToString(bos.toByteArray());
        }
        assertThatThrownBy(() -> svc.importStudents(admin, manySheetsB64, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("trang tính");

        // 4. Too many columns (> 50)
        String manyColsB64;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            var s = wb.createSheet("Students");
            s.createRow(0).createCell(0).setCellValue("username");
            var r = s.createRow(1);
            for (int c = 0; c < 55; c++) r.createCell(c).setCellValue("v" + c);
            wb.write(bos);
            manyColsB64 = Base64.getEncoder().encodeToString(bos.toByteArray());
        }
        assertThatThrownBy(() -> svc.importStudents(admin, manyColsB64, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cột");

        // 5. Cell length > 500 -> RowError and commit blocked
        String longCellB64;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            var s = wb.createSheet("Students");
            s.createRow(0).createCell(0).setCellValue("username");
            var r = s.createRow(1);
            r.createCell(0).setCellValue("sv_long_1");
            r.createCell(1).setCellValue("Pass@12345");
            r.createCell(2).setCellValue("A".repeat(550));
            r.createCell(3).setCellValue("sv_long@edu.local");
            r.createCell(4).setCellValue("SVLONG01");
            r.createCell(5).setCellValue("1");
            r.createCell(6).setCellValue("CNTT01");
            r.createCell(7).setCellValue("CNTT");
            r.createCell(8).setCellValue("2003-01-01");
            wb.write(bos);
            longCellB64 = Base64.getEncoder().encodeToString(bos.toByteArray());
        }
        var preview = svc.importStudents(admin, longCellB64, false);
        assertThat(preview.errors()).anyMatch(e -> e.field().equals("fullName") && e.message().contains("500"));
        assertThatThrownBy(() -> svc.importStudents(admin, longCellB64, true))
                .isInstanceOf(BusinessException.class);
    }

    // 4b) Report export: server-side scope filtering, out-of-scope blocked
    @Test
    void reportExportEnforcesServerScopeAndBlocksOutOfScopeAccess() throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        DemoWorkflowScenario.practicing(store, 1, 11);
        DemoWorkflowScenario.practicing(store, 3, 11);
        GradeService grades = new GradeService(store, new GradeRepository(new ObjectMapper(), null, null, null));
        ReportExportService exporter = new ReportExportService(store, grades);
        InternshipController core = new InternshipController(store);

        Session sv1 = core.login("demo01", "Demo@12345".toCharArray());
        Session sv3 = core.login("demo03", "Demo@12345".toCharArray());
        long sv3DossierId = store.listWorkflowDossiers(sv3.accountId()).get(0).id();

        // Student 1 cannot export Student 3's handoff dossier
        assertThatThrownBy(() -> exporter.export(sv1, "HANDOFF", "PDF", null, sv3DossierId))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("không có quyền");

        // Student cannot export GRADES report
        assertThatThrownBy(() -> exporter.export(sv1, "GRADES", "XLSX", 1L, null))
                .isInstanceOf(BusinessException.class);
    }

    // 4c) Session management: ownership check against guessed sessionId + audit log on admin revoke
    @Test
    void sessionRevokeEnforcesOwnershipAndAuditsAdminRevocation(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        InMemorySessionStore sessionStore = new InMemorySessionStore();
        InternshipController core = new InternshipController(store, sessionStore, new LoginRateLimiter());
        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("session-audit.log"))) {
            RequestDispatcher dispatcher = new RequestDispatcher(
                    core, null, null, new ClientSessionManager(), monitoring, new LoginRateLimiter()
            ).withSessionStore(sessionStore);

            Session sv1 = core.login("demo01", "Demo@12345".toCharArray());
            Session sv3 = core.login("demo03", "Demo@12345".toCharArray());
            Session admin = core.login("demo_admin", "Demo@12345".toCharArray());

            String sv3ShortId = sessionStore.listActiveSessions(sv3.accountId(), sv3.token()).get(0).sessionId();

            // sv1 guesses sv3's exact sessionId without accountId (defaults to sv1's own account) -> must NOT revoke sv3!
            Response guessAttempt = dispatcher.dispatch("c1", "127.0.0.1",
                    Request.of("SESSION_REVOKE", sv1.token(), Map.of("sessionId", sv3ShortId)));
            assertThat(guessAttempt.success()).isTrue();
            assertThat(guessAttempt.payload().path("revoked").asBoolean()).isFalse();
            assertThat(sessionStore.resolveAccountId(sv3.token())).isPresent();

            // Admin revokes sv3's session -> succeeds AND writes AUDIT security event without raw token
            Response adminRevoke = dispatcher.dispatch("c-adm", "127.0.0.1",
                    Request.of("SESSION_REVOKE", admin.token(), Map.of("accountId", sv3.accountId(), "sessionId", sv3ShortId)));
            assertThat(adminRevoke.success()).isTrue();
            assertThat(adminRevoke.payload().path("revoked").asBoolean()).isTrue();
            assertThat(sessionStore.resolveAccountId(sv3.token())).isEmpty();

            long deadline = System.currentTimeMillis() + 2000;
            boolean sawAudit = false;
            while (System.currentTimeMillis() < deadline && !sawAudit) {
                sawAudit = monitoring.recentEvents().stream()
                        .anyMatch(e -> e.eventType() == MonitoringEvent.EventType.SECURITY_EVENT
                                && e.safeMetadata().toString().contains("ADMIN_SESSION_REVOKE")
                                && e.safeMetadata().toString().contains("targetAccountId=" + sv3.accountId())
                                && !e.safeMetadata().toString().contains(sv3.token()));
                if (!sawAudit) Thread.sleep(25);
            }
            assertThat(sawAudit).as("Admin revoking another user's session must emit audit event").isTrue();
        }
    }

    // 4d) Email: CR/LF header injection blocked + sensitive secrets redacted in body
    @Test
    void emailNotificationBlocksHeaderInjectionAndRedactsSecretsInBody() throws Exception {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(greenMail.getSmtp().getPort());

        try (AsyncEmailNotificationService svc = new AsyncEmailNotificationService(
                true, "no-reply@quanlythuctap.local", sender, 2, 50)) {
            // Header injection in recipient email -> rejected
            assertThat(svc.enqueue(1L, "victim@edu.local\r\nBcc: attacker@evil.local",
                    AsyncEmailNotificationService.EventKind.DOSSIER_STATUS_CHANGED, "OK", "Body")).isFalse();
            // Header injection in subject -> rejected
            assertThat(svc.enqueue(1L, "victim@edu.local",
                    AsyncEmailNotificationService.EventKind.DOSSIER_STATUS_CHANGED, "Hello\nX-Injected: yes", "Body")).isFalse();

            // Clean email with accidental secret in body -> sent with secrets redacted
            assertThat(svc.enqueue(1L, "student@edu.local",
                    AsyncEmailNotificationService.EventKind.DOSSIER_STATUS_CHANGED,
                    "Cap nhat ho so",
                    "Trang thai moi. password=MySecret123 Authorization: Bearer eyJsecret.jwt.token")).isTrue();

            assertThat(greenMail.waitForIncomingEmail(5000, 1)).isTrue();
            MimeMessage[] msgs = greenMail.getReceivedMessages();
            assertThat(msgs).hasSize(1);
            String body = String.valueOf(msgs[0].getContent());
            assertThat(body).doesNotContain("MySecret123");
            assertThat(body).doesNotContain("eyJsecret.jwt.token");
            assertThat(body).contains("***");
        }
    }

    // 4e) Audit log: redacts before/after values and deeply nested JSON secrets
    @Test
    void auditLogRedactsBeforeAfterAndNestedJsonSecrets() {
        String nestedBefore = "{\"user\":{\"name\":\"demo01\",\"password\":\"BeforePass99\",\"nested\":{\"session_token\":\"tok-before-111\"}}}";
        String nestedAfter = "{\"user\":{\"mat_khau\":\"AfterPass88\",\"auth\":\"Bearer eyJabc.def.ghi\",\"api_key\":\"key-xyz\"}}";

        String safeBefore = AuditLogService.redact(nestedBefore);
        String safeAfter = AuditLogService.redact(nestedAfter);

        assertThat(safeBefore).doesNotContain("BeforePass99").doesNotContain("tok-before-111").contains("***").contains("demo01");
        assertThat(safeAfter).doesNotContain("AfterPass88").doesNotContain("eyJabc.def.ghi").doesNotContain("key-xyz").contains("***");
    }

    // 4f & 4g) Unauthenticated HANDSHAKE/PING minimal fields + rate limit; OPS_METRICS admin-only + zero PII
    @Test
    void handshakeMinimalFieldsAndRateLimitedAndOpsMetricsZeroPii(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();
        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("sec-ops.log"))) {
            RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring)
                    .withHandshakeRateLimit(3);

            // 4f: 3 calls allowed, 4th call from same IP is RATE_LIMITED
            Set<String> allowedKeys = Set.of("pong", "serverTime", "serverVersion", "protocolVersion", "minClientVersion", "compatible", "message");
            for (int i = 0; i < 3; i++) {
                Response r = dispatcher.dispatch("c-hs", "10.0.0.5",
                        Request.of("HANDSHAKE", "", Map.of("clientVersion", "1.0.0")));
                assertThat(r.success()).isTrue();
                r.payload().fieldNames().forEachRemaining(k -> assertThat(allowedKeys).contains(k));
            }
            Response rateLimited = dispatcher.dispatch("c-hs", "10.0.0.5",
                    Request.of("HANDSHAKE", "", Map.of("clientVersion", "1.0.0")));
            assertThat(rateLimited.success()).isFalse();
            assertThat(rateLimited.errorCode()).isEqualTo("RATE_LIMITED");

            // 4g: OPS_METRICS admin-only + zero PII
            Session sv = core.login("demo01", "Demo@12345".toCharArray());
            Session admin = core.login("demo_admin", "Demo@12345".toCharArray());

            Response svMetrics = dispatcher.dispatch("c-sv", "10.0.0.9", Request.of("OPS_METRICS", sv.token(), Map.of()));
            assertThat(svMetrics.success()).isFalse();
            assertThat(svMetrics.errorCode()).isEqualTo("FORBIDDEN");

            Response admMetrics = dispatcher.dispatch("c-adm", "10.0.0.9", Request.of("OPS_METRICS", admin.token(), Map.of()));
            assertThat(admMetrics.success()).isTrue();
            String metricsJson = ProtocolEnvelope.mapper().writeValueAsString(admMetrics.payload());
            assertThat(metricsJson).doesNotContain("demo01").doesNotContain("demo_admin")
                    .doesNotContain("@").doesNotContain("10.0.0.").doesNotContain(admin.token());

            // 4c: 100 clients behind same NAT IP connecting within 10s must NOT be falsely rate-limited under default (300/min)
            RequestDispatcher defaultDispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring);
            for (int i = 0; i < 100; i++) {
                Response natResp = defaultDispatcher.dispatch("nat-" + i, "192.168.50.1",
                        Request.of("HANDSHAKE", "", Map.of("clientVersion", "1.0.0")));
                assertThat(natResp.success()).as("NAT client #" + i + " must succeed").isTrue();
            }
        }
    }
}
