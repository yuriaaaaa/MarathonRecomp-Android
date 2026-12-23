package com.marathonrecomp.android;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** One line of a page: a heading, some text, or something to press, switch or choose from. */
final class Row {
    enum Kind { HEADING, TEXT, ACTION, TOGGLE, CHOICE }

    static final int PADDING = 16, CONTROL = 250, MORE = 56;

    final Kind kind;
    String title = "", note = "";
    /** Drawn under the note in colour, e.g. what is installed. */
    Supplier<String> status = () -> "";
    Color statusColor = Ui.GREEN;
    Supplier<BufferedImage> image;
    int imageWidth = 0, imageHeight = 0;

    Runnable action;              // A
    Runnable more;                // X, or the "..." at the right
    String moreHint = "More";
    String button = "";           // label of an ACTION
    Color buttonColor = Ui.ACCENT;
    boolean big;

    BooleanSupplier on;           // TOGGLE
    String[] choices;             // CHOICE
    IntSupplier chosen;
    IntConsumer choose;

    int y, height;                // set by layout

    private List<String> titleLines = new ArrayList<>(), noteLines = new ArrayList<>();

    private Row(Kind kind, String title, String note) {
        this.kind = kind;
        this.title = title;
        this.note = note;
    }

    static Row heading(String title, String note) {
        return new Row(Kind.HEADING, title, note);
    }

    static Row text(String title, String note) {
        return new Row(Kind.TEXT, title, note);
    }

    static Row action(String title, String note, String button, Runnable action) {
        Row row = new Row(Kind.ACTION, title, note);
        row.button = button;
        row.action = action;
        return row;
    }

    static Row toggle(String title, String note, BooleanSupplier on, Runnable flip) {
        Row row = new Row(Kind.TOGGLE, title, note);
        row.on = on;
        row.action = flip;
        return row;
    }

    static Row choice(String title, String note, String[] choices, IntSupplier chosen, IntConsumer choose) {
        Row row = new Row(Kind.CHOICE, title, note);
        row.choices = choices;
        row.chosen = chosen;
        row.choose = choose;
        row.action = () -> choose.accept((Math.max(chosen.getAsInt(), -1) + 1) % choices.length);
        return row;
    }

    boolean focusable() {
        return kind != Kind.HEADING;
    }

    void step(int direction) {
        if (kind == Kind.CHOICE) {
            int next = Math.max(0, Math.min(choices.length - 1, chosen.getAsInt() + direction));
            if (next != chosen.getAsInt())
                choose.accept(next);
        } else if (kind == Kind.TOGGLE && on.getAsBoolean() != direction > 0) {
            action.run();
        }
    }

    private int right() {
        int width = more != null ? MORE : 0;
        if (kind == Kind.CHOICE)
            width += CONTROL;
        else if (kind == Kind.TOGGLE)
            width += 84;
        else if (kind == Kind.ACTION && !button.isEmpty())
            width += 150;
        return width;
    }

    void layout(int width, FontMetrics titleMetrics, FontMetrics noteMetrics) {
        int text = width - 2 * PADDING - right() - (imageWidth > 0 ? imageWidth + PADDING : 0);
        titleLines = title.isEmpty() ? new ArrayList<>() : Ui.wrap(title, titleMetrics, text);
        noteLines = note.isEmpty() ? new ArrayList<>() : Ui.wrap(note, noteMetrics, text);
        int lines = noteLines.size() + (status.get().isEmpty() ? 0 : 1);
        height = titleLines.size() * titleMetrics.getHeight() + lines * noteMetrics.getHeight()
                + (kind == Kind.HEADING ? 22 : 24);
        height = Math.max(height, imageHeight > 0 ? imageHeight + 24 : kind == Kind.HEADING ? 0 : 58);
        if (big)
            height = Math.max(height, 92);
    }

