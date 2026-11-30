# Nebula widgets (hsoliwal/nebula fork): unreleased changes

> **Unreleased draft. This is not a release.** The owner has not chosen the
> release name, the update site or a date. Bundle and feature versions are set
> in #754 (see "Versions").
>
> - Checked against `master` at `0c3da6e2bbab` (merge of #768, 2026-11-30);
>   the test status also covers #770 and #773 (merged at `71314ab53a92`).
> - Covers the pull requests merged into `master` from #653 to #768
>   (2026-11-24 to 2026-11-30) that change shipped widget code, and the version
>   changes of #754. Pull requests that change only tests, CI or documentation
>   are not listed. The DrawnBrowser changes (#655, which carries #659 and
>   #660; #684; #725) are not listed, because DrawnBrowser is not part of any
>   feature on the update site. #756,
>   #757 and #763 were merged into other branches and are not on `master`.
> - GitHub counts 716 merged pull requests in this fork as of 2026-11-30
>   (including #768), some of them merged into other branches. Earlier changes
>   are not itemised here.
> - Measured numbers are copied from the pull request that made the change.
>   Unless a line says otherwise, they come from the author's local runs on
>   Windows with stock SWT 3.135 and Java 21, and several of those pull requests
>   state that the measuring harness was not committed. They are not CI
>   benchmarks.

## Open before release

- **Release name, update site and date.** Not decided. The fork keeps
  upstream's `org.eclipse.*` bundle names, the "Eclipse Nebula" vendor and
  upstream's SCM metadata, so its version numbers can collide with a future
  upstream release that uses the same numbers for different content (#754).
- **`Spinner.toDisplay` and `Display.map` on GTK3** do not start at the
  Spinner's top left corner. #773 changed only the test (`cdatetime.tests` now
  passes in routine CI and in release verification, see "Test status"); the
  SWT behaviour itself is left to the SWT owner.
- **Grid GTK3 contract failures** (#760) are in the tests, not the widget:
  the eight original-mode failures are tests of viewport-only behaviour that
  run without the suite's existing viewport assumption, and the native-look
  test applies its win32 residuals on GTK, where the Grid's native theme does
  not exist. The test fixes are pending.
- **Release verification passed on `master`** at `71314ab53a92` (the merge
  of #773, run 46413190604). It has not been re-run on later `master` commits.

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
- **VNC viewer (incubation):** scaled frames are drawn without interpolation, so
  framebuffer colours stay exact (#668).
- **CWT and CDateTime (#753, #761, #766):**
  - Tab now reaches a `VCanvas` panel from a native control through SWT's own
    traversal. A native control's Traverse listeners still see the Tab and can
    veto it. Clicking a `NO_FOCUS` or disabled virtual control, or empty canvas
    space, still leaves the focus where it was (two cases are not covered; see
    "Known limitations").
  - A SIMPLE `CDateTime` is a Tab stop again, as it was up to Nebula 2.3.0. An
    upstream change from 2020 (Bug 560694, first released in 2.4.0) had removed
    this. Month-only and year-only pickers and the vertical 12-hour discrete
    clock stay out of the Tab order.
  - `BaseCombo`: clicking the drop button closes a popup that never received a
    Deactivate event.
  - `VTracker` no longer removes and re-adds its FocusIn filter while a FocusIn
    is being delivered. Before, when the focus could not be given (for example
    during `Shell.open`) and a focus listener moved the focus, the same FocusIn
    could be routed again and again, and the UI thread hung.
  - `DayEditorCalendarableItemControl` (CompositeTable) repaints only the arrow
    strip whose state changed.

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
    tests run with classic scroll bars (#740).

## Test status at the time of writing

- **`Java CI with Maven`** (jobs "Java 21 compile" and
  "remote-browser-cpu-junit"): green on run 46334985819 (2026-11-30). That run
  tested the merge ref of #767: `master` at `7e710bd91f0c` plus #767's change to
  one workflow file, which are the two parents of `ee5cc892e701` (the merge of
  #767). #768 was merged after that run.
  The workflow runs on pull requests, not on pushes to `master`. `CodeQL` and
  `Cross-repo SWT DOOP sparse storage Java 21` are green on the `master` push
  after #767 (runs 46335723023 and 46335722855).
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
- **`SpinnerTests.testSpinnerSelection` on GTK3** (#773, a change to the test
  only). The test mapped its click point with `Spinner.toDisplay`. On GTK3 that
  mapping starts at the Spinner's increment button instead of the Spinner's top
  left corner, so every click point was mis-mapped; the first click, where
  the assertion stopped, landed outside the shell and reached no SWT control.
  The test now maps the point through the Spinner's parent and clicks only
  once SWT reports the Spinner under the pointer. The GTK3
  `Spinner.toDisplay` and `Display.map` behaviour itself is unchanged and is
  left to the SWT owner.
- **`Original CDateTime native Spinner stepper acceptance`** now builds SWT at
  `5b210df8be08` (#773), the commit that the shared receiver script
  expects. #770 had moved that script's pin without updating this workflow.
- **`Cross-repo SWT DOOP sparse storage Java 21`** (#764) compiles SWT's
  `VirtualItemStorage` at a pinned SWT commit and runs its 7 JUnit 5 tests. In
  `master` run 46290357444 all 7 tests passed, but the report check failed
  because of the console launcher's `name()` test names; #767 fixed the check.
- **`Nebula Grid viewport contracts (GTK3)`**, on the last head of #760 (run
  46269946029): viewport job 910 tests with 1 failure; original job 897 tests
  with 8 failures. On `master` content before #760 (run 46217491512) the jobs
  had 14 failures and 1 error, and 24 failures and 4 errors.
  - Left to the owner: `GridNativeLook_Test` in the viewport job, and
    `GridScrollAnchor_Test` (7) and `GridGCProxyDeviceRegion_Test`, which are
    viewport-only, in the original-mode job.
  - Later runs of this workflow are not summarised here.
- Several of the pull requests listed above (for example #661, #703, #759 and
  #768)
  say in their descriptions that some native or full-reactor tests had not run
  when the description was written. The CI state of `master` is the one given
  in this section.
