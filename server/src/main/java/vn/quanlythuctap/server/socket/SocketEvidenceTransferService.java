package vn.quanlythuctap.server.socket;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowEvidence.Asset;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.BitSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chunked binary evidence upload & download coordinator over Unified Socket (port 9443).
 * Enforces 1 MB chunk size (well within 4 MB frame limit), 20 MB total limit,
 * full-file SHA-256 verification, duplicate/missing chunk detection, path-traversal protection,
 * per-actor session ownership, and automatic temp-file cleanup on error/abort/timeout.
 */
public final class SocketEvidenceTransferService {
    public static final int DEFAULT_CHUNK_BYTES = 1024 * 1024; // 1 MB raw -> ~1.37 MB Base64 (< 4 MB frame)
    public static final long MAX_TOTAL_BYTES = WorkflowEvidence.MAX_FILE_BYTES; // 20 MB
    private static final long DEFAULT_SESSION_TTL_SECONDS = 300;

    private final WorkflowEvidence evidence;
    private final Path stagingRoot;
    private final int maxChunkBytes;
    private final long ttlSeconds;

    private final ConcurrentHashMap<String, UploadSession> uploads = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, DownloadSession> downloads = new ConcurrentHashMap<>();

    private static final class UploadSession {
        final String uploadId;
        final long actorId;
        final String resource;
        final long targetId;
        final String filename;
        final String category;
        final long totalSize;
        final int totalChunks;
        final String expectedSha256;
        final Path tempDir;
        final BitSet received;
        long receivedBytes;
        volatile Instant lastTouched;

        UploadSession(String uploadId, long actorId, String resource, long targetId, String filename,
                      String category, long totalSize, int totalChunks, String expectedSha256, Path tempDir) {
            this.uploadId = uploadId;
            this.actorId = actorId;
            this.resource = resource;
            this.targetId = targetId;
            this.filename = filename;
            this.category = category;
            this.totalSize = totalSize;
            this.totalChunks = totalChunks;
            this.expectedSha256 = expectedSha256;
            this.tempDir = tempDir;
            this.received = new BitSet(totalChunks);
            this.lastTouched = Instant.now();
        }
    }

    private static final class DownloadSession {
        final String downloadId;
        final long actorId;
        final byte[] data;
        final int chunkBytes;
        final int totalChunks;
        volatile Instant lastTouched;

        DownloadSession(String downloadId, long actorId, byte[] data, int chunkBytes) {
            this.downloadId = downloadId;
            this.actorId = actorId;
            this.data = data;
            this.chunkBytes = chunkBytes;
            this.totalChunks = Math.max(1, (int) ((data.length + chunkBytes - 1L) / chunkBytes));
            this.lastTouched = Instant.now();
        }
    }

    public SocketEvidenceTransferService(WorkflowEvidence evidence) {
        this(evidence, Path.of(System.getProperty("java.io.tmpdir"), "qltt-evidence-staging"),
                DEFAULT_CHUNK_BYTES, DEFAULT_SESSION_TTL_SECONDS);
    }

    SocketEvidenceTransferService(WorkflowEvidence evidence, Path stagingRoot, int maxChunkBytes, long ttlSeconds) {
        this.evidence = evidence;
        this.stagingRoot = stagingRoot.toAbsolutePath().normalize();
        this.maxChunkBytes = Math.max(1024, maxChunkBytes);
        this.ttlSeconds = Math.max(1, ttlSeconds);
    }

