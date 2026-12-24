#!/usr/bin/env python3
"""Builds app/src/main/assets/dictionaries/english.txt, the word list behind "Buzz on typos".

Usage: build_english.py SCOWL_DIR OUTPUT
SCOWL_DIR holds SCOWL's "final" word lists. On Debian and Ubuntu, the "scowl" package installs them
in /usr/share/dict/scowl.

Size 60 is SCOWL's recommendation for spell checking. Larger sizes add rare words that are mostly
seen as typos of common ones ("alow", "abl"). All spellings of English are included.
"""
import sys
from pathlib import Path

MAX_SIZE = 60
# Names are only looked up when they are written with a capital, so there is little harm in rare ones.
MAX_NAME_SIZE = 70
REGIONS = ("english", "american", "british", "british_z", "canadian", "australian")
CATEGORIES = ("words", "contractions", "upper", "proper-names", "abbreviations")
# The only two-letter words that count. SCOWL also has "ti", "nd" and "ho", which are mostly typos.
TWO_LETTER_WORDS = set("ad am an as at be by do go ha he hi id if in is it me my no of oh on or ox "
                       "pi so to up us we ye".split())


def read(path):
    """The words of a file, separated by white space. # starts a comment."""
    lines = path.read_text(encoding="utf-8").splitlines()
    return [word for line in lines for word in line.split("#")[0].split()]


def entry(word, category):
    """How a word is stored, or None to leave it out. A lower-case entry matches any case."""
    if len(word) > 1 and word.isupper():
        return None  # the app never checks words in capitals
    if category == "abbreviations" and len(word) < 4 and word.islower():
        return None  # the useful ones are in english-extra.txt
    if category == "contractions" or category == "upper" and len(word) >= 4:
        return word.lower()  # "monday" and "i'm" are not typos
    if len(word) == 2 and word.islower() and word not in TWO_LETTER_WORDS:
        return None
    return word  # names only match with their capital, so that they can't hide a typo


def main(scowl_dir, output):
    words = set()
    for region in REGIONS:
        for category in CATEGORIES:
            max_size = MAX_NAME_SIZE if category == "proper-names" else MAX_SIZE
            for path in Path(scowl_dir).glob(f"{region}-{category}.*"):
                if int(path.suffix[1:]) <= max_size:
                    words.update(entry(word, category) for word in read(path))
    words.discard(None)

    here = Path(__file__).parent
    words.update(read(here / "english-extra.txt"))
    words.difference_update(read(here / "english-excluded.txt"))
    # The app strips a possessive 's itself. Single letters are never checked.
    words = {w for w in words if len(w) > 1 and not w.endswith("'s")}

    # The app does a binary search over the UTF-8 bytes, so sort by them
    data = b"\n".join(sorted(w.encode("utf-8") for w in words)) + b"\n"
    Path(output).write_bytes(data)
    print(f"{len(words)} words, {len(data)} bytes")


if __name__ == "__main__":
    main(*sys.argv[1:])
