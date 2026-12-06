package vn.ktd.taskhub.client;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/**
 * Shared visual elements for the client, based on giao_dien_demo/*.dc.html.
 *
 * Design tokens (taken verbatim from the demo's :root):
 *   bg #F4F6FA · surface #FFFFFF · ink #141B2D · ink2 #3F4A5E · mute #5B6678
 *   line #E3E8F0 · line-strong #8A94A8 · primary #2748D8 · primary-soft #E8EDFD
 *   ok #13693A on #E3F5EA · warn #7A4B00 on #FFF1CC · bad #A3231B on #FDE5E3
 * Font: Be Vietnam Pro (falls back to Segoe UI on Windows when it is missing).
 *
 * Rules the demo follows, applied here: flat surfaces (no gradients), cards
 * radius 16 with 1px --line border, inner tiles radius 12, primary buttons
 * radius 10 / 15px semibold, secondary buttons white with a 1px
 * --line-strong border, inputs 44px high with a 1px --line-strong border
 * that turns primary blue on focus, tables with 44px rows and a #F7F8FB
 * header, status shown as a coloured pill (not a tinted row).
 *
 * No new dependency is introduced: the flat look comes from the custom
 * painters below, on top of the stock Nimbus look-and-feel.
 */
public final class AccountView {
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

    private static final String FONT = new Font("Be Vietnam Pro", Font.PLAIN, 14)
            .getFamily().equals("Dialog") ? "Segoe UI" : "Be Vietnam Pro";

    public static Font font(int size, int style) {
        return new Font(FONT, style, size);
    }

    public static void installTheme() {
        try {
            UIManager.setLookAndFeel(new javax.swing.plaf.nimbus.NimbusLookAndFeel());
        } catch (UnsupportedLookAndFeelException ignored) {
            // Platform defaults still support the same forms and controls.
        }
        UIManager.put("defaultFont", new javax.swing.plaf.FontUIResource(FONT, Font.PLAIN, 14));
        UIManager.put("control", Color.WHITE);
        UIManager.put("text", INK);
        UIManager.put("nimbusBase", BLUE);
        UIManager.put("nimbusBlueGrey", LINE);
        UIManager.put("nimbusLightBackground", Color.WHITE);
        UIManager.put("nimbusFocus", BLUE);
        UIManager.put("nimbusSelectionBackground", PRIMARY_SOFT);
        UIManager.put("nimbusSelectedText", INK);
        UIManager.put("Table.background", Color.WHITE);
        UIManager.put("Table.gridColor", LINE);
        UIManager.put("TableHeader.background", SOFT);
        UIManager.put("TextField.background", Color.WHITE);
        UIManager.put("ComboBox.background", Color.WHITE);
        UIManager.put("ProgressBar.foreground", BLUE);
        UIManager.put("ProgressBarUI", "javax.swing.plaf.basic.BasicProgressBarUI");
        for (String key : new String[]{"Label", "TextField", "PasswordField", "ComboBox",
                "TabbedPane", "Table", "TableHeader", "Button", "CheckBox"})
            UIManager.put(key + ".font", new javax.swing.plaf.FontUIResource(FONT, Font.PLAIN, 14));
    }

