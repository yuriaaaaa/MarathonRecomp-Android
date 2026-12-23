package com.marathonrecomp.android;

import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/** What is on each of the launcher's pages. Everything here runs on Swing's thread unless it says otherwise. */
final class Pages {
    /** A line of settings.tsv, which windows/launcher/settings_list.py takes from the game's source. */
    private static final class Setting {
        String section, name, type, standard, title, description;
    }

    private final Launcher app;
    final ModManager mods = new ModManager();
    private final Map<String, Setting> settings = new LinkedHashMap<>();
    private GameConfig config = new GameConfig();

    Pages(Launcher app) {
        this.app = app;
        for (String line : resourceLines("settings.tsv")) {
            String[] p = line.split("\t", -1);
            Setting s = new Setting();
            s.section = p[0];
            s.name = p[1];
            s.type = p[2];
            s.standard = p[3].replaceAll("^\\w+::|f$", "");
            s.title = p[4].isEmpty() ? p[1] : p[4];
            s.description = p[5];
            settings.put(s.name, s);
        }
        loadPatches();
        reload();
    }

    /** The official patches in the launcher, plus the player's own from the patches folder. */
    private void loadPatches() {
        mods.library = PatchLibrary.load(new PatchLibrary.Source() {
            @Override
            public List<String> names() {
                return resourceLines("patches/list.txt");
            }

            @Override
            public InputStream open(String name) throws IOException {
                InputStream in = Pages.class.getResourceAsStream("/patches/" + name);
                if (in == null)
                    throw new IOException(name);
                return in;
            }
        }, ModManager.USER_PATCHES);
    }

    private static List<String> resourceLines(String name) {
        List<String> out = new ArrayList<>();
        try (InputStream in = Pages.class.getResourceAsStream("/" + name)) {
            if (in != null)
                new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines()
                        .filter(line -> !line.isEmpty()).forEach(out::add);
        } catch (IOException ignored) {
        }
        return out;
    }

    /** Reads the settings and mods from disk again (the game may have changed its settings). */
    void reload() {
        config = new GameConfig();
        mods.load();
    }

    private void save() {
        try {
            config.save();
        } catch (IOException e) {
            app.overlay.say("Couldn't save the settings", String.valueOf(e.getMessage()));
        }
    }

    private void saveMods() {
        try {
            mods.save();
            config = new GameConfig(); // the codes are in there too
        } catch (IOException e) {
            app.overlay.say("Couldn't save the mod list", String.valueOf(e.getMessage()));
        }
    }

    // ------------------------------------------------------------------- play

    List<Row> play() {
        List<Row> rows = new ArrayList<>();
        boolean installed = new File(Folders.ROOT, "game/default.xex").isFile();
        Row play = Row.action(installed ? "Sonic the Hedgehog" : "Install the game first",
                installed ? "Starts with the mods, codes and settings below." : "Opens the game's own installer.",
                installed ? "Play" : "Install", () -> app.play());
        play.big = true;
        play.buttonColor = Ui.GREEN;
        rows.add(play);

        int patches = mods.enabledPatches().size();
        List<String> on = new ArrayList<>();
        for (ModManager.Mod mod : mods.mods)
            if (mod.enabled)
                on.add(mod.title);
        rows.add(Row.action("Mods: " + (on.isEmpty() ? "none on" : on.size() + " on"),
                on.isEmpty() ? "Find some under Get mods." : String.join(", ", on), "Choose", () -> app.open(1)));
        rows.add(Row.action("Picture: " + pictureSummary(), "Resolution, anti-aliasing, shadows and more.", "Change",
                () -> app.open(3)));
        rows.add(Row.action("Codes and patches: " + mods.codes.size() + (mods.codes.size() == 1 ? " code, " : " codes, ")
                + patches + (patches == 1 ? " patch" : " patches") + " on" + (mods.tweaks.any() ? ", camera changed" : ""),
                "Gameplay changes built into the game, the camera, and Mod Manager patches.", "Change", () -> app.open(4)));

        if (installed) {
            rows.add(Row.heading("Game files", ""));
            rows.add(Row.action("Add extra episodes (DLC)", "Opens the game's installer for the episodes you own.", "Open",
                    () -> app.launch("--install-dlc")));
            rows.add(Row.action("Check the game files", "Looks for missing or damaged files. Takes a minute or two.", "Check",
                    () -> app.launch("--install-check")));
        }
        rows.add(Row.action("Open the game folder", Folders.ROOT.getPath(), "Open", () -> app.openFolder(Folders.ROOT)));
        rows.add(Row.action("Close the launcher", "", "Close", () -> System.exit(0)));
        return rows;
    }

