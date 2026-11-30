# Behavioral parity and migration record

Reference: `~/code-stuff/TwistedRail-Profile/RatsKey` at commit
`3c0e0c3` (v2.30.0 release branch), inspected on 2026-11-30.
The source checkout was read only.

## Why a clean rewrite

The old implementation combined Android's deprecated keyboard classes, motion processing,
text composition, dictionary handling, and candidate selection inside a large input service.
V2 keeps the scoring behavior while moving those responsibilities behind separate Kotlin
classes and two Gradle modules. No Java sources or Android keyboard APIs are used by the
production recognition module. The Android service uses `InputMethodService`,
`InputConnection`, `MotionEvent`, and a custom `View`.

The original source was sufficient to port the behavior; no binary reverse engineering
or REA tool was necessary.

## Preserved numerical semantics

- Integer coordinate truncation/rounding and vertical touch correction.
- Key-width-relative distance calculations, landmark spacing, pending reversal detection,
  segment bisection and neighbor-distance aggregation.
- Original ASCII trace token mapping, including Arabic's custom token map.
- Recursive trace interleaving, overlap constraints, repeated-letter behavior, landmark
  filtering, starting/ending coverage, strict less-than comparisons and search traversal order.
- Original probability tables and single-precision arithmetic, including rank decay
  exponent 0.67 and out-of-order penalty.
- Candidate tie-break: score descending, dictionary index ascending, then word.
- Scan cutoff (>200 candidates), personal dictionary offset (1000), prefix and double-tap
  combination limits, capital transformations, candidate limit (16), correction promotion.
- Unmatchable final dictionary slot for source dictionaries without a terminal LF. This
  compatibility behavior is intentional even though it is unusual.

## Independent reference tests

The original Java trace, matcher, probability, dictionary and word-analysis code is retained
only under `engine/src/test/java` as the oracle. Mechanical adaptations replace Android
point/key/container classes with test-only stand-ins, make dictionary loading synchronous,
and expose ranked results. They do not change the reference search or scoring algorithms.

Test coverage:

- 103 deterministic raw-sample trajectory fixtures (including reversals and random paths):
  compare coordinate paths, exact float path length, keys, timestamps, landmark flags,
  neighbor maps and distance arrays.
- Synthetic one- and two-trace matcher fixtures and multiple dictionary ranks: compare
  original integer scores for matching and nonmatching words.
- Full English dictionary: overlapping fingers, sequential taps, prefixes, case and
  correction; compare ordered candidate words, integer scores and dictionary indices.
- All six bundled frequency dictionaries: 60 single/concurrent-finger word fixtures,
  including Arabic and accented Latin languages; compare the same ranked results.
- Personal dictionary: compare merged results and rank offsets.
- Normalization comparison against the original Java parser.
- Independent pointer IDs, release order, cancellation and large discontinuity splitting.
- Android editor-policy unit tests for password variants, no-personalized-learning and
  literal URI/email fields.
- Selection-state tests for delayed and coalesced editor callbacks and explicit editor movement.

The original Java Android UI is not linked into the new APK. These comparisons prove parity
on the tested trajectories and dictionary conditions, rather than universal formal equivalence.

## Device smoke test

`tools/test-emulator.sh` exercises the actual Android IME on API 35. It injects simultaneous
touchscreen pointer events, checks committed/composing text in a real EditText, selects
a ranked candidate, checks automatic spacing and literal dummy-password input, switches back to normal input, verifies typed-word correction and alternative selection, and injects two simultaneously moving fingers. The result is recorded in [VERIFICATION.txt](VERIFICATION.txt).

The automated emulator is a separate AVD, not the user's physical phone. Actual thumb
gestures, different OEM input implementations, landscape geometry, all editor actions,
and the full Unicode/appearance picker interaction matrix still require acceptance testing.

## Data and licenses

Layout and language definitions were extracted from the original XML by `tools/import_layouts.py`
into portable JSON. The six frequency files and Unicode/emoji catalogs were preserved from
the source checkout. Original licenses and third-party notices remain with their assets.
No production network permission is declared.
