package com.marathonrecomp.android;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;

/** A scrolling list of rows, driven by the controller, keyboard, mouse or touch (drag to scroll). */
class ListPage extends JScrollPane {
    private static final int GAP = 8, DRAG = 10;

    final List<Row> rows = new ArrayList<>();
    private final Canvas canvas = new Canvas();
    private int focus = -1;
    private Runnable focusChanged = () -> { };

    ListPage() {
        super(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        setViewportView(canvas);
        setBorder(BorderFactory.createEmptyBorder());
        getViewport().setBackground(Ui.BACKGROUND);
        getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        getVerticalScrollBar().setUnitIncrement(40);
        getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
        getVerticalScrollBar().setUI(new ScrollBar());
        getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                layoutRows();
            }
        });
    }

    void onFocusChange(Runnable listener) {
        focusChanged = listener;
    }

    Row focused() {
        return focus >= 0 && focus < rows.size() ? rows.get(focus) : null;
    }

    /** Replaces the rows, keeping the focus at the same place in the list. */
    void show(List<Row> newRows) {
        rows.clear();
        rows.addAll(newRows);
        layoutRows();
        if (focused() == null || !focused().focusable()) {
            int wanted = Math.max(0, Math.min(focus, rows.size() - 1));
            focus = -1;
            for (int i = 0; i < rows.size(); i++)
                if (rows.get(i).focusable() && (focus < 0 || Math.abs(i - wanted) < Math.abs(focus - wanted)))
                    focus = i;
        }
        focusChanged.run();
    }

    void top() {
        focus = -1;
        for (int i = rows.size() - 1; i >= 0; i--)
            if (rows.get(i).focusable())
                focus = i;
        getViewport().setViewPosition(new Point());
        canvas.repaint();
    }

    void layoutRows() {
        int width = getViewport().getWidth() - 14, y = 2;
        if (width < 200)
            return;
        for (Row row : rows) {
            row.layout(width, canvas.getFontMetrics(Ui.BOLD), canvas.getFontMetrics(Ui.SMALL));
            row.y = y;
            y += row.height + GAP;
        }
        canvas.setPreferredSize(new Dimension(width, y));
        canvas.revalidate();
        canvas.repaint();
    }

    void press(Gamepad.Key key) {
        Row row = focused();
        switch (key) {
            case UP: move(-1); break;
            case DOWN: move(1); break;
            case LEFT: if (row != null) row.step(-1); break;
            case RIGHT: if (row != null) row.step(1); break;
            case A: if (row != null && row.action != null) row.action.run(); break;
            case X: if (row != null && row.more != null) row.more.run(); break;
            default: break;
        }
        canvas.repaint();
    }

    private void move(int direction) {
        Rectangle view = getViewport().getViewRect();
        Row current = focused();
        // Read through a row that is taller than the screen before leaving it.
        if (current != null && (direction > 0 ? current.y + current.height > view.y + view.height + 4 : current.y < view.y - 4)) {
            scrollTo(view.y + direction * view.height / 2);
            return;
        }
        int next = focus + direction;
        while (next >= 0 && next < rows.size() && !rows.get(next).focusable())
            next += direction;
        if (next < 0 || next >= rows.size()) {
            scrollTo(view.y + direction * view.height / 2); // headings at the very top, text at the end
            return;
        }
        focus = next;
        Row row = rows.get(next);
        int margin = 70;
        if (row.y - margin < view.y || row.height > view.height)
            scrollTo(direction < 0 && row.height > view.height ? row.y + row.height - view.height : row.y - margin);
        else if (row.y + row.height + margin > view.y + view.height)
            scrollTo(row.y + row.height + margin - view.height);
        focusChanged.run();
    }

    private void scrollTo(int y) {
        int most = Math.max(0, canvas.getPreferredSize().height - getViewport().getHeight());
        getViewport().setViewPosition(new Point(0, Math.max(0, Math.min(most, y))));
    }

    private final class Canvas extends JComponent {
        Canvas() {
            MouseAdapter mouse = new MouseAdapter() {
                private int startY, startView;
                private boolean dragging;

                @Override
                public void mousePressed(MouseEvent e) {
                    startY = e.getYOnScreen();
                    startView = getViewport().getViewPosition().y;
                    dragging = false;
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    int moved = e.getYOnScreen() - startY;
                    dragging |= Math.abs(moved) > DRAG;
                    if (dragging)
                        scrollTo(startView - moved);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (dragging || !SwingUtilities.isLeftMouseButton(e))
                        return;
                    int i = at(e.getY());
                    if (i < 0)
                        return;
                    focus = i;
                    focusChanged.run();
                    rows.get(i).click(e.getX(), getViewport().getWidth() - 14);
                    repaint();
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    setCursor(Cursor.getPredefinedCursor(at(e.getY()) >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        private int at(int y) {
            for (int i = 0; i < rows.size(); i++)
                if (rows.get(i).focusable() && y >= rows.get(i).y && y < rows.get(i).y + rows.get(i).height)
                    return i;
            return -1;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            g.setColor(Ui.BACKGROUND);
            g.fillRect(0, 0, getWidth(), getHeight());
            Rectangle clip = graphics.getClipBounds();
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (row.y + row.height >= clip.y && row.y <= clip.y + clip.height)
                    row.paint(g, getViewport().getWidth() - 14, i == focus);
            }
            g.dispose();
        }
    }

    private static final class ScrollBar extends javax.swing.plaf.basic.BasicScrollBarUI {
        @Override
        protected javax.swing.JButton createDecreaseButton(int orientation) {
            return none();
        }

        @Override
        protected javax.swing.JButton createIncreaseButton(int orientation) {
            return none();
        }

        private static javax.swing.JButton none() {
            javax.swing.JButton button = new javax.swing.JButton();
            button.setPreferredSize(new Dimension());
            return button;
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle bounds) {
            g.setColor(Ui.BACKGROUND);
            g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle bounds) {
            g.setColor(new Color(0x3A4A6B));
            g.fillRoundRect(bounds.x + 1, bounds.y, bounds.width - 2, bounds.height, 6, 6);
        }
    }
}
