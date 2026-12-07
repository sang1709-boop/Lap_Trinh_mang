package vn.ktd.taskhub.client;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public final class Theme {
    private Theme() {}
    public static final int SPACE_4 = 4, SPACE_8 = 8, SPACE_12 = 12, SPACE_16 = 16, SPACE_24 = 24;
    public static final Color ON_DARK = new Color(0xE6EAF3), ON_DARK_MUTED = new Color(0xC5CDDC);
    // Demo tokens.
    public static final Color INK = new Color(0x141B2D), INK2 = new Color(0x3F4A5E);
    public static final Color BLUE = new Color(0x2748D8), PRIMARY_DARK = new Color(0x1B2F94);
    public static final Color PRIMARY_SOFT = new Color(0xE8EDFD);
    public static final Color CANVAS = new Color(0xF4F6FA), SOFT = new Color(0xF7F8FB);
    public static final Color SUBTLE = new Color(0xEEF1F7), MUTED = new Color(0x5B6678);
    public static final Color LINE = new Color(0xE3E8F0), LINE_STRONG = new Color(0x8A94A8);
    public static final Color OK = new Color(0x13693A), OK_BG = new Color(0xE3F5EA);
    public static final Color WARN = new Color(0x7A4B00), WARN_BG = new Color(0xFFF1CC);
    public static final Color BAD = new Color(0xA3231B), BAD_BG = new Color(0xFDE5E3);
    public static final Color SURFACE = Color.WHITE;

    private static final Font REGULAR = loadFont("Regular", Font.PLAIN);
    private static final Font BOLD = loadFont("Bold", Font.BOLD);

    private static Font loadFont(String face, int style) {
        try (var in = Theme.class.getResourceAsStream("/fonts/BeVietnamPro-" + face + ".ttf")) {
            if (in != null) {
                Font font = Font.createFont(Font.TRUETYPE_FONT, in);
                GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
                return font;
            }
        } catch (java.io.IOException | FontFormatException ignored) {
            // Keep the desktop usable if local resources are damaged.
        }
        return new Font("Segoe UI", style, 14);
    }

    public static String htmlColor(Color color) {
        return String.format("#%06x", color.getRGB() & 0xffffff);
    }

    public static Font font(int size, int style) {
        return ((style & Font.BOLD) == 0 ? REGULAR : BOLD).deriveFont(style, (float) size);
    }

    public static JLabel label(String text, int size, int style, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(font(size, style));
        label.setForeground(color);
        return label;
    }

    public static JPanel rounded(Color fill, Color outline, int radius) {
        JPanel panel = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D drawing = (Graphics2D) g.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(fill);
                drawing.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
                drawing.setColor(outline);
                drawing.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
                drawing.dispose();
            }
        };
        panel.setOpaque(false);
        return panel;
    }

    public static JPanel card() {
        JPanel p = rounded(Color.WHITE, LINE, 16);
        p.setLayout(new BorderLayout(SPACE_12, SPACE_12));
        p.setBorder(BorderFactory.createEmptyBorder(SPACE_16 + SPACE_4, SPACE_24, SPACE_16 + SPACE_4, SPACE_24));
        return p;
    }

    public static JComponent avatar(String name, int size) {
        String[] words = name.trim().split("\\s+");
        String initial = words.length == 0 || words[0].isEmpty() ? "?"
                : words[Math.max(0, words.length - 2)].substring(0, 1)
                + (words.length > 1 ? words[words.length - 1].substring(0, 1) : "");
        var disk = rounded(BLUE, BLUE, size);
        disk.setLayout(new GridBagLayout());
        disk.add(label(initial.toUpperCase(java.util.Locale.ROOT), size / 3, Font.BOLD, Color.WHITE));
        disk.setPreferredSize(new Dimension(size, size));
        return disk;
    }

    public static JPanel pill(String text, Color bg, Color fg) {
        var p = rounded(bg, bg, 18);
        p.setBorder(new EmptyBorder(5, 12, 5, 12));
        p.add(label(text, 14, Font.BOLD, fg));
        return p;
    }

    public static JPanel statusPill(String text) {
        Color[] colors = switch (text) {
            case "Thấp", "Hoàn thành", "Đạt", "An toàn", "Xanh" -> new Color[]{OK_BG, OK};
            case "Đang thực hiện" -> new Color[]{PRIMARY_SOFT, PRIMARY_DARK};
            case "Cao", "Quá hạn", "Đỏ" -> new Color[]{BAD_BG, BAD};
            case "Trung bình", "Sắp hạn", "Vàng", "Chờ chấm" -> new Color[]{WARN_BG, WARN};
            default -> new Color[]{SUBTLE, INK2};
        };
        return pill(text, colors[0], colors[1]);
    }

    public static void button(JButton button, Color background, Color foreground) {
        button.setUI(new javax.swing.plaf.basic.BasicButtonUI() {
            @Override public void paint(Graphics g, JComponent c) {
                Graphics2D pen = (Graphics2D) g.create();
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = button.getBackground();
                if (!button.isEnabled()) fill = LINE;
                else if (button.getModel().isPressed()) fill = fill.darker();
                else if (button.getModel().isRollover()) fill = new Color(
                        (fill.getRed() * 9 + BLUE.getRed()) / 10,
                        (fill.getGreen() * 9 + BLUE.getGreen()) / 10,
                        (fill.getBlue() * 9 + BLUE.getBlue()) / 10);
                pen.setColor(fill);
                pen.fillRoundRect(0, 0, c.getWidth(), c.getHeight(), 10, 10);
                if (button.getBackground().equals(Color.WHITE) && button.isEnabled()
                        && button.getClientProperty("flat.noOutline") == null) {
                    pen.setColor(LINE_STRONG);
                    pen.drawRoundRect(1, 1, c.getWidth() - 3, c.getHeight() - 3, 10, 10);
                }
                if (button.hasFocus()) {
                    pen.setColor(button.getForeground());
                    pen.drawRoundRect(2, 2, c.getWidth() - 5, c.getHeight() - 5, 8, 8);
                }
                pen.dispose();
                super.paint(g, c);
            }
        });
        button.setRolloverEnabled(true);
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBackground(background);
        button.setForeground(foreground);
        button.setFont(font(15, Font.BOLD));
        button.setBorder(new EmptyBorder(10, 16, 10, 16));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public static void buttonPrimary(JButton button) {
        button(button, BLUE, Color.WHITE);
    }

    public static void buttonSecondary(JButton button) {
        button(button, Color.WHITE, INK);
    }

    public static void buttonDanger(JButton button) {
        button(button, Color.WHITE, BAD);
    }

    public static void styleProgressBar(JProgressBar bar, Color foreground) {
        bar.putClientProperty("FlatLaf.style", "arc: 8");
        bar.setForeground(foreground);
        bar.setBackground(SUBTLE);
        bar.setBorder(BorderFactory.createEmptyBorder());
        bar.setPreferredSize(new Dimension(bar.getPreferredSize().width, SPACE_8));
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, SPACE_8));
    }
}
