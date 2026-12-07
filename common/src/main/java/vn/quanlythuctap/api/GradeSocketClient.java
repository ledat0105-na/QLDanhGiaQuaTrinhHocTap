package vn.quanlythuctap.api;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import vn.quanlythuctap.api.GradeTypes.*;
import vn.quanlythuctap.api.InternshipRemote.*;

/**
 * Legacy HAI raw-socket client (port 9091).
 * @deprecated Dùng {@link vn.quanlythuctap.api.socket.UnifiedGradeClient} trên cổng 9443.
 */
@Deprecated
public final class GradeSocketClient {
    private static volatile boolean warned;
    private final String host;
    private final int port;
    public GradeSocketClient(String host, int port) {
        this.host = host; this.port = port;
        if (!warned) {
            warned = true;
            System.err.println("[DEPRECATED] GradeSocketClient (9091) sẽ được thay thế bởi UnifiedGradeClient (9443).");
        }
    }
    public Object request(String action, String token, String... fields) throws IOException, BusinessException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 5000);
            socket.setSoTimeout(15000);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.writeInt(0x48414931); // HAI1 protocol version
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
                    return type.isPrimitive() || name.startsWith("vn.quanlythuctap.api.GradeTypes$")
                            || name.startsWith("vn.quanlythuctap.api.InternshipRemote$")
                            || name.startsWith("java.math.") || name.startsWith("java.lang.") || name.startsWith("java.util.")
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
    @SuppressWarnings("unchecked")
    public List<Group> groups(String token) throws IOException, BusinessException {
        return (List<Group>) request("GROUPS", token);
    }
    public View view(String token, long round) throws IOException, BusinessException {
        return (View) request("VIEW", token, "" + round);
    }
    public View configure(String token, long round, long revision, String json) throws IOException, BusinessException {
        return (View) request("CONFIGURE", token, "" + round, "" + revision, json);
    }
    public View save(String token, long round, long revision, String json) throws IOException, BusinessException {
        return (View) request("SAVE", token, "" + round, "" + revision, json);
    }
    public View preview(String token, long round) throws IOException, BusinessException {
        return (View) request("PREVIEW", token, "" + round);
    }
    public View submit(String token, long round, long revision) throws IOException, BusinessException {
        return (View) request("SUBMIT", token, "" + round, "" + revision);
    }
}
