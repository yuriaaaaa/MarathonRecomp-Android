package com.marathonrecomp.android;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Colours, fonts and text drawing shared by the launcher's screens. */
final class Ui {
    static final Color BACKGROUND = new Color(0x0C1322), RAIL = new Color(0x080D18), CARD = new Color(0x17223A),
            CARD_FOCUS = new Color(0x223458), ACCENT = new Color(0x3FA7FF), GOLD = new Color(0xFFC53D),
            GREEN = new Color(0x2FBF71), RED = new Color(0xE05252), TEXT = Color.WHITE,
            SOFT = new Color(0xA9B7D0), OFF = new Color(0x44526E);

    private static final String FAMILY = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment()
            .getAvailableFontFamilyNames()).contains("Segoe UI") ? "Segoe UI" : Font.SANS_SERIF;

    static final Font SMALL = font(Font.PLAIN, 14), BODY = font(Font.PLAIN, 15), BOLD = font(Font.BOLD, 17),
            TITLE = font(Font.BOLD, 28), HUGE = font(Font.BOLD, 40);

    static Font font(int style, int size) {
        return new Font(FAMILY, style, size);
    }

    static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        return g2;
    }

    static void card(Graphics2D g, int x, int y, int width, int height, Color fill, boolean focused) {
        g.setColor(fill);
        g.fillRoundRect(x, y, width, height, 16, 16);
        if (focused) {
            g.setColor(ACCENT);
            g.setStroke(new BasicStroke(2.5f));
            g.drawRoundRect(x + 1, y + 1, width - 3, height - 3, 15, 15);
        }
    }

    /** Splits text into lines no wider than width; keeps its line breaks. */
    static List<String> wrap(String text, FontMetrics metrics, int width) {
        List<String> out = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                while (metrics.stringWidth(word) > width && word.length() > 1) { // a long link, say
                    if (line.length() > 0) {
                        out.add(line.toString());
                        line.setLength(0);
                    }
                    int fits = 1;
                    while (fits < word.length() - 1 && metrics.stringWidth(word.substring(0, fits + 1)) <= width)
                        fits++;
                    out.add(word.substring(0, fits));
                    word = word.substring(fits);
                }
                if (line.length() > 0 && metrics.stringWidth(line + " " + word) > width) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                if (line.length() > 0)
                    line.append(' ');
                line.append(word);
            }
            out.add(line.toString());
        }
        return out;
    }

    static String clip(String text, FontMetrics metrics, int width) {
        if (metrics.stringWidth(text) <= width)
            return text;
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + "…") > width)
            end--;
        return text.substring(0, end).trim() + "…";
    }

    static void centred(Graphics2D g, String text, int x, int y, int width, int height) {
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(text, x + (width - metrics.stringWidth(text)) / 2,
                y + (height - metrics.getHeight()) / 2 + metrics.getAscent());
    }

    static String size(long bytes) {
        if (bytes >= 1L << 30)
            return String.format("%.1f GB", bytes / (double) (1L << 30));
        if (bytes >= 1L << 20)
            return String.format("%.1f MB", bytes / (double) (1L << 20));
        return Math.max(1, bytes >> 10) + " KB";
    }

    private Ui() {
    }
}
