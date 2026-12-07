package vn.quanlythuctap.server.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 2.5 verification: Bulk Excel import for students & grades with preview,
 * per-row error reporting, atomic commit, formula injection rejection, RBAC, and blank != 0.
 */
class BulkExcelImportTest {

    private RequestDispatcher buildDispatcher(DemoStore store) throws Exception {
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        TrackingStore tracking = TrackingConfig.create("demo", store, null, null, null);
        WorkflowProcessService process = new WorkflowProcessService(store, store.documents(), tracking);
        WorkflowExtensions extensions = new WorkflowExtensions(store, process);
        WorkflowEvidence evidence = new WorkflowEvidence(store, process);
        return new RequestDispatcher(core, docSvc, gradeSvc, new ClientSessionManager(), SocketEventListener.NOOP)
                .withWorkflowServices(store, process, extensions, evidence, tracking);
    }

    private static String toBase64Xlsx(List<List<String>> rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            var sheet = wb.createSheet("Data");
            for (int r = 0; r < rows.size(); r++) {
                var row = sheet.createRow(r);
                var cols = rows.get(r);
                for (int c = 0; c < cols.size(); c++) {
                    String val = cols.get(c);
                    if (val != null) row.createCell(c).setCellValue(val);
                }
            }
            wb.write(out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        }
    }

    private String login(RequestDispatcher d, String user) {
        Response r = d.dispatch("c-imp", "127.0.0.1", Request.of("LOGIN", "", Map.of("username", user, "password", "Demo@12345")));
        assertThat(r.success()).isTrue();
        return r.payload().path("token").asText();
    }

    @Test
    void studentExcelImportPreviewsDetectsFormulaInjectionAndCommitsAtomically() throws Exception {
        DemoAcademicCatalogStore catalog = new DemoAcademicCatalogStore();
        DemoStore store = new DemoStore(catalog);
        RequestDispatcher d = buildDispatcher(store);
        String adminToken = login(d, "demo_admin");
        String svToken = login(d, "demo01");

        // 1. Bad sheet with formula injection -> preview lists errors; commit rejected atomically (0 written)
        String badXlsx = toBase64Xlsx(List.of(
                List.of("username", "password", "fullName", "email", "studentCode", "facultyId", "className", "major", "birthDate"),
                List.of("bulk_ok1", "Pass1234", "Nguyễn Văn Một", "m1@example.invalid", "SVBK01", "1", "CTK1", "CNTT", "2004-01-01"),
                List.of("bulk_bad", "Pass1234", "=CMD|' /C calc'!A0", "bad@example.invalid", "SVBK02", "1", "CTK1", "CNTT", "2004-01-02")
        ));
        Response previewBad = d.dispatch("c-imp", "127.0.0.1", Request.of("IMPORT_STUDENTS_EXCEL", adminToken,
                Map.of("dataBase64", badXlsx, "commit", false)));
        assertThat(previewBad.success()).isTrue();
        assertThat(previewBad.payload().path("errors").size()).isGreaterThanOrEqualTo(1);
        assertThat(previewBad.payload().path("committed").asBoolean()).isFalse();

        Response commitBad = d.dispatch("c-imp", "127.0.0.1", Request.of("IMPORT_STUDENTS_EXCEL", adminToken,
                Map.of("dataBase64", badXlsx, "commit", true)));
        assertThat(commitBad.success()).isFalse();
        assertThat(store.byUsername("bulk_ok1")).isNull(); // atomic: even row 1 NOT written

        // 2. Clean sheet -> preview does not write; commit writes all
        String goodXlsx = toBase64Xlsx(List.of(
                List.of("username", "password", "fullName", "email", "studentCode", "facultyId", "className", "major", "birthDate"),
                List.of("bulk_ok1", "Pass1234", "Nguyễn Văn Một", "m1@example.invalid", "SVBK01", "1", "CTK1", "CNTT", "2004-01-01"),
                List.of("bulk_ok2", "Pass1234", "Trần Thị Hai", "m2@example.invalid", "SVBK02", "1", "CTK1", "CNTT", "2004-02-02")
        ));
        // Student role blocked
        assertThat(d.dispatch("c-imp", "127.0.0.1", Request.of("IMPORT_STUDENTS_EXCEL", svToken,
                Map.of("dataBase64", goodXlsx, "commit", true))).success()).isFalse();

        Response commitOk = d.dispatch("c-imp", "127.0.0.1", Request.of("IMPORT_STUDENTS_EXCEL", adminToken,
                Map.of("dataBase64", goodXlsx, "commit", true)));
        assertThat(commitOk.success()).isTrue();
        assertThat(commitOk.payload().path("importedCount").asInt()).isEqualTo(2);
        assertThat(store.byUsername("bulk_ok1")).isNotNull();
        assertThat(store.byUsername("bulk_ok2")).isNotNull();
    }

    @Test
    void gradeExcelImportDistinguishesBlankFromZeroAndCommitsAtomically() throws Exception {
        DemoAcademicCatalogStore catalog = new DemoAcademicCatalogStore();
        DemoStore store = new DemoStore(catalog);
        DemoWorkflowScenario.practicing(store, 1, 11);
        DemoWorkflowScenario.practicing(store, 3, 11);
        RequestDispatcher d = buildDispatcher(store);
        String gvToken = login(d, "demo_gv");

        JsonNode groups = d.dispatch("c-imp", "127.0.0.1", Request.of("GRADE_GROUPS", gvToken, Map.of())).payload();
        long roundId = groups.get(0).path("roundId").asLong();
        JsonNode view0 = d.dispatch("c-imp", "127.0.0.1", Request.of("GRADE_VIEW", gvToken, Map.of("roundId", roundId))).payload();
        long rev0 = view0.path("sheet").path("revision").asLong();
        JsonNode configured = d.dispatch("c-imp", "127.0.0.1", Request.of("GRADE_CONFIGURE", gvToken, Map.of(
                "roundId", roundId, "revision", rev0,
                "components", List.of(
                        Map.of("name", "Quá trình", "maximum", 10, "weight", 40),
                        Map.of("name", "Báo cáo", "maximum", 10, "weight", 60)
                )))).payload();
        long rev1 = configured.path("sheet").path("revision").asLong();
        long d0 = configured.path("rows").get(0).path("dossierId").asLong();

        // Row with 0 in col 1 and blank ("") in col 2 -> 0 must stay 0, blank must stay null!
        String gradeXlsx = toBase64Xlsx(List.of(
                List.of("dossierId", "score1", "score2", "comments"),
                List.of(String.valueOf(d0), "0", "", "Điểm 0 hợp lệ, ô 2 để trống")
        ));
        Response commit = d.dispatch("c-imp", "127.0.0.1", Request.of("IMPORT_GRADES_EXCEL", gvToken,
                Map.of("roundId", roundId, "revision", rev1, "dataBase64", gradeXlsx, "commit", true)));
        assertThat(commit.success()).isTrue();

        JsonNode afterView = d.dispatch("c-imp", "127.0.0.1", Request.of("GRADE_VIEW", gvToken, Map.of("roundId", roundId))).payload();
        JsonNode row0 = afterView.path("rows").get(0);
        assertThat(new BigDecimal(row0.path("scores").get(0).asText())).isEqualByComparingTo("0");
        assertThat(row0.path("scores").get(1).isNull()).isTrue();
    }
}
