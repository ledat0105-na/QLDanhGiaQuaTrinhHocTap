package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * 3-step Forgot Password modal dialog backed by UnifiedSocketClient:
 * 1) Username + registered Gmail -> request 6-digit OTP
 * 2) Enter 6-digit OTP within strict 60s countdown (locks input at 0s)
 * 3) Create new password using verified resetToken
 */
final class ForgotPasswordDialog extends JDialog {
    @FunctionalInterface
    interface SocketSupplier {
        UnifiedSocketClient getConnected() throws Exception;
    }

    private final SocketSupplier socketSupplier;
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private final JLabel status = new JLabel(" ");

    private final JTextField usernameField = new JTextField(22);
    private final JTextField emailField = new JTextField("lenguyenhai43@gmail.com", 22);
    private final JButton sendOtpBtn = new JButton("Gửi mã OTP");

    private final JLabel deliveryLabel = new JLabel(" ");
    private final JLabel countdownLabel = new JLabel("Mã OTP có hiệu lực trong: 60s");
    private final JTextField otpField = new JTextField(10);
    private final JButton verifyOtpBtn = new JButton("Xác nhận OTP");
    private final JButton resendOtpBtn = new JButton("Gửi lại mã");
    private final JButton backBtn = new JButton("Quay lại");

    private final JPasswordField newPasswordField = new JPasswordField(22);
    private final JPasswordField confirmPasswordField = new JPasswordField(22);
    private final JButton resetBtn = new JButton("Đổi mật khẩu");

    private javax.swing.Timer countdownTimer;
    private int secondsRemaining;
    private String verifiedResetToken;
    private String completedUsername;

    ForgotPasswordDialog(Frame owner, String initialUsername, SocketSupplier socketSupplier) {
        super(owner, "Quên mật khẩu · Xác thực OTP Gmail", ModalityType.APPLICATION_MODAL);
        this.socketSupplier = socketSupplier;
        if (initialUsername != null && !initialUsername.isBlank()) {
            usernameField.setText(initialUsername.trim());
        }
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        getContentPane().setBackground(UiTheme.BG_APP);
        setMinimumSize(new Dimension(460, 320));

        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(14, 18, 6, 18));
        body.add(buildRequestStep(), "request");
        body.add(buildVerifyStep(), "verify");
        body.add(buildResetStep(), "reset");
        add(body, BorderLayout.CENTER);