    void paint(Graphics2D g, int width, boolean focused) {
        boolean heading = kind == Kind.HEADING;
        if (!heading)
            Ui.card(g, 0, y, width, height, focused ? Ui.CARD_FOCUS : Ui.CARD, focused);
        int x = heading ? 2 : PADDING;
        if (imageWidth > 0) {
            BufferedImage picture = image.get();
            int top = y + (kind == Kind.TEXT ? 12 : (height - imageHeight) / 2);
            g.setColor(Ui.RAIL);
            g.fillRect(x, top, imageWidth, imageHeight);
            if (picture != null) {
                double scale = Math.min(imageWidth / (double) picture.getWidth(), imageHeight / (double) picture.getHeight());
                int w = (int) (picture.getWidth() * scale), h = (int) (picture.getHeight() * scale);
                g.drawImage(picture, x + (imageWidth - w) / 2, top + (imageHeight - h) / 2, w, h, null);
            }
            x += imageWidth + PADDING;
        }

        g.setFont(big ? Ui.TITLE : heading ? Ui.font(java.awt.Font.BOLD, 20) : Ui.BOLD);
        FontMetrics titleMetrics = g.getFontMetrics(Ui.BOLD), noteMetrics = g.getFontMetrics(Ui.SMALL);
        String below = status.get();
        int block = titleLines.size() * titleMetrics.getHeight()
                + (noteLines.size() + (below.isEmpty() ? 0 : 1)) * noteMetrics.getHeight();
        int line = heading ? y + height - 6 - block : y + (height - block) / 2;
        g.setColor(heading ? Ui.GOLD : Ui.TEXT);
        for (String text : titleLines) {
            g.drawString(text, x, line + titleMetrics.getAscent() - (big ? 4 : 0));
            line += titleMetrics.getHeight();
        }
        g.setFont(Ui.SMALL);
        g.setColor(Ui.SOFT);
        for (String text : noteLines) {
            g.drawString(text, x, line + noteMetrics.getAscent());
            line += noteMetrics.getHeight();
        }
        if (!below.isEmpty()) {
            g.setColor(statusColor);
            g.drawString(Ui.clip(below, noteMetrics, width - x - PADDING - right()), x, line + noteMetrics.getAscent());
        }

        int end = width - PADDING;
        if (more != null) {
            g.setColor(Ui.SOFT);
            for (int i = 0; i < 3; i++)
                g.fillOval(end - 34 + i * 11, y + height / 2 - 3, 6, 6);
            end -= MORE;
        }
        if (kind == Kind.TOGGLE) {
            boolean active = on.getAsBoolean();
            int top = y + height / 2 - 15;
            g.setColor(active ? Ui.GREEN : Ui.OFF);
            g.fillRoundRect(end - 58, top, 58, 30, 30, 30);
            g.setColor(Color.WHITE);
            g.fillOval(active ? end - 27 : end - 55, top + 3, 24, 24);
        } else if (kind == Kind.CHOICE) {
            int left = end - CONTROL + PADDING, middle = y + height / 2, chosenNow = chosen.getAsInt();
            g.setColor(Ui.RAIL);
            g.fillRoundRect(left, middle - 20, end - left, 40, 12, 12);
            g.setFont(Ui.font(java.awt.Font.BOLD, 15));
            g.setColor(Ui.TEXT);
            String value = chosenNow >= 0 && chosenNow < choices.length ? choices[chosenNow] : "Custom";
            Ui.centred(g, Ui.clip(value, g.getFontMetrics(), end - left - 80), left, middle - 20, end - left, 40);
            arrow(g, left + 22, middle, -1, chosenNow > 0);
            arrow(g, end - 22, middle, 1, chosenNow < choices.length - 1);
        } else if (kind == Kind.ACTION && !button.isEmpty()) {
            int buttonHeight = big ? 56 : 38;
            g.setColor(buttonColor);
            g.fillRoundRect(end - 134, y + (height - buttonHeight) / 2, 134, buttonHeight, 12, 12);
            g.setColor(Color.WHITE);
            g.setFont(big ? Ui.font(java.awt.Font.BOLD, 22) : Ui.font(java.awt.Font.BOLD, 15));
            Ui.centred(g, button, end - 134, y + (height - buttonHeight) / 2, 134, buttonHeight);
        }
    }

    private static void arrow(Graphics2D g, int x, int y, int direction, boolean active) {
        g.setColor(active ? Ui.ACCENT : Ui.OFF);
        g.fillPolygon(new int[] { x - 5 * direction, x - 5 * direction, x + 6 * direction },
                new int[] { y - 8, y + 8, y }, 3);
    }

    /** A click or tap at x (in a row this wide). */
    void click(int x, int width) {
        int end = width - PADDING;
        if (more != null) {
            if (x > end - MORE + 8) {
                more.run();
                return;
            }
            end -= MORE;
        }
        if (kind == Kind.CHOICE) {
            int left = end - CONTROL + PADDING;
            if (x >= left)
                step(x < left + (end - left) / 2 ? -1 : 1);
        } else if (action != null) {
            action.run();
        }
    }
}
