#!/usr/bin/env python3
"""The app's words on a tablet.

Some of Glass's strings say "this phone" or "your phone". On a tablet those read wrong, so each gets a tablet variant
in app/src/main/res/values-sw600dp/strings_tablet.xml, which Android picks on any screen whose shorter side is 600dp
or more. A key with no entry there reads the same everywhere.

The tablet words are made from the phone's words by the substitutions below, never typed by hand, so they can't drift:
run this after changing a string that mentions the phone. `--check` exits 1 when the file is out of date (the app's
TabletWordsTest holds the same rule). `--list` prints each pair.

Every tablet variant is a DRAFT for the author's word, like any changed string a user reads (docs/words/shortcuts.md).
"""
import pathlib, re, sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
VALUES = ROOT / "app/src/main/res/values"
OUT = ROOT / "app/src/main/res/values-sw600dp/strings_tablet.xml"

# keys left as they are on a tablet, each with why
KEEP = {
    "listen_card_story": "the Pilot's own story, about his phone",
    "declaration_hinge_drives": "the hinge: a folding phone only",
}

SUBS = [
    # "the same copy for every phone" means every user's device: "every Glass", as the board's words say elsewhere
    (r"\bevery phone\b", "every Glass"),
    (r"\b([Tt]he|[Yy]our|[Tt]his|[Aa]|[Ee]ach|[Oo]ther) phone\b", r"\1 tablet"),
]
TOUCH = re.compile(r"\bphone\b")
STRING = re.compile(r'<string name="([^"]+)">(.*?)</string>', re.S)


def words():
    out = {}
    for f in sorted(VALUES.glob("strings*.xml")):
        text = re.sub(r"<!--.*?-->", "", f.read_text(encoding="utf-8"), flags=re.S)
        for k, v in STRING.findall(text):
            out[k] = v
    return out


def tablet(v):
    for a, b in SUBS:
        v = re.sub(a, b, v)
    return v


def variants():
    return {k: (v, tablet(v)) for k, v in words().items() if k not in KEEP and TOUCH.search(v)}


def render(vs):
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             '<!-- Written by tools/tablet/words.py from the strings in values/: never edit by hand. The words on a screen',
             '     whose shorter side is 600dp or more, wherever the phone\'s words name the phone. Drafts for the author. -->',
             '<resources>']
    lines += [f'    <string name="{k}">{vs[k][1]}</string>' for k in sorted(vs)]
    lines += ['</resources>', '']
    return "\n".join(lines)


def main():
    vs = variants()
    out = render(vs)
    if "--check" in sys.argv:
        ok = OUT.exists() and OUT.read_text(encoding="utf-8") == out
        print("ok" if ok else "strings_tablet.xml is out of date: run python3 tools/tablet/words.py")
        sys.exit(0 if ok else 1)
    if "--list" in sys.argv:
        for k in sorted(vs):
            print(f"{k}\n  phone:  {vs[k][0]}\n  tablet: {vs[k][1]}\n")
        return
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(out, encoding="utf-8")
    print(f"{len(vs)} keys with tablet words -> {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