    private String pictureSummary() {
        return percent(number("ResolutionScale")) + " resolution, " + value("AntiAliasing") + ", "
                + value("ShadowResolution") + " shadows";
    }

    // --------------------------------------------------------------- settings

    private String value(String name) {
        Setting s = settings.get(name);
        String value = config.get(s.section, name);
        if (value != null)
            return value;
        // The enum names in the source differ from the ones in config.toml in two places.
        return s.standard.startsWith("MSAA") ? s.standard.substring(4) + " MSAA"
                : s.standard.matches("x\\d+") ? s.standard.substring(1) : s.standard;
    }

    private double number(String name) {
        try {
            return Double.parseDouble(value(name));
        } catch (NumberFormatException e) {
            return Double.parseDouble(settings.get(name).standard);
        }
    }

    private void set(String name, String value) {
        String type = settings.get(name).type;
        boolean plain = type.equals("bool") || type.equals("float") || type.endsWith("int32_t");
        config.set(settings.get(name).section, name, plain ? value : GameConfig.quoted(value));
    }

    private static String percent(double value) {
        return Math.round(value * 100) + "%";
    }

    private Row toggle(String name) {
        Setting s = settings.get(name);
        return toggle(name, s.title, s.description);
    }

    private Row toggle(String name, String title, String note) {
        return Row.toggle(title, note, () -> value(name).equals("true"), () -> {
            set(name, String.valueOf(!value(name).equals("true")));
            save();
        });
    }

    /** labels may be null to show the values themselves. */
    private Row options(String name, String title, String note, String[] values, String[] labels) {
        Setting s = settings.get(name);
        return Row.choice(title == null ? s.title : title, note == null ? s.description : note,
                labels == null ? values : labels, () -> Arrays.asList(values).indexOf(value(name)), i -> {
                    set(name, values[i]);
                    save();
                });
    }

    private Row slider(String name, String note, double from, double to, double step) {
        int count = (int) Math.round((to - from) / step) + 1;
        String[] labels = IntStream.range(0, count).mapToObj(i -> percent(from + i * step)).toArray(String[]::new);
        Setting s = settings.get(name);
        return Row.choice(s.title, note == null ? s.description : note, labels,
                () -> (int) Math.round((number(name) - from) / step), i -> {
                    set(name, String.format(Locale.ROOT, "%.2f", from + i * step));
                    save();
                });
    }

    /** One press for a whole set of picture settings: name, value, name, value... */
    private Row preset(String title, String note, String... values) {
        Row row = Row.action(title, note, "Use", () -> {
            for (int i = 0; i < values.length; i += 2)
                set(values[i], values[i + 1]);
            save();
            app.refresh();
        });
        row.status = () -> {
            for (int i = 0; i < values.length; i += 2)
                if (!same(value(values[i]), values[i + 1]))
                    return "";
            return "In use";
        };
        return row;
    }

    private static boolean same(String a, String b) {
        try {
            return Math.abs(Double.parseDouble(a) - Double.parseDouble(b)) < 0.001;
        } catch (NumberFormatException e) {
            return a.equals(b);
        }
    }

