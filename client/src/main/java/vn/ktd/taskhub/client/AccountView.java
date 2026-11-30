package vn.ktd.taskhub.client;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** Shared visual elements for the account forms, based on giao_dien_demo/Main.dc.html. */
public final class AccountView {
    static final Color INK = new Color(0x141B2D), BLUE = new Color(0x2748D8);
    static final Color CANVAS = new Color(0xF4F6FA), MUTED = new Color(0x5B6678);
    static final Color LINE = new Color(0xE3E8F0);
    private static final String FONT = new Font("Be Vietnam Pro", Font.PLAIN, 14)
            .getFamily().equals("Dialog") ? "Segoe UI" : "Be Vietnam Pro";

    static void installTheme() {
        try {
            UIManager.setLookAndFeel(new javax.swing.plaf.nimbus.NimbusLookAndFeel());
        } catch (UnsupportedLookAndFeelException ignored) {
            // Platform defaults still support the same forms and controls.
        }
        UIManager.put("defaultFont", new javax.swing.plaf.FontUIResource(FONT, Font.PLAIN, 14));
        UIManager.put("control", Color.WHITE);
        UIManager.put("text", INK);
        UIManager.put("nimbusBase", new Color(0xCCD4E5));
        UIManager.put("nimbusBlueGrey", LINE);
        UIManager.put("nimbusFocus", BLUE);
        UIManager.put("nimbusSelectionBackground", BLUE);
        UIManager.put("ProgressBar.foreground", BLUE);
        UIManager.put("ProgressBarUI","javax.swing.plaf.basic.BasicProgressBarUI");
        for(String key:new String[]{"Label","TextField","PasswordField","ComboBox","TabbedPane","Table","TableHeader","Button","CheckBox"})
            UIManager.put(key+".font",new javax.swing.plaf.FontUIResource(FONT,Font.PLAIN,14));
    }

