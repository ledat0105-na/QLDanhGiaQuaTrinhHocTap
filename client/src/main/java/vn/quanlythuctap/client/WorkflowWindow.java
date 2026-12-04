package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.api.SocketClient;
import vn.quanlythuctap.api.SocketProtocol;
import vn.quanlythuctap.api.SocketResponse;

/** Role-aware workflow & handover Swing window operating purely over TCP Socket. */
final class WorkflowWindow extends JFrame {
    record Entry(long id, String name) { public String toString() { return name; } }
    record Action(String code, String label) { public String toString() { return label; } }

    private final Session actor;
    private final SocketClient socket;
    private final JComboBox<String> mode = new JComboBox<>(new String[]{"Hồ sơ", "Xét sơ bộ", "Kế hoạch"});
    private final JComboBox<Entry> targets = new JComboBox<>();
    private final JComboBox<Action> actions = new JComboBox<>();
    private final JTextArea history = new JTextArea(22, 80);
    private final JLabel message = new JLabel(" ");
    private final JButton execute = new JButton("Thực hiện"), refresh = new JButton("Tải lại"),
            upload = new JButton("Tải minh chứng"), download = new JButton("Tải xuống minh chứng");
    private List<JsonNode> rows = List.of();
    private boolean busy;
    private int workSeq;

    WorkflowWindow(Session actor, String host, int port) {
        super("Quy trình thực tập · " + actor.name());
        this.actor = actor;
        this.socket = new SocketClient(host, port);
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        for (var c : new JComponent[]{mode, targets, refresh, actions, execute, upload, download}) bar.add(c);
        add(bar, BorderLayout.NORTH);
        history.setEditable(false);
        add(new JScrollPane(history));
        add(message, BorderLayout.SOUTH);
        setSize(1150, 650);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        refresh.addActionListener(e -> load());
        mode.addActionListener(e -> load());
        targets.addActionListener(e -> select());
        execute.addActionListener(e -> perform());
        upload.addActionListener(e -> upload());
        download.addActionListener(e -> download());
        load();
    }

    String collection() {
        return mode.getSelectedIndex() == 0 ? "/api/quy-trinh/ho-so"
                : mode.getSelectedIndex() == 1 ? "/api/quy-trinh/so-bo" : "/api/quy-trinh/dot";
    }

    long id() { return targets.getSelectedItem() == null ? 0 : ((Entry) targets.getSelectedItem()).id(); }
    String resource() { return mode.getSelectedIndex() == 1 ? "sinh-vien" : "ho-so"; }
    void add(String code, String label) { actions.addItem(new Action(code, label)); }

    void load() {
        String path = collection();
        work(() -> call("READ", path, null), data -> {
            var list = new ArrayList<JsonNode>();
            if (data != null) data.forEach(list::add);
            rows = list;
            targets.removeAllItems();
            for (var r : rows) {
                var d = r.has("dossier") ? r.path("dossier") : r.has("student") ? r.path("student") : r;
                targets.addItem(new Entry(
                        d.has("studentId") && !d.has("id") ? d.path("studentId").asLong() : d.path("id").asLong(),
                        d.has("studentName") ? d.path("studentCode").asText() + " · " + d.path("studentName").asText()
                                : d.has("fullName") ? d.path("studentCode").asText() + " · " + d.path("fullName").asText()
                                : d.path("name").asText()));
            }
            select();
        });
    }

