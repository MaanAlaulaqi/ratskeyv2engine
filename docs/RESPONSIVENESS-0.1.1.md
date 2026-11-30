# V2 0.1.1: direct input and readable tools

## Input timing

The previous version submitted recognition to a background worker and held subsequent editor
actions in an ordered queue. This imposed an extra scheduling boundary and could make the
keyboard feel behind the user's fingers. It also delivered ordinary taps only after every
pointer had lifted.

The revised version keeps dictionary loading, personal-dictionary persistence and symbol
catalog queries in the background. The cache publishes ready recognition snapshots; matching,
ranking, composing and committing now run synchronously in the input event handler, as in the
reference implementation. A normal tap can reach the editor while another finger remains
down. Known gestures still await their final release, and already-emitted traces are not
counted twice when a gesture qualifies later. During initial dictionary loading, literal
taps remain available rather than waiting behind IO.

The recognition algorithm and its probability tables have not changed. Geometry and gradient
objects are reused instead of recreated during layout/drawing; candidate buttons are pooled
and the strip is not rebuilt when the displayed state has not changed.

The trade-off is that unusually costly recognition can block the input thread. Emulator
functional tests verify the new order of input events; they are not a measurement of
physical-phone input-to-display latency or a guarantee of zero perceptible lag.

## Picker size and design

See [PICKER-DESIGN.md](PICKER-DESIGN.md) and the rendered emoji/Unicode screenshots.
The previous asynchronous APK is retained under artifacts for comparison.