        status.setBorder(BorderFactory.createEmptyBorder(4, 18, 12, 18));
        status.setForeground(UiTheme.TEXT_SECONDARY);
        add(status, BorderLayout.SOUTH);

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                stopCountdown();
            }
        });

        pack();
        setSize(480, 340);
        setLocationRelativeTo(owner);
        cards.show(body, "request");
    }

    String completedUsername() {
        return completedUsername;
    }

    private JPanel buildRequestStep() {
        var panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        UiTheme.styleInput(usernameField);
        UiTheme.styleInput(emailField);
        UiTheme.stylePrimaryButton(sendOtpBtn);

        var c = new GridBagConstraints();
        c.gridx = 0; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy = 0; c.insets = new Insets(0, 0, 8, 0);
        panel.add(new JLabel("Nhập tên đăng nhập và Gmail đã đăng ký để nhận mã OTP 6 chữ số:"), c);
        c.gridy = 1; c.insets = new Insets(4, 0, 2, 0);
        panel.add(new JLabel("Tên đăng nhập:"), c);
        c.gridy = 2; c.insets = new Insets(0, 0, 8, 0);
        panel.add(usernameField, c);
        c.gridy = 3; c.insets = new Insets(4, 0, 2, 0);
        panel.add(new JLabel("Gmail đã đăng ký:"), c);
        c.gridy = 4; c.insets = new Insets(0, 0, 12, 0);
        panel.add(emailField, c);
        c.gridy = 5; c.insets = new Insets(0, 0, 0, 0);
        panel.add(sendOtpBtn, c);

        sendOtpBtn.addActionListener(e -> requestOtp());
        return panel;
    }

    private JPanel buildVerifyStep() {
        var panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        UiTheme.styleInput(otpField);
        otpField.setHorizontalAlignment(SwingConstants.CENTER);
        otpField.setFont(UiTheme.FONT_TITLE);
        UiTheme.stylePrimaryButton(verifyOtpBtn);
        UiTheme.styleSecondaryButton(resendOtpBtn);
        UiTheme.styleSecondaryButton(backBtn);

        countdownLabel.setFont(UiTheme.FONT_BOLD);
        countdownLabel.setForeground(UiTheme.PRIMARY);
        deliveryLabel.setForeground(UiTheme.TEXT_SECONDARY);

        var c = new GridBagConstraints();
        c.gridx = 0; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy = 0; c.insets = new Insets(0, 0, 6, 0);
        panel.add(deliveryLabel, c);
        c.gridy = 1; c.insets = new Insets(0, 0, 10, 0);
        panel.add(countdownLabel, c);
        c.gridy = 2; c.insets = new Insets(2, 0, 2, 0);
        panel.add(new JLabel("Nhập mã OTP (6 chữ số):"), c);
        c.gridy = 3; c.insets = new Insets(0, 0, 12, 0);
        panel.add(otpField, c);

        var btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        btns.add(backBtn);
        btns.add(resendOtpBtn);
        btns.add(verifyOtpBtn);
        c.gridy = 4; c.insets = new Insets(0, 0, 0, 0);
        panel.add(btns, c);

        verifyOtpBtn.addActionListener(e -> verifyOtp());
        resendOtpBtn.addActionListener(e -> requestOtp());
        backBtn.addActionListener(e -> {
            stopCountdown();
            status.setText(" ");
            cards.show(body, "request");
        });
        return panel;
    }

    private JPanel buildResetStep() {
        var panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        UiTheme.styleInput(newPasswordField);
        UiTheme.styleInput(confirmPasswordField);
        UiTheme.stylePrimaryButton(resetBtn);

        var c = new GridBagConstraints();
        c.gridx = 0; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy = 0; c.insets = new Insets(0, 0, 8, 0);
        panel.add(new JLabel("Xác thực OTP thành công. Tạo mật khẩu mới (tối thiểu 8 ký tự, Hoa/thường/số):"), c);
        c.gridy = 1; c.insets = new Insets(4, 0, 2, 0);
        panel.add(new JLabel("Mật khẩu mới:"), c);
        c.gridy = 2; c.insets = new Insets(0, 0, 8, 0);
        panel.add(newPasswordField, c);
        c.gridy = 3; c.insets = new Insets(4, 0, 2, 0);
        panel.add(new JLabel("Nhập lại mật khẩu mới:"), c);
        c.gridy = 4; c.insets = new Insets(0, 0, 12, 0);
        panel.add(confirmPasswordField, c);
        c.gridy = 5; c.insets = new Insets(0, 0, 0, 0);
        panel.add(resetBtn, c);

        resetBtn.addActionListener(e -> resetPassword());
        return panel;
    }

    private void requestOtp() {
        String username = usernameField.getText().trim();
        String email = emailField.getText().trim();
        if (username.isEmpty() || email.isEmpty()) {
            showError("Vui lòng nhập đầy đủ tên đăng nhập và Gmail đã đăng ký.");
            return;
        }
        sendOtpBtn.setEnabled(false);
        resendOtpBtn.setEnabled(false);
        status.setText("Đang gửi yêu cầu OTP tới server...");

        new SwingWorker<JsonNode, Void>() {
            @Override
            protected JsonNode doInBackground() throws Exception {
                UnifiedSocketClient socket = socketSupplier.getConnected();
                return socket.send("FORGOT_PASSWORD_REQUEST", "", Map.of(
                        "username", username,
                        "email", email
                )).payload();
            }

            @Override
            protected void done() {
                sendOtpBtn.setEnabled(true);
                resendOtpBtn.setEnabled(true);
                try {
                    JsonNode res = get();
                    int ttl = res.path("expiresInSeconds").asInt(60);
                    String msg = res.path("message").asText("Đã gửi mã OTP 6 chữ số.");
                    String devOtp = res.path("devOtp").asText("");
                    deliveryLabel.setText("<html><body style='width:400px'>" + msg
                            + (devOtp.isBlank() ? "" : "<br/><b>[Dev OTP]: " + devOtp + "</b>")
                            + "</body></html>");
                    otpField.setText("");
                    otpField.setEnabled(true);
                    verifyOtpBtn.setEnabled(true);
                    startCountdown(ttl);
                    status.setText("Nhập mã OTP 6 chữ số trước khi hết giờ.");
                    cards.show(body, "verify");
                    otpField.requestFocusInWindow();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    showError(rootMessage(ex));
                }
            }
        }.execute();
    }

    private void verifyOtp() {
        if (secondsRemaining <= 0) {
            otpField.setEnabled(false);
            verifyOtpBtn.setEnabled(false);
            showError("Mã OTP đã hết hạn (60 giây). Vui lòng gửi lại mã mới.");
            return;
        }
        String username = usernameField.getText().trim();
        String otp = otpField.getText().trim();
        if (!otp.matches("\\d{6}")) {
            showError("Mã OTP phải gồm đúng 6 chữ số.");
            return;
        }
        verifyOtpBtn.setEnabled(false);
        status.setText("Đang kiểm tra mã OTP...");

        new SwingWorker<JsonNode, Void>() {
            @Override
            protected JsonNode doInBackground() throws Exception {
                UnifiedSocketClient socket = socketSupplier.getConnected();
                return socket.send("FORGOT_PASSWORD_VERIFY", "", Map.of(
                        "username", username,
                        "otp", otp
                )).payload();
            }

            @Override
            protected void done() {
                try {
                    JsonNode res = get();
                    verifiedResetToken = res.path("resetToken").asText("");
                    stopCountdown();
                    newPasswordField.setText("");
                    confirmPasswordField.setText("");
                    status.setText("Nhập mật khẩu mới cho tài khoản " + username + ".");
                    cards.show(body, "reset");
                    newPasswordField.requestFocusInWindow();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    if (secondsRemaining > 0) verifyOtpBtn.setEnabled(true);
                    showError(rootMessage(ex));
                }
            }
        }.execute();
    }

    private void resetPassword() {
        char[] pw1 = newPasswordField.getPassword();
        char[] pw2 = confirmPasswordField.getPassword();
        try {
            if (!Arrays.equals(pw1, pw2)) {
                showError("Mật khẩu xác nhận không khớp.");
                return;
            }
            String username = usernameField.getText().trim();
            String newPw = new String(pw1);
            resetBtn.setEnabled(false);
            status.setText("Đang cập nhật mật khẩu mới...");

            new SwingWorker<JsonNode, Void>() {
                @Override
                protected JsonNode doInBackground() throws Exception {
                    UnifiedSocketClient socket = socketSupplier.getConnected();
                    return socket.send("FORGOT_PASSWORD_RESET", "", Map.of(
                            "username", username,
                            "resetToken", verifiedResetToken == null ? "" : verifiedResetToken,
                            "newPassword", newPw
                    )).payload();
                }

                @Override
                protected void done() {
                    resetBtn.setEnabled(true);
                    try {
                        JsonNode res = get();
                        completedUsername = res.path("username").asText(username);
                        JOptionPane.showMessageDialog(ForgotPasswordDialog.this,
                                "Đổi mật khẩu thành công! Bạn có thể đăng nhập bằng mật khẩu mới.",
                                "Thành công", JOptionPane.INFORMATION_MESSAGE);
                        dispose();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException ex) {
                        showError(rootMessage(ex));
                    }
                }
            }.execute();
        } finally {
            Arrays.fill(pw1, '\0');
            Arrays.fill(pw2, '\0');
        }
    }

    private void startCountdown(int seconds) {
        stopCountdown();
        secondsRemaining = seconds;
        updateCountdownUi();
        countdownTimer = new javax.swing.Timer(1000, e -> {
            secondsRemaining--;
            updateCountdownUi();
        });
        countdownTimer.start();
    }

    private void updateCountdownUi() {
        if (secondsRemaining > 0) {
            countdownLabel.setForeground(secondsRemaining <= 10 ? UiTheme.DANGER : UiTheme.PRIMARY);
            countdownLabel.setText("Mã OTP có hiệu lực trong: " + secondsRemaining + "s");
        } else {
            stopCountdown();
            otpField.setEnabled(false);
            verifyOtpBtn.setEnabled(false);
            countdownLabel.setForeground(UiTheme.DANGER);
            countdownLabel.setText("Mã OTP đã hết hạn (60 giây). Không thể nhập nữa — hãy gửi lại mã mới.");
            status.setText("Hết thời gian 60 giây. Bấm 'Gửi lại mã' để nhận OTP mới.");
        }
    }

    private void stopCountdown() {
        if (countdownTimer != null) {
            countdownTimer.stop();
            countdownTimer = null;
        }
    }

    private void showError(String msg) {
        status.setText("Lỗi: " + msg);
        JOptionPane.showMessageDialog(this, msg, "Thông báo", JOptionPane.ERROR_MESSAGE);
    }

    private static String rootMessage(Throwable ex) {
        Throwable cur = ex;
        while (cur.getCause() != null) cur = cur.getCause();
        return cur.getMessage() == null ? cur.toString() : cur.getMessage();
    }
}
