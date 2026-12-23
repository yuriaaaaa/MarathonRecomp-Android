#!/usr/bin/env python3
"""Gives the DXIL libraries in shader_cache.cpp the version string of the Windows dxcompiler.dll.

The game links these libraries at run time with a small one that dxcompiler.dll compiles, and the
linker refuses libraries whose compiler version strings differ. The Linux and Windows compilers in
dxc-bin are the same commit, but their builds are labelled differently ("1.8.0.4662" and
"1.8.2407.7"). Without this, every shader fails to link and the game crashes at the start.

The linker writes and signs a new shader, so the hash of the library itself doesn't matter.

Usage: dxil_version.py <shader_cache.cpp> <dxcompiler.dll>
"""
import functools
import re
import struct
import sys

import zstandard

cache_path, dll_path = sys.argv[1:]
source = open(cache_path).read()
dll = open(dll_path, "rb").read()


@functools.cache
def dll_version(commit):
    """The DLL's own version string: "1.8.2407.7 (416fab6b5)" in its version resource."""
    at = dll.find(f" ({commit.decode()}".encode("utf-16-le"))
    found = re.search(rb"(?:[0-9.]\x00){5,30}$", dll[at - 60:at]) if at > 0 else None
    if not found:
        sys.exit(f"{dll_path} isn't built from the commit of the shader compiler ({commit.decode()})")
    return found[0].decode("utf-16-le").encode()


match = re.search(r"g_compressedDxilCache\[\] = \{([^}]*)\}", source)
data = bytearray(zstandard.ZstdDecompressor().decompressobj().decompress(bytes(int(x) for x in match[1].split(",") if x.strip())))

changed = total = 0
entries = re.findall(r'\{ 0x[0-9A-F]+, (\d+), (\d+), \d+, \d+, \d+, \d+, \d+, "', source)
for offset, size in ((int(o), int(s)) for o, s in entries):
    assert data[offset:offset + 4] == b"DXBC"
    parts = struct.unpack_from("<I", data, offset + 28)[0]
    for i in range(parts):
        part = offset + struct.unpack_from("<I", data, offset + 32 + 4 * i)[0]
        if data[part:part + 4] != b"VERS":
            continue
        # DxilCompilerVersion: major, minor (u16), flags, commit count, string size (u32), then
        # the commit hash and the version string, both ending in a zero.
        strings_size = struct.unpack_from("<I", data, part + 8 + 12)[0]
        start = part + 8 + 16
        commit, version = bytes(data[start:start + strings_size]).split(b"\0")[:2]
        wanted = dll_version(commit)
        if len(wanted) != len(version):
            sys.exit(f"can't replace version {version.decode()} with {wanted.decode()}: different lengths")
        at = start + len(commit) + 1
        total += 1
        changed += version != wanted
        data[at:at + len(wanted)] = wanted

assert total == len(entries), f"{len(entries) - total} shaders have no version part"
packed = zstandard.ZstdCompressor(level=19).compress(bytes(data))
if not changed:
    print("shader versions already match")
    sys.exit()
source = source[:match.start(1)] + ",".join(map(str, packed)) + "," + source[match.end(1):]
source = re.sub(r"(g_dxilCacheCompressedSize = )\d+", rf"\g<1>{len(packed)}", source)
open(cache_path, "w").write(source)
print(f"{changed} of {total} shaders relabelled")