    List<Row> settings() {
        List<Row> rows = new ArrayList<>();
        rows.add(Row.heading("Picture presets", "They change the picture settings below in one go. The game always runs at 60 fps at most."));
        rows.add(preset("Battery saver", "Lighter on the battery: 75% resolution, 2x anti-aliasing, smaller shadows.",
                "ResolutionScale", "0.75", "AntiAliasing", "2x MSAA", "TransparencyAntiAliasing", "false",
                "ShadowResolution", "2048", "ReflectionResolution", "Quarter", "RadialBlur", "Original"));
        rows.add(preset("Standard", "What the game comes with: full screen resolution, 4x anti-aliasing.",
                "ResolutionScale", "1", "AntiAliasing", "4x MSAA", "TransparencyAntiAliasing", "true",
                "ShadowResolution", "4096", "ReflectionResolution", "Half", "RadialBlur", "Original"));
        rows.add(preset("Enhanced", "Sharper picture: 150% resolution, bigger shadows, full reflections, smoother blur.",
                "ResolutionScale", "1.5", "AntiAliasing", "4x MSAA", "TransparencyAntiAliasing", "true",
                "ShadowResolution", "8192", "ReflectionResolution", "Full", "RadialBlur", "Enhanced"));

        rows.add(Row.heading("Picture", ""));
        rows.add(slider("ResolutionScale", "100% matches the screen. Higher is sharper but slower; lower saves battery.", 0.25, 2, 0.25));
        rows.add(options("AntiAliasing", null, null, new String[] { "Off", "2x MSAA", "4x MSAA", "8x MSAA" }, null));
        rows.add(toggle("TransparencyAntiAliasing"));
        rows.add(options("ShadowResolution", null, null, new String[] { "512", "1024", "2048", "4096", "8192" }, null));
        rows.add(options("ReflectionResolution", null, null, new String[] { "Eighth", "Quarter", "Half", "Full" }, null));
        rows.add(options("AnisotropicFiltering", "Texture filtering", "Keeps the ground and walls sharp at an angle.",
                new String[] { "0", "2", "4", "8", "16" }, new String[] { "Off", "2x", "4x", "8x", "16x" }));
        rows.add(options("RadialBlur", null, "The blur when you boost. Enhanced is smoother.", new String[] { "Off", "Original", "Enhanced" }, null));
        rows.add(slider("Brightness", null, 0, 1, 0.05));

        rows.add(Row.heading("Screen", ""));
        rows.add(options("AspectRatio", null, "Auto fills the screen. Original is 16:9.", new String[] { "Auto", "Original" }, null));
        rows.add(options("CutsceneAspectRatio", null, "Unlocked lets real-time cutscenes fill the screen too.", new String[] { "Original", "Unlocked" }, null));
        rows.add(options("UIAlignmentMode", null, null, new String[] { "Edge", "Centre" }, null));
        rows.add(toggle("Fullscreen", "Fullscreen", "Off runs the game in a window."));
        rows.add(toggle("VSync"));
        rows.add(toggle("ShowFPS", "Show the frame rate", "A small fps counter while you play."));
        rows.add(options("GraphicsAPI", "Graphics system", "Auto uses Direct3D 12. Try Vulkan if something looks wrong.",
                new String[] { "Auto", "D3D12", "Vulkan" }, new String[] { "Auto", "Direct3D 12", "Vulkan" }));

        rows.add(Row.heading("Sound", ""));
        for (String name : new String[] { "MasterVolume", "MusicVolume", "EffectsVolume" })
            rows.add(slider(name, null, 0, 1, 0.05));
        rows.add(options("ChannelConfiguration", null, null, new String[] { "Stereo", "Surround" }, null));
        rows.add(toggle("MuteOnFocusLost"));
        rows.add(toggle("MusicAttenuation"));

        rows.add(Row.heading("Controls", ""));
        String[] directions = { "Normal", "Reverse" };
        rows.add(options("HorizontalCamera", null, null, directions, null));
        rows.add(options("VerticalCamera", null, null, directions, null));
        rows.add(options("LightDash", null, null, new String[] { "X", "Y" }, null));
        rows.add(options("ControllerIcons", null, null, new String[] { "Auto", "Xbox", "PlayStation" }, null));
        rows.add(toggle("AllowBackgroundInput"));

        rows.add(Row.heading("Game", ""));
        rows.add(options("Language", null, null, new String[] { "English", "Japanese", "German", "French", "Spanish", "Italian" }, null));
        rows.add(options("VoiceLanguage", null, null, new String[] { "English", "Japanese" }, null));
        for (String name : new String[] { "Subtitles", "Hints", "ControlTutorial", "Autosave", "AchievementNotifications" })
            rows.add(toggle(name));
        return rows;
    }

