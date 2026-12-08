package vn.quanlythuctap.server.report;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.GradeTypes;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.StudentDraft;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Bulk Excel (.xlsx) import for students and grades over socket 9443.
 * Supports preview-before-commit, per-row validation errors, atomic commit,
 * file size & row count limits, CSV/Excel formula injection rejection,
 * strict RBAC, and blank-cell != 0 semantics for grades.
 */
public final class BulkExcelImportService {
    public static final int MAX_FILE_BYTES = 5 * 1024 * 1024; // 5 MB compressed
    public static final long MAX_DECOMPRESSED_BYTES = 20L * 1024 * 1024; // 20 MB uncompressed (zip bomb guard)
    public static final long MAX_ENTRY_BYTES = 10L * 1024 * 1024; // 10 MB per zip entry
    public static final int MAX_ZIP_ENTRIES = 200;
    public static final int MAX_SHEETS = 5;
    public static final int MAX_COLUMNS = 50;
    public static final int MAX_CELL_LENGTH = 500;
    public static final int MAX_ROWS = 1000;

    static {
        ZipSecureFile.setMinInflateRatio(0.01);
        ZipSecureFile.setMaxEntrySize(MAX_ENTRY_BYTES);
        ZipSecureFile.setMaxTextSize(5L * 1024 * 1024);
    }
    private static final Set<String> STUDENT_IMPORT_ROLES = Set.of(
            "QUAN_TRI", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO"
    );

    public record RowError(int rowNumber, String field, String message) {}

    public record ImportResult(boolean committed, int totalRows, int validRows, int importedCount,
                               List<RowError> errors) {}

    private final WorkflowStore store;
    private final GradeService gradeService;

    public BulkExcelImportService(WorkflowStore store, GradeService gradeService) {
        this.store = store;
        this.gradeService = gradeService;
    }

