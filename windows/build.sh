#!/usr/bin/env bash
# Builds Marathon Recompiled for Windows x64, with the launcher, on Linux.
#
# The game itself is not part of this repository. The build reads default.xex, shader.arc and
# shader_lt.arc of your own copy of Sonic the Hedgehog (2006) for Xbox 360 from
# MarathonRecompLib/private/ and generates the recompiled code locally. See windows/README.md.
#
# Usage: windows/build.sh [output folder]      (default: windows/out)
# Environment: XWIN  folder for the Windows SDK and C runtime (default: windows/build/xwin)
#              JOBS  parallel jobs (default: nproc)
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; ROOT="$(cd "$HERE/.." && pwd)"
W="$HERE/build"; OUT="${1:-$HERE/out}"; JOBS="${JOBS:-$(nproc)}"
export XWIN="${XWIN:-$W/xwin}" VCPKG_ROOT="$ROOT/thirdparty/vcpkg"
PRIVATE="$ROOT/MarathonRecompLib/private"
CPPWINRT_SDK=10.0.26100.4654

log() { printf '\n==> %s\n' "$*"; }
die() { printf 'error: %s\n' "$*" >&2; exit 1; }
for tool in cmake ninja clang-cl-19 lld-link-19 llvm-rc-19 llvm-mt-19 python3 curl unzip; do
    command -v "$tool" > /dev/null || die "$tool is required (see windows/README.md)"
done
for f in default.xex shader.arc shader_lt.arc; do [ -f "$PRIVATE/$f" ] || die "MarathonRecompLib/private/$f is missing"; done
mkdir -p "$W" "$OUT"

if [ ! -d "$XWIN/sdk/include/cppwinrt/winrt" ]; then
    log "Windows SDK and C runtime (xwin; this accepts Microsoft's licence for them)"
    command -v xwin > /dev/null || die "xwin is required: cargo install xwin"
    [ -d "$XWIN/crt/include" ] || xwin --accept-license splat --output "$XWIN"
    lib="$XWIN/sdk/lib/um/x86_64"
    [ -e "$lib/Shcore.lib" ] || ln -s shcore.lib "$lib/Shcore.lib"
    [ -e "$lib/Synchronization.lib" ] || ln -s synchronization.lib "$lib/Synchronization.lib"
    # xwin leaves out the C++/WinRT headers, so they come from Microsoft's NuGet package.
    curl -fsSL --retry 5 -o "$W/sdk.nupkg" "https://www.nuget.org/api/v2/package/Microsoft.Windows.SDK.CPP/$CPPWINRT_SDK"
    rm -rf "$W/sdk" && mkdir "$W/sdk"
    unzip -q "$W/sdk.nupkg" 'c/Include/*/cppwinrt/winrt/*' -d "$W/sdk"
    mkdir -p "$XWIN/sdk/include/cppwinrt"
    cp -r "$W"/sdk/c/Include/*/cppwinrt/winrt "$XWIN/sdk/include/cppwinrt/"
    python3 "$HERE/cppwinrt_case.py" "$XWIN/sdk/include/cppwinrt/winrt"
    python3 "$HERE/xwin_casefix.py" "$ROOT/MarathonRecomp" "$ROOT/thirdparty/plume"
    rm -rf "$W/sdk" "$W/sdk.nupkg"
fi

log "Libraries (vcpkg)"
[ -x "$VCPKG_ROOT/vcpkg" ] || "$VCPKG_ROOT/bootstrap-vcpkg.sh" -disableMetrics
"$VCPKG_ROOT/vcpkg" install --classic freetype curl directx-headers directx12-agility \
    --triplet x64-windows-xwin --overlay-triplets="$HERE/triplets" --x-install-root="$W/vcpkg"

log "Host tools"
cmake -S "$ROOT/android/host" -B "$W/host" -G Ninja -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_C_COMPILER=clang -DCMAKE_CXX_COMPILER=clang++ -DCMAKE_CXX_FLAGS=-DXENOS_RECOMP_DXIL \
    -DMARATHON_RECOMP_OPTIMIZE_TOOLS=OFF -DMARATHON_ANDROID_GENERATED="$W/generated"
ninja -C "$W/host" -j "$JOBS" XenonRecomp XenosRecomp u8extract xexshaderextract file_to_c
host_tool() { find "$W/host/tools" -name "$1" -type f -perm -u+x | head -1; }

log "Game code and shaders"
if [ ! -f "$W/generated/ppc/ppc_func_mapping.cpp" ]; then
    "$(host_tool XenonRecomp)" "$W/host/Marathon.toml" "$ROOT/tools/XenonRecomp/XenonUtils/ppc_context.h"
fi
if [ ! -f "$W/generated/shader/shader_cache.cpp" ]; then
    rm -rf "$W/shaders"; mkdir -p "$W/shaders/xex"
    "$(host_tool u8extract)" "$PRIVATE/shader.arc" "$W/shaders" > /dev/null
    "$(host_tool u8extract)" "$PRIVATE/shader_lt.arc" "$W/shaders" > /dev/null
    "$(host_tool xexshaderextract)" "$PRIVATE/default.xex" "$W/shaders/xex" > /dev/null
    LD_LIBRARY_PATH="$ROOT/tools/XenosRecomp/thirdparty/dxc-bin/lib/x64" "$(host_tool XenosRecomp)" \
        "$W/shaders" "$W/generated/shader/shader_cache.cpp" "$ROOT/tools/XenosRecomp/XenosRecomp/shader_common.h"
fi
python3 "$HERE/dxil_version.py" "$W/generated/shader/shader_cache.cpp" "$ROOT/tools/XenosRecomp/thirdparty/dxc-bin/bin/x64/dxcompiler.dll"

log "Marathon Recompiled"
cmake -S "$ROOT" -B "$W/game" -G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_INTERPROCEDURAL_OPTIMIZATION=ON \
    -DCMAKE_TOOLCHAIN_FILE="$VCPKG_ROOT/scripts/buildsystems/vcpkg.cmake" \
    -DVCPKG_CHAINLOAD_TOOLCHAIN_FILE="$HERE/clang-cl-xwin.cmake" \
    -DVCPKG_TARGET_TRIPLET=x64-windows-xwin -DVCPKG_OVERLAY_TRIPLETS="$HERE/triplets" \
    -DVCPKG_MANIFEST_MODE=OFF -DVCPKG_INSTALLED_DIR="$W/vcpkg" -DVCPKG_APPLOCAL_DEPS=OFF \
    -DMARATHON_RECOMP_OPTIMIZE_TOOLS=OFF -DMARATHON_ANDROID_GENERATED="$W/generated" \
    -DMARATHON_HOST_FILE_TO_C="$(host_tool file_to_c)"
ninja -C "$W/game" -j "$JOBS" MarathonRecomp

log "Launcher"
"$HERE/launcher/build.sh" "$OUT"

for f in MarathonRecomp.exe D3D12 dxcompiler.dll dxil.dll; do cp -r "$W/game/MarathonRecomp/$f" "$OUT/"; done
log "Done: $OUT"
