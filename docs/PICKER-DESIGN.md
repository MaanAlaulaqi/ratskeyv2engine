# Picker design — Quiet Instrument

The picker should feel like a precise instrument, not a collection of miniature menus.
The primary visual content is the symbol itself. Clear labels, a restrained surface hierarchy,
and consistent spacing keep attention on finding the next character.

The main toolbar has 56 dp touch targets and 17 sp labels. Emoji, Unicode and Emotes are named,
not represented by tiny ambiguous icons. Opening a picker replaces the toolbar rather than
duplicating its navigation. The three full-width mode tabs remain in the same location; a
contrasting accent identifies the selected mode. Close is always at the right edge.

Search and page navigation use 48 dp controls. Category buttons are horizontally scrollable,
with text large enough to read at normal phone distance. Symbol tiles use a 56 dp grid and
29 sp glyphs; custom text-emote tiles are wider and use 17 sp text. The picker has more vertical
space than the typing surface, leaving room for the symbol grid and the optional query pad.

Deck, controls, text, borders and active accent are derived from the user's keyboard theme.
Rounded surfaces and modest spacing provide structure without ornamental animation. A loading
label distinguishes a catalog query from an empty result; old emoji are cleared when switching
to Unicode so a previous page cannot be mistaken for current results.

This design is intentionally low-motion: visual feedback is immediate, with ordinary Android
touch ripples rather than transitions that delay interaction.