    // -------------------------------------------------------- codes and patches

    private void flip(Set<String> set, String id) {
        if (!set.remove(id))
            set.add(id);
        saveMods();
    }

    private Row stepper(String title, String note, int from, int to, int step, IntSupplier get, IntConsumer put,
                        IntFunction<String> format) {
        String[] labels = IntStream.rangeClosed(0, (to - from) / step).mapToObj(i -> format.apply(from + i * step)).toArray(String[]::new);
        return Row.choice(title, note, labels, () -> (get.getAsInt() - from) / step, i -> {
            put.accept(from + i * step);
            saveMods();
        });
    }

    List<Row> codes() {
        List<Row> rows = new ArrayList<>();
        PatchEngine.Tweaks t = mods.tweaks;
        IntFunction<String> metres = value -> PatchEngine.decimal(value, 100) + " m";
        rows.add(Row.heading("Camera and tweaks", "Applied when you press Play. The installed game isn't changed."));
        rows.add(Row.choice("Camera type", "The released game, the Tokyo Game Show 2006 demo (closer and lower), or the E3 2006 demo.",
                new String[] { "Released game", "Tokyo Game Show", "E3" }, () -> t.cameraType, i -> {
                    t.cameraType = i;
                    saveMods();
                }));
        rows.add(stepper("Camera distance", "How far back the camera sits. Normally 6.5 m.", 100, 2000, 25,
                () -> t.cameraDistance, v -> t.cameraDistance = v, metres));
        rows.add(stepper("Camera height", "How high the camera sits above the player. Normally 0.7 m.", 0, 400, 5,
                () -> t.cameraHeight, v -> t.cameraHeight = v, metres));
        rows.add(stepper("Amy's hammer range", "How far Amy's hammer reaches. Normally 0.5 m.", 10, 500, 5,
                () -> t.hammerRange, v -> t.hammerRange = v, metres));
        rows.add(stepper("Starting rings", "Rings every character starts with.", 0, 995, 5,
                () -> t.startingRings, v -> t.startingRings = v, String::valueOf));

        rows.add(Row.heading("Codes", "Built into the game."));
        List<Setting> codes = new ArrayList<>();
        for (String code : ModManager.CODES)
            if (settings.containsKey(code))
                codes.add(settings.get(code));
        codes.sort((a, b) -> a.title.compareToIgnoreCase(b.title));
        for (Setting code : codes)
            rows.add(Row.toggle(code.title, code.description, () -> mods.codes.contains(code.name), () -> flip(mods.codes, code.name)));

        rows.add(Row.heading("Mod Manager patches", "They change the game's data and scripts when you press Play. "
                + "Patches that need the original Xbox code can't work here and aren't listed."));
        for (PatchEngine.Patch patch : mods.library) {
            if (!patch.supported)
                continue;
            String note = patch.blurb.isEmpty() ? patch.description : patch.blurb;
            rows.add(Row.toggle(patch.title, note + (patch.author.isEmpty() ? "" : (note.isEmpty() ? "" : "\n") + "By " + patch.author),
                    () -> mods.patches.contains(patch.id), () -> flip(mods.patches, patch.id)));
        }
        return rows;
    }

    // ------------------------------------------------------------------- mods

