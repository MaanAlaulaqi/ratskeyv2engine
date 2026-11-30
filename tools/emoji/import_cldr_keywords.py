#!/usr/bin/env python3
"""Generate exact-sequence English emoji keywords from pinned CLDR 49 annotations."""
import argparse
import hashlib
from pathlib import Path
import xml.etree.ElementTree as ET

PINS = ('14d0e9bb5003c085250df4ac7bd7ba1e26d92e74174d7a3a2f42dc16e07fb155',
        'a4a6c1a4c341d94179cb116623c5f44c47400a5bc55da483423ef7430ecf622e')
ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'app/src/main/assets/emoji'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('annotations', type=Path)
    parser.add_argument('derived', type=Path)
    args = parser.parse_args()
    keywords = {}
    for path, pin in zip((args.annotations, args.derived), PINS):
        raw = path.read_bytes()
        if hashlib.sha256(raw).hexdigest() != pin:
            raise ValueError(f'Unexpected CLDR annotation hash: {path}')
        for row in ET.fromstring(raw).iter('annotation'):
            value = row.attrib['cp']
            text = row.text or ''
            if text and text != '↑↑↑':
                keywords.setdefault(value, set()).update(k.strip() for k in text.split('|') if k.strip())
    entries = []
    for line in (ASSETS / 'catalog.tsv').read_text(encoding='utf-8').splitlines():
        _, value, _ = line.split('\t', 2)
        terms = keywords.get(value.replace('\ufe0f', ''), set())
        if terms:
            entries.append(value + '\t' + ' | '.join(sorted(terms)))
    (ASSETS / 'keywords.tsv').write_text('\n'.join(entries) + '\n', encoding='utf-8')
    print(f'Generated {len(entries)} emoji keyword entries')


if __name__ == '__main__':
    main()
