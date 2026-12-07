package vn.quanlythuctap.server.report;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.GradeTypes;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.WorkflowPipeline;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.DossierItem;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Server-side PDF (OpenPDF + embedded Unicode font) and Excel (Apache POI) report exporter.
 * Enforces role/faculty/ownership scope on the server before generating any document and
 * neutralizes Excel formula injection on string cells.
 */
public final class ReportExportService {
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String[] EMBEDDED_FONT_PATHS = {
            "org/liberationfonts/truetype/LiberationSans-Regular.ttf",
            "com/lowagie/text/pdf/fonts/LiberationSans-Regular.ttf",
            "fonts/LiberationSans-Regular.ttf",
            "C:/Windows/Fonts/arial.ttf",
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
    };

    public record ExportResult(String filename, String contentType, long size, String sha256, String dataBase64) {}

    private final WorkflowStore store;
    private final GradeService gradeService;

    public ReportExportService(WorkflowStore store, GradeService gradeService) {
        this.store = store;
        this.gradeService = gradeService;
    }

    public ExportResult export(Session actor, String type, String format, Long roundId, Long dossierId) throws Exception {
        if (actor == null) throw new BusinessException("Chưa đăng nhập.");
        String normType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        String normFmt = format == null ? "" : format.trim().toUpperCase(Locale.ROOT);
        if (!List.of("PDF", "XLSX").contains(normFmt)) {
            throw new BusinessException("Định dạng xuất chỉ hỗ trợ PDF hoặc XLSX.");
        }

        String title;
        List<String> headers;
        List<List<String>> rows = new ArrayList<>();
        String baseFileName;

        switch (normType) {
            case "DOSSIERS" -> {
                List<DossierItem> items = store.listWorkflowDossiers(actor.accountId());
                if (roundId != null && roundId > 0) {
                    items = items.stream().filter(d -> d.roundId() == roundId).toList();
                }
                title = "DANH SÁCH HỒ SƠ THỰC TẬP" + (roundId != null && roundId > 0 ? " (ĐỢT #" + roundId + ")" : "");
                headers = List.of("Mã HS", "Mã SV", "Họ và tên", "Đợt thực tập", "Đơn vị thực tập", "Vị trí", "Trạng thái", "GVHD");
                for (DossierItem d : items) {
                    rows.add(List.of(
                            String.valueOf(d.id()),
                            safe(d.studentCode()),
                            safe(d.studentName()),
                            safe(d.roundName()),
                            safe(d.organisationName()),
                            safe(d.position()),
                            safe(d.status()),
                            safe(d.advisorName())
                    ));
                }
                baseFileName = "danh-sach-ho-so" + (roundId != null && roundId > 0 ? "-dot-" + roundId : "");
            }
            case "GRADES" -> {
                if (gradeService == null) throw new BusinessException("Dịch vụ điểm chưa sẵn sàng.");
                if (roundId == null || roundId <= 0) throw new BusinessException("Cần chọn đợt thực tập để xuất bảng điểm.");
                // Enforces advisor ownership via GradeService.view
                GradeTypes.View view = gradeService.view(actor, roundId);
                title = "BẢNG ĐIỂM THỰC TẬP · " + safe(view.group().name());
                List<String> hdr = new ArrayList<>(List.of("Mã HS", "Mã SV", "Họ và tên"));
                for (GradeTypes.Component c : view.sheet().components()) {
                    hdr.add(c.name() + " (" + c.weight() + "%)");
                }
                hdr.add("Tổng điểm");
                hdr.add("Nhận xét");
                headers = List.copyOf(hdr);
                for (GradeTypes.Row r : view.rows()) {
                    List<String> line = new ArrayList<>();
                    line.add(String.valueOf(r.dossierId()));
                    line.add(safe(r.studentCode()));
                    line.add(safe(r.studentName()));
                    for (int i = 0; i < view.sheet().components().size(); i++) {
                        var sc = (r.scores() != null && i < r.scores().size()) ? r.scores().get(i) : null;
                        line.add(sc == null ? "" : sc.toPlainString());
                    }
                    line.add(r.total() == null ? "" : r.total().toPlainString());
                    line.add(safe(r.comments()));
                    rows.add(line);
                }
                baseFileName = "bang-diem-dot-" + roundId;
            }
            case "HANDOFF" -> {
                if (dossierId == null || dossierId <= 0) throw new BusinessException("Cần chọn mã hồ sơ để xuất biên bản bàn giao.");
                DossierItem item = store.listWorkflowDossiers(actor.accountId()).stream()
                        .filter(d -> d.id() == dossierId)
                        .findFirst()
                        .orElseThrow(() -> new BusinessException("Bạn không có quyền truy cập hoặc không tìm thấy hồ sơ #" + dossierId + "."));
                WorkflowPipeline.State state = store.pipeline().read(WorkflowPipeline.dossier(dossierId));
                title = "BIÊN BẢN BÀN GIAO HỒ SƠ THỰC TẬP #" + dossierId + " · " + safe(item.studentName());
                headers = List.of("Thời gian", "Người chuyển", "Từ giai đoạn", "Hành động", "Đến giai đoạn", "Ghi chú");
                for (WorkflowPipeline.Transfer t : state.transfers()) {
                    rows.add(List.of(
                            safe(t.at()),
                            safe(t.senderName()),
                            safe(t.fromStage()),
                            safe(t.action()),
                            safe(t.toStage()),
                            safe(t.note())
                    ));
                }
                if (rows.isEmpty()) {
                    rows.add(List.of(
                            item.submittedAt() == null ? "" : TS.format(item.submittedAt()),
                            safe(item.studentName()), "SINH_VIEN", "NOP_HO_SO", safe(item.status()), safe(item.position())
                    ));
                }
                baseFileName = "bien-ban-ban-giao-hs-" + dossierId;
            }
            default -> throw new BusinessException("Loại báo cáo không được hỗ trợ: " + type);
        }

        byte[] bytes = "PDF".equals(normFmt)
                ? renderPdf(title, actor.name(), headers, rows)
                : renderExcel(title, headers, rows);
        String ext = "PDF".equals(normFmt) ? ".pdf" : ".xlsx";
        String contentType = "PDF".equals(normFmt)
                ? "application/pdf"
                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        return new ExportResult(baseFileName + ext, contentType, bytes.length, sha, Base64.getEncoder().encodeToString(bytes));
    }

