> Data-generation reference inherited from the original RatsKey project. V2 uses the same catalog, but its picker UI is newly implemented and is not identical to the original.

# Offline Unicode picker

Open **Emoji → Unicode**. Tap a character to insert its exact scalar into the active editor. Hold a tile for its name, decimal value, block, general category, available Alt codes, LaTeX commands and name aliases. The first page opens on Mathematical Operators. **Alt codes** opens either code-page table directly. The browse dropdown also includes **All characters**, IBM CP437, Windows CP1252, 28 general categories and all 350 blocks containing assigned scalar values.

**Search Unicode** has its own query pad and accepts a hardware keyboard. Use **123** for backslash, plus, digits and braces. **Search** or Enter runs a global search. Switch pages or pick a filter to resume browsing.

| Enter | Result |
| --- | --- |
| `musical g clef` | Names, official aliases or block names containing all the words, case-insensitive |
| `U+1D11E` or `0x1D11E` | The single MUSICAL SYMBOL G CLEF scalar 𝄞 |
| `dec 119070` | The same character by its Unicode decimal number |
| `Alt+1` | ☺, the graphical IBM CP437 symbol at position 1 |
| `Alt+128` | Ç, the IBM CP437 position 128 |
| `Alt+0128` | €, the Windows CP1252 position 128 |
| `Alt+0169` | ©, the Windows CP1252 position 169 |
| `\alpha`, `\neq`, `\mathbb{R}` | α, ≠, ℝ from the case-sensitive command table |
| A single character | Its exact code-point entry |

Alt searches accept a byte value from 0 through 255. The leading zero selects CP1252. Positions 1–31 and 127 on the IBM page use the historic display glyphs. Windows code-page conventions vary by locale, application and numeric entry mode. The picker inserts Unicode text directly. Five undefined CP1252 bytes produce an empty result. An incomplete LaTeX command also searches command prefixes. The mapping covers individual symbols and selected mathematical alphabets.

## Coverage and storage

Unicode 18.0 data contributes 310,341 assigned scalar values. That includes 137,468 private-use positions and 65 controls. Each of the 481 official name aliases is indexed. There are 256 IBM entries, 251 Windows entries and 3,004 LaTeX codepoint/command pairs for 2,997 distinct case-sensitive commands. Exact code-point search also accepts reserved scalar values, identifies noncharacters and excludes UTF-16 surrogate halves. Private-use characters depend on the receiving app's font. Invisible characters and symbols for which no bundled or system glyph is available display their code point. The receiving app chooses how to render committed text.

The APK includes a 3,053,489-byte compressed SQLite catalog. The input method expands it to a 19,107,840-byte read-only database in its private cache on first use. Search runs on a worker. The grid recycles cells and pages results through an Android cursor. Search queries stay on the device.

## Rebuild

Use Python 3. Obtain the Unicode 18.0.0 files listed below and preserve the `extracted/` subdirectory. Provide the two LaTeX source tables as separate file arguments. The generator verifies all six input hashes and checks that every alias, Alt mapping and LaTeX mapping resolves to an assigned scalar. The app build uses the checked-in catalog.

```sh
python3 tools/unicode/generate.py path/to/ucd path/to/unicode-math-table.tex path/to/_mathtext_data.py
```

- Character assignments, blocks, aliases and derived names come from UnicodeData.txt, Blocks.txt, NameAliases.txt and extracted/DerivedName.txt. SHA-256 pins are in the generator. [Unicode 18.0.0 data](https://www.unicode.org/Public/18.0.0/ucd/)
- LaTeX commands derive from unicode-math 0.8r's symbol table and Matplotlib 3.11.2's mathtext mapping. The generator adds braced aliases for mathematical alphabets and stores distinct command/codepoint pairs. [unicode-math](https://ctan.org/pkg/unicode-math) · [Matplotlib](https://github.com/matplotlib/matplotlib/blob/v3.11.2/lib/matplotlib/_mathtext_data.py)
- The Alt-code tables use Python's CP437 and CP1252 codecs plus the explicitly listed 32 IBM low positions and position 127. [Microsoft code pages](https://learn.microsoft.com/en-us/windows/win32/intl/code-page-identifiers)
- Third-party notices accompany the binary catalog under `app/src/main/assets/unicode/`. Unicode-3.0 applies to Unicode data, LPPL-1.3c-or-later to the unicode-math material, and the Matplotlib license to its command data.
