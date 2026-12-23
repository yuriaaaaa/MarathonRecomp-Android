# Marathon Recompiled for Windows, with the launcher

`windows/build.sh` builds the Windows version of this repository on Linux, together with
**Sonic 06 Launcher.exe**, a Windows version of the Android port's launcher. It was made for
handhelds such as the ROG Ally X, so everything works with the controller, touch or a mouse.

## The launcher

- **Play** starts the game with the mods, codes and patches you chose.
- **Mods** turns mods on and off, moves them (the higher one wins) and removes them.
- **Get mods** browses and searches GameBanana, and downloads and installs mods.
- **Settings** has picture presets and the game's own settings (`config.toml`).
- **Codes & patches** has the camera tweaks, the built-in codes and the Sonic '06 Mod Manager patches.

The installed game files are never changed: patched and merged files go to `mods/.marathon`.
The launcher stores its choices in `mods/mods.txt` and writes `cpkredir.ini` and
`mods/.marathon/ModsDB.ini` for the game's mod loader when you press Play.

Put the output next to an installed game: the folder with `game\` and `portable.txt`. The game
writes `logs\marathon.log` (and keeps the previous one).

## Building

You need your own copy of the game: put `default.xex`, `shader.arc` and `shader_lt.arc` in
`MarathonRecompLib/private/`. Don't publish the result, because it contains recompiled game code.

Ubuntu packages: `clang-19 lld-19 llvm-19 clang cmake ninja-build mingw-w64 openjdk-21-jdk python3
python3-zstandard curl unzip zip`. Also `cargo install xwin`, which downloads Microsoft's Windows SDK and C runtime.
Then:

    git submodule update --init --recursive
    android/build.sh --skip-game     # once: fetches the bundled patch list and the Lua decompiler
    windows/build.sh                 # output in windows/out

The launcher shares its mod, patch and GameBanana code with the Android app
(`android/android-app/.../com/marathonrecomp/android`). `Folders.java` is the only shared class
with a separate Windows version.