    private byte[] renderPdf(String title, String exportedBy, List<String> headers, List<List<String>> rows) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 28, 28, 28, 28);
        PdfWriter.getInstance(doc, out);
        doc.open();

        BaseFont baseFont = loadUnicodeBaseFont();
        Font titleFont = new Font(baseFont, 14, Font.BOLD, new Color(20, 45, 90));
        Font metaFont = new Font(baseFont, 9, Font.NORMAL, Color.DARK_GRAY);
        Font headerFont = new Font(baseFont, 9, Font.BOLD, Color.WHITE);
        Font cellFont = new Font(baseFont, 8.5f, Font.NORMAL, Color.BLACK);

        Paragraph pTitle = new Paragraph(title, titleFont);
        pTitle.setAlignment(Element.ALIGN_CENTER);
        pTitle.setSpacingAfter(4);
        doc.add(pTitle);

        Paragraph pMeta = new Paragraph("Người xuất: " + safe(exportedBy) + " · Thời gian: " + TS.format(LocalDateTime.now()), metaFont);
        pMeta.setAlignment(Element.ALIGN_CENTER);
        pMeta.setSpacingAfter(12);
        doc.add(pMeta);

        PdfPTable table = new PdfPTable(headers.size());
        table.setWidthPercentage(100);
        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, headerFont));
            cell.setBackgroundColor(new Color(30, 64, 130));
            cell.setPadding(6);
            table.addCell(cell);
        }
        for (List<String> row : rows) {
            for (String v : row) {
                PdfPCell cell = new PdfPCell(new Phrase(safe(v), cellFont));
                cell.setPadding(5);
                table.addCell(cell);
            }
        }
        doc.add(table);
        doc.close();
        return out.toByteArray();
    }

    private byte[] renderExcel(String title, List<String> headers, List<List<String>> rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("BaoCao");
            Row titleRow = sheet.createRow(0);
            titleRow.createCell(0).setCellValue(sanitizeExcelCell(title));

            CellStyle headerStyle = wb.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            org.apache.poi.ss.usermodel.Font hFont = wb.createFont();
            hFont.setBold(true);
            hFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(hFont);

            Row headerRow = sheet.createRow(2);
            for (int c = 0; c < headers.size(); c++) {
                Cell cell = headerRow.createCell(c);
                cell.setCellValue(sanitizeExcelCell(headers.get(c)));
                cell.setCellStyle(headerStyle);
            }
            for (int r = 0; r < rows.size(); r++) {
                Row row = sheet.createRow(r + 3);
                List<String> values = rows.get(r);
                for (int c = 0; c < values.size(); c++) {
                    row.createCell(c).setCellValue(sanitizeExcelCell(values.get(c)));
                }
            }
            for (int c = 0; c < headers.size(); c++) {
                sheet.setColumnWidth(c, 5500);
            }
            wb.write(out);
            return out.toByteArray();
        }
    }

    /** Prevents spreadsheet formula injection (CSV/Excel injection) on user-controlled strings. */
    public static String sanitizeExcelCell(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        char first = raw.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + raw;
        }
        return raw;
    }

    private static BaseFont loadUnicodeBaseFont() throws Exception {
        ClassLoader cl = ReportExportService.class.getClassLoader();
        for (String path : EMBEDDED_FONT_PATHS) {
            try {
                if (path.startsWith("C:") || path.startsWith("/")) {
                    if (java.nio.file.Files.exists(java.nio.file.Path.of(path))) {
                        return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
                    }
                } else {
                    try (InputStream in = cl.getResourceAsStream(path)) {
                        if (in != null) {
                            byte[] fontBytes = in.readAllBytes();
                            return BaseFont.createFont(path.substring(path.lastIndexOf('/') + 1),
                                    BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, fontBytes, null);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Try next candidate font
            }
        }
        return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
