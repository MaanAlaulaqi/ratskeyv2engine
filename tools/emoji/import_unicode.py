"""Generate the picker catalog from Unicode 18.0 emoji-test.txt."""
import hashlib
import sys
from pathlib import Path

source = Path(sys.argv[1]).read_bytes()
if hashlib.sha256(source).hexdigest() != '8f3735cda1f92a779d78af67cf86066bb1f07143dc22f2ac29394d9bc57ab21a':
    raise SystemExit('Expected the pinned Unicode 18.0 emoji-test.txt')
groups = ['Smileys & Emotion', 'People & Body', 'heart', 'Animals & Nature',
          'Food & Drink', 'Activities', 'Travel & Places', 'Objects', 'Flags',
          'Symbols', 'Component']
catalog = {}
for line in source.decode('utf-8').splitlines():
    if line.startswith('# group: '):
        group = line.removeprefix('# group: ')
    elif line.startswith('# subgroup: '):
        subgroup = line.removeprefix('# subgroup: ')
    elif line and not line.startswith('#'):
        codes, metadata = line.split(';', 1)
        status, comment = metadata.split('#', 1)
        if status.strip() not in ('fully-qualified', 'component'):
            continue
        glyph, version, name = comment.strip().split(' ', 2)
        assert glyph == ''.join(chr(int(cp, 16)) for cp in codes.split())
        assert glyph not in catalog
        category = subgroup if subgroup == 'heart' else group
        catalog[glyph] = f'{groups.index(category)}\t{glyph}\t{name}\n'
assert len(catalog) == 3972
out = Path(__file__).resolve().parents[2] / 'app/src/main/assets/emoji/catalog.tsv'
out.write_text(''.join(catalog.values()), encoding='utf-8')