    static void input(JTextField field){
        field.setFont(new Font(FONT,Font.PLAIN,15));field.setForeground(INK);
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(0x8A94A8),1,true),new EmptyBorder(9,11,9,11)));
    }
    static JComponent avatar(String name,int size){
        String[] words=name.trim().split("\\s+");
        String initial=words.length==0||words[0].isEmpty()?"?":words[Math.max(0,words.length-2)].substring(0,1)
                +(words.length>1?words[words.length-1].substring(0,1):"");
        var disk=rounded(BLUE,BLUE,size);disk.setLayout(new GridBagLayout());
        disk.add(label(initial.toUpperCase(java.util.Locale.ROOT),size/3,Font.BOLD,Color.WHITE));
        disk.setPreferredSize(new Dimension(size,size));return disk;
    }
    public static JTabbedPane tabs(){
        var tabs=new JTabbedPane();
        tabs.setUI(new javax.swing.plaf.basic.BasicTabbedPaneUI(){
            @Override protected void installDefaults(){super.installDefaults();tabInsets=new Insets(10,15,10,15);contentBorderInsets=new Insets(12,0,0,0);}
            @Override protected void paintTabBackground(Graphics g,int place,int index,int x,int y,int w,int h,boolean active){
                g.setColor(CANVAS);g.fillRect(x,y,w,h);
            }
            @Override protected void paintTabBorder(Graphics g,int place,int index,int x,int y,int w,int h,boolean active){
                g.setColor(active?BLUE:LINE);g.fillRect(x,y+h-3,w,active?3:1);
            }
            @Override protected void paintContentBorder(Graphics g,int placement,int selected){}
        });
        tabs.setBackground(CANVAS);tabs.setForeground(INK);return tabs;
    }

    static JLabel label(String text, int size, int style, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(new Font(FONT, style, size));
        label.setForeground(color);
        return label;
    }

    static JPanel column() {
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
                drawing.fillRoundRect(0, 0, getWidth()-1, getHeight()-1, radius, radius);
                drawing.setColor(outline);
                drawing.drawRoundRect(0, 0, getWidth()-1, getHeight()-1, radius, radius);
                drawing.dispose();
            }
        };
        panel.setOpaque(false);
        return panel;
    }

    public static void button(JButton button, Color background, Color foreground) {
        button.setUI(new javax.swing.plaf.basic.BasicButtonUI(){
            @Override public void paint(Graphics g,JComponent c){
                Graphics2D pen=(Graphics2D)g.create();
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                pen.setColor(button.getModel().isPressed()?button.getBackground().darker():button.getBackground());
                pen.fillRoundRect(0,0,c.getWidth(),c.getHeight(),14,14);
                if(button.hasFocus()){
                    pen.setColor(button.getForeground());pen.drawRoundRect(2,2,c.getWidth()-5,c.getHeight()-5,12,12);
                }
                pen.dispose();super.paint(g,c);
            }
        });
        button.setOpaque(false);button.setContentAreaFilled(false);
        button.setBackground(background);
        button.setForeground(foreground);
        button.setFont(new Font(FONT, Font.BOLD, 14));
        button.setBorder(new EmptyBorder(10, 12, 10, 12));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    static void onChange(javax.swing.text.JTextComponent field,Runnable update){
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener(){
            public void insertUpdate(javax.swing.event.DocumentEvent e){update.run();}
            public void removeUpdate(javax.swing.event.DocumentEvent e){update.run();}
            public void changedUpdate(javax.swing.event.DocumentEvent e){update.run();}
        });
    }
    static JPanel passwordMeter(JPasswordField password,JTextField student){
        var box=rounded(new Color(0xF7F8FB),LINE,12);box.setLayout(new BorderLayout(6,6));
        box.setBorder(new EmptyBorder(10,12,10,12));box.setAlignmentX(Component.LEFT_ALIGNMENT);
        var bars=new JPanel(new GridLayout(1,5,4,0));bars.setOpaque(false);
        for(int i=0;i<5;i++)bars.add(new JPanel());
        var state=label("",13,Font.BOLD,MUTED);
        var summary=new JPanel(new BorderLayout(8,0));summary.setOpaque(false);
        var middle=new JPanel(new GridLayout(3,1));middle.setOpaque(false);
        middle.add(Box.createGlue());middle.add(bars);middle.add(Box.createGlue());
        summary.add(middle);summary.add(state,BorderLayout.EAST);box.add(summary,BorderLayout.NORTH);
        var criteria=label("",13,Font.PLAIN,MUTED);box.add(criteria);
        String[] names={"8–32 ký tự, không khoảng trắng và không chứa MSSV","Chữ hoa","Chữ thường","Chữ số","Ký tự đặc biệt"};
        Runnable refresh=()->{
            String value=new String(password.getPassword());
            String id=student.getText().toLowerCase(java.util.Locale.ROOT);
            int length=value.codePointCount(0,value.length());
            boolean format=length>=8 && length<=32 && value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=72
                    && (id.isEmpty() || !value.toLowerCase(java.util.Locale.ROOT).contains(id))
                    && value.codePoints().noneMatch(c->Character.isWhitespace(c)||Character.isSpaceChar(c)||Character.isISOControl(c));
            boolean[] checks={format,value.codePoints().anyMatch(Character::isUpperCase),
                    value.codePoints().anyMatch(Character::isLowerCase),value.codePoints().anyMatch(Character::isDigit),
                    value.codePoints().anyMatch(c->!Character.isLetterOrDigit(c))};
            var lines=new StringBuilder("<html>");int count=0;
            for(int i=0;i<checks.length;i++){
                if(i==1)lines.append("<br>");
                if(checks[i])count++;
                lines.append(checks[i]?"<font color='#13693A'>✓ ":"<font color='#5B6678'>– ").append(names[i]).append("</font>&nbsp; ");
            }
            for(int i=0;i<5;i++)bars.getComponent(i).setBackground(i<count?(count==5?new Color(0x21804B):BLUE):LINE);
            state.setText(value.isEmpty()?"Chưa nhập":count==5?"Đạt yêu cầu":count+"/5");
            criteria.setText(lines.append("</html>").toString());
        };
        onChange(password,refresh);onChange(student,refresh);refresh.run();return box;
    }

    static JPanel introduction() {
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
        for (String feature : new String[]{"Cảnh báo hạn 3 màu", "Cân bằng tải", "Nhật ký bất biến"}) {
            copy.add(Box.createVerticalStrut(17));
            copy.add(label("•   " + feature, 15, Font.BOLD, new Color(0xE6EAF3)));
        }
        center.add(copy);
        panel.add(center);
        return panel;
    }
}
