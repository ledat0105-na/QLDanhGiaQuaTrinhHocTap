package vn.quanlythuctap.api;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import vn.quanlythuctap.api.DocumentTypes.*;
import vn.quanlythuctap.api.InternshipRemote.*;

/**
 * Legacy VB raw-socket client (port 9090).
 * @deprecated Dùng {@link vn.quanlythuctap.api.socket.UnifiedDocumentClient} trên cổng 9443.
 */
@Deprecated
public final class DocumentSocketClient {
    private static volatile boolean warned;
    private final String host;
    private final int port;
    public DocumentSocketClient(String host, int port) {
        this.host = host; this.port = port;
        if (!warned) {
            warned = true;
            System.err.println("[DEPRECATED] DocumentSocketClient (9090) sẽ được thay thế bởi UnifiedDocumentClient (9443).");
        }
    }
    public Object request(String action, String token, String... fields) throws IOException, BusinessException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 5000);
            socket.setSoTimeout(15000);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.writeInt(0x56423031); // VB01 protocol version
            write(out, action); write(out, token == null ? "" : token);
            out.writeInt(fields.length);
            for (String value : fields) write(out, value == null ? "" : value);
            out.flush();
            try (ObjectInputStream in = new ObjectInputStream(socket.getInputStream())) {
                in.setObjectInputFilter(info -> {
                    if (info.depth() > 24 || info.references() > 100000 || info.streamBytes() > 16000000
                            || info.arrayLength() > 100000) return ObjectInputFilter.Status.REJECTED;
                    Class<?> type = info.serialClass();
                    if (type == null) return ObjectInputFilter.Status.UNDECIDED;
                    while (type.isArray()) type = type.getComponentType();
                    String name = type.getName();
                    return type.isPrimitive() || name.startsWith("vn.quanlythuctap.api.DocumentTypes$")
                            || name.startsWith("vn.quanlythuctap.api.InternshipRemote$")
                            || name.startsWith("java.lang.") || name.startsWith("java.util.")
                            ? ObjectInputFilter.Status.ALLOWED : ObjectInputFilter.Status.REJECTED;
                });
                Object value = in.readObject();
                if (!(value instanceof Reply reply)) throw new IOException("Phản hồi Socket không hợp lệ.");
                if (!reply.success()) throw new BusinessException(reply.message());
                return reply.data();
            } catch (ClassNotFoundException e) { throw new IOException("Không đọc được phản hồi Socket.", e); }
        }
    }
    private static void write(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 200000) throw new IOException("Nội dung gửi quá lớn.");
        out.writeInt(bytes.length); out.write(bytes);
    }
    public Session login(String username, char[] password) throws IOException, BusinessException {
        try { return (Session) request("LOGIN", "", username, new String(password)); }
        finally { java.util.Arrays.fill(password, '\0'); }
    }
    public void logout(String token) throws IOException, BusinessException { request("LOGOUT", token); }
    public Dossier[] dossiers(String token) throws IOException, BusinessException {
        return (Dossier[]) request("DOSSIERS", token);
    }
    @SuppressWarnings("unchecked")
    public List<Template> templates(String token) throws IOException, BusinessException {
        return (List<Template>) request("TEMPLATES", token);
    }
    @SuppressWarnings("unchecked")
    public List<Version> versions(String token, long dossier) throws IOException, BusinessException {
        return (List<Version>) request("VERSIONS", token, "" + dossier);
    }
    public Version create(String token, long dossier, Draft d) throws IOException, BusinessException {
        return (Version) request("CREATE", token, "" + dossier, d.type(), d.title(), d.objectives(),
                d.content(), d.expectedResults(), d.recipient());
    }
    public Version act(String token, long dossier, String type, int revision, String action, String detail)
            throws IOException, BusinessException {
        return (Version) request(action, token, "" + dossier, type, "" + revision, detail);
    }
}
