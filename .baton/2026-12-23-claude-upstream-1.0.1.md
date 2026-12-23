# Baton: Android port moved to upstream v1.0.1+ (0.7.0)
From: claude · Date: 2026-12-23 · Repo commit: the merge of upstream `92474e6` on `claude/project-thread-p0oc5v`

**TL;DR:** 200 upstream commits are merged into the Android port and it builds. Next: David tests 0.7.0 on the S25.

## Goal
Bring the fixes from upstream `b43ce7f..92474e6` (v1.0.0, v1.0.1 and later) to the Android version.

## State of play (verified)
- `android/build.sh` builds the whole app. What changed on the Android side, and why: `docs/ANDROID_PORT.md`, section "0.7.0".
- `libmain.so` links with no undefined symbols and exports every native method the Java side declares.
- SDL3 host test of the virtual controller: Xbox 360 type, all 15 buttons, triggers and rumble work.
- FFmpeg host test with the Android options: `HD_SEGA.wmv` decodes completely, picture and 5.1 sound.

## Assumed / unverified
- Nothing has run on a phone yet: starting the game, movies, touch controls next to a real controller, mods, custom Turnip drivers and speed.
- Upstream now implements MSAA, and 4x is the default. If 0.7.0 is slower than 0.6.0, try Anti-Aliasing off first.

## Findings and dead ends
- The key that signed 0.6.0 is not in the project files, so 0.7.0 needs the old app uninstalled once. Game data, saves and mods in `Internal storage/MarathonRecomp` stay; imported GPU drivers have to be imported again.
- Resuming after switching apps was broken in 0.6.0. Upstream reworked resizing, so it is worth a retest.

## Next task for ChatGPT
none

## Open questions for David
none
