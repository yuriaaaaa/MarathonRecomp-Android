#!/usr/bin/env python3
"""Lists the game's settings for the launcher, one per line:
section, name, type, default, title, description (tab-separated; the English text of config_locale.cpp).
Usage: settings_list.py <MarathonRecomp folder> <output.tsv>"""
import re
import sys

source, output = sys.argv[1:]
with open(f"{source}/user/config_def.h", encoding="utf-8") as f:
    definitions = f.read()
with open(f"{source}/locale/config_locale.cpp", encoding="utf-8") as f:
    locale = f.read()

text = {}
for name, body in re.findall(r"^CONFIG_DEFINE_LOCALE\((\w+)\)\s*\{(.*?)^\};", locale, re.S | re.M):
    english = re.search(r'ELanguage::English,\s*\{\s*"((?:[^"\\]|\\.)*)",\s*"((?:[^"\\]|\\.)*)"', body)
    if english:
        text[name] = [part.replace("\\n", " ").replace('\\"', '"') for part in english.groups()]

with open(output, "w", encoding="utf-8", newline="\n") as f:
    for section, kind, name, default in re.findall(
            r'^CONFIG_DEFINE\w*\("(\w+)", ([\w:]+), (\w+), ([^,]+), (?:true|false)\)', definitions, re.M):
        if section not in ("Bindings", "Update"):
            title, description = text.get(name, ["", ""])
            f.write("\t".join([section, name, kind, default, title, description]) + "\n")
