package com.marathonrecomp.android;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Supplier;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** The Windows launcher for Marathon Recompiled: play, mods, GameBanana, settings, codes and patches. */
public final class Launcher extends JFrame {
    private static final String[] NAMES = { "Play", "Mods", "Get mods", "Settings", "Codes & patches" };
    private static final String EXE = "MarathonRecomp.exe";

    final Overlay overlay = new Overlay();
    private final CardLayout cards = new CardLayout();
    private final JPanel deck = new JPanel(cards);
    private final ListPage[] pages = new ListPage[NAMES.length];
    private final ListPage detail = new ListPage();
    private final Rail rail = new Rail();
    private final Footer footer = new Footer();
    private final Pages content;
    private final BufferedImage icon = image("/icon.png");
    private int current;
    private String detailTitle;            // not null while a mod's page is open
    private Supplier<List<Row>> detailRows;
    private boolean starting;

    private Launcher() {
        super("Sonic 06 Launcher");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        if (icon != null)
            setIconImage(icon);
        content = new Pages(this);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.BACKGROUND);
        deck.setBackground(Ui.BACKGROUND);
        deck.setBorder(BorderFactory.createEmptyBorder(16, 24, 4, 14));
        for (int i = 0; i < pages.length; i++) {
            pages[i] = new ListPage();
            pages[i].onFocusChange(footer::repaint);
            deck.add(pages[i], "page" + i);
        }
        detail.onFocusChange(footer::repaint);
        deck.add(detail, "detail");
        root.add(rail, BorderLayout.WEST);
        root.add(deck, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);
        setGlassPane(overlay);

        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(new Keys());
        new Gamepad().start(this, this::press);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowActivated(WindowEvent e) {
                // Back from the game or from Explorer: pick up what changed there.
                if (!overlay.isVisible()) {
                    content.reload();
                    refresh();
                }
            }
        });
        setMinimumSize(new Dimension(900, 560));
        setSize(1180, 700);
        setLocationRelativeTo(null);
        setExtendedState(Frame.MAXIMIZED_BOTH);
        open(0);
    }

    private static BufferedImage image(String name) {
        try (InputStream in = Launcher.class.getResourceAsStream(name)) {
            return in == null ? null : ImageIO.read(in);
        } catch (IOException e) {
            return null;
        }
    }

    // ------------------------------------------------------------- navigation

    ListPage page() {
        return detailTitle != null ? detail : pages[current];
    }

    void open(int index) {
        boolean fresh = index != current || detailTitle != null;
        current = index;
        detailTitle = null;
        cards.show(deck, "page" + index);
        refresh();
        if (fresh && index != 2)
            pages[index].top();
        rail.repaint();
    }

    /** Opens a page on top of the current one; B goes back. */
    void push(String title, Supplier<List<Row>> rows) {
        detailTitle = title;
        detailRows = rows;
        cards.show(deck, "detail");
        refresh();
        detail.top();
    }

    void refresh() {
        if (detailTitle != null)
            detail.show(detailRows.get());
        else
            refresh(current);
        footer.repaint();
    }

    void refresh(int index) {
        if (index != current)
            return;
        switch (index) {
            case 0: pages[0].show(content.play()); break;
            case 1: pages[1].show(content.mods()); break;
            case 2: pages[2].show(content.browse()); break;
            case 3: pages[3].show(content.settings()); break;
            default: pages[4].show(content.codes()); break;
        }
    }

    private void press(Gamepad.Key key) {
        if (overlay.isVisible()) {
            overlay.press(key);
            return;
        }
        switch (key) {
            case LB: open((current + NAMES.length - 1) % NAMES.length); break;
            case RB: open((current + 1) % NAMES.length); break;
            case START: play(); break;
            case B:
                if (detailTitle != null)
                    open(current);
                else if (current != 0)
                    open(0);
                break;
            default: page().press(key); break;
        }
    }

    private final class Keys implements KeyEventDispatcher {
        @Override
        public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getID() == KeyEvent.KEY_TYPED && overlay.typing()) {
                if (e.getKeyChar() != '\n' && e.getKeyChar() != 27)
                    overlay.character(e.getKeyChar());
                return true;
            }
            if (e.getID() != KeyEvent.KEY_PRESSED || e.isAltDown() || e.isControlDown())
                return false;
            switch (e.getKeyCode()) {
                case KeyEvent.VK_UP: press(Gamepad.Key.UP); break;
                case KeyEvent.VK_DOWN: press(Gamepad.Key.DOWN); break;
                case KeyEvent.VK_LEFT: press(Gamepad.Key.LEFT); break;
                case KeyEvent.VK_RIGHT: press(Gamepad.Key.RIGHT); break;
                case KeyEvent.VK_ENTER: press(overlay.typing() ? Gamepad.Key.START : Gamepad.Key.A); break;
                case KeyEvent.VK_ESCAPE: press(Gamepad.Key.B); break;
                case KeyEvent.VK_PAGE_UP: press(Gamepad.Key.LB); break;
                case KeyEvent.VK_PAGE_DOWN: press(Gamepad.Key.RB); break;
                default: return false;
            }
            return true;
        }
    }

    // ----------------------------------------------------------- starting things

    private static boolean gameRunning() {
        return ProcessHandle.allProcesses().anyMatch(process ->
                process.info().command().map(command -> new File(command).getName().equalsIgnoreCase(EXE)).orElse(false));
    }

    void play() {
        if (starting)
            return;
        if (gameRunning()) {
            overlay.say("The game is already running", "Close it first, or switch to it with Alt+Tab.");
            return;
        }
        starting = true;
        overlay.progress("Starting", "Checking mods and patches…", -1, null);
        new Thread(() -> {
            String error = null;
            try {
                content.mods.apply(text -> SwingUtilities.invokeLater(() -> overlay.progress("Starting", text, -1, null)));
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            String failure = error;
            SwingUtilities.invokeLater(() -> {
                starting = false;
                if (failure != null)
                    overlay.ask("The mods couldn't be prepared", failure,
                            new Overlay.Button("Play without them", this::playWithoutMods),
                            new Overlay.Button("Cancel", () -> { }));
                else if (!content.mods.problems.isEmpty())
                    overlay.ask("Some patches couldn't be applied", String.join("\n", content.mods.problems)
                                    + "\n\nThe rest are ready.",
                            new Overlay.Button("Play", () -> launch()), new Overlay.Button("Cancel", () -> { }));
                else
                    launch();
            });
        }, "Prepare").start();
    }

    private void playWithoutMods() {
        new File(Folders.USER, "cpkredir.ini").delete();
        ModManager.XEX_PATCHES.delete();
        launch();
    }

    /** Starts the game and closes the launcher. */
    void launch(String... arguments) {
        List<String> command = new java.util.ArrayList<>();
        command.add(new File(Folders.ROOT, EXE).getPath());
        command.addAll(List.of(arguments));
        try {
            Process process = new ProcessBuilder(command).directory(Folders.ROOT)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            overlay.progress("Starting", "The game is opening…", -1, null);
            Timer timer = new Timer(6000, e -> {
                if (process.isAlive() || process.exitValue() == 0)
                    System.exit(0);
                overlay.say("The game closed straight away", "There may be a reason in logs\\marathon.log. If you just "
                        + "added a mod, try turning it off.");
            });
            timer.setRepeats(false);
            timer.start();
        } catch (IOException e) {
            overlay.say("The game couldn't be started", String.valueOf(e.getMessage()));
        }
    }

    void openFolder(File folder) {
        try {
            Files.createDirectories(folder.toPath());
            Desktop.getDesktop().open(folder);
        } catch (IOException | RuntimeException e) {
            overlay.say("Couldn't open the folder", folder.getPath());
        }
    }

    void openWebPage(String address) {
        if (!address.startsWith("https://"))
            return;
        try {
            Desktop.getDesktop().browse(URI.create(address));
        } catch (IOException | RuntimeException e) {
            overlay.say("Couldn't open the browser", address);
        }
    }

    // ------------------------------------------------------------- the frame

    /** The page names down the left side. */
    private final class Rail extends JComponent {
        private static final int TOP = 186, STEP = 56;

        Rail() {
            setPreferredSize(new Dimension(210, 0));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseReleased(MouseEvent e) {
                    int index = (e.getY() - TOP) / STEP;
                    if (e.getY() >= TOP && index < NAMES.length)
                        open(index);
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            g.setColor(Ui.RAIL);
            g.fillRect(0, 0, getWidth(), getHeight());
            if (icon != null)
                g.drawImage(icon, (getWidth() - 96) / 2, 22, 96, 96, null);
            g.setColor(Ui.TEXT);
            g.setFont(Ui.font(Font.BOLD, 18));
            Ui.centred(g, "SONIC 06", 0, 124, getWidth(), 24);
            g.setColor(Ui.SOFT);
            g.setFont(Ui.font(Font.PLAIN, 12));
            Ui.centred(g, "Marathon Recompiled", 0, 146, getWidth(), 18);
            g.setFont(Ui.BOLD);
            for (int i = 0; i < NAMES.length; i++) {
                int y = TOP + i * STEP;
                if (i == current) {
                    g.setColor(Ui.CARD_FOCUS);
                    g.fillRoundRect(12, y, getWidth() - 24, STEP - 8, 14, 14);
                    g.setColor(Ui.GOLD);
                    g.fillRoundRect(12, y + 8, 5, STEP - 24, 5, 5);
                }
                g.setColor(i == current ? Color.WHITE : Ui.SOFT);
                g.drawString(NAMES[i], 30, y + 30);
            }
            g.dispose();
        }
    }

    /** What the controller's buttons do right now. */
    private final class Footer extends JComponent {
        Footer() {
            setPreferredSize(new Dimension(0, 44));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            g.setColor(Ui.RAIL);
            g.fillRect(0, 0, getWidth(), getHeight());
            Row row = page() == null ? null : page().focused();
            int x = 24;
            if (row != null && row.kind == Row.Kind.CHOICE)
                x = hint(g, x, "◄ ►", "Change", Ui.OFF);
            else if (row != null && row.action != null)
                x = hint(g, x, "A", row.kind == Row.Kind.TOGGLE ? "On / off" : "Select", new Color(0x3C9A3C));
            if (row != null && row.more != null)
                x = hint(g, x, "X", row.moreHint, new Color(0x2B6FD6));
            if (detailTitle != null || current != 0)
                x = hint(g, x, "B", "Back", new Color(0xC23B3B));
            x = hint(g, x, "LB", "", Ui.OFF) - 14;
            x = hint(g, x, "RB", "Page", Ui.OFF);
            hint(g, x, "Menu", "Play", Ui.OFF);
            g.dispose();
        }

        private int hint(Graphics2D g, int x, String key, String text, Color color) {
            g.setFont(Ui.font(Font.BOLD, 13));
            int width = Math.max(26, g.getFontMetrics().stringWidth(key) + 16);
            g.setColor(color);
            g.fillRoundRect(x, 9, width, 26, 26, 26);
            g.setColor(Color.WHITE);
            Ui.centred(g, key, x, 9, width, 26);
            g.setFont(Ui.SMALL);
            g.setColor(Ui.SOFT);
            g.drawString(text, x + width + 8, 27);
            return x + width + 8 + g.getFontMetrics().stringWidth(text) + 22;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Launcher().setVisible(true));
    }
}