    List<Row> mods() {
        List<Row> rows = new ArrayList<>();
        if (mods.mods.isEmpty()) {
            rows.add(Row.action("No mods yet", "Get some from GameBanana, or copy a mod's folder into the mods folder.",
                    "Get mods", () -> app.open(2)));
        } else {
            rows.add(Row.heading("Your mods", "When two mods change the same file, the one higher up wins."));
        }
        for (int i = 0; i < mods.mods.size(); i++) {
            int index = i;
            ModManager.Mod mod = mods.mods.get(i);
            String by = (mod.author.isEmpty() ? "" : "By " + mod.author) + (mod.version.isEmpty() ? "" : "  version " + mod.version);
            Row row = Row.toggle(mod.title, by.trim() + (mod.notes.isEmpty() ? "" : "\n" + String.join("\n", mod.notes)),
                    () -> mod.enabled, () -> {
                        mod.enabled = !mod.enabled;
                        saveMods();
                    });
            row.more = () -> modMenu(index, mod);
            row.moreHint = "Move or remove";
            rows.add(row);
        }
        rows.add(Row.action("Open the mods folder", "For mods you downloaded yourself: put each one in its own folder here.", "Open", () -> {
            ModManager.MODS.mkdirs();
            app.openFolder(ModManager.MODS);
        }));
        return rows;
    }

    private void modMenu(int index, ModManager.Mod mod) {
        List<Overlay.Button> buttons = new ArrayList<>();
        if (index > 0)
            buttons.add(new Overlay.Button("Move up", () -> moveMod(index, index - 1)));
        if (index < mods.mods.size() - 1)
            buttons.add(new Overlay.Button("Move down", () -> moveMod(index, index + 1)));
        buttons.add(new Overlay.Button("Remove", () -> removeMod(mod)));
        buttons.add(new Overlay.Button("Cancel", () -> { }));
        app.overlay.ask(mod.title, mod.description.isEmpty() ? "Folder: mods/" + mod.id : mod.description,
                buttons.toArray(new Overlay.Button[0]));
    }

    private void moveMod(int from, int to) {
        Collections.swap(mods.mods, from, to);
        saveMods();
        app.page().press(to < from ? Gamepad.Key.UP : Gamepad.Key.DOWN);
        app.refresh();
    }

    private void removeMod(ModManager.Mod mod) {
        // A download can hold several mods in one folder: they go together.
        String top = mod.id.split("/")[0];
        List<String> together = new ArrayList<>();
        for (ModManager.Mod other : mods.mods)
            if (other != mod && other.id.split("/")[0].equals(top))
                together.add(other.title);
        app.overlay.ask("Remove " + mod.title + "?", "This deletes the folder mods/" + top + "."
                        + (together.isEmpty() ? "" : "\n\nThese are in the same folder and go too: " + String.join(", ", together)),
                new Overlay.Button("Remove", () -> {
                    ModInstaller.deleteRecursively(new File(ModManager.MODS, top));
                    reload();
                    saveMods();
                    app.refresh();
                }), new Overlay.Button("Cancel", () -> { }));
    }

    // -------------------------------------------------------------- GameBanana

    private final ExecutorService web = daemon(1), pictures = daemon(4);
    private final Map<String, BufferedImage> pictureCache = new HashMap<>();
    private final Set<String> picturesAsked = new HashSet<>();
    private final List<GameBanana.Mod> found = new ArrayList<>();
    private String query = "", sort = "new", webMessage = "";
    private int nextPage = 1, search;
    private boolean complete, loading, started;

    private static ExecutorService daemon(int threads) {
        return Executors.newFixedThreadPool(threads, task -> {
            Thread thread = new Thread(task, "Web");
            thread.setDaemon(true);
            return thread;
        });
    }

