package vn.quanlythuctap.server.socket;

/** Raw binary file returned in the TCP Socket binary frame section for downloads. */
public record SocketFileDownload(String fileName, String contentType, byte[] bytes) {
    public byte[] bytes() {
        return bytes == null ? new byte[0] : bytes.clone();
    }
}
