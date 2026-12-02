# SWT/Nebula mobile game-framework input convergence

**Status: integration guide / draft**, 2 December 2026. The shared
implementation lives in the SWT fork (no duplicate gesture engine in Nebula).
Its public `org.eclipse.swt.custom.GameViewportInput` facade is introduced
by the SWT mobile game-input PR. Nebula widgets should use that public facade
rather than import the implementation package
`org.eclipse.swt.internal.viewport` or add a second OS event loop.

## Candidate capabilities and donors

| Source | Reuse category | Boundary |
|---|---|---|
| libGDX | InputProcessor pointer index, touchDown/touchDragged/touchUp, pinch/rotation concepts | Callback values only; do not embed Stage/Scene2D focus into SWT |
| SDL3 | Finger IDs, normalized window coordinates, controller and lifecycle events | Native/FFM/JNI bridge can translate, but SWT Display owns dispatch |
| bgfx | Optional graphics backend, texture budgets and transient command buffers | Do not substitute a GPU context for SWT widget/OS Control ownership |
| Godot | Scene/lifecycle and animation patterns | Avoid a second SceneTree, input focus owner or UI toolkit |
| Android/iOS | Platform touch batches and surface lifecycle | Hardware keyboard, IME, accessibility and permissions remain OS-owned |

No third-party engine implementation is copied into this fork. Confirm donor
revision and license before importing any implementation, JNI headers or build
artifacts; keep upstream NOTICE/attribution.

## Safe Nebula widget integration

1. Opt in only for a widget that has explicitly captured the pointer stream,
   on the owning SWT Display thread. Do not dispatch gestures through a
   background game thread into SWT, even when the renderer has native layers.
2. Construct `GameViewportInput(listener, clientPixelWidth, clientPixelHeight)`
   once per receiving widget. Its `Listener.pan` updates that widget's
   existing scroll model; `transform` maps centroid/scale/rotation into the
   existing viewport camera/zoom and invalidates only the affected region.
   The widget—not the input core—determines layout and redraw timing.
3. Translate platform timestamps to monotonic nanoseconds, and normalized SDL3
   positions to the current physical client pixel dimensions. Call `resize`
   on DPI, viewport or orientation change; cancel active contacts before
   transforming between different coordinate spaces.
4. Use batched `moveFrame` for simultaneous multi-touch updates. Do not apply
   one finger's new coordinates with the other's stale coordinates when
   implementing pinch/rotation. Preserve gesture rebasing when pointer
   membership changes.
5. Keep original SWT mouse, keyboard, focus traversal, screen-reader events,
   native text/IME and widget disposal intact. Do not attach competing SWT and
   libGDX gesture detectors to the same uncontrolled pointer stream.
6. Cancel on focus loss, device removal, app background/suspension, native
   surface recreation or widget disposal; do not deliver release/fling to an
   already disposed control.

The shared SWT facade requires no libGDX/SDL runtime dependency. It exposes
primitive callback names and a `Listener` so Nebula can retain its normal
SWT widget hierarchy while selectively accepting input from a mobile game
host. It does **not** automatically attach itself to Nebula DrawnBrowser,
Tree, Grid, table or ribbon controls; those need explicit owner-specific
adapters and parity tests.

## Widget-first admission sequence

- Establish focus/capture and gesture ownership for one existing Nebula widget.
- Verify no double scrolling or coordinate/DPI drift with mouse+touch,
  pinch/rotate, 3+ contacts, nested scroll containers, overlays and cancellation.
- Validate 10k deterministic synthetic pointer cycles, Java21 compile and
  SWT Display thread assertion; then run Android/iOS hardware, back/foreground,
  IME and accessibility tests before enabling a backend by default.
- Compare painted and native grouping for correct Z order, hit testing,
  clipping, alpha, and GPU resource lifetime. SDL3/bgfx/Metal game rendering
  should remain a backend choice, never a prerequisite for standard SWT.

See upstream: libGDX (https://libgdx.com/), SDL3
(https://wiki.libsdl.org/SDL3/FrontPage), bgfx
(https://bkaradzic.github.io/bgfx/), and Godot
(https://godotengine.org/). The source of truth for SWT's optional gesture
facade is the corresponding `hsoliwal/eclipse.platform.swt` review branch.

## Implemented opt-in DrawnBrowser game-scroll bridge

The original DrawnBrowser now has a separate, optional
`DrawnBrowserGameScroller` sibling class. It changes no existing
DrawnBrowser method or SWT event routing and compiles against *standard SWT*
without a libGDX/SDL3 or experimental SWT-fork compile dependency.
`pan(pixelDx,pixelDy)` forwards vertical gesture deltas through the existing
`setScrollY` + retained Canvas.scroll damage owner; `transform(...)`
forwards centroid movement only because DrawnBrowser currently has no
public zoom/rotation API. Scale and rotation are intentionally **not**
silently applied to HTML layout. The `fling(fingerVelocityY)` entrypoint
starts bounded exponential motion on the existing SWT Display timer, using
one retained Runnable; `cancel()` and `close()` stop the timer.
Browser disposal stops the animation without disposing the browser from
this adapter. Oversized deltas saturate before arithmetic to avoid overflow.

A game host which has a verified SWT `GameViewportInput` may forward its
`Listener.pan` and `Listener.transform` to this adapter, and call
`fling` after the final pointer releases. A host using ordinary SWT
`TouchListener` can instead feed pixel deltas directly. In both cases the
widget and UI thread must own touch capture, focus/IME, event propagation,
DPI conversion and cancellation on focus/device loss. Do not install
two competing gesture handlers for the same pointer stream.

The Nebula PR contains a real SWT-Display JUnit for page scrolling,
animation and disposal; the portable CI compiles the exact adapter
against minimal contract stubs and executes a deterministic non-native
scroll test. Neither is a claim of native Android/iOS integration, SDL3
rendering, GPU frame timing or accessibility qualification.
