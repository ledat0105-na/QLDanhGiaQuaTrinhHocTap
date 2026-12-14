package vn.quanlythuctap.client;

import vn.quanlythuctap.api.InternshipRemote.Session;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Launches all 15 demo Swing Client accounts with a docked top switcher taskbar so the presenter
 * can switch between any of the 15 roles in one click without overlapping windows or 15 popups.
 */
public final class MultiAccountDemoRunner {
    private record AccountSpec(int order, String shortRole, String username) {}

    private static final List<AccountSpec> ACCOUNTS_15 = List.of(
            new AccountSpec(1, "NV Đào tạo", "demo_pdt"),
            new AccountSpec(2, "Phó PĐT", "demo_phophongpdt"),
            new AccountSpec(3, "NV CTSV", "demo_ctsv"),
            new AccountSpec(4, "Phó CTSV", "demo_phophongctsv"),
            new AccountSpec(5, "Giáo vụ", "demo_giaovu"),
            new AccountSpec(6, "Phó khoa", "demo_phokhoa"),
            new AccountSpec(7, "Trưởng khoa", "demo_truongkhoa"),
            new AccountSpec(8, "Hành chính", "demo_hanhchinh"),
            new AccountSpec(9, "Sinh viên", "demo01"),
            new AccountSpec(10, "GVHD", "demo_gv"),
            new AccountSpec(11, "Đơn vị TT", "demo_donvi"),
            new AccountSpec(12, "Quản lý TT", "demo_quanlytt"),
            new AccountSpec(13, "Hướng dẫn", "demo_huongdan"),
            new AccountSpec(14, "BGH", "demo_bgh"),
            new AccountSpec(15, "Quản trị", "demo_admin")
    );

    private static final int BAR_HEIGHT = 114;
    private static final Color BTN_IDLE_BG = new Color(22, 48, 79);
    private static final Color BTN_IDLE_FG = new Color(235, 242, 250);
    private static final Color BTN_ACTIVE_BG = UiTheme.ACCENT_GOLD;
    private static final Color BTN_ACTIVE_FG = new Color(15, 31, 51);
    private static final Color BTN_BORDER_IDLE = new Color(59, 91, 128);

    private static final class AccountSlot {
        final AccountSpec spec;
        final InternshipView view;
        final JButton button;
        final List<JFrame> suspendedChildWindows = new ArrayList<>();
        boolean loggedIn;
        String displayName = "";

        AccountSlot(AccountSpec spec, InternshipView view, JButton button) {
            this.spec = spec;
            this.view = view;
            this.button = button;
        }
    }