    /** Demo input: 44px high, 1px --line-strong border, blue border on focus. */
    static JPanel loginPassword(JPasswordField field) {
        char mask=field.getEchoChar();
        JPanel row=new JPanel(new BorderLayout());
        row.setBackground(Color.WHITE);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        Runnable outline=()->row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(field.hasFocus()?INK:LINE_STRONG,2,true),
                new EmptyBorder(4,8,5,8)));
        outline.run();
        field.addFocusListener(new FocusAdapter(){
            public void focusGained(FocusEvent e){outline.run();}
            public void focusLost(FocusEvent e){outline.run();}
        });
        field.setUI(new javax.swing.plaf.basic.BasicPasswordFieldUI());
        field.setBorder(BorderFactory.createEmptyBorder());
        field.setFont(font(17,Font.PLAIN));field.setForeground(INK);field.setBackground(Color.WHITE);
        var entry=new JPanel(new BorderLayout());entry.setOpaque(false);
        var caption=label("MẬT KHẨU",11,Font.BOLD,MUTED);caption.setLabelFor(field);
        var focusInput=new java.awt.event.MouseAdapter(){
            public void mousePressed(java.awt.event.MouseEvent e){field.requestFocusInWindow();}
        };
        row.addMouseListener(focusInput);caption.addMouseListener(focusInput);
        entry.add(caption,BorderLayout.NORTH);entry.add(field);row.add(entry);
        var eye=new JToggleButton();
        eye.setContentAreaFilled(false);
        eye.setBorder(BorderFactory.createEmptyBorder(2,8,2,8));
        eye.setIcon(new Icon(){
            public int getIconWidth(){return 20;}
            public int getIconHeight(){return 18;}
            public void paintIcon(Component c,Graphics g,int x,int y){
                var pen=(Graphics2D)g.create();
                pen.translate(x,y);
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                pen.setColor(INK);
                pen.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                var lid=new java.awt.geom.Path2D.Float();
                lid.moveTo(1,9);lid.quadTo(10,-3,19,9);lid.quadTo(10,21,1,9);
                pen.draw(lid);pen.fillOval(7,6,6,6);
                if(!eye.isSelected())pen.drawLine(3,16,17,2);
                pen.dispose();
            }
        });
        eye.setToolTipText("Hiện mật khẩu");
        eye.getAccessibleContext().setAccessibleName("Hiện mật khẩu");
        eye.addActionListener(e->{
            field.setEchoChar(eye.isSelected()?(char)0:mask);
            field.requestFocusInWindow();
            String action=eye.isSelected()?"Ẩn mật khẩu":"Hiện mật khẩu";
            eye.setToolTipText(action);
            eye.getAccessibleContext().setAccessibleName(action);
        });
        row.add(eye,BorderLayout.EAST);
        return row;
    }

    public static void input(JTextField field) {
        field.setFont(font(15, Font.PLAIN));
        field.setForeground(INK);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LINE_STRONG, 1, true),
                new EmptyBorder(11, 12, 11, 12)));
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                field.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BLUE, 1, true),
                        new EmptyBorder(11, 12, 11, 12)));
            }
            @Override public void focusLost(FocusEvent e) {
                field.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(LINE_STRONG, 1, true),
                        new EmptyBorder(11, 12, 11, 12)));
            }
        });
    }

    public static void styleComboBox(JComboBox<?> box) {
        box.setUI(new javax.swing.plaf.basic.BasicComboBoxUI(){
            @Override protected JButton createArrowButton(){
                var arrow=new javax.swing.plaf.basic.BasicArrowButton(SwingConstants.SOUTH,Color.WHITE,Color.WHITE,MUTED,Color.WHITE);
                arrow.setBorder(BorderFactory.createEmptyBorder());
                return arrow;
            }
            @Override public void paintCurrentValueBackground(Graphics g,Rectangle bounds,boolean focus){
                g.setColor(Color.WHITE);g.fillRect(bounds.x,bounds.y,bounds.width,bounds.height);
            }
        });
        box.setFont(font(15, Font.PLAIN));
        box.setForeground(INK);
        box.setBackground(Color.WHITE);
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LINE_STRONG, 1, true),
                new EmptyBorder(4, 8, 4, 8)));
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

    /** Demo underline tabs: white bar, 15px text, 3px primary underline when active. */
    public static JTabbedPane tabs() {
        var tabs = new JTabbedPane();
        tabs.setUI(new javax.swing.plaf.basic.BasicTabbedPaneUI() {
            @Override protected void installDefaults() {
                super.installDefaults();
                tabInsets = new Insets(10, 16, 10, 16);
                contentBorderInsets = new Insets(12, 0, 0, 0);
            }
            @Override protected void paintTabBackground(Graphics g, int place, int index,
                    int x, int y, int w, int h, boolean active) {
                g.setColor(Color.WHITE);
                g.fillRect(x, y, w, h);
            }
            @Override protected void paintTabBorder(Graphics g, int place, int index,
                    int x, int y, int w, int h, boolean active) {
                g.setColor(active ? BLUE : LINE);
                g.fillRect(x, y + h - 3, w, active ? 3 : 1);
            }
            @Override protected void paintContentBorder(Graphics g, int placement, int selected) {}
        });
        tabs.setBackground(Color.WHITE);
        tabs.setForeground(INK);
        return tabs;
    }

    public static JLabel label(String text, int size, int style, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(font(size, style));
        label.setForeground(color);
        return label;
    }

    public static JPanel column() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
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

    /** Demo card: white surface, 1px --line border, radius 16, padding 20/24. */
    public static JPanel card() {
        JPanel p = rounded(Color.WHITE, LINE, 16);
        p.setLayout(new BorderLayout(12, 12));
        p.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        return p;
    }

    /** Demo pill: fully rounded, coloured background + text, e.g. "An toàn 7". */
    public static JPanel pill(String text, Color bg, Color fg) {
        var p = rounded(bg, bg, 18);
        p.setBorder(new EmptyBorder(5, 12, 5, 12));
        p.add(label(text, 14, Font.BOLD, fg));
        return p;
    }

    /** Status pill in the demo's colours (Tasks / Dashboard / Header). */
    public static JPanel statusPill(String text) {
        Color[] colors = switch (text) {
            case "Hoàn thành", "Đạt", "An toàn", "Xanh" -> new Color[]{OK_BG, OK};
            case "Đang thực hiện" -> new Color[]{PRIMARY_SOFT, PRIMARY_DARK};
            case "Quá hạn", "Đỏ" -> new Color[]{BAD_BG, BAD};
            case "Sắp hạn", "Vàng", "Chờ chấm" -> new Color[]{WARN_BG, WARN};
            default -> new Color[]{SUBTLE, INK2};
        };
        return pill(text, colors[0], colors[1]);
    }

    /**
     * Demo button: flat, radius 10, 15px semibold. White backgrounds get the
     * demo's 1px --line-strong outline (secondary button); coloured ones do not.
     */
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

    /** Demo primary button: #2748D8 background, white text. */
    public static void buttonPrimary(JButton button) {
        button(button, BLUE, Color.WHITE);
    }

    /** Demo secondary button: white background, ink text, --line-strong border. */
    public static void buttonSecondary(JButton button) {
        button(button, Color.WHITE, INK);
    }

    /** Demo danger button: white background, #A3231B text, --line-strong border. */
    public static void buttonDanger(JButton button) {
        button(button, Color.WHITE, BAD);
    }

    /**
     * Demo header nav item (Header.dc.html): 40px high, radius 8, 15px text.
     * Active: #E8EDFD background, #1B2F94 bold text. Inactive: #3F4A5E, regular.
     */
    public static void navButton(JButton button, boolean active) {
        button(button, active ? PRIMARY_SOFT : Color.WHITE,
                active ? PRIMARY_DARK : INK2);
        button.putClientProperty("flat.noOutline", Boolean.TRUE);
        button.setFont(font(15, active ? Font.BOLD : Font.PLAIN));
        button.setBorder(new EmptyBorder(10, 14, 10, 14));
    }

    /** Demo table: 44px rows, #F7F8FB header, 14px text, --line row dividers. */
    public static void styleTable(JTable table) {
        table.setRowHeight(44);
        table.setFont(font(14, Font.PLAIN));
        table.setForeground(INK);
        table.setBackground(Color.WHITE);
        table.setGridColor(LINE);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setSelectionBackground(PRIMARY_SOFT);
        table.setSelectionForeground(INK);
        table.setFillsViewportHeight(true);
        var header = table.getTableHeader();
        // Nimbus paints its own gradient header; Basic header honours the demo colours.
        header.setUI(new javax.swing.plaf.basic.BasicTableHeaderUI());
        header.setBackground(SOFT);
        header.setForeground(INK2);
        header.setFont(font(14, Font.BOLD));
        header.setPreferredSize(new Dimension(0, 40));
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, LINE));
    }

    public static void styleProgressBar(JProgressBar bar, Color foreground) {
        bar.setUI(new javax.swing.plaf.basic.BasicProgressBarUI());
        bar.setForeground(foreground);
        bar.setBackground(SUBTLE);
        bar.setBorder(BorderFactory.createEmptyBorder());
        bar.setPreferredSize(new Dimension(bar.getPreferredSize().width, 8));
    }

    public static void onChange(javax.swing.text.JTextComponent field, Runnable update) {
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { update.run(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { update.run(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { update.run(); }
        });
    }

    public static JPanel passwordMeter(JPasswordField password, JTextField student) {
        var box = rounded(new Color(0xF7F8FB), LINE, 12);
        box.setLayout(new BorderLayout(6, 6));
        box.setBorder(new EmptyBorder(10, 12, 10, 12));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        var bars = new JPanel(new GridLayout(1, 5, 4, 0));
        bars.setOpaque(false);
        for (int i = 0; i < 5; i++) bars.add(new JPanel());
        var state = label("", 13, Font.BOLD, MUTED);
        var summary = new JPanel(new BorderLayout(8, 0));
        summary.setOpaque(false);
        var middle = new JPanel(new GridLayout(3, 1));
        middle.setOpaque(false);
        middle.add(Box.createGlue());
        middle.add(bars);
        middle.add(Box.createGlue());
        summary.add(middle);
        summary.add(state, BorderLayout.EAST);
        box.add(summary, BorderLayout.NORTH);
        var criteria = label("", 13, Font.PLAIN, MUTED);
        box.add(criteria);
        String[] names = {"8–32 ký tự, không khoảng trắng và không chứa MSSV",
                "Chữ hoa", "Chữ thường", "Chữ số", "Ký tự đặc biệt"};
        Runnable refresh = () -> {
            String value = new String(password.getPassword());
            String id = student.getText().toLowerCase(java.util.Locale.ROOT);
            int length = value.codePointCount(0, value.length());
            boolean format = length >= 8 && length <= 32
                    && value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72
                    && (id.isEmpty() || !value.toLowerCase(java.util.Locale.ROOT).contains(id))
                    && value.codePoints().noneMatch(c -> Character.isWhitespace(c)
                            || Character.isSpaceChar(c) || Character.isISOControl(c));
            boolean[] checks = {format,
                    value.codePoints().anyMatch(Character::isUpperCase),
                    value.codePoints().anyMatch(Character::isLowerCase),
                    value.codePoints().anyMatch(Character::isDigit),
                    value.codePoints().anyMatch(c -> !Character.isLetterOrDigit(c))};
            var lines = new StringBuilder("<html>");
            int count = 0;
            for (int i = 0; i < checks.length; i++) {
                if (i == 1) lines.append("<br>");
                if (checks[i]) count++;
                lines.append(checks[i] ? "<font color='#13693A'>✓ " : "<font color='#5B6678'>– ")
                        .append(names[i]).append("</font>&nbsp; ");
            }
            for (int i = 0; i < 5; i++)
                bars.getComponent(i).setBackground(i < count ? (count == 5 ? new Color(0x21804B) : BLUE) : LINE);
            state.setText(value.isEmpty() ? "Chưa nhập" : count == 5 ? "Đạt yêu cầu" : count + "/5");
            criteria.setText(lines.append("</html>").toString());
        };
        onChange(password, refresh);
        onChange(student, refresh);
        refresh.run();
        return box;
    }

    /** Demo login intro (Main.dc.html): dark #141B2D panel, feature + description. */
    public static JPanel introduction() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(INK);
        panel.setBorder(new EmptyBorder(42, 38, 42, 30));
        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        brand.setOpaque(false);
        JPanel mark = rounded(BLUE, BLUE, 12);
        var check = label("✓", 22, Font.BOLD, Color.WHITE);
        check.setFont(new Font("Segoe UI Symbol", Font.PLAIN, 22));
        mark.add(check);
        mark.setPreferredSize(new Dimension(38, 38));
        brand.add(mark);
        brand.add(label("KTD Task Hub", 21, Font.BOLD, Color.WHITE));
        panel.add(brand, BorderLayout.NORTH);
        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        JPanel copy = column();
        copy.add(label("<html>Giao việc đúng người,<br>đúng tải, đúng hạn.</html>", 30, Font.BOLD, Color.WHITE));
        copy.add(Box.createVerticalStrut(22));
        copy.add(label("<html><body width='240'>Quản lý công việc nhóm cho sinh viên: phân công dựa trên quỹ giờ rảnh, theo dõi tiến độ theo từng người và lưu vết mọi thao tác.</body></html>", 15, Font.PLAIN, new Color(0xC5CDDC)));
        String[][] features = {
                {"Cảnh báo hạn 3 màu", "Ngay trên thanh đầu trang, kèm chuông thông báo."},
                {"Cân bằng tải", "Hiện trước khi bấm xác nhận giao việc."},
                {"Nhật ký bất biến", "Cho mọi thao tác, kể cả thao tác thất bại."}};
        for (String[] feature : features) {
            copy.add(Box.createVerticalStrut(20));
            copy.add(label(feature[0], 15, Font.BOLD, new Color(0xE6EAF3)));
            copy.add(Box.createVerticalStrut(2));
            copy.add(label("<html><body width='240'>" + feature[1] + "</body></html>",
                    14, Font.PLAIN, new Color(0xC5CDDC)));
        }
        center.add(copy);
        panel.add(center);
        return panel;
    }
}