    public ImportResult importStudents(Session actor, String dataBase64, boolean commit) throws Exception {
        if (actor == null || !STUDENT_IMPORT_ROLES.contains(actor.role())) {
            throw new BusinessException("Chỉ Quản trị viên hoặc Phòng Đào tạo mới được nhập danh sách sinh viên.");
        }
        byte[] bytes = decodeBounded(dataBase64);
        List<StudentDraft> validDrafts = new ArrayList<>();
        List<RowError> errors = new ArrayList<>();
        Set<String> seenUsers = new HashSet<>();
        Set<String> seenCodes = new HashSet<>();
        Set<String> existingUsers = new HashSet<>();
        store.listManagedAccounts().forEach(a -> existingUsers.add(a.username()));
        Set<String> existingCodes = new HashSet<>();
        store.listStudentProfiles("", null).forEach(s -> existingCodes.add(s.studentCode()));

        int totalRows = 0;
        DataFormatter fmt = new DataFormatter();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (wb.getNumberOfSheets() > MAX_SHEETS) {
                throw new BusinessException("Tệp Excel vượt quá số trang tính tối đa (" + MAX_SHEETS + ").");
            }
            Sheet sheet = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            if (sheet == null) throw new BusinessException("Tệp Excel không có trang tính nào.");
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (isEmptyRow(row, fmt)) continue;
                if (row.getLastCellNum() > MAX_COLUMNS) {
                    throw new BusinessException("Dòng " + (r + 1) + " vượt quá số cột tối đa (" + MAX_COLUMNS + ").");
                }
                totalRows++;
                if (totalRows > MAX_ROWS) {
                    throw new BusinessException("Số dòng vượt giới hạn tối đa " + MAX_ROWS + " dòng mỗi lần nhập.");
                }
                int excelRow = r + 1;
                String username = readSafeString(row.getCell(0), fmt, excelRow, "username", errors);
                String password = readSafeString(row.getCell(1), fmt, excelRow, "password", errors);
                String fullName = readSafeString(row.getCell(2), fmt, excelRow, "fullName", errors);
                String email = readSafeString(row.getCell(3), fmt, excelRow, "email", errors);
                String studentCode = readSafeString(row.getCell(4), fmt, excelRow, "studentCode", errors);
                String facultyStr = readSafeString(row.getCell(5), fmt, excelRow, "facultyId", errors);
                String className = readSafeString(row.getCell(6), fmt, excelRow, "className", errors);
                String major = readSafeString(row.getCell(7), fmt, excelRow, "major", errors);
                String birthStr = readSafeString(row.getCell(8), fmt, excelRow, "birthDate", errors);

                int beforeErrors = errors.size();
                if (username.isBlank()) errors.add(new RowError(excelRow, "username", "Thiếu tên đăng nhập."));
                else if (existingUsers.contains(username) || !seenUsers.add(username)) {
                    errors.add(new RowError(excelRow, "username", "Tên đăng nhập bị trùng: " + username));
                }
                if (password.length() < 6) errors.add(new RowError(excelRow, "password", "Mật khẩu phải từ 6 ký tự."));
                if (fullName.isBlank()) errors.add(new RowError(excelRow, "fullName", "Thiếu họ tên."));
                if (studentCode.isBlank()) errors.add(new RowError(excelRow, "studentCode", "Thiếu mã sinh viên."));
                else if (existingCodes.contains(studentCode) || !seenCodes.add(studentCode)) {
                    errors.add(new RowError(excelRow, "studentCode", "Mã sinh viên bị trùng: " + studentCode));
                }
                long facultyId = 0;
                try {
                    facultyId = Long.parseLong(facultyStr);
                    if (facultyId <= 0) throw new NumberFormatException();
                } catch (Exception e) {
                    errors.add(new RowError(excelRow, "facultyId", "Mã khoa không hợp lệ."));
                }
                LocalDate birthDate = null;
                try {
                    birthDate = LocalDate.parse(birthStr);
                } catch (Exception e) {
                    errors.add(new RowError(excelRow, "birthDate", "Ngày sinh phải có định dạng yyyy-MM-dd."));
                }
                if (errors.size() == beforeErrors) {
                    validDrafts.add(new StudentDraft(username, password, fullName, email, studentCode,
                            facultyId, className, major, birthDate, "DANG_HOC"));
                }
            }
        }

        if (!commit) {
            return new ImportResult(false, totalRows, validDrafts.size(), 0, List.copyOf(errors));
        }
        if (!errors.isEmpty()) {
            throw new BusinessException("Không thể ghi vì có " + errors.size() + " lỗi dữ liệu (dòng " + errors.get(0).rowNumber() + ": " + errors.get(0).message() + ").");
        }
        for (StudentDraft draft : validDrafts) {
            store.createStudentProfile(draft);
        }
        return new ImportResult(true, totalRows, validDrafts.size(), validDrafts.size(), List.of());
    }

    public ImportResult importGrades(Session actor, long roundId, long revision, String dataBase64, boolean commit) throws Exception {
        if (actor == null || gradeService == null) {
            throw new BusinessException("Dịch vụ nhập điểm chưa sẵn sàng.");
        }
        // Verifies advisor RBAC and loads current sheet/components/rows
        GradeTypes.View currentView = gradeService.view(actor, roundId);
        int compCount = currentView.sheet().components().size();
        if (compCount == 0) {
            throw new BusinessException("Cần cấu hình thành phần điểm trước khi nhập từ Excel.");
        }
        Set<Long> allowedDossiers = new HashSet<>();
        currentView.rows().forEach(r -> allowedDossiers.add(r.dossierId()));

        byte[] bytes = decodeBounded(dataBase64);
        List<GradeTypes.DraftRow> draftRows = new ArrayList<>();
        List<RowError> errors = new ArrayList<>();
        Set<Long> seenDossiers = new HashSet<>();
        int totalRows = 0;
        DataFormatter fmt = new DataFormatter();

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (wb.getNumberOfSheets() > MAX_SHEETS) {
                throw new BusinessException("Tệp Excel vượt quá số trang tính tối đa (" + MAX_SHEETS + ").");
            }
            Sheet sheet = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            if (sheet == null) throw new BusinessException("Tệp Excel không có trang tính nào.");
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (isEmptyRow(row, fmt)) continue;
                if (row.getLastCellNum() > MAX_COLUMNS) {
                    throw new BusinessException("Dòng " + (r + 1) + " vượt quá số cột tối đa (" + MAX_COLUMNS + ").");
                }
                totalRows++;
                if (totalRows > MAX_ROWS) {
                    throw new BusinessException("Số dòng vượt giới hạn tối đa " + MAX_ROWS + " dòng mỗi lần nhập.");
                }
                int excelRow = r + 1;
                int beforeErrors = errors.size();
                String idStr = readSafeString(row.getCell(0), fmt, excelRow, "dossierId", errors);
                long dossierId = 0;
                try {
                    dossierId = Long.parseLong(idStr);
                    if (!allowedDossiers.contains(dossierId)) {
                        errors.add(new RowError(excelRow, "dossierId", "Hồ sơ #" + dossierId + " không thuộc nhóm giảng viên phụ trách."));
                    } else if (!seenDossiers.add(dossierId)) {
                        errors.add(new RowError(excelRow, "dossierId", "Trùng mã hồ sơ #" + dossierId + " trong tệp."));
                    }
                } catch (Exception e) {
                    errors.add(new RowError(excelRow, "dossierId", "Mã hồ sơ không hợp lệ."));
                }

                List<BigDecimal> scores = new ArrayList<>(compCount);
                for (int c = 0; c < compCount; c++) {
                    Cell cell = row.getCell(1 + c);
                    if (cell == null || cell.getCellType() == CellType.BLANK) {
                        scores.add(null); // blank != 0
                        continue;
                    }
                    if (cell.getCellType() == CellType.FORMULA) {
                        errors.add(new RowError(excelRow, "score" + (c + 1), "Không chấp nhận ô chứa công thức Excel."));
                        scores.add(null);
                        continue;
                    }
                    String raw = fmt.formatCellValue(cell).trim().replace(',', '.');
                    if (raw.isEmpty()) {
                        scores.add(null); // blank != 0
                        continue;
                    }
                    if (isFormulaInjection(raw)) {
                        errors.add(new RowError(excelRow, "score" + (c + 1), "Phát hiện ký tự công thức độc hại."));
                        scores.add(null);
                        continue;
                    }
                    try {
                        BigDecimal val = new BigDecimal(raw);
                        BigDecimal max = currentView.sheet().components().get(c).maximum();
                        if (val.compareTo(BigDecimal.ZERO) < 0 || val.compareTo(max) > 0) {
                            errors.add(new RowError(excelRow, "score" + (c + 1), "Điểm phải nằm trong [0, " + max + "]."));
                        }
                        scores.add(val);
                    } catch (NumberFormatException e) {
                        errors.add(new RowError(excelRow, "score" + (c + 1), "Điểm không phải số hợp lệ: " + raw));
                        scores.add(null);
                    }
                }
                String comment = readSafeString(row.getCell(1 + compCount), fmt, excelRow, "comments", errors);
                if (errors.size() == beforeErrors) {
                    draftRows.add(new GradeTypes.DraftRow(dossierId, scores, comment));
                }
            }
        }

        if (!commit) {
            return new ImportResult(false, totalRows, draftRows.size(), 0, List.copyOf(errors));
        }
        if (!errors.isEmpty()) {
            throw new BusinessException("Không thể lưu bảng điểm vì có " + errors.size() + " lỗi (dòng " + errors.get(0).rowNumber() + ": " + errors.get(0).message() + ").");
        }
        gradeService.save(actor, roundId, revision, draftRows);
        return new ImportResult(true, totalRows, draftRows.size(), draftRows.size(), List.of());
    }

    private static byte[] decodeBounded(String dataBase64) throws BusinessException {
        if (dataBase64 == null || dataBase64.isBlank()) throw new BusinessException("Thiếu dữ liệu tệp Excel.");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(dataBase64);
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Dữ liệu tệp Excel Base64 không hợp lệ.");
        }
        if (bytes.length == 0 || bytes.length > MAX_FILE_BYTES) {
            throw new BusinessException("Kích thước tệp Excel phải từ 1 byte đến 5 MB.");
        }
        validateZipAndXmlSafety(bytes);
        return bytes;
    }

    static void validateZipAndXmlSafety(byte[] bytes) throws BusinessException {
        long totalUncompressed = 0L;
        int entryCount = 0;
        byte[] buf = new byte[8192];
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw new BusinessException("Tệp Excel chứa quá nhiều mục nén (nghi ngờ zip bomb).");
                }
                String name = entry.getName() == null ? "" : entry.getName().toLowerCase(java.util.Locale.ROOT);
                boolean isXml = name.endsWith(".xml") || name.endsWith(".rels");
                long entryBytes = 0L;
                java.io.ByteArrayOutputStream xmlOut = isXml ? new java.io.ByteArrayOutputStream() : null;
                int n;
                while ((n = zis.read(buf)) > 0) {
                    entryBytes += n;
                    totalUncompressed += n;
                    if (entryBytes > MAX_ENTRY_BYTES || totalUncompressed > MAX_DECOMPRESSED_BYTES) {
                        throw new BusinessException("Dung lượng giải nén tệp Excel vượt giới hạn an toàn (ngăn zip bomb).");
                    }
                    if (xmlOut != null) {
                        xmlOut.write(buf, 0, n);
                    }
                }
                if (xmlOut != null && xmlOut.size() > 0) {
                    validateDecompressedXml(xmlOut.toByteArray());
                }
                zis.closeEntry();
            }
        } catch (BusinessException be) {
            throw be;
        } catch (Exception e) {
            throw new BusinessException("Tệp Excel không phải định dạng .xlsx hợp lệ.");
        }
        if (entryCount == 0) {
            throw new BusinessException("Tệp Excel không hợp lệ hoặc rỗng.");
        }
    }

    private static void validateDecompressedXml(byte[] xmlBytes) throws BusinessException {
        java.nio.charset.Charset cs = detectXmlCharset(xmlBytes);
        String upper = new String(xmlBytes, cs).toUpperCase(java.util.Locale.ROOT);
        if (upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY")) {
            throw new BusinessException("Tệp Excel chứa khai báo XML không an toàn (DOCTYPE/ENTITY).");
        }
        try {
            javax.xml.parsers.SAXParserFactory spf = javax.xml.parsers.SAXParserFactory.newInstance();
            spf.setNamespaceAware(true);
            spf.setXIncludeAware(false);
            spf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            spf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            spf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            spf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            spf.newSAXParser().parse(new ByteArrayInputStream(xmlBytes), new org.xml.sax.helpers.DefaultHandler());
        } catch (Exception e) {
            throw new BusinessException("Tệp Excel chứa XML không hợp lệ hoặc khai báo DOCTYPE/ENTITY bị cấm.");
        }
    }

    private static java.nio.charset.Charset detectXmlCharset(byte[] b) {
        if (b.length >= 2) {
            int b0 = b[0] & 0xFF;
            int b1 = b[1] & 0xFF;
            if (b0 == 0xFE && b1 == 0xFF) return java.nio.charset.StandardCharsets.UTF_16BE;
            if (b0 == 0xFF && b1 == 0xFE) return java.nio.charset.StandardCharsets.UTF_16LE;
            if (b0 == 0x00 && b1 == '<') return java.nio.charset.StandardCharsets.UTF_16BE;
            if (b0 == '<' && b1 == 0x00) return java.nio.charset.StandardCharsets.UTF_16LE;
        }
        return java.nio.charset.StandardCharsets.UTF_8;
    }

    private static boolean isEmptyRow(Row row, DataFormatter fmt) {
        if (row == null) return true;
        for (int c = row.getFirstCellNum(); c < row.getLastCellNum(); c++) {
            if (c < 0) continue;
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() != CellType.BLANK && !fmt.formatCellValue(cell).trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String readSafeString(Cell cell, DataFormatter fmt, int excelRow, String field, List<RowError> errors) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return "";
        if (cell.getCellType() == CellType.FORMULA) {
            errors.add(new RowError(excelRow, field, "Không chấp nhận công thức Excel (ngăn CSV/Excel injection)."));
            return "";
        }
        String val = fmt.formatCellValue(cell).trim();
        if (val.length() > MAX_CELL_LENGTH) {
            errors.add(new RowError(excelRow, field, "Độ dài giá trị vượt giới hạn tối đa " + MAX_CELL_LENGTH + " ký tự."));
            return "";
        }
        if (isFormulaInjection(val)) {
            errors.add(new RowError(excelRow, field, "Giá trị bắt đầu bằng ký tự công thức không hợp lệ (=, +, @)."));
            return "";
        }
        return val;
    }

    static boolean isFormulaInjection(String val) {
        if (val == null || val.isEmpty()) return false;
        char first = val.charAt(0);
        return first == '=' || first == '+' || first == '@' || first == '\t' || first == '\r';
    }
}