    public static void main(String[] args) throws Exception {
        ClientConfig config = ClientConfig.load(args);
        System.out.printf("Đang mở thanh chuyển đổi + 15 tài khoản Swing Client tới %s:%d (tls=%s)...%n",
                config.serverHost(), config.serverPort(), config.tlsEnabled());

        SwingUtilities.invokeLater(() -> {
            UiTheme.installGlobalDefaults();
            Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            int workY = usable.y + BAR_HEIGHT + 4;
            int workHeight = Math.max(540, usable.height - BAR_HEIGHT - 4);
            Rectangle workBounds = new Rectangle(usable.x, workY, usable.width, workHeight);

            JFrame dock = new JFrame("Thanh tác vụ chuyển nhanh 15 tài khoản Demo");
            dock.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
            dock.setAlwaysOnTop(true);
            dock.setResizable(false);
            dock.setBounds(usable.x, usable.y, usable.width, BAR_HEIGHT);

            JPanel root = new JPanel(new BorderLayout(0, 4));
            root.setBackground(UiTheme.BG_HEADER);
            root.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));

            JLabel headerInfo = new JLabel("Đang đăng nhập tự động 0/15 tài khoản…");
            headerInfo.setFont(UiTheme.FONT_BOLD.deriveFont(12f));
            headerInfo.setForeground(Color.WHITE);

            JCheckBox pinOnTop = new JCheckBox("Ghim trên cùng", true);
            pinOnTop.setOpaque(false);
            pinOnTop.setForeground(new Color(220, 231, 239));
            pinOnTop.setFont(UiTheme.FONT_SMALL);
            pinOnTop.setFocusPainted(false);
            pinOnTop.addActionListener(e -> dock.setAlwaysOnTop(pinOnTop.isSelected()));

            JButton closeAllBtn = new JButton("Đóng tất cả");
            closeAllBtn.setFont(UiTheme.FONT_SMALL.deriveFont(Font.BOLD));
            closeAllBtn.setFocusPainted(false);
            closeAllBtn.setBackground(new Color(185, 28, 28));
            closeAllBtn.setForeground(Color.WHITE);
            closeAllBtn.setOpaque(true);
            closeAllBtn.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
            closeAllBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            closeAllBtn.addActionListener(e -> System.exit(0));

            JPanel topStrip = new JPanel(new BorderLayout(8, 0));
            topStrip.setOpaque(false);
            topStrip.add(headerInfo, BorderLayout.WEST);
            JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
            rightControls.setOpaque(false);
            rightControls.add(pinOnTop);
            rightControls.add(closeAllBtn);
            topStrip.add(rightControls, BorderLayout.EAST);
            root.add(topStrip, BorderLayout.NORTH);

            JPanel grid = new JPanel(new GridLayout(2, 8, 5, 4));
            grid.setOpaque(false);

            List<AccountSlot> slots = new ArrayList<>();
            int[] activeIndex = {-1};
            int[] loggedInCount = {0};

            Runnable updateHeader = () -> {
                String activeText = activeIndex[0] >= 0
                        ? slots.get(activeIndex[0]).spec.order() + ". "
                        + slots.get(activeIndex[0]).spec.shortRole()
                        + " (" + slots.get(activeIndex[0]).spec.username() + ")"
                        : "Chưa chọn";
                headerInfo.setText("15 TÀI KHOẢN DEMO (" + loggedInCount[0] + "/15 đã đăng nhập)  ·  Đang làm việc: " + activeText);
            };

            java.util.function.IntConsumer activateSlot = targetIdx -> {
                if (targetIdx < 0 || targetIdx >= slots.size()) return;
                if (activeIndex[0] >= 0 && activeIndex[0] != targetIdx) {
                    AccountSlot prev = slots.get(activeIndex[0]);
                    suspendChildWindows(prev);
                    prev.view.setVisible(false);
                }
                activeIndex[0] = targetIdx;
                AccountSlot current = slots.get(targetIdx);
                for (int i = 0; i < slots.size(); i++) {
                    styleSlotButton(slots.get(i), i == targetIdx);
                }
                current.view.setBounds(workBounds);
                current.view.setExtendedState(Frame.NORMAL);
                current.view.setVisible(true);
                current.view.toFront();
                current.view.requestFocus();
                restoreChildWindows(current, workBounds);
                updateHeader.run();
            };

            for (int i = 0; i < ACCOUNTS_15.size(); i++) {
                final int idx = i;
                AccountSpec spec = ACCOUNTS_15.get(i);
                InternshipView view = new InternshipView();
                view.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
                view.setTitle("QLTT · " + spec.order() + ". " + spec.shortRole() + " [" + spec.username() + "]");
                view.setBounds(workBounds);

                JButton btn = new JButton();
                btn.setFocusPainted(false);
                btn.setOpaque(true);
                btn.setMargin(new Insets(2, 4, 2, 4));
                btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                btn.setToolTipText(spec.order() + ". " + spec.shortRole() + " (" + spec.username() + ") — Bấm để chuyển sang tài khoản này");

                AccountSlot slot = new AccountSlot(spec, view, btn);
                slots.add(slot);
                styleSlotButton(slot, false);
                btn.addActionListener(e -> activateSlot.accept(idx));
                grid.add(btn);

                new ClientController(view, config, true, (Session s) -> {
                    slot.loggedIn = true;
                    slot.displayName = s.name() == null ? "" : s.name();
                    loggedInCount[0]++;
                    btn.setToolTipText(spec.order() + ". " + spec.shortRole() + " — " + slot.displayName + " (" + spec.username() + ")");
                    styleSlotButton(slot, activeIndex[0] == idx);
                    updateHeader.run();
                });

                view.username.setText(spec.username());
                view.password.setText("Demo@12345");
                Timer timer = new Timer(160 * (idx + 1), e -> view.login.doClick());
                timer.setRepeats(false);
                timer.start();
            }

            // Fill 16th grid cell with a quick "Làm mới màn hiện tại" button
            JButton refreshCurrentBtn = new JButton("<html><center><b>↻ Làm mới</b><br><span style='font-size:9px'>tài khoản đang xem</span></center></html>");
            refreshCurrentBtn.setFocusPainted(false);
            refreshCurrentBtn.setOpaque(true);
            refreshCurrentBtn.setBackground(new Color(14, 116, 144));
            refreshCurrentBtn.setForeground(Color.WHITE);
            refreshCurrentBtn.setBorder(BorderFactory.createLineBorder(new Color(56, 189, 248), 1));
            refreshCurrentBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            refreshCurrentBtn.addActionListener(e -> {
                if (activeIndex[0] >= 0) {
                    slots.get(activeIndex[0]).view.refresh.doClick();
                }
            });
            grid.add(refreshCurrentBtn);

            root.add(grid, BorderLayout.CENTER);
            dock.setContentPane(root);
            dock.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    for (Window w : Window.getWindows()) {
                        if (w != dock) w.dispose();
                    }
                }
            });
            dock.setVisible(true);
            activateSlot.accept(0);
        });
    }

    private static void styleSlotButton(AccountSlot slot, boolean active) {
        String dot = slot.loggedIn
                ? (active ? "<span style='color:#15803d'>●</span> " : "<span style='color:#4ade80'>●</span> ")
                : "<span style='color:#94a3b8'>○</span> ";
        String subColor = active ? "#1e293b" : "#cbd5e1";
        slot.button.setText("<html><center>" + dot + "<b>" + slot.spec.order() + ". " + slot.spec.shortRole()
                + "</b><br><span style='font-size:9px;color:" + subColor + "'>" + slot.spec.username() + "</span></center></html>");
        slot.button.setBackground(active ? BTN_ACTIVE_BG : BTN_IDLE_BG);
        slot.button.setForeground(active ? BTN_ACTIVE_FG : BTN_IDLE_FG);
        slot.button.setBorder(BorderFactory.createLineBorder(active ? Color.WHITE : BTN_BORDER_IDLE, active ? 2 : 1));
    }

    private static void suspendChildWindows(AccountSlot slot) {
        slot.suspendedChildWindows.clear();
        if (slot.displayName == null || slot.displayName.isBlank()) return;
        String suffix = " · " + slot.displayName;
        for (Window w : Window.getWindows()) {
            if (w instanceof JFrame frame && frame != slot.view && frame.isDisplayable() && frame.isVisible()) {
                String title = frame.getTitle();
                if (title != null && title.endsWith(suffix)) {
                    slot.suspendedChildWindows.add(frame);
                    frame.setVisible(false);
                }
            }
        }
    }

    private static void restoreChildWindows(AccountSlot slot, Rectangle workBounds) {
        for (JFrame frame : slot.suspendedChildWindows) {
            if (!frame.isDisplayable()) continue;
            if (frame.getY() < workBounds.y) {
                frame.setLocation(Math.max(workBounds.x, frame.getX()), workBounds.y + 8);
            }
            frame.setVisible(true);
            frame.toFront();
        }
        slot.suspendedChildWindows.clear();
    }
}
