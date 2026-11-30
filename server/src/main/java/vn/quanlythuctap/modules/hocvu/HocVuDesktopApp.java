package vn.quanlythuctap.modules.hocvu;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JTabbedPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

public final class HocVuDesktopApp {
    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 5050;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().findAndRegisterModules();
    private static final List<Entity> ENTITIES = List.of(
        new Entity("school-units", "Đơn vị nhà trường", List.of(
            Field.choice("name", "Tên đơn vị"), Field.choice("type", "Loại đơn vị",
                "KHOA", "PHONG_DAO_TAO", "PHONG_CTSV", "HANH_CHINH", "BAN_GIAM_HIEU", "KHAC"),
            Field.choice("status", "Trạng thái", "HOAT_DONG", "NGUNG_HOAT_DONG"))),
        new Entity("internship-units", "Đơn vị thực tập", List.of(
            Field.choice("name", "Tên đơn vị"), Field.choice("address", "Địa chỉ"),
            Field.choice("representative", "Người đại diện"), Field.choice("phone", "Điện thoại"),
            Field.choice("status", "Trạng thái", "HOAT_DONG", "NGUNG_HOAT_DONG"))),
        new Entity("accounts", "Tài khoản", List.of(
            Field.choice("username", "Tên đăng nhập"), Field.choice("fullName", "Họ tên"),
            Field.choice("email", "Email"), Field.choice("status", "Trạng thái", "HOAT_DONG", "BI_KHOA"))),
        new Entity("roles", "Vai trò theo phạm vi", List.of(
            Field.number("accountId", "ID tài khoản"), Field.optionalNumber("schoolUnitId", "ID đơn vị nhà trường"),
            Field.optionalNumber("internshipUnitId", "ID đơn vị thực tập"),
            Field.choice("role", "Vai trò", "SINH_VIEN", "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA",
                "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV",
                "HANH_CHINH", "BAN_GIAM_HIEU", "GIANG_VIEN_HUONG_DAN", "DON_VI_THUC_TAP",
                "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "QUAN_TRI"),
            Field.choice("validFrom", "Hiệu lực từ (YYYY-MM-DD)"),
            Field.optionalChoice("validTo", "Hiệu lực đến (YYYY-MM-DD)"))),
        new Entity("students", "Sinh viên", List.of(
            Field.number("accountId", "ID tài khoản"), Field.number("facultyId", "ID khoa"),
            Field.choice("studentCode", "Mã sinh viên"), Field.choice("className", "Lớp"),
            Field.choice("major", "Ngành"), Field.choice("birthDate", "Ngày sinh (YYYY-MM-DD)"),
            Field.choice("status", "Trạng thái học", "DANG_HOC", "BAO_LUU", "THOI_HOC", "DA_TOT_NGHIEP")))
    );

    private HocVuSocketClient client;
    private final String host;
    private final int port;

    private HocVuDesktopApp(String host, int port) {
        this.host = host;
        this.port = port;
    }

    private void show() {
        JFrame frame = new JFrame("Quản lý học vụ — TCP Socket");
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.setSize(1050, 620);
        frame.setLocationRelativeTo(null);
        JTabbedPane tabs = new JTabbedPane();
        for (Entity entity : ENTITIES) tabs.addTab(entity.title(), createPanel(entity));
        frame.add(tabs, BorderLayout.CENTER);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                closeConnection();
            }
        });
        frame.setVisible(true);
    }

    private JPanel createPanel(Entity entity) {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        DefaultTableModel tableModel = new DefaultTableModel(columnNames(entity), 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        JTable table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        List<JsonNode> records = new ArrayList<>();

        JButton refresh = new JButton("Tải lại");
        JButton create = new JButton("Thêm");
        JButton update = new JButton("Sửa");
        JButton delete = new JButton("Xóa");
        JPanel actions = new JPanel();
        actions.add(refresh);
        actions.add(create);
        actions.add(update);
        actions.add(delete);
        panel.add(actions, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);

        refresh.addActionListener(event -> refresh(entity, records, tableModel));
        create.addActionListener(event -> editRecord(entity, null, table, records, tableModel));
        update.addActionListener(event -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                showError(panel, "Chọn bản ghi cần sửa.");
                return;
            }
            int modelRow = table.convertRowIndexToModel(row);
            editRecord(entity, records.get(modelRow), table, records, tableModel);
        });
        delete.addActionListener(event -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                showError(panel, "Chọn bản ghi cần xóa.");
                return;
            }
            int modelRow = table.convertRowIndexToModel(row);
            JsonNode record = records.get(modelRow);
            if (JOptionPane.showConfirmDialog(panel, "Xóa bản ghi #" + record.path("id").asLong() + "?",
                "Xác nhận", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
            try {
                socket().request("delete", entity.key(), record.path("id").asLong(), null);
                refresh(entity, records, tableModel);
            } catch (IOException exception) {
                showError(panel, exception.getMessage());
            }
        });

        refresh(entity, records, tableModel);
        return panel;
    }

    private void refresh(Entity entity, List<JsonNode> records, DefaultTableModel tableModel) {
        try {
            JsonNode response = socket().request("list", entity.key(), null, null);
            records.clear();
            tableModel.setRowCount(0);
            for (JsonNode record : response) {
                records.add(record);
                Object[] values = new Object[entity.fields().size() + 1];
                values[0] = record.path("id").asLong();
                for (int index = 0; index < entity.fields().size(); index++) {
                    JsonNode value = record.get(entity.fields().get(index).name());
                    values[index + 1] = value == null || value.isNull() ? "" : value.asText();
                }
                tableModel.addRow(values);
            }
        } catch (IOException exception) {
            showError(null, exception.getMessage());
        }
    }

    private void editRecord(Entity entity, JsonNode existing, JTable table,
                            List<JsonNode> records, DefaultTableModel tableModel) {
        JPanel fieldsPanel = new JPanel(new GridLayout(entity.fields().size(), 2, 8, 8));
        List<JTextField> textFields = new ArrayList<>();
        List<JComboBox<String>> choiceFields = new ArrayList<>();
        for (Field field : entity.fields()) {
            fieldsPanel.add(new JLabel(field.label()));
            if (field.options().length > 0) {
                JComboBox<String> input = new JComboBox<>(field.options());
                input.setEditable(true);
                if (existing != null && existing.hasNonNull(field.name())) {
                    input.setSelectedItem(existing.get(field.name()).asText());
                }
                choiceFields.add(input);
                textFields.add(null);
                fieldsPanel.add(input);
            } else {
                JTextField input = new JTextField(existing == null || !existing.hasNonNull(field.name())
                    ? "" : existing.get(field.name()).asText(), 24);
                textFields.add(input);
                choiceFields.add(null);
                fieldsPanel.add(input);
            }
        }

        JScrollPane scroll = new JScrollPane(fieldsPanel);
        scroll.setPreferredSize(new Dimension(560, Math.min(420, entity.fields().size() * 45)));
        int answer = JOptionPane.showConfirmDialog(table, scroll,
            existing == null ? "Thêm " + entity.title() : "Sửa " + entity.title(),
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) return;

        ObjectNode data = OBJECT_MAPPER.createObjectNode();
        try {
            for (int index = 0; index < entity.fields().size(); index++) {
                Field field = entity.fields().get(index);
                String value = choiceFields.get(index) == null
                    ? textFields.get(index).getText().trim()
                    : String.valueOf(choiceFields.get(index).getSelectedItem()).trim();
                if (value.isEmpty() && field.optional()) {
                    data.putNull(field.name());
                } else if (value.isEmpty()) {
                    throw new IllegalArgumentException(field.label() + " là bắt buộc.");
                } else if (field.numeric()) {
                    data.put(field.name(), Long.parseLong(value));
                } else {
                    data.put(field.name(), value);
                }
            }
            socket().request(existing == null ? "create" : "update", entity.key(),
                existing == null ? null : existing.path("id").asLong(), data);
            refresh(entity, records, tableModel);
        } catch (IllegalArgumentException | IOException exception) {
            showError(table, exception.getMessage());
        }
    }

    private String[] columnNames(Entity entity) {
        List<String> names = new ArrayList<>();
        names.add("ID");
        for (Field field : entity.fields()) names.add(field.label());
        return names.toArray(String[]::new);
    }

    private HocVuSocketClient socket() throws IOException {
        if (client == null || client.isClosed()) client = new HocVuSocketClient(host, port);
        return client;
    }

    private void closeConnection() {
        if (client == null) return;
        try {
            client.close();
        } catch (IOException exception) {
            System.err.println("Không thể đóng kết nối học vụ: " + exception.getMessage());
        }
    }

    private void showError(java.awt.Component parent, String message) {
        JOptionPane.showMessageDialog(parent, message == null ? "Lỗi socket không xác định." : message,
            "Lỗi", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : DEFAULT_HOST;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_PORT;
        SwingUtilities.invokeLater(() -> new HocVuDesktopApp(host, port).show());
    }

    private record Entity(String key, String title, List<Field> fields) {}

    private record Field(String name, String label, boolean optional, boolean numeric, String[] options) {
        private static Field choice(String name, String label, String... options) {
            return new Field(name, label, false, false, options);
        }

        private static Field optionalChoice(String name, String label) {
            return new Field(name, label, true, false, new String[0]);
        }

        private static Field number(String name, String label) {
            return new Field(name, label, false, true, new String[0]);
        }

        private static Field optionalNumber(String name, String label) {
            return new Field(name, label, true, true, new String[0]);
        }
    }
}
