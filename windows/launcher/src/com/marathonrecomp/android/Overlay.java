package com.marathonrecomp.android;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JComponent;

/** The window's glass pane: messages with buttons, progress, and an on-screen keyboard. */
final class Overlay extends JComponent {
    static final class Button {
        final String label;
        final Runnable action;

        Button(String label, Runnable action) {
            this.label = label;
            this.action = action;
        }
    }

    private static final String[] KEYS = { "1234567890", "qwertyuiop", "asdfghjkl'", "zxcvbnm-. " };

    private String title = "", message = "";
    private final List<Button> buttons = new ArrayList<>();
    private final List<Rectangle> targets = new ArrayList<>();
    private int selected;
    private double progress = -2; // -2 none, -1 unknown, else 0..1

    private StringBuilder typed; // keyboard mode when not null
    private Consumer<String> typedListener;
    private int column, line;

    Overlay() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                for (int i = 0; i < targets.size(); i++) {
                    if (!targets.get(i).contains(e.getPoint()))
                        continue;
                    if (typed != null) {
                        line = i / 10;
                        column = i % 10;
                    } else {
                        selected = i;
                    }
                    press(Gamepad.Key.A);
                    return;
                }
            }
        });
    }

    void ask(String title, String message, Button... choices) {
        typed = null;
        progress = -2;
        this.title = title;
        this.message = message;
        buttons.clear();
        for (Button button : choices)
            buttons.add(button);
        selected = 0;
        open();
    }

    void say(String title, String message) {
        ask(title, message, new Button("OK", () -> { }));
    }

    /** Shows progress; cancel may be null. Call again to update, close() when done. */
    void progress(String title, String message, double fraction, Runnable cancel) {
        typed = null;
        this.title = title;
        this.message = message;
        progress = fraction;
        buttons.clear();
        if (cancel != null)
            buttons.add(new Button("Cancel", cancel));
        selected = 0;
        open();
    }

    void type(String title, String text, Consumer<String> listener) {
        this.title = title;
        typed = new StringBuilder(text);
        typedListener = listener;
        line = 1;
        column = 0;
        progress = -2;
        open();
    }

    private void open() {
        setVisible(true);
        repaint();
    }

    void close() {
        typed = null;
        setVisible(false);
    }

    boolean typing() {
        return isVisible() && typed != null;
    }

    /** A letter from a real keyboard. */
    void character(char c) {
        if (c == '\b' && typed.length() > 0)
            typed.setLength(typed.length() - 1);
        else if (c >= ' ' && c != 127 && typed.length() < 60)
            typed.append(c);
        repaint();
    }

    void press(Gamepad.Key key) {
        if (typed != null) {
            pressKeyboard(key);
        } else if (key == Gamepad.Key.LEFT || key == Gamepad.Key.RIGHT) {
            selected = Math.max(0, Math.min(buttons.size() - 1, selected + (key == Gamepad.Key.LEFT ? -1 : 1)));
        } else if (!buttons.isEmpty() && (key == Gamepad.Key.A || key == Gamepad.Key.B)) {
            // B picks the last button: No, Later or Cancel.
            Button button = buttons.get(key == Gamepad.Key.A ? selected : buttons.size() - 1);
            if (progress == -2)
                close();
            button.action.run();
        }
        repaint();
    }

    private void pressKeyboard(Gamepad.Key key) {
        switch (key) {
            case UP: line = Math.max(0, line - 1); break;
            case DOWN: line = Math.min(KEYS.length, line + 1); break;
            case LEFT: column = line == KEYS.length ? Math.max(0, column / 5 - 1) * 5 : Math.max(0, column - 1); break;
            case RIGHT: column = line == KEYS.length ? 5 : Math.min(9, column + 1); break;
            case X: character('\b'); break;
            case Y: character(' '); break;
            case B: close(); break;
            case START: finish(); break;
            case A:
                if (line < KEYS.length)
                    character(KEYS[line].charAt(column));
                else if (column < 5)
                    character('\b');
                else
                    finish();
                break;
            default: break;
        }
    }

    private void finish() {
        String text = typed.toString().trim();
        close();
        typedListener.accept(text);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = Ui.smooth(graphics);
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, 0, getWidth(), getHeight());
        targets.clear();
        if (typed != null)
            paintKeyboard(g);
        else
            paintMessage(g);
        g.dispose();
    }

    private void paintMessage(Graphics2D g) {
        int width = Math.min(760, getWidth() - 60);
        FontMetrics metrics = g.getFontMetrics(Ui.BODY);
        List<String> lines = Ui.wrap(message, metrics, width - 56);
        int most = Math.max(1, (getHeight() - 260) / metrics.getHeight());
        if (lines.size() > most) {
            lines = new ArrayList<>(lines.subList(0, most));
            lines.add("…");
        }
        int height = 84 + lines.size() * metrics.getHeight() + (progress > -2 ? 36 : 0) + (buttons.isEmpty() ? 10 : 78);
        int x = (getWidth() - width) / 2, y = (getHeight() - height) / 2;
        Ui.card(g, x, y, width, height, Ui.CARD, true);
        g.setFont(Ui.font(Font.BOLD, 22));
        g.setColor(Ui.TEXT);
        g.drawString(Ui.clip(title, g.getFontMetrics(), width - 56), x + 28, y + 42);
        g.setFont(Ui.BODY);
        g.setColor(Ui.SOFT);
        int top = y + 66;
        for (String text : lines) {
            g.drawString(text, x + 28, top + metrics.getAscent());
            top += metrics.getHeight();
        }
        if (progress > -2) {
            top += 14;
            g.setColor(Ui.RAIL);
            g.fillRoundRect(x + 28, top, width - 56, 12, 12, 12);
            g.setColor(Ui.ACCENT);
            if (progress >= 0)
                g.fillRoundRect(x + 28, top, (int) ((width - 56) * Math.min(1, progress)), 12, 12, 12);
        }
        int right = x + width - 28;
        for (int i = buttons.size() - 1; i >= 0; i--) {
            g.setFont(Ui.font(Font.BOLD, 15));
            int w = Math.max(110, g.getFontMetrics().stringWidth(buttons.get(i).label) + 40);
            Rectangle r = new Rectangle(right - w, y + height - 64, w, 42);
            targets.add(0, r);
            Ui.card(g, r.x, r.y, r.width, r.height, i == selected ? Ui.ACCENT : Ui.OFF, false);
            g.setColor(Color.WHITE);
            Ui.centred(g, buttons.get(i).label, r.x, r.y, r.width, r.height);
            right -= w + 12;
        }
    }

    private void paintKeyboard(Graphics2D g) {
        int key = Math.min(68, (getWidth() - 100) / 10), width = key * 10 + 40, height = 5 * 58 + 132;
        int x = (getWidth() - width) / 2, y = (getHeight() - height) / 2;
        Ui.card(g, x, y, width, height, Ui.CARD, true);
        g.setFont(Ui.font(Font.BOLD, 18));
        g.setColor(Ui.TEXT);
        g.drawString(title, x + 22, y + 34);
        g.setColor(Ui.RAIL);
        g.fillRoundRect(x + 20, y + 48, width - 40, 44, 12, 12);
        g.setColor(Ui.TEXT);
        g.setFont(Ui.font(Font.PLAIN, 19));
        g.drawString(typed + "|", x + 34, y + 77);
        for (int row = 0; row <= KEYS.length; row++) {
            for (int i = 0; i < 10; i++) {
                boolean last = row == KEYS.length;
                Rectangle r = new Rectangle(x + 20 + i * key, y + 104 + row * 58, key - 6, 52);
                if (last) {
                    r = new Rectangle(x + 20 + i / 5 * 5 * key, r.y, key * 5 - 6, 52);
                    targets.add(r);
                    if (i % 5 != 0)
                        continue;
                } else {
                    targets.add(r);
                }
                boolean here = row == line && (last ? i / 5 == column / 5 : i == column);
                Ui.card(g, r.x, r.y, r.width, r.height, here ? Ui.ACCENT : last && i == 5 ? Ui.GREEN : Ui.OFF, false);
                g.setColor(Color.WHITE);
                char c = last ? 0 : KEYS[row].charAt(i);
                Ui.centred(g, last ? (i == 0 ? "Delete  (X)" : "Search  (Menu)") : c == ' ' ? "␣" : String.valueOf(c),
                        r.x, r.y, r.width, r.height);
            }
        }
    }
}
