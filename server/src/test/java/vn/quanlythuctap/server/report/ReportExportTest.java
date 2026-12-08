package vn.quanlythuctap.server.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 2.1 verification: PDF & Excel report export over socket with Vietnamese diacritics,
 * exact row data, RBAC/scope enforcement, and Excel formula-injection protection.
 */
class ReportExportTest {

    private RequestDispatcher buildDispatcher() throws Exception {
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
        return new RequestDispatcher(core, docSvc, gradeSvc, sessions, SocketEventListener.NOOP)
                .withWorkflowServices(store, process, extensions, evidence, tracking);
    }

    private String login(RequestDispatcher d, String user) {
        Response r = d.dispatch("c-rep", "127.0.0.1", Request.of("LOGIN", "", Map.of("username", user, "password", "Demo@12345")));
        assertThat(r.success()).isTrue();
        return r.payload().path("token").asText();
    }

    @Test
    void exportsDossiersGradesAndHandoffToPdfAndExcelWithVietnameseAndRbac() throws Exception {
        RequestDispatcher d = buildDispatcher();
        String pdtToken = login(d, "demo_pdt");
        String gvToken = login(d, "demo_gv");
        String sv1Token = login(d, "demo01");
        String sv2Token = login(d, "demo02");

        // 1. DOSSIERS -> XLSX (PDT sees dossiers with Vietnamese names intact)
        Response dossiersXlsx = d.dispatch("c-rep", "127.0.0.1", Request.of("REPORT_EXPORT", pdtToken,
                Map.of("type", "DOSSIERS", "format", "XLSX")));
        assertThat(dossiersXlsx.success()).isTrue();
        byte[] xlsxBytes = Base64.getDecoder().decode(dossiersXlsx.payload().path("dataBase64").asText());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
            var sheet = wb.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).contains("DANH SÁCH HỒ SƠ THỰC TẬP");
            assertThat(sheet.getRow(2).getCell(2).getStringCellValue()).isEqualTo("Họ và tên");
            assertThat(sheet.getLastRowNum()).isGreaterThanOrEqualTo(4);
            assertThat(sheet.getRow(3).getCell(2).getStringCellValue()).contains("Sinh viên mẫu");
        }

        // 2. DOSSIERS -> PDF (valid PDF header + extractable Vietnamese text)
        Response dossiersPdf = d.dispatch("c-rep", "127.0.0.1", Request.of("REPORT_EXPORT", pdtToken,
                Map.of("type", "DOSSIERS", "format", "PDF")));
        assertThat(dossiersPdf.success()).isTrue();
        byte[] pdfBytes = Base64.getDecoder().decode(dossiersPdf.payload().path("dataBase64").asText());
        assertThat(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("DANH SÁCH HỒ SƠ THỰC TẬP");
            assertThat(text).contains("Sinh viên mẫu");
        }

        // 3. GRADES -> PDF & XLSX (advisor allowed; PDT/admin denied by GradeService RBAC)
        JsonNode groups = d.dispatch("c-rep", "127.0.0.1", Request.of("GRADE_GROUPS", gvToken, Map.of())).payload();
        long roundId = groups.get(0).path("roundId").asLong();
        Response gradesPdf = d.dispatch("c-rep", "127.0.0.1", Request.of("REPORT_EXPORT", gvToken,
                Map.of("type", "GRADES", "format", "PDF", "roundId", roundId)));
        assertThat(gradesPdf.success()).isTrue();
        assertThat(gradesPdf.payload().path("filename").asText()).endsWith(".pdf");

        Response gradesDenied = d.dispatch("c-rep", "127.0.0.1", Request.of("REPORT_EXPORT", pdtToken,
                Map.of("type", "GRADES", "format", "XLSX", "roundId", roundId)));
        assertThat(gradesDenied.success()).isFalse();

        // 4. HANDOFF -> PDF (student1 allowed for own dossier; student2 denied!)
        JsonNode sv1Dossiers = d.dispatch("c-rep", "127.0.0.1", Request.of("DOSSIERS", sv1Token, Map.of())).payload();
        long sv1DossierId = sv1Dossiers.get(0).path("id").asLong();
        Response handoffOk = d.dispatch("c-rep", "127.0.0.1", Request.of("REPORT_EXPORT", sv1Token,
                Map.of("type", "HANDOFF", "format", "PDF", "dossierId", sv1DossierId)));
        assertThat(handoffOk.success()).isTrue();

        Response handoffDenied = d.dispatch("c-rep", "127.0.0.1", Request.of("REPORT_EXPORT", sv2Token,
                Map.of("type", "HANDOFF", "format", "PDF", "dossierId", sv1DossierId)));
        assertThat(handoffDenied.success()).isFalse();

        // 5. Excel formula injection neutralization
        assertThat(ReportExportService.sanitizeExcelCell("=CMD|' /C calc'!A0")).startsWith("'");
        assertThat(ReportExportService.sanitizeExcelCell("+1+1")).startsWith("'");
        assertThat(ReportExportService.sanitizeExcelCell("-2+3")).startsWith("'");
        assertThat(ReportExportService.sanitizeExcelCell("@SUM(A1:A2)")).startsWith("'");
        assertThat(ReportExportService.sanitizeExcelCell("Nguyễn Văn Ánh")).isEqualTo("Nguyễn Văn Ánh");
    }
}
