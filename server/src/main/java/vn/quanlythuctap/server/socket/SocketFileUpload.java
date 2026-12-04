package vn.quanlythuctap.server.socket;

/** Raw uploaded binary file extracted from the TCP Socket binary frame section. */
public record SocketFileUpload(String fileName, String contentType, byte[] bytes) {
    public byte[] bytes() {
        return bytes == null ? new byte[0] : bytes.clone();
    }
    public long size() {
        return bytes == null ? 0 : bytes.length;
    }
    public boolean isEmpty() {
        return bytes == null || bytes.length == 0;
    }
}
