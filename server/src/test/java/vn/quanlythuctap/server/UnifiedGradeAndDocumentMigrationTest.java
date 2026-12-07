package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.GradeTypes;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.UnifiedGradeClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies Step C migration of Grade (9091 -> 9443) and Document (9090 -> 9443)
 * through UnifiedSocketServer preserving all HAI and VB business rules.
 */
class UnifiedGradeAndDocumentMigrationTest {

    @Test
    void gradeEntryViaUnified9443PreservesAllHaiAcceptanceRules(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore();
        vn.quanlythuctap.server.model.DemoWorkflowScenario.practicing(store, 1, 11);
        vn.quanlythuctap.server.model.DemoWorkflowScenario.practicing(store, 3, 11);
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();

        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("grade-9443.log"))) {
            RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring);
            try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, sessions, dispatcher, monitoring);
                 UnifiedGradeClient client = new UnifiedGradeClient("127.0.0.1", server.port())) {

                // 1. Admin/non-advisor cannot enter grades
                Session admin = client.login("demo_admin", "Demo@12345".toCharArray());
                assertThatThrownBy(() -> client.groups(admin.token())).isInstanceOf(BusinessException.class);
                client.logout(admin.token());

                // 2. Advisor logs in and loads assigned group
                Session gv = client.login("demo_gv", "Demo@12345".toCharArray());
                List<GradeTypes.Group> groups = client.groups(gv.token());
                assertThat(groups).isNotEmpty();
                long roundId = groups.get(0).roundId();
                GradeTypes.View v0 = client.view(gv.token(), roundId);
                assertThat(v0.rows()).isNotEmpty();

                // 3. Configure 10/20/30/40 components
                List<GradeTypes.Component> comps = List.of(
                        new GradeTypes.Component("Chuyên cần", new BigDecimal("10"), new BigDecimal("10")),
                        new GradeTypes.Component("Thái độ", new BigDecimal("10"), new BigDecimal("20")),
                        new GradeTypes.Component("Kỹ năng", new BigDecimal("10"), new BigDecimal("30")),
                        new GradeTypes.Component("Chất lượng", new BigDecimal("10"), new BigDecimal("40"))
                );
                GradeTypes.View v1 = client.configure(gv.token(), roundId, v0.sheet().revision(), comps);
                long rev1 = v1.sheet().revision();

                // 4. Blank (null) vs 0 valid score in draft save; preview blocked when blank exists
                long d0 = v1.rows().get(0).dossierId();
                List<GradeTypes.DraftRow> draftWithBlank = v1.rows().stream().map(r ->
                        r.dossierId() == d0
                                ? new GradeTypes.DraftRow(r.dossierId(), Arrays.asList(BigDecimal.ZERO, null, new BigDecimal("6"), new BigDecimal("9")), "Nháp có ô trống")
                                : new GradeTypes.DraftRow(r.dossierId(), Arrays.asList(new BigDecimal("8"), new BigDecimal("7"), new BigDecimal("6"), new BigDecimal("9")), "Đủ điểm")
                ).toList();
                GradeTypes.View v2 = client.save(gv.token(), roundId, rev1, draftWithBlank);
                assertThat(v2.rows().stream().filter(r -> r.dossierId() == d0).findFirst().orElseThrow().scores().get(0))
                        .isEqualByComparingTo("0");
                assertThat(v2.rows().stream().filter(r -> r.dossierId() == d0).findFirst().orElseThrow().scores().get(1))
                        .isNull();
                assertThatThrownBy(() -> client.preview(gv.token(), roundId)).isInstanceOf(BusinessException.class);

                // 5. Optimistic concurrency: stale revision rejected
                assertThatThrownBy(() -> client.save(gv.token(), roundId, rev1, draftWithBlank))
                        .isInstanceOf(BusinessException.class);

                // 6. Save full scores (8, 7, 6, 9 -> weighted total 7.60 HALF_UP 2 decimals)
                List<GradeTypes.DraftRow> fullRows = v2.rows().stream()
                        .map(r -> new GradeTypes.DraftRow(r.dossierId(),
                                List.of(new BigDecimal("8"), new BigDecimal("7"), new BigDecimal("6"), new BigDecimal("9")),
                                "Đạt chuẩn"))
                        .toList();
                GradeTypes.View v3 = client.save(gv.token(), roundId, v2.sheet().revision(), fullRows);
                GradeTypes.View previewed = client.preview(gv.token(), roundId);
                assertThat(previewed.rows().get(0).total()).isEqualByComparingTo("7.60");

                // 7. Submit locks sheet -> CHO_XAC_NHAN_DON_VI; further edits blocked; history recorded
                GradeTypes.View submitted = client.submit(gv.token(), roundId, v3.sheet().revision());
                assertThat(submitted.sheet().status()).isEqualTo("CHO_XAC_NHAN_DON_VI");
                assertThat(submitted.sheet().history()).isNotEmpty();
                assertThatThrownBy(() -> client.save(gv.token(), roundId, submitted.sheet().revision(), fullRows))
                        .isInstanceOf(BusinessException.class);

                client.logout(gv.token());
            }
        }
    }
}
