package vn.quanlythuctap.api.socket;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

/**
 * Chunked binary evidence upload/download helper over {@link UnifiedSocketClient} (port 9443).
 */
public final class UnifiedEvidenceClient {
    public static final int DEFAULT_CHUNK_BYTES = 1024 * 1024; // 1 MB raw per chunk

    private UnifiedEvidenceClient() {}

    public static JsonNode uploadFile(UnifiedSocketClient socket, String token, String resource, long targetId,
                                      Path file, String category) throws Exception {
        return uploadBytes(socket, token, resource, targetId, file.getFileName().toString(), category,
                Files.readAllBytes(file), DEFAULT_CHUNK_BYTES);
    }

    public static JsonNode uploadBytes(UnifiedSocketClient socket, String token, String resource, long targetId,
                                       String filename, String category, byte[] bytes, int chunkBytes) throws Exception {
        String sha256 = sha256(bytes);
        int totalChunks = Math.max(1, (int) ((bytes.length + chunkBytes - 1L) / chunkBytes));
        Response init = sendOrThrow(socket, "EVIDENCE_UPLOAD_INIT", token, Map.of(
                "resource", resource,
                "id", targetId,
                "filename", filename,
                "category", category,
                "totalSize", bytes.length,
                "totalChunks", totalChunks,
                "sha256", sha256
        ));
        String uploadId = init.payload().path("uploadId").asText();
        int serverMaxChunk = init.payload().path("maxChunkBytes").asInt(chunkBytes);
        int effectiveChunk = Math.min(chunkBytes, serverMaxChunk);
        try {
            int chunks = Math.max(1, (int) ((bytes.length + effectiveChunk - 1L) / effectiveChunk));
            for (int i = 0; i < chunks; i++) {
                int offset = i * effectiveChunk;
                int len = Math.min(effectiveChunk, bytes.length - offset);
                byte[] slice = new byte[len];
                System.arraycopy(bytes, offset, slice, 0, len);
                sendOrThrow(socket, "EVIDENCE_UPLOAD_CHUNK", token, Map.of(
                        "uploadId", uploadId,
                        "chunkIndex", i,
                        "dataBase64", Base64.getEncoder().encodeToString(slice)
                ));
            }
            return sendOrThrow(socket, "EVIDENCE_UPLOAD_COMPLETE", token, Map.of("uploadId", uploadId)).payload();
        } catch (Exception e) {
            try { socket.send("EVIDENCE_UPLOAD_ABORT", token, Map.of("uploadId", uploadId)); } catch (Exception ignored) {}
            throw e;
        }
    }

    public static byte[] downloadBytes(UnifiedSocketClient socket, String token, String resource, long targetId, String uuid)
            throws Exception {
        Response init = sendOrThrow(socket, "EVIDENCE_DOWNLOAD_INIT", token, Map.of(
                "resource", resource, "id", targetId, "uuid", uuid));
        String downloadId = init.payload().path("downloadId").asText();
        int totalChunks = init.payload().path("totalChunks").asInt();
        String expectedSha = init.payload().path("sha256").asText();
        ByteArrayOutputStream out = new ByteArrayOutputStream(init.payload().path("totalSize").asInt(1024));
        for (int i = 0; i < totalChunks; i++) {
            Response chunk = sendOrThrow(socket, "EVIDENCE_DOWNLOAD_CHUNK", token, Map.of(
                    "downloadId", downloadId, "chunkIndex", i));
            out.writeBytes(Base64.getDecoder().decode(chunk.payload().path("dataBase64").asText()));
        }
        byte[] result = out.toByteArray();
        if (!sha256(result).equalsIgnoreCase(expectedSha)) {
            throw new IOException("Mã băm SHA-256 tệp tải xuống không khớp.");
        }
        return result;
    }

    private static Response sendOrThrow(UnifiedSocketClient socket, String action, String token, Object payload)
            throws IOException, BusinessException {
        Response r = socket.send(action, token == null ? "" : token, payload);
        if (!r.success()) {
            throw new BusinessException(r.message() == null || r.message().isBlank() ? "Lỗi truyền tệp minh chứng." : r.message());
        }
        return r;
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
