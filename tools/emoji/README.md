> Data-generation reference inherited from the original RatsKey project. V2 uses the same catalog, but its picker UI is newly implemented and is not identical to the original.

# Emoji catalog

The offline picker includes all 3,963 fully qualified emoji sequences in Unicode Emoji 18.0 and its nine standalone skin-tone and hair components. Each tile inserts the listed sequence verbatim. Category and All views share the same data. The receiving app controls how the inserted sequence is displayed.

To regenerate the catalog, download the [pinned Unicode data](https://www.unicode.org/Public/18.0.0/emoji/emoji-test.txt), then run `python3 tools/emoji/import_unicode.py path/to/emoji-test.txt` from the project root. The importer checks the upstream file hash.

The picker bundles the [Noto Color Emoji font at commit 99701e0](https://github.com/googlefonts/noto-emoji/blob/99701e07d3d1fe1bdbcdb14964547f0fd592966f/2D/fonts/NotoColorEmoji.ttf). Its SHA-256 is `15671215ab769fdc7162a045d56fd7d7e477c51b04e6b3c761d914d8fdd6cc44`. A HarfBuzz shaping check produced one non-missing glyph for every catalog entry. The Unicode and font licenses are packaged beside the catalog.

The picker groups skin-tone variants by the exact official Unicode name prefix and a recognized skin-tone suffix. A variant is grouped only when the prefix identifies one unique catalog entry; unmatched entries and standalone modifier components stay visible. Mixed-tone handshakes use the same rule. Long-pressing a base tile opens its variant list and commits the original sequence verbatim.

Emoji search indexes official names, localized categories, exact hexadecimal code-point sequences, and a small built-in alias list. Matching any variant returns its base group. Both emoji and Unicode query entry use a separate instance of the active themed keyboard layout, with a picker-only listener and no external editor connection. Search accepts taps (not gesture recognition); results are shown after submitting the query.

Gender grouping additionally requires both an unambiguous official neutral name and the corresponding structural Unicode relationship (a gender-sign ZWJ suffix or a gendered person prefix in an otherwise identical ZWJ sequence). Unrelated family and object sequences are not collapsed.

Search includes English CLDR 49 annotation and derived-annotation keywords for every packaged catalog sequence, plus a handful of common colloquial aliases. Regenerate `keywords.tsv` with `python3 tools/emoji/import_cldr_keywords.py en.xml derived-en.xml` after downloading the pinned [annotations](https://raw.githubusercontent.com/unicode-org/cldr/release-49/common/annotations/en.xml) and [derived annotations](https://raw.githubusercontent.com/unicode-org/cldr/release-49/common/annotationsDerived/en.xml). The script verifies both file hashes. CLDR's Unicode license is packaged as `CLDR-LICENSE.txt`.

Revision: variants with skin-tone descriptors in the middle of official names are grouped as well. Explicit Unicode relationship families (couple with heart, kiss, holding hands, and family configurations) use a canonical base when it exists; unrelated relationship and object categories are not merged. Search now offers horizontally scrolling live previews above the query keyboard, with Enter opening the full grid.