    List<Row> browse() {
        if (!started)
            find(query, sort);
        List<Row> rows = new ArrayList<>();
        rows.add(Row.action(query.isEmpty() ? "Search GameBanana" : "Results for \"" + query + "\"",
                query.isEmpty() ? "By name, character or author." : "Press to search for something else.", "Search",
                () -> app.overlay.type("Search GameBanana", query, text -> find(text, sort))));
        if (query.isEmpty())
            rows.add(Row.choice("Show", "", new String[] { "Newest", "Recently updated" },
                    () -> sort.equals("new") ? 0 : 1, i -> find("", i == 0 ? "new" : "updated")));
        else
            rows.add(Row.action("Back to all mods", "", "Clear", () -> find("", sort)));

        Map<Integer, ModInstaller.Installed> installed = ModInstaller.installed();
        for (GameBanana.Mod mod : found) {
            List<String> facts = new ArrayList<>();
            if (!mod.author.isEmpty())
                facts.add("By " + mod.author);
            if (!mod.category.isEmpty())
                facts.add(mod.category);
            facts.add(mod.likes + (mod.likes == 1 ? " like" : " likes"));
            facts.add(date(mod.updated));
            Row row = Row.action(mod.name, String.join("   ", facts), "", () -> details(mod.id));
            row.image = () -> picture(mod.thumbnail);
            row.imageWidth = 128;
            row.imageHeight = 72;
            ModInstaller.Installed have = installed.get(mod.id);
            if (have != null)
                row.status = () -> mod.dateUpdated > have.updated ? "Installed, update available" : "Installed";
            rows.add(row);
        }
        if (loading)
            rows.add(Row.text("Loading…", ""));
        else if (!webMessage.isEmpty())
            rows.add(Row.action("Couldn't reach GameBanana", webMessage, "Try again", this::more));
        else if (!complete)
            rows.add(Row.action("Show more", "", "More", this::more));
        else if (found.isEmpty())
            rows.add(Row.text("Nothing found", "Try a shorter word."));
        return rows;
    }

    private void find(String text, String order) {
        started = true;
        query = text;
        sort = order;
        found.clear();
        nextPage = 1;
        complete = false;
        search++;
        more();
    }

    private void more() {
        int current = search, page = nextPage;
        String text = query, order = sort;
        loading = true;
        webMessage = "";
        web.execute(() -> {
            GameBanana.Page result = null;
            String error = "";
            try {
                result = text.isEmpty() ? GameBanana.list(order, page) : GameBanana.search(text, page);
            } catch (IOException | RuntimeException e) {
                error = problem(e);
            }
            GameBanana.Page r = result;
            String message = error;
            SwingUtilities.invokeLater(() -> {
                if (current != search)
                    return;
                loading = false;
                webMessage = message;
                if (r != null) {
                    Set<Integer> known = new HashSet<>();
                    for (GameBanana.Mod mod : found)
                        known.add(mod.id);
                    for (GameBanana.Mod mod : r.mods)
                        if (known.add(mod.id))
                            found.add(mod);
                    nextPage = r.next;
                    complete = r.complete;
                }
                app.refresh(2);
            });
        });
        app.refresh(2);
    }

