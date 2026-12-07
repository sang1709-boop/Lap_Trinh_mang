package vn.ktd.taskhub.client;

import java.awt.*;
import javax.swing.*;

/** A vertically scrolling conversation. Message text stays selectable. */
public final class ChatHistory extends JScrollPane {
    private final JPanel rows = new JPanel(new GridBagLayout());
    private int count;

    public ChatHistory() {
        rows.setBackground(Theme.CANVAS);
        setViewportView(rows);
        setBorder(null);
        setHorizontalScrollBarPolicy(HORIZONTAL_SCROLLBAR_NEVER);
        getVerticalScrollBar().setUnitIncrement(18);
    }

    public void clear() {
        rows.removeAll();
        count = 0;
    }

    public void empty(String caption) {
        clear();
        rows.add(Theme.label(caption, 14, Font.PLAIN, Theme.MUTED));
        rows.revalidate();
        rows.repaint();
    }

    public void append(String author, String time, String body, boolean mine) {
        Color fill = mine ? Theme.PRIMARY_SOFT : Theme.SURFACE;
        var bubble = Theme.rounded(fill, mine ? fill : Theme.LINE, 16);
        bubble.setLayout(new BorderLayout(0, Theme.SPACE_4));
        bubble.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        var caption = Theme.label(author, 13, Font.BOLD, Theme.INK);
        caption.putClientProperty("html.disable", true);
        bubble.add(caption, BorderLayout.NORTH);
        var text = new JTextArea(body) {
            @Override public Dimension getPreferredSize() {
                int limit = Math.max(100, getViewport().getExtentSize().width * 3 / 4 - 40);
                int width = Math.min(limit, Math.max(80, getFontMetrics(getFont()).stringWidth(body)));
                setSize(width, Short.MAX_VALUE);
                return new Dimension(width, super.getPreferredSize().height);
            }
        };
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setOpaque(false);
        text.setFont(Theme.font(15, Font.PLAIN));
        text.setForeground(Theme.INK);
        bubble.add(text);
        bubble.add(Theme.label(time, 12, Font.PLAIN, Theme.MUTED), BorderLayout.SOUTH);
        var place = new GridBagConstraints();
        place.gridx = 0;
        place.gridy = count++;
        place.weightx = 1;
        place.anchor = mine ? GridBagConstraints.EAST : GridBagConstraints.WEST;
        place.insets = new Insets(4, 12, 4, 12);
        rows.add(bubble, place);
    }

    public void finish() {
        var filler = new GridBagConstraints();
        filler.gridy = count;
        filler.weighty = 1;
        rows.add(Box.createVerticalGlue(), filler);
        rows.revalidate();
        rows.repaint();
        SwingUtilities.invokeLater(() -> getVerticalScrollBar().setValue(getVerticalScrollBar().getMaximum()));
    }
}
