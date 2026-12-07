# Nebula widgets (hsoliwal/nebula fork): unreleased changes

> **Unreleased draft. This is not a release.** The owner has not chosen the
> release name, the update site or a date. Bundle and feature versions are set
> in #754 (see "Versions").
>
> - Checked against `master` at `e30118ad1039` (merge of #794, 2026-12-05).
> - Covers the pull requests merged into `master` from #653 to #815
>   (2026-11-24 to 2026-12-05).
>   - The sections up to "Other widgets" cover #653 to #781 (merged up to
>     2026-12-01) that change shipped widget code, and the version changes of
>     #754. For those pull requests, the ones that change only tests, CI or
>     documentation are not listed. The DrawnBrowser changes (#655, which
>     carries #659 and #660; #684; #725) are not listed, because DrawnBrowser
>     is not part of any feature on the update site.
>   - The section "Changes merged from 2026-12-01 to 2026-12-04" covers the
>     21 pull requests merged into `master` after this file's last update
>     (#784): #774 and 20 numbers from #782 to #813, listed there. It also
>     lists CI, build and test changes, and the DrawnBrowser addition of
>     #804.
>   - The section "Merged after the 2026-12-04 checkpoint" covers the pull
>     requests merged into `master` after `3750c92c830d`: #814 (2026-12-04)
>     and #794 (2026-12-05), with the workflow that #798 added. #815, merged
>     before #814, is this file's previous update and changes nothing else.
>   - #756, #757, #763 and #795 were merged into other branches and are not
>     on `master`. #797 was merged into the branch of #796 and reached
>     `master` with it. #798 was merged into the branch of #794 and reached
>     `master` with it.
> - GitHub counts 752 merged pull requests in this fork as of 2026-12-04
>   (including #813 and #791), some of them merged into other branches. Earlier changes
>   are not itemised here.
> - Measured numbers are copied from the pull request that made the change.
>   Unless a line says otherwise, they come from the author's local runs on
>   Windows with stock SWT 3.135 and Java 21, and several of those pull requests
>   state that the measuring harness was not committed. They are not CI
>   benchmarks. The numbers quoted for #783 and #790 come from the authors'
>   own local Java runs; their host platform is not given here.

## Open before release

- **Release name, update site and date.** Not decided. The fork keeps
  upstream's `org.eclipse.*` bundle names, the "Eclipse Nebula" vendor and
  upstream's SCM metadata, so its version numbers can collide with a future
  upstream release that uses the same numbers for different content (#754).
- **`Spinner.toDisplay` and `Display.map` on GTK3** do not start at the
  Spinner's top left corner. #773 changed only the test (`cdatetime.tests` now
  passes in routine CI and in release verification, see "Test status"); the
  SWT behaviour itself is left to the SWT owner.
- **Grid GTK3 contract failures** (#760) were in the tests, not the widget,
  and #780 fixed them in the tests: the original-mode JVM now skips the tests
  of viewport-only behaviour, and the native-look residual check runs on win32
  only. The workflow is green (see "Test status"). Two points stay open:
  - the native-look residual budgets are documented for win32 only, so GTK and
    Cocoa have no residual check yet;
  - #780 records a possible upstream defect: in original mode,
    `Grid.getTopIndex()` returns a hidden row after its parent is collapsed.
    It has not been checked against eclipse/nebula.
- **Release verification passed on `master`** at `71314ab53a92` (the merge
  of #773, run 46413190604). It has not been re-run on later `master` commits,
  so it does not cover #775, #777 to #781 or anything merged since (#774 and
  #782 to #815).
- **The merged `master` of 2026-12-04 has had no full widget run.** Apart
  from #774, #791 and #799, the pull requests merged that day were each tested
  on their own branch merged with `master` at `ece30322ec1b` (the merge of
  #792), and then merged one after another; #774 and #799 were last tested on
  older bases, and #791 was tested against `52654a2c2872`, whose merge with it
  is exactly the tree of `3750c92c830d`. On `master`, only `CodeQL` has run
  at `52654a2c2872` (run 47295706583, green), at `3750c92c830d` (run
  47322377983, green), at `138f482291e8` (the merge of #814, run
  47426607782, green) and at `e30118ad1039` (the merge of #794, run
  47472891202, green). See "Known issues and holds" in the 2026-12-04
  section.
- **Several pull requests merged on 2026-12-04 describe themselves as draft
  or HOLD** in their title or description (for example #799, #804, #806 and
  #808 to #814), and list gates that had not run when they were written. They
  are listed below by what they change; the CI results that were observed are
  given with them.

## Before you upgrade

- **Viewport mode is the default.** Grid and Gallery run in viewport mode unless
  you opt out (see "The widget mode switch"). According to #754, CalendarCombo,
  CDateTime, CompositeTable, GeoMap, PShelf, TableCombo and Tiles also default
  to viewport mode since V3.4.0; those changes came from earlier pull requests
  and are not itemised here.
- **Gallery `SWT.VIRTUAL` clear changed** in viewport mode (#746): a cleared
  item keeps its identity, and `getItems()` returns cleared items instead of
  `null` slots. See "Gallery".
- **Programmatic focus on a CWT `VCanvas`** (#753): on a `VCanvas` with no
  shown, enabled, focusable virtual control, `setFocus()` and `forceFocus()` now
  return `false` and leave the focus where it is. Before, they returned `true`
  and the canvas took the native focus.
- **A SIMPLE `CDateTime` is a Tab stop again** (#761). Tab focuses the
  `CDateTime` itself, not the selected day.
- **Grid scroll bars after adds** (#749): in viewport mode the raw native
  `ScrollBar` updates on the next paint. See "Grid".
- **XViewer content provider.** When the tree was created with `SWT.VIRTUAL`
  and you set a plain `ITreeContentProvider`, `getContentProvider()` returns an
  `XViewerViewportContentProvider`, and its `getDelegate()` returns the provider
  you set (`XViewer.setContentProvider` Javadoc). This predates the pull
  requests itemised here.
- **Platform requirements:**
  - #754 found that none of the 72 bundles it compared with their V3.4.0
    release raised its Java requirement.
  - The Terminal widget (incubation) requires SWT 3.136 or later
    (`org.eclipse.swt [3.136.0,4.0.0)`) and `org.eclipse.terminal.control`
    `[1.2.0,2.0.0)`. For that reason, this repository's update site is built
    against an Eclipse 4.42 integration build (`I20261112-2300`).
  - The build resolves GEF Classic (Draw2D) from the pinned GEF Classic 3.30.0
    release site, not from the moving `releases/latest` composite (#794, which
    replaced the 3.29.0 pin from #792).
  - The Grid, Gallery and VNC bundles still accept SWT 3.126 or later.
- **API compatibility.** #754 compared the exported packages with the V3.4.0
  release jars using japicmp and found no binary- or source-incompatible change.
  The two interface additions are default methods:
  `IRenderer.getOverflowBelow` (Grid) and `ITimelineStyleProvider.getAnnotationColor`
  (Timeline).

## The widget mode switch

The mode is read from system properties once, when the widget class is
initialised:

| Property | Effect |
|---|---|
| `-Dswt.widget.mode.Grid=original` | Grid uses the original (upstream) code paths |
| `-Dswt.widget.mode.Gallery=original` | Gallery uses the original code paths |
| `-Dswt.widget.mode=original` | every widget that reads the switch uses the original code paths |

- A widget-specific property (`swt.widget.mode.<SimpleClassName>`) overrides the
  global one.
- An unrecognised value is ignored with a log message, and the widget uses
  viewport mode.
- The class documentation describes viewport mode this way: the control holds
  only the rows on screen, and the widget mediates the rest. The changes listed
  below add no wrapper control, never force `SWT.VIRTUAL` and add no new
  automatic `SWT.SetData` callbacks. Most of the gains apply to `SWT.VIRTUAL`
  widgets with large models; a widget still holds every item you create
  yourself.
- Most Grid and Gallery fixes for defects inherited from upstream apply only in
  viewport mode (`GridViewport.UPSTREAM_FIXES`); original mode keeps the stock
  behaviour. These apply in both modes: #698, #759, #768, and #760's GTK
  re-measure and sticky-row push-away.

**XViewer does not read this switch.** When its tree was created with
`SWT.VIRTUAL` and its content provider is a plain `ITreeContentProvider`,
XViewer serves the provider through `XViewerViewportContentProvider`, so that
only the rows the native tree shows are materialised. Bounded precompute is a
separate opt-in and is off by default (see "XViewer").

## Grid

#716, #729, #734, #744, #749 and #750 apply in viewport mode only; original
mode keeps the stock code paths for them. #698 applies in both modes, except
that forgetting the cells of released rows happens in viewport mode only.
The later viewport-mode changes #787 and #790 are listed in "Changes merged
from 2026-12-01 to 2026-12-04".

### Selection on a flat `SWT.VIRTUAL` Grid no longer creates an item per selected row

- **Row selection is kept by row index (#716).** `selectAll`, range selection,
  shift+End and shift+click no longer create one `GridItem` per selected row.
  On 100,000 rows:
  - `selectAll()`: 21 to 100,000 items, +28.7 MB and 243 ms before; 21 items,
    +0 KB and 0 ms after.
  - shift+End from row 0: 465 ms before, 4 ms after.
  - `getSelection()` still creates the items it returns, because the API returns
    items.
- **Cell selection is kept as row-by-column blocks (#729).** On 100,000 x 5
  cells:
  - `selectAllCells`: +99,983 items, 66.3 MB and 375 ms before; +1 item, 2 KB
    and 0 ms after.
  - `selectColumn(2)`: +99,983 items and 39.1 MB before; no items after.
  - Trade-off: `selectCells(Point[])` with 299,958 caller points takes 129 ms
    instead of 77 ms (107 ms in a later measurement in the same pull request).
- **Header and row-header gestures (#734).** On 100,000 x 5 cells with cell
  selection, these gestures used to create all 100,000 items:
  - a column header click;
  - a column group header press, or a drag across column headers;
  - a row-header drag;
  - a row-header shift+click.

  They now create items only for the rows shown in the views the gesture passes
  through. This applies to a flat virtual Grid without column spans that uses
  the built-in data visualizer.
- **`clear*`, `remove` and `selectAll` on rows never read (#698):**
  - `clearAll(true)` went from 100,000 items and +27.5 MB to 21 items in 2 ms.
  - `remove(0, n-1)` of unread rows: 89.7 s before, 0.38 s after.
  - `selectAll()` on a virtual Grid no longer throws
    `ConcurrentModificationException`.

### Grid model API (#661)

- `org.eclipse.nebula.widgets.grid.model.RowSelection` is a public model class
  new in this fork (`@since 1.3`). The `Grid` widget itself does not use it.
  When the bitmap allocation for a new cell-selection row fails, the class now
  leaves the earlier selection intact. Before, earlier selected rows could drop
  out of the selection, or their columns could be attributed to a row that was
  never selected. The pull request reproduced the defect on a separate model of
  the method, not in this repository's tests.

### Memory per item (#744)

The viewport mode now retains about the same heap per item as the original
mode.

- Shallow sizes for 200,000 explicit items: original 269.4 bytes per item;
  viewport 319.7 before, 266.8 after.
- `MemoryMXBean` with G1 and 100,000 items: viewport 382.0 bytes per item
  before, 277.9 after; original 279.3.
- At 200,000 items under G1, viewport measured 293.2 against 291.5 for original.
  The pull request attributes the difference to G1 region rounding; with
  `-XX:+UseSerialGC` the same items measured 272.7 against 275.4.
- The new `GridItemDensity_Test` checks that viewport is at most 1.01 x original
  at 100,000 items.

### Adding items to a Grid that is already shown (#749, #750)

- Adds followed by paint-only setters (`setText`, `setBackground`,
  `setChecked`, `setHeight` and similar) now wait for one paint instead of
  updating the native scroll bars for every item.
  - 200,000 x (`new GridItem` + `setText`) in viewport mode: 159.4 s before,
    0.67 s after. The original mode took about 10 s.
  - 20,000 adds with `setBackground`: 18.1 s before, 0.19 s after. `setChecked`
    and `setHeight` improved by similar amounts.
- `setTopIndex`, `showColumn` and the mouse wheel now update the scroll bars
  before reading them, so they work right after adds. Example: `setTopIndex(100)`
  right after 200 adds now scrolls to row 100. Original mode stays at row 0, as
  stock does.
- **Behaviour note:** after adds, the raw native `ScrollBar` of a viewport Grid
  lags until the next paint, even when setters follow. #749 states that this
  already happened for adds without setters, and that stock does the same. The
  Grid's own getters (`getTopIndex`, `getBottomIndex` and the queries built on
  them) stay exact.

### Repaint, disposal and accessibility fixes

- `setColumnOrder(int[])` now repaints the moved columns (#741). The window used
  to keep showing the old order until another paint. This defect is inherited
  from upstream; the fix applies in viewport mode only.
- Disposing a Grid in viewport mode no longer disposes a colour that the caller
  passed to `setCellHeaderSelectionBackground` (#760). When that colour was a
  shared one, such as a `Display` system colour, the dispose broke it for every
  later user. Original mode keeps upstream's behaviour.
- On GTK/X11, the scroll bars are measured again when GTK allocates a new client
  area, in both modes (#760). SWT sends no Resize event after that allocation.
- Sticky ancestor rows, a feature of this fork, are now pushed away at the end
  of their subtree in original mode too, with the work bounded by the rows on
  screen (#760).
- Accessibility, in both modes (#768): when the Grid has no columns (before the
  first column is added or after the last one is disposed, including in an
  `SWT.VIRTUAL` Grid), asking for a row's accessible location no longer fails
  on the empty column list.

### Paint allocations (#759, both modes)

- Looking up cell spans no longer allocates an `Iterator` for every painted cell.
  Each paint reuses two span plans held by the Grid instead of building new
  ones; a paint started from inside a paint or SetData callback gets its own
  short-lived plan.
- A span that was already consumed no longer hides a later span that overlaps
  it.
- No timing improvement is claimed; the pull request removes allocations and
  does not measure frame time.

## Gallery

All three changes apply in viewport mode. Original mode
(`-Dswt.widget.mode.Gallery=original`) keeps the stock code paths.

- **Range selection on `SWT.VIRTUAL` (#706).** `selectAll`, shift-click ranges
  and group selection no longer create an item per selected index. Before, one
  `selectAll` on 100,000 items created 99,936 items and sent the same number of
  SetData events. Items are now created only when `getSelection()` hands them
  out. The paint loop also looks up item indexes in O(1).
- **A VIRTUAL clear keeps item identity (#746).** `clear`, `clearAll` and
  `GalleryItem.clearAll()` now behave like the `Table` and `Tree` VIRTUAL clear:
  the item object stays, its attributes are reset, and SetData fires again for
  the same item when it is next requested.
  - Expanded state, item count, widget data and selection are kept.
    `clearAll()` still deselects, as before.
  - **Intended differences from upstream:** a held item stays valid;
    `getItems()` returns the cleared items instead of `null` slots; expanded
    groups stay expanded; children already created stay in memory.
  - With virtual groups, `clearAll()` on 1,000 groups threw
    `StackOverflowError` before.
- **Virtual groups (#748).** Placeholders are laid out in one pass instead of
  one nested layout per group.
  - `setItemCount(1000)`: 1,002 nested layout passes and 1.5 s before; 1 or 2
    passes and 0.18 to 0.3 s after.
  - 3,000 groups used to throw `StackOverflowError`. 20,000 groups now complete
    in 0.5 s.
  - A placeholder that gets its data becomes the group in place, so the object
    that `getItems()` returned stays the live group.

## XViewer

- **Opt-in bounded precompute (#709, #730).** By default, XViewer still fills
  its full precomputed-value map. One change applies by default (#730): in an
  `SWT.VIRTUAL` viewport, a row requested while its parent is being ordered is
  filled once the order is known.
  - With `XViewer.setBoundedPreCompute(true)` or
    `-Dnebula.xviewer.boundedPreCompute=true`, an `SWT.VIRTUAL` XViewer served
    from a plain `ITreeContentProvider` keeps a bounded window of values per
    column instead of a value for every input row. The window holds 1024 values
    by default and grows for a tall tree; its size follows the viewport, not the
    data.
  - Painted values equal the values the sort and filter used; #730 fixed several
    cases where they did not.
- **Viewport row accounting (#703).** The viewport content provider counted every
  repeated `SWT.SetData` callback as a new row in
  `getViewportMaterializedCount()`. It now counts distinct root rows. Every
  `replace` and `setHasChildren` call is still made.
- **New public API (`@since 1.2`):**
  - `XViewer.setBoundedPreCompute(boolean)` and `isBoundedPreCompute()`;
  - `XViewer.runPreComputePass(Supplier, Runnable)`;
  - `XViewer.isViewport()` and `getViewportMaterializedCount()`;
  - the class `XViewerViewportContentProvider`.
- The later changes #796 and #797 (deferred SetData requests and the
  `refreshColumn` walk) are listed in "Changes merged from 2026-12-01 to
  2026-12-04".

## Other widgets

- **Oscilloscope:**
  - Disposing a scope no longer disposes the Display's system colours or colours
    passed by the caller (#687). Before, later scopes on the same Display failed
    in `setBackground`.
  - On GTK, envelope mode now covers the same pixels as drawing every sample
    (#689).
- **XYGraph:** the six error-bar setters (`setErrorBarEnabled`,
  `setYErrorBarType`, `setXErrorBarType`, `setDrawYErrorInArea`,
  `setErrorBarCapWidth` and `setErrorBarColor`) now repaint the figure that
  contains the graph, when the graph is shown, instead of only the trace. Error
  bars and caps outside the trace's bounds therefore appear at once (#695,
  #699).
- **VNC viewer (incubation):**
  - Scaled frames are drawn without interpolation, so framebuffer colours stay
    exact (#668).
  - A stream session (`RfbClient.open(InputStream, OutputStream, true)`) now
    accepts a `DesktopSize` update whose x or y is not 0 (#777). RFC 6143
    (section 7.8.2) says that these fields are ignored, and the other
    `RfbClient` mode already ignored them. Before, the stream session threw
    `IOException("invalid RFB DesktopSize origin")`. The framebuffer's size
    limits still apply.
  - An RRE, TRLE or ZRLE rectangle reaches the framebuffer only after all of
    its data has been read and checked (#779). Before, invalid or truncated
    data late in a rectangle threw `IOException` after part of the rectangle
    had already been written. The decoder now fills a temporary pixel patch
    first; #779 states that it is bounded to 64 MiB for a rectangle of the
    maximum size, and that its memory cost has not been measured. #783 later
    removed that patch for RRE rectangles without subrectangles or with few
    of them (see the 2026-12-04 section).
  - The later VNC changes #783, #789, #799 and #808 are listed in "Changes
    merged from 2026-12-01 to 2026-12-04".
- **CWT and CDateTime (#753, #761, #766, #781):**
  - Tab now reaches a `VCanvas` panel from a native control through SWT's own
    traversal. A native control's Traverse listeners still see the Tab and can
    veto it. Clicking a `NO_FOCUS` or disabled virtual control, or empty canvas
    space, still leaves the focus where it was (two cases are not covered; see
    "Known limitations").
  - A SIMPLE `CDateTime` is a Tab stop again, as it was up to Nebula 2.3.0. An
    upstream change from 2020 (Bug 560694, first released in 2.4.0) had removed
    this. Month-only and year-only pickers and the vertical 12-hour discrete
    clock stay out of the Tab order.
  - In viewport mode, the first frame that a SIMPLE `CDateTime` paints after
    an ancestor is shown again now shows the refreshed picker, as the stock
    `CDateTime` does (#781). On stock SWT such a combo gets no Show event, only
    a Paint. The picker refresh held while the combo was hidden ran in that
    Paint, but after the panel had painted the picker, so the first frame
    showed the stale picker (for example the month from before the hide). Only
    the order of the combo's own Paint listeners changes; nothing is painted
    twice and no redraw is added. `-Dswt.widget.mode.CDateTime=original`
    keeps the stock code paths.
  - `BaseCombo`: clicking the drop button closes a popup that never received a
    Deactivate event.
  - `VTracker` no longer removes and re-adds its FocusIn filter while a FocusIn
    is being delivered. Before, when the focus could not be given (for example
    during `Shell.open`) and a focus listener moved the focus, the same FocusIn
    could be routed again and again, and the UI thread hung.
  - `DayEditorCalendarableItemControl` (CompositeTable) repaints only the arrow
    strip whose state changed.

## Changes merged from 2026-12-01 to 2026-12-04

Twenty-one pull requests were merged into `master` after #784: #774, #782, #783,
#785, #787 to #792, #796, #799, #803, #804, #806 and #808 to #813.
#782 and #785 were merged on 2026-12-01, the others on 2026-12-04. Unlike
the widget sections above, this section also lists CI, build and test
changes. #811 brought no change of its own to `master`, because its content
had already arrived through #806 and #810. CI results are given for the pull
request's last tested head, not for the merged `master` (see "Known issues
and holds").

### Additions

- **DrawnBrowser game-style scrolling (#804).** A new opt-in class,
  `DrawnBrowserGameScroller` (`pan`, `transform`, `fling`, `cancel`,
  `isAnimating`, `close`), scrolls a `DrawnBrowser` through its existing
  `setScrollY`. A fling decays on `Display.timerExec` and is cancelled when the
  browser is disposed; `transform` pans by the gesture centroid and does not
  apply scale or rotation. DrawnBrowser is still not part of any feature on
  the update site.

### Fixes

- **VNC, Tight palettes (#789).** A Tight rectangle with more than two palette
  colours is checked in full before any pixel is written, so a late
  out-of-range palette index throws `IOException` and leaves the framebuffer
  unchanged. Before, part of the rectangle could already have been written.
- **VNC, stream sessions (#799).** `sendKey` on a stream session rejects the
  X11 NoSymbol keysym (0) with `IllegalArgumentException` before writing to
  the stream, as the socket client already did. The change was proposed in
  #791 and reached `master` first through #799; #791 itself was merged later
  the same day (see "Tests").
- **VNC, input queue (#808).** When sending a queued input command throws an
  unchecked exception (for example the NoSymbol rejection above), the input
  dispatcher now closes and clears its queue and reports an `IOException`
  (with the original exception as its cause) to its failure listener, as it
  already did for I/O errors. Before, the sender thread could stop while the
  queue kept accepting commands that were never sent.
- **XViewer, deferred SetData requests (#797, merged through #796).** In an
  `SWT.VIRTUAL` viewport, rows requested while their parent was being ordered
  are no longer skipped when a callback orders another parent and drains that
  parent's earlier requests. If a callback throws, the parent's remaining
  waiting rows are delivered on the next lookup of its cached order instead of
  being dropped. Delivery order and duplicate requests are kept.

### Performance

- **VNC, RRE rectangles (#783).** A valid RRE rectangle without subrectangles
  is written straight to the framebuffer, and one with few subrectangles
  (5 x count <= width x height) keeps them as five `int`s each instead of a
  full-rectangle pixel patch. Dense rectangles keep the patch, and invalid
  data still leaves the framebuffer unchanged. #783 measured, on one host with
  `ThreadMXBean` (not JMH), 8,294,504 allocated bytes per valid 1920 x 1080
  RRE frame with 0 or 1 subrectangles before, and 91 or 131 bytes after.
- **Grid, row offsets (#787, viewport mode).** `GridRowExtents.extentOfRank`
  finds a row and its pixel offset in one Fenwick-tree descent instead of two.
  #787 reports operation counts only and claims no timing.
- **Grid, created items (#790, viewport mode).** Walking or clearing the
  items of a Grid with unread rows skips subtrees that hold no created item;
  the dense path is unchanged, and a clear still detaches items in row order
  before releasing them. In #790's Java model (65,536 rows, a stand-in for
  `GridItem`, not native UI): a sparse four-item walk went from 182.9 to
  0.47 microseconds and a four-item clear from 184.7 to 1.8 microseconds; a
  dense walk stayed at about 183 microseconds. Appending unread rows (153.4 to
  167.2 ns per row) and dense binding (17.5 to 30.4 ns per item) became
  slower.
- **XViewer `refreshColumn` (#796, viewport mode).** It now walks only the
  root rows that were created, word by word over the existing bitset, instead
  of testing every root index; `getViewportMaterializedCount()` returns a
  maintained count instead of counting bits. No timing is claimed.

### CI and build

- **GEF Classic target (#792).** #792 pinned the parent POM to the GEF Classic
  3.29.0 release site, because the `releases/latest` composite pointed to a
  missing 3.30.0 child and stopped the Tycho build before the widget tests.
  #794 later replaced it with the published 3.30.0 release site (see "Merged
  after the 2026-12-04 checkpoint").
- **`VNC Java 21 wire-protocol JUnit`** now runs 16 existing RFB suites and
  requires at least 107 executed tests with no failures, errors or skips,
  including the named atomicity, NoSymbol and dispatcher tests:
  - #782 added the existing `RfbTileDecoderTest`;
  - #789 added `RfbTightDecoderTest` and nine more existing suites;
  - #799 and #808 raised the minimum to 105 and then 107 tests;
  - #809 uses the runner's preinstalled Maven 3.9 or 3.10 instead of
    downloading Maven, after that download failed with HTTP 429;
  - #813 also starts the job for changes to `maven.yaml`, the parent POM and
    CompositeTable.
- **`Java CI with Maven`, native job:**
  - #799 runs a loopback-only x11vnc server so that `RfbRealServerTest` runs,
    and fails if that test is missing, skipped or failed;
  - #806 downloads Maven 3.9.11 from two Apache mirrors and checks its
    SHA-512 before unpacking it, replacing the download that failed with
    HTTP 429;
  - #812 moves the x11vnc server out of the all-widget run into a separate
    Xvfb session that runs only the VNC module, and requires at least 120 VNC
    tests there with no failures, errors or skips. A failure in any widget
    still fails the job;
  - #804 requires `DrawnBrowserGameScrollerTest` in the DrawnBrowser reports.
- **New workflows:** `Grid DOOP Fenwick actual-owner JUnit4 Java 17/21`
  (#787) and `Nebula game-style scroll adapter (Java 21)`, a standalone check
  that uses test stubs instead of SWT (#804).
- **`SWT current-source full original AllTests GTK3`** builds a newer pinned
  SWT commit and checks its source digests and a set of required SWT tests
  (#804).
- **`Cross-repo SWT DOOP sparse storage Java 21`** accepts only a report with
  exactly the seven `Test_VirtualItemStorage` methods, with no extra,
  duplicate, failed or skipped cases (#788).
- **`Original CDateTime native Spinner stepper acceptance`** requires each of
  the four Spinner tests exactly once (#785).
- **`Nebula Terminal and RFB/VNC contracts`** selects its v2 source snapshot
  (#774). Its first job still needs a read credential that the runs do not
  have.

### Tests

- **Headless NoSymbol contract for stream sessions (#791).** After its
  branch was merged with `master` (which already carried its stream-session and wire-test
  changes through #799), #791 adds the headless RFB contract for the stream
  session's NoSymbol refusal (`nebula-rfb-headless.yml`,
  `HeadlessRfbContracts`). Its merge was checked with the headless step
  (9 passed) and the 16 wire suites (107/107) run locally. On the merged tree
  the ubuntu-24.04 headless job passed (job 145004733153,
  `NEBULA_RFB_HEADLESS=PASSED 9`) and CodeQL passed on the `master` push
  (run 47322377983); the macOS and Windows headless jobs, Java CI with Maven
  and the pull-request CodeQL run were still queued at 2026-12-04 16:45Z.
- **`SpinnerTests` no longer depend on the date (#785).** The test uses a
  fixed June date in UTC with the US locale and pattern. The new
  `testSpinnerMonthWrapSelection` checks with native clicks that December
  increments to January of the same year and back, as the default
  `Calendar.roll` behaviour does. On 1 December the old test failed in CI.
  `CDateTime` itself is unchanged.
- **`CompositeTableViewport_Test.editorStateSurvivesScrollingAwayAndBack`**
  now waits up to 4 seconds for the exact pixel digest after the editor
  scrolls back, and still fails if it differs (#810).
- **Workflow pin check (#803).** A new Python test checks that every workflow
  that calls the shared Eclipse parent preparer checks out the SWT commit that
  the preparer expects.
- **New regression tests with the changes above:** `RfbTileDecoderTest` +4
  (#783), `RfbAdvancedEncodingsTest` +2 (#789), `RfbProtocolTest` +1 (#799)
  and +2 (#808), `GridRowExtents_Test` +1 (#787), `GridRowTree_Test` +2 (#790),
  `XViewerViewport_Test` +3 (#796, #797) and `DrawnBrowserGameScrollerTest`
  (#804).
- **Results observed on the pull requests' last heads:**
  - #813 (`Java CI with Maven` run 47269034965): the full GTK3 widget job
    passed, including `CompositeTableViewport_Test` 2/2, and its isolated VNC
    run passed 120 tests with no failures or skips, including
    `RfbRealServerTest` against the loopback x11vnc server. The wire job ran
    107/107 (run 47269034970), and `Nebula RFB headless contracts` passed on
    ubuntu-24.04, windows-2025 and macos-15 (run 47269035035).
  - #796 (run 47293469268): both `Java CI with Maven` jobs passed;
    `XViewerViewport_Test` ran 10/10, including the new packed-root and
    nested-drain tests.
  - #787 and #790: `Nebula Grid viewport contracts (GTK3)` passed in both
    modes (runs 47268645244 and 47268705391), as did the Java 17 and 21 jobs
    of `Grid DOOP Fenwick` (run 47268645174) and `GridRowTree headless Java
    compatibility` (run 47268705389).
  - #785: `Original CDateTime native Spinner stepper acceptance` ran 4/4
    (run 46579275593).
  - #804: the native GTK3 job ran `DrawnBrowserGameScrollerTest` 1/1 (run
    47268799116).
  - On pushes to `master`: `Cross-repo SWT DOOP sparse storage Java 21` passed
    after #788 (run 47292605783) and the game-style scroll adapter check passed
    after #804 (run 47294354251).

### Known issues and holds

- **No full run on the merged `master`.** See "Open before release". Release
  verification was last run on `71314ab53a92` (#773).
- **`CompositeTableViewport_Test.editorStateSurvivesScrollingAwayAndBack`
  failed intermittently** in the full GTK3 widget job before #810: on the last
  heads of #787, #806 and #808 it failed on the final pixel digest, while it
  passed on others (for example #783 and #796). With #810's change it passed
  on the heads of #811, #812 and #813. #812 states that moving the x11vnc
  server out of the all-widget run is not proven to be the cause.
- **Other failures on last heads:** `LocaleTests.testTextUpdatedAfterSetLocale`
  (CDateTime) had one error on #788's head; the native job of #790 stopped at
  the Maven 3.9.11 setup and that of #810 while building the pinned SWT GTK3
  distribution; #808's wire job stopped at an HTTP 429 Maven download, which
  #809 addressed; `remote-browser-cpu-junit` on #813's head could not resolve
  `maven-clean-plugin` 3.5.0 from Maven Central.
- **SWT AllTests at the newer pin** failed on #804's head (run 47268799074):
  7,568 tests, 1 failure
  (`Test_org_eclipse_swt_widgets_Table.test_virtualGtkBoundedTableProviderRemovalClearsRendererIterLeases`),
  519 skipped. This is an SWT test, not a Nebula widget test.
- **`Nebula Terminal and RFB/VNC contracts`** still stops in its first job for
  the missing read credential on every head, so its SWT receiver, VNC and
  Terminal jobs are skipped.
- **Not qualified:** native Win32 and Cocoa runs and pixels for the VNC
  changes, and interoperability with a live encrypted VNC server (#799, #811
  to #813). `RfbRealServerTest` runs only on GTK3/X11 against a loopback
  x11vnc server.
- **DrawnBrowser game scrolling (#804)** claims no mobile device, SDL3/JNI,
  Android or iOS support.

## Merged after the 2026-12-04 checkpoint

Two pull requests were merged into `master` after `3750c92c830d`: #814 on
2026-12-04 and #794 on 2026-12-05. #798 had been merged into the branch of
#794 and reached `master` with it. #815, merged before #814, updated this
file only.

### Fixes

- **VNC, Hextile rectangles (#814).** The Hextile decoder no longer changes
  the caller's framebuffer when a rectangle turns out to be invalid. Before,
  valid early tiles were written directly, so an `IOException` from a later,
  invalid or truncated tile left those pixels changed. Now the decoder keeps
  the decoded tiles until the whole rectangle has been read and only then
  writes them. It records the tiles as a list up to an estimated 512 KiB and
  then switches to one private array for the rectangle, which can still take
  up to 64 MiB for the largest allowed rectangle (16,777,216 pixels). No
  public or package-private signature changed. #814 states that the 32-bpp
  RGB output and the carry of flags and colours from tile to tile are
  unchanged.

### CI and build

- **GEF Classic 3.30.0 (#794).** The parent POM uses the published GEF
  Classic 3.30.0 release site, which replaces the 3.29.0 pin from #792.
- **New workflow `Native pinned-header pixel diagnostic — not a release gate`
  (#798, reached `master` with #794).** The file
  `.github/workflows/native-pinned-header-diagnostic-20261201.yml` runs the
  VNC and Terminal native JUnit4 tests under GTK3 on Xvfb, the VNC tests
  against a loopback x11vnc server. It requires each widget's pinned-header
  real-screen test to run exactly once, and the whole run to have no
  failures, errors or skips. It is a diagnostic, not a release gate. It runs
  on `workflow_dispatch` and on pull requests that change the workflow file.
  It downloads the GTK3 SWT receiver artifact `nebula-terminal-vnc-pinned-swt`
  from run 46364431997. That artifact expires on 2026-12-30; after that date
  the workflow cannot run until it names a newer run.
- **`VNC Java 21 wire-protocol JUnit` (#814)** requires the four new
  `RfbHextileDecoderTest` methods and at least 111 executed tests (107 + 4).
  A new step then runs `RfbHextileDecoderTest` again in a separate JVM with
  `-Xmx128m` through JUnit 4.13.2's `JUnitCore`; the step fails unless its
  log shows a 128 MiB `Max. Heap Size` (`128M` or `128.00M`; Java 21 prints
  `128.00M`) and exactly one `OK (13 tests)` line.

### Tests

- **`RfbHextileDecoderTest` +4 (#814):**
  `lateInvalidHextileTileLeavesEntireRectangleUnchanged`,
  `truncatedSecondRawTileLeavesEntireRectangleUnchanged`,
  `invalidColoredSubrectangleLeavesBackgroundUncommitted` and
  `emptyMaximumFrameFailsCheckedUnderConstrainedHeap`.
- On #814's pull request (head `6a70d9add5b9`), `VNC Java 21 wire-protocol
  JUnit` (run 47389886645), `Java CI with Maven` (run 47389887218),
  `Nebula RFB headless contracts` and `CodeQL` passed. `Nebula Terminal and
  RFB/VNC contracts` failed, as on the other heads (see "Known issues and
  holds" in the 2026-12-04 section).

### Known issues and holds

- **#814 describes itself as DRAFT/HOLD.** It lists gates that had not run
  when it was written: the Synexia recipe's JUnit 5 run, and a full Tycho run
  with native GTK, Win32 and Cocoa lanes, screenshots and interoperability
  with a real VNC server. The merged `master` has had no full widget run
  since #814 or #794 (see "Open before release").

## Versions

Set in #754 from a japicmp comparison against the V3.4.0 release jars
(`download.eclipse.org/nebula/updates/release/3.4.0`):

- **Grid:** stays at **1.3.0**; it was already raised from the released 1.2.1
  for new public API.
- **Gallery:** **1.2.0**, for the default viewport mode and the VIRTUAL clear
  change.
- **XViewer:** **1.2.0**, for new public API.
- **visualization.xygraph:** **3.3.0**, for the new `PackedXYDataProvider` and
  `Trace.set/isDecimationEnabled`.
- **Overall:** by the tables in #754, 24 bundles got a minor bump in that pull
  request (Grid was already at 1.3.0) and 50 a micro bump; 26 features got a
  minor bump and 36 a micro bump.
- **Umbrella feature:** `org.eclipse.nebula.feature` stays at **3.5.0**.
- **Bundles new in the fork** stay at 1.0.0.
- **New minimum versions:**
  - `opal.findbar` and `opal.textassist` require `opal.commons` 1.1.0;
  - `opal.dialog` requires `pgroup` 1.1.0;
  - `jface.statuspane` requires `opal.dialog` 1.2.0.
- **Package version:** `org.eclipse.nebula.widgets.richtext` exports package
  version 1.8.0.

## Known limitations

- **Grid header gestures** with column spans, a tree, row views (sorting
  permutation or grouping) or a custom `DataVisualizer` still walk the rows one
  by one and create one item per row crossed. The same holds for the other range
  operations bounded in #716 and #729.
- **Grid header click focus:** a column header click still moves the focus to
  row 0 through `getItem(0)`. This creates item 0 even when it is off screen.
- **Grid selection getters:** `getSelection()` and `getCellSelection()` build
  their arrays on request and create the items they return. A double-click on
  the row resizer of a selected row packs every selected row.
- **Gallery** (#748):
  - In default VIRTUAL mode, every group is still created and requested at
    layout.
  - With virtual groups, a hit test after scrolling initialises every
    placeholder above the pointer.
  - A SetData listener that calls `setExpanded(true)` on groups still re-enters
    the layout once per group, and 1,000 groups throw `StackOverflowError`, as
    before.
- **XViewer bounded precompute** computes values again instead of keeping a
  snapshot, so rows computed later can show newer values when a column's values
  change over time. With many expanded rows that each have many children, root
  rows' values can be evicted before they paint (#709, #730).
- **XViewer on GTK:** reading the top row (`Tree.getTopItem()`) can paint rows,
  and so request SetData, inside SWT (#730).
- **CWT focus, cases not covered by #753:**
  - On Cocoa, clicking a `NO_FOCUS` virtual control or an empty area of a
    `VCanvas` may focus the canvas.
  - On win32, for a canvas with DragDetect and MouseDown listeners, SWT calls
    `setFocusOnMouseDown` before VTracker sees the MouseDown.
- **Extra paints forced by GTK3.** These are documented in the tests and do not
  come from the widget:
  - a hidden Grid shown in an unselected `CTabFolder` tab gets a second one-row
    paint from `CTabFolder.redrawTabs()` (#743, #745);
  - a resize repaints the whole widget (#743);
  - GTK overlay scroll bars draw over the client area, so the full Grid contract
    tests run with classic scroll bars (#740);
  - GtkTreeView also paints a 64 px pixel-cache band above or below the shown
    rows, so an `SWT.VIRTUAL` XViewer tree gets `SetData` for the rows in that
    band as well (#778).

## Test status as of 2026-12-01

This section describes `master` at `40a3803846b7` (the merge of #781). For
the pull requests merged from 2026-12-01 to 2026-12-04, see the "Tests" and
"Known issues and holds" parts of that section.

- **`Java CI with Maven`** (jobs "Java 21 compile" and
  "remote-browser-cpu-junit"): green on run 46540549248 (2026-11-30). That run
  tested the merge ref of #781: `master` at `cd45ddc90510` plus #781's last
  head `c6f5eb3853f6`. Today's `master` (`40a3803846b7`) differs from that tree
  only by the three Grid test files of #780, whose own run on its merge ref is
  green too (46539996358).
  The workflow runs on pull requests, not on pushes to `master`. `CodeQL` is
  green on the `master` push of #781 (run 46545643424).
  `Cross-repo SWT DOOP sparse storage Java 21` was green on the `master` push
  after #767 (run 46335722855) and did not run on `master` again until the
  push after #788 on 2026-12-04 (run 47292605783, green).
- **`Nebula release verification`** runs every active widget test module with
  failures fatal, on dispatch or on pushes to `release/**`.
  - On `master` at `71314ab53a92` (the merge of #773, run 46413190604,
    2026-11-30) it passed: all 7 jobs green. The desktop-widgets job ran
    2,058 tests in 44 modules (plus an isolated 2-test XYGraph re-run) with
    0 failures, 0 errors and 63 skipped. That includes `cdatetime.tests`
    (73 run, 0 failures; `SpinnerTests` 3/3, `FocusTests` 15/15) and
    `XViewerViewport_Test` 7/7. The earlier runs below are on older commits.
  - On `7868fa4355ed` (run 46122407693) it failed in `cwt.tests` and
    `compositetable.tests`; `cdatetime.tests` was skipped because it depends on
    `cwt.tests`.
  - Run 46269806160, on the branch of #761 (`28e637e3e906`): `cwt.tests` 45/45,
    `compositetable.tests` 90 run, 0 failures, 1 skipped, and `grid.test`
    311/311. `cdatetime.tests` had 2 failures, both in `SpinnerTests`:
    `testSpinnerFieldNext` (fixed in #761 after that run) and
    `testSpinnerSelection`, whose first left click produced no native event
    (fixed in #773, see below). Both fixes passed in release verification
    run 46413190604 on `master`.
  - Run 46269751926, on the branch of #762: `grid.test` 311/0 and
    `xviewer.tests` 38/0. #762 fixed an environmental `grid.test` failure caused
    by SWT GTK's cached window trim.
  - `cwt.tests` and `compositetable.tests` now also run in routine CI; #753
    removed their `skipTests` setting. #773 removed it from `cdatetime.tests`
    too: `Java CI with Maven` run 46400533827 (attempt 2), on #773's last head
    `9f8df14d1857`, ran 73 `cdatetime.tests` tests with 0 failures.
  - #781 added `CDateTimeViewportTest` to the `cdatetime.tests` that routine CI
    runs: `Java CI with Maven` run 46540549248 ran 77 `cdatetime.tests` tests
    with 0 failures, among them `CDateTimeViewportTest` 4/4.
- **`SpinnerTests.testSpinnerSelection` on GTK3** (#773, a change to the test
  only). The test mapped its click point with `Spinner.toDisplay`. On GTK3 that
  mapping starts at the Spinner's increment button instead of the Spinner's top
  left corner, so every click point was mis-mapped; the first click, where
  the assertion stopped, landed outside the shell and reached no SWT control.
  The test now maps the point through the Spinner's parent and clicks only
  once SWT reports the Spinner under the pointer. The GTK3
  `Spinner.toDisplay` and `Display.map` behaviour itself is unchanged and is
  left to the SWT owner. On 1 December the same test failed for a different
  reason, its dependence on the current date; #785 fixed that (see the
  2026-12-04 section).
- **`Original CDateTime native Spinner stepper acceptance`** now builds SWT at
  `5b210df8be08` (#773), the commit that the shared receiver script
  expects. #770 had moved that script's pin without updating this workflow.
- **`Cross-repo SWT DOOP sparse storage Java 21`** (#764) compiles SWT's
  `VirtualItemStorage` at a pinned SWT commit and runs its 7 JUnit 5 tests. In
  `master` run 46290357444 all 7 tests passed, but the report check failed
  because of the console launcher's `name()` test names; #767 fixed the check.
- **`Nebula Grid viewport contracts (GTK3)`** is green on the merge ref of #780
  (last head `33feddb83a64`, run 46539996339, attempt 2): viewport job
  912 tests, 0 failures, 2 skipped; original job 899 tests, 0 failures,
  35 skipped. In attempt 1 the viewport job could not resolve the Tycho build
  extension and ran no test.
  - #780 changed only three test files. In the original-mode JVM,
    `GridGCProxyDeviceRegion_Test` and six `GridScrollAnchor_Test` methods,
    which test viewport-only behaviour, are now skipped instead of failing.
    `GridNativeLook_Test` checks its residuals on win32 only, so it is skipped
    on GTK after writing its captures.
  - Earlier runs: on the last head of #760 (run 46269946029) the viewport job
    ran 910 tests with 1 failure and the original job 897 tests with
    8 failures. On `master` content before #760 (run 46217491512) the jobs had
    14 failures and 1 error, and 24 failures and 4 errors.
- **`XViewerViewport_Test` on GTK3** (#778, a change to the test only).
  Release verification run 46277658456 (on `00dfc9627b`) failed
  `millionNodeVirtualViewerMaterializesOnlyVisibleRows`: at the end of the
  tree, a row three rows above the top row was requested, outside the test's
  2-row slack. GtkTreeView itself requested it, for its 64 px pixel-cache
  band. Whether that band reaches a third row depends on the shell trim SWT
  applies, so on geometry and test order, not on timing. On GTK the test now
  accepts exactly the rows that meet that band; elsewhere it keeps the 2-row
  slack. XViewer and SWT are unchanged. `Java CI with Maven` run 46418740609,
  on #778's last head, ran `XViewerViewport_Test` 7/7.
- **VNC changes (#777, #779).** On each pull request's last head,
  `VNC Java 21 wire-protocol JUnit` passed (runs 46416804008 and
  46418986966). `Nebula RFB headless contracts` passed on ubuntu-24.04 and
  windows-2025, and its macos-15 job was cancelled (runs 46416804007 and
  46418987034). `Nebula Terminal and RFB/VNC contracts` stopped in its first
  job, which needs a private read credential that the runs did not have, so
  its other jobs were skipped (runs 46416803995 and 46418986956). #779
  states that the Tycho/JUnit 4 tests and the source-built SWT GTK3 native
  tests had not run.
- Several of the pull requests listed above (for example #661, #703, #759 and
  #768)
  say in their descriptions that some native or full-reactor tests had not run
  when the description was written. The CI state of `master` is the one given
  in this section.