    public Map<String, Object> initUpload(long actorId, String resource, long targetId, String filename,
                                          String category, long totalSize, int totalChunks, String sha256) throws Exception {
        cleanupExpired();
        // Re-check actor authorization on resource/target immediately
        evidence.key(actorId, resource, targetId);
        String cleanName = WorkflowEvidence.sanitizeAndValidateFilename(filename);
        if (totalSize <= 0 || totalSize > MAX_TOTAL_BYTES) {
            throw new BusinessException("Kích thước tệp phải từ 1 byte đến 20 MB.");
        }
        int maxExpectedChunks = (int) ((totalSize + maxChunkBytes - 1L) / maxChunkBytes) + 1;
        if (totalChunks <= 0 || totalChunks > Math.max(64, maxExpectedChunks * 2)) {
            throw new BusinessException("Số mảnh tải lên không hợp lệ.");
        }
        String normSha = sha256 == null ? "" : sha256.trim().toLowerCase(Locale.ROOT);
        if (!normSha.matches("[0-9a-f]{64}")) {
            throw new BusinessException("Mã băm SHA-256 không hợp lệ.");
        }
        String uploadId = UUID.randomUUID().toString();
        Path tempDir = stagingRoot.resolve(uploadId).normalize();
        if (!tempDir.startsWith(stagingRoot)) {
            throw new BusinessException("Đường dẫn tạm không hợp lệ.");
        }
        Files.createDirectories(tempDir);
        uploads.put(uploadId, new UploadSession(
                uploadId, actorId, resource, targetId, cleanName, category, totalSize, totalChunks, normSha, tempDir));
        return Map.of("uploadId", uploadId, "maxChunkBytes", maxChunkBytes, "maxTotalBytes", MAX_TOTAL_BYTES);
    }

    public Map<String, Object> uploadChunk(long actorId, String uploadId, int chunkIndex, String dataBase64) throws Exception {
        cleanupExpired();
        UploadSession s = requireUpload(actorId, uploadId);
        synchronized (s) {
            if (chunkIndex < 0 || chunkIndex >= s.totalChunks) {
                abortUpload(actorId, uploadId);
                throw new BusinessException("Thứ tự mảnh không hợp lệ: " + chunkIndex);
            }
            if (s.received.get(chunkIndex)) {
                abortUpload(actorId, uploadId);
                throw new BusinessException("Mảnh #" + chunkIndex + " bị gửi trùng lặp.");
            }
            byte[] decoded;
            try {
                decoded = Base64.getDecoder().decode(dataBase64 == null ? "" : dataBase64);
            } catch (IllegalArgumentException e) {
                abortUpload(actorId, uploadId);
                throw new BusinessException("Dữ liệu mảnh Base64 không hợp lệ.");
            }
            if (decoded.length == 0 || decoded.length > maxChunkBytes) {
                abortUpload(actorId, uploadId);
                throw new BusinessException("Kích thước mảnh vượt giới hạn cho phép.");
            }
            if (s.receivedBytes + decoded.length > s.totalSize) {
                abortUpload(actorId, uploadId);
                throw new BusinessException("Tổng dữ liệu các mảnh vượt quá kích thước khai báo.");
            }
            Files.write(s.tempDir.resolve(chunkIndex + ".part"), decoded);
            s.received.set(chunkIndex);
            s.receivedBytes += decoded.length;
            s.lastTouched = Instant.now();
            return Map.of("uploadId", uploadId, "chunkIndex", chunkIndex, "receivedChunks", s.received.cardinality());
        }
    }

