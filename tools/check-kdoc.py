#!/usr/bin/env python3
"""Flags a KDoc block that belongs to nothing.

The shape this catches, three times over on one night:

    /** The library, or null when the file is there and cannot be read. */
    /**
     * The library format this build writes...
     */
    private const val VERSION = 1

    private fun readOrNull(...)

The doc for readOrNull ended up above a constant, so the function had no doc and the constant carried one written for
a function. Two shapes are flagged:

  stacked   a KDoc block immediately followed by another KDoc block
  orphan    a KDoc block whose own text names a function - `name(` on its first line, or `[name]` - immediately
            followed by a const/val declaration, with no function between

A doc on a val is fine and is not flagged: what makes this an orphan is the doc talking about a function while sitting
on a value.

Local check, like check-imports.py and check-refs.py. Not a CI gate.

Usage: tools/check-kdoc.py [paths...]        (default: app/src/main/java)
Exit code 1 when anything is flagged, 0 when clean.
"""
import re
import sys
from pathlib import Path

KDOC_START = re.compile(r"^\s*/\*\*")
KDOC_END = re.compile(r"\*/")
DECL = re.compile(r"^\s*(?:@\w+\s+)*(?:private\s+|internal\s+|public\s+|const\s+|lateinit\s+)*"
                  r"(?:const\s+)?(?:val|var)\s+(\w+)")
FUN = re.compile(r"^\s*(?:@\w+\s+)*(?:private\s+|internal\s+|public\s+|suspend\s+|inline\s+|operator\s+)*"
                 r"fun\s+(?:<[^>]+>\s*)?(\w+)")
NAMES_A_FUNCTION = re.compile(r"\b(\w+)\s*\(|\B\[(\w+)\]")


def scan(path: Path):
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except (OSError, UnicodeDecodeError):
        return []
    out = []
    i = 0
    while i < len(lines):
        if not KDOC_START.match(lines[i]):
            i += 1
            continue
        start = i
        while i < len(lines) and not KDOC_END.search(lines[i]):
            i += 1
        end = i  # last line of the block
        doc = lines[start:end + 1]
        # first line of the block that carries words
        first = ""
        for line in doc:
            text = line.strip().lstrip("/*").strip()
            if text and not text.startswith("*"):
                first = text
                break
        if not first:
            for line in doc[1:]:
                text = line.strip().lstrip("*").strip()
                if text:
                    first = text
                    break
        j = end + 1
        while j < len(lines) and not lines[j].strip():
            j += 1
        if j >= len(lines):
            i = end + 1
            continue
        if KDOC_START.match(lines[j]):
            # Only when the second block ends on a value: a doc on a class followed by a doc on its first member is
            # normal Kotlin, and flagging it would bury the real cases.
            k = j
            while k < len(lines) and not KDOC_END.search(lines[k]):
                k += 1
            m = k + 1
            while m < len(lines) and not lines[m].strip():
                m += 1
            if m < len(lines) and DECL.match(lines[m]):
                out.append((start + 1, "stacked", "followed by another KDoc block on a value"))
        else:
            decl = DECL.match(lines[j])
            fun = FUN.match(lines[j])
            if decl and not fun and NAMES_A_FUNCTION.search(first):
                out.append((start + 1, "orphan",
                            "doc names a function but sits on %s" % decl.group(1)))
        i = end + 1
    return out


def main(argv):
    roots = [Path(a) for a in argv[1:]] or [Path("app/src/main/java")]
    total = 0
    for root in roots:
        files = [root] if root.is_file() else sorted(root.rglob("*.kt"))
        for path in files:
            for line, kind, why in scan(path):
                total += 1
                print("%s:%d: %s — %s" % (path, line, kind, why))
    print("check-kdoc: %d" % total)
    return 1 if total else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