    private static String problem(Exception e) {
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException)
            return "Check the internet connection.";
        return e.getMessage() != null ? e.getMessage() : e.toString();
    }

    /** The picture if it has been loaded, otherwise null while it loads. */
    private BufferedImage picture(String url) {
        if (!url.isEmpty() && picturesAsked.add(url)) {
            pictures.execute(() -> {
                try {
                    HttpURLConnection connection = GameBanana.open(url);
                    try (InputStream in = connection.getInputStream()) {
                        BufferedImage image = ImageIO.read(in);
                        SwingUtilities.invokeLater(() -> {
                            pictureCache.put(url, image);
                            app.repaint();
                        });
                    }
                } catch (IOException | RuntimeException ignored) {
                    // The row keeps its empty frame.
                }
            });
        }
        return pictureCache.get(url);
    }

    private static String date(long seconds) {
        return seconds <= 0 ? "" : DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(seconds * 1000));
    }

    private void details(int modId) {
        app.overlay.progress("GameBanana", "Opening the mod's page…", -1, null);
        web.execute(() -> {
            GameBanana.Details result = null;
            String error = "";
            try {
                result = GameBanana.details(modId);
            } catch (IOException | RuntimeException e) {
                error = problem(e);
            }
            GameBanana.Details d = result;
            String message = error;
            SwingUtilities.invokeLater(() -> {
                app.overlay.close();
                if (d == null)
                    app.overlay.say("Couldn't open the mod's page", message);
                else
                    app.push(d.mod.name, () -> detailRows(d));
            });
        });
    }

    private List<Row> detailRows(GameBanana.Details d) {
        List<Row> rows = new ArrayList<>();
        Row about = Row.text(d.mod.name, "By " + d.mod.author + "\n" + d.mod.category + "\n" + d.mod.likes + " likes, "
                + d.downloads + " downloads\nUpdated " + date(d.mod.updated));
        about.image = () -> picture(d.image);
        about.imageWidth = 400;
        about.imageHeight = 225;
        rows.add(about);

        StringBuilder all = new StringBuilder(d.mod.name + ' ' + d.text);
        for (GameBanana.ModFile file : d.files)
            all.append(' ').append(file.name).append(' ').append(file.description);
        String text = all.toString().toLowerCase(Locale.ROOT);
        List<String> warnings = new ArrayList<>();
        if (text.contains("khronos") || text.contains("core.xex"))
            warnings.add("It mentions Khronos. Mods that need Khronos (Legacy of Solaris, for one) can't run here.");
        if (text.contains("ps3") || text.contains("playstation 3"))
            warnings.add("It mentions the PS3. Pick the Xbox 360 download if there is one.");
        if (text.contains("default.xex") || text.contains("xex patch"))
            warnings.add("It mentions changes to default.xex, which can't apply to this version of the game.");
        if (!warnings.isEmpty())
            rows.add(Row.text("Before you install", String.join("\n", warnings)));

        rows.add(Row.heading("Downloads", ""));
        List<ModInstaller.Installed> installed = new ArrayList<>();
        for (ModInstaller.Installed i : ModInstaller.installedAll())
            if (i.modId == d.mod.id)
                installed.add(i);
        for (GameBanana.ModFile file : d.files) {
            ModInstaller.Installed same = null;
            for (ModInstaller.Installed i : installed)
                if (i.fileId == file.id)
                    same = i;
            ModInstaller.Installed have = same;
            String note = Ui.size(file.size) + "   " + date(file.added) + "   " + file.downloads + " downloads"
                    + (file.description.trim().isEmpty() ? "" : "\n" + file.description.trim());
            Row row = Row.action(file.name, note, have != null ? "Reinstall" : "Install", () -> chooseInstall(d, file, have, installed));
            row.buttonColor = Ui.GREEN;
            if (have != null) {
                row.status = () -> "Installed in " + have.where();
                row.more = () -> app.overlay.ask("Remove " + file.name + "?", "This deletes " + have.where() + ".",
                        new Overlay.Button("Remove", () -> {
                            ModInstaller.uninstall(have);
                            reload();
                            saveMods();
                            app.refresh();
                        }), new Overlay.Button("Cancel", () -> { }));
                row.moreHint = "Remove";
            }
            rows.add(row);
        }
        if (d.files.isEmpty())
            rows.add(Row.text("No downloads", "The author hasn't added a file, or has taken it down."));

        String description = plain(d.text);
        if (!description.isEmpty()) {
            rows.add(Row.heading("About this mod", ""));
            rows.add(Row.text("", description));
        }
        rows.add(Row.action("Open on GameBanana", d.mod.profileUrl, "Open", () -> app.openWebPage(d.mod.profileUrl)));
        return rows;
    }

    /** The mod page's HTML as plain text. */
    static String plain(String html) {
        String text = html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", "").replaceAll("[\r\n\t]+", " ")
                .replaceAll("(?i)<li[^>]*>", "\n• ").replaceAll("(?i)<br\\s*/?>|</(p|div|h\\d|ul|ol|tr)>", "\n")
                .replaceAll("<[^>]+>", "").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&");
        return text.replaceAll(" +", " ").replaceAll(" ?\n ?", "\n").replaceAll("\n{3,}", "\n\n").trim();
    }

    private void chooseInstall(GameBanana.Details d, GameBanana.ModFile file, ModInstaller.Installed same,
                               List<ModInstaller.Installed> installed) {
        if (same != null || installed.isEmpty()) {
            install(d, file, same);
            return;
        }
        ModInstaller.Installed previous = Collections.max(installed, (a, b) -> Long.compare(a.installedAt, b.installedAt));
        app.overlay.ask("Already installed", "You have " + previous.fileName + " from this mod. Replace it with " + file.name
                        + " (an update or another version), or keep both (an add-on)?",
                new Overlay.Button("Replace", () -> install(d, file, previous)),
                new Overlay.Button("Keep both", () -> install(d, file, null)),
                new Overlay.Button("Cancel", () -> { }));
    }

    private void install(GameBanana.Details d, GameBanana.ModFile file, ModInstaller.Installed replace) {
        AtomicBoolean cancelled = new AtomicBoolean(), finished = new AtomicBoolean();
        String title = "Installing " + d.mod.name;
        Runnable cancel = () -> cancelled.set(true);
        app.overlay.progress(title, "Starting…", -1, cancel);
        web.execute(() -> {
            ModInstaller.Result result = null;
            String error = "";
            try {
                File cache = new File(System.getProperty("java.io.tmpdir"), "marathon-launcher");
                result = ModInstaller.install(cache, d.mod, file, replace, (message, done, total) -> {
                    String amount = total > 0 && message.startsWith("Downloading") ? "\n" + Ui.size(done) + " of " + Ui.size(total) : "\n ";
                    SwingUtilities.invokeLater(() -> {
                        if (!finished.get())
                            app.overlay.progress(title, message + amount, total > 0 ? done / (double) total : -1, cancel);
                    });
                    return !cancelled.get();
                });
            } catch (IOException | RuntimeException e) {
                error = problem(e);
            }
            ModInstaller.Result r = result;
            String message = error;
            SwingUtilities.invokeLater(() -> {
                finished.set(true);
                app.overlay.close();
                reload();
                app.refresh();
                if (r != null)
                    installed(r);
                else if (!cancelled.get())
                    app.overlay.say("The install didn't work", message);
            });
        });
    }

    /** After an install: say what was found, and offer to switch it on. */
    private void installed(ModInstaller.Result result) {
        if (result.installed.folder == null) {
            loadPatches();
            app.overlay.say("Patches installed", "Turn them on under Codes & patches. Any that need the original Xbox code "
                    + "can't work here and aren't listed.");
            return;
        }
        List<ModManager.Mod> inside = new ArrayList<>();
        String folder = result.installed.folder.getName();
        for (ModManager.Mod mod : mods.mods)
            if (mod.id.split("/")[0].equals(folder))
                inside.add(mod);
        StringBuilder message = new StringBuilder();
        if (!result.looksLikeMod)
            message.append("There's no mod.ini in it, so its files are used as if they were in the game folder. "
                    + "Check the mod's page in case it needs setting up some other way.\n\n");
        if (inside.size() > 1)
            message.append("It holds ").append(inside.size()).append(" mods.\n\n");
        for (ModManager.Mod mod : inside) {
            if (inside.size() > 1)
                message.append("• ").append(mod.title).append('\n');
            for (String note : mod.notes)
                message.append(note).append('\n');
        }
        boolean allOn = inside.stream().allMatch(mod -> mod.enabled);
        if (allOn) {
            app.overlay.say("Installed", message + (inside.isEmpty() ? "" : "It's switched on."));
            return;
        }
        message.append(inside.size() > 1 ? "Turn them on now?" : "Turn it on now?");
        app.overlay.ask("Installed", message.toString(), new Overlay.Button("Turn on", () -> {
            for (ModManager.Mod mod : inside)
                mod.enabled = true;
            saveMods();
            app.refresh();
        }), new Overlay.Button("Later", () -> { }));
    }
}