    public Asset completeUpload(long actorId, String uploadId) throws Exception {
        cleanupExpired();
        UploadSession s = requireUpload(actorId, uploadId);
        synchronized (s) {
            try {
                if (s.received.cardinality() != s.totalChunks) {
                    throw new BusinessException("Thiếu mảnh tải lên (" + s.received.cardinality() + "/" + s.totalChunks + ").");
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream((int) s.totalSize);
                for (int i = 0; i < s.totalChunks; i++) {
                    Path part = s.tempDir.resolve(i + ".part");
                    if (!Files.exists(part)) {
                        throw new BusinessException("Thiếu dữ liệu mảnh #" + i + ".");
                    }
                    out.writeBytes(Files.readAllBytes(part));
                }
                byte[] assembled = out.toByteArray();
                if (assembled.length != s.totalSize) {
                    throw new BusinessException("Kích thước tệp sau khi ghép không khớp khai báo.");
                }
                String actualSha = sha256(assembled);
                if (!actualSha.equals(s.expectedSha256)) {
                    throw new BusinessException("Mã băm SHA-256 toàn tệp không khớp (tệp bị lỗi trên đường truyền).");
                }
                return evidence.upload(actorId, s.resource, s.targetId, s.filename, s.category, assembled);
            } finally {
                uploads.remove(uploadId);
                deleteDirQuietly(s.tempDir);
            }
        }
    }

    public Map<String, Object> abortUpload(long actorId, String uploadId) {
        if (uploadId == null || uploadId.isBlank()) return Map.of("aborted", false);
        UploadSession s = uploads.get(uploadId);
        if (s != null && s.actorId == actorId) {
            uploads.remove(uploadId);
            deleteDirQuietly(s.tempDir);
            return Map.of("aborted", true, "uploadId", uploadId);
        }
        return Map.of("aborted", false);
    }

    public Map<String, Object> initDownload(long actorId, String resource, long targetId, String uuid) throws Exception {
        cleanupExpired();
        // Always re-verify per-dossier/student authorization and SHA-256 on server
        byte[] data = evidence.download(actorId, resource, targetId, uuid);
        String filename = evidence.list(actorId, resource, targetId).stream()
                .filter(a -> a.id().equals(uuid))
                .map(Asset::filename)
                .findFirst().orElse("minh-chung");
        String downloadId = UUID.randomUUID().toString();
        DownloadSession ds = new DownloadSession(downloadId, actorId, data, maxChunkBytes);
        downloads.put(downloadId, ds);
        return Map.of(
                "downloadId", downloadId,
                "uuid", uuid,
                "filename", filename,
                "totalSize", data.length,
                "totalChunks", ds.totalChunks,
                "chunkBytes", maxChunkBytes,
                "sha256", sha256(data)
        );
    }

    public Map<String, Object> downloadChunk(long actorId, String downloadId, int chunkIndex) throws BusinessException {
        cleanupExpired();
        DownloadSession ds = downloads.get(downloadId);
        if (ds == null || ds.actorId != actorId) {
            throw new BusinessException("Phiên tải xuống không tồn tại hoặc đã hết hạn.");
        }
        if (chunkIndex < 0 || chunkIndex >= ds.totalChunks) {
            throw new BusinessException("Thứ tự mảnh tải xuống không hợp lệ: " + chunkIndex);
        }
        int offset = chunkIndex * ds.chunkBytes;
        int len = Math.min(ds.chunkBytes, ds.data.length - offset);
        byte[] slice = new byte[len];
        System.arraycopy(ds.data, offset, slice, 0, len);
        ds.lastTouched = Instant.now();
        if (chunkIndex == ds.totalChunks - 1) {
            downloads.remove(downloadId);
        }
        return Map.of(
                "downloadId", downloadId,
                "chunkIndex", chunkIndex,
                "totalChunks", ds.totalChunks,
                "dataBase64", Base64.getEncoder().encodeToString(slice)
        );
    }

    public int activeUploadCount() {
        cleanupExpired();
        return uploads.size();
    }

    void cleanupExpired() {
        Instant cutoff = Instant.now().minusSeconds(ttlSeconds);
        for (var entry : uploads.entrySet()) {
            if (entry.getValue().lastTouched.isBefore(cutoff)) {
                if (uploads.remove(entry.getKey(), entry.getValue())) {
                    deleteDirQuietly(entry.getValue().tempDir);
                }
            }
        }
        for (var entry : downloads.entrySet()) {
            if (entry.getValue().lastTouched.isBefore(cutoff)) {
                downloads.remove(entry.getKey(), entry.getValue());
            }
        }
    }

    private UploadSession requireUpload(long actorId, String uploadId) throws BusinessException {
        if (uploadId == null || uploadId.isBlank()) {
            throw new BusinessException("Thiếu mã phiên tải lên.");
        }
        UploadSession s = uploads.get(uploadId);
        if (s == null || s.actorId != actorId) {
            throw new BusinessException("Phiên tải lên không tồn tại, không thuộc quyền hoặc đã hết hạn.");
        }
        return s;
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void deleteDirQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) return;
        try (var stream = Files.walk(dir)) {
            stream.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            });
        } catch (IOException ignored) {}
    }
}