    void select() {
        actions.removeAllItems();
        int i = targets.getSelectedIndex();
        if (i < 0 || i >= rows.size()) return;
        var row = rows.get(i);
        String role = actor.role(), stage = row.path("process").path("values").path("stage").asText();
        StringBuilder text = new StringBuilder(targets.getSelectedItem() + "\n" + stage + "\n");
        for (var event : row.path("process").path("transfers")) {
            text.append("\n").append(event.path("at").asText()).append(" · ").append(event.path("senderName").asText()).append(" → ");
            for (var r : event.path("recipients")) text.append(r.path("name").asText()).append("; ");
            text.append("\n").append(event.path("note").asText());
        }
        history.setText(text.toString());
        history.setCaretPosition(0);
        if (mode.getSelectedIndex() == 1) {
            if (role.equals("NHAN_VIEN_DAO_TAO") || role.equals("NHAN_VIEN_CTSV")) add("DE_XUAT", "Đề xuất sinh viên");
            if (role.contains("DAO_TAO")) { add("SO_BO_DAO_TAO", "Kiểm tra/duyệt học vụ"); add("BAN_GIAO_KHOA", "Bàn giao Khoa"); }
            if (role.contains("CTSV")) add("SO_BO_CTSV", "Kiểm tra/duyệt CTSV");
            if (role.startsWith("PHO_PHONG")) add("XU_LY_NGOAI_LE_SO_BO", "Xử lý ngoại lệ");
        } else if (mode.getSelectedIndex() == 2) {
            if (role.equals("GIAO_VU")) {
                add("CAU_HINH_KE_HOACH", "Cấu hình cấp trường");
                add("GUI_DUYET_DOT", "Gửi Trưởng khoa duyệt");
                add("TRINH_BGH", "Trình BGH");
                add("KHAC_PHUC_KE_HOACH", "Nộp khắc phục");
                add("MO_DANG_KY", "Mở đăng ký");
            }
            if (role.equals("PHO_KHOA")) add("THAM_DINH_KE_HOACH", "Rà soát kế hoạch");
            if (role.equals("TRUONG_KHOA")) add("PHE_DUYET_DOT", "Duyệt kế hoạch");
            if (role.equals("BAN_GIAM_HIEU")) { add("BGH_PHE_DUYET", "BGH phê duyệt"); add("BGH_TRA_LAI", "BGH trả lại"); }
        } else {
            if (role.equals("GIAO_VU")) {
                if (stage.equals("GIAO_VU_VONG_1")) add("KIEM_TRA_VONG_1", "Kiểm tra vòng 1");
                if (stage.equals("GIAO_VU_VONG_2")) add("KIEM_TRA_VONG_2", "Kiểm tra vòng 2");
                if (Set.of("GIAO_VU_VONG_1", "GIAO_VU_VONG_2", "CHO_XAC_MINH").contains(stage)) add("TRA_BO_SUNG", "Trả bổ sung");
                if (stage.equals("GIAO_VU_KIEM_TRA_CUOI_KY")) { add("FINAL_CHECK", "Kiểm tra cuối kỳ"); add("TRA_HO_SO_CUOI_KY", "Trả hồ sơ cuối kỳ"); }
            }
            if ((role.contains("DAO_TAO") || role.contains("CTSV")) && Set.of("CHO_XAC_MINH", "CHO_PHO_PHONG_DAO_TAO", "CHO_PHO_PHONG_CTSV").contains(stage))
                add("VERIFY", "Xác minh / duyệt xác nhận");
            if (role.startsWith("PHO_PHONG") && stage.equals("CHO_XU_LY_NGOAI_LE")) add("XU_LY_NGOAI_LE", "Xử lý ngoại lệ");
            if (role.equals("PHO_KHOA")) {
                if (stage.equals("CHO_PHO_KHOA")) add("REVIEW", "Thẩm định cho đi");
                if (stage.equals("CHO_PHO_KHOA_KET_QUA")) add("FINAL_REVIEW", "Thẩm định kết quả");
                if (stage.equals("CHO_PHO_KHOA_DIEU_CHINH")) { add("THAM_DINH_DIEU_CHINH", "Thẩm định điều chỉnh"); add("TU_CHOI_DIEU_CHINH", "Trả đề nghị"); }
            }
            if (role.equals("TRUONG_KHOA")) {
                if (stage.equals("CHO_TRUONG_KHOA")) { add("APPROVE", "Duyệt cho đi"); add("REJECT", "Từ chối cho đi"); }
                if (stage.equals("CHO_KHOA_PHE_DUYET_KET_QUA")) { add("FINAL_APPROVE", "Duyệt kết quả"); add("FINAL_RETURN", "Trả kết quả"); }
                if (stage.equals("CHO_TRUONG_KHOA_DIEU_CHINH")) add("PHE_DUYET_DIEU_CHINH", "Quyết định điều chỉnh");
                if (row.path("dossier").path("status").asText().equals("CHO_GOI_DON_VI")) {
                    add("GIOI_THIEU_DON_VI", "Giới thiệu đơn vị");
                    add("GIA_HAN_TIM_DON_VI", "Gia hạn tìm đơn vị");
                    add("DUNG_HO_SO", "Dừng hồ sơ");
                }
            }
            if (role.equals("SINH_VIEN") && Set.of("DANG_THUC_TAP", "CHO_DON_VI_XAC_NHAN", "GIAO_VU_KIEM_TRA_CUOI_KY", "CHO_BO_SUNG_CUOI_KY").contains(stage))
                add("REPORT", "Nộp báo cáo");
            if (role.equals("NGUOI_QUAN_LY_THUC_TAP") && stage.equals("DANG_THUC_TAP")) add("TONG_HOP_DON_VI", "Tổng hợp đánh giá");
            if (role.equals("DON_VI_THUC_TAP") && stage.equals("CHO_DON_VI_XAC_NHAN")) { add("UNIT_CONFIRM", "Xác nhận hoàn thành"); add("TRA_LAI_TONG_HOP", "Trả tổng hợp"); }
            if (Set.of("SINH_VIEN", "GIAO_VU", "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "GIANG_VIEN_HUONG_DAN").contains(role) && stage.equals("DANG_THUC_TAP"))
                add("DE_NGHI_DIEU_CHINH", "Đề nghị điều chỉnh / sự cố");
            if (role.contains("DAO_TAO") && stage.equals("CHO_DAO_TAO_GHI_NHAN")) add("RECORD", "Ghi nhận chính thức");
            if (role.equals("BAN_GIAM_HIEU")) add("CHI_DAO_BGH", "Chỉ đạo xử lý");
        }
        execute.setEnabled(actions.getItemCount() > 0);
    }

    void perform() {
        var action = (Action) actions.getSelectedItem();
        if (action == null) return;
        long targetId = id();
        String collection = collection();
        work(() -> {
            var data = new ArrayList<JsonNode>();
            if (mode.getSelectedIndex() != 2) call("READ", "/api/minh-chung/" + resource() + "/" + targetId, null).forEach(data::add);
            return data;
        }, assets -> {
            JTextArea note = new JTextArea(4, 40);
            JTextField deadline = new JTextField();
            JComboBox<String> evidence = new JComboBox<>();
            evidence.addItem("Chọn minh chứng");
            assets.forEach(a -> evidence.addItem(a.path("filename").asText() + " · bản " + a.path("version").asInt()));
            String[] results = action.code().equals("DE_NGHI_DIEU_CHINH")
                    ? new String[]{"DOI_DON_VI", "DOI_PHU_TRACH", "GIA_HAN", "TAM_DUNG", "TIEP_TUC", "BIEN_BAN"}
                    : action.code().contains("NGOAI_LE") ? new String[]{"KIEM_TRA_LAI", "KHONG_DAT"}
                    : new String[]{"DAT", "CAN_BO_SUNG", "KHONG_DAT", "CHO_NGOAI_LE"};
            JComboBox<String> result = new JComboBox<>(results);
            JCheckBox school = new JCheckBox("Quy chế yêu cầu BGH phê duyệt");
            String[] keys = action.code().equals("KIEM_TRA_VONG_1") ? new String[]{"DON_DANG_KY", "MINH_CHUNG"}
                    : action.code().equals("KIEM_TRA_VONG_2") ? new String[]{"DON_VI", "VI_TRI", "MO_TA", "THOI_GIAN", "NGUOI_HUONG_DAN", "DIEU_KIEN"}
                    : new String[]{"BAO_CAO", "NHAT_KY", "PHIEU_NHAN_XET", "PHIEU_DIEM", "XAC_NHAN_DON_VI", "DE_CUONG"};
            JList<String> checks = new JList<>(keys);
            JTextField unit = new JTextField(), manager = new JTextField(), instructor = new JTextField();
            JPanel form = new JPanel();
            form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
            form.add(new JLabel("Căn cứ / ý kiến")); form.add(new JScrollPane(note));
            form.add(new JLabel("Minh chứng")); form.add(evidence);
            form.add(new JLabel("Kết luận / đề nghị")); form.add(result);
            form.add(new JLabel("Thời hạn yyyy-MM-dd")); form.add(deadline);
            if (action.code().equals("PHE_DUYET_DIEU_CHINH") || action.code().equals("GIOI_THIEU_DON_VI")) {
                form.add(new JLabel("Đơn vị mới (mã danh mục)")); form.add(unit);
                form.add(new JLabel("Quản lý mới (mã tài khoản)")); form.add(manager);
                form.add(new JLabel("Hướng dẫn mới (mã tài khoản)")); form.add(instructor);
            }
            if (action.code().equals("CAU_HINH_KE_HOACH")) form.add(school);
            if (action.code().startsWith("KIEM_TRA") || action.code().equals("FINAL_CHECK")) {
                form.add(new JLabel("Chọn đủ các mục đã kiểm tra (Ctrl chọn nhiều)"));
                form.add(new JScrollPane(checks));
            }
            if (JOptionPane.showConfirmDialog(this, new JScrollPane(form), action.label(), JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
            if (note.getText().isBlank()) { JOptionPane.showMessageDialog(this, "Cần ghi căn cứ xử lý."); return; }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("action", action.code());
            body.put("note", note.getText());
            body.put("evidence", evidence.getSelectedIndex() > 0 ? "asset:" + assets.get(evidence.getSelectedIndex() - 1).path("id").asText() : "Hồ sơ kế hoạch");
            body.put("result", result.getSelectedItem());
            body.put("deadline", deadline.getText().isBlank() ? null : deadline.getText());
            body.put("checklist", checks.getSelectedValuesList());
            body.put("data", Map.of("organisationId", unit.getText(), "managerId", manager.getText(),
                    "instructorId", instructor.getText(), "requiresBGH", Boolean.toString(school.isSelected())));
            String path = collection + "/" + targetId, code = action.code();
            if (mode.getSelectedIndex() == 2) {
                path += "/ke-hoach";
                if (Set.of("GUI_DUYET_DOT", "PHE_DUYET_DOT", "MO_DANG_KY").contains(code)) {
                    path = "/api/rounds/" + targetId + "/status";
                    body = Map.of("status", code.equals("GUI_DUYET_DOT") ? "CHO_PHE_DUYET" : code.equals("PHE_DUYET_DOT") ? "DA_PHE_DUYET" : "MO_DANG_KY");
                }
            } else if (mode.getSelectedIndex() == 0) {
                if (code.equals("VERIFY")) { path = "/api/dossiers/" + targetId + "/verification"; body.put("passed", result.getSelectedItem().equals("DAT")); body.put("reason", note.getText()); }
                else if (code.equals("REPORT")) path += "/bao-cao";
                else if (code.equals("FINAL_CHECK")) path += "/kiem-tra-cuoi-ky";
                else if (code.equals("REVIEW")) { path = "/api/dossiers/" + targetId + "/faculty-review"; body = Map.of("comment", note.getText()); }
                else if (code.equals("APPROVE") || code.equals("REJECT")) { path = "/api/dossiers/" + targetId + "/decision"; body = Map.of("approve", code.equals("APPROVE"), "reason", note.getText()); }
                else if (Set.of("FINAL_REVIEW", "FINAL_APPROVE", "FINAL_RETURN", "UNIT_CONFIRM", "RECORD").contains(code)) {
                    path = "/api/tracking/dossiers/" + targetId + "/result/" + (code.equals("FINAL_REVIEW") ? "faculty-review" : code.equals("RECORD") ? "academic-record" : code.equals("UNIT_CONFIRM") ? "unit-confirm" : "faculty-approve");
                    body = code.equals("FINAL_REVIEW") ? Map.of("comment", note.getText())
                            : code.equals("RECORD") ? Map.of("note", note.getText())
                            : code.equals("UNIT_CONFIRM") ? Map.of("note", body.get("evidence"))
                            : Map.of("approve", code.equals("FINAL_APPROVE"), "reason", note.getText());
                } else if (!Set.of("KIEM_TRA_VONG_1", "KIEM_TRA_VONG_2", "TRA_BO_SUNG", "XU_LY_NGOAI_LE", "TRA_HO_SO_CUOI_KY").contains(code))
                    path += "/dieu-chinh";
            }
            String finalPath = path;
            Map<String, Object> payload = body;
            work(() -> call(finalPath.endsWith("/status") ? "UPDATE" : "CREATE", finalPath, payload),
                    r -> { message.setText("Đã lưu và bàn giao."); load(); });
        });
    }

    void upload() {
        if (mode.getSelectedIndex() == 2 || id() == 0) return;
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        String defaultCategory = "SINH_VIEN".equals(actor.role()) ? "BAO_CAO"
                : "DON_VI_THUC_TAP".equals(actor.role()) ? "XAC_NHAN_DON_VI"
                : actor.role().contains("DAO_TAO") ? "HOC_VU"
                : actor.role().contains("CTSV") ? "CTSV" : "PHU_LUC";
        String category = (String) JOptionPane.showInputDialog(this, "Loại minh chứng", "Tải tệp",
                JOptionPane.QUESTION_MESSAGE, null,
                new String[]{"HOC_VU", "CTSV", "BAO_CAO", "XAC_NHAN_DON_VI", "BIEN_BAN", "PHU_LUC", "SAN_PHAM"}, defaultCategory);
        if (category == null) return;
        String endpoint = "/api/minh-chung/" + resource() + "/" + id();
        Path file = chooser.getSelectedFile().toPath();
        work(() -> {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length > SocketProtocol.MAX_BINARY_BYTES) {
                throw new Exception("Tệp vượt quá giới hạn 20 MB.");
            }
            SocketResponse response = socket.upload(endpoint, actor.token(), Map.of("category", category),
                    file.getFileName().toString(), "application/octet-stream", bytes).response();
            if (!response.ok()) throw new Exception(response.message());
            return response.data();
        }, r -> message.setText("Đã lưu tệp minh chứng và phiên bản qua TCP Socket."));
    }

    void download() {
        if (mode.getSelectedIndex() == 2 || id() == 0) return;
        long targetId = id();
        String res = resource();
        work(() -> {
            var data = new ArrayList<JsonNode>();
            call("READ", "/api/minh-chung/" + res + "/" + targetId, null).forEach(data::add);
            return data;
        }, assets -> {
            if (assets.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Chưa có tệp minh chứng để tải xuống.");
                return;
            }
            String[] labels = assets.stream()
                    .map(a -> "v" + a.path("version").asInt() + " · " + a.path("filename").asText() + " (" + a.path("category").asText() + ")")
                    .toArray(String[]::new);
            String picked = (String) JOptionPane.showInputDialog(this, "Chọn tệp minh chứng cần tải xuống",
                    "Tải xuống minh chứng", JOptionPane.QUESTION_MESSAGE, null, labels, labels[labels.length - 1]);
            if (picked == null) return;
            int idx = Arrays.asList(labels).indexOf(picked);
            JsonNode chosen = assets.get(idx);
            String uuid = chosen.path("id").asText();
            JFileChooser saver = new JFileChooser();
            saver.setSelectedFile(new java.io.File(chosen.path("filename").asText("minh-chung.bin")));
            if (saver.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
            Path dest = saver.getSelectedFile().toPath();
            work(() -> {
                SocketResponse.Frame frame = socket.download("/api/minh-chung/" + res + "/" + targetId + "/" + uuid, actor.token());
                if (!frame.response().ok()) throw new Exception(frame.response().message());
                Files.write(dest, frame.safeFileBytes());
                return dest;
            }, saved -> message.setText("Đã tải xuống tệp minh chứng: " + saved.getFileName()));
        });
    }

    JsonNode call(String operation, String path, Object body) throws Exception {
        SocketResponse response = socket.command(operation, path, actor.token(), null, body).response();
        if (!response.ok()) throw new Exception(response.message());
        return response.data() == null ? SocketProtocol.JSON.nullNode() : response.data();
    }

    <T> void work(java.util.concurrent.Callable<T> task, java.util.function.Consumer<T> success) {
        final int seq = ++workSeq;
        busy = true;
        message.setText("Đang xử lý qua TCP Socket…");
        execute.setEnabled(false);
        new SwingWorker<T, Void>() {
            protected T doInBackground() throws Exception { return task.call(); }
            protected void done() {
                try { success.accept(get()); }
                catch (Exception e) {
                    JOptionPane.showMessageDialog(WorkflowWindow.this,
                            (e.getCause() == null ? e : e.getCause()).getMessage(),
                            "Không thực hiện được", JOptionPane.ERROR_MESSAGE);
                    message.setText("Thao tác chưa được lưu.");
                } finally {
                    if (seq == workSeq) {
                        busy = false;
                        if ("Đang xử lý qua TCP Socket…".equals(message.getText())) {
                            message.setText("Sẵn sàng (" + rows.size() + " mục).");
                        }
                        execute.setEnabled(actions.getItemCount() > 0);
                    }
                }
            }
        }.execute();
    }
}
