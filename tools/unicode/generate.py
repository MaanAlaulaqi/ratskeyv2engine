"""Build the offline Unicode 18 character, Alt-code and LaTeX catalog."""
import argparse
import ast
from collections import defaultdict
import gzip
import hashlib
from pathlib import Path
import re
import sqlite3
import tempfile

HASHES = {
    'UnicodeData.txt': '0736451de439ae7baf1425136617da495e09ee5afbe6e394374db7009ea08950',
    'Blocks.txt': 'a58f8d322f3c5e254f9f97b1cbf76a454a7e02de6ac35619a5e4f27aaabfd553',
    'NameAliases.txt': '3d5cf5e468901b080cd99adf2230061b748083705fe633db43ac8b73ec7a13da',
    'extracted/DerivedName.txt': 'ac6cf808ea4ee29323031d5ba9449de13da51398a3f5ce401546d8fceb976df7',
    'unicode-math-table.tex': '3976ff8f39c84b61055b1cb6851a1b2cfdefa918a2a642c954e6ceafdca7277e',
    '_mathtext_data.py': '90d4cad58ce1f1b2682ea785103ad5a86e2a34396d02aab386a0ccf193910b6c'
}
ROOT = Path(__file__).resolve().parents[2]
arg = argparse.ArgumentParser(description=__doc__)
arg.add_argument('ucd', type=Path)
arg.add_argument('unicode_math', type=Path)
arg.add_argument('mathtext', type=Path)
args = arg.parse_args()
for name, digest in HASHES.items():
    source = {'unicode-math-table.tex': args.unicode_math, '_mathtext_data.py': args.mathtext}.get(name, args.ucd / name)
    if hashlib.sha256(source.read_bytes()).hexdigest() != digest:
        raise SystemExit('Unexpected version: ' + str(source))


def rows(path):
    for line in (args.ucd / path).read_text().splitlines():
        line = line.split('#')[0].strip()
        if line:
            yield [col.strip() for col in line.split(';')]


def span(field):
    ends = field.split('..')
    return range(int(ends[0], 16), int(ends[-1], 16) + 1)


blocks = {}
block_ids = {}
for text, label in rows('Blocks.txt'):
    idx = len(block_ids)
    block_ids[idx] = label
    blocks.update(dict.fromkeys(span(text), idx))

names = {cp: label.replace('*', f'{cp:04X}') for text, label in rows('extracted/DerivedName.txt') for cp in span(text)}
aliases = defaultdict(list)
for text, alias, kind in rows('NameAliases.txt'):
    aliases[int(text, 16)].append((alias, kind))

characters = []
start = None
for cols in rows('UnicodeData.txt'):
    cp, title, gc = int(cols[0], 16), cols[1], cols[2]
    if title.endswith(', First>'):
        start = cp
        continue
    if title.endswith(', Last>'):
        assert start is not None
    else:
        assert start is None
        start = cp
    if gc != 'Cs':  # UTF-16 surrogates are never independent Unicode scalar values.
        for point in range(start, cp + 1):
            official = names.get(point)
            if not official:
                official = next((a for a, k in aliases[point] if k == 'control'), None)
            if not official:
                official = {'Cc': 'CONTROL', 'Co': 'PRIVATE USE CHARACTER'}[gc]
            characters.append((point, official, gc, blocks[point]))
    start = None
assert start is None

# OEM positions 1..31 and 127 refer to IBM display glyphs in graphical Alt notation.
oem_low = '\x00☺☻♥♦♣♠•◘○◙♂♀♪♫☼►◄↕‼¶§▬↨↑↓→←∟↔▲▼'
assert len(oem_low) == 32
alt = []
for n in range(256):
    oem = oem_low[n] if n < 32 else ('⌂' if n == 127 else bytes([n]).decode('cp437'))
    alt.append(('oem', n, ord(oem)))
    try:
        alt.append(('win', n, ord(bytes([n]).decode('cp1252'))))
    except UnicodeDecodeError:
        pass

latex = set()
for hex_cp, word in re.findall(r'\\UnicodeMathSymbol\{"([0-9A-Fa-f]+)\}\{\\(\S+?)\s*\}', args.unicode_math.read_text()):
    cp = int(hex_cp, 16)
    latex.add(('\\' + word, cp))
    for short, command in [('Bbb', 'mathbb'), ('mscr', 'mathcal'), ('mfrak', 'mathfrak'), ('mbf', 'mathbf'),
                           ('mit', 'mathit'), ('mtt', 'mathtt'), ('msans', 'mathsf')]:
        if re.fullmatch(short + '[A-Za-z0-9]', word):
            latex.add(('\\' + command + '{' + word[-1] + '}', cp))
for item in ast.parse(args.mathtext.read_text()).body:
    if isinstance(item, ast.AnnAssign) and isinstance(item.target, ast.Name) and item.target.id == 'tex2uni':
        for word, cp in ast.literal_eval(item.value).items():
            latex.add(('\\' + word, cp))
assert ('\\alpha', 0x3b1) in latex and ('\\mathbb{R}', 0x211D) in latex

with tempfile.TemporaryDirectory() as tmp:
    dbfile = Path(tmp) / 'catalog.db'
    with sqlite3.connect(dbfile) as db:
        db.executescript('''
            CREATE TABLE chars (cp INTEGER PRIMARY KEY, name TEXT NOT NULL, cat TEXT NOT NULL, block INTEGER NOT NULL);
            CREATE TABLE blocks (id INTEGER PRIMARY KEY, name TEXT NOT NULL);
            CREATE TABLE alias (name TEXT NOT NULL, cp INTEGER NOT NULL);
            CREATE TABLE alt (page TEXT NOT NULL, num INTEGER NOT NULL, cp INTEGER NOT NULL, PRIMARY KEY(page,num));
            CREATE TABLE tex (cmd TEXT NOT NULL, cp INTEGER NOT NULL, PRIMARY KEY(cmd,cp));
        ''')
        db.executemany('INSERT INTO chars VALUES (?,?,?,?)', characters)
        db.executemany('INSERT INTO blocks VALUES (?,?)', block_ids.items())
        db.executemany('INSERT INTO alias VALUES (?,?)', ((a, p) for p, items in aliases.items() for a, _ in items))
        db.executemany('INSERT INTO alt VALUES (?,?,?)', alt)
        db.executemany('INSERT INTO tex VALUES (?,?)', sorted(latex))
        db.executescript('CREATE INDEX in_block ON chars(block); CREATE INDEX in_cat ON chars(cat);'
                         'CREATE INDEX tex_cp ON tex(cp); CREATE INDEX alias_cp ON alias(cp); CREATE INDEX alt_cp ON alt(cp);')
        for table in ('alt', 'tex', 'alias'):
            assert not db.execute(f'SELECT cp FROM {table} EXCEPT SELECT cp FROM chars LIMIT 1').fetchall(), table
        assert db.execute('pragma integrity_check').fetchone() == ('ok',)
    byte_data = dbfile.read_bytes()
target = ROOT / 'app/src/main/assets/unicode'
target.mkdir(parents=True, exist_ok=True)
(target / 'catalog.kuc').write_bytes(gzip.compress(byte_data, compresslevel=9, mtime=0))
(target / 'revision.txt').write_text(hashlib.sha256(byte_data).hexdigest() + '\n')
print('characters', len(characters), 'blocks with scalars', len({i[3] for i in characters}), 'aliases',
      sum(map(len, aliases.values())), 'Alt mappings', len(alt), 'LaTeX mappings', len(latex),
      'uncompressed', len(byte_data), 'packed', (target / 'catalog.kuc').stat().st_size)
