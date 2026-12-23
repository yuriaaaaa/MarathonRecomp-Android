#!/usr/bin/env python3
"""The C++/WinRT headers in the SDK's NuGet package have lower-case names, but include each other
as <winrt/Windows.Foundation.h>: link every spelling that is used. Usage: cppwinrt_case.py <folder with winrt/>"""
import os
import re
import sys

root = sys.argv[1]
used = {"winrt/Windows.Media.Control.h", "winrt/Windows.Foundation.h", "winrt/Windows.Foundation.Collections.h"}
for folder, _, files in os.walk(os.path.join(root, "winrt")):
    for name in files:
        with open(os.path.join(folder, name), encoding="utf-8", errors="ignore") as f:
            used.update(re.findall(r'#include\s*[<"](winrt/[^>"]+)[>"]', f.read()))
            f.seek(0)
            used.update("winrt/" + x for x in re.findall(r'#include\s*"((?:impl/)?Windows[^>"]+)"', f.read()))
links = 0
for path in used:
    folder, name = os.path.split(os.path.join(root, path))
    if not os.path.lexists(os.path.join(folder, name)) and os.path.isfile(os.path.join(folder, name.lower())):
        os.symlink(name.lower(), os.path.join(folder, name))
        links += 1
print(links, "links")
