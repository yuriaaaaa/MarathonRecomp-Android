package com.marathonrecomp.android;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The game's config.toml: "[Section]" lines followed by "Name = value" lines. Values are changed in
 * place and everything else is kept. A setting that isn't in the file has the game's default.
 */
final class GameConfig {
    private final File file;
    private final List<String> lines = new ArrayList<>();
    private boolean changed;

    GameConfig() {
        this(new File(Folders.USER, "config.toml"));
    }

    GameConfig(File file) {
        this.file = file;
        try {
            if (file.isFile())
                for (String line : new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\r?\n"))
                    lines.add(line);
        } catch (IOException ignored) {
        }
    }

    /** The value without quotes, or null if the file doesn't have it. */
    String get(String section, String name) {
        int i = find(section, name);
        if (i < 0)
            return null;
        String value = lines.get(i).substring(lines.get(i).indexOf('=') + 1).trim();
        boolean quoted = value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"");
        return quoted ? value.substring(1, value.length() - 1) : value;
    }

    boolean getBoolean(String section, String name, boolean fallback) {
        String value = get(section, name);
        return value == null ? fallback : value.equals("true");
    }

    /** value is written as it is: pass quoted("...") for text and enums. */
    void set(String section, String name, String value) {
        String line = name + " = " + value;
        int i = find(section, name);
        if (i >= 0) {
            if (lines.get(i).equals(line))
                return;
            lines.set(i, line);
        } else {
            int start = lines.indexOf("[" + section + "]");
            if (start < 0) {
                if (!lines.isEmpty() && !lines.get(lines.size() - 1).isEmpty())
                    lines.add("");
                lines.add("[" + section + "]");
                lines.add(line);
            } else {
                lines.add(start + 1, line);
            }
        }
        changed = true;
    }

    static String quoted(String value) {
        return "\"" + value + "\"";
    }

    void save() throws IOException {
        if (!changed)
            return;
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        changed = false;
    }

    private int find(String section, String name) {
        boolean inside = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.startsWith("[")) {
                inside = line.equals("[" + section + "]");
            } else if (inside) {
                int equals = line.indexOf('=');
                if (equals > 0 && line.substring(0, equals).trim().equals(name))
                    return i;
            }
        }
        return -1;
    }
}
