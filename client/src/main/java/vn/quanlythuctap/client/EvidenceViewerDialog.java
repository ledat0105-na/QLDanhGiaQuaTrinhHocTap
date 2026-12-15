package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.socket.UnifiedEvidenceClient;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.client.ui.Icons;
import vn.quanlythuctap.client.ui.SwingErrorMessages;
import vn.quanlythuctap.client.ui.UiDialog;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Dialog and helper to list, verify (SHA-256), open, or save uploaded evidence files
 * strictly within the signed-in user's server-enforced RBAC scope.
 */
final class EvidenceViewerDialog extends JDialog {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private final UnifiedSocketClient socket;
    private final String token;
    private final String httpBase;
    private final String resource;
    private final long targetId;

    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Bản", "Tên tệp", "Loại", "Dung lượng", "Thời gian tải", "SHA-256 (toàn vẹn)"}, 0) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JLabel statusLabel = new JLabel("Đang tải danh sách minh chứng...");
    private final JButton openBtn = new JButton("Mở xem ngay");
    private final JButton saveBtn = new JButton("Lưu về máy...");
    private final JButton refreshBtn = new JButton("Làm mới");
    private final JButton closeBtn = new JButton("Đóng");
    private List<JsonNode> assets = List.of();

    private EvidenceViewerDialog(Window owner, UnifiedSocketClient socket, String token, String httpBase,
                                 String resource, long targetId, String subjectLabel) {
        super(owner, "Tệp minh chứng · " + (subjectLabel == null || subjectLabel.isBlank() ? resource + " #" + targetId : subjectLabel),
                ModalityType.APPLICATION_MODAL);
        this.socket = socket;
        this.token = token;
        this.httpBase = httpBase == null ? "" : httpBase.replaceAll("/$", "");
        this.resource = resource;
        this.targetId = targetId;

        getContentPane().setBackground(UiTheme.BG_APP);
        setLayout(new BorderLayout(0, 0));

        var header = new JPanel(new BorderLayout(10, 0));
        header.setBackground(UiTheme.BG_HEADER);
        header.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        var title = new JLabel("Tệp minh chứng đã lưu · " + (subjectLabel == null ? "" : subjectLabel));
        title.setFont(UiTheme.FONT_SUBTITLE);
        title.setForeground(Color.WHITE);
        title.setIcon(Icons.logo(24));
        title.setIconTextGap(10);
        header.add(title, BorderLayout.CENTER);
        var hint = new JLabel("Kiểm tra quyền phạm vi & mã băm SHA-256 mỗi lần tải");
        hint.setFont(UiTheme.FONT_SMALL);
        hint.setForeground(new Color(203, 213, 225));
        header.add(hint, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        UiTheme.styleTable(table, 2);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().getColumn(0).setPreferredWidth(55);
        table.getColumnModel().getColumn(1).setPreferredWidth(240);
        table.getColumnModel().getColumn(2).setPreferredWidth(135);
        table.getColumnModel().getColumn(3).setPreferredWidth(90);
        table.getColumnModel().getColumn(4).setPreferredWidth(140);
        table.getColumnModel().getColumn(5).setPreferredWidth(175);
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.getSelectedRow() >= 0) {
                    openSelected();
                }
            }
        });

        var scroll = new JScrollPane(table);
        UiTheme.styleScroll(scroll);
        var centerWrap = new JPanel(new BorderLayout());
        centerWrap.setBackground(UiTheme.BG_APP);
        centerWrap.setBorder(BorderFactory.createEmptyBorder(12, 16, 8, 16));
        centerWrap.add(scroll, BorderLayout.CENTER);
        add(centerWrap, BorderLayout.CENTER);

        UiTheme.stylePrimaryButton(openBtn);
        UiTheme.styleSecondaryButton(saveBtn);
        UiTheme.styleSecondaryButton(refreshBtn);
        UiTheme.styleSecondaryButton(closeBtn);
        openBtn.setEnabled(false);
        saveBtn.setEnabled(false);

        table.getSelectionModel().addListSelectionListener(e -> {
            boolean selected = table.getSelectedRow() >= 0 && table.getSelectedRow() < assets.size();
            openBtn.setEnabled(selected);
            saveBtn.setEnabled(selected);
        });

        openBtn.addActionListener(e -> openSelected());
        saveBtn.addActionListener(e -> saveSelected());
        refreshBtn.addActionListener(e -> loadAssets());
        closeBtn.addActionListener(e -> dispose());

        var bottom = new JPanel(new BorderLayout(12, 0));
        bottom.setBackground(UiTheme.BG_CARD);
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER),
                BorderFactory.createEmptyBorder(10, 16, 10, 16)));
        statusLabel.setFont(UiTheme.FONT_SMALL);
        statusLabel.setForeground(UiTheme.TEXT_SECONDARY);
        bottom.add(statusLabel, BorderLayout.CENTER);

        var btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        btns.add(refreshBtn);
        btns.add(saveBtn);
        btns.add(openBtn);
        btns.add(closeBtn);
        bottom.add(btns, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);

        setSize(900, 480);
        setLocationRelativeTo(owner);
        loadAssets();
    }

    static void showDialog(Component parent, UnifiedSocketClient socket, String token, String httpBase,
                           String resource, long targetId, String subjectLabel) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        var dlg = new EvidenceViewerDialog(owner, socket, token, httpBase, resource, targetId, subjectLabel);
        dlg.setVisible(true);
    }

    static void openDirect(Component parent, UnifiedSocketClient socket, String token, String httpBase,
                           String resource, long targetId, String uuidOrRef, String suggestedFilename) {
        String uuid = extractUuid(uuidOrRef);
        if (uuid == null) {
            showDialog(parent, socket, token, httpBase, resource, targetId, null);
            return;
        }
        new SwingWorker<Path, Void>() {
            @Override protected Path doInBackground() throws Exception {
                String filename = suggestedFilename;
                if (filename == null || filename.isBlank()) {
                    List<JsonNode> list = fetchAssetList(socket, token, httpBase, resource, targetId);
                    for (JsonNode a : list) {
                        if (uuid.equalsIgnoreCase(a.path("id").asText())) {
                            filename = a.path("filename").asText();
                            break;
                        }
                    }
                }
                byte[] bytes = downloadBytes(socket, token, httpBase, resource, targetId, uuid);
                return writeTempFile(filename == null || filename.isBlank() ? ("minh-chung-" + uuid + ".bin") : filename, bytes);
            }

            @Override protected void done() {
                try {
                    Path saved = get();
                    openWithSystemApp(parent, saved);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    UiDialog.error(parent, "Không mở được tệp minh chứng", SwingErrorMessages.toFriendlyMessage(cause));
                }
            }
        }.execute();
    }

    static String extractUuid(String ref) {
        if (ref == null) return null;
        String trimmed = ref.trim();
        if (trimmed.startsWith("asset:")) {
            trimmed = trimmed.substring("asset:".length()).trim();
        }
        return trimmed.matches("[0-9a-fA-F-]{36}") ? trimmed : null;
    }

    private void loadAssets() {
        setBusy(true, "Đang tải danh sách minh chứng...");
        new SwingWorker<List<JsonNode>, Void>() {
            @Override protected List<JsonNode> doInBackground() throws Exception {
                return fetchAssetList(socket, token, httpBase, resource, targetId);
            }

            @Override protected void done() {
                try {
                    assets = get();
                    model.setRowCount(0);
                    for (JsonNode a : assets) {
                        String sha = a.path("sha256").asText("");
                        String shortSha = sha.length() > 16 ? sha.substring(0, 16) + "…" : sha;
                        model.addRow(new Object[]{
                                "v" + a.path("version").asInt(1),
                                a.path("filename").asText(""),
                                a.path("category").asText(""),
                                formatSize(a.path("size").asLong(0)),
                                formatTime(a.path("at").asText("")),
                                shortSha
                        });
                    }
                    if (!assets.isEmpty()) {
                        table.setRowSelectionInterval(assets.size() - 1, assets.size() - 1);
                        statusLabel.setText("Có " + assets.size() + " tệp minh chứng · Nhấp đúp hoặc bấm 'Mở xem ngay' để đọc nội dung.");
                    } else {
                        statusLabel.setText("Chưa có tệp minh chứng nào được tải lên cho mục này.");
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    String msg = SwingErrorMessages.toFriendlyMessage(cause);
                    statusLabel.setText(msg);
                    UiDialog.error(EvidenceViewerDialog.this, "Không đọc được danh sách minh chứng", msg);
                } finally {
                    setBusy(false, null);
                }
            }
        }.execute();
    }

    private void openSelected() {
        int idx = table.getSelectedRow();
        if (idx < 0 || idx >= assets.size()) return;
        JsonNode asset = assets.get(idx);
        String uuid = asset.path("id").asText();
        String filename = asset.path("filename").asText("minh-chung");
        setBusy(true, "Đang tải và xác thực SHA-256: " + filename + "...");
        new SwingWorker<Path, Void>() {
            @Override protected Path doInBackground() throws Exception {
                byte[] bytes = downloadBytes(socket, token, httpBase, resource, targetId, uuid);
                return writeTempFile(filename, bytes);
            }

            @Override protected void done() {
                try {
                    Path tempFile = get();
                    openWithSystemApp(EvidenceViewerDialog.this, tempFile);
                    statusLabel.setText("Đã xác thực SHA-256 và mở tệp: " + filename);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    String msg = SwingErrorMessages.toFriendlyMessage(cause);
                    statusLabel.setText(msg);
                    UiDialog.error(EvidenceViewerDialog.this, "Không mở được tệp minh chứng", msg);
                } finally {
                    setBusy(false, null);
                }
            }
        }.execute();
    }

    private void saveSelected() {
        int idx = table.getSelectedRow();
        if (idx < 0 || idx >= assets.size()) return;
        JsonNode asset = assets.get(idx);
        String uuid = asset.path("id").asText();
        String filename = sanitizeFilename(asset.path("filename").asText("minh-chung"));
        var chooser = new JFileChooser();
        chooser.setDialogTitle("Lưu tệp minh chứng về máy");
        chooser.setSelectedFile(new File(filename));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path dest = chooser.getSelectedFile().toPath();
        setBusy(true, "Đang tải và xác thực SHA-256: " + filename + "...");
        new SwingWorker<Path, Void>() {
            @Override protected Path doInBackground() throws Exception {
                byte[] bytes = downloadBytes(socket, token, httpBase, resource, targetId, uuid);
                Files.write(dest, bytes);
                return dest;
            }

            @Override protected void done() {
                try {
                    Path saved = get();
                    statusLabel.setText("Đã lưu tệp (SHA-256 hợp lệ): " + saved.toAbsolutePath());
                    UiDialog.info(EvidenceViewerDialog.this, "Tải xuống thành công",
                            "Đã xác thực toàn vẹn SHA-256 và lưu tệp tại:\n" + saved.toAbsolutePath());
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    String msg = SwingErrorMessages.toFriendlyMessage(cause);
                    statusLabel.setText(msg);
                    UiDialog.error(EvidenceViewerDialog.this, "Không lưu được tệp minh chứng", msg);
                } finally {
                    setBusy(false, null);
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy, String text) {
        if (text != null) statusLabel.setText(text);
        refreshBtn.setEnabled(!busy);
        boolean selected = !busy && table.getSelectedRow() >= 0 && table.getSelectedRow() < assets.size();
        openBtn.setEnabled(selected);
        saveBtn.setEnabled(selected);
    }

    private static List<JsonNode> fetchAssetList(UnifiedSocketClient socket, String token, String httpBase,
                                                 String resource, long targetId) throws Exception {
        JsonNode node;
        if (socket != null) {
            var res = socket.send("EVIDENCE_LIST", token, Map.of("resource", resource, "id", targetId));
            if (!res.success()) {
                throw new Exception(res.message() == null || res.message().isBlank()
                        ? "Không thể tải danh sách minh chứng." : res.message());
            }
            node = res.payload();
        } else {
            var req = HttpRequest.newBuilder(URI.create(httpBase + "/api/minh-chung/" + resource + "/" + targetId))
                    .header("Authorization", "Bearer " + token).GET().build();
            var resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            node = JSON.readTree(resp.body());
            if (resp.statusCode() >= 400) {
                throw new Exception(node.path("message").asText("Không thể tải danh sách minh chứng."));
            }
        }
        var out = new ArrayList<JsonNode>();
        if (node != null && node.isArray()) {
            node.forEach(out::add);
        }
        return out;
    }

    private static byte[] downloadBytes(UnifiedSocketClient socket, String token, String httpBase,
                                        String resource, long targetId, String uuid) throws Exception {
        if (socket != null) {
            return UnifiedEvidenceClient.downloadBytes(socket, token, resource, targetId, uuid);
        }
        var req = HttpRequest.newBuilder(URI.create(httpBase + "/api/minh-chung/" + resource + "/" + targetId + "/" + uuid))
                .header("Authorization", "Bearer " + token).GET().build();
        var resp = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (resp.statusCode() >= 400) {
            throw new Exception("Không thể tải tệp minh chứng (HTTP " + resp.statusCode() + ").");
        }
        return resp.body();
    }

    private static Path writeTempFile(String originalName, byte[] bytes) throws Exception {
        Path dir = Files.createTempDirectory("qltt-evidence-");
        String safe = sanitizeFilename(originalName);
        Path target = dir.resolve(safe).normalize();
        if (!target.startsWith(dir)) {
            target = dir.resolve("minh-chung.bin");
        }
        Files.write(target, bytes);
        target.toFile().deleteOnExit();
        dir.toFile().deleteOnExit();
        return target;
    }

    private static void openWithSystemApp(Component parent, Path file) throws Exception {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(file.toFile());
        } else {
            UiDialog.info(parent, "Đã tải tệp minh chứng",
                    "Môi trường không hỗ trợ tự mở ứng dụng. Tệp đã được lưu tạm tại:\n" + file.toAbsolutePath());
        }
    }

    private static String sanitizeFilename(String filename) {
        if (filename == null || filename.isBlank()) return "minh-chung";
        String base = Path.of(filename).getFileName().toString();
        String cleaned = base.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        return cleaned.isBlank() ? "minh-chung" : cleaned;
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private static String formatTime(String iso) {
        if (iso == null || iso.isBlank()) return "";
        try {
            var dt = LocalDateTime.parse(iso.length() > 19 ? iso.substring(0, 19) : iso);
            return dt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        } catch (Exception e) {
            return iso;
        }
    }
}
