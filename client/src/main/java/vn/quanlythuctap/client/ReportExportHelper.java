package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import javax.swing.JFileChooser;
import java.awt.Component;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/**
 * Shared Swing helper that invokes server-side {@code REPORT_EXPORT} over socket 9443,
 * verifies SHA-256, and saves the exported PDF/XLSX file chosen by the user.
 */
public final class ReportExportHelper {
    private ReportExportHelper() {}

    public static Path exportAndSave(Component parent, UnifiedSocketClient socket, String token,
                                     String type, String format, Long roundId, Long dossierId) throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", type);
        payload.put("format", format);
        if (roundId != null && roundId > 0) payload.put("roundId", roundId);
        if (dossierId != null && dossierId > 0) payload.put("dossierId", dossierId);

        JsonNode res = socket.send("REPORT_EXPORT", token, payload).payload();
        String suggestedName = res.path("filename").asText("bao-cao." + format.toLowerCase());
        String expectedSha = res.path("sha256").asText();
        byte[] bytes = Base64.getDecoder().decode(res.path("dataBase64").asText());
        String actualSha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        if (!actualSha.equalsIgnoreCase(expectedSha)) {
            throw new IllegalStateException("Mã băm SHA-256 tệp báo cáo không khớp.");
        }

        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(suggestedName));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        Path target = chooser.getSelectedFile().toPath();
        Files.write(target, bytes);
        return target;
    }
}
