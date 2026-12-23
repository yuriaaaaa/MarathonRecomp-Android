package com.marathonrecomp.android;

import java.io.File;

/** Windows version of the Android app's class of the same name: everything is in the game's own folder. */
final class Folders {
    static final File ROOT = new File(System.getProperty("marathon.root", ".")).getAbsoluteFile();
    /** config.toml, save and cpkredir.ini: portable.txt keeps them next to the game. */
    static final File USER = ROOT;
    static final String USER_AGENT = "MarathonRecompLauncher/0.1 (+launcher mod browser)";
    static final String NO_ACCESS = "Can't write to the mods folder. Is another program using it?";
    static final String CPKREDIR_EXTRA = "";

    private Folders() {
    }
}
