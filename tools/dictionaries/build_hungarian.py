#!/usr/bin/env python3
"""Generate the Hungarian ranked lexicon from Hermit Dave's CC BY-SA 4.0 data."""
import argparse
import hashlib
import re
import unicodedata
import urllib.request
from pathlib import Path

REVISION = "525f9b560de45753a5ea01069454e72e9aa541c6"
URL = f"https://raw.githubusercontent.com/hermitdave/FrequencyWords/{REVISION}/content/2018/hu/hu_50k.txt"
SHA256 = "b765780a1277c3b1e326205c972b1ea1631732ec54ab489d13d21618ceab4fec"
ALPHABET = re.compile(r"[a-záéíóöőúüű]+\Z")

def generate(data: bytes) -> list[str]:
    if hashlib.sha256(data).hexdigest() != SHA256:
        raise ValueError("Unexpected upstream input checksum")
    words = []
    seen = set()
    for line in data.decode("utf-8").splitlines():
        token, count = line.rsplit(" ", 1)
        int(count)  # verify source format
        word = unicodedata.normalize("NFC", token.lower())
        if ALPHABET.fullmatch(word) and word not in seen:
            words.append(word)
            seen.add(word)
    return words

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, help="Optional local copy of pinned file")
    parser.add_argument("--output", type=Path, default=Path("app/src/main/assets/dictionaries/hu_frequency.dic"))
    args = parser.parse_args()
    data = args.input.read_bytes() if args.input else urllib.request.urlopen(URL, timeout=30).read()
    words = generate(data)
    args.output.write_text("\n".join(words) + "\n", encoding="utf-8")
    print(f"{len(words)} entries written to {args.output}")

if __name__ == "__main__":
    main()
