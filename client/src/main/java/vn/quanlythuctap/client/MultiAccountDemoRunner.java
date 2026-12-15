package vn.quanlythuctap.client;

import vn.quanlythuctap.api.InternshipRemote.Session;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Launches all 15 demo Swing Client accounts with a docked top switcher taskbar so the presenter
 * can switch between any of the 15 roles in one click without overlapping windows or 15 popups.
 */
public final class MultiAccountDemoRunner {
    private record AccountSpec(int order, String shortRole, String username, String fallbackUsername) {
        AccountSpec(int order, String shortRole, String username) { this(order, shortRole, username, null); }
    }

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
            new AccountSpec(11, "Đơn vị TT", "demo_donvi", "demo_donvi01"),
            new AccountSpec(12, "Quản lý TT", "demo_quanlytt", "demo_quanlytt01"),
            new AccountSpec(13, "Hướng dẫn", "demo_huongdan", "demo_huongdan01"),
            new AccountSpec(14, "BGH", "demo_bgh"),
            new AccountSpec(15, "Quản trị", "demo_admin")
    );

    private static final Color BTN_IDLE_BG = new Color(30, 62, 97);
    private static final Color BTN_IDLE_HOVER = new Color(43, 83, 126);
    private static final Color BTN_IDLE_FG = new Color(241, 245, 249);
    private static final Color BTN_ACTIVE_BG = UiTheme.ACCENT_GOLD;
    private static final Color BTN_ACTIVE_HOVER = new Color(243, 198, 134);
    private static final Color BTN_ACTIVE_FG = new Color(15, 23, 42);
    private static final Color BTN_BORDER_IDLE = new Color(75, 114, 156);
    private static final Color BTN_BORDER_ACTIVE = Color.WHITE;

    /**
     * Custom-painted button that bypasses Windows L&F's native white rectangle so dark/gold/red
     * pills render crisply with readable text on Windows 10/11.
     */
    private static final class DockButton extends JButton {
        private Color fillColor;
        private Color hoverColor;
        private Color strokeColor;
        private int strokeWidth = 1;
        private boolean hovered;

        DockButton(Color fill, Color hover, Color stroke) {
            this.fillColor = fill;
            this.hoverColor = hover;
            this.strokeColor = stroke;
            setContentAreaFilled(false);
            setOpaque(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setHorizontalAlignment(SwingConstants.CENTER);
            setVerticalAlignment(SwingConstants.CENTER);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMargin(new Insets(4, 6, 4, 6));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
            });
        }

        void setColors(Color fill, Color hover, Color stroke, int width) {
            this.fillColor = fill;
            this.hoverColor = hover;
            this.strokeColor = stroke;
            this.strokeWidth = width;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                Color bg = hovered ? hoverColor : fillColor;
                g2.setColor(bg);
                g2.fillRoundRect(1, 1, w - 2, h - 2, 10, 10);
                g2.setColor(strokeColor);
                g2.setStroke(new BasicStroke(strokeWidth));
                g2.drawRoundRect(1, 1, w - 3, h - 3, 10, 10);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    private static final class AccountSlot {
        final AccountSpec spec;
        final InternshipView view;
        final DockButton button;
        final List<JFrame> suspendedChildWindows = new ArrayList<>();
        boolean loggedIn;
        String displayName = "";
        String activeUsername;

        AccountSlot(AccountSpec spec, InternshipView view, DockButton button) {
            this.spec = spec;
            this.view = view;
            this.button = button;
            this.activeUsername = spec.username();
        }
    }

    public static void main(String[] args) throws Exception {
        ClientConfig config = ClientConfig.load(args);
        System.out.printf("Đang mở thanh chuyển đổi + 15 tài khoản Swing Client tới %s:%d (tls=%s)...%n",
                config.serverHost(), config.serverPort(), config.tlsEnabled());

        SwingUtilities.invokeLater(() -> {
            UiTheme.installGlobalDefaults();
            Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();

            JFrame dock = new JFrame("Thanh tác vụ chuyển nhanh 15 tài khoản Demo");
            dock.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
            dock.setAlwaysOnTop(true);
            dock.setResizable(false);

            JPanel root = new JPanel(new BorderLayout(0, 6));
            root.setBackground(UiTheme.BG_HEADER);
            root.setBorder(BorderFactory.createEmptyBorder(6, 10, 8, 10));

            JLabel headerInfo = new JLabel("Đang đăng nhập tự động 0/15 tài khoản…");
            headerInfo.setFont(UiTheme.FONT_BOLD.deriveFont(13f));
            headerInfo.setForeground(Color.WHITE);

            JCheckBox pinOnTop = new JCheckBox("Ghim trên cùng", true);
            pinOnTop.setOpaque(false);
            pinOnTop.setForeground(new Color(226, 232, 240));
            pinOnTop.setFont(UiTheme.FONT_SMALL);
            pinOnTop.setFocusPainted(false);
            pinOnTop.addActionListener(e -> dock.setAlwaysOnTop(pinOnTop.isSelected()));

            DockButton closeAllBtn = new DockButton(
                    new Color(185, 28, 28), new Color(220, 38, 38), new Color(252, 165, 165));
            closeAllBtn.setText("Đóng tất cả");
            closeAllBtn.setFont(UiTheme.FONT_SMALL.deriveFont(Font.BOLD));
            closeAllBtn.setForeground(Color.WHITE);
            closeAllBtn.setPreferredSize(new Dimension(108, 28));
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

            JPanel grid = new JPanel(new GridLayout(2, 8, 6, 6));
            grid.setOpaque(false);

            List<AccountSlot> slots = new ArrayList<>();
            int[] activeIndex = {-1};
            int[] loggedInCount = {0};

            // Create buttons first so dock.pack() computes exact native title-bar + 2-row height
            for (AccountSpec spec : ACCOUNTS_15) {
                DockButton btn = new DockButton(BTN_IDLE_BG, BTN_IDLE_HOVER, BTN_BORDER_IDLE);
                btn.setPreferredSize(new Dimension(150, 44));
                btn.setToolTipText(spec.order() + ". " + spec.shortRole() + " (" + spec.username() + ") — Bấm để chuyển sang tài khoản này");
                grid.add(btn);

                InternshipView view = new InternshipView();
                view.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
                view.setTitle("QLTT · " + spec.order() + ". " + spec.shortRole() + " [" + spec.username() + "]");

                AccountSlot slot = new AccountSlot(spec, view, btn);
                slots.add(slot);
                styleSlotButton(slot, false);
            }

            DockButton refreshCurrentBtn = new DockButton(
                    new Color(14, 116, 144), new Color(8, 145, 178), new Color(125, 211, 252));
            refreshCurrentBtn.setPreferredSize(new Dimension(150, 44));
            refreshCurrentBtn.setForeground(Color.WHITE);
            refreshCurrentBtn.setText("<html><center><b style='color:#ffffff;font-size:11px'>↻ Làm mới</b>"
                    + "<br><span style='color:#e0f2fe;font-size:9px'>tài khoản đang xem</span></center></html>");
            grid.add(refreshCurrentBtn);

            root.add(grid, BorderLayout.CENTER);
            dock.setContentPane(root);
            dock.pack();
            int actualBarHeight = dock.getHeight();
            dock.setBounds(usable.x, usable.y, usable.width, actualBarHeight);

            int workY = usable.y + actualBarHeight + 2;
            int workHeight = Math.max(540, usable.height - actualBarHeight - 2);
            Rectangle workBounds = new Rectangle(usable.x, workY, usable.width, workHeight);

            Runnable updateHeader = () -> {
                String activeText = activeIndex[0] >= 0
                        ? slots.get(activeIndex[0]).spec.order() + ". "
                        + slots.get(activeIndex[0]).spec.shortRole()
                        + " (" + slots.get(activeIndex[0]).activeUsername + ")"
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

            refreshCurrentBtn.addActionListener(e -> {
                if (activeIndex[0] >= 0) {
                    slots.get(activeIndex[0]).view.refresh.doClick();
                }
            });

            for (int i = 0; i < slots.size(); i++) {
                final int idx = i;
                AccountSlot slot = slots.get(i);
                slot.view.setBounds(workBounds);
                slot.button.addActionListener(e -> activateSlot.accept(idx));

                new ClientController(slot.view, config, true, (Session s) -> {
                    if (!slot.loggedIn) {
                        slot.loggedIn = true;
                        loggedInCount[0]++;
                    }
                    slot.displayName = s.name() == null ? "" : s.name();
                    slot.button.setToolTipText(slot.spec.order() + ". " + slot.spec.shortRole()
                            + " — " + slot.displayName + " (" + slot.activeUsername + ")");
                    styleSlotButton(slot, activeIndex[0] == idx);
                    updateHeader.run();
                });

                slot.view.username.setText(slot.activeUsername);
                slot.view.password.setText("Demo@12345");
                Timer timer = new Timer(160 * (idx + 1), e -> slot.view.login.doClick());
                timer.setRepeats(false);
                timer.start();
                if (slot.spec.fallbackUsername() != null) {
                    Timer fallbackTimer = new Timer(160 * (idx + 1) + 2200, e -> {
                        if (!slot.loggedIn) {
                            slot.activeUsername = slot.spec.fallbackUsername();
                            slot.view.setTitle("QLTT · " + slot.spec.order() + ". " + slot.spec.shortRole() + " [" + slot.activeUsername + "]");
                            slot.view.username.setText(slot.activeUsername);
                            slot.view.password.setText("Demo@12345");
                            styleSlotButton(slot, activeIndex[0] == idx);
                            slot.view.login.doClick();
                        }
                    });
                    fallbackTimer.setRepeats(false);
                    fallbackTimer.start();
                }
            }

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
        String titleColor = active ? "#0f172a" : "#ffffff";
        String subColor = active ? "#1e293b" : "#cbd5e1";
        slot.button.setText("<html><center>" + dot
                + "<b style='color:" + titleColor + ";font-size:11px'>" + slot.spec.order() + ". " + slot.spec.shortRole() + "</b>"
                + "<br><span style='color:" + subColor + ";font-size:9px'>" + slot.activeUsername + "</span></center></html>");
        slot.button.setForeground(active ? BTN_ACTIVE_FG : BTN_IDLE_FG);
        if (active) {
            slot.button.setColors(BTN_ACTIVE_BG, BTN_ACTIVE_HOVER, BTN_BORDER_ACTIVE, 2);
        } else {
            slot.button.setColors(BTN_IDLE_BG, BTN_IDLE_HOVER, BTN_BORDER_IDLE, 1);
        }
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
