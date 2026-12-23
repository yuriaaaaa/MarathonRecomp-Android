#!/usr/bin/env bash
# Builds the launcher: launcher.jar, a trimmed Java runtime for Windows, launcher_native.dll and
# "Sonic 06 Launcher.exe". Needs JDK 21 (javac, jar, jlink), mingw-w64, python3, curl and unzip.
# Usage: windows/launcher/build.sh <output folder>
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; ROOT="$(cd "$HERE/../.." && pwd)"
OUT="$(mkdir -p "$1" && cd "$1" && pwd)"; W="$ROOT/windows/build/launcher"
SHARED="$ROOT/android/android-app/app/src/main/java/com/marathonrecomp/android"
JSON=20250517; JSON_SHA1=d67181bbd819ccceb929b580a4e2fcb0c8b17cd8
# The Mod Manager patches and the Lua decompiler are the ones android/build.sh uses.
PATCHES="$ROOT/android/build/src/patches"; UNLUB="$ROOT/android/android-app/app/libs/unlub.jar"
for f in "$PATCHES" "$UNLUB"; do [ -e "$f" ] || { echo "$f is missing: run android/build.sh --skip-game first" >&2; exit 1; }; done
mkdir -p "$W"

if [ ! -f "$W/json.jar" ]; then
    curl -fsSL --retry 8 --retry-all-errors --retry-delay 8 -o "$W/json.part" "https://repo1.maven.org/maven2/org/json/json/$JSON/json-$JSON.jar"
    echo "$JSON_SHA1  $W/json.part" | sha1sum -c - > /dev/null
    mv "$W/json.part" "$W/json.jar"
fi

echo "== launcher.jar =="
rm -rf "$W/classes"; mkdir -p "$W/classes/patches"
SOURCES=("$HERE"/src/com/marathonrecomp/android/*.java)
for name in AssetPackage GameBanana GameConfig ModInstaller ModManager PatchEngine PatchLibrary U8Archive; do SOURCES+=("$SHARED/$name.java"); done
javac -nowarn --release 21 -encoding UTF-8 -cp "$W/json.jar:$UNLUB" -d "$W/classes" "${SOURCES[@]}"
(cd "$W/classes" && jar xf "$W/json.jar" && jar xf "$UNLUB" && rm -rf META-INF)
cp "$PATCHES"/*.mlua "$W/classes/patches/"
(cd "$W/classes/patches" && ls *.mlua > list.txt)
cp "$ROOT/MarathonRecompResources/images/game_icon.png" "$W/classes/icon.png"
python3 "$HERE/settings_list.py" "$ROOT/MarathonRecomp" "$W/classes/settings.tsv"
mkdir -p "$OUT/launcher"
jar --create --file "$OUT/launcher/launcher.jar" --main-class com.marathonrecomp.android.Launcher -C "$W/classes" .

if [ "${JAR_ONLY:-0}" = 1 ]; then exit 0; fi

echo "== Java runtime for Windows =="
if [ ! -d "$W/jdk" ]; then
    # Eclipse Temurin, checked against the checksum Adoptium publishes.
    curl -fsSL "https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=x64&image_type=jdk&os=windows&vendor=eclipse" -o "$W/jdk.json"
    read -r LINK SHA < <(python3 -c "import json,sys; p=json.load(open(sys.argv[1]))[0]['binary']['package']; print(p['link'], p['checksum'])" "$W/jdk.json")
    [ -f "$W/jdk.zip" ] || curl -fsSL -o "$W/jdk.zip" "$LINK"
    echo "$SHA  $W/jdk.zip" | sha256sum -c - > /dev/null
    mkdir -p "$W/jdk.part" && unzip -q -o "$W/jdk.zip" -d "$W/jdk.part" && mv "$W/jdk.part" "$W/jdk"
fi
rm -rf "$OUT/launcher/runtime"
jlink --module-path "$W"/jdk/*/jmods --add-modules java.desktop,jdk.crypto.ec,jdk.crypto.mscapi \
    --strip-java-debug-attributes --no-header-files --no-man-pages --compress zip-6 --output "$OUT/launcher/runtime"

echo "== launcher exe =="
x86_64-w64-mingw32-gcc -O2 -s -shared -static -o "$OUT/launcher/launcher_native.dll" "$HERE/native/launcher_native.c" \
    -I "$W"/jdk/*/include -I "$W"/jdk/*/include/win32 -lxinput
echo '1 ICON "'"$ROOT/MarathonRecompResources/images/game_icon.ico"'"' > "$W/launcher.rc"
x86_64-w64-mingw32-windres "$W/launcher.rc" -O coff -o "$W/launcher.res"
x86_64-w64-mingw32-gcc -O2 -s -municode -mwindows -static -o "$OUT/Sonic 06 Launcher.exe" "$HERE/native/launcher.c" "$W/launcher.res"
du -sh "$OUT/launcher"
