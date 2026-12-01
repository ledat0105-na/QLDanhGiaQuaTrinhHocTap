package vn.quanlythuctap.client;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote;
import vn.quanlythuctap.api.InternshipRemote.Dossier;
import vn.quanlythuctap.api.InternshipRemote.Organisation;
import vn.quanlythuctap.api.InternshipRemote.Round;
import vn.quanlythuctap.api.InternshipRemote.Session;

import javax.swing.*;
import java.awt.*;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class ClientController {
    private record Login(InternshipRemote remote, Session session) {
    }

    private record Options(Round[] rounds, Organisation[] organisations) {
    }

    private final InternshipView view;
    private final String host;
    private final int port;
    private final String apiUrl;
    private InternshipRemote remote;
    private Session session;

    ClientController(InternshipView view, String host, int port, String apiUrl) {
        this.view = view;
        this.host = host;
        this.port = port;
        this.apiUrl = apiUrl;
        view.login.addActionListener(e -> signIn());
        view.logout.addActionListener(e -> signOut());
        view.refresh.addActionListener(e -> refresh());
        view.catalog.addActionListener(e -> openAcademicCatalog());
        view.courseClasses.addActionListener(e -> openCourseClasses());
        view.submit.addActionListener(e -> openSubmission());
        view.approve.addActionListener(e -> decide(true));
        view.reject.addActionListener(e -> decide(false));
        view.table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 2 && view.selection() != null) {
                    var details = new JTextArea(view.selection().description(), 8, 40);
                    details.setEditable(false);
                    details.setLineWrap(true);
                    details.setWrapStyleWord(true);
                    JOptionPane.showMessageDialog(view, new JScrollPane(details), "Mô tả hồ sơ",
                            JOptionPane.INFORMATION_MESSAGE);
                }
            }
        });
    }

    private void signIn() {
        String username = view.username.getText();
        char[] password = view.password.getPassword();
        view.password.setText("");
        work(() -> {
            try {
                var registry = LocateRegistry.getRegistry(host, port);
                var service = (InternshipRemote) registry.lookup(InternshipRemote.NAME);
                return new Login(service, service.login(username, password));
            } finally {
                Arrays.fill(password, '\0');
            }
        }, login -> {
            remote = login.remote;
            session = login.session;
            view.showSession(session);
            showInfo("Đăng nhập thành công. Xin chào " + session.name() + ".");
            refresh();
        });
    }

    private void signOut() {
        work(() -> {
            remote.logout(session.token());
            return null;
        }, result -> {
            session = null;
            remote = null;
            view.showLogin();
            showInfo("Đã đăng xuất.");
        });
    }

    private void refresh() {
        work(() -> remote.dossiers(session.token()), rows -> {
            view.showRows(rows);
            if (!session.student() && !session.facultyHead()) {
                view.status.setText("Đang đăng nhập với vai trò " + session.role()
                        + ". Tài khoản này chỉ có quyền xem hồ sơ trong bản hiện tại.");
            }
        });
    }

    private void openAcademicCatalog() {
        var catalog = new AcademicCatalogWindow(view, new AcademicCatalogApi(apiUrl), session);
        catalog.setVisible(true);
    }

    private void openCourseClasses() {
        var window = new CourseClassWindow(view, new AcademicCatalogApi(apiUrl), session);
        window.setVisible(true);
    }

    private void openSubmission() {
        work(() -> new Options(remote.rounds(session.token()), remote.organisations(session.token())), options -> {
            if (options.rounds.length == 0) {
                showError("Chưa có đợt đăng ký dành cho bạn.");
                return;
            }
            var round = new JComboBox<>(options.rounds);
            var organisation = new JComboBox<Organisation>();
            organisation.addItem(new Organisation(0, "Chưa có đơn vị"));
            for (Organisation item : options.organisations) organisation.addItem(item);
            var position = new JTextField(24);
            var description = new JTextField(24);
            var form = new JPanel(new GridLayout(0, 2, 8, 8));
            form.add(new JLabel("Đợt và điều kiện"));
            form.add(round);
            form.add(new JLabel("Đơn vị"));
            form.add(organisation);
            form.add(new JLabel("Vị trí dự kiến"));
            form.add(position);
            form.add(new JLabel("Mô tả"));
            form.add(description);
            if (JOptionPane.showConfirmDialog(view, form, "Nộp hồ sơ", JOptionPane.OK_CANCEL_OPTION)
                    != JOptionPane.OK_OPTION) return;
            var selectedRound = (Round) round.getSelectedItem();
            var selectedOrg = (Organisation) organisation.getSelectedItem();
            String title = position.getText();
            String detail = description.getText();
            work(() -> {
                remote.submit(session.token(), selectedRound.id(), selectedOrg.id(), title, detail);
                return null;
            }, result -> {
                showInfo("Đã nộp hồ sơ thành công.");
                refresh();
            });
        });
    }

    private void decide(boolean approve) {
        Dossier row = view.selection();
        if (row == null || !row.status().equals("CHO_DUYET")) {
            showError("Hãy chọn một hồ sơ đang chờ duyệt.");
            return;
        }
        String reason = approve ? "" : JOptionPane.showInputDialog(view, "Nhập lý do từ chối");
        if (reason == null) return;
        if (approve && JOptionPane.showConfirmDialog(view, "Duyệt hồ sơ số " + row.id() + "?",
                "Xác nhận", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        work(() -> {
            remote.decide(session.token(), row.id(), approve, reason);
            return null;
        }, result -> {
            showInfo(approve ? "Đã duyệt hồ sơ." : "Đã từ chối hồ sơ.");
            refresh();
        });
    }

    private <T> void work(Callable<T> action, Consumer<T> success) {
        view.busy(true);
        view.status.setText("Đang xử lý...");
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return action.call();
            }

            @Override
            protected void done() {
                view.busy(false);
                try {
                    T result = get();
                    view.status.setText(" ");
                    success.accept(result);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError("Thao tác bị gián đoạn.");
                } catch (ExecutionException e) {
                    var cause = e.getCause();
                    if (cause instanceof BusinessException) {
                        showError(cause.getMessage());
                        if (cause.getMessage().startsWith("Phiên đã hết hạn") || cause.getMessage().startsWith("Tài khoản không còn")) {
                            session = null;
                            remote = null;
                            view.showLogin();
                        }
                    } else {
                        showError("Lỗi kết nối hoặc xử lý. Kiểm tra server RMI tại " + host + ":" + port + ".");
                        if (cause instanceof RemoteException) {
                            session = null;
                            remote = null;
                            view.showLogin();
                        }
                    }
                }
            }
        }.execute();
    }

    private void showInfo(String message) {
        JOptionPane.showMessageDialog(view, message, "Thông báo", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(String message) {
        view.status.setText(" ");
        JOptionPane.showMessageDialog(view, message, "Thông báo lỗi", JOptionPane.ERROR_MESSAGE);
    }
}
