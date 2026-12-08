package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.UnifiedEvidenceClient;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.*;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Step D verification: chunked socket evidence upload & download over UnifiedSocketServer (9443).
 * Tests multi-chunk (>1 frame/chunk), bad SHA-256, missing/duplicate chunks, >20MB oversize,
 * forbidden file extension, unauthorized download, and path traversal filenames.
 */
class SocketEvidenceTransferTest {

    private record Fixture(UnifiedSocketServer server, UnifiedSocketClient client, MonitoringEngine monitoring,
                           long dossierId, String student1Token, String student2Token, String pdtToken) implements AutoCloseable {
        @Override
        public void close() throws Exception {
            client.close();
            server.close();
            monitoring.close();
        }
    }

    private Fixture createFixture(Path tempDir) throws Exception {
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
        ClientSessionManager sessions = new ClientSessionManager();
        MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("evidence-test.log"));
        RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring)
                .withWorkflowServices(store, process, extensions, evidence, tracking);
        UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, sessions, dispatcher, monitoring);
        UnifiedSocketClient client = new UnifiedSocketClient("127.0.0.1", server.port());

        String sv1 = login(client, "demo01");
        String sv2 = login(client, "demo02");
        String pdt = login(client, "demo_pdt");
        long dossierId = store.listWorkflowDossiers(1L).get(0).id();
        return new Fixture(server, client, monitoring, dossierId, sv1, sv2, pdt);
    }

    private static String login(UnifiedSocketClient client, String user) throws Exception {
        Response r = client.send("LOGIN", "", Map.of("username", user, "password", "Demo@12345"));
        assertThat(r.success()).isTrue();
        return r.payload().path("token").asText();
    }

    private static String sha256(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    @Test
    void multiChunkFileLargerThanOneChunkUploadsAndDownloadsWithExactIntegrity(@TempDir Path tempDir) throws Exception {
        try (Fixture f = createFixture(tempDir)) {
            // 2.5 MB random payload -> splits into 3 chunks (1 MB + 1 MB + 0.5 MB)
            byte[] payload = new byte[2_500_000];
            new Random(42).nextBytes(payload);

            JsonNode asset = UnifiedEvidenceClient.uploadBytes(
                    f.client(), f.student1Token(), "ho-so", f.dossierId(),
                    "bao-cao-thuc-tap.pdf", "BAO_CAO", payload, UnifiedEvidenceClient.DEFAULT_CHUNK_BYTES);

            String uuid = asset.path("id").asText();
            assertThat(uuid).matches("[0-9a-fA-F-]{36}");
            assertThat(asset.path("size").asLong()).isEqualTo(payload.length);
            assertThat(asset.path("sha256").asText()).isEqualTo(sha256(payload));

            // Authorized student & PDT can download byte-for-byte
            byte[] downloadedByStudent = UnifiedEvidenceClient.downloadBytes(
                    f.client(), f.student1Token(), "ho-so", f.dossierId(), uuid);
            assertThat(downloadedByStudent).isEqualTo(payload);

            byte[] downloadedByPdt = UnifiedEvidenceClient.downloadBytes(
                    f.client(), f.pdtToken(), "ho-so", f.dossierId(), uuid);
            assertThat(downloadedByPdt).isEqualTo(payload);

            // Unauthorized student (demo02) MUST be rejected by server on download
            assertThatThrownBy(() -> UnifiedEvidenceClient.downloadBytes(
                    f.client(), f.student2Token(), "ho-so", f.dossierId(), uuid))
                    .isInstanceOf(BusinessException.class);
        }
    }

    @Test
    void rejectsWrongSha256MissingChunkDuplicateChunkOversizeForbiddenTypeAndPathTraversal(@TempDir Path tempDir) throws Exception {
        try (Fixture f = createFixture(tempDir)) {
            byte[] part0 = "Phan dau cua tep minh chung ".getBytes(StandardCharsets.UTF_8);
            byte[] part1 = "Phan hai cua tep minh chung.".getBytes(StandardCharsets.UTF_8);
            byte[] full = new byte[part0.length + part1.length];
            System.arraycopy(part0, 0, full, 0, part0.length);
            System.arraycopy(part1, 0, full, part0.length, part1.length);

            // 1. Wrong SHA-256 rejected on COMPLETE
            String fakeSha = "0".repeat(64);
            Response initBadHash = f.client().send("EVIDENCE_UPLOAD_INIT", f.student1Token(), Map.of(
                    "resource", "ho-so", "id", f.dossierId(), "filename", "minh-chung.txt",
                    "category", "PHU_LUC", "totalSize", full.length, "totalChunks", 1, "sha256", fakeSha));
            String upBadHash = initBadHash.payload().path("uploadId").asText();
            f.client().send("EVIDENCE_UPLOAD_CHUNK", f.student1Token(), Map.of(
                    "uploadId", upBadHash, "chunkIndex", 0, "dataBase64", Base64.getEncoder().encodeToString(full)));
            assertThatThrownBy(() -> f.client().send("EVIDENCE_UPLOAD_COMPLETE", f.student1Token(), Map.of("uploadId", upBadHash)))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("SHA-256");

            // 2. Missing chunk rejected on COMPLETE
            Response initMissing = f.client().send("EVIDENCE_UPLOAD_INIT", f.student1Token(), Map.of(
                    "resource", "ho-so", "id", f.dossierId(), "filename", "thieu-manh.txt",
                    "category", "PHU_LUC", "totalSize", full.length, "totalChunks", 2, "sha256", sha256(full)));
            String upMissing = initMissing.payload().path("uploadId").asText();
            f.client().send("EVIDENCE_UPLOAD_CHUNK", f.student1Token(), Map.of(
                    "uploadId", upMissing, "chunkIndex", 0, "dataBase64", Base64.getEncoder().encodeToString(part0)));
            assertThatThrownBy(() -> f.client().send("EVIDENCE_UPLOAD_COMPLETE", f.student1Token(), Map.of("uploadId", upMissing)))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("Thiếu mảnh");

            // 3. Duplicate chunk rejected on CHUNK
            Response initDup = f.client().send("EVIDENCE_UPLOAD_INIT", f.student1Token(), Map.of(
                    "resource", "ho-so", "id", f.dossierId(), "filename", "trung-manh.txt",
                    "category", "PHU_LUC", "totalSize", full.length, "totalChunks", 2, "sha256", sha256(full)));
            String upDup = initDup.payload().path("uploadId").asText();
            f.client().send("EVIDENCE_UPLOAD_CHUNK", f.student1Token(), Map.of(
                    "uploadId", upDup, "chunkIndex", 0, "dataBase64", Base64.getEncoder().encodeToString(part0)));
            assertThatThrownBy(() -> f.client().send("EVIDENCE_UPLOAD_CHUNK", f.student1Token(), Map.of(
                    "uploadId", upDup, "chunkIndex", 0, "dataBase64", Base64.getEncoder().encodeToString(part0))))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("trùng");

            // 4. Oversize file (> 20 MB) rejected on INIT
            assertThatThrownBy(() -> f.client().send("EVIDENCE_UPLOAD_INIT", f.student1Token(), Map.of(
                    "resource", "ho-so", "id", f.dossierId(), "filename", "qua-lon.pdf",
                    "category", "BAO_CAO", "totalSize", 21L * 1024 * 1024, "totalChunks", 21, "sha256", sha256(full))))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("20 MB");

            // 5. Forbidden file extension (.exe) rejected on INIT
            assertThatThrownBy(() -> f.client().send("EVIDENCE_UPLOAD_INIT", f.student1Token(), Map.of(
                    "resource", "ho-so", "id", f.dossierId(), "filename", "virus.exe",
                    "category", "PHU_LUC", "totalSize", full.length, "totalChunks", 1, "sha256", sha256(full))))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("Định dạng tệp");

            // 6. Path traversal filename (../) rejected on INIT
            assertThatThrownBy(() -> f.client().send("EVIDENCE_UPLOAD_INIT", f.student1Token(), Map.of(
                    "resource", "ho-so", "id", f.dossierId(), "filename", "../../etc/passwd.pdf",
                    "category", "PHU_LUC", "totalSize", full.length, "totalChunks", 1, "sha256", sha256(full))))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("đường dẫn");
        }
    }
}
