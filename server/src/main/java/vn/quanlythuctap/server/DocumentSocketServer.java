package vn.quanlythuctap.server;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.DocumentTypes.*;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DocumentService;

/** VB TCP listener: bounded workers, read timeout, primitive-only request parsing. */
public final class DocumentSocketServer implements AutoCloseable {
    private final ServerSocket listener;
    private final Thread acceptor;
    private final ThreadPoolExecutor workers;
    private final java.util.Set<Socket> active = ConcurrentHashMap.newKeySet();
    private final InternshipController auth;
    private final DocumentService service;
    private volatile boolean closed;
    public DocumentSocketServer(String host, int port, InternshipController auth, DocumentService service) throws IOException {
        this.auth = auth; this.service = service;
        listener = new ServerSocket();
        listener.bind(new InetSocketAddress(host, port), 32);
        workers = new ThreadPoolExecutor(4, 8, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(32), r -> {
            Thread t = new Thread(r, "vb-socket-worker"); t.setDaemon(true); return t;
        });
        acceptor = new Thread(this::accept, "vb-socket-acceptor"); acceptor.setDaemon(true); acceptor.start();
    }
    public int port() { return listener.getLocalPort(); }
    private void accept() {
        while (!closed) {
            Socket socket = null;
            try {
                socket = listener.accept(); socket.setSoTimeout(10000); active.add(socket);
                Socket accepted = socket; workers.execute(() -> handle(accepted));
            } catch (RejectedExecutionException | IOException e) {
                if (socket != null) { active.remove(socket); try { socket.close(); } catch (IOException ignored) {} }
                if (!closed && e instanceof IOException) System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING, "Lỗi nhận kết nối VB", e);
            }
        }
    }
    private void handle(Socket socket) {
        try (socket) {
            Reply reply;
            try {
                DataInputStream in = new DataInputStream(socket.getInputStream());
                if (in.readInt() != 0x56423031) throw new BusinessException("Sai phiên bản giao thức VB.");
                String action = read(in, 30), token = read(in, 100);
                int count = in.readInt();
                if (count < 0 || count > 8) throw new BusinessException("Số trường không hợp lệ.");
                String[] fields = new String[count];
                for (int i = 0; i < count; i++) fields[i] = read(in, 200000);
                reply = new Reply(true, "OK", dispatch(action, token, fields));
            } catch (BusinessException | IllegalArgumentException e) {
                reply = new Reply(false, e.getMessage() == null ? "Dữ liệu không hợp lệ." : e.getMessage(), null);
            } catch (Exception e) {
                System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR, "Lỗi xử lý VB Socket", e);
                reply = new Reply(false, "Không xử lý được yêu cầu. Kiểm tra kết nối và cấu hình dữ liệu trên server.", null);
            }
            ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream()); out.writeObject(reply); out.flush();
        } catch (IOException ignored) { /* Client disconnected or timed out. */ }
        finally { active.remove(socket); }
    }
    private Object dispatch(String action, String token, String[] f) throws Exception {
        if (action.equals("LOGIN")) {
            count(f, 2); return auth.login(f[0], f[1].toCharArray());
        }
        var actor = auth.currentSession(token);
        return switch (action) {
            case "LOGOUT" -> { count(f, 0); auth.logout(token); yield null; }
            case "DOSSIERS" -> { count(f, 0); yield service.dossiers(actor); }
            case "TEMPLATES" -> { count(f, 0); yield service.templates(); }
            case "VERSIONS" -> { count(f, 1); yield service.versions(actor, Long.parseLong(f[0])); }
            case "CREATE" -> {
                count(f, 7); yield service.create(actor, Long.parseLong(f[0]), new Draft(f[1], f[2], f[3], f[4], f[5], f[6]));
            }
            case "SUBMIT", "SIGN", "CHECK_ADMIN", "RETURN", "STAMP", "ISSUE", "RECEIVE" -> {
                count(f, 4); yield service.act(actor, Long.parseLong(f[0]), f[1], Integer.parseInt(f[2]), action, f[3]);
            }
            default -> throw new BusinessException("Lệnh Socket không được hỗ trợ.");
        };
    }
    private static void count(String[] f, int count) throws BusinessException {
        if (f.length != count) throw new BusinessException("Thiếu hoặc thừa trường dữ liệu.");
    }
    private static String read(DataInputStream in, int max) throws IOException {
        int size = in.readInt();
        if (size < 0 || size > max) throw new IOException("Trường dữ liệu vượt giới hạn.");
        byte[] bytes = new byte[size]; in.readFully(bytes); return new String(bytes, StandardCharsets.UTF_8);
    }
    @Override public void close() throws IOException {
        closed = true; listener.close();
        for (Socket socket : active) try { socket.close(); } catch (IOException ignored) {}
        workers.shutdownNow();
    }
}
