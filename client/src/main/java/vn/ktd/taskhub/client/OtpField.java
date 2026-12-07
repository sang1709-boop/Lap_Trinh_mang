package vn.ktd.taskhub.client;

import java.awt.*;
import java.awt.geom.Point2D;
import javax.swing.*;
import javax.swing.text.*;

/** One editable value, displayed as six digit cells. */
final class OtpField extends JTextField {
    private static final int COUNT = 6, GAP = 8, HEIGHT = 46;
    private final boolean masked;

    OtpField(boolean masked) {
        this.masked = masked;
        setOpaque(false);
        setBorder(null);
        setAlignmentX(LEFT_ALIGNMENT);
        setFont(getFont().deriveFont(Font.BOLD, 21f));
        setPreferredSize(new Dimension(286, HEIGHT));
        setMaximumSize(getPreferredSize());
        setMinimumSize(new Dimension(180, HEIGHT));
        addCaretListener(event -> repaint());
        ((AbstractDocument)getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override public void insertString(FilterBypass fb, int offset, String text, AttributeSet attrs)
                    throws BadLocationException {
                replace(fb, offset, 0, text, attrs);
            }
            @Override public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                    throws BadLocationException {
                if (text != null && text.matches("[0-9]*") &&
                        fb.getDocument().getLength() - length + text.length() <= COUNT)
                    fb.replace(offset, length, text, attrs);
            }
        });
    }

    private int stride() { return Math.max(1, (getWidth() + GAP) / COUNT); }

    @Override public int viewToModel2D(Point2D point) {
        return Math.min(getDocument().getLength(), Math.max(0, (int)(point.getX() + stride()/2) / stride()));
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D)graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setFont(getFont());
            FontMetrics metrics = g.getFontMetrics();
            String digits = getText();
            for (int i = 0; i < COUNT; i++) {
                int x = i * stride() + 2, w = stride() - GAP - 4, h = getHeight() - 5;
                boolean active = hasFocus() && i == Math.min(getCaretPosition(), COUNT - 1);
                boolean selected = hasFocus() && i >= getSelectionStart() && i < getSelectionEnd();
                g.setColor(selected ? AccountView.PRIMARY_SOFT : Color.WHITE);
                g.fillRoundRect(x, 2, w, h, 12, 12);
                g.setColor(active ? AccountView.BLUE : AccountView.LINE_STRONG);
                g.setStroke(new BasicStroke(active ? 2f : 1f));
                g.drawRoundRect(x, 2, w, h, 12, 12);
                if (i < digits.length()) {
                    String digit = masked ? "●" : digits.substring(i, i + 1);
                    g.setColor(AccountView.INK);
                    g.drawString(digit, x + (w - metrics.stringWidth(digit))/2,
                            (getHeight() - metrics.getHeight())/2 + metrics.getAscent());
                } else if (active) {
                    g.drawLine(x + w/2, 15, x + w/2, getHeight() - 15);
                }
            }
        } finally { g.dispose(); }
    }
}
