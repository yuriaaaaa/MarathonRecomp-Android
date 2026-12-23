package com.marathonrecomp.android;

import java.io.File;

/** Where this platform keeps things (the Windows launcher has its own version of this class). */
final class Folders {
    static final File ROOT = LauncherActivity.ROOT;
    /** config.toml, saves and the mod loader's cpkredir.ini. */
    static final File USER = new File(ROOT, "user");
    static final String USER_AGENT = "MarathonRecompAndroid/0.7 (+launcher mod browser)";
    static final String NO_ACCESS = "Can't write to MarathonRecomp/mods. Allow file access in the launcher.";
    /** Extra lines for cpkredir.ini. */
    static final String CPKREDIR_EXTRA = "LogType=\"console\"\n";

    private Folders() {
    }
}
