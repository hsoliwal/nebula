/*******************************************************************************
 * Copyright (c) 2006 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    chris.gross@us.ibm.com    - initial API and implementation
 *    Chuck.Mastrandrea@sas.com - wordwrapping in bug 222280
 *    smcduff@hotmail.com       - wordwrapping in bug 222280
 *    Claes Rosell<claes.rosell@solme.se> - rowspan in bug 272384
 *    Marco Maccaferri<macca@maccasoft.com> - fixed arrow scrolling in bug 294767
 *    higerinbeijing@gmail.com . fixed selectionEvent.item in bug 286617
 *    balarkrishnan@yahoo.com - fix in bug 298684
 *    Enrico Schnepel<enrico.schnepel@randomice.net> - new API in 238729, bugfix in 294952, 322114
 *    Benjamin Bortfeldt<bbortfeldt@gmail.com> - new tooltip support in 300797
 *    Thomas Halm <thha@fernbach.com> - bugfix in 315397
 *    Justin Dolezy <justin@neckdiagrams.com> - bugfix in 316598
 *    Cosmin Ghita <cghita@ansis.eu> - bugfix in 323687
 *    Pinard-Legry Guilhaume <guilhaume_pl@yahoo.fr> - bugfix in 267057
 *    Thorsten Schenkel <thorsten.schenkel@compeople.de> - bugfix in 356803
 *    Mirko Paturzo <mirko.paturzo@exeura.eu> - improvement (bugfix in 419928)
 *    Hitesh Soliwal (Synexia) - viewport mode, header overflow under the rows, default-mode fixes of upstream defects
 *******************************************************************************/
package org.eclipse.nebula.widgets.grid;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.Vector;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import java.util.logging.Logger;

import org.eclipse.nebula.widgets.grid.internal.DefaultBottomLeftRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultColumnGroupHeaderRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultDropPointRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultEmptyColumnFooterRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultEmptyColumnHeaderRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultEmptyRowHeaderRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultFocusRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultInsertMarkRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultRowHeaderRenderer;
import org.eclipse.nebula.widgets.grid.internal.DefaultTopLeftRenderer;
import org.eclipse.nebula.widgets.grid.internal.GridToolTip;
import org.eclipse.nebula.widgets.grid.internal.IScrollBarProxy;
import org.eclipse.nebula.widgets.grid.internal.NullScrollBarProxy;
import org.eclipse.nebula.widgets.grid.internal.ScrollBarProxyAdapter;
import org.eclipse.nebula.widgets.grid.model.HeapGrowth;
import org.eclipse.nebula.widgets.grid.model.RowGrouping;
import org.eclipse.nebula.widgets.grid.model.RowPermutation;
import org.eclipse.nebula.widgets.grid.model.RowStateLanes;
import org.eclipse.nebula.widgets.grid.model.RowView;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.accessibility.ACC;
import org.eclipse.swt.accessibility.Accessible;
import org.eclipse.swt.accessibility.AccessibleAdapter;
import org.eclipse.swt.accessibility.AccessibleControlAdapter;
import org.eclipse.swt.accessibility.AccessibleControlEvent;
import org.eclipse.swt.accessibility.AccessibleEvent;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.DropTargetListener;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.FocusListener;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseListener;
import org.eclipse.swt.events.MouseTrackListener;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.events.TreeEvent;
import org.eclipse.swt.events.TreeListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.ScrollBar;

/**
 * The Grid widget is a spreadsheet/table component that offers features not
 * currently found in the base SWT Table. Features include cell selection,
 * column grouping, column spanning, row headers, and more.
 * <p>
 * The item children that may be added to instances of this class must be of
 * type {@code GridItem}.
 * </p>
 * <dl>
 * <dt><b>Styles:</b></dt>
 * <dd>SWT.SINGLE, SWT.MULTI, SWT.NO_FOCUS, SWT.CHECK, SWT.VIRTUAL</dd>
 * <dt><b>Events:</b></dt>
 * <dd>Selection, DefaultSelection</dd>
 * </dl>
 *
 * @author chris.gross@us.ibm.com
 * @author Mirko Paturzo <mirko.paturzo@exeura.eu>
 *
 */
public class Grid extends Canvas {
	/** The package's logger (brief rule 22: java.util.logging only). */
	private static final Logger LOG = Logger.getLogger("org.eclipse.nebula.widgets.grid");


	/**
	 * Cached default font of Control.getFont.
	 */
	private Font defaultFont;

	// TODO: figure out better way to allow renderers to trigger events
	// TODO: scroll as necessary when performing drag select (current strategy ok)
	// TODO: need to refactor the way the range select remembers older selection
	// TODO: remember why i decided i needed to refactor the way the range select
	// remembers older selection
	// TODO: need to alter how column drag selection works to allow selection of
	// spanned cells
	// TODO: JAVADOC!
	// Column freezing: the supported case is a single frozen first column
	// via GridColumn#setFixed(true). See GridFrozenFirstColumnSnippet.

	// TODO: Performance - need to cache top index

	/**
	 * @return {@link DataVisualizer}
	 */
	public DataVisualizer getDataVisualizer() {
		return dataVisualizer;
	}

	/**
	 * Returns whether the data visualizer is one of the Grid's own (item keyed or row
	 * addressed). Their row spans and payloads are known to the Grid; a custom
	 * DataVisualizer keeps the historical query paths.
	 */
	private boolean usesBuiltInDataVisualizer() {
		final Class<?> type = dataVisualizer.getClass();
		return type == GridItemDataVisualizer.class || type == GridRowAddressedItemDataVisualizer.class;
	}

	boolean usesIndexedRowSpans() {
		return usesBuiltInDataVisualizer();
	}

	void rowSpanChanged(final GridItem item, final int column, final int span) {
		if (usesIndexedRowSpans()) rowSpanIndex.update(item, column, span);
	}

	void rowSpanOwnerDisposed(final GridItem item) {
		if (usesIndexedRowSpans()) rowSpanIndex.remove(item);
	}

	void rowSpanDataColumnInserted(final int column) {
		if (usesIndexedRowSpans()) rowSpanIndex.columnInserted(column);
	}

	void rowSpanDataColumnRemoved(final int column) {
		if (usesIndexedRowSpans()) rowSpanIndex.columnRemoved(column);
	}

	void rowSpanDataCleared() {
		if (usesIndexedRowSpans()) rowSpanIndex.clear();
	}

	int rowSpanPaintStart(final int firstVisibleIndex) {
		if (!usesIndexedRowSpans()) return firstVisibleIndex;
		final boolean[] visibleColumns = new boolean[columns.size()];
		for (final GridColumn column : columns) {
			if (0 <= column.index && column.index < visibleColumns.length) {
				visibleColumns[column.index] = column.isVisible();
			}
		}
		return rowSpanIndex.earliestCovering(firstVisibleIndex, visibleColumns);
	}

	int rowSpanIndexOwnerCount() {
		return usesIndexedRowSpans() ? rowSpanIndex.sparseOwnerCount() : 0;
	}

	/**
	 * Object holding the visible range
	 */
	public static class GridVisibleRange {
		private GridItem[] items = {};
		private GridColumn[] columns = {};

		/**
		 * @return the current items shown
		 */
		public GridItem[] getItems() {
			return items;
		}

		/**
		 * @return the current columns shown
		 */
		public GridColumn[] getColumns() {
			return columns;
		}
	}

	/**
	 * Clear simply all GridItems
	 */
	public void clearItems() {
		items.clear();
		rootItems.clear();
		rowSpanIndex.clear();
		clearDataRows();
		deselectAll();
		redraw();
	}

	/**
	 * Accessibility default action for column headers and column group headers.
	 */
	private static final String ACC_COLUMN_DEFAULT_ACTION = "Click";

	/**
	 * Accessibility default action for items.
	 */
	private static final String ACC_ITEM_DEFAULT_ACTION = "Double Click";

	/**
	 * Accessibility expand action for tree items.
	 */
	private static final String ACC_ITEM_ACTION_EXPAND = "Expand";

	/**
	 * Accessibility collapse action for tree items.
	 */
	private static final String ACC_ITEM_ACTION_COLLAPSE = "Collapse";

	/**
	 * Accessibility name for the column group header toggle button.
	 */
	private static final String ACC_TOGGLE_BUTTON_NAME = "Toggle Button";

	/**
	 * Alpha blending value used when drawing the dragged column header.
	 */
	private static final int COLUMN_DRAG_ALPHA = 128;

	/**
	 * Whether {@link #paintHeader(GC, int)} paints only the renderers that paint below their bounds
	 * ({@link IRenderer#getOverflowBelow()}): plane Z0, the header's overflow under the rows.
	 */
	private boolean underlayPass;

	/**
	 * Number of pixels below the header to draw the drop point.
	 */
	private static final int DROP_POINT_LOWER_OFFSET = 3;

	/**
	 * Horizontal scrolling increment, in pixels.
	 */
	private static final int HORZ_SCROLL_INCREMENT = 5;

	/**
	 * The area to the left and right of the column boundary/resizer that is still
	 * considered the resizer area. This prevents a user from having to be *exactly*
	 * over the resizer.
	 */
	private static final int COLUMN_RESIZER_THRESHOLD = 4;

	/**
	 * @see #COLUMN_RESIZER_THRESHOLD
	 */
	private static final int ROW_RESIZER_THRESHOLD = 3;

	/**
	 * The minimum width of a column header.
	 */
	private static final int MIN_COLUMN_HEADER_WIDTH = 20;
	/**
	 * The minimum height of a row header.
	 */
	private static final int MIN_ROW_HEADER_HEIGHT = 10;

	/**
	 * The number used when sizing the row header (i.e. size it for '1000')
	 * initially.
	 */
	// private static final int INITIAL_ROW_HEADER_SIZING_VALUE = 1000;

	/**
	 * The factor to multiply the current row header sizing value by when
	 * determining the next sizing value. Used for performance reasons.
	 */
	// private static final int ROW_HEADER_SIZING_MULTIPLIER = 10;

	/**
	 * Tracks whether the scroll values are correct. If not they will be recomputed
	 * in onPaint. This allows us to get a free ride on top of the OS's paint event
	 * merging to assure that we don't perform this expensive operation when
	 * unnecessary.
	 */
	private boolean scrollValuesObsolete = false;
	/* A native scrollbar update may reenter row queries through resize listeners. */
	private boolean updatingScrollbars;

	/**
	 * When this variable is true, the pack is based only on the visible lines on
	 * the screen.
	 */
	private boolean visibleLinesBasedColumnPack = false;

	/**
	 * All items in the table, not just root items. A virtual Grid starts with a sparse list; in the
	 * viewport mode it moves to the row tree when it becomes a tree (see
	 * {@link #materializeVirtualTableForTree()}).
	 */
	private List<GridItem> items;

	/**
	 * All root items.
	 */
	private final List<GridItem> rootItems = new ArrayList<>();

	/**
	 * List of selected items.
	 */
	/* the viewport mode marks each selected item's position: O(1) contains, add and remove */
	private final List<GridItem> selectedItems = !GridViewport.ENABLED ? new ArrayList<>()
			// a flat virtual Grid keeps its selection by row: selecting rows makes no item
			: (getStyle() & SWT.VIRTUAL) != 0 && rowSelectionByRow ? new GridRowSelection(this)
					: new GridSelectionList();

	/**
	 * Test switch, read when a Grid is made: false keeps a virtual Grid's selection as the item list
	 * of the earlier releases (the oracle of the row selection's differential test).
	 */
	static boolean rowSelectionByRow = true;

	/**
	 * Reference to the item in focus.
	 */
	private GridItem focusItem;

	private boolean cellSelectionEnabled = false;
	private boolean cellDragSelectionEnabled = true;

	/*
	 * the viewport mode counts each selected cell: O(1) contains for the paint and range selection; a
	 * flat virtual Grid keeps its cells as blocks of rows by columns: selecting cells makes no item
	 */
	private final List<Point> selectedCells = !GridViewport.ENABLED ? new ArrayList<>()
			: (getStyle() & SWT.VIRTUAL) != 0 && cellSelectionByBlocks ? new GridCellSelectionLanes(this)
					: new GridCellSelectionList();
	private final List<Point> selectedCellsBeforeRangeSelect = selectedCells instanceof GridCellSelectionLanes
			? new GridCellSelectionLanes(this)
			: new ArrayList<>();

	/**
	 * Test switch, read when a Grid is made: false keeps a virtual Grid's selected cells as the point
	 * list of the earlier releases (the oracle of the cell selection's differential test).
	 */
	static boolean cellSelectionByBlocks = true;

	private boolean cellDragSelectionOccuring = false;
	private boolean cellRowDragSelectionOccuring = false;
	private boolean cellColumnDragSelectionOccuring = false;
	private boolean cellDragCTRL = false;
	private boolean followupCellSelectionEventOwed = false;

	private boolean cellSelectedOnLastMouseDown;
	private boolean cellRowSelectedOnLastMouseDown;
	private boolean cellColumnSelectedOnLastMouseDown;

	private GridColumn shiftSelectionAnchorColumn;

	private GridColumn focusColumn;

	private final List<GridColumn> selectedColumns = new ArrayList<>();

	/**
	 * This is the column that the user last navigated to, but may not be the
	 * focusColumn because that column may be spanned in the current row. This is
	 * only used in situations where the user has used the keyboard to navigate up
	 * or down in the table and the focusColumn has switched to a new column because
	 * the intended column (was maintained in this var) was spanned. The table will
	 * attempt to set focus back to the intended column during subsequent up/down
	 * navigations.
	 */
	private GridColumn intendedFocusColumn;

	/**
	 * List of table columns in creation/index order.
	 */
	private final List<GridColumn> columns = new ArrayList<>();

	/**
	 * List of the table columns in the order they are displayed.
	 */
	private final List<GridColumn> displayOrderedColumns = new ArrayList<>();

	/** The column lanes over {@link #displayOrderedColumns} (G6): widths and their prefix sums. */
	private final GridColumnMetrics columnMetrics = new GridColumnMetrics();

	/** The row state of the items (height, level, flags): the one store, items hold lane ids. */
	private final GridItemLanes itemLanes = new GridItemLanes();

	private GridColumnGroup[] columnGroups = {};

	/**
	 * Renderer to paint the top left area when both column and row headers are
	 * shown.
	 */
	private IRenderer topLeftRenderer = new DefaultTopLeftRenderer();

	/**
	 * Renderer to paint the bottom left area when row headers and column footers
	 * are shown
	 */
	private IRenderer bottomLeftRenderer = new DefaultBottomLeftRenderer();

	/**
	 * Renderer used to paint row headers.
	 */
	private IRenderer rowHeaderRenderer = new DefaultRowHeaderRenderer();

	/**
	 * Renderer used to paint empty column headers, used when the columns don't fill
	 * the horz space.
	 */
	private IRenderer emptyColumnHeaderRenderer = new DefaultEmptyColumnHeaderRenderer();

	/**
	 * Renderer used to paint empty column footers, used when the columns don't fill
	 * the horz space.
	 */
	private IRenderer emptyColumnFooterRenderer = new DefaultEmptyColumnFooterRenderer();

	/**
	 * Renderer used to paint empty cells to fill horz and vert space.
	 */
	private GridCellRenderer emptyCellRenderer = new DefaultEmptyCellRenderer();

	/**
	 * Renderer used to paint empty row headers when the rows don't fill the
	 * vertical space.
	 */
	private IRenderer emptyRowHeaderRenderer = new DefaultEmptyRowHeaderRenderer();

	/**
	 * Renderers the UI affordance identifying where the dragged column will be
	 * dropped.
	 */
	private final IRenderer dropPointRenderer = new DefaultDropPointRenderer();

	/**
	 * Renderer used to paint on top of an already painted row to denote focus.
	 */
	private IRenderer focusRenderer = new DefaultFocusRenderer();

	/**
	 * Are row headers visible?
	 */
	private boolean rowHeaderVisible = false;

	/**
	 * Are column headers visible?
	 */
	private boolean columnHeadersVisible = false;

	/**
	 * Are column footers visible?
	 */
	private boolean columnFootersVisible = false;

	/**
	 * Type of selection behavior. Valid values are SWT.SINGLE and SWT.MULTI.
	 */
	private GridSelectionType selectionType = GridSelectionType.SINGLE;

	/**
	 * True if selection highlighting is enabled.
	 */
	private boolean selectionEnabled = true;

	/**
	 * Default height of items. This value is used for <code>GridItem</code>s with a
	 * height of -1.
	 */
	private int itemHeight = 1;

	private boolean userModifiedItemHeight = false;

	/**
	 * Width of each row header.
	 */
	private int rowHeaderWidth = 0;

	/**
	 * The row header width is variable. The row header width gets larger as more
	 * rows are added to the table to ensure that the row header has enough room to
	 * display the longest string of numbers that display in the row header. This
	 * determination of how wide to make the row header is rather slow and therefore
	 * is only done at every 1000 items (or so). This variable remembers how many
	 * items were last computed and therefore when the number of items is greater
	 * than this value, we need to recalculate the row header width. See newItem().
	 */
	// private int lastRowHeaderWidthCalculationAt = 0;

	/**
	 * Height of each column header.
	 */
	private int headerHeight = 0;

	/**
	 * Height of each column footer
	 */
	private int footerHeight = 0;

	/**
	 * Tracks column groups already warned about spanning the fixed/scrollable
	 * boundary, so we only emit the warning once per group.
	 */
	private final Set<GridColumnGroup> warnedFixedGroups = new HashSet<>();

	/**
	 * True if mouse is hover on a column boundary and can resize the column.
	 */
	boolean hoveringOnColumnResizer = false;

	/**
	 * Reference to the column being resized.
	 */
	private GridColumn columnBeingResized;

	/**
	 * Are this <code>Grid</code>'s rows resizeable?
	 */
	private boolean rowsResizeable = false;

	/**
	 * Is the user currently resizing a column?
	 */
	private boolean resizingColumn = false;

	/**
	 * The mouse X position when the user starts the resize.
	 */
	private int resizingStartX = 0;

	/**
	 * The width of the column when the user starts the resize. This, together with
	 * the resizingStartX determines the current width during resize.
	 */
	private int resizingColumnStartWidth = 0;

	/**
	 * True if we're resizing the column to the right of a FILL column when dragging
	 * the FILL column's right edge (inverted resize). In this case, dragging right
	 * makes the column smaller, not larger.
	 */
	private boolean resizingInverted = false;

	private boolean hoveringOnRowResizer = false;
	private GridItem rowBeingResized;
	private boolean resizingRow = false;
	private int resizingStartY;
	private int resizingRowStartHeight;

	/**
	 * Reference to the column whose header is currently in a pushed state.
	 */
	private GridColumn columnBeingPushed;

	/**
	 * Is the user currently pushing a column header?
	 */
	private boolean pushingColumn = false;

	/**
	 * Is the user currently pushing a column header and hovering over that same
	 * header?
	 */
	private boolean pushingAndHovering = false;

	/**
	 * X position of the mouse when the user first pushes a column header.
	 */
	private int startHeaderPushX = 0;

	/**
	 * X position of the mouse when the user has initiated a drag. This is different
	 * than startHeaderPushX because the mouse is allowed some 'wiggle-room' until
	 * the header is put into drag mode.
	 */
	private int startHeaderDragX = 0;

	/**
	 * The current X position of the mouse during a header drag.
	 */
	private int currentHeaderDragX = 0;

	/**
	 * Are we currently dragging a column header?
	 */
	private boolean draggingColumn = false;

	private GridColumn dragDropBeforeColumn = null;

	private GridColumn dragDropAfterColumn = null;

	/**
	 * True if the current dragDropPoint is a valid drop point for the dragged
	 * column. This is false if the column groups are involved and a column is being
	 * dropped into or out of its column group.
	 */
	private boolean dragDropPointValid = true;

	/**
	 * Reference to the currently item that the mouse is currently hovering over.
	 */
	private GridItem hoveringItem;

	/**
	 * Reference to the column that the mouse is currently hovering over. Includes
	 * the header and all cells (all rows) in this column.
	 */
	private GridColumn hoveringColumn;

	private GridColumn hoveringColumnHeader;

	private GridColumnGroup hoverColumnGroupHeader;

	/**
	 * String-based detail of what is being hovered over in a cell. This allows a
	 * renderer to differentiate between hovering over different parts of the cell.
	 * For example, hovering over a checkbox in the cell or hovering over a tree
	 * node in the cell. The table does nothing with this string except to set it
	 * back in the renderer when its painted. The renderer sets this during its
	 * notify method (InternalWidget.HOVER) and the table pulls it back and
	 * maintains it so it can be set back when the cell is painted. The renderer
	 * determines what the hover detail means and how it affects painting.
	 */
	private String hoveringDetail = "";

	/**
	 * True if the mouse is hovering of a cell's text.
	 */
	private boolean hoveringOverText = false;

	/**
	 * Are the grid lines visible?
	 */
	private boolean linesVisible = true;

	/**
	 * Are tree lines visible?
	 */
	private boolean treeLinesVisible = true;

	/**
	 * Grid line color.
	 */
	private Color lineColor;

	/**
	 * Vertical scrollbar proxy.
	 * <p>
	 * Note:
	 * <ul>
	 * <li>{@link Grid#getTopIndex()} is the only method allowed to call
	 * vScroll.getSelection() (except #updateScrollbars() of course)</li>
	 * <li>{@link Grid#setTopIndex(int)} is the only method allowed to call
	 * vScroll.setSelection(int)</li>
	 * </ul>
	 */
	private IScrollBarProxy vScroll;

	/**
	 * Horizontal scrollbar proxy.
	 */
	private IScrollBarProxy hScroll;

	/**
	 * The number of GridItems whose visible = true. Maintained for performance
	 * reasons (rather than iterating over all items).
	 */
	private int currentVisibleItems = 0;

	/**
	 * Item selected when a multiple selection using shift+click first occurs. This
	 * item anchors all further shift+click selections.
	 */
	private GridItem shiftSelectionAnchorItem;

	private boolean columnScrolling = false;

	private int groupHeaderHeight;

	private Color cellHeaderSelectionBackground;

	/*
	 * The default cell header selection background, the one colour of that property the Grid made
	 * itself and therefore disposes. A colour given to setCellHeaderSelectionBackground belongs to
	 * the caller: stock disposes whatever colour is set when the Grid is disposed, and a shared colour
	 * such as Display.getSystemColor(SWT.COLOR_BLUE) was then disposed for the whole display (on GTK
	 * every later GC.setForeground of that system colour failed with "Argument not valid").
	 */
	private Color ownCellHeaderSelectionBackground;

	/**
	 * Dispose listener. This listener is removed during the dispose event to allow
	 * re-firing of the event.
	 */
	private Listener disposeListener;

	/**
	 * Internal viewport observers. They are deliberately package-private users
	 * of Grid state; public range-change API remains in GridVisibleRangeSupport.
	 */
	private final List<Runnable> viewportChangeListeners = new ArrayList<>();

	/** Installed sort/filter view (SWT.VIRTUAL flat Grids only); null = identity. */
	private RowPermutation rowPermutation;

	/** Installed grouping over {@link #rowPermutation}; null = none. */
	private RowGrouping rowGrouping;

	/** The applied view: {@link #rowGrouping} if set, else {@link #rowPermutation}. */
	private RowView rowView;

	/** {@link RowView#getVersion()} applied by the last refresh; -1 = none. */
	private int rowPermutationVersion = -1;

	/** Viewport event owed by a refresh that ran while the Grid was not visible. */
	private boolean viewportEventPending;

	/** Column window: x of each display-ordered column relative to the first (reused). */
	private int[] columnLeft = new int[1];

	/** Reused probe for {@code selectedCells.contains}: no Point per painted cell. */
	private final Point cellProbe = new Point(0, 0);

	/**
	 * Paint-local span plans, allocated only after the first relevant body/plane paint.
	 * The original Grid owns them; never make a per-row GridItem or a second SWT Control.
	 */
	private GridCellSpanManager bodySpanScratch, planeSpanScratch;
	/** Busy bits avoid aliasing across nested SWT.Paint/reentrant SetData callbacks. */
	private int spanScratchBusy;

	private GridCellSpanManager acquireSpanScratch() {
		if ((spanScratchBusy & 1) == 0) {
			spanScratchBusy |= 1;
			if (bodySpanScratch == null) bodySpanScratch = new GridCellSpanManager();
			bodySpanScratch.resetForPaint();
			return bodySpanScratch;
		}
		if ((spanScratchBusy & 2) == 0) {
			spanScratchBusy |= 2;
			if (planeSpanScratch == null) planeSpanScratch = new GridCellSpanManager();
			planeSpanScratch.resetForPaint();
			return planeSpanScratch;
		}
		// Preserve independent state for deeper native paint reentry, never share a busy plan.
		return new GridCellSpanManager();
	}

	private void releaseSpanScratch(final GridCellSpanManager plan) {
		plan.resetForPaint();
		if (plan == bodySpanScratch) spanScratchBusy &= ~1;
		else if (plan == planeSpanScratch) spanScratchBusy &= ~2;
	}

	/** Packed check lanes per column index (row view installed): checked, grayed, not checkable. */
	private RowStateLanes[] checkLanes = new RowStateLanes[0];
	static final int LANE_CHECKED = 0;
	static final int LANE_GRAYED = 1;
	static final int LANE_UNCHECKABLE = 2;

	/**
	 * Residency flag: the Grid may release cold {@code SWT.VIRTUAL} items (not painted by the
	 * latest paint, not selected, focused, hovered, marked, pinned or carrying
	 * {@code Widget.getData()}) least recently painted first, keeping their payload by model row
	 * and restoring it without another {@code SWT.SetData}. Item identity is then not stable.
	 *
	 * @since 1.3
	 */
	public static final int RESIDENCY_EVICT_COLD = 1;

	/** Rows populated ahead of the viewport after a paint (0 = off, the historic behaviour). */
	private int prefetchRows;

	/** Paint epoch of the scheduled prefetch; -1 cancels a changed request until the next paint. */
	private int prefetchEpoch = -1;

	/** Rows populated by prefetch (package-private counter for tests and benches). */
	int prefetchedRows;

	/** True while prefetch populates rows outside the viewport: their setters need no redraw. */
	private boolean prefetching;

	private static final int PREFETCH_BATCH = 8;

	/** Residency flags (0 = every materialized item is pinned, the historic behaviour). */
	private int residencyFlags;

	/** Materialized items kept before cold ones are released. */
	private int residencyCapacity = Integer.MAX_VALUE;

	/** Paint counter for the LRU stamps (masked to 31 bits). */
	private int paintEpoch = 1;

	/** Warm payloads of released rows, paged by model row: {itemState, visualizerPayload}. */
	private Object[][] residentPages = new Object[0][];

	/** Reused scratch for eviction: (stamp << 32 | slot). */
	private long[] evictionScratch = new long[0];

	/** Rows released and SetData calls avoided by restores (package-private, for tests/benches). */
	int residencyReleased;
	int residencyRestored;

	/** Number of leading items frozen below the column header (pinned plane). */
	private int pinnedTopRows;

	/** Number of trailing items frozen above the column footer (pinned plane). */
	private int pinnedBottomRows;

	/** Opt-in ancestor headers of a tree; independent of the flat Grid's pinned-row plane. */
	private boolean stickyAncestorRows;
	/** Reused primitive row indices: nearest ancestor first, root last. */
	private int[] stickyAncestorPath = new int[4];
	private int stickyAncestorDepth;
	/** Stable, reusable item-identity snapshot during a possibly reentrant paint. */
	private GridItem[] stickyPaintItems = new GridItem[4];
	private boolean stickyPaintBusy;

	/** True while {@link #onPaint(PaintEvent)} runs. */
	private boolean painting;

	/** Item whose SWT.SetData callback is running, or null. */
	private GridItem virtualDataItem;

	/** Test switch: false restores the redraw of every item setter during paint-time SetData. */
	boolean setDataRedrawGuard = true;

	/**
	 * Plane mask bits for {@link #freezePlanes(int)}: each plane of the one Grid control is
	 * frozen independently (mirror of the SWT batch API with plane masks). An operation freezes
	 * only the plane it changes; the other planes keep painting.
	 */
	static final int PLANE_BODY = 1;
	/** Column header, group header, footer and pinned-row planes. */
	static final int PLANE_CHROME = 1 << 1;
	/** Scroll bar metrics (the native bars are only updated when this plane thaws). */
	static final int PLANE_SCROLLBARS = 1 << 2;

	/** Freeze depth per plane bit (index = bit number). */
	private final int[] planeDepth = new int[3];

	/** Planes with depth > 0, and planes whose invalidation is owed when they thaw. */
	private int frozenPlanes;
	private int pendingPlanes;

	/** A frame paint is scheduled for a thumb drag (at most one per frame). */
	private boolean dragFrameScheduled;

	/** @return whether a scroll-bar drag frame waits for its timer (tests settle after it) */
	boolean dragFramePending() {
		return dragFrameScheduled;
	}
	private boolean dragFrameHorizontal;
	private boolean dragFrameVertical;

	/** Reused frame task of a thumb drag: no allocation per drag event. */
	private final Runnable dragFrame = () -> {
		dragFrameScheduled = false;
		final boolean h = dragFrameHorizontal;
		final boolean v = dragFrameVertical;
		dragFrameHorizontal = false;
		dragFrameVertical = false;
		if (!isDisposed()) {
			if (v) {
				onScrollSelection(false);
			}
			if (h) {
				onScrollSelection(true);
			}
		}
	};

	/** Milliseconds per frame for thumb-drag body paints. */
	private static final int DRAG_FRAME_MS = 16;

	/** Body planes painted (package-private counter for tests and benches). */
	int bodyPaintCount;

	/** Top index drawn by the last body paint (origin of a blit scroll); -1 = unknown. */
	private int paintedTopIndex = -1;

	/** Test switch: false restores the full body redraw on vertical scrolling. */
	boolean blitScroll = true;

	/** Horizontal offset and frozen overlay drawn by the last body paint (origin of a horizontal blit). */
	private int paintedHScroll = -1;
	private boolean paintedOverlay;

	/** Horizontal scrolls served by a blit (package-private, for tests and benches). */
	int hBlitScrollCount;

	/** Vertical scrolls served by a blit (package-private, for tests and benches). */
	int blitScrollCount;

	/** Rows skipped because they lie outside the paint clip (package-private counter). */
	int paintCulledRows;

	/** Test switch: false forces the full column walk (the unmodified algorithm). */
	boolean columnWindowEnabled = true;

	/** Paint counters of the last paint (package-private, read by tests and benches). */
	int paintCellCount;
	int paintColumnVisits;


	/**
	 * The inplace tooltip.
	 */
	private GridToolTip inplaceToolTip;

	private Color backgroundColor;

	/**
	 * True if the widget is being disposed. When true, events are not fired.
	 */
	private boolean disposing = false;

	/**
	 * True if there is at least one tree node. This is used by accessibility and
	 * various places for optimization.
	 */
	private boolean isTree = false;

	/**
	 * True if there is at least one <code>GridItem</code> with an individual
	 * height. This value is only set to true in
	 * {@link GridItem#setHeight(int,boolean)} and it is never reset to false.
	 */
	boolean hasDifferingHeights = false;

	/**
	 * True if three is at least one cell spanning columns. This is used in various
	 * places for optimizatoin.
	 */
	private boolean hasSpanning = false;

	/**
	 * Index of first visible item. The value must never be read directly. It is
	 * cached and updated when appropriate. #getTopIndex should be called for every
	 * client (even internal callers). A value of -1 indicates that the value is old
	 * and will be recomputed.
	 *
	 * @see #bottomIndex
	 */
	int topIndex = -1;
	/**
	 * Index of last visible item. The value must never be read directly. It is
	 * cached and updated when appropriate. #getBottomIndex() should be called for
	 * every client (even internal callers). A value of -1 indicates that the value
	 * is old and will be recomputed.
	 * <p>
	 * Note that the item with this index is often only partly visible; maybe only a
	 * single line of pixels is visible. In extreme cases, bottomIndex may be the
	 * same as topIndex.
	 *
	 * @see #topIndex
	 */
	int bottomIndex = -1;

	/**
	 * Index of the first visible column. A value of -1 indicates that the value is
	 * old and will be recomputed.
	 */
	int startColumnIndex = -1;

	/**
	 * Index of the the last visible column. A value of -1 indicates that the value
	 * is old and will be recomputed.
	 */
	int endColumnIndex = -1;

	/**
	 * True if the last visible item is completely visible. The value must never be
	 * read directly. It is cached and updated when appropriate. #isShown() should
	 * be called for every client (even internal callers).
	 *
	 * @see #bottomIndex
	 */
	private boolean bottomIndexShownCompletely = false;

	/**
	 * Tooltip text - overriden because we have cell specific tooltips
	 */
	private String toolTipText = null;

	/**
	 * Flag that is set to true as soon as one image is set on any one item. This is
	 * used to mimic Table behavior that resizes the rows on the first image added.
	 * See imageSetOnItem.
	 */
	private boolean firstImageSet = false;

	/**
	 * Mouse capture flag. Used for inplace tooltips. This flag must be used to
	 * ensure that we don't setCapture(false) in situations where we didn't do
	 * setCapture(true). The OS (SWT?) will automatically capture the mouse for us
	 * during a drag operation.
	 */
	private boolean inplaceTooltipCapture;

	/**
	 * This is the tooltip text currently used. This could be the tooltip text for
	 * the currently hovered cell, or the general grid tooltip. See handleCellHover.
	 */
	private String displayedToolTipText;

	/**
	 * The height of the area at the top and bottom of the visible grid area in
	 * which scrolling is initiated while dragging over this Grid.
	 */
	private static final int DRAG_SCROLL_AREA_HEIGHT = 12;

	/**
	 * Threshold for the selection border used for drag n drop in mode
	 * (!{@link #dragOnFullSelection}}.
	 */
	private static final int SELECTION_DRAG_BORDER_THRESHOLD = 2;

	private boolean hoveringOnSelectionDragArea = false;

	private GridItem insertMarkItem = null;
	private GridColumn insertMarkColumn = null;
	private boolean insertMarkBefore = false;
	private final IRenderer insertMarkRenderer = new DefaultInsertMarkRenderer();
	private boolean sizeOnEveryItemImageChange;
	private boolean autoHeight = false;
	private boolean autoWidth = true;
	private boolean wordWrapRowHeader = false;

	private final DataVisualizer dataVisualizer;
	private final GridRowSpanIndex rowSpanIndex = new GridRowSpanIndex();

	private Listener defaultKeyListener;

	private boolean defaultKeyListenerEnabled = true;

	/**
	 * caching column orders improves grid rendering
	 */
	private int[] columnOrders;

	/**
	 * If true, when user types TAB the selection moved to the next line, and
	 * SHIFT-TAB move to the previous line
	 */
	private boolean moveOnTab = false;

	/**
	 * A range of rows in a <code>Grid</code>.
	 * <p>
	 * A row in this sense exists only for visible items (i.e. items with
	 * {@link GridItem#isVisible()} == true). Therefore, the items at 'startIndex'
	 * and 'endIndex' are always visible.
	 *
	 * @see Grid#getRowRange(int, int, boolean, boolean)
	 */
	private static class RowRange {
		/** index of first item in range */
		public int startIndex;
		/** index of last item in range */
		public int endIndex;
		/** number of rows (i.e. <em>visible</em> items) in this range */
		public int rows;
		/**
		 * height in pixels of this range (including horizontal separator between rows)
		 */
		public int height;
	}

	/**
	 * Row geometry mediation (see {@link GridViewport}); {@code null} when the Grid runs in the
	 * original mode.
	 */
	GridViewport viewport;

	/**
	 * Filters out unnecessary styles, adds mandatory styles and generally manages
	 * the style to pass to the super class.
	 *
	 * @param style user specified style.
	 * @return style to pass to the super class.
	 */
	private static int checkStyle(final int style) {
		final int mask = SWT.BORDER | SWT.LEFT_TO_RIGHT | SWT.RIGHT_TO_LEFT | SWT.H_SCROLL | SWT.V_SCROLL | SWT.SINGLE
				| SWT.MULTI | SWT.NO_FOCUS | SWT.CHECK | SWT.VIRTUAL;
		int newStyle = style & mask;
		newStyle |= SWT.DOUBLE_BUFFERED;
		if (GridViewport.ENABLED) {
			// a resize is a viewport delta (brief rule 24): the system keeps the pixels that stay and
			// invalidates what the resize exposes; onResize adds the bands anchored to an edge
			newStyle |= SWT.NO_REDRAW_RESIZE;
		}
		return newStyle;
	}

	/**
	 * Grid with generic DataVisualizer
	 *
	 * @param parent component
	 * @param style  grid style
	 */
	public Grid(final Composite parent, final int style) {
		this(new GridRowAddressedItemDataVisualizer(Display.getCurrent().getSystemColor(SWT.COLOR_WHITE),
				Display.getCurrent().getSystemColor(SWT.COLOR_BLACK), null), parent, style);
	}

	/**
	 * Constructs a new instance of this class given its parent and a style value
	 * describing its behavior and appearance.
	 * <p>
	 *
	 * @param dataVisualizer manage all data of grid and its items
	 * @param parent         a composite control which will be the parent of the new
	 *                       instance (cannot be null)
	 * @param style          the style of control to construct
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the parent
	 *                                      is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      parent</li>
	 *                                      </ul>
	 * @see SWT#SINGLE
	 * @see SWT#MULTI
	 */
	public Grid(final DataVisualizer dataVisualizer, final Composite parent, final int style) {
		super(parent, checkStyle(style));

		// the viewport mode keeps its items in a counted tree: row of an item, item of a row and the
		// rows' pixel extents are O(log n), and no structural change touches the other items
		this.items = (getStyle() & SWT.VIRTUAL) != 0
				? new GridVirtualItemList(this)
				: GridViewport.ENABLED ? new GridRowTree() : new ArrayList<>();
		this.dataVisualizer = dataVisualizer;

		// initialize drag & drop support
		setData("DEFAULT_DRAG_SOURCE_EFFECT", new GridDragSourceEffect(this));
		setData("DEFAULT_DROP_TARGET_EFFECT", new GridDropTargetEffect(this));

		topLeftRenderer.setDisplay(getDisplay());
		bottomLeftRenderer.setDisplay(getDisplay());
		rowHeaderRenderer.setDisplay(getDisplay());
		emptyColumnHeaderRenderer.setDisplay(getDisplay());
		emptyColumnFooterRenderer.setDisplay(getDisplay());
		emptyCellRenderer.setDisplay(getDisplay());
		dropPointRenderer.setDisplay(getDisplay());
		focusRenderer.setDisplay(getDisplay());
		emptyRowHeaderRenderer.setDisplay(getDisplay());
		insertMarkRenderer.setDisplay(getDisplay());

		setForeground(getDisplay().getSystemColor(SWT.COLOR_LIST_FOREGROUND));
		setLineColor(getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND));

		if ((style & SWT.MULTI) != 0) {
			selectionType = GridSelectionType.MULTI;
		}

		if (getVerticalBar() != null) {
			getVerticalBar().setVisible(false);
			vScroll = new ScrollBarProxyAdapter(getVerticalBar());
		} else {
			vScroll = new NullScrollBarProxy();
		}

		if (getHorizontalBar() != null) {
			getHorizontalBar().setVisible(false);
			hScroll = new ScrollBarProxyAdapter(getHorizontalBar());
		} else {
			hScroll = new NullScrollBarProxy();
		}

		scrollValuesObsolete = true;

		initListeners();
		initAccessible();

		estimate(sizingGC -> itemHeight = sizingGC.getFontMetrics().getHeight() + 2);

		final RGB sel = getDisplay().getSystemColor(SWT.COLOR_LIST_SELECTION).getRGB();
		final RGB white = getDisplay().getSystemColor(SWT.COLOR_WHITE).getRGB();

		final RGB cellSel = blend(sel, white, 50);

		cellHeaderSelectionBackground = new Color(cellSel);
		ownCellHeaderSelectionBackground = cellHeaderSelectionBackground;

		setDragDetect(false);
		if (GridViewport.ENABLED) {
			viewport = new GridViewport(this, items);
			viewport.applyLook();
		}
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public Color getBackground() {
		checkWidget();
		if (backgroundColor == null) {
			return getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND);
		}
		return backgroundColor;
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void setBackground(final Color color) {
		checkWidget();
		backgroundColor = color;
		dataVisualizer.setDefaultBackground(color);
		redraw();
	}

	/**
	 * Returns the background color of column and row headers when a cell in the row
	 * or header is selected.
	 *
	 * @return cell header selection background color
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public Color getCellHeaderSelectionBackground() {
		checkWidget();
		return cellHeaderSelectionBackground;
	}

	/**
	 * Sets the background color of column and row headers displayed when a cell in
	 * the row or header is selected.
	 *
	 * @param cellSelectionBackground color to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setCellHeaderSelectionBackground(final Color cellSelectionBackground) {
		checkWidget();
		if (Objects.equals(cellHeaderSelectionBackground, cellSelectionBackground)) {
			return;
		}
		cellHeaderSelectionBackground = cellSelectionBackground;
		redraw(); // the selected cells' headers show the new colour at once
	}

	/**
	 * Adds the listener to the collection of listeners who will be notified when
	 * the receiver's selection changes, by sending it one of the messages defined
	 * in the {@code SelectionListener} interface.
	 * <p>
	 * Cell selection events may have <code>Event.detail = SWT.DRAG</code> when the
	 * user is drag selecting multiple cells. A follow up selection event will be
	 * generated when the drag is complete.
	 *
	 * @param listener the listener which should be notified
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the
	 *                                      listener is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void addSelectionListener(final SelectionListener listener) {
		addTypedListener(listener, SWT.Selection, SWT.DefaultSelection);
	}

	/**
	 * Adds the listener to the collection of listeners who will be notified when
	 * the receiver's items changes, by sending it one of the messages defined in
	 * the {@code TreeListener} interface.
	 *
	 * @param listener the listener which should be notified
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the
	 *                                      listener is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see TreeListener
	 * @see #removeTreeListener
	 * @see org.eclipse.swt.events.TreeEvent
	 */
	public void addTreeListener(final TreeListener listener) {
		addTypedListener(listener, SWT.Expand, SWT.Collapse);
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public Point computeSize(final int wHint, final int hHint, final boolean changed) {
		checkWidget();

		Point prefSize = null;
		if (wHint == SWT.DEFAULT || hHint == SWT.DEFAULT) {
			prefSize = getTableSize();
			prefSize.x += 2 * getBorderWidth();
			prefSize.y += 2 * getBorderWidth();
		}

		int x = 0;
		int y = 0;

		if (wHint == SWT.DEFAULT) {
			x += prefSize.x;
			if (getVerticalBar() != null) {
				x += getVerticalBar().getSize().x;
			}
		} else {
			x = wHint;
		}

		if (hHint == SWT.DEFAULT) {
			y += prefSize.y;
			if (getHorizontalBar() != null) {
				y += getHorizontalBar().getSize().y;
			}
		} else {
			y = hHint;
		}

		return new Point(x, y);
	}

	/**
	 * Deselects the item at the given zero-relative index in the receiver. If the
	 * item at the index was already deselected, it remains deselected. Indices that
	 * are out of range are ignored.
	 * <p>
	 * If cell selection is enabled, all cells in the specified item are deselected.
	 *
	 * @param index the index of the item to deselect
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void deselect(final int index) {
		checkWidget();

		if (index < 0 || index > items.size() - 1) {
			return;
		}

		final GridRowSelection lanes = cellSelectionEnabled ? null : rowLanes();
		if (lanes != null) {
			lanes.deselectRow(index);
			redraw();
			return;
		}

		final GridItem item = items.get(index);

		if (!cellSelectionEnabled) {
			selectedItems.remove(item);
		} else {
			deselectCells(getCells(item));
		}
		redraw();
	}

	/**
	 * Deselects the items at the given zero-relative indices in the receiver. If
	 * the item at the given zero-relative index in the receiver is selected, it is
	 * deselected. If the item at the index was not selected, it remains deselected.
	 * The range of the indices is inclusive. Indices that are out of range are
	 * ignored.
	 * <p>
	 * If cell selection is enabled, all cells in the given range are deselected.
	 *
	 * @param start the start index of the items to deselect
	 * @param end   the end index of the items to deselect
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void deselect(final int start, final int end) {
		checkWidget();

		if (!cellSelectionEnabled) {
			final GridRowSelection lanes = rowLanes();
			if (lanes != null) {
				lanes.deselectRows(start, Math.min(end, items.size() - 1));
			} else {
				GridSelectionAtom.deselectRange(items, selectedItems, start, end);
			}
		} else if (!rowCells(start, end, false)) {
			for (int i = start; i <= end; i++) {
				if (i < 0) {
					continue;
				}
				if (i >= items.size()) {
					break;
				}
				deselectCells(getCells(items.get(i)));
			}
		}
		redraw();
	}

	/**
	 * Deselects the items at the given zero-relative indices in the receiver. If
	 * the item at the given zero-relative index in the receiver is selected, it is
	 * deselected. If the item at the index was not selected, it remains deselected.
	 * Indices that are out of range and duplicate indices are ignored.
	 * <p>
	 * If cell selection is enabled, all cells in the given items are deselected.
	 *
	 * @param indices the array of indices for the items to deselect
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the set of
	 *                                      indices is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void deselect(final int[] indices) {
		checkWidget();
		if (indices == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (!cellSelectionEnabled) {
			final GridRowSelection lanes = rowLanes();
			if (lanes != null) {
				for (final int index : indices) {
					if (index >= 0 && index < items.size()) {
						lanes.deselectRow(index);
					}
				}
			} else {
				GridSelectionAtom.deselectIndices(items, selectedItems, indices);
			}
		} else if (cellBlocks() != null) {
			for (final int index : indices) {
				if (index >= 0 && index < items.size()) {
					rowCells(index, index, false);
				}
			}
		} else {
			for (final int index : indices) {
				if (index >= 0 && index < items.size()) {
					deselectCells(getCells(items.get(index)));
				}
			}
		}
		redraw();
	}

	/**
	 * Deselects all selected items in the receiver. If cell selection is enabled,
	 * all cells are deselected.
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void deselectAll() {
		checkWidget();

		if (!cellSelectionEnabled) {
			selectedItems.clear();
			redraw();
		} else {
			deselectAllCells();
		}
	}

	/**
	 * Returns the column at the given, zero-relative index in the receiver. Throws
	 * an exception if the index is out of range. If no {@code GridColumn}s were
	 * created by the programmer, this method will throw {@code ERROR_INVALID_RANGE}
	 * despite the fact that a single column of data may be visible in the table.
	 * This occurs when the programmer uses the table like a list, adding items but
	 * never creating a column.
	 *
	 * @param index the index of the column to return
	 * @return the column at the given index
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_RANGE - if the index
	 *                                      is not between 0 and the number of
	 *                                      elements in the list minus 1
	 *                                      (inclusive)</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridColumn getColumn(final int index) {
		checkWidget();

		if (index < 0 || index > getColumnCount() - 1) {
			SWT.error(SWT.ERROR_INVALID_RANGE);
		}

		return columns.get(index);
	}

	/**
	 * Returns the column at the given point in the receiver or null if no such
	 * column exists. The point is in the coordinate system of the receiver.
	 *
	 * @param point the point used to locate the column
	 * @return the column at the given point
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the point
	 *                                      is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridColumn getColumn(final Point point) {
		return getColumn(null, point);
	}

	/**
	 * Returns the column at the given point and a known item in the receiver or
	 * null if no such column exists. The point is in the coordinate system of the
	 * receiver.
	 *
	 * @param item  a known GridItem
	 * @param point the point used to locate the column
	 * @return the column at the given point
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the point
	 *                                      is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	private GridColumn getColumn(GridItem item, final Point point) {
		checkWidget();
		if (point == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		final GridColumnMetrics lanes = columnLanes();
		GridColumn overThis = lanes != null
				? lanes.columnAt(point.x, rowHeaderVisible, rowHeaderWidth, isFixedOverlayActive(),
						getHScrollSelectionInPixels())
				: GridViewportProjection.columnAt(
				displayOrderedColumns,
				point.x,
				rowHeaderVisible,
				rowHeaderWidth,
				isFixedOverlayActive(),
				getHScrollSelectionInPixels());

		if (overThis == null) {
			return null;
		}

		if (hasSpanning) {
			// special logic for column spanning
			if (item == null) {
				item = getItem(point);
			}

			if (item != null) {
				final int displayColIndex = displayPosition(overThis);

				// track back all previous columns and check their spanning
				for (int i = 0; i < displayColIndex; i++) {
					if (!displayOrderedColumns.get(i).isVisible()) {
						continue;
					}

					final int colIndex = displayOrderedColumns.get(i).index;
					final int span = item.getColumnSpan(colIndex);

					if (i + span >= displayColIndex) {
						overThis = displayOrderedColumns.get(i);
						break;
					}
				}
			}
		}

		return overThis;
	}

	/**
	 * Returns the number of columns contained in the receiver. If no
	 * {@code GridColumn}s were created by the programmer, this value is zero,
	 * despite the fact that visually, one column of items may be visible. This
	 * occurs when the programmer uses the table like a list, adding items but never
	 * creating a column.
	 *
	 * @return the number of columns
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getColumnCount() {
		checkWidget();
		return columns.size();
	}

	/**
	 * Returns an array of zero-relative integers that map the creation order of the
	 * receiver's items to the order in which they are currently being displayed.
	 * <p>
	 * Specifically, the indices of the returned array represent the current visual
	 * order of the items, and the contents of the array represent the creation
	 * order of the items.
	 * </p>
	 * <p>
	 * Note: This is not the actual structure used by the receiver to maintain its
	 * list of items, so modifying the array will not affect the receiver.
	 * </p>
	 *
	 * @return the current visual order of the receiver's items
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int[] getColumnOrder() {
		checkWidget();
		if (columnOrders == null) {
			columnOrders = new int[columns.size()];
			int i = 0;
			for (final GridColumn col : displayOrderedColumns) {
				columnOrders[i] = col.index;
				i++;
			}
		}
		return columnOrders;
	}

	/**
	 * Returns the number of column groups contained in the receiver.
	 *
	 * @return the number of column groups
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getColumnGroupCount() {
		checkWidget();
		return columnGroups.length;
	}

	/**
	 * Returns an array of {@code GridColumnGroup}s which are the column groups in
	 * the receiver.
	 * <p>
	 * Note: This is not the actual structure used by the receiver to maintain its
	 * list of items, so modifying the array will not affect the receiver.
	 * </p>
	 *
	 * @return the column groups in the receiver
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridColumnGroup[] getColumnGroups() {
		checkWidget();
		final GridColumnGroup[] newArray = new GridColumnGroup[columnGroups.length];
		System.arraycopy(columnGroups, 0, newArray, 0, columnGroups.length);
		return newArray;
	}

	/**
	 * Returns the column group at the given, zero-relative index in the receiver.
	 * Throws an exception if the index is out of range.
	 *
	 * @param index the index of the column group to return
	 * @return the column group at the given index
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_RANGE - if the index
	 *                                      is not between 0 and the number of
	 *                                      elements in the list minus 1
	 *                                      (inclusive)</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridColumnGroup getColumnGroup(final int index) {
		checkWidget();

		if (index < 0 || index >= columnGroups.length) {
			SWT.error(SWT.ERROR_INVALID_RANGE);
		}

		return columnGroups[index];
	}

	/**
	 * Sets the order that the items in the receiver should be displayed in to the
	 * given argument which is described in terms of the zero-relative ordering of
	 * when the items were added.
	 *
	 * @param order the new order to display the items
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS -if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the item
	 *                                      order is null</li>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if the
	 *                                      order is not the same length as the
	 *                                      number of items, or if an item is listed
	 *                                      twice, or if the order splits a column
	 *                                      group</li>
	 *                                      </ul>
	 */
	public void setColumnOrder(final int[] order) {
		checkWidget();

		if (order == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (order.length != displayOrderedColumns.size()) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}

		final boolean[] seen = new boolean[displayOrderedColumns.size()];

		for (int i = 0; i < order.length; i++) {
			if (order[i] < 0 || order[i] >= displayOrderedColumns.size()) {
				SWT.error(SWT.ERROR_INVALID_ARGUMENT);
			}
			if (seen[order[i]]) {
				SWT.error(SWT.ERROR_INVALID_ARGUMENT);
			}
			seen[order[i]] = true;
		}

		if (columnGroups.length != 0 && GridViewport.UPSTREAM_FIXES) {
			// stock lets a finished group swallow the first column of the next one, so a group
			// of one column followed by another group fails a valid order (archived bug 330224,
			// UPSTREAM_DEFECTS.tsv D29): each group's columns must only be contiguous
			GridColumnGroup currentGroup = null;
			int colsInGroup = 0;
			for (final int element : order) {
				final GridColumn col = getColumn(element);
				if (colsInGroup > 0) {
					if (col.getColumnGroup() != currentGroup) {
						SWT.error(SWT.ERROR_INVALID_ARGUMENT);
					}
					colsInGroup--;
					continue;
				}
				currentGroup = col.getColumnGroup();
				colsInGroup = currentGroup == null ? 0 : currentGroup.getColumns().length - 1;
			}
		} else if (columnGroups.length != 0) {
			GridColumnGroup currentGroup = null;
			int colsInGroup = 0;

			for (final int element : order) {
				final GridColumn col = getColumn(element);

				if (currentGroup != null) {
					if (col.getColumnGroup() != currentGroup && colsInGroup > 0) {
						SWT.error(SWT.ERROR_INVALID_ARGUMENT);
					} else {
						colsInGroup--;
						if (colsInGroup <= 0) {
							currentGroup = null;
						}
					}
				} else if (col.getColumnGroup() != null) {
					currentGroup = col.getColumnGroup();
					colsInGroup = currentGroup.getColumns().length - 1;
				}
			}
		}

		final GridColumn[] cols = getColumns();
		boolean moved = false;
		for (int i = 0; i < order.length && !moved; i++) {
			moved = displayOrderedColumns.get(i) != cols[order[i]];
		}

		displayOrderedColumns.clear();

		for (final int element : order) {
			displayOrderedColumns.add(cols[element]);
		}
		columnOrderChanged();
		if (moved && GridViewport.UPSTREAM_FIXES) {
			// stock never invalidates here, so the window keeps the old column order until some
			// other paint (a header drag redraws); the moved columns repaint now. The same order
			// again paints nothing. A hidden Grid marks itself dirty instead (redraw()).
			redraw();
		}
	}

	/**
	 * This method is used for clearing columns displayed ordering cache
	 */
	private void clearDisplayOrderedCache() {
		columnOrders = null;
		columnMetrics.invalidate();
	}

	/* the display order changed (setColumnOrder, a header drag): the column lanes apply it as a delta */
	private void columnOrderChanged() {
		columnOrders = null;
		columnMetrics.reordered(displayOrderedColumns);
	}

	/**
	 * A column changed width, visibility, fixed state, detail or summary, or its group expanded or
	 * collapsed: the column lanes apply it as a delta (brief rule 24, viewport deltas).
	 *
	 * @param column the column
	 */
	void columnGeometryChanged(final GridColumn column) {
		columnMetrics.columnChanged(column);
	}

	/** The column set changed in a way the lanes cannot follow: rebuilt when next read. */
	void columnGeometryChanged() {
		columnMetrics.invalidate();
	}

	/** @return the column lanes (for tests; not rebuilt here) */
	GridColumnMetrics columnMetrics() {
		return columnMetrics;
	}

	/** @return the row state lanes of this Grid's items */
	GridItemLanes itemLanes() {
		return itemLanes;
	}

	/**
	 * @return the column lanes when they answer the column questions (G6: the viewport mode, no
	 *         negative width), else {@code null} for the stock scans
	 */
	private GridColumnMetrics columnLanes() {
		return GridViewport.ENABLED && columnMetrics.ready(displayOrderedColumns) ? columnMetrics : null;
	}

	/* the display position of a column (-1: none), O(1) from the column lanes (G6) */
	private int displayPosition(final GridColumn column) {
		final GridColumnMetrics lanes = columnLanes();
		return lanes != null ? lanes.positionOf(column) : displayOrderedColumns.indexOf(column);
	}

	/**
	 * Returns an array of {@code GridColumn}s which are the columns in the
	 * receiver. If no {@code GridColumn}s were created by the programmer, the array
	 * is empty, despite the fact that visually, one column of items may be visible.
	 * This occurs when the programmer uses the table like a list, adding items but
	 * never creating a column.
	 * <p>
	 * Note: This is not the actual structure used by the receiver to maintain its
	 * list of items, so modifying the array will not affect the receiver.
	 * </p>
	 *
	 * @return the items in the receiver
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridColumn[] getColumns() {
		checkWidget();
		return columns.toArray(new GridColumn[columns.size()]);
	}

	/**
	 * Returns the empty cell renderer.
	 *
	 * @return Returns the emptyCellRenderer.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridCellRenderer getEmptyCellRenderer() {
		checkWidget();
		return emptyCellRenderer;
	}

	/**
	 * Returns the empty column header renderer.
	 *
	 * @return Returns the emptyColumnHeaderRenderer.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public IRenderer getEmptyColumnHeaderRenderer() {
		checkWidget();
		return emptyColumnHeaderRenderer;
	}

	/**
	 * Returns the empty column footer renderer.
	 *
	 * @return Returns the emptyColumnFooterRenderer.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public IRenderer getEmptyColumnFooterRenderer() {
		checkWidget();
		return emptyColumnFooterRenderer;
	}

	/**
	 * Returns the empty row header renderer.
	 *
	 * @return Returns the emptyRowHeaderRenderer.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public IRenderer getEmptyRowHeaderRenderer() {
		checkWidget();
		return emptyRowHeaderRenderer;
	}

	/**
	 * Returns the externally managed horizontal scrollbar.
	 *
	 * @return the external horizontal scrollbar.
	 * @see #setHorizontalScrollBarProxy(IScrollBarProxy)
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	protected IScrollBarProxy getHorizontalScrollBarProxy() {
		checkWidget();
		return hScroll;
	}

	/**
	 * Returns the externally managed vertical scrollbar.
	 *
	 * @return the external vertical scrollbar.
	 * @see #setlVerticalScrollBarProxy(IScrollBarProxy)
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	protected IScrollBarProxy getVerticalScrollBarProxy() {
		checkWidget();
		return vScroll;
	}

	/**
	 * Gets the focus renderer.
	 *
	 * @return Returns the focusRenderer.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public IRenderer getFocusRenderer() {
		checkWidget();
		return focusRenderer;
	}

	/**
	 * Returns the height of the column headers. If this table has column groups,
	 * the returned value includes the height of group headers.
	 *
	 * @return height of the column header row
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getHeaderHeight() {
		checkWidget();
		return headerHeight();
	}

	/**
	 * Whether a column or group changed what its header or footer shows since the heights were
	 * last measured (default mode, {@code UPSTREAM_DEFECTS.tsv}): measured once, before the next
	 * use, however many changes came first.
	 */
	private boolean headerUnmeasured;
	private boolean footerUnmeasured;

	/** @return the header height, measured first when a header changed */
	private int headerHeight() {
		if (headerUnmeasured) {
			measureChrome();
		}
		return headerHeight;
	}

	/** @return the group header height, measured first when a header changed */
	private int groupHeaderHeight() {
		if (headerUnmeasured) {
			measureChrome();
		}
		return groupHeaderHeight;
	}

	/** @return the footer height, measured first when a footer changed */
	private int footerHeight() {
		if (footerUnmeasured) {
			measureChrome();
		}
		return footerHeight;
	}

	/**
	 * A column or column group changed what its header shows (text, image, font, word wrap,
	 * renderer, or a width its word-wrapped header depends on): the header height is measured
	 * again before it is next used. The original mode keeps stock Nebula's stale height.
	 */
	void headerContentChanged() {
		if (GridViewport.UPSTREAM_FIXES && !isDisposed()) {
			headerUnmeasured = true;
			redraw();
		}
	}

	/** As {@link #headerContentChanged()}, for a column footer. */
	void footerContentChanged() {
		if (GridViewport.UPSTREAM_FIXES && !isDisposed()) {
			footerUnmeasured = true;
			redraw();
		}
	}

	private void measureChrome() {
		final int header = headerHeight;
		final int group = groupHeaderHeight;
		final int footer = footerHeight;
		if (headerUnmeasured) {
			headerUnmeasured = false;
			computeHeaderHeight();
		}
		if (footerUnmeasured) {
			footerUnmeasured = false;
			estimate(this::computeFooterHeight);
		}
		if (header != headerHeight || group != groupHeaderHeight || footer != footerHeight) {
			scrollValuesObsolete = true;
			topIndex = -1;
			bottomIndex = -1;
			viewportEventPending = true;
		}
	}

	/**
	 * Cached default font of Control.getFont
	 *
	 * @see org.eclipse.swt.widgets.Control#getFont()
	 */
	@Override
	public Font getFont() {
		if (defaultFont == null) {
			defaultFont = super.getFont();
		}
		return defaultFont;
	}

	/**
	 * Returns the height of the column footers.
	 *
	 * @return height of the column footer row
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getFooterHeight() {
		checkWidget();
		return footerHeight();
	}

	/**
	 * Returns the height of the column group headers.
	 *
	 * @return height of column group headers
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getGroupHeaderHeight() {
		checkWidget();
		return groupHeaderHeight();
	}

	/**
	 * Returns {@code true} if the receiver's header is visible, and {@code false}
	 * otherwise.
	 *
	 * @return the receiver's header's visibility state
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean getHeaderVisible() {
		checkWidget();
		return columnHeadersVisible;
	}

	/**
	 * Returns {@code true} if the receiver's footer is visible, and {@code false}
	 * otherwise
	 *
	 * @return the receiver's footer's visibility state
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean getFooterVisible() {
		checkWidget();
		return columnFootersVisible;
	}

	/**
	 * Returns the item at the given, zero-relative index in the receiver. Throws an
	 * exception if the index is out of range.
	 *
	 * @param index the index of the item to return
	 * @return the item at the given index
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_RANGE - if the index
	 *                                      is not between 0 and the number of
	 *                                      elements in the list minus 1
	 *                                      (inclusive)</li> *
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridItem getItem(final int index) {
		checkWidget();

		if (index < 0 || index >= items.size()) {
			SWT.error(SWT.ERROR_INVALID_RANGE);
		}

		return items.get(index);
	}

	/**
	 * Returns the item at the given point in the receiver or null if no such item
	 * exists. The point is in the coordinate system of the receiver.
	 *
	 * @param point the point used to locate the item
	 * @return the item at the given point
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the point
	 *                                      is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridItem getItem(final Point point) {
		checkWidget();

		if (point == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (point.x < 0 || point.x > getClientArea().width) {
			return null;
		}

		final Point p = new Point(point.x, point.y);

		int y2 = 0;

		if (columnHeadersVisible) {
			if (p.y <= headerHeight()) {
				return null;
			}
			y2 += headerHeight();
		}

		final int stickyRow = stickyAncestorRowAt(p.y);
		if (stickyRow >= 0) {
			return items.get(stickyRow);
		}
		final int pinnedRow = pinnedRowAt(p.y);
		if (pinnedRow >= 0) {
			return items.get(pinnedRow);
		}

		GridItem itemToReturn = null;

		int row = getTopIndex();
		if (rowsIndexed()) {
			itemToReturn = viewport.itemAt(row, p.y - y2, getClientArea().height - y2);
			row = items.size(); // the walk below has no row left to visit
		}
		while (row < items.size() && y2 <= getClientArea().height) {
			final GridItem currItem = items.get(row);
			if (currItem.isVisible()) {
				final int currItemHeight = currItem.getHeight();

				if (p.y >= y2 && p.y < y2 + currItemHeight + 1) {
					itemToReturn = currItem;
					break;
				}

				y2 += currItemHeight + 1;
			}
			row++;
		}

		if (hasSpanning) {
			if (itemToReturn != null) {
				final int itemIndex = getIndexOfItem(itemToReturn);

				final GridColumn gridColumn = getColumn(itemToReturn, point);
				final int displayColIndex = displayPosition(gridColumn);

				// track back all previous columns and check their spanning
				int indexNextItemToCheck = 0;
				for (int i = 0; i < itemIndex; i++) {
					if (i < indexNextItemToCheck) {
						continue;
					}
					final GridItem gridItem = this.getItem(i);
					if (gridItem.isVisible() == false) {
						continue;
					}
					final int span = gridItem.getRowSpan(displayColIndex);

					if (i + span >= itemIndex) {
						itemToReturn = gridItem;
						break;
					}
					indexNextItemToCheck = i + span + 1;
				}
			}
		}

		return itemToReturn;
	}

	/**
	 * Returns the number of items contained in the receiver.
	 *
	 * @return the number of items
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getItemCount() {
		checkWidget();
		return items.size();
	}

	/**
	 * Returns the default height of the items in this <code>Grid</code>. See
	 * {@link #setItemHeight(int)} for details.
	 *
	 * <p>
	 * IMPORTANT: The Grid's items need not all have the height returned by this
	 * method, because an item's height may have been changed by calling
	 * {@link GridItem#setHeight(int)}.
	 *
	 * @return default height of items
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see #setItemHeight(int)
	 */
	public int getItemHeight() {
		checkWidget();
		return itemHeight;
	}

	/**
	 * Sets the default height for this <code>Grid</code>'s items. When this method
	 * is called, all existing items are resized to the specified height and items
	 * created afterwards will be initially sized to this height.
	 * <p>
	 * As long as no default height was set by the client through this method, the
	 * preferred height of the first item in this <code>Grid</code> is used as a
	 * default for all items (and is returned by {@link #getItemHeight()}).
	 *
	 * @param height default height in pixels
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if the
	 *                                      height is < 1</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 *
	 * @see GridItem#getHeight()
	 * @see GridItem#setHeight(int)
	 */
	public void setItemHeight(final int height) {
		checkWidget();
		if (height < 1) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		itemHeight = height;
		if (viewport != null) {
			viewport.rowsChanged();
		}
		userModifiedItemHeight = true;
		if (GridViewport.UPSTREAM_FIXES) {
			// every row gets the same height at once; stock's setHeight per item asked for the
			// visible range with half the rows updated and kept that bottom index (D36), O(n) each
			if (rowTree() != null) {
				// the lanes: every item's height in one fill, every visible row's extent (rows nobody
				// has read included) in one pass over the row tree; no call per item (O(n), tight)
				itemLanes.fillHeights(height);
				rowTree().setVisibleExtent(height + 1);
			} else {
				for (final GridItem item : materializedItems()) {
					item.initializeHeight(height);
					viewport.rowChanged(item);
				}
			}
			// the top row stays, as stock keeps it; the bottom row follows from the new heights
			bottomIndex = -1;
		} else {
			for (final GridItem item : materializedItems()) {
				item.setHeight(height);
			}
		}
		hasDifferingHeights = false;
		setScrollValuesObsolete();
		redraw();
	}

	/**
	 * Returns true if the rows are resizable.
	 *
	 * @return the row resizeable state
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see #setRowsResizeable(boolean)
	 */
	public boolean getRowsResizeable() {
		checkWidget();
		return rowsResizeable;
	}

	/**
	 * Sets the rows resizeable state of this <code>Grid</code>. The default is
	 * 'false'.
	 * <p>
	 * If a row in a <code>Grid</code> is resizeable, then the user can
	 * interactively change its height by dragging the border of the row header.
	 * <p>
	 * Note that for rows to be resizable the row headers must be visible.
	 *
	 * @param rowsResizeable true if this <code>Grid</code>'s rows should be
	 *                       resizable
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see #setRowHeaderVisible(boolean)
	 */
	public void setRowsResizeable(final boolean rowsResizeable) {
		checkWidget();
		this.rowsResizeable = rowsResizeable;
	}

	/**
	 * Returns a (possibly empty) array of {@code GridItem}s which are the items in
	 * the receiver.
	 * <p>
	 * Note: This is not the actual structure used by the receiver to maintain its
	 * list of items, so modifying the array will not affect the receiver.
	 * </p>
	 *
	 * @return the items in the receiver
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridItem[] getItems() {
		checkWidget();
		if (items instanceof GridVirtualItemList) {
			final GridItem[] result = new GridItem[items.size()];
			for (int i = 0; i < result.length; i++) {
				result[i] = items.get(i);
			}
			return result;
		}
		return items.toArray(new GridItem[items.size()]);
	}

	/**
	 * Returns the index of the given item in the grid.
	 *
	 * @param item the grid item
	 * @return the index of the item
	 */
	public int getIndexOfItem(final GridItem item) {
		checkWidget();

		return item.getRowIndex();
	}

	/**
	 * Returns the line color.
	 *
	 * @return Returns the lineColor.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public Color getLineColor() {
		checkWidget();
		return lineColor;
	}

	/**
	 * Returns true if the lines are visible.
	 *
	 * @return Returns the linesVisible.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean getLinesVisible() {
		checkWidget();
		return linesVisible;
	}

	/**
	 * Returns true if the tree lines are visible.
	 *
	 * @return Returns the treeLinesVisible.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean getTreeLinesVisible() {
		checkWidget();
		return treeLinesVisible;
	}

	/**
	 * Returns the next visible item in the table.
	 *
	 * @param item item, or {@code null} for the first visible item
	 * @return next visible item or null
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridItem getNextVisibleItem(final GridItem item) {
		checkWidget();

		int index = item == null && GridViewport.UPSTREAM_FIXES ? -1 : item.getRowIndex();
		if (viewport != null && !usesSparseVirtualItems() && index >= -1 && index < items.size()) {
			return viewport.nextVisibleItem(index + 1);
		}
		if (items.size() == index + 1) {
			return null;
		}

		GridItem nextItem = items.get(index + 1);

		while (!nextItem.isVisible()) {
			index++;
			if (items.size() == index + 1) {
				return null;
			}

			nextItem = items.get(index + 1);
		}

		return nextItem;
	}

	/**
	 * Returns the previous visible item in the table. Passing null for the item
	 * will return the last visible item in the table.
	 *
	 * @param item item or null
	 * @return previous visible item or if item==null last visible item
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridItem getPreviousVisibleItem(final GridItem item) {
		checkWidget();

		int index = 0;
		if (item == null) {
			index = items.size();
		} else {
			index = item.getRowIndex();
			if (index <= 0) {
				return null;
			}
		}
		if (viewport != null && !usesSparseVirtualItems() && index >= 1 && index <= items.size()) {
			return viewport.previousVisibleItem(index - 1);
		}

		GridItem prevItem = items.get(index - 1);

		while (!prevItem.isVisible()) {
			index--;
			if (index == 0) {
				return null;
			}

			prevItem = items.get(index - 1);
		}

		return prevItem;
	}

	/**
	 * Returns the previous visible column in the table.
	 *
	 * @param column column, or {@code null} for the last visible column
	 * @return previous visible column or null
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridColumn getPreviousVisibleColumn(final GridColumn column) {
		checkWidget();

		// stock fails with an IndexOutOfBoundsException for null (UPSTREAM_DEFECTS.tsv)
		int index = column == null && GridViewport.UPSTREAM_FIXES ? displayOrderedColumns.size()
				: displayPosition(column);

		if (index == 0) {
			return null;
		}

		index--;

		GridColumn previous = displayOrderedColumns.get(index);

		while (!previous.isVisible()) {
			if (index == 0) {
				return null;
			}

			index--;
			previous = displayOrderedColumns.get(index);
		}

		return previous;
	}

	/**
	 * Returns the next visible column in the table.
	 *
	 * @param column column
	 * @return next visible column or null
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridColumn getNextVisibleColumn(final GridColumn column) {
		checkWidget();

		int index = displayPosition(column);

		if (index == displayOrderedColumns.size() - 1) {
			return null;
		}

		index++;

		GridColumn next = displayOrderedColumns.get(index);

		while (!next.isVisible()) {
			if (index == displayOrderedColumns.size() - 1) {
				return null;
			}

			index++;
			next = displayOrderedColumns.get(index);
		}

		return next;
	}

	/**
	 * Returns the number of root items contained in the receiver.
	 *
	 * @return the number of items
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getRootItemCount() {
		checkWidget();
		return usesSparseVirtualItems() ? items.size() : roots().size();
	}

	/**
	 * Returns a (possibly empty) array of {@code GridItem}s which are the root
	 * items in the receiver.
	 * <p>
	 * Note: This is not the actual structure used by the receiver to maintain its
	 * list of items, so modifying the array will not affect the receiver.
	 * </p>
	 *
	 * @return the root items in the receiver
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridItem[] getRootItems() {
		checkWidget();
		if (usesSparseVirtualItems()) {
			return getItems();
		}
		final List<GridItem> roots = roots();
		return roots.toArray(new GridItem[roots.size()]);
	}

	/**
	 * Returns the root item at the given index.
	 *
	 * @param index the index of the root item
	 * @return the root item at the specified index
	 */
	public GridItem getRootItem(final int index) {
		checkWidget();
		if (usesSparseVirtualItems()) {
			return getItem(index);
		}
		final List<GridItem> roots = roots();
		if (index < 0 || index >= roots.size()) {
			SWT.error(SWT.ERROR_INVALID_RANGE);
		}
		return roots.get(index);
	}

	/**
	 * Gets the row header renderer.
	 *
	 * @return Returns the rowHeaderRenderer.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public IRenderer getRowHeaderRenderer() {
		checkWidget();
		return rowHeaderRenderer;
	}

	/**
	 * Returns a array of {@code GridItem}s that are currently selected in the
	 * receiver. The order of the items is unspecified. An empty array indicates
	 * that no items are selected.
	 * <p>
	 * Note: This is not the actual structure used by the receiver to maintain its
	 * selection, so modifying the array will not affect the receiver.
	 * <p>
	 * If cell selection is enabled, any items which contain at least one selected
	 * cell are returned.
	 *
	 * @return an array representing the selection
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridItem[] getSelection() {
		checkWidget();

		if (!cellSelectionEnabled) {
			return selectedItems.toArray(new GridItem[selectedItems.size()]);
		} else {
			final Vector<GridItem> items = new Vector<>();
			final int itemCount = getItemCount();
			if (selectedCells instanceof GridCellSelectionLanes && ((GridCellSelectionLanes) selectedCells).keepsBlocks()) {
				// the rows of the cells, each once, in the order of their first cell: no point made
				for (final int row : ((GridCellSelectionLanes) selectedCells).rowsInOrder()) {
					if (row < itemCount) {
						items.add(getItem(row));
					}
				}
				return items.toArray(new GridItem[] {});
			}

			for (final Point cell : selectedCells) {
				if (cell.y >= 0 && cell.y < itemCount) {
					final GridItem item = getItem(cell.y);
					if (!items.contains(item)) {
						items.add(item);
					}
				}
			}
			return items.toArray(new GridItem[] {});
		}
	}

	/**
	 * Returns the number of selected items contained in the receiver. If cell
	 * selection is enabled, the number of items with at least one selected cell are
	 * returned.
	 *
	 * @return the number of selected items
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getSelectionCount() {
		checkWidget();

		if (!cellSelectionEnabled) {
			return selectedItems.size();
		} else {
			final int[] rows = selectedCellRows();
			if (rows != null) {
				return rows.length;
			}
			final Vector<GridItem> items = new Vector<>();
			for (final Point cell : selectedCells) {
				final GridItem item = getItem(cell.y);
				if (!items.contains(item)) {
					items.add(item);
				}
			}
			return items.size();
		}
	}

	/**
	 * Returns the number of selected cells contained in the receiver.
	 *
	 * @return the number of selected cells
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getCellSelectionCount() {
		checkWidget();
		return selectedCells.size();
	}

	/**
	 * Returns the zero-relative index of the item which is currently selected in
	 * the receiver, or -1 if no item is selected. If cell selection is enabled,
	 * returns the index of first item that contains at least one selected cell.
	 *
	 * @return the index of the selected item
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getSelectionIndex() {
		checkWidget();

		if (!cellSelectionEnabled) {
			if (selectedItems.size() == 0) {
				return -1;
			}
			final GridRowSelection lanes = rowLanes();
			if (lanes != null) {
				return lanes.rowAt(0);
			}

			return selectedItems.get(0).getRowIndex();
		} else {
			if (selectedCells.size() == 0) {
				return -1;
			}

			return selectedCells.get(0).y;
		}
	}

	/**
	 * Returns the zero-relative indices of the items which are currently selected
	 * in the receiver. The order of the indices is unspecified. The array is empty
	 * if no items are selected.
	 * <p>
	 * Note: This is not the actual structure used by the receiver to maintain its
	 * selection, so modifying the array will not affect the receiver.
	 * <p>
	 * If cell selection is enabled, returns the indices of any items which contain
	 * at least one selected cell.
	 *
	 * @return the array of indices of the selected items
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int[] getSelectionIndices() {
		checkWidget();

		if (!cellSelectionEnabled) {
			if (items instanceof GridRowTree) {
				return ((GridRowTree) items).rowsOf(selectedItems);
			}
			final GridRowSelection lanes = rowLanes();
			if (lanes != null) {
				return lanes.rowsInOrder();
			}
			final int[] indices = new int[selectedItems.size()];
			int i = 0;
			for (final GridItem item : selectedItems) {
				indices[i] = item.getRowIndex();
				i++;
			}
			return indices;
		} else {
			final int[] rows = selectedCellRows();
			if (rows != null) {
				return rows;
			}
			final Vector<GridItem> selectedRows = new Vector<>();
			for (final Point cell : selectedCells) {
				final GridItem item = getItem(cell.y);
				if (!selectedRows.contains(item)) {
					selectedRows.add(item);
				}
			}
			final int[] indices = new int[selectedRows.size()];
			int i = 0;
			for (final GridItem item : selectedRows) {
				indices[i] = item.getRowIndex();
				i++;
			}
			return indices;
		}
	}

	/**
	 * Returns the zero-relative index of the item which is currently at the top of
	 * the receiver. This index can change when items are scrolled or new items are
	 * added or removed.
	 *
	 * @return the index of the top item
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getTopIndex() {
		checkWidget();

		settleScrollbarsForRowQuery();
		if (topIndex != -1) {
			return topIndex;
		}
		if (rowsIndexed()) {
			topIndex = viewport.getTopIndex(isTree);
			return topIndex;
		}

		if (!vScroll.getVisible()) {
			topIndex = 0;
		} else {
			// figure out first visible row and last visible row
			int firstVisibleIndex = vScroll.getSelection();

			if (isTree) {
				final Iterator<GridItem> itemsIter = items.iterator();
				int row = firstVisibleIndex + 1;

				while (row > 0 && itemsIter.hasNext()) {
					final GridItem item = itemsIter.next();

					if (item.isVisible()) {
						row--;
						if (row == 0) {
							firstVisibleIndex = item.getRowIndex();
						}
					}
				}
			}

			topIndex = firstVisibleIndex;

			/*
			 * MOPR here lies more potential for increasing performance for the case (isTree
			 * || hasDifferingHeights) the topIndex could be derived from the previous value
			 * depending on a delta of the vScroll.getSelection() instead of being
			 * calculated completely anew
			 */
		}

		return topIndex;
	}

	/**
	 * Returns the zero-relative index of the item which is currently at the bottom
	 * of the receiver. This index can change when items are scrolled, expanded or
	 * collapsed or new items are added or removed.
	 * <p>
	 * Note that the item with this index is often only partly visible; maybe only a
	 * single line of pixels is visible. Use {@link #isShown(GridItem)} to find out.
	 * <p>
	 * In extreme cases, getBottomIndex() may return the same value as
	 * {@link #getTopIndex()}.
	 *
	 * @return the index of the bottom item
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	int getBottomIndex() {
		checkWidget();
		settleScrollbarsForRowQuery();

		if (bottomIndex != -1) {
			return bottomIndex;
		}

		if (items.size() == 0) {
			bottomIndex = 0;
		} else if (getVisibleGridHeight() < 1) {
			bottomIndex = getTopIndex();
		} else {
			final RowRange range = getRowRange(getTopIndex(), getVisibleGridHeight(), false, false);

			bottomIndex = range.endIndex;
			bottomIndexShownCompletely = range.height <= getVisibleGridHeight();
		}

		return bottomIndex;
	}

	/*
	 * Whether the row at {@code index} shows, as items.get(index).isVisible() answers it, without
	 * making an item for a flat virtual row nobody has read: such a row has no item and shows (only
	 * tree children hide, and a tree keeps no sparse rows). The endpoint searches of the row ranges
	 * below otherwise materialized the first and the last row at every scroll bar update.
	 */
	private boolean rowShown(final int index) {
		if (usesSparseVirtualItems()) {
			final GridItem item = sparseVirtualItems().getMaterialized(index);
			return item == null || item.isVisible();
		}
		return items.get(index).isVisible();
	}

	/**
	 * Returns a {@link RowRange} ranging from the grid item at startIndex to that
	 * at endIndex.
	 * <p>
	 * This is primarily used to measure the height in pixel of such a range and to
	 * count the number of visible grid items within the range.
	 *
	 * @param startIndex index of the first item in the range or -1 to the first
	 *                   visible item in this grid
	 * @param endIndex   index of the last item in the range or -1 to use the last
	 *                   visible item in this grid
	 * @return
	 */
	private RowRange getRowRange(int startIndex, int endIndex) {
		if (rowsIndexed()) {
			return viewport.rowRange(startIndex, endIndex) ? viewportRowRange() : null;
		}

		// parameter preparation
		if (startIndex == -1) {
			// search frist visible item
			do {
				startIndex++;
			} while (startIndex < items.size() && !rowShown(startIndex));
			if (startIndex == items.size()) {
				return null;
			}
		}
		if (endIndex == -1) {
			// search last visible item
			endIndex = items.size();
			do {
				endIndex--;
			} while (endIndex >= 0 && !rowShown(endIndex));
			if (endIndex == -1) {
				return null;
			}
		}

		// fail fast
		if (startIndex < 0 || endIndex < 0 || startIndex >= items.size() || endIndex >= items.size()
				|| endIndex < startIndex || !rowShown(startIndex) || !rowShown(endIndex)) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		final RowRange range = new RowRange();
		range.startIndex = startIndex;
		range.endIndex = endIndex;

		if (!isTree && hasDifferingHeights && usesSparseVirtualItems()) {
			// Flat virtual rows: an unmaterialized row would be created with itemHeight, so only
			// materialized rows can differ; no row is created to measure it.
			range.rows = range.endIndex - range.startIndex + 1;
			range.height = (itemHeight + 1) * range.rows - 1
					+ sparseVirtualItems().heightDelta(startIndex, endIndex, itemHeight);
		} else if (isTree || hasDifferingHeights) {
			for (int idx = startIndex; idx <= endIndex; idx++) {
				final GridItem currItem = items.get(idx);

				if (currItem.isVisible()) {
					if (range.rows > 0) {
						range.height++; // height of horizontal row separator
					}
					range.height += currItem.getHeight();
					range.rows++;
				}
			}
		} else {
			range.rows = range.endIndex - range.startIndex + 1;
			range.height = (itemHeight + 1) * range.rows - 1;
		}

		return range;
	}

	/**
	 * This method can be used to build a range of grid rows that is allowed to span
	 * a certain height in pixels.
	 * <p>
	 * It returns a {@link RowRange} that contains information about the range,
	 * especially the index of the last element in the range (or if inverse == true,
	 * then the index of the first element).
	 * <p>
	 * Note: Even if 'forceEndCompletelyInside' is set to true, the last item will
	 * not lie completely within the availableHeight, if (height of item at
	 * startIndex < availableHeight).
	 *
	 * @param startIndex               index of the first (if inverse==false) or
	 *                                 last (if inverse==true) item in the range
	 * @param availableHeight          height in pixels
	 * @param forceEndCompletelyInside if true, the last item in the range will lie
	 *                                 completely within the availableHeight,
	 *                                 otherwise it may lie partly outside this
	 *                                 range
	 * @param inverse                  if true, then the first item in the range
	 *                                 will be searched, not the last
	 * @return range of grid rows
	 * @see RowRange
	 */
	private RowRange getRowRange(int startIndex, final int availableHeight, final boolean forceEndCompletelyInside,
			final boolean inverse) {
		if (rowsIndexed()) {
			return viewport.rowRange(startIndex, availableHeight, forceEndCompletelyInside, inverse)
					? viewportRowRange()
					: null;
		}
		// parameter preparation
		if (startIndex == -1) {
			if (!inverse) {
				// search frist visible item
				do {
					startIndex++;
				} while (startIndex < items.size() && !rowShown(startIndex));
				if (startIndex == items.size()) {
					return null;
				}
			} else {
				// search last visible item
				startIndex = items.size();
				do {
					startIndex--;
				} while (startIndex >= 0 && !rowShown(startIndex));
				if (startIndex == -1) {
					return null;
				}
			}
		}

		// fail fast
		if (startIndex < 0 || startIndex >= items.size() || !rowShown(startIndex)) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}

		final RowRange range = new RowRange();

		if (availableHeight <= 0) {
			// special case: empty range
			range.startIndex = startIndex;
			range.endIndex = startIndex;
			range.rows = 0;
			range.height = 0;
			return range;
		}

		if (isTree || hasDifferingHeights) {
			int otherIndex = startIndex; // tentative end index
			int consumedItems = 0;
			int consumedHeight = 0;

			// consume height for startEnd (note: no separator pixel added here)
			consumedItems++;
			consumedHeight += items.get(otherIndex).getHeight();

			// note: we use "+2" in next line, because we only try to add another row if
			// there
			// is room for the separator line + at least one pixel row for the additional
			// item
			while (consumedHeight + 2 <= availableHeight) {
				// STEP 1:
				// try to find a visible item we can add

				int nextIndex = otherIndex;
				GridItem nextItem;

				do {
					if (!inverse) {
						nextIndex++;
					} else {
						nextIndex--;
					}

					if (nextIndex >= 0 && nextIndex < items.size()) {
						nextItem = items.get(nextIndex);
					} else {
						nextItem = null;
					}
				} while (nextItem != null && !nextItem.isVisible());

				if (nextItem == null) {
					// no visible item found
					break;
				}

				if (forceEndCompletelyInside) {
					// must lie completely within the allowed height
					if (!(consumedHeight + 1 + nextItem.getHeight() <= availableHeight)) {
						break;
					}
				}

				// we found one !!

				// STEP 2:
				// Consume height for this item

				consumedItems++;
				consumedHeight += 1; // height of separator line
				consumedHeight += nextItem.getHeight();

				// STEP 3:
				// make this item it the current guess for the other end
				otherIndex = nextIndex;
			}

			range.startIndex = !inverse ? startIndex : otherIndex;
			range.endIndex = !inverse ? otherIndex : startIndex;
			range.rows = consumedItems;
			range.height = consumedHeight;
		} else {
			int availableRows = (availableHeight + 1) / (itemHeight + 1);

			if ((itemHeight + 1) * range.rows - 1 + 1 < availableHeight) {
				// not all available space used yet
				// - so add another row if it need not be completely within availableHeight
				if (!forceEndCompletelyInside) {
					availableRows++;
				}
			}

			int otherIndex = startIndex + (availableRows - 1) * (!inverse ? 1 : -1);
			if (otherIndex < 0) {
				otherIndex = 0;
			}
			if (otherIndex >= items.size()) {
				otherIndex = items.size() - 1;
			}

			range.startIndex = !inverse ? startIndex : otherIndex;
			range.endIndex = !inverse ? otherIndex : startIndex;
			range.rows = range.endIndex - range.startIndex + 1;
			range.height = (itemHeight + 1) * range.rows - 1;
		}

		return range;
	}

	/**
	 * @return the row range the viewport answered last
	 */
	private RowRange viewportRowRange() {
		final RowRange range = new RowRange();
		range.startIndex = viewport.range[0];
		range.endIndex = viewport.range[1];
		range.rows = viewport.range[2];
		range.height = viewport.range[3];
		return range;
	}

	/**
	 * Returns the height of the plain grid in pixels.
	 * <p>
	 * This includes all rows for visible items (i.e. items that return true on
	 * {@link GridItem#isVisible()} ; not only those currently visible on screen)
	 * and the 1 pixel separator between rows.
	 * <p>
	 * This does <em>not</em> include the height of the column headers.
	 *
	 * @return height of plain grid
	 */
	int getGridHeight() {
		final RowRange range = getRowRange(-1, -1);
		return range != null ? range.height : 0;
		/*
		 * MOPR currently this method is only used in #getTableSize() ; if it will be
		 * used for more important things in the future (e.g. the max value for
		 * vScroll.setValues() when doing pixel-by-pixel vertical scrolling) then this
		 * value should at least be cached or even updated incrementally when grid items
		 * are added/removed or expaned/collapsed (similar as #currentVisibleItems).
		 * (this is only necessary in the case (isTree || hasDifferingHeights))
		 */
	}

	/**
	 * Returns the height of the on-screen area that is available for showing the
	 * grid's rows, i.e. the client area of the scrollable minus the height of the
	 * column headers (if shown).
	 *
	 * @return height of visible grid in pixels
	 */
	int getVisibleGridHeight() {
		return getClientArea().height - (columnHeadersVisible ? headerHeight() : 0)
				- (columnFootersVisible ? footerHeight() : 0);
	}

	/**
	 * Returns the height of the screen area that is available for showing the grid
	 * columns
	 *
	 * @return
	 */
	int getVisibleGridWidth() {
		return getClientArea().width - (rowHeaderVisible ? rowHeaderWidth : 0);
	}

	/**
	 * Gets the top left renderer.
	 *
	 * @return Returns the topLeftRenderer.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public IRenderer getTopLeftRenderer() {
		checkWidget();
		return topLeftRenderer;
	}

	/**
	 * Gets the bottom left renderer.
	 *
	 * @return Returns the bottomLeftRenderer.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public IRenderer getBottomLeftRenderer() {
		checkWidget();
		return bottomLeftRenderer;
	}

	/**
	 * Searches the receiver's list starting at the first column (index 0) until a
	 * column is found that is equal to the argument, and returns the index of that
	 * column. If no column is found, returns -1.
	 *
	 * @param column the search column
	 * @return the index of the column
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the column
	 *                                      is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int indexOf(final GridColumn column) {
		checkWidget();

		if (column == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (column.getParent() != this) {
			return -1;
		}

		return column.index;
	}

	/** @return the item list when it is a row tree (the viewport mode), else {@code null} */
	GridRowTree rowTree() {
		return items instanceof GridRowTree ? (GridRowTree) items : null;
	}

	/**
	 * @param item an item of the row tree ({@link GridRowTree})
	 * @return its row, O(log n)
	 */
	int rowInTree(final GridItem item) {
		return items.indexOf(item);
	}

	/**
	 * Searches the receiver's list starting at the first item (index 0) until an
	 * item is found that is equal to the argument, and returns the index of that
	 * item. If no item is found, returns -1.
	 *
	 * @param item the search item
	 * @return the index of the item
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the item is
	 *                                      null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int indexOf(final GridItem item) {
		checkWidget();

		if (item == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (item.getParent() != this) {
			return -1;
		}

		return items.indexOf(item);
	}

	/**
	 * Returns {@code true} if the receiver's row header is visible, and
	 * {@code false} otherwise.
	 * <p>
	 *
	 * @return the receiver's row header's visibility state
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean isRowHeaderVisible() {
		checkWidget();
		return rowHeaderVisible;
	}

	/**
	 * Returns {@code true} if the item is selected, and {@code false} otherwise.
	 * Indices out of range are ignored. If cell selection is enabled, returns true
	 * if the item at the given index contains at least one selected cell.
	 *
	 * @param index the index of the item
	 * @return the visibility state of the item at the index
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean isSelected(final int index) {
		checkWidget();

		if (index < 0 || index >= items.size()) {
			return false;
		}

		if (!cellSelectionEnabled) {
			final GridRowSelection lanes = rowLanes();
			return lanes != null ? lanes.isRowSelected(index) : isSelected(items.get(index));
		} else if (selectedCells instanceof GridCellSelectionLanes) {
			return ((GridCellSelectionLanes) selectedCells).rowHasCells(index);
		} else {
			for (final Point cell : selectedCells) {
				if (cell.y == index) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * Returns true if the given item is selected. If cell selection is enabled,
	 * returns true if the given item contains at least one selected cell.
	 *
	 * @param item item
	 * @return true if the item is selected.
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the item is
	 *                                      null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean isSelected(final GridItem item) {
		checkWidget();
		if (item == null && GridViewport.UPSTREAM_FIXES) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}
		if (!cellSelectionEnabled) {
			return selectedItems.contains(item);
		} else {
			final int index = item.getRowIndex();
			if (index == -1) {
				return false;
			}
			if (selectedCells instanceof GridCellSelectionLanes) {
				return ((GridCellSelectionLanes) selectedCells).rowHasCells(index);
			}
			for (final Point cell : selectedCells) {
				if (cell.y == index) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * Returns true if the given cell is selected.
	 *
	 * @param cell cell
	 * @return true if the cell is selected.
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the cell is
	 *                                      null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean isCellSelected(final Point cell) {
		checkWidget();

		if (cell == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		return selectedCells.contains(cell);
	}

	/**
	 * Removes the item from the receiver at the given zero-relative index.
	 *
	 * @param index the index for the item
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_RANGE - if the index
	 *                                      is not between 0 and the number of
	 *                                      elements in the list minus 1
	 *                                      (inclusive)</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void remove(final int index) {
		checkWidget();
		if (index < 0 || index > items.size() - 1) {
			SWT.error(SWT.ERROR_INVALID_RANGE);
		}
		if (usesSparseVirtualItems()) {
			final GridVirtualItemList sparse = sparseVirtualItems();
			final GridItem item = sparse.getMaterialized(index);
			if (item != null) {
				item.dispose();
			} else if (selectedCells instanceof GridCellSelectionLanes
					&& ((GridCellSelectionLanes) selectedCells).keepsBlocks()
					&& ((GridCellSelectionLanes) selectedCells).rowHasCells(index)) {
				// a row with selected cells had an item before cells were kept as blocks (the range
				// selection made it), and its removal went through removeItem: keep that removal
				sparseItem(index).dispose();
			} else {
				final GridRowSelection lanes = rowLanes();
				final boolean selectedRow = lanes != null && lanes.isRowSelected(index);
				sparse.remove(index);
				if (usesIndexedRowSpans()) rowSpanIndex.rowsChanged();
				removeDataRow(index);
				currentVisibleItems--;
				scrollValuesObsolete = true;
				topIndex = -1;
				bottomIndex = -1;
				if (selectedRow) {
					// a selected row always had an item before rows kept the selection, and its
					// removal went through removeItem: keep that removal's effects
					dropResidentPayloads();
					if (!disposing) {
						updateColumnSelection();
					}
					scrollbarsAfterDelta();
				}
			}
		} else {
			items.get(index).dispose();
		}
		redraw();
	}

	/**
	 * Removes the items from the receiver which are between the given zero-relative
	 * start and end indices (inclusive).
	 *
	 * @param start the start of the range
	 * @param end   the end of the range
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_RANGE - if either the
	 *                                      start or end are not between 0 and the
	 *                                      number of elements in the list minus 1
	 *                                      (inclusive)</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void remove(final int start, final int end) {
		checkWidget();
		if (start < 0 || end < start || end >= items.size()) {
			SWT.error(SWT.ERROR_INVALID_RANGE);
		}
		for (int i = end; i >= start; i--) {
			remove(i);
		}
		redraw();
	}

	/**
	 * Removes the items from the receiver's list at the given zero-relative
	 * indices.
	 *
	 * @param indices the array of indices of the items
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_RANGE - if the index
	 *                                      is not between 0 and the number of
	 *                                      elements in the list minus 1
	 *                                      (inclusive)</li>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the indices
	 *                                      array is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void remove(final int[] indices) {
		checkWidget();

		if (indices == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}
		for (final int index : indices) {
			if (index < 0 || index >= items.size()) {
				SWT.error(SWT.ERROR_INVALID_RANGE);
			}
		}

		if (usesSparseVirtualItems()) {
			final GridLazyIntPriorityFrontier frontier =
					GridLazyIntPriorityFrontier.maxHeap(indices);
			int previous = -1;
			while (!frontier.isEmpty()) {
				final int index = frontier.poll();
				if (index == previous) {
					continue;
				}
				remove(index);
				previous = index;
			}
		} else {
			final GridItem[] removeThese = new GridItem[indices.length];
			for (int i = 0; i < indices.length; i++) {
				removeThese[i] = items.get(indices[i]);
			}
			for (final GridItem item : removeThese) {
				// a duplicate index, or the child of an item removed before it: already disposed
				// (stock disposes it again and fails, UPSTREAM_DEFECTS.tsv)
				if (GridViewport.UPSTREAM_FIXES && item.isDisposed()) {
					continue;
				}
				item.dispose();
			}
		}
		redraw();
	}

	/**
	 * Removes all of the items from the receiver.
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 *                                      Call {@link Grid} disposeAllItems and
	 *                                      clearItems.. Is faster
	 */
	@Deprecated
	public void removeAll() {
		checkWidget();
		if (usesSparseVirtualItems()) {
			disposeSparseVirtualItems();
		} else {
			while (items.size() > 0) {
				items.get(0).dispose();
			}
		}
		deselectAll();
		redraw();
	}

	/**
	 * All items needs to call the disposeOnly method
	 */
	public void disposeAllItems() {
		checkWidget();

		if (usesSparseVirtualItems()) {
			disposeSparseVirtualItems();
		} else {
			final List<GridItem> made = new ArrayList<>();
			// the rows nobody has read have no item to dispose
			materializedItems().forEach(made::add);
			for (final GridItem gridItem : made) {
				gridItem.disposeOnly();
			}
			clearItems();
		}
		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
		currentVisibleItems = 0;
		updateColumnSelection();
		focusItem = null;
		selectedItems.clear();
		redraw();
		// Need to update the scrollbars see see 375327
		scrollbarsAfterDelta();
	}

	/**
	 * Removes the listener from the collection of listeners who will be notified
	 * when the receiver's selection changes.
	 *
	 * @param listener the listener which should no longer be notified
	 * @see SelectionListener
	 * @see #addSelectionListener(SelectionListener)
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void removeSelectionListener(final SelectionListener listener) {
		removeTypedListener(SWT.Selection, listener);
		removeTypedListener(SWT.DefaultSelection, listener);
	}

	/**
	 * Removes the listener from the collection of listeners who will be notified
	 * when the receiver's items changes.
	 *
	 * @param listener the listener which should no longer be notified
	 * @see TreeListener
	 * @see #addTreeListener(TreeListener)
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void removeTreeListener(final TreeListener listener) {
		removeTypedListener(SWT.Expand, listener);
		removeTypedListener(SWT.Collapse, listener);
	}

	/**
	 * Selects the item at the given zero-relative index in the receiver. If the
	 * item at the index was already selected, it remains selected. Indices that are
	 * out of range are ignored.
	 * <p>
	 * If cell selection is enabled, selects all cells at the given index.
	 *
	 * @param index the index of the item to select
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void select(final int index) {
		checkWidget();

		if (!selectionEnabled) {
			return;
		}

		if (index < 0 || index >= items.size()) {
			return;
		}

		final GridRowSelection lanes = cellSelectionEnabled ? null : rowLanes();
		if (lanes != null) {
			if (selectionType == GridSelectionType.MULTI && lanes.isRowSelected(index)) {
				return;
			}
			if (selectionType == GridSelectionType.SINGLE) {
				selectedItems.clear();
			}
			lanes.selectRow(index);
			redraw();
			return;
		}

		final GridItem item = items.get(index);

		if (!cellSelectionEnabled) {
			if (selectionType == GridSelectionType.MULTI && selectedItems.contains(item)) {
				return;
			}

			if (selectionType == GridSelectionType.SINGLE) {
				selectedItems.clear();
			}

			GridSelectionAtom.selectOne(selectedItems, item);
		} else {
			selectCells(getCells(item));
		}

		redraw();
	}

	/**
	 * Selects the items in the range specified by the given zero-relative indices
	 * in the receiver. The range of indices is inclusive. The current selection is
	 * not cleared before the new items are selected.
	 * <p>
	 * If an item in the given range is not selected, it is selected. If an item in
	 * the given range was already selected, it remains selected. Indices that are
	 * out of range are ignored and no items will be selected if start is greater
	 * than end. If the receiver is single-select and there is more than one item in
	 * the given range, then all indices are ignored.
	 * <p>
	 * If cell selection is enabled, all cells within the given range are selected.
	 *
	 * @param start the start of the range
	 * @param end   the end of the range
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see Grid#setSelection(int,int)
	 */
	public void select(final int start, final int end) {
		checkWidget();

		if (!selectionEnabled) {
			return;
		}

		if (selectionType == GridSelectionType.SINGLE && start != end) {
			return;
		}

		if (!cellSelectionEnabled) {
			if (selectionType == GridSelectionType.SINGLE) {
				selectedItems.clear();
			}
		}

		if (!cellSelectionEnabled) {
			final GridRowSelection lanes = rowLanes();
			if (lanes != null) {
				lanes.selectRows(Math.max(0, start), Math.min(end, items.size() - 1));
			} else {
				GridSelectionAtom.selectRange(items, selectedItems, start, end);
			}
		} else if (!rowCells(start, end, true)) {
			for (int i = start; i <= end; i++) {
				if (i < 0) {
					continue;
				}
				if (i >= items.size()) {
					break;
				}
				selectCells(getCells(items.get(i)));
			}
		}

		redraw();
	}

	/**
	 * Selects the items at the given zero-relative indices in the receiver. The
	 * current selection is not cleared before the new items are selected.
	 * <p>
	 * If the item at a given index is not selected, it is selected. If the item at
	 * a given index was already selected, it remains selected. Indices that are out
	 * of range and duplicate indices are ignored. If the receiver is single-select
	 * and multiple indices are specified, then all indices are ignored.
	 * <p>
	 * If cell selection is enabled, all cells within the given indices are
	 * selected.
	 *
	 * @param indices the array of indices for the items to select
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the array
	 *                                      of indices is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see Grid#setSelection(int[])
	 */
	public void select(final int[] indices) {
		checkWidget();

		if (indices == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (!selectionEnabled) {
			return;
		}

		if (selectionType == GridSelectionType.SINGLE && indices.length > 1) {
			return;
		}

		if (!cellSelectionEnabled) {
			if (selectionType == GridSelectionType.SINGLE) {
				selectedItems.clear();
			}
		}

		if (!cellSelectionEnabled) {
			final GridRowSelection lanes = rowLanes();
			if (lanes != null) {
				for (final int index : indices) {
					if (index >= 0 && index < items.size()) {
						lanes.selectRow(index);
					}
				}
			} else {
				GridSelectionAtom.selectIndices(items, selectedItems, indices);
			}
		} else if (cellBlocks() != null) {
			for (final int index : indices) {
				if (index >= 0 && index < items.size()) {
					rowCells(index, index, true);
				}
			}
		} else {
			for (final int index : indices) {
				if (index >= 0 && index < items.size()) {
					selectCells(getCells(items.get(index)));
				}
			}
		}
		redraw();
	}

	/**
	 * Selects all of the items in the receiver.
	 * <p>
	 * If the receiver is single-select, do nothing. If cell selection is enabled,
	 * all cells are selected.
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void selectAll() {
		checkWidget();

		if (!selectionEnabled) {
			return;
		}

		if (selectionType == GridSelectionType.SINGLE) {
			return;
		}

		if (cellSelectionEnabled) {
			selectAllCells();
			return;
		}

		selectedItems.clear();
		final GridRowSelection lanes = rowLanes();
		if (lanes != null) {
			// one run of rows: no item per selected row
			lanes.selectAll(items.size());
		} else {
			selectedItems.addAll(items);
		}
		redraw();
	}

	/**
	 * Sets the empty cell renderer.
	 *
	 * @param emptyCellRenderer The emptyCellRenderer to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setEmptyCellRenderer(final GridCellRenderer emptyCellRenderer) {
		checkWidget();
		emptyCellRenderer.setDisplay(getDisplay());
		this.emptyCellRenderer = emptyCellRenderer;
	}

	/**
	 * Sets the empty column header renderer.
	 *
	 * @param emptyColumnHeaderRenderer The emptyColumnHeaderRenderer to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setEmptyColumnHeaderRenderer(final IRenderer emptyColumnHeaderRenderer) {
		checkWidget();
		emptyColumnHeaderRenderer.setDisplay(getDisplay());
		this.emptyColumnHeaderRenderer = emptyColumnHeaderRenderer;
	}

	/**
	 * Sets the empty column footer renderer.
	 *
	 * @param emptyColumnFooterRenderer The emptyColumnFooterRenderer to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setEmptyColumnFooterRenderer(final IRenderer emptyColumnFooterRenderer) {
		checkWidget();
		emptyColumnFooterRenderer.setDisplay(getDisplay());
		this.emptyColumnFooterRenderer = emptyColumnFooterRenderer;
	}

	/**
	 * Sets the empty row header renderer.
	 *
	 * @param emptyRowHeaderRenderer The emptyRowHeaderRenderer to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setEmptyRowHeaderRenderer(final IRenderer emptyRowHeaderRenderer) {
		checkWidget();
		emptyRowHeaderRenderer.setDisplay(getDisplay());
		this.emptyRowHeaderRenderer = emptyRowHeaderRenderer;
	}

	/**
	 * Sets the external horizontal scrollbar. Allows the scrolling to be managed
	 * externally from the table. This functionality is only intended when
	 * SWT.H_SCROLL is not given.
	 * <p>
	 * Using this feature, a ScrollBar could be instantiated outside the table,
	 * wrapped in IScrollBar and thus be 'connected' to the table.
	 *
	 * @param scroll The horizontal scrollbar to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	protected void setHorizontalScrollBarProxy(final IScrollBarProxy scroll) {
		checkWidget();
		if (getHorizontalBar() != null) {
			return;
		}
		hScroll = scroll;

		hScroll.addSelectionListener(new SelectionListener() {
			@Override
			public void widgetSelected(final SelectionEvent e) {
				onScrollSelection(true);
			}

			@Override
			public void widgetDefaultSelected(final SelectionEvent e) {
			}
		});
	}

	/**
	 * Sets the external vertical scrollbar. Allows the scrolling to be managed
	 * externally from the table. This functionality is only intended when
	 * SWT.V_SCROLL is not given.
	 * <p>
	 * Using this feature, a ScrollBar could be instantiated outside the table,
	 * wrapped in IScrollBar and thus be 'connected' to the table.
	 *
	 * @param scroll The vertical scrollbar to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	protected void setlVerticalScrollBarProxy(final IScrollBarProxy scroll) {
		checkWidget();
		if (getVerticalBar() != null) {
			return;
		}
		vScroll = scroll;

		vScroll.addSelectionListener(new SelectionListener() {
			@Override
			public void widgetSelected(final SelectionEvent e) {
				onScrollSelection(false);
			}

			@Override
			public void widgetDefaultSelected(final SelectionEvent e) {
			}
		});
	}

	/**
	 * Sets the focus renderer.
	 *
	 * @param focusRenderer The focusRenderer to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setFocusRenderer(final IRenderer focusRenderer) {
		checkWidget();
		this.focusRenderer = focusRenderer;
	}

	/**
	 * Marks the receiver's header as visible if the argument is {@code true}, and
	 * marks it invisible otherwise.
	 *
	 * @param show the new visibility state
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setHeaderVisible(final boolean show) {
		checkWidget();
		columnHeadersVisible = show;
		// the rows get less or more room: stock keeps its scroll bars (UPSTREAM_DEFECTS.tsv)
		if (GridViewport.UPSTREAM_FIXES) {
			setScrollValuesObsolete();
			topIndex = -1;
			bottomIndex = -1;
		}
		redraw();
	}

	/**
	 * Marks the receiver's footer as visible if the argument is {@code true}, and
	 * marks it invisible otherwise.
	 *
	 * @param show the new visibility state
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setFooterVisible(final boolean show) {
		checkWidget();
		columnFootersVisible = show;
		if (GridViewport.UPSTREAM_FIXES) {
			setScrollValuesObsolete();
			topIndex = -1;
			bottomIndex = -1;
		}
		redraw();
	}

	/**
	 * Sets the line color.
	 *
	 * @param lineColor The lineColor to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setLineColor(final Color lineColor) {
		checkWidget();
		if (Objects.equals(this.lineColor, lineColor)) {
			return;
		}
		this.lineColor = lineColor;
		redraw(); // the grid lines show the new colour at once, as setLinesVisible redraws //FLLDCIM: MARK — every-widget Grid line and header colour D
	}

	/**
	 * Sets the line visibility.
	 *
	 * @param linesVisible Te linesVisible to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setLinesVisible(final boolean linesVisible) {
		checkWidget();
		if (this.linesVisible == linesVisible) { //FLLDCIM: MARK — every-widget same-value D
			return;
		}
		this.linesVisible = linesVisible;
		redraw();
	}

	/**
	 * Sets the tree line visibility.
	 *
	 * @param treeLinesVisible true if tree lines should be visible, false otherwise
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setTreeLinesVisible(final boolean treeLinesVisible) {
		checkWidget();
		if (this.treeLinesVisible == treeLinesVisible) {
			return;
		}
		this.treeLinesVisible = treeLinesVisible;
		redraw();
	}

	/**
	 * Sets the row header renderer.
	 *
	 * @param rowHeaderRenderer The rowHeaderRenderer to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setRowHeaderRenderer(final IRenderer rowHeaderRenderer) {
		checkWidget();
		rowHeaderRenderer.setDisplay(getDisplay());
		this.rowHeaderRenderer = rowHeaderRenderer;
	}

	/**
	 * Marks the receiver's row header as visible if the argument is {@code true},
	 * and marks it invisible otherwise. When row headers are visible, horizontal
	 * scrolling is always done by column rather than by pixel.
	 *
	 * @param show the new visibility state
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setRowHeaderVisible(final boolean show) {
		setRowHeaderVisible(show, 1);
	}

	/**
	 * Marks the receiver's row header as visible if the argument is {@code true},
	 * and marks it invisible otherwise. When row headers are visible, horizontal
	 * scrolling is always done by column rather than by pixel.
	 *
	 * @param show     the new visibility state
	 * @param minWidth the minimun width of the row column
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setRowHeaderVisible(final boolean show, final int minWidth) {
		checkWidget();
		rowHeaderVisible = show;
		setColumnScrolling(true);

		if (show && isAutoWidth()) {
			computeRowHeaderWidth(minWidth);
		}

		redraw();
	}

	/**
	 * Selects the item at the given zero-relative index in the receiver. The
	 * current selection is first cleared, then the new item is selected.
	 * <p>
	 * If cell selection is enabled, all cells within the item at the given index
	 * are selected.
	 *
	 * @param index the index of the item to select
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setSelection(final int index) {
		checkWidget();

		if (!selectionEnabled) {
			return;
		}

		if (index >= 0 && index < items.size()) {
			if (!cellSelectionEnabled) {
				selectedItems.clear();
				final GridRowSelection lanes = rowLanes();
				if (lanes != null) {
					lanes.selectRow(index);
				} else {
					selectedItems.add(items.get(index));
				}
				redraw();
			} else {
				selectedCells.clear();
				selectCells(getCells(items.get(index)));
			}
		}
	}

	/**
	 * Selects the items in the range specified by the given zero-relative indices
	 * in the receiver. The range of indices is inclusive. The current selection is
	 * cleared before the new items are selected.
	 * <p>
	 * Indices that are out of range are ignored and no items will be selected if
	 * start is greater than end. If the receiver is single-select and there is more
	 * than one item in the given range, then all indices are ignored.
	 * <p>
	 * If cell selection is enabled, all cells within the given range are selected.
	 *
	 * @param start the start index of the items to select
	 * @param end   the end index of the items to select
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see Grid#deselectAll()
	 * @see Grid#select(int,int)
	 */
	public void setSelection(final int start, final int end) {
		checkWidget();

		if (!selectionEnabled) {
			return;
		}

		if (selectionType == GridSelectionType.SINGLE && start != end) {
			return;
		}

		if (!cellSelectionEnabled) {
			selectedItems.clear();
			final GridRowSelection lanes = rowLanes();
			if (lanes != null) {
				lanes.selectRows(Math.max(0, start), Math.min(end, items.size() - 1));
				redraw();
				return;
			}
		} else {
			selectedCells.clear();
			if (rowCells(start, end, true)) {
				redraw();
				return;
			}
		}

		for (int i = start; i <= end; i++) {
			if (i < 0) {
				continue;
			}
			if (i > items.size() - 1) {
				break;
			}

			final GridItem item = items.get(i);

			if (!cellSelectionEnabled) {
				selectedItems.add(item);
			} else {
				selectCells(getCells(item));
			}
		}
		redraw();
	}

	/**
	 * If <code>true</code>, column pack is based only with the visible lines (from
	 * topIndex to bottomIndex). <code>false</code> pack is in default mode.
	 *
	 * @return optimizedColumnPack value
	 */
	public boolean isVisibleLinesColumnPack() {
		return visibleLinesBasedColumnPack;
	}

	/**
	 * Set optimizedColumnPack to <code>true</code> for column pack based only with
	 * the visible lines.
	 *
	 * @param visibleLinesBasedColumnPack true to pack based on visible lines only,
	 *                                    false otherwise
	 */
	public void setVisibleLinesColumnPack(final boolean visibleLinesBasedColumnPack) {
		this.visibleLinesBasedColumnPack = visibleLinesBasedColumnPack;
	}

	/**
	 * Selects the items at the given zero-relative indices in the receiver. The
	 * current selection is cleared before the new items are selected.
	 * <p>
	 * Indices that are out of range and duplicate indices are ignored. If the
	 * receiver is single-select and multiple indices are specified, then all
	 * indices are ignored.
	 * <p>
	 * If cell selection is enabled, all cells within the given indices are
	 * selected.
	 *
	 * @param indices the indices of the items to select
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the array
	 *                                      of indices is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see Grid#deselectAll()
	 * @see Grid#select(int[])
	 */
	public void setSelection(final int[] indices) {
		checkWidget();
		if (indices == null && GridViewport.UPSTREAM_FIXES) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (!selectionEnabled) {
			return;
		}

		if (selectionType == GridSelectionType.SINGLE && indices.length > 1) {
			return;
		}

		if (!cellSelectionEnabled) {
			selectedItems.clear();
			final GridRowSelection lanes = rowLanes();
			if (lanes != null) {
				for (final int j : indices) {
					// out of range and duplicate indices are ignored, as in the item path below
					if (j >= 0 && j < items.size()) {
						lanes.selectRow(j);
					}
				}
				redraw();
				return;
			}
		} else {
			selectedCells.clear();
			if (cellBlocks() != null) {
				for (final int j : indices) {
					if (j < 0) {
						continue;
					}
					if (j > items.size() - 1) {
						if (GridViewport.UPSTREAM_FIXES) {
							continue;
						}
						break;
					}
					rowCells(j, j, true);
				}
				redraw();
				return;
			}
		}

		for (final int j : indices) {
			if (j < 0) {
				continue;
			}
			if (j > items.size() - 1) {
				// the Javadoc ignores an index out of range; stock stops at it (UPSTREAM_DEFECTS.tsv)
				if (GridViewport.UPSTREAM_FIXES) {
					continue;
				}
				break;
			}

			final GridItem item = items.get(j);

			if (!cellSelectionEnabled) {
				// the Javadoc ignores a duplicate index; stock selects the item twice
				if (GridViewport.UPSTREAM_FIXES && selectedItems.contains(item)) {
					continue;
				}
				selectedItems.add(item);
			} else {
				selectCells(getCells(item));
			}
		}
		redraw();
	}

	/**
	 * Sets the receiver's selection to be the given array of items. The current
	 * selection is cleared before the new items are selected.
	 * <p>
	 * Items that are not in the receiver are ignored. If the receiver is
	 * single-select and multiple items are specified, then all items are ignored.
	 * If cell selection is enabled, all cells within the given items are selected.
	 *
	 * @param _items the array of items
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the array
	 *                                      of items is null</li>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if one of
	 *                                      the items has been disposed</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 * @see Grid#deselectAll()
	 * @see Grid#select(int[])
	 * @see Grid#setSelection(int[])
	 */
	public void setSelection(final GridItem[] _items) {
		checkWidget();

		if (!selectionEnabled) {
			return;
		}

		if (_items == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (selectionType == GridSelectionType.SINGLE && _items.length > 1) {
			return;
		}

		if (!cellSelectionEnabled) {
			selectedItems.clear();
		} else {
			selectedCells.clear();
		}

		for (final GridItem item : _items) {
			if (item == null) {
				continue;
			}
			if (item.isDisposed()) {
				SWT.error(SWT.ERROR_INVALID_ARGUMENT);
			}
			if (item.getParent() != this) {
				continue;
			}

			if (!cellSelectionEnabled) {
				selectedItems.add(item);
			} else {
				selectCells(getCells(item));
			}
		}

		redraw();
	}

	/**
	 * Sets the zero-relative index of the item which is currently at the top of the
	 * receiver. This index can change when items are scrolled or new items are
	 * added and removed.
	 *
	 * @param index the index of the top item
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setTopIndex(final int index) {
		checkWidget();
		if (index < 0 || index >= items.size()) {
			return;
		}

		final GridItem item = items.get(index);
		if (!item.isVisible()) {
			return;
		}

		// viewport mode: added items leave the scroll bars to the next paint; position against
		// settled bars (one settle for this call, none when nothing is owed)
		settleScrollbarsForRowQuery();
		if (!vScroll.getVisible()) {
			return;
		}
		if (viewport != null && !usesSparseVirtualItems()) {
			vScroll.setSelection(viewport.scrollSelectionOf(index, isTree));
			topIndex = -1;
			bottomIndex = -1;
			fireViewportChanged();
			redraw();
			return;
		}

		int vScrollAmount = 0;

		if (usesSparseVirtualItems()) {
			// Flat virtual rows are logically visible until the Grid enters tree mode.
			// Their scrollbar coordinate is therefore the logical row index itself.
			vScrollAmount = index;
		} else {
			for (int i = 0; i < index; i++) {
				if (items.get(i).isVisible()) {
					vScrollAmount++;
				}
			}
		}

		vScroll.setSelection(vScrollAmount);
		topIndex = -1;
		bottomIndex = -1;
		fireViewportChanged();
		redraw();
	}

	/**
	 * Sets the top left renderer.
	 *
	 * @param topLeftRenderer The topLeftRenderer to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setTopLeftRenderer(final IRenderer topLeftRenderer) {
		checkWidget();
		topLeftRenderer.setDisplay(getDisplay());
		this.topLeftRenderer = topLeftRenderer;
	}

	/**
	 * Sets the bottom left renderer.
	 *
	 * @param bottomLeftRenderer The topLeftRenderer to set.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setBottomLeftRenderer(final IRenderer bottomLeftRenderer) {
		checkWidget();
		bottomLeftRenderer.setDisplay(getDisplay());
		this.bottomLeftRenderer = bottomLeftRenderer;
	}

	/**
	 * Shows the column. If the column is already showing in the receiver, this
	 * method simply returns. Otherwise, the columns are scrolled until the column
	 * is visible.
	 *
	 * @param col the column to be shown
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the column
	 *                                      is null</li>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if the
	 *                                      column has been disposed or is not a
	 *                                      column of the receiver</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void showColumn(final GridColumn col) {
		checkWidget();
		if (col == null && GridViewport.UPSTREAM_FIXES) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}
		if (GridViewport.UPSTREAM_FIXES && (col.isDisposed() || col.getParent() != this)) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}

		if (!col.isVisible()) {
			final GridColumnGroup group = col.getColumnGroup();
			group.setExpanded(!group.getExpanded());
			if (group.getExpanded()) {
				group.notifyListeners(SWT.Expand, new Event());
			} else {
				group.notifyListeners(SWT.Collapse, new Event());
			}
		}

		// viewport mode: scroll against settled bars when a delta left them to the next paint
		settleScrollbarsForRowQuery();
		if (!hScroll.getVisible()) {
			return;
		}

		int x = getColumnHeaderXPosition(col);

		int firstVisibleX = 0;
		if (rowHeaderVisible) {
			firstVisibleX = rowHeaderWidth;
		}

		// if its visible just return
		if (x >= firstVisibleX && x + col.getWidth() <= firstVisibleX + getClientArea().width - firstVisibleX) {
			return;
		}

		if (!getColumnScrolling()) {
			if (x < firstVisibleX) {
				hScroll.setSelection(getHScrollSelectionInPixels() - (firstVisibleX - x));
			} else {
				if (col.getWidth() > getClientArea().width - firstVisibleX) {
					hScroll.setSelection(getHScrollSelectionInPixels() + x - firstVisibleX);
				} else {
					x -= getClientArea().width - firstVisibleX - col.getWidth();
					hScroll.setSelection(getHScrollSelectionInPixels() + x - firstVisibleX);
				}
			}
		} else {
			if (x < firstVisibleX || col.getWidth() > getClientArea().width - firstVisibleX) {
				final int sel = displayPosition(col);
				hScroll.setSelection(sel);
			} else {
				int availableWidth = getClientArea().width - firstVisibleX - col.getWidth();

				GridColumn prevCol = getPreviousVisibleColumn(col);
				GridColumn currentScrollTo = col;

				while (true) {
					if (prevCol == null || prevCol.getWidth() > availableWidth) {
						final int sel = displayPosition(currentScrollTo);
						hScroll.setSelection(sel);
						break;
					} else {
						availableWidth -= prevCol.getWidth();
						currentScrollTo = prevCol;
						prevCol = getPreviousVisibleColumn(prevCol);
					}
				}
			}
		}

		// a programmatic column scroll: the visible columns change, the top row does not. Stock ends with
		// redraw() and keeps its top row; onScrollSelection would recompute it from the vertical bar,
		// which stock does only for a user scroll (found by the virtual-tree differential, seed 22)
		invalidateVisibleColumnCache();
		fireViewportChanged();
		redraw();
	}

	/**
	 * Returns true if 'item' is currently being <em>completely</em> shown in this
	 * <code>Grid</code>'s visible on-screen area.
	 *
	 * <p>
	 * Here, "completely" only refers to the item's height, not its width. This
	 * means this method returns true also if some cells are horizontally scrolled
	 * away.
	 *
	 * @param item the grid item to check
	 * @return true if 'item' is shown
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if 'item'
	 *                                      is not contained in the receiver</li>
	 *                                      </ul>
	 */
	boolean isShown(final GridItem item) {
		checkWidget();

		if (!item.isVisible()) {
			return false;
		}

		final int itemIndex = item.getRowIndex();

		if (itemIndex == -1) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}

		// An item being disposed is already out of the item list but still holds its old row
		// (Grid.removeItem may resize the scrollbars, which lays out a GridEditor on it): it
		// is not shown (issue #700). Both modes: stock crashes only via a real WM_SIZE layout of a
		// GridEditor, which the hidden harness cannot deliver, so the differential cannot see it.
		if (!isRowOf(item, itemIndex)) {
			return false;
		}

		// A tree ancestor may be physically visible in the pinned header plane
		// even though its logical row is above the scrolled body's first row.
		// GridEditor.getBoundsCorrected uses this answer: return true only while
		// the ancestor actually occupies pixels between the column header and footer.
		if (stickyAncestorRows && isTree && stickyAncestorEditorShown(itemIndex)) {
			return true;
		}

		final int firstVisibleIndex = getTopIndex();
		final int lastVisibleIndex = getBottomIndex();

		return itemIndex >= firstVisibleIndex && itemIndex < lastVisibleIndex
				|| itemIndex == lastVisibleIndex && bottomIndexShownCompletely;
	}

	/**
	 * @return {@code true} if {@code item} is the item at row {@code index}; an unmaterialized
	 *         virtual row is never {@code item}, so no item is created by the check
	 */
	boolean isRowOf(final GridItem item, final int index) {
		if (index < 0 || index >= items.size()) {
			return false;
		}
		final GridItem atIndex = items instanceof GridVirtualItemList
				? ((GridVirtualItemList) items).getMaterialized(index)
				: items.get(index);
		return atIndex == item;
	}

	/**
	 * Shows the item. If the item is already showing in the receiver, this method
	 * simply returns. Otherwise, the items are scrolled until the item is visible.
	 *
	 * @param item the item to be shown
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      <li>ERROR_NULL_ARGUMENT - if 'item' is
	 *                                      null</li>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if 'item'
	 *                                      is not contained in the receiver (or has
	 *                                      been disposed)</li>
	 *                                      </ul>
	 */
	public void showItem(final GridItem item) {
		checkWidget();
		if (item == null && GridViewport.UPSTREAM_FIXES) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}
		if (GridViewport.UPSTREAM_FIXES && (item.isDisposed() || item.getParent() != this)) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}

		updateScrollbars();

		// if no items are visible on screen then abort
		if (getVisibleGridHeight() < 1) {
			return;
		}

		// if its visible just return
		if (isShown(item)) {
			return;
		}

		if (!item.isVisible()) {
			GridItem parent = item.getParentItem();
			do {
				if (!parent.isExpanded()) {
					parent.setExpanded(true);
					parent.fireEvent(SWT.Expand);
				}
				parent = parent.getParentItem();
			} while (parent != null);
		}

		int newTopIndex = item.getRowIndex();

		if (newTopIndex >= getBottomIndex()) {
			final RowRange range = getRowRange(newTopIndex, getVisibleGridHeight(), true, true); // note: inverse==true
			newTopIndex = range.startIndex; // note: use startIndex because of inverse==true
		}

		setTopIndex(newTopIndex);
	}

	/**
	 * Shows the selection. If the selection is already showing in the receiver,
	 * this method simply returns. Otherwise, the items are scrolled until the
	 * selection is visible.
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void showSelection() {
		checkWidget();

		if (scrollValuesObsolete) {
			updateScrollbars();
		}

		if (!cellSelectionEnabled) {
			if (selectedItems.size() == 0) {
				return;
			}

			showItem(selectedItems.get(0));
		} else {
			if (selectedCells.size() == 0) {
				return;
			}

			showItem(getItem(selectedCells.get(0).y));
			showColumn(getColumn(selectedCells.get(0).x));
		}

	}

	/**
	 * Enables selection highlighting if the argument is <code>true</code>.
	 *
	 * @param selectionEnabled the selection enabled state
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setSelectionEnabled(final boolean selectionEnabled) {
		checkWidget();

		if (!selectionEnabled) {
			selectedItems.clear();
			redraw();
		}

		this.selectionEnabled = selectionEnabled;
	}

	/**
	 * Returns <code>true</code> if selection is enabled, false otherwise.
	 *
	 * @return the selection enabled state
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean getSelectionEnabled() {
		checkWidget();
		return selectionEnabled;
	}

	/**
	 * Computes and sets the height of the header row. This method will ask for the
	 * preferred size of all the column headers and use the max.
	 *
	 * @param gc GC for font metrics, etc.
	 */
	private void computeHeaderHeight(final GC gc) {

		int colHeaderHeight = 0;
		for (final GridColumn column : columns) {
			// a hidden or zero-width column shows no header: its measure does not count (a wrapping
			// header at width zero wraps per character and got very tall; archived bug 377617,
			// UPSTREAM_DEFECTS.tsv D24); the original mode keeps stock's measure
			if (GridViewport.UPSTREAM_FIXES && (!column.isVisible() || column.getWidth() == 0)) {
				continue;
			}
			colHeaderHeight = Math.max(column.getHeaderHeight(gc), colHeaderHeight);
		}

		int groupHeight = 0;
		for (final GridColumnGroup group : columnGroups) {
			final int height = GridViewport.UPSTREAM_FIXES
					? headerRendererHeight(group.getHeaderRenderer(), gc, groupWidth(group), group)
					: group.getHeaderRenderer().computeSize(gc, SWT.DEFAULT, SWT.DEFAULT, group).y;
			groupHeight = Math.max(height, groupHeight);
		}

		headerHeight = colHeaderHeight + groupHeight;
		groupHeaderHeight = groupHeight;
	}

	private void computeHeaderHeight() {
		estimate(this::computeHeaderHeight);
	}

	/**
	 * The height a header renderer asks for at the given width. In the default mode a
	 * word-wrapping header counts its wrapped lines only with auto height (as
	 * {@link #setAutoHeight(boolean)} documents); stock measures a group header at the width it
	 * was last painted with (zero before its first paint).
	 */
	int headerRendererHeight(final GridHeaderRenderer renderer, final GC gc, final int width, final Object value) {
		if (GridViewport.UPSTREAM_FIXES && renderer.isWordWrap() && !autoHeight) {
			renderer.setWordWrap(false);
			try {
				return renderer.computeSize(gc, width, SWT.DEFAULT, value).y;
			} finally {
				renderer.setWordWrap(true);
			}
		}
		return renderer.computeSize(gc, width, SWT.DEFAULT, value).y;
	}

	/* the width of a column group: its visible columns */
	private static int groupWidth(final GridColumnGroup group) {
		int width = 0;
		for (final GridColumn column : group.getColumns()) {
			width += column.isVisible() ? column.getWidth() : 0;
		}
		return width;
	}

	private void computeFooterHeight(final GC gc) {

		int colFooterHeight = 0;
		for (final GridColumn column : columns) {
			colFooterHeight = Math.max(column.getFooterHeight(gc), colFooterHeight);
		}

		footerHeight = colFooterHeight;
	}

	/**
	 * Returns the computed default item height. Currently this method just gets the
	 * preferred size of all the cells in the given row and returns that (it is then
	 * used as the height of all rows with items having a height of -1).
	 *
	 * @param item item to use for sizing
	 * @param gc   GC used to perform font metrics,etc.
	 * @return the row height
	 */
	private int computeItemHeight(final GridItem item, final GC gc) {
		int height = 1;

		if (columns.size() == 0 || items.size() == 0) {
			return height;
		}

		for (final GridColumn column : columns) {
			column.getCellRenderer().setColumn(column.index);
			height = Math.max(height, column.getCellRenderer().computeSize(gc, SWT.DEFAULT, SWT.DEFAULT, item).y);
		}

		if (rowHeaderVisible && rowHeaderRenderer != null) {
			height = Math.max(height, rowHeaderRenderer.computeSize(gc, SWT.DEFAULT, SWT.DEFAULT, item).y);
		}

		return height <= 0 ? 16 : height;
	}

	private int computeItemHeight(final GridItem item) {
		return estimateWithResult(sizingGC -> computeItemHeight(item, sizingGC));
	}

	/**
	 * Returns the x position of the given column. Takes into account scroll
	 * position. Fixed columns always return their unscrolled on-screen x so
	 * they sit on top of the scrollable area when overlaid.
	 *
	 * @param column given column
	 * @return x position
	 */
	private int getColumnHeaderXPosition(final GridColumn column) {
		if (!column.isVisible()) {
			return -1;
		}
		final GridColumnMetrics lanes = columnLanes();
		if (lanes != null) {
			// G6: the prefix sums, O(1) after a change's O(c) rebuild
			return lanes.headerX(column, column.isFixed() ? 0 : getHScrollSelectionInPixels(), rowHeaderVisible,
					rowHeaderWidth);
		}

		int x = 0;

		// Fixed columns are always painted at their unscrolled position so the
		// frozen overlay aligns with mouse hits, editors, and drag indicators.
		if (!column.isFixed()) {
			x -= getHScrollSelectionInPixels();
		}

		if (rowHeaderVisible) {
			x += rowHeaderWidth;
		}
		for (final GridColumn column2 : displayOrderedColumns) {

			if (!column2.isVisible()) {
				continue;
			}

			if (column2 == column) {
				break;
			}

			// When laying out a fixed column, only sum widths of preceding
			// fixed columns; preceding scrollable columns sit behind it.
			if (column.isFixed() && !column2.isFixed()) {
				continue;
			}

			x += column2.getWidth();
		}

		return x;
	}

	/**
	 * Returns the total on-screen width occupied by the leading fixed columns
	 * (excluding the row header). Used by hit testing and overlay clipping.
	 *
	 * @return width in pixels of the fixed-column overlay region; 0 if none
	 */
	private int getFixedColumnsWidth() {
		final GridColumnMetrics lanes = columnLanes();
		if (lanes != null) {
			return lanes.fixedRunWidth();
		}
		int width = 0;
		for (final GridColumn column : displayOrderedColumns) {
			if (!column.isVisible()) {
				continue;
			}
			if (!column.isFixed()) {
				break;
			}
			width += column.getWidth();
		}
		return width;
	}

	/**
	 * Returns whether the fixed-column overlay is currently visible (i.e. the
	 * grid has at least one fixed column AND the user has scrolled past where
	 * the unscrolled fixed columns would naturally sit).
	 *
	 * @return true if the overlay is being painted on top of scrolled content
	 */
	private boolean isFixedOverlayActive() {
		final FixedGridColumns fixed = getFixedGridColumns();
		return fixed.hasColumns() && getHScrollSelectionInPixels() > fixed.offset();
	}

	/**
	 * Returns the hscroll selection in pixels. This method abstracts away the
	 * differences between column by column scrolling and pixel based scrolling.
	 *
	 * @return the horizontal scroll selection in pixels
	 */
	private int getHScrollSelectionInPixels() {
		int selection = hScroll.getSelection();
		if (columnScrolling) {
			int pixels = 0;
			for (int i = 0; i < selection; i++) {
				final GridColumn gridColumn = displayOrderedColumns.get(i);
				if (gridColumn.isVisible()) {
					pixels += gridColumn.getWidth();
				} else if (selection < displayOrderedColumns.size() - 1) {
					selection += 1;
				}
			}
			selection = pixels;
		}
		return selection;
	}

	/**
	 * Returns the size of the preferred size of the inner table.
	 *
	 * @return the preferred size of the table.
	 */
	private Point getTableSize() {
		int x = 0;
		int y = 0;

		if (columnHeadersVisible) {
			y += headerHeight();
		}

		if (columnFootersVisible) {
			y += footerHeight();
		}

		y += getGridHeight();

		if (rowHeaderVisible) {
			x += rowHeaderWidth;
		}

		for (final GridColumn column : columns) {
			if (column.isVisible()) {
				x += column.getWidth();
			}
		}

		return new Point(x, y);
	}

	/**
	 * Manages the header column dragging and calculates the drop point, triggers a
	 * redraw.
	 *
	 * @param x mouse x
	 * @return true if this event has been consumed.
	 */
	private boolean handleColumnDragging(final int x) {

		GridColumn local_dragDropBeforeColumn = null;
		GridColumn local_dragDropAfterColumn = null;

		int x2 = 1;

		if (rowHeaderVisible) {
			x2 += rowHeaderWidth + 1;
		}

		x2 -= getHScrollSelectionInPixels();

		GridColumn previousVisibleCol = null;
		boolean nextVisibleColumnIsBeforeCol = false;
		GridColumn firstVisibleCol = null;
		GridColumn lastVisibleCol = null;

		if (x < x2) {
			for (final GridColumn column : displayOrderedColumns) {
				if (!column.isVisible()) {
					continue;
				}
				local_dragDropBeforeColumn = column;
				break;
			}
			local_dragDropAfterColumn = null;
		} else {
			for (final GridColumn column : displayOrderedColumns) {
				if (!column.isVisible()) {
					continue;
				}

				if (firstVisibleCol == null) {
					firstVisibleCol = column;
				}
				lastVisibleCol = column;

				if (nextVisibleColumnIsBeforeCol) {
					local_dragDropBeforeColumn = column;
					nextVisibleColumnIsBeforeCol = false;
				}

				if (x >= x2 && x <= x2 + column.getWidth()) {
					if (x <= x2 + column.getWidth() / 2) {
						local_dragDropBeforeColumn = column;
						local_dragDropAfterColumn = previousVisibleCol;
					} else {
						local_dragDropAfterColumn = column;

						// the next visible column is the before col
						nextVisibleColumnIsBeforeCol = true;
					}
				}

				x2 += column.getWidth();
				previousVisibleCol = column;
			}

			if (local_dragDropBeforeColumn == null) {
				local_dragDropAfterColumn = lastVisibleCol;
			}
		}

		currentHeaderDragX = x;

		if (local_dragDropBeforeColumn != dragDropBeforeColumn
				|| dragDropBeforeColumn == null && dragDropAfterColumn == null) {
			dragDropPointValid = true;

			// Determine if valid drop point
			if (columnGroups.length != 0) {

				if (columnBeingPushed.getColumnGroup() == null) {
					if (local_dragDropBeforeColumn != null && local_dragDropAfterColumn != null
							&& local_dragDropBeforeColumn.getColumnGroup() != null && local_dragDropBeforeColumn
									.getColumnGroup() == local_dragDropAfterColumn.getColumnGroup()) {
						// Dont move a column w/o a group in between two columns
						// in the same group
						dragDropPointValid = false;
					}
				} else {
					if (!(local_dragDropBeforeColumn != null
							&& local_dragDropBeforeColumn.getColumnGroup() == columnBeingPushed.getColumnGroup())
							&& !(local_dragDropAfterColumn != null && local_dragDropAfterColumn
									.getColumnGroup() == columnBeingPushed.getColumnGroup())) {
						// Dont move a column with a group
						dragDropPointValid = false;
					}
				}
			} else {
				dragDropPointValid = true;
			}
		}

		dragDropBeforeColumn = local_dragDropBeforeColumn;
		dragDropAfterColumn = local_dragDropAfterColumn;

		final Rectangle clientArea = getClientArea();
		redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

		return true;
	}

	/**
	 * Handles the moving of columns after a column is dropped.
	 */
	private void handleColumnDrop() {
		draggingColumn = false;

		if (dragDropBeforeColumn != columnBeingPushed && dragDropAfterColumn != columnBeingPushed
				&& (columnGroups.length == 0 || dragDropPointValid)) {

			int notifyFrom = displayOrderedColumns.indexOf(columnBeingPushed);
			int notifyTo = notifyFrom;

			displayOrderedColumns.remove(columnBeingPushed);

			if (dragDropBeforeColumn == null) {

				notifyTo = displayOrderedColumns.size();
				displayOrderedColumns.add(columnBeingPushed);
			} else if (dragDropAfterColumn == null) {
				displayOrderedColumns.add(0, columnBeingPushed);
				notifyFrom = 0;
			} else {
				int insertAtIndex = 0;

				if (columnGroups.length != 0) {
					// ensure that we aren't putting this column into a group,
					// this is possible if
					// there are invisible columns between the after and before
					// cols

					if (dragDropBeforeColumn.getColumnGroup() == columnBeingPushed.getColumnGroup()) {
						insertAtIndex = displayOrderedColumns.indexOf(dragDropBeforeColumn);
					} else if (dragDropAfterColumn.getColumnGroup() == columnBeingPushed.getColumnGroup()) {
						insertAtIndex = displayOrderedColumns.indexOf(dragDropAfterColumn) + 1;
					} else {
						if (dragDropBeforeColumn.getColumnGroup() == null) {
							insertAtIndex = displayOrderedColumns.indexOf(dragDropBeforeColumn);
						} else {
							final GridColumnGroup beforeGroup = dragDropBeforeColumn.getColumnGroup();
							insertAtIndex = displayOrderedColumns.indexOf(dragDropBeforeColumn);
							while (insertAtIndex > 0
									&& displayOrderedColumns.get(insertAtIndex - 1).getColumnGroup() == beforeGroup) {
								insertAtIndex--;
							}

						}
					}
				} else {
					insertAtIndex = displayOrderedColumns.indexOf(dragDropBeforeColumn);
				}
				displayOrderedColumns.add(insertAtIndex, columnBeingPushed);
				notifyFrom = Math.min(notifyFrom, insertAtIndex);
				notifyTo = Math.max(notifyTo, insertAtIndex);
			}

			for (int i = notifyFrom; i <= notifyTo; i++) {
				displayOrderedColumns.get(i).fireMoved();
			}
			columnOrderChanged();
		}
		redraw();
	}

	/**
	 * Determines if the mouse is pushing the header but has since move out of the
	 * header bounds and therefore should be drawn unpushed. Also initiates a column
	 * header drag when appropriate.
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return true if this event has been consumed.
	 */
	private boolean handleColumnHeaderHoverWhilePushing(final int x, final int y) {
		final GridColumn overThis = overColumnHeader(x, y);

		if (overThis == columnBeingPushed != pushingAndHovering) {
			pushingAndHovering = overThis == columnBeingPushed;
			redraw();
		}
		if (columnBeingPushed.getMoveable()) {

			if (pushingAndHovering && Math.abs(startHeaderPushX - x) > 3) {

				// stop pushing
				pushingColumn = false;
				columnBeingPushed.getHeaderRenderer().setMouseDown(false);
				columnBeingPushed.getHeaderRenderer().setHover(false);

				// now dragging
				draggingColumn = true;
				columnBeingPushed.getHeaderRenderer().setMouseDown(false);

				startHeaderDragX = x;

				dragDropAfterColumn = null;
				dragDropBeforeColumn = null;
				dragDropPointValid = true;

				handleColumnDragging(x);
			}
		}

		return true;
	}

	/**
	 * Determines if a column group header has been clicked and forwards the event
	 * to the header renderer.
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return true if this event has been consumed.
	 */
	private boolean handleColumnGroupHeaderClick(final int x, final int y) {

		if (!columnHeadersVisible) {
			return false;
		}

		final GridColumnGroup overThis = overColumnGroupHeader(x, y);

		if (overThis == null) {
			return false;
		}

		int headerX = 0;
		if (rowHeaderVisible) {
			headerX += rowHeaderWidth;
		}

		int width = 0;
		boolean firstCol = false;

		for (final GridColumn col : displayOrderedColumns) {
			if (col.getColumnGroup() == overThis && col.isVisible()) {
				firstCol = true;
				width += col.getWidth();
			}
			if (!firstCol && col.isVisible()) {
				headerX += col.getWidth();
			}
		}

		overThis.getHeaderRenderer().setBounds(headerX - getHScrollSelectionInPixels(), 0, width, groupHeaderHeight());
		return overThis.getHeaderRenderer().notify(IInternalWidget.LeftMouseButtonDown, new Point(x, y), overThis);
	}

	/**
	 * Determines if a column header has been clicked, updates the renderer state
	 * and triggers a redraw if necesary.
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return true if this event has been consumed.
	 */
	private boolean handleColumnHeaderPush(final int x, final int y) {
		if (!columnHeadersVisible) {
			return false;
		}

		final ScrollBar verticalBar = getVerticalBar();
		final boolean clickOnScrollBar = x >= getClientArea().width;
		if (clickOnScrollBar && verticalBar != null && verticalBar.isVisible()) {
			// Bug 273916 : if one clicks on the tooltip and the mouse is located on the
			// scrollbar, simulate a click on the scrollbar
			verticalBar.setSelection(verticalBar.getSelection() - verticalBar.getIncrement());
		}

		final GridColumn overThis = overColumnHeader(x, y);
		if (overThis == null) {
			return false;
		}

		columnBeingPushed = overThis;

		// draw pushed
		columnBeingPushed.getHeaderRenderer().setMouseDown(true);
		columnBeingPushed.getHeaderRenderer().setHover(true);
		pushingAndHovering = true;
		redraw();

		startHeaderPushX = x;
		pushingColumn = true;

		setCapture(true);

		return true;
	}

	private boolean handleColumnFooterPush(final int x, final int y) {
		if (!columnFootersVisible) {
			return false;
		}

		return overColumnFooter(x, y) != null;
	}

	/**
	 * Sets the new width of the column being resized and fires the appropriate
	 * listeners.
	 *
	 * @param x mouse x
	 */
	private void handleColumnResizerDragging(final int x) {
		int delta = x - resizingStartX;
		// If resizing inverted (next column after FILL), invert the delta
		if (resizingInverted) {
			delta = -delta;
		}
		int newWidth = resizingColumnStartWidth + delta;
		if (newWidth < MIN_COLUMN_HEADER_WIDTH) {
			newWidth = MIN_COLUMN_HEADER_WIDTH;
		}

		if (columnScrolling) {
			int maxWidth = getClientArea().width;
			if (rowHeaderVisible) {
				maxWidth -= rowHeaderWidth;
			}
			if (newWidth > maxWidth) {
				newWidth = maxWidth;
			}
		}

		if (newWidth == columnBeingResized.getWidth()) {
			return;
		}

		columnBeingResized.setWidth(newWidth, false);
		scrollValuesObsolete = true;

		final Rectangle clientArea = getClientArea();
		redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

		columnBeingResized.fireResized();

		fireColumnsMoved();
	}

	void fireColumnsMoved() {
		for (int index = displayPosition(columnBeingResized) + 1; index < displayOrderedColumns
				.size(); index++) {
			final GridColumn col = displayOrderedColumns.get(index);
			if (col.isVisible()) {
				col.fireMoved();
			}
		}
	}

	void handlePacked(final GridColumn column) {
		int index = 0;

		if (getHorizontalBar() != null) {
			if (!getHorizontalBar().isVisible()) {
				index = displayPosition(column);
			}
		}

		for (; index < displayOrderedColumns.size(); index++) {
			final GridColumn col = displayOrderedColumns.get(index);
			if (col.isVisible()) {
				col.fireMoved();
			}
		}
	}

	/**
	 * Sets the new height of the item of the row being resized and fires the
	 * appropriate listeners.
	 *
	 * @param x mouse x
	 */
	private void handleRowResizerDragging(final int y) {
		int newHeight = resizingRowStartHeight + y - resizingStartY;
		if (newHeight < MIN_ROW_HEADER_HEIGHT) {
			newHeight = MIN_ROW_HEADER_HEIGHT;
		}

		if (newHeight > getClientArea().height) {
			newHeight = getClientArea().height;
		}

		if (rowBeingResized == null || newHeight == rowBeingResized.getHeight()) {
			return;
		}

		final Event e = new Event();
		e.item = rowBeingResized;
		e.widget = this;
		e.detail = newHeight;

		rowBeingResized.notifyListeners(SWT.Resize, e);

		if (e.doit == false) {
			return;
		}

		newHeight = e.detail;

		if (newHeight < MIN_ROW_HEADER_HEIGHT) {
			newHeight = MIN_ROW_HEADER_HEIGHT;
		}

		if (newHeight > getClientArea().height) {
			newHeight = getClientArea().height;
		}

		rowBeingResized.setHeight(newHeight);
		scrollValuesObsolete = true;

		final Rectangle clientArea = getClientArea();
		redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);
	}

	/**
	 * Determines if the mouse is hovering on a column resizer and changes the
	 * pointer and sets field appropriately.
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return true if this event has been consumed.
	 */
	private boolean handleHoverOnColumnResizer(final int x, final int y) {
		boolean over = false;
		if (y <= headerHeight()) {
			int x2 = 0;

			if (rowHeaderVisible) {
				x2 += rowHeaderWidth;
			}

			x2 -= getHScrollSelectionInPixels();
			final int extraFill = getExtraFill();
			for (int i = 0; i < displayOrderedColumns.size(); i++) {
				final GridColumn column = displayOrderedColumns.get(i);
				if (!column.isVisible()) {
					continue;
				}
				x2 += column.getWidth(extraFill);

				if (x2 >= x - COLUMN_RESIZER_THRESHOLD && x2 <= x + COLUMN_RESIZER_THRESHOLD) {
					if (column.getResizeable()) {
						if (column.getColumnGroup() != null && y <= groupHeaderHeight()) {
							// if this is not the last column
							if (column != column.getColumnGroup().getLastVisibleColumn()) {
								break;
							}
						}

						over = true;
						columnBeingResized = column;
						resizingInverted = false;

						// If this column has FILL style, we should resize the next column instead
						if (column.isFill()) {
							// Find the next visible column
							GridColumn nextColumn = null;
							for (int j = i + 1; j < displayOrderedColumns.size(); j++) {
								final GridColumn candidate = displayOrderedColumns.get(j);
								if (candidate.isVisible() && candidate.getResizeable()) {
									nextColumn = candidate;
									break;
								}
							}
							if (nextColumn != null) {
								columnBeingResized = nextColumn;
								resizingInverted = true;
							}
						}
					}
					break;
				}
			}
		}

		if (over != hoveringOnColumnResizer) {
			if (over) {
				setCursor(getDisplay().getSystemCursor(SWT.CURSOR_SIZEWE));
			} else {
				columnBeingResized = null;
				resizingInverted = false;
				setCursor(null);
			}
			hoveringOnColumnResizer = over;
		}
		return over;
	}

	/**
	 * Determines if the mouse is hovering on a row resizer and changes the pointer
	 * and sets field appropriately.
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return true if this event has been consumed.
	 */
	private boolean handleHoverOnRowResizer(final int x, final int y) {
		rowBeingResized = null;
		boolean over = false;
		if (x <= rowHeaderWidth) {
			int y2 = 0;

			if (columnHeadersVisible) {
				y2 += headerHeight();
			}

			int row = getTopIndex();
			while (row < items.size() && y2 <= getClientArea().height) {
				if (rowsIndexed()) {
					row = viewport.nextVisibleIndex(row);
					if (row < 0) {
						break;
					}
				}
				final GridItem currItem = items.get(row);
				if (currItem.isVisible()) {
					y2 += currItem.getHeight() + 1;

					if (y2 >= y - ROW_RESIZER_THRESHOLD && y2 <= y + ROW_RESIZER_THRESHOLD) {
						// if (currItem.isResizeable())
						{
							over = true;
							rowBeingResized = currItem;
						}
						// do not brake here, because in case of overlapping
						// row resizers we need to find the last one
					} else {
						if (rowBeingResized != null) {
							// we have passed all (overlapping) row resizers, so break
							break;
						}
					}
				}
				row++;
			}
		}

		if (over != hoveringOnRowResizer) {
			if (over) {
				setCursor(getDisplay().getSystemCursor(SWT.CURSOR_SIZENS));
			} else {
				rowBeingResized = null;
				setCursor(null);
			}
			hoveringOnRowResizer = over;
		}
		return over;
	}

	/**
	 * Returns the cell at the given point in the receiver or null if no such cell
	 * exists. The point is in the coordinate system of the receiver.
	 *
	 * @param point the point used to locate the item
	 * @return the cell at the given point
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the point
	 *                                      is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public Point getCell(final Point point) {
		checkWidget();

		if (point == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (point.x < 0 || point.x > getClientArea().width) {
			return null;
		}

		final GridItem item = getItem(point);
		final GridColumn column = getColumn(point);

		if (item != null && column != null) {
			return new Point(column.index, item.getRowIndex());
		}

		return null;
	}

	/**
	 * Paints.
	 *
	 * @param event paint event
	 */
	private void onPaint(final PaintEvent event) {
		// this paint consumes what was owed; an invalidation made while it runs is owed again
		wholeClientOwed = false;
		paintPasses++;
		// brief rule 24, hidden viewports: a paint means visible; deltas made while hidden are applied
		// here as one window patch (scroll values, window), then this one pass paints them
		applyHiddenPatch();
		painting = true;
		try {
			paintNow(event);
		} finally {
			painting = false;
		}
		if (evictingCold()) {
			evictCold();
		}
		paintEpoch = (paintEpoch + 1) & 0x7fffffff;
		schedulePrefetch();
	}

	private void paintNow(final PaintEvent event) {
		if (headerUnmeasured || footerUnmeasured) {
			measureChrome();
		}
		final InsertMark insertMark = new InsertMark(); // we will populate these values while drawing the cells
		paintCellCount = 0;
		paintColumnVisits = 0;
		paintCulledRows = 0;

		final GC gc = event.gc;
		paintedPixels += (long) event.width * event.height;
		final Rectangle originalClipping = gc.getClipping();

		gc.setBackground(getBackground());
		final Point controlSize = getSize();
		this.drawBackground(gc, 0, 0, controlSize.x, controlSize.y);

		if (scrollbarsClientArea != null && !scrollbarsClientArea.equals(getClientArea())) {
			// Platform compensation, both modes: SWT GTK/X11 omits the Resize after GTK allocated the
			// new client area. It sends the Resize of a scroll bar shown or hidden inside
			// ScrollBar.setVisible, before GTK has allocated (Scrollable.getClientArea reads the last
			// allocation there; RESIZE_ON_GETCLIENTAREA is Wayland's only), and none once GTK has:
			// Control sends one only when the control's own bounds change. The bars were measured on
			// the old area: one row too many or too few in the thumb, a selection clamped against the
			// wrong page. Do what that missing Resize would have done (onResize): the bars, the top and
			// the bottom row follow the area this paint shows. This supplies a platform event and
			// changes none of stock's own answers, so the original mode gets it too. win32 resizes the
			// client area inside ShowScrollBar, so there the area always equals it here.
			scrollValuesObsolete = true;
			topIndex = -1;
			bottomIndex = -1;
		}
		if (scrollValuesObsolete && (frozenPlanes & PLANE_SCROLLBARS) == 0) {
			updateScrollbars();
			scrollValuesObsolete = false;
		}
		if (viewportEventPending) {
			viewportEventPending = false;
			fireViewportChanged();
		}

		final int extraFill = getExtraFill(controlSize);
		final Rectangle clientArea = getClientArea();
		final int hscroll = getHScrollSelectionInPixels();
		final FixedGridColumns fixed = getFixedGridColumns();
		final boolean fixedOverlayActive = fixed.hasColumns() && hscroll > fixed.offset();
		final int header = columnHeadersVisible ? headerHeight() : 0;
		final int footer = columnFootersVisible ? footerHeight() : 0;
		final Rectangle bodyRect = GridViewportDamage.scrollDamage(clientArea, header, footer, false);
		final int paintPlan = GridPaintDAG.plan(
				originalClipping, clientArea, headerHeight(), footerHeight(),
				columnHeadersVisible, columnFootersVisible, fixedOverlayActive, draggingColumn);

		// Z0: what header renderers paint below their bounds, under the body, where the stock Grid
		// (header first, rows over it) shows it. Only renderers that declare such rows are painted
		// for damage below the header; the others stay out of body damage.
		final int overflow = columnHeadersVisible ? headerOverflowBelow(extraFill, clientArea.width) : 0;
		if (overflow > 0 && headerHeight() < clientArea.height) {
			final Rectangle band = originalClipping.intersection(new Rectangle(
					clientArea.x, clientArea.y + headerHeight(), clientArea.width, overflow));
			if (!band.isEmpty()) {
				underlayPass = true;
				try (GridGCProxy underlay = GridGCProxy.wrap(gc).clip(band)) {
					paintHeader(underlay.gc(), extraFill);
				} finally {
					underlayPass = false;
				}
			}
		}

		// Body projection and spanning-row discovery are unnecessary for chrome-only damage.
		if (GridPaintDAG.includes(paintPlan, GridPaintDAG.BODY | GridPaintDAG.FIXED)) {
			paintBody(gc, originalClipping, clientArea, extraFill, hscroll, fixed,
					fixedOverlayActive, bodyRect, paintPlan, insertMark);
		}

		// Z3: fixed chrome. Vertical body scrolling must not paint these planes.
		if (columnHeadersVisible && GridPaintDAG.includes(paintPlan, GridPaintDAG.HEADER)) {
			final Rectangle headerRect = new Rectangle(
					clientArea.x, clientArea.y, clientArea.width, Math.min(headerHeight(), clientArea.height));
			try (GridGCProxy headerGc = GridGCProxy.wrap(gc).clip(originalClipping.intersection(headerRect))) {
				paintHeader(headerGc.gc(), extraFill);
			}
		}

		if (columnFootersVisible && GridPaintDAG.includes(paintPlan, GridPaintDAG.FOOTER)) {
			final int footerY = Math.max(clientArea.y, clientArea.y + clientArea.height - footerHeight());
			final Rectangle footerRect = new Rectangle(
					clientArea.x, footerY, clientArea.width, Math.min(footerHeight(), clientArea.height));
			try (GridGCProxy footerGc = GridGCProxy.wrap(gc).clip(originalClipping.intersection(footerRect))) {
				paintFooter(footerGc.gc());
			}
		}

		// Z4: body-local transient insertion feedback, clipped away from header/footer chrome.
		if (insertMark.posFound && GridPaintDAG.includes(paintPlan, GridPaintDAG.BODY)) {
			final Rectangle insertClip = originalClipping.intersection(bodyRect);
			try (GridGCProxy insertGc = GridGCProxy.wrap(gc).clip(insertClip)) {
				insertMarkRenderer.paint(insertGc.gc(),
						new Rectangle(insertMark.posX1, insertMark.posY, insertMark.posX2 - insertMark.posX1, 0));
			}
		}

		// Z4: column drag feedback is last so frozen columns can never cover it.
		if (draggingColumn && GridPaintDAG.includes(paintPlan, GridPaintDAG.OVERLAY)) {
			if ((dragDropAfterColumn != null || dragDropBeforeColumn != null)
					&& dragDropAfterColumn != columnBeingPushed && dragDropBeforeColumn != columnBeingPushed
					&& dragDropPointValid) {
				final Rectangle overlayClip = originalClipping.intersection(bodyRect);
				try (GridGCProxy overlayGc = GridGCProxy.wrap(gc).clip(overlayClip)) {
					final GC overlay = overlayGc.gc();
					int x;
					if (dragDropBeforeColumn != null) {
						x = getColumnHeaderXPosition(dragDropBeforeColumn);
					} else {
						x = getColumnHeaderXPosition(dragDropAfterColumn) + dragDropAfterColumn.getWidth();
					}

					final Point size = dropPointRenderer.computeSize(overlay, SWT.DEFAULT, SWT.DEFAULT, null);
					x -= size.x / 2;
					if (x < 0) {
						x = 0;
					}
					dropPointRenderer.setBounds(x - 1, headerHeight() + DROP_POINT_LOWER_OFFSET, size.x, size.y);
					dropPointRenderer.paint(overlay, null);
				}
			}
		}
	}

	/** Prepare and paint the scrolling/fixed body only after its damage plane is admitted. */
	private void paintBody(final GC gc, final Rectangle originalClipping, final Rectangle clientArea,
			final int extraFill, final int hscroll, final FixedGridColumns fixed,
			final boolean fixedOverlayActive, final Rectangle bodyRect, final int paintPlan,
			final InsertMark insertMark) {
		int y = 0;
		final GridCellSpanManager cellSpanManager = acquireSpanScratch();
		try {

			/*
			 * Geometry always reserves the chrome plane, but chrome is painted after the
			 * scrolling and fixed body planes. This makes the visual z-order explicit:
			 * background -> body -> fixed -> chrome -> transient overlay.
			 */
			if (columnHeadersVisible) {
				y += headerHeight();
			}

			final int availableHeight = clientArea.height - y;
			int visibleRows = availableHeight / itemHeight + 1;
			if (items.size() > 0 && availableHeight > 0) {
				final RowRange range = getRowRange(getTopIndex(), availableHeight, false, false);
				if (range.height >= availableHeight) {
					visibleRows = range.rows;
				} else {
					visibleRows = range.rows + (availableHeight - range.height) / itemHeight + 1;
				}
			}

			final int firstVisibleIndex = getTopIndex();
			int firstItemToDraw = firstVisibleIndex;

			final List<GridColumn> cols = displayOrderedColumns;
			if (hasSpanning) {
				if (usesIndexedRowSpans()) {
					firstItemToDraw = rowSpanPaintStart(firstVisibleIndex);
				} else {
					// Custom DataVisualizer implementations may compute row spans dynamically.
					// Preserve the historical query path for that extension contract.
					for (int rowIndex = 0; rowIndex < firstVisibleIndex && rowIndex < items.size(); rowIndex++) {
						int colIndex = 0;
						int maxRowSpanForItem = 0;
						for (final GridColumn column : cols) {
							if (!column.isVisible()) {
								colIndex++;
								continue;
							}
							final int rowSpan = items.get(rowIndex).getRowSpan(colIndex);
							maxRowSpanForItem = rowSpan > maxRowSpanForItem ? rowSpan : maxRowSpanForItem;
							colIndex++;
						}
						if (rowIndex + maxRowSpanForItem >= firstVisibleIndex) {
							firstItemToDraw = rowIndex;
							break;
						}
						rowIndex += maxRowSpanForItem;
					}
				}

				for (int rowIndex = firstItemToDraw; rowIndex < firstVisibleIndex && rowIndex < items.size(); rowIndex++) {
					final GridItem itemForRow = items.get(rowIndex);
					if (itemForRow.isVisible()) {
						y = y - itemForRow.getHeight() - 1;
					}
				}
			}

			// Z1: scrolling body.
			if (GridPaintDAG.includes(paintPlan, GridPaintDAG.BODY)) {
				paintedTopIndex = firstVisibleIndex;
				paintedHScroll = hscroll;
				paintedOverlay = fixedOverlayActive;
				bodyPaintCount++;
				final Rectangle bodyClipping = originalClipping.intersection(bodyRect);
				try (GridGCProxy bodyGc = GridGCProxy.wrap(gc).clip(bodyClipping)) {
					paintRows(cols, false, firstItemToDraw, visibleRows, hscroll, cellSpanManager,
							bodyGc.gc(), bodyClipping, y, clientArea, firstVisibleIndex, insertMark, extraFill);
				}
			}

			// Z2: frozen columns occlude the scrolling body, never transient feedback.
			if (fixedOverlayActive && GridPaintDAG.includes(paintPlan, GridPaintDAG.FIXED)) {
				final int fixedX = rowHeaderVisible ? rowHeaderWidth : 0;
				final int fixedTop = columnHeadersVisible ? headerHeight() : 0;
				final int fixedBottom = columnFootersVisible ? footerHeight() : 0;
				final Rectangle fixedRect = new Rectangle(fixedX, fixedTop, getFixedColumnsWidth(),
						Math.max(0, clientArea.height - fixedTop - fixedBottom));
				final Rectangle fixedClipping = originalClipping.intersection(fixedRect);
				try (GridGCProxy fixedGc = GridGCProxy.wrap(gc).clip(fixedClipping)) {
					paintRows(fixed.columns(), true, firstItemToDraw, visibleRows, 0, cellSpanManager, fixedGc.gc(),
							fixedClipping, y, clientArea, firstVisibleIndex, insertMark, extraFill);
				}
			}

			// Z2b: pinned rows are a fixed plane of the same Grid over the scrolling body.
			if (pinnedTopRows + pinnedBottomRows > 0 && !items.isEmpty()
					&& GridPaintDAG.includes(paintPlan, GridPaintDAG.BODY)) {
				paintPinnedRows(gc, originalClipping, clientArea, extraFill, hscroll, fixed, fixedOverlayActive);
			}
			// Z2c: sticky ancestors remain below the native header but above ordinary tree rows.
			if (stickyAncestorRows && isTree && GridPaintDAG.includes(paintPlan, GridPaintDAG.BODY)) {
				paintStickyAncestorRows(gc, originalClipping, clientArea, extraFill, hscroll, fixed, fixedOverlayActive);
			}

		} finally {
			releaseSpanScratch(cellSpanManager);
		}
	}

	/**
	 * @return {@code true} when no cell can span columns or rows, so the column window may
	 *         skip columns left of the body (a custom visualizer may report spans on its own)
	 */
	private boolean columnWindowActive() {
		return columnWindowEnabled && !hasSpanning && usesBuiltInDataVisualizer();
	}

	/**
	 * Rebuilds {@link #columnLeft} (x of each display-ordered column, hidden columns zero
	 * width) and returns the first display position whose right edge is at or right of 0
	 * when the first column starts at {@code x0}.
	 */
	private int columnWindowStart(final List<GridColumn> cols, final int x0, final int extraFill) {
		final int n = cols.size();
		if (columnLeft.length < n + 1) {
			columnLeft = new int[Math.max(n + 1, columnLeft.length * 2)];
		}
		int left = 0;
		int start = -1;
		columnLeft[0] = 0;
		for (int i = 0; i < n; i++) {
			final GridColumn c = cols.get(i);
			left += c.isVisible() ? c.getWidth(extraFill) : 0;
			columnLeft[i + 1] = left;
			if (start < 0 && x0 + left >= 0) {
				start = i;
			}
		}
		return start < 0 ? n : start;
	}

	private Point cellProbe(final int column, final int row) {
		cellProbe.x = column;
		cellProbe.y = row;
		return cellProbe;
	}


	/**
	 * Opt into the ancestor-header plane of a hierarchical Grid.
	 * The ancestors of its first visible row remain directly below the
	 * column header, root to nearest parent, while its body scrolls beneath.
	 * Columns keep their current horizontal scrolling/frozen semantics.
	 * This setting does not affect flat Grids or the separate pinned-row API.
	 *
	 * @param enabled true to show ancestors above the scrolling rows
	 * @since 1.3
	 */
	public void setStickyAncestorRows(final boolean enabled) {
		checkWidget();
		if (stickyAncestorRows == enabled) return;
		stickyAncestorRows = enabled;
		redraw();
	}

	/** @return whether the Grid's tree-ancestor header plane is enabled. */
	public boolean getStickyAncestorRows() {
		checkWidget();
		return stickyAncestorRows;
	}

	/*
	 * Resolve the first visible row's parent chain. O(tree depth), never
	 * proportional to the logical row count. Row indices, not another set
	 * of GridItems or SWT Controls, are kept in this parent-owned lane.
	 * Rebuild every query: expanded/removed nodes can change the chain
	 * without changing the integer top index.
	 */
	private int resolveStickyAncestors() {
		stickyAncestorDepth = 0;
		if (!stickyAncestorRows || !isTree || items.isEmpty()) return 0;
		final int top = getTopIndex();
		if (top < 0 || top >= items.size()) return 0;
		GridItem parent = items.get(top).getParentItem();
		while (parent != null) {
			if (parent.isVisible()) {
				if (stickyAncestorDepth == stickyAncestorPath.length) {
					stickyAncestorPath = Arrays.copyOf(stickyAncestorPath, stickyAncestorPath.length * 2);
				}
				stickyAncestorPath[stickyAncestorDepth++] = parent.getRowIndex();
			}
			parent = parent.getParentItem();
		}
		return stickyAncestorDepth;
	}

	/*
	 * A sticky row stops at its original subtree's trailing pixel boundary.
	 * The counted primitive row tree answers the end extent in O(log n)
	 * even when the subtree contains millions of unmaterialized descendants.
	 * Sticky ancestor rows are a fork-only feature (setStickyAncestorRows) whose
	 * push-away is its required behaviour in both modes; stock has no such rows to
	 * keep. The original mode's item list has no row index: it walks the shown
	 * rows from the top, only as far as a push can reach (shownExtentUpTo), so the
	 * work stays bounded by the rows of the client area there too.
	 */
	private int pushedStickyTop(final GridItem item, final int slotTop) {
		final long next = (long) item.lastDescendantRow() + 1L;
		final int after = (int) Math.min((long) items.size(), next);
		final int first = getTopIndex();
		if (after <= first) return slotTop;
		final long pixelHeight = (long) item.getHeight() + 1L;
		final int chromeTop = columnHeadersVisible ? headerHeight() : 0;
		final GridRowTree rows = rowTree();
		final long extent;
		if (rows != null) {
			extent = rows.extentBefore(after) - rows.extentBefore(first);
			if (extent < 0) return slotTop;
		} else {
			extent = shownExtentUpTo(first, after, (long) slotTop + pixelHeight - chromeTop);
		}
		final long end = extent >= Long.MAX_VALUE - chromeTop
				? Long.MAX_VALUE : extent + chromeTop;
		return stickyPushedTop(end, pixelHeight, slotTop);
	}

	/*
	 * The pixels of the rows shown from row first up to (not including) row after, in the original
	 * mode's item list, which has no row index. The walk gives up once the pixels reach limit: a
	 * subtree that ends that far down pushes no sticky row (stickyPushedTop keeps it in its slot).
	 * A collapsed or hidden row's descendants are skipped whole, so only shown rows are visited and
	 * the walk stays within the rows of the client area, however many rows the subtree holds.
	 */
	private long shownExtentUpTo(final int first, final int after, final long limit) {
		long extent = 0;
		int row = first;
		while (row < after && extent < limit) {
			final GridItem shown = items.get(row);
			final boolean visible = shown.isVisible();
			if (visible) {
				extent += shown.getHeight() + 1;
			}
			row = visible && shown.isExpanded() ? row + 1 : Math.max(row + 1, shown.lastDescendantRow() + 1);
		}
		return extent;
	}

	/** Pure clamped geometry; the sentinel for a missing ancestor is never returned. */
	static int stickyPushedTop(final long subtreeEndY, final long pixelHeight, final int slotTop) {
		final long wanted = subtreeEndY < Long.MIN_VALUE + pixelHeight
				? Long.MIN_VALUE : subtreeEndY - pixelHeight;
		return (int) Math.max(-(1L << 28), Math.min((long) slotTop, wanted));
	}

	/* The editor is a native Control: never let it cover another clipped header band. */
	private boolean stickyAncestorEditorShown(final int rowIndex) {
		int slot = columnHeadersVisible ? headerHeight() : 0;
		final int bottom = getClientArea().height - (columnFootersVisible ? footerHeight() : 0);
		final int depth = resolveStickyAncestors();
		for (int i = depth - 1; i >= 0 && slot < bottom; i--) {
			final int row = stickyAncestorPath[i];
			final GridItem ancestor = items.get(row);
			final int height = ancestor.getHeight() + 1;
			if (row == rowIndex) {
				final int actual = pushedStickyTop(ancestor, slot);
				return actual == slot && (long) actual + height <= bottom;
			}
			slot = (int) Math.min((long) bottom, (long) slot + height);
		}
		return false;
	}

	/* Find a sticky ancestor's painted screen Y, including the push-away motion. */
	private int stickyAncestorTop(final int rowIndex) {
		int slot = columnHeadersVisible ? headerHeight() : 0;
		final int depth = resolveStickyAncestors();
		for (int i = depth - 1; i >= 0; i--) {
			final int row = stickyAncestorPath[i];
			final GridItem ancestor = items.get(row);
			if (row == rowIndex) return pushedStickyTop(ancestor, slot);
			slot += ancestor.getHeight() + 1;
		}
		return Integer.MIN_VALUE;
	}

	/** Hit-test exactly the visible part of a pushing header, not the hidden area above its slot. */
	private int stickyAncestorRowAt(final int y) {
		if (!stickyAncestorRows || !isTree) return -1;
		int slot = columnHeadersVisible ? headerHeight() : 0;
		final int bottom = getClientArea().height - (columnFootersVisible ? footerHeight() : 0);
		final int depth = resolveStickyAncestors();
		for (int i = depth - 1; i >= 0 && slot < bottom; i--) {
			final int row = stickyAncestorPath[i];
			final GridItem ancestor = items.get(row);
			final int top = pushedStickyTop(ancestor, slot);
			final int end = (int) Math.min((long) bottom, (long) top + ancestor.getHeight() + 1L);
			if (y >= slot && y < end) return row;
			slot = (int) Math.min((long) bottom, (long) slot + ancestor.getHeight() + 1L);
		}
		return -1;
	}

	/*
	 * Paint root to nearest parent over the body. Reuse the very same
	 * renderers, per-cell clipping and fixed-column overlay as pinned rows.
	 * No widget, editor, or backing-store image is created for these headers.
	 */
	private void paintStickyAncestorRows(final GC gc, final Rectangle originalClipping,
			final Rectangle clientArea, final int extraFill, final int hscroll,
			final FixedGridColumns fixed, final boolean fixedOverlayActive) {
		int y = columnHeadersVisible ? headerHeight() : 0;
		final int bottom = clientArea.height - (columnFootersVisible ? footerHeight() : 0);
		final int depth = resolveStickyAncestors();
		final GridItem[] frame;
		if (stickyPaintBusy) {
			// A nested paint must not overwrite the outer pass's stable item identities.
			frame = new GridItem[depth];
		} else {
			if (stickyPaintItems.length < depth) {
				stickyPaintItems = Arrays.copyOf(stickyPaintItems, Math.max(depth, stickyPaintItems.length * 2));
			}
			frame = stickyPaintItems;
			stickyPaintBusy = true;
		}
		try {
			for (int i = 0; i < depth; i++) frame[i] = items.get(stickyAncestorPath[i]);
			for (int i = depth - 1; i >= 0 && y < bottom; i--) {
				if (isDisposed()) return;
				final GridItem item = frame[i];
				if (item.isDisposed() || !item.isVisible()) continue;
				final int row = item.getRowIndex();
				if (row < 0 || row >= items.size() || items.get(row) != item) continue;
				final int extent = item.getHeight() + 1;
				final int pushed = pushedStickyTop(item, y);
				// A pushing subheading travels underneath its parent's reserved
				// slot; never paint on the pinned parent or the real column header.
				final Rectangle band = new Rectangle(clientArea.x, y, clientArea.width,
						Math.max(0, bottom - y));
				final Rectangle clip = originalClipping.intersection(band);
				if (!clip.isEmpty()) {
					paintPinnedPlane(gc, clip, clientArea, extraFill, hscroll,
							fixed, fixedOverlayActive, row, 1, pushed);
				}
				y = (int) Math.min((long) bottom, (long) y + extent);
			}
		} finally {
			Arrays.fill(frame, 0, depth, null);
			if (frame == stickyPaintItems) stickyPaintBusy = false;
		}
	}

	private void paintPinnedRows(final GC gc, final Rectangle originalClipping, final Rectangle clientArea,
			final int extraFill, final int hscroll, final FixedGridColumns fixed, final boolean fixedOverlayActive) {
		final int top = Math.min(pinnedTopRows, items.size());
		final int bottom = Math.min(pinnedBottomRows, items.size() - top);
		if (top > 0) {
			final int y = columnHeadersVisible ? headerHeight() : 0;
			paintPinnedPlane(gc, originalClipping, clientArea, extraFill, hscroll, fixed, fixedOverlayActive, 0,
					top, y);
		}
		if (bottom > 0) {
			final int first = items.size() - bottom;
			final int y = clientArea.height - (columnFootersVisible ? footerHeight() : 0)
					- pinnedHeight(first, items.size());
			paintPinnedPlane(gc, originalClipping, clientArea, extraFill, hscroll, fixed, fixedOverlayActive, first,
					bottom, y);
		}
	}

	private void paintPinnedPlane(final GC gc, final Rectangle originalClipping, final Rectangle clientArea,
			final int extraFill, final int hscroll, final FixedGridColumns fixed, final boolean fixedOverlayActive,
			final int first, final int count, final int y) {
		final int bodyTop = columnHeadersVisible ? headerHeight() : 0;
		final int bodyBottom = clientArea.height - (columnFootersVisible ? footerHeight() : 0);
		final int planeTop = Math.max(bodyTop, y);
		final int planeBottom = Math.min(bodyBottom, y + pinnedHeight(first, first + count));
		if (planeBottom <= planeTop) {
			return;
		}
		final Rectangle plane = new Rectangle(clientArea.x, planeTop, clientArea.width, planeBottom - planeTop);
		final Rectangle clip = originalClipping.intersection(plane);
		if (clip.isEmpty()) {
			return;
		}
		// Same GC state as the body pass (no proxy round trip): the plane must print the exact
		// pixels the body prints for the same rows.
		final GridCellSpanManager planeSpans = acquireSpanScratch();
		try {
			final Rectangle savedClip = gc.getClipping();
			final Color savedBackground = gc.getBackground();
			try {
				gc.setClipping(clip);
				// the plane is opaque: cells without a background colour must not draw over the
				// scrolled rows beneath, so the plane starts from the Grid background as onPaint does
				gc.setBackground(getBackground());
				gc.fillRectangle(plane);
				paintRows(displayOrderedColumns, false, first, count, hscroll, planeSpans, gc, clip, y,
						clientArea, first, new InsertMark(), extraFill);
			} finally {
				gc.setBackground(savedBackground);
				gc.setClipping(savedClip);
			}
			// Pinned body and frozen overlay previously had independent span plans.
			planeSpans.resetForPaint();
			if (fixedOverlayActive) {
				final int fixedX = rowHeaderVisible ? rowHeaderWidth : 0;
				final Rectangle fixedClip = clip
						.intersection(new Rectangle(fixedX, planeTop, getFixedColumnsWidth(), planeBottom - planeTop));
				if (!fixedClip.isEmpty()) {
					try (GridGCProxy fixedGc = GridGCProxy.wrap(gc).clip(fixedClip)) {
						paintRows(fixed.columns(), true, first, count, 0, planeSpans, fixedGc.gc(),
								fixedClip, y, clientArea, first, new InsertMark(), extraFill);
					}
				}
			}
		} finally {
			releaseSpanScratch(planeSpans);
		}
	}

	/** Height of items {@code [from, to)} as painted (item height plus the grid line). */
	private int pinnedHeight(final int from, final int to) {
		int h = 0;
		for (int r = from; r < to; r++) {
			h += items.get(r).getHeight() + 1;
		}
		return h;
	}

	/** @return the pinned item index under body y, or -1 when y is not on a pinned plane */
	private int pinnedRowAt(final int y) {
		if (pinnedTopRows + pinnedBottomRows == 0 || items.isEmpty()) {
			return -1;
		}
		final int top = Math.min(pinnedTopRows, items.size());
		final int bottom = Math.min(pinnedBottomRows, items.size() - top);
		int y0 = columnHeadersVisible ? headerHeight() : 0;
		for (int r = 0; r < top; r++) {
			final int h = items.get(r).getHeight() + 1;
			if (y >= y0 && y < y0 + h) {
				return r;
			}
			y0 += h;
		}
		final int first = items.size() - bottom;
		y0 = getClientArea().height - (columnFootersVisible ? footerHeight() : 0) - pinnedHeight(first, items.size());
		for (int r = first; r < items.size(); r++) {
			final int h = items.get(r).getHeight() + 1;
			if (y >= y0 && y < y0 + h) {
				return r;
			}
			y0 += h;
		}
		return -1;
	}

	/**
	 * Freezes the first {@code top} and the last {@code bottom} items: they are painted as a
	 * fixed plane of the Grid below the column header and above the footer while the other
	 * rows scroll beneath them, like the fixed columns of {@link GridColumn#setFixed(boolean)}.
	 * They stay ordinary items (index, selection, events); {@link #getItem(Point)} returns
	 * the pinned item on the plane. With
	 * {@link org.eclipse.nebula.widgets.grid.model.RowPermutation#setPinnedRows(int[], int[])}
	 * the frozen items are chosen model rows. {@code 0, 0} (the default) disables the plane.
	 *
	 * @param top    number of leading items to freeze
	 * @param bottom number of trailing items to freeze
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_ARGUMENT - if a count is
	 *                                     negative or the Grid has child items</li>
	 *                                     </ul>
	 * @exception org.eclipse.swt.SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the receiver
	 *                                     has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 * @since 1.3
	 */
	/**
	 * Chooses how materialized items of a flat {@code SWT.VIRTUAL} Grid stay resident. With
	 * {@link #RESIDENCY_EVICT_COLD} at most {@code capacity} items are kept: after each paint the
	 * least recently painted cold items are released and their texts, colours, fonts, images,
	 * spans, check state, height and header fields are kept by model row; scrolling back creates
	 * a new item with that payload and no second {@code SWT.SetData}. Callers that keep
	 * references to items must not use it (identity is not stable); items with
	 * {@code Widget.getData()} are never released. {@code 0} restores the default.
	 *
	 * @param flags    0 or {@link #RESIDENCY_EVICT_COLD}
	 * @param capacity maximum resident items when evicting, at least 1
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_ARGUMENT - for unknown flags or
	 *                                     a capacity below 1</li>
	 *                                     </ul>
	 * @exception org.eclipse.swt.SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the receiver
	 *                                     has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 * @since 1.3
	 */
	public void setItemResidency(final int flags, final int capacity) {
		checkWidget();
		if (capacity < 1 || (flags & ~RESIDENCY_EVICT_COLD) != 0) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		residencyFlags = flags;
		residencyCapacity = (flags & RESIDENCY_EVICT_COLD) != 0 ? capacity : Integer.MAX_VALUE;
	}

	/**
	 * @return the residency flags set by {@link #setItemResidency(int, int)}
	 * @since 1.3
	 */
	public int getItemResidency() {
		checkWidget();
		return residencyFlags;
	}

	private boolean evictingCold() {
		return (residencyFlags & RESIDENCY_EVICT_COLD) != 0 && usesSparseVirtualItems()
				&& usesBuiltInDataVisualizer();
	}

	/** Releases least recently painted cold items until the capacity holds. */
	private void evictCold() {
		final GridVirtualItemList sparse = sparseVirtualItems();
		final int excess = sparse.materializedCount() - residencyCapacity;
		if (excess <= 0) {
			return;
		}
		final int required = sparse.materializedCount();
		if (evictionScratch.length < required) {
			// Grow on capacity misses. The shared primitive-array policy
			// limits speculative memory under heap pressure and widens
			// arithmetic before Java's array-limit boundary.
			evictionScratch = new long[HeapGrowth.capacity(evictionScratch.length, required, Long.BYTES)];
		}
		int candidates = 0;
		for (int slot = 0; slot < sparse.materializedCount(); slot++) {
			if (sparse.slotStamp(slot) != paintEpoch && !residentPinned(sparse.slotItem(slot), sparse.slotIndex(slot))) {
				evictionScratch[candidates++] = ((long) sparse.slotStamp(slot) << 32) | slot;
			}
		}
		final int victims = Math.min(excess, candidates);
		// Rank by paint age, then convert selected entries to slot indices
		// in the same parent-owned lane. Never allocate a victims[] per paint.
		selectEvictionVictimsInPlace(evictionScratch, candidates, victims);
		// Release by descending slot so earlier slot numbers stay valid.
		for (int i = victims - 1; i >= 0; i--) {
			final int slot = (int) evictionScratch[i];
			final int model = sparse.slotModel(slot);
			final GridItem item = sparse.release(slot);
			if (model >= 0) {
				final Object[] payload = { item.takeResidentState(),
						((GridItemDataVisualizer) dataVisualizer).takeRowPayload(item) };
				residentPage(model, true)[model & 1023] = payload;
			} else {
				dataVisualizer.clearRow(item);
			}
			item.disposeOnly();
			residencyReleased++;
		}
	}

	/**
	 * Selects oldest cold rows by (paint stamp, slot) and orders their slot
	 * indexes for descending release. The caller's primitive lane is already
	 * scratch and its high 32 stamp bits are dead after victim selection.
	 * No new array or per-row object graph is created.
	 */
	static void selectEvictionVictimsInPlace(final long[] entries, final int candidates,
			final int victims) {
		Arrays.sort(entries, 0, candidates);
		for (int i = 0; i < victims; i++) {
			entries[i] &= 0xffffffffL;
		}
		Arrays.sort(entries, 0, victims);
	}

	private boolean residentPinned(final GridItem item, final int index) {
		return selectedItems.contains(item) || item == focusItem || item == hoveringItem || item == insertMarkItem
				|| item == shiftSelectionAnchorItem || item == rowBeingResized || item.getData() != null
				|| index < pinnedTopRows || index >= items.size() - pinnedBottomRows
				// row-span owners stay resident so the span index keeps a live owner
				|| rowSpanIndex.owns(item);
	}

	private Object[] residentPage(final int model, final boolean create) {
		final int page = model >>> 10;
		if (page >= residentPages.length) {
			if (!create) {
				return null;
			}
			residentPages = Arrays.copyOf(residentPages, Math.max(page + 1, residentPages.length * 2));
		}
		Object[] p = residentPages[page];
		if (p == null && create) {
			p = new Object[1024];
			residentPages[page] = p;
		}
		return p;
	}

	/** Restores a released row's payload onto its new item: no second SetData. */
	private void restoreResident(final GridItem item, final int model) {
		final Object[] page = model < 0 ? null : residentPage(model, false);
		if (page == null || page[model & 1023] == null) {
			return;
		}
		final Object[] payload = (Object[]) page[model & 1023];
		page[model & 1023] = null;
		item.putResidentState((Object[]) payload[0]);
		((GridItemDataVisualizer) dataVisualizer).putRowPayload(item, (Object[]) payload[1]);
		residencyRestored++;
	}

	/** Drops every warm payload (the row view changed, so rows are cleared as by Grid.clear). */
	private void dropResidentPayloads() {
		if (residentPages.length > 0) {
			residentPages = new Object[0][];
		}
	}

	/**
	 * Freezes the first {@code top} and last {@code bottom} logical rows on a fixed
	 * paint plane below the column header and above the footer. The rows keep their
	 * ordinary Grid indices, selection/event semantics and cell renderers; scrolling
	 * moves only the body plane beneath them.
	 * <p>
	 * For an installed {@link RowPermutation}, callers may first use
	 * {@link RowPermutation#setPinnedRows(int[], int[])} to choose model rows and
	 * then choose how many projected rows occupy the top/bottom fixed planes here.
	 * Pinned rows are excluded from cold virtual-item eviction.
	 * </p>
	 *
	 * @param top number of leading projected rows to freeze
	 * @param bottom number of trailing projected rows to freeze
	 * @exception IllegalArgumentException
	 *            <ul>
	 *            <li>ERROR_INVALID_ARGUMENT - if either count is negative or this Grid is a tree</li>
	 *            </ul>
	 * @exception org.eclipse.swt.SWTException
	 *            <ul>
	 *            <li>ERROR_WIDGET_DISPOSED - if the receiver has been disposed</li>
	 *            <li>ERROR_THREAD_INVALID_ACCESS - if not called from the thread that created the receiver</li>
	 *            </ul>
	 * @since 1.3
	 */
	/**
	 * Populates up to {@code rows} rows below and then above the viewport while the event loop is
	 * idle after a paint, in small batches; scrolling (the next paint) cancels the remaining
	 * batches. Rows are populated through the normal item path ({@code SWT.SetData} once, or a
	 * residency restore). Only flat {@code SWT.VIRTUAL} Grids prefetch; {@code 0} (the default)
	 * disables it. With {@link #RESIDENCY_EVICT_COLD} the prefetch stays within the capacity.
	 *
	 * @param rows rows to populate ahead, 0 or more
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_ARGUMENT - if {@code rows} is
	 *                                     negative</li>
	 *                                     </ul>
	 * @exception org.eclipse.swt.SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the receiver
	 *                                     has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 * @since 1.3
	 */
	public void setPrefetchRows(final int rows) {
		checkWidget();
		if (rows < 0) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		if (prefetchRows != rows) {
			prefetchRows = rows;
			prefetchEpoch = -1;
		}
	}

	/**
	 * @return rows populated ahead of the viewport, see {@link #setPrefetchRows(int)}
	 * @since 1.3
	 */
	public int getPrefetchRows() {
		checkWidget();
		return prefetchRows;
	}

	private void schedulePrefetch() {
		if (prefetchRows <= 0 || !usesSparseVirtualItems() || !isVisible()) {
			return;
		}
		prefetchEpoch = paintEpoch;
		if (!prefetchQueued) {
			prefetchQueued = true;
			getDisplay().asyncExec(prefetchTask);
		}
	}

	/** One prefetch chain at a time: set while a batch task is queued. */
	private boolean prefetchQueued;

	/** Reused prefetch batch task; it always serves the latest viewport. */
	private final Runnable prefetchTask = () -> {
		prefetchQueued = false;
		prefetchStep(prefetchEpoch);
	};

	/** One idle batch; reschedules itself until done or until a newer paint moved the viewport. */
	private void prefetchStep(final int epoch) {
		if (!prefetchCurrent(epoch)) {
			return;
		}
		final GridVirtualItemList sparse = sparseVirtualItems();
		final int count = items.size();
		final int bottom = getBottomIndex();
		final int top = getTopIndex();
		final int belowRows = Math.min(prefetchRows, count - bottom - 1);
		final int aboveRows = Math.min(prefetchRows, top);
		int done = 0;
		final boolean wasPrefetching = prefetching;
		prefetching = true;
		try {
			for (int i = 1; i <= belowRows && done < PREFETCH_BATCH; i++) {
				if (sparse.materializedCount() >= residencyCapacity) {
					return;
				}
				final int below = bottom + i;
				if (below >= 0 && sparse.getMaterialized(below) == null) {
					// Demand data only: a listener may dispose the item before a text read.
					sparse.get(below).handleVirtual();
					prefetchedRows++;
					done++;
					if (!prefetchCurrent(epoch, sparse, count, top, bottom)) {
						return;
					}
				}
			}
			for (int i = 1; i <= aboveRows && done < PREFETCH_BATCH; i++) {
				// Both sides and any callback-created facades share the live capacity.
				if (sparse.materializedCount() >= residencyCapacity) {
					return;
				}
				final int above = top - i;
				if (above < count && sparse.getMaterialized(above) == null) {
					sparse.get(above).handleVirtual();
					prefetchedRows++;
					done++;
					if (!prefetchCurrent(epoch, sparse, count, top, bottom)) {
						return;
					}
				}
			}
		} finally {
			prefetching = wasPrefetching;
		}
		if (done == PREFETCH_BATCH && sparse.materializedCount() < residencyCapacity && !prefetchQueued) {
			prefetchQueued = true;
			getDisplay().asyncExec(prefetchTask);
		}
	}

	private boolean prefetchCurrent(final int epoch) {
		return !isDisposed() && epoch >= 0 && epoch == prefetchEpoch && prefetchRows > 0
				&& usesSparseVirtualItems() && isVisible();
	}

	/** Revalidate the original owner and viewport after application SetData listeners. */
	private boolean prefetchCurrent(final int epoch, final GridVirtualItemList sparse, final int count,
			final int top, final int bottom) {
		return prefetchCurrent(epoch) && items == sparse && sparse.size() == count
				&& getTopIndex() == top && getBottomIndex() == bottom;
	}

	/**
	 * Sets the numbers of leading and trailing items painted in fixed rows below
	 * the column header and above the column footer. Counts are limited to the
	 * available items when painting, with leading rows taking precedence. This
	 * operation is supported for flat grids only.
	 *
	 * @param top number of leading items to pin, or zero to disable leading pins
	 * @param bottom number of trailing items to pin, or zero to disable trailing pins
	 * @throws IllegalArgumentException
	 *             <ul>
	 *             <li>ERROR_INVALID_ARGUMENT - if either count is negative or the
	 *             receiver contains a tree</li>
	 *             </ul>
	 * @throws org.eclipse.swt.SWTException
	 *             <ul>
	 *             <li>ERROR_WIDGET_DISPOSED - if the receiver has been disposed</li>
	 *             <li>ERROR_THREAD_INVALID_ACCESS - if not called from the thread
	 *             that created the receiver</li>
	 *             </ul>
	 * @since 1.3
	 */
	public void setPinnedRowCount(final int top, final int bottom) {
		checkWidget();
		if (top < 0 || bottom < 0 || isTree) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		if (top == pinnedTopRows && bottom == pinnedBottomRows) {
			return;
		}
		pinnedTopRows = top;
		pinnedBottomRows = bottom;
		redraw();
	}

	/**
	 * @return number of leading items frozen by {@link #setPinnedRowCount(int, int)}
	 * @exception org.eclipse.swt.SWTException
	 *                                         <ul>
	 *                                         <li>ERROR_WIDGET_DISPOSED - if the
	 *                                         receiver has been disposed</li>
	 *                                         <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                         called from the thread that created the
	 *                                         receiver</li>
	 *                                         </ul>
	 * @since 1.3
	 */
	public int getPinnedTopRowCount() {
		checkWidget();
		return pinnedTopRows;
	}

	/**
	 * @return number of trailing items frozen by {@link #setPinnedRowCount(int, int)}
	 * @exception org.eclipse.swt.SWTException
	 *                                         <ul>
	 *                                         <li>ERROR_WIDGET_DISPOSED - if the
	 *                                         receiver has been disposed</li>
	 *                                         <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                         called from the thread that created the
	 *                                         receiver</li>
	 *                                         </ul>
	 * @since 1.3
	 */
	public int getPinnedBottomRowCount() {
		checkWidget();
		return pinnedBottomRows;
	}

	private FixedGridColumns getFixedGridColumns() {
		final List<GridColumn> fixedColumns = new ArrayList<>();
		int fixedOffset = 0;
		for (final GridColumn gridColumn : displayOrderedColumns) {
			if (gridColumn.isFixed()) {
				fixedColumns.add(gridColumn);
			} else if (fixedColumns.isEmpty()) {
				fixedOffset += gridColumn.getWidth();
			}
		}
		return new FixedGridColumns(fixedColumns, fixedOffset);
	}

	private void paintRows(final List<GridColumn> cols, final boolean fixed, final int firstRow, final int visibleRows, final int hScroll,
			final GridCellSpanManager cellSpanManager, final GC gc, final Rectangle originalClipping, int y,
			final Rectangle clientArea, final int firstVisibleIndex, final InsertMark insertMark, final int extraFill) {
		int row = firstRow;
		final int columnCount = cols.size();
		// Column window: columns whose right edge is left of the body are never painted, so
		// they are skipped instead of walked per row. Spanning needs the full walk.
		final boolean window = !fixed && columnWindowActive();
		final int windowStart = window
				? columnWindowStart(cols, (rowHeaderVisible ? rowHeaderWidth : 0) - hScroll, extraFill)
				: 0;
		final int windowLeft = window ? columnLeft[windowStart] : 0;
		// Rows outside the clip paint no pixel (each row draws inside [y - 1, y + height + 1));
		// spanning rows and the insert mark need the full walk.
		final boolean cull = !hasSpanning && insertMarkItem == null;
		final int clipTop = originalClipping.y;
		final int clipBottom = originalClipping.y + originalClipping.height;
		for (int i = 0; i < visibleRows + firstVisibleIndex - firstRow; i++) {

			int x = -hScroll;
			// get the item to draw
			GridItem item = null;
			if (row < items.size()) {
				item = items.get(row);
				if (viewport != null && !item.isVisible() && !usesSparseVirtualItems()) {
					row = viewport.nextVisibleRow(row);
					item = items.get(row);
				}

				while (!item.isVisible() && row < items.size() - 1) {
					row++;
					item = items.get(row);
				}
				if (residencyCapacity != Integer.MAX_VALUE && items instanceof GridVirtualItemList) {
					((GridVirtualItemList) items).touch(row, paintEpoch);
				}
			}
			if (item != null && !item.isVisible()) {
				item = null;
			}

			if (item != null && cull && (y + item.getHeight() + 1 <= clipTop || y - 1 >= clipBottom)) {
				paintCulledRows++;
				y += item.getHeight() + 1;
				row++;
				continue;
			}

			if (item != null) {
				boolean cellInRowSelected = false;

				if (rowHeaderVisible) {

					// row header is actually painted later
					x += rowHeaderWidth;
				}

				final int focusY = y;

				int colIndex = windowStart;
				x += windowLeft;

				// draw regular cells for each column of the window
				for (int ci = windowStart; ci < columnCount; ci++) {
					final GridColumn column = cols.get(ci);
					paintColumnVisits++;

					final boolean skipCell = cellSpanManager.skipCell(colIndex, row);
					final int indexOfColumn = column.index;

					if (!column.isVisible()) {
						colIndex++;
						if (skipCell) {
							cellSpanManager.consumeCell(colIndex, row);
						}
						continue;
					}

					final Point cellSize = item.getCellSize(indexOfColumn, extraFill);
					final int width = cellSize.x;

					if (skipCell == false) {

						final int nrRowsToSpan = item.getRowSpan(indexOfColumn);
						final int nrColumnsToSpan = item.getColumnSpan(indexOfColumn);

						if (nrRowsToSpan > 0 || nrColumnsToSpan > 0) {
							cellSpanManager.addCellSpanInfo(colIndex, row, nrColumnsToSpan, nrRowsToSpan);
						}

						if (x + width >= 0 && x < clientArea.width) {
							final Point sizeOfColumn = cellSize;

							column.getCellRenderer().setBounds(x, y, width, sizeOfColumn.y);
							final int cellInHeaderDelta = columnHeadersVisible ? headerHeight() - y : 0;
							if (cellInHeaderDelta > 0) {
								final Rectangle cellRect = new Rectangle(x - 1, y + cellInHeaderDelta, width + 1,
										sizeOfColumn.y + 2 - cellInHeaderDelta);
								gc.setClipping(originalClipping.intersection(cellRect));
							} else {
								final Rectangle cellRect = new Rectangle(x - 1, y - 1, width + 1, sizeOfColumn.y + 2);
								gc.setClipping(originalClipping.intersection(cellRect));
							}

							column.getCellRenderer().setRow(GridViewport.UPSTREAM_FIXES ? row : i + 1); // D28: the row index (stock: 1-based window position)

							column.getCellRenderer().setSelected(selectedItems.contains(item));
							column.getCellRenderer().setFocus(isFocusControl());
							column.getCellRenderer().setRowFocus(focusItem == item);
							column.getCellRenderer()
									.setCellFocus(cellSelectionEnabled && focusItem == item && focusColumn == column);

							column.getCellRenderer().setRowHover(hoveringItem == item);
							column.getCellRenderer().setColumnHover(hoveringColumn == column);

							column.getCellRenderer().setColumn(indexOfColumn);

							if (!selectedCells.isEmpty() && selectedCells.contains(cellProbe(indexOfColumn, row))) {
								column.getCellRenderer().setCellSelected(true);
								cellInRowSelected = true;
							} else {
								column.getCellRenderer().setCellSelected(false);
							}

							if (hoveringItem == item && hoveringColumn == column) {
								column.getCellRenderer().setHoverDetail(hoveringDetail);
							} else {
								column.getCellRenderer().setHoverDetail("");
							}

							column.getCellRenderer().paint(gc, item);
							paintCellCount++;

							gc.setClipping(originalClipping);

							// collect the insertMark position
							if (!insertMark.posFound && insertMarkItem == item
									&& (insertMarkColumn == null || insertMarkColumn == column)) {
								// y-pos
								insertMark.posY = y - 1;
								if (!insertMarkBefore) {
									insertMark.posY += item.getHeight() + 1;
								}
								// x1-pos
								insertMark.posX1 = x;
								if (column.isTree()) {
									insertMark.posX1 += Math.min(width,
											column.getCellRenderer().getTextBounds(item, false).x);
								}

								// x2-pos
								if (insertMarkColumn == null) {
									insertMark.posX2 = clientArea.x + clientArea.width;
								} else {
									insertMark.posX2 = x + width;
								}

								insertMark.posFound = true;
							}
						}
					} else {
						cellSpanManager.consumeCell(colIndex, row);
					}
					if (x > clientArea.width) {
						break;
					}
					x += column.getWidth(extraFill);
					colIndex++;

				}

				if (x < clientArea.width) {
					// insertMarkPos needs correction
					if (insertMark.posFound && insertMarkColumn == null) {
						insertMark.posX2 = x;
					}

					if (!fixed) {
						emptyCellRenderer.setSelected(selectedItems.contains(item));
						emptyCellRenderer.setFocus(isFocusControl());
						emptyCellRenderer.setRow(GridViewport.UPSTREAM_FIXES ? row : i + 1); // D28: the row index (stock: 1-based window position)
						emptyCellRenderer.setBounds(x, y, clientArea.width - x + 1, item.getHeight());
						emptyCellRenderer.setColumn(columnCount);
						emptyCellRenderer.paint(gc, item);
					}
				}

				x = 0;

				if (rowHeaderVisible) {

					if (!cellSelectionEnabled) {
						rowHeaderRenderer.setSelected(selectedItems.contains(item));
					} else {
						rowHeaderRenderer.setSelected(cellInRowSelected);
					}
					if (!columnHeadersVisible || y >= headerHeight()) {
						rowHeaderRenderer.setBounds(0, y, rowHeaderWidth, item.getHeight() + 1);
						rowHeaderRenderer.paint(gc, item);
					}
					x += rowHeaderWidth;
				}

				// focus
				if (isFocusControl() && !cellSelectionEnabled) {
					if (item == focusItem) {
						if (focusRenderer != null) {
							int focusX = 0;
							if (rowHeaderVisible) {
								focusX = rowHeaderWidth;
							}
							// Start the focus rectangle to the right of the
							// fixed-column overlay so its left edge stays
							// visible instead of being hidden underneath.
							if (!fixed && isFixedOverlayActive()) {
								focusX += getFixedColumnsWidth();
							}
							focusRenderer.setBounds(focusX, focusY - 1, clientArea.width - focusX - 1,
									item.getHeight() + 1);
							focusRenderer.paint(gc, item);
						}
					}
				}

				y += item.getHeight() + 1;
			} else {

				if (rowHeaderVisible) {
					// row header is actually painted later
					x += rowHeaderWidth;
				}
				if (!fixed) {
					emptyCellRenderer.setBounds(x, y, clientArea.width - x, itemHeight);
					emptyCellRenderer.setFocus(false);
					emptyCellRenderer.setSelected(false);
					emptyCellRenderer.setRow(GridViewport.UPSTREAM_FIXES ? row : i + 1); // D28: the row index (stock: 1-based window position)
				}

				x += windowLeft;
				for (int ci = windowStart; ci < columnCount; ci++) {
					final GridColumn column = cols.get(ci);

					if (column.isVisible()) {
						final int width = column.getWidth(extraFill);
						if (x + width >= 0 && !fixed) {
							emptyCellRenderer.setBounds(x, y, width, itemHeight);
							emptyCellRenderer.setColumn(column.index);
							emptyCellRenderer.paint(gc, this);
						}
						if (x > clientArea.width) {
							break;
						}
						x += width;
					}
				}

				if (x < clientArea.width && !fixed) {
					emptyCellRenderer.setBounds(x, y, clientArea.width - x + 1, itemHeight);
					emptyCellRenderer.setColumn(columnCount);
					emptyCellRenderer.paint(gc, this);
				}

				x = 0;

				if (rowHeaderVisible) {
					if (!fixed) {
						emptyRowHeaderRenderer.setBounds(x, y, rowHeaderWidth, itemHeight + 1);
						emptyRowHeaderRenderer.paint(gc, this);
					}

					x += rowHeaderWidth;
				}

				y += itemHeight + 1;
			}

			row++;
		}
	}

	/**
	 * Returns a column reference if the x,y coordinates are over a column header
	 * (header only).
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return column reference which mouse is over, or null.
	 */
	/**
	 * A header click with cell selection enabled selects the column's cells, as a header click
	 * selects the column in the native Table. Stock has a branch for exactly this in its mouse-down
	 * handler, but the column-header push swallows the click before it, so the cells were never
	 * selected (archived bugs 218713 and 238601, UPSTREAM_DEFECTS.tsv D27); the original mode keeps
	 * stock's behaviour (the column Selection event alone).
	 */
	private void selectPushedColumnCells(final GridColumn column, final Event e) {
		if (!GridViewport.UPSTREAM_FIXES || !cellSelectionEnabled || getItemCount() == 0
				|| column != getColumn(new Point(e.x, e.y))) {
			return;
		}
		final Event selectionEvent;
		if (cellBlocks() != null) {
			// the column's rows as one block: no item or point per row
			selectionEvent = updateCellSelection(columnCellBlocks(new GridColumn[] { column }), e.stateMask, false,
					true);
		} else {
			final Vector<Point> cells = new Vector<>();
			getCells(column, cells);
			selectionEvent = updateCellSelection(cells, e.stateMask, false, true);
		}
		cellColumnSelectedOnLastMouseDown = getCellSelectionCount() > 0;
		GridItem newFocusItem = getItem(0);
		while (newFocusItem != null && getSpanningColumn(newFocusItem, column) != null) {
			newFocusItem = getNextVisibleItem(newFocusItem);
		}
		if (newFocusItem != null) {
			focusColumn = column;
			focusItem = newFocusItem;
		}
		showColumn(column);
		redraw();
		if (selectionEvent != null) {
			selectionEvent.stateMask = e.stateMask;
			selectionEvent.button = e.button;
			selectionEvent.x = e.x;
			selectionEvent.y = e.y;
			notifyListeners(SWT.Selection, selectionEvent);
		}
	}

	private GridColumn overColumnHeader(final int x, final int y) {
		GridColumn col = null;

		if (y <= headerHeight() && y > 0) {
			col = getColumn(new Point(x, y));
			if (col != null && col.getColumnGroup() != null) {
				if (y <= groupHeaderHeight()) {
					return null;
				}
			}
		}

		return col;
	}

	/**
	 * Returns a column reference if the x,y coordinates are over a column header
	 * (header only).
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return column reference which mouse is over, or null.
	 */
	private GridColumn overColumnFooter(final int x, final int y) {
		if (y >= getClientArea().height - footerHeight()) {
			return getColumn(new Point(x, y));
		}

		return null;
	}

	/**
	 * Returns a column group reference if the x,y coordinates are over a column
	 * group header (header only).
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return column group reference which mouse is over, or null.
	 */
	private GridColumnGroup overColumnGroupHeader(final int x, final int y) {
		GridColumnGroup group = null;

		if (y <= groupHeaderHeight() && y > 0) {
			final GridColumn col = getColumn(new Point(x, y));
			if (col != null) {
				group = col.getColumnGroup();
			}
		}

		return group;
	}

	/**
	 * Paints the header.
	 *
	 * @param gc        gc from paint event
	 * @param extraFill the size of the control
	 */
	/**
	 * @return the most pixel rows that a header renderer {@link #paintHeader(GC, int)} paints
	 *         declares below its bounds (the columns in view, the empty column header, the top left)
	 */
	private int headerOverflowBelow(final int extraFill, final int clientWidth) {
		int overflow = rowHeaderVisible ? topLeftRenderer.getOverflowBelow() : 0;
		int x = (rowHeaderVisible ? rowHeaderWidth : 0) - getHScrollSelectionInPixels();
		for (final GridColumn column : displayOrderedColumns) {
			if (x > clientWidth) {
				break;
			}
			if (column.isVisible()) {
				final int width = column.getWidth(extraFill);
				if (x + width >= 0 || column.isFixed()) {
					overflow = Math.max(overflow, column.getHeaderRenderer().getOverflowBelow());
				}
				x += width;
			}
		}
		if (x < clientWidth) {
			overflow = Math.max(overflow, emptyColumnHeaderRenderer.getOverflowBelow());
		}
		return Math.max(0, overflow);
	}

	/* paints a header renderer, in the underlay pass only one that paints below its bounds */
	private void paintHeaderPart(final IRenderer renderer, final GC gc, final Object value) {
		if (!underlayPass || renderer.getOverflowBelow() > 0) {
			renderer.paint(gc, value);
		}
	}

	/**
	 * @return the x of the empty column header right of the last visible column, as
	 *         {@link #paintHeader(GC, int)} places it, or {@code clientWidth} when the columns
	 *         fill the client area
	 */
	private int emptyColumnHeaderX(final int extraFill, final int clientWidth) {
		int x = (rowHeaderVisible ? rowHeaderWidth : 0) - getHScrollSelectionInPixels();
		for (final GridColumn column : displayOrderedColumns) {
			if (x > clientWidth) {
				return clientWidth;
			}
			x += column.isVisible() ? column.getWidth(extraFill) : 0;
		}
		return Math.min(x, clientWidth);
	}

	private void paintHeader(final GC gc, final int extraFill) {
		int x = 0;
		boolean hasFixedColumns = false;
		int firstFixed = 0;

		final int hScroll = getHScrollSelectionInPixels();
		x -= hScroll;

		if (rowHeaderVisible) {
			// paint left corner
			// topLeftRenderer.setBounds(0, y, rowHeaderWidth, headerHeight);
			// topLeftRenderer.paint(gc, null);
			x += rowHeaderWidth;
		}

		final int clientWidth = getClientArea().width;
		// fixed-column bookkeeping over exactly the columns the paint loop reaches
		int probeX = x;
		for (final GridColumn column : displayOrderedColumns) {
			if (probeX > clientWidth || hasFixedColumns) {
				break;
			}
			if (!column.isVisible()) {
				continue;
			}
			if (column.isFixed()) {
				hasFixedColumns = true;
			} else {
				firstFixed += column.getWidth();
			}
			probeX += column.getWidth(extraFill);
		}

		// Column window for the header row: without column groups a header cell left of
		// the body paints nothing visible, so it is skipped.
		final boolean headerWindow = columnWindowEnabled && columnGroups.length == 0;
		final int headerStart = headerWindow ? columnWindowStart(displayOrderedColumns, x, extraFill) : 0;
		x += headerWindow ? columnLeft[headerStart] : 0;
		GridColumnGroup previousPaintedGroup = null;
		for (int ci = headerStart; ci < displayOrderedColumns.size(); ci++) {
			final GridColumn column = displayOrderedColumns.get(ci);
			if (x > clientWidth) {
				break;
			}
			if (!column.isVisible()) {
				continue;
			}
			previousPaintedGroup = paintColumnHeaderWithGroup(column, x, gc, previousPaintedGroup, extraFill);
			x += column.getWidth(extraFill);
		}

		if (x < clientWidth) {
			emptyColumnHeaderRenderer.setBounds(x, 0, clientWidth - x, headerHeight());
			paintHeaderPart(emptyColumnHeaderRenderer, gc, null);
		}

		x = 0;

		if (rowHeaderVisible) {
			// paint left corner
			topLeftRenderer.setBounds(0, 0, rowHeaderWidth, headerHeight());
			paintHeaderPart(topLeftRenderer, gc, this);
			x += rowHeaderWidth;
		}

		if (draggingColumn) {

			gc.setAlpha(COLUMN_DRAG_ALPHA);

			columnBeingPushed.getHeaderRenderer().setSelected(false);

			int height = 0;
			int y;
			if (columnBeingPushed.getColumnGroup() != null) {
				height = headerHeight() - groupHeaderHeight();
				y = groupHeaderHeight();
			} else {
				height = headerHeight();
				y = 0;
			}

			columnBeingPushed.getHeaderRenderer().setBounds(
					getColumnHeaderXPosition(columnBeingPushed) + currentHeaderDragX - startHeaderDragX, y,
					columnBeingPushed.getWidth(), height);
			paintHeaderPart(columnBeingPushed.getHeaderRenderer(), gc, columnBeingPushed);
			columnBeingPushed.getHeaderRenderer().setSelected(false);

			gc.setAlpha(-1);
			gc.setAdvanced(false);
		} else if (hasFixedColumns && hScroll > firstFixed) {
			// Now paint all fixed columns without the horizontal scroll offset!
			x = 0;
			if (rowHeaderVisible) {
				x += rowHeaderWidth;
			}
			previousPaintedGroup = null;
			for (final GridColumn column : displayOrderedColumns) {
				if (x > getClientArea().width) {
					break;
				}
				if (!column.isVisible() || !column.isFixed()) {
					continue;
				}
				if (groupSpansFreezeBoundary(column)) {
					// Frozen column shares a column group with one or more
					// scrollable siblings. Painting the group header would
					// produce a wide overlay floating above the scrolled
					// content; instead paint just the column header.
					warnFixedGroupSpanningOnce(column.getColumnGroup());
					paintFixedColumnHeaderWithoutGroup(column, x, gc, extraFill);
					previousPaintedGroup = null;
				} else {
					previousPaintedGroup = paintColumnHeaderWithGroup(column, x, gc, previousPaintedGroup, extraFill);
				}
				x += column.getWidth();
			}
		}
	}

	/**
	 * Returns true when the given fixed column belongs to a {@link GridColumnGroup}
	 * that also contains at least one non-fixed (scrollable) column. Such a
	 * configuration is unsupported for the frozen-overlay rendering.
	 */
	private boolean groupSpansFreezeBoundary(final GridColumn column) {
		final GridColumnGroup group = column.getColumnGroup();
		if (group == null) {
			return false;
		}
		for (final GridColumn member : group.getColumns()) {
			if (!member.isFixed()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Logs a one-time warning to stderr about a column group that spans the
	 * frozen/scrollable boundary, so developers notice without spamming the
	 * paint cycle.
	 */
	private void warnFixedGroupSpanningOnce(final GridColumnGroup group) {
		if (group == null || !warnedFixedGroups.add(group)) {
			return;
		}
		// brief rule 22: java.util.logging (the package's logger), once per group, built only when logged
		final String groupText = group.getText();
		LOG.warning(() -> "Fixed column belongs to column group '" + groupText
				+ "' that also contains scrollable columns; the group header is omitted from the frozen overlay. "
				+ "Place the fixed column outside any multi-column group.");
	}

	/**
	 * Paints just the column-area portion of a fixed column header (skipping the
	 * group header band) at the given x.
	 */
	private void paintFixedColumnHeaderWithoutGroup(final GridColumn column, final int x, final GC gc,
			final int extraFill) {
		final int width = column.getWidth(extraFill);
		final int y = column.getColumnGroup() != null ? groupHeaderHeight() : 0;
		final int height = column.getColumnGroup() != null ? headerHeight() - groupHeaderHeight() : headerHeight();

		final GridHeaderRenderer renderer = column.getHeaderRenderer();
		if (pushingColumn) {
			renderer.setHover(columnBeingPushed == column && pushingAndHovering);
		} else {
			renderer.setHover(hoveringColumnHeader == column);
		}
		renderer.setHoverDetail(hoveringDetail);
		renderer.setBounds(x, y, width, height);
		renderer.setSelected(cellSelectionEnabled && selectedColumns.contains(column));
		if (x + width >= 0) {
			paintHeaderPart(renderer, gc, column);
		}
	}

	int getExtraFill() {
		return getExtraFill(getSize());
	}

	int getExtraFill(final Point size) {
		int totalWidth = rowHeaderVisible ? rowHeaderWidth : 0;
		int fillColumns = 0;
		for (final GridColumn column : displayOrderedColumns) {
			if (!column.isVisible()) {
				continue;
			}
			totalWidth += column.getWidth();
			if (column.isFill()) {
				fillColumns++;
			}
		}
		if (fillColumns == 0) {
			return 0;
		}
		return Math.max(size.x - totalWidth, 0) / fillColumns;
	}

	private GridColumnGroup paintColumnHeaderWithGroup(final GridColumn column, final int x, final GC gc,
			GridColumnGroup previousPaintedGroup, final int extraFill) {
		int height;
		int y;
		final GridColumnGroup group = column.getColumnGroup();
		int width = column.getWidth(extraFill);
		if (group != null) {
			if (group != previousPaintedGroup) {
				int groupWidth = width;
				GridColumn nextCol = null;
				if (displayPosition(column) + 1 < displayOrderedColumns.size()) {
					nextCol = displayOrderedColumns.get(displayPosition(column) + 1);
				}

				while (nextCol != null && nextCol.getColumnGroup() == group) {

					if (nextCol.getColumnGroup().getExpanded() && !nextCol.isDetail()
							|| !nextCol.getColumnGroup().getExpanded() && !nextCol.isSummary()) {
					} else if (nextCol.isVisible()) {
						groupWidth += nextCol.getWidth(extraFill);
					}

					if (displayPosition(nextCol) + 1 < displayOrderedColumns.size()) {
						nextCol = displayOrderedColumns.get(displayPosition(nextCol) + 1);
					} else {
						nextCol = null;
					}
				}

				boolean selected = true;

				for (int i = 0; i < group.getColumns().length; i++) {
					final GridColumn col = group.getColumns()[i];
					if (col.isVisible() && (column.getMoveable() || !selectedColumns.contains(col))) {
						selected = false;
						break;
					}
				}

				group.getHeaderRenderer().setSelected(selected);
				group.getHeaderRenderer().setHover(hoverColumnGroupHeader == group);
				group.getHeaderRenderer().setHoverDetail(hoveringDetail);

				group.getHeaderRenderer().setBounds(x, 0, groupWidth, groupHeaderHeight());

				paintHeaderPart(group.getHeaderRenderer(), gc, group);

				previousPaintedGroup = group;
			}

			height = headerHeight() - groupHeaderHeight();
			y = groupHeaderHeight();
		} else {
			height = headerHeight();
			y = 0;
		}

		final GridHeaderRenderer renderer = column.getHeaderRenderer();
		if (pushingColumn) {
			renderer.setHover(columnBeingPushed == column && pushingAndHovering);
		} else {
			renderer.setHover(hoveringColumnHeader == column);
		}

		renderer.setHoverDetail(hoveringDetail);
		renderer.setBounds(x, y, width, height);

		renderer.setSelected(cellSelectionEnabled && selectedColumns.contains(column));

		if (x + width >= 0) {
			paintHeaderPart(renderer, gc, column);
		}
		return previousPaintedGroup;
	}

	private void paintFooter(final GC gc) {
		int x = 0;
		int y = 0;

		x -= getHScrollSelectionInPixels();

		if (rowHeaderVisible) {
			// paint left corner
			// topLeftRenderer.setBounds(0, y, rowHeaderWidth, headerHeight);
			// topLeftRenderer.paint(gc, null);
			x += rowHeaderWidth;
		}

		for (final GridColumn column : displayOrderedColumns) {
			if (x > getClientArea().width) {
				break;
			}

			int height = 0;

			if (!column.isVisible()) {
				continue;
			}

			height = footerHeight();
			y = getClientArea().height - height;

			column.getFooterRenderer().setBounds(x, y, column.getWidth(), height);
			if (x + column.getWidth() >= 0) {
				column.getFooterRenderer().paint(gc, column);
			}

			x += column.getWidth();
		}

		if (x < getClientArea().width) {
			emptyColumnFooterRenderer.setBounds(x, getClientArea().height - footerHeight(), getClientArea().width - x,
					footerHeight());
			emptyColumnFooterRenderer.paint(gc, null);
		}

		if (rowHeaderVisible) {
			// paint left corner
			bottomLeftRenderer.setBounds(0, getClientArea().height - footerHeight(), rowHeaderWidth, footerHeight());
			bottomLeftRenderer.paint(gc, this);
			x += rowHeaderWidth;
		}

		// Fixed-column footer overlay. Paint after the scrolled footer pass so
		// the frozen footer cells sit on top when the user has scrolled past
		// where they would otherwise sit.
		final FixedGridColumns fixed = getFixedGridColumns();
		if (fixed.hasColumns() && getHScrollSelectionInPixels() > fixed.offset()) {
			int fx = rowHeaderVisible ? rowHeaderWidth : 0;
			final int fy = getClientArea().height - footerHeight();
			for (final GridColumn column : fixed.columns()) {
				if (!column.isVisible()) {
					continue;
				}
				column.getFooterRenderer().setBounds(fx, fy, column.getWidth(), footerHeight());
				column.getFooterRenderer().paint(gc, column);
				fx += column.getWidth();
			}
		}
	}

	/**
	 * Manages the state of the scrollbars when new items are added or the bounds
	 * are changed.
	 */
	/** Scroll bar visibility changes made by {@link #updateScrollbars()} (package-private counter). */
	int scrollbarToggles;

	/** Test switch: false restores the measured two-pass scroll bar visibility. */
	boolean settleScrollbars = true;

	/**
	 * Computes the result of the two visibility passes of {@link #updateScrollbars()} on
	 * booleans (the client area grows or shrinks by the native bar sizes) and applies it with at
	 * most one visibility change per bar, instead of showing and hiding the bars in between.
	 * Only for the native scroll bars, whose visibility is what shrinks the client area.
	 *
	 * @return false when the bars are not both native (the caller runs the passes)
	 */
	private boolean settleScrollbarsArithmetically(final Point preferredSize, final Rectangle clientArea) {
		if (!settleScrollbars || !(vScroll instanceof ScrollBarProxyAdapter) || !(hScroll instanceof ScrollBarProxyAdapter)
				|| getVerticalBar() == null || getHorizontalBar() == null) {
			return false;
		}
		final boolean v0 = vScroll.getVisible();
		final boolean h0 = hScroll.getVisible();
		final int barWidth = getVerticalBar().getSize().x;
		final int barHeight = getHorizontalBar().getSize().y;
		final int bareWidth = clientArea.width + (v0 ? barWidth : 0);
		final int bareHeight = clientArea.height + (h0 ? barHeight : 0);
		// pass 1 on the current client area, pass 2 on the area left by pass 1
		final boolean v1 = preferredSize.y > clientArea.height;
		final boolean h1 = preferredSize.x > clientArea.width;
		final boolean v2 = preferredSize.y > bareHeight - (h1 ? barHeight : 0);
		final boolean h2 = preferredSize.x > bareWidth - (v1 ? barWidth : 0);
		if (!v1 || !v2) {
			vScroll.setValues(0, 0, 1, 1, 1, 1);
		}
		if (!h1 || !h2) {
			hScroll.setValues(0, 0, 1, 1, 1, 1);
		}
		if (v2 != v0) {
			vScroll.setVisible(v2);
			scrollbarToggles++;
		}
		if (h2 != h0) {
			hScroll.setVisible(h2);
			scrollbarToggles++;
		}
		// the arithmetic must match the real client area (bar metrics at fractional zoom);
		// otherwise let the caller run the measured passes from here
		final Rectangle settled = getClientArea();
		return settled.width == bareWidth - (v2 ? barWidth : 0)
				&& settled.height == bareHeight - (h2 ? barHeight : 0);
	}

	/* Resolve pending model changes before a row query can cache a stale native rank.
	 * Frozen planes retain their existing deferred native-work boundary. */
	private void settleScrollbarsForRowQuery() {
		if (viewport == null || !scrollValuesObsolete || frozenPlanes != 0 || updatingScrollbars) {
			return;
		}
		// Clear before calling native code: a reentrant model change must remain pending.
		scrollValuesObsolete = false;
		try {
			updateScrollbars();
		} catch (RuntimeException | Error failure) {
			scrollValuesObsolete = true;
			throw failure;
		}
	}

	private void updateScrollbars() {
		final boolean wasUpdating = updatingScrollbars;
		updatingScrollbars = true;
		try {
			final int selectionBefore = vScroll.getSelection();
			final boolean visibleBefore = vScroll.getVisible();
			final int heightBefore = getClientArea().height;
			try {
				updateScrollbarsNow();
			} finally {
				if (!isDisposed() && viewport != null && (vScroll.getSelection() != selectionBefore
						|| vScroll.getVisible() != visibleBefore || getClientArea().height != heightBefore)) {
					topIndex = -1;
					bottomIndex = -1;
				}
			}
		} finally {
			updatingScrollbars = wasUpdating;
		}
	}

	private void updateScrollbarsNow() {
		nativeOps++;
		final Point preferredSize = getTableSize();

		Rectangle clientArea = getClientArea();

		// First, figure out if the scrollbars should be visible and turn them
		// on right away
		// this will allow the computations further down to accommodate the
		// correct client
		// area

		// Turn the scrollbars on if necessary and do it all over again if
		// necessary. This ensures
		// that if a scrollbar is turned on/off, the other scrollbar's
		// visibility may be affected (more
		// area may have been added/removed.
		if (settleScrollbarsArithmetically(preferredSize, clientArea)) {
			clientArea = getClientArea();
		} else {
		clientArea = getClientArea();
		for (int doublePass = 1; doublePass <= 2; doublePass++) {

			if (preferredSize.y > clientArea.height) {
				vScroll.setVisible(true);
			} else {
				vScroll.setVisible(false);
				vScroll.setValues(0, 0, 1, 1, 1, 1);
			}
			if (preferredSize.x > clientArea.width) {
				hScroll.setVisible(true);
			} else {
				hScroll.setVisible(false);
				hScroll.setValues(0, 0, 1, 1, 1, 1);
			}

			// get the clientArea again with the now visible/invisible
			// scrollbars
			clientArea = getClientArea();
		}
		}

		// if the scrollbar is visible set its values
		if (vScroll.getVisible()) {
			int max = currentVisibleItems;
			int thumb = 1;

			if (!hasDifferingHeights) {
				// in this case, the number of visible rows on screen is constant,
				// so use this as thumb
				thumb = (getVisibleGridHeight() + 1) / (itemHeight + 1);
			} else {
				// in this case, the number of visible rows on screen is variable,
				// so we have to use 1 as thumb and decrease max by the number of
				// rows on the last page
				if (getVisibleGridHeight() >= 1) {
					final RowRange range = getRowRange(-1, getVisibleGridHeight(), true, true);
					max -= range.rows - 1;
				}
			}

			// if possible, remember selection, if selection is too large, just
			// make it the max you can
			final int selection = Math.min(vScroll.getSelection(), max);

			vScroll.setValues(selection, 0, max, thumb, 1, thumb);
		}

		// if the scrollbar is visible set its values
		if (hScroll.getVisible()) {

			if (!columnScrolling) {
				// horizontal scrolling works pixel by pixel

				final int hiddenArea = preferredSize.x - clientArea.width + 1;

				// if possible, remember selection, if selection is too large,
				// just
				// make it the max you can
				final int selection = Math.min(hScroll.getSelection(), hiddenArea - 1);

				hScroll.setValues(selection, 0, hiddenArea + clientArea.width - 1, clientArea.width,
						HORZ_SCROLL_INCREMENT, clientArea.width);
			} else {
				// horizontal scrolling is column by column

				int hiddenArea = preferredSize.x - clientArea.width + 1;

				int max = 0;
				int i = 0;

				while (hiddenArea > 0 && i < getColumnCount()) {
					final GridColumn col = displayOrderedColumns.get(i);

					i++;

					if (col.isVisible()) {
						hiddenArea -= col.getWidth();
						max++;
					}
				}

				max++;

				// max should never be greater than the number of visible cols
				int visCols = 0;
				for (final GridColumn element : columns) {
					if (element.isVisible()) {
						visCols++;
					}
				}
				max = Math.min(visCols, max);

				// if possible, remember selection, if selection is too large,
				// just
				// make it the max you can
				final int selection = Math.min(hScroll.getSelection(), max);

				hScroll.setValues(selection, 0, max, 1, 1, 1);
			}
		}
		invalidateVisibleColumnCache();
		scrollbarsClientArea = getClientArea();
	}

	/* the client area the scroll bars were last measured on (see paintNow) */
	private Rectangle scrollbarsClientArea;

	/**
	 * Adds/removes items from the selected items list based on the
	 * selection/deselection of the given item.
	 *
	 * @param item      item being selected/unselected
	 * @param stateMask key state during selection
	 *
	 * @return selection event that needs to be fired or null
	 */
	private Event updateSelection(final GridItem item, final int stateMask) {
		if (!selectionEnabled) {
			return null;
		}

		Event selectionEvent = null;

		if (selectionType == GridSelectionType.SINGLE) {
			if (selectedItems.contains(item)) {
				// Deselect when pressing CTRL
				if ((stateMask & SWT.MOD1) == SWT.MOD1) {
					selectedItems.clear();
				}
			} else {
				selectedItems.clear();
				selectedItems.add(item);
			}
			final Rectangle clientArea = getClientArea();
			redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

			selectionEvent = new Event();
			selectionEvent.item = item;
		} else if (selectionType == GridSelectionType.MULTI) {
			boolean shift = false;
			boolean ctrl = false;

			if ((stateMask & SWT.MOD2) == SWT.MOD2) {
				shift = true;
			}

			if ((stateMask & SWT.MOD1) == SWT.MOD1) {
				ctrl = true;
			}

			if (!shift && !ctrl) {
				if (selectedItems.size() == 1 && selectedItems.contains(item)) {
					return null;
				}

				selectedItems.clear();

				selectedItems.add(item);

				final Rectangle clientArea = getClientArea();
				redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

				shiftSelectionAnchorItem = null;

				selectionEvent = new Event();
				selectionEvent.item = item;
			} else if (shift) {

				if (shiftSelectionAnchorItem == null) {
					shiftSelectionAnchorItem = focusItem;
				}

				// if (shiftSelectionAnchorItem == item)
				// {
				// return;
				// }

				boolean maintainAnchorSelection = false;

				if (!ctrl) {
					if (selectedItems.contains(shiftSelectionAnchorItem)) {
						maintainAnchorSelection = true;
					}
					selectedItems.clear();
				}

				final int anchorIndex = items.indexOf(shiftSelectionAnchorItem);
				final int itemIndex = item.getRowIndex();

				int min = 0;
				int max = 0;

				if (anchorIndex < itemIndex) {
					if (maintainAnchorSelection) {
						min = anchorIndex;
					} else {
						min = anchorIndex + 1;
					}
					max = itemIndex;
				} else {
					if (maintainAnchorSelection) {
						max = anchorIndex;
					} else {
						max = anchorIndex - 1;
					}
					min = itemIndex;
				}

				final GridRowSelection lanes = rowLanes();
				if (lanes != null) {
					// flat rows are all visible: the unselected rows of the range, ascending
					lanes.selectRows(min, max);
				} else {
					for (int i = min; i <= max; i++) {
						if (!selectedItems.contains(items.get(i)) && items.get(i).isVisible()) {
							selectedItems.add(items.get(i));
						}
					}
				}
				final Rectangle clientArea = getClientArea();
				redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

				selectionEvent = new Event();
			} else if (ctrl) {
				if (selectedItems.contains(item)) {
					selectedItems.remove(item);
				} else {
					selectedItems.add(item);
				}
				final Rectangle clientArea = getClientArea();
				redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

				shiftSelectionAnchorItem = null;

				selectionEvent = new Event();
				selectionEvent.item = item;
			}
		}

		final Rectangle clientArea = getClientArea();
		redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

		return selectionEvent;
	}

	/**
	 * Updates cell selection.
	 *
	 * @param newCell                    newly clicked, navigated to cell.
	 * @param stateMask                  statemask during preceeding mouse or key
	 *                                   event.
	 * @param dragging                   true if the user is dragging.
	 * @param reverseDuplicateSelections true if the user is reversing selection
	 *                                   rather than adding to.
	 *
	 * @return selection event that will need to be fired or null.
	 */
	private Event updateCellSelection(final Point newCell, final int stateMask, final boolean dragging,
			final boolean reverseDuplicateSelections) {
		final Vector<Point> v = new Vector<>();
		v.add(newCell);
		return updateCellSelection(v, stateMask, dragging, reverseDuplicateSelections);
	}

	/**
	 * Updates cell selection.
	 *
	 * @param newCell                    newly clicked, navigated to cells.
	 * @param stateMask                  statemask during preceeding mouse or key
	 *                                   event.
	 * @param dragging                   true if the user is dragging.
	 * @param reverseDuplicateSelections true if the user is reversing selection
	 *                                   rather than adding to.
	 *
	 * @return selection event that will need to be fired or null.
	 */
	private Event updateCellSelection(final Vector<Point> newCells, final int stateMask, final boolean dragging,
			final boolean reverseDuplicateSelections) {
		boolean shift = false;
		boolean ctrl = false;

		if ((stateMask & SWT.MOD2) == SWT.MOD2) {
			shift = true;
		} else {
			shiftSelectionAnchorColumn = null;
			shiftSelectionAnchorItem = null;
		}

		if ((stateMask & SWT.MOD1) == SWT.MOD1) {
			ctrl = true;
		}

		if (!shift && !ctrl) {
			if (newCells.equals(selectedCells)) {
				return null;
			}

			selectedCells.clear();
			for (final Point newCell : newCells) {
				addToCellSelection(newCell);
			}

		} else if (shift) {

			final Point newCell = newCells.get(0); // shift selection should only occur with one
			// cell, ignoring others

			if (focusColumn == null || focusItem == null) {
				return null;
			}

			shiftSelectionAnchorColumn = getColumn(newCell.x);
			shiftSelectionAnchorItem = getItem(newCell.y);

			if (ctrl) {
				selectedCells.clear();
				addCellstThatDoNotAlreadyExist(selectedCells, selectedCellsBeforeRangeSelect);
			} else {
				selectedCells.clear();
			}

			GridColumn currentColumn = focusColumn;
			GridItem currentItem = focusItem;

			GridColumn endColumn = getColumn(newCell.x);
			GridItem endItem = getItem(newCell.y);

			final GridCellSelectionLanes blocks = cellBlocks();
			if (blocks != null && endColumn != null && currentItem.getRowIndex() >= 0) {
				// without spans the range is the rows between the two items by the columns between the
				// two columns: the loop below without its items (a flat virtual Grid shows every row)
				final int from = currentItem.getRowIndex();
				final int to = endItem.getRowIndex();
				addCellBlock(blocks, Math.min(from, to), Math.max(from, to), rangeColumns(currentColumn, endColumn));
				updateColumnSelection();
				final Event e = new Event();
				if (dragging) {
					e.detail = SWT.DRAG;
					followupCellSelectionEventOwed = true;
				}
				final Rectangle clientArea = getClientArea();
				redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);
				return e;
			}

			final Point newRange = getSelectionRange(currentItem, currentColumn, endItem, endColumn);

			currentColumn = getColumn(newRange.x);
			endColumn = getColumn(newRange.y);

			final GridColumn startCol = currentColumn;

			if (currentItem.getRowIndex() > endItem.getRowIndex()) {
				final GridItem temp = currentItem;
				currentItem = endItem;
				endItem = temp;
			}

			boolean firstLoop = true;

			do {
				if (!firstLoop) {
					currentItem = getNextVisibleItem(currentItem);
				}

				firstLoop = false;

				boolean firstLoop2 = true;

				currentColumn = startCol;

				do {
					if (!firstLoop2) {
						final int index = displayPosition(currentColumn) + 1;

						if (index < displayOrderedColumns.size()) {
							currentColumn = getVisibleColumn_DegradeRight(currentItem,
									displayOrderedColumns.get(index));
						} else {
							currentColumn = null;
						}

						if (currentColumn != null) {
							if (displayPosition(currentColumn) > displayOrderedColumns
									.indexOf(endColumn)) {
								currentColumn = null;
							}
						}
					}

					firstLoop2 = false;

					if (currentColumn != null) {
						final Point cell = new Point(currentColumn.index, currentItem.getRowIndex());
						addToCellSelection(cell);
					}
				} while (currentColumn != endColumn && currentColumn != null);
			} while (currentItem != endItem);
		} else if (ctrl) {
			boolean reverse = reverseDuplicateSelections;
			if (!selectedCells.containsAll(newCells)) {
				reverse = false;
			}

			if (dragging) {
				selectedCells.clear();
				addCellstThatDoNotAlreadyExist(selectedCells, selectedCellsBeforeRangeSelect);
			}

			if (reverse) {
				selectedCells.removeAll(newCells);
			} else {
				for (final Point newCell : newCells) {
					addToCellSelection(newCell);
				}
			}
		}

		updateColumnSelection();

		final Event e = new Event();
		if (dragging) {
			e.detail = SWT.DRAG;
			followupCellSelectionEventOwed = true;
		}

		final Rectangle clientArea = getClientArea();
		redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

		return e;
	}

	/**
	 * Adds Point objects from the itemsToBeAdded list that do not currently exist
	 * in the sourceList.
	 *
	 * @param sourceList     the source list to add items to
	 * @param itemsToBeAdded the list of items to be added
	 */
	private void addCellstThatDoNotAlreadyExist(final List<Point> sourceList, final List<Point> itemsToBeAdded) {
		if (sourceList instanceof GridCellSelectionLanes && sourceList.isEmpty()
				&& itemsToBeAdded instanceof GridCellSelectionLanes
				&& ((GridCellSelectionLanes) itemsToBeAdded).keepsBlocks()
				&& ((GridCellSelectionLanes) sourceList).lanes()) {
			// the snapshot's blocks hold no cell twice: the loop below would copy them all
			((GridCellSelectionLanes) sourceList).copyFrom((GridCellSelectionLanes) itemsToBeAdded);
			return;
		}
		if (itemsToBeAdded.size() > 0) {
			// add all the cells from the itemsToBeAdded list that don't already exist in
			// the sourceList
			for (final Point cell : itemsToBeAdded) {
				if (!sourceList.contains(cell)) {
					sourceList.add(cell);
				}

			}
		}
	}

	private void addToCellSelection(final Point newCell) {
		if (newCell.x < 0 || newCell.x >= columns.size()) {
			return;
		}

		if (newCell.y < 0 || newCell.y >= items.size()) {
			return;
		}

		if (getColumn(newCell.x).getCellSelectionEnabled()) {
			// the same equality test as the stock scan; O(1) in the viewport mode
			if (!selectedCells.contains(newCell)) {
				if (selectionType == GridSelectionType.SINGLE && selectedCells.size() > 0) {
					return;
				}
				selectedCells.add(newCell);
			}
		}
	}

	/*
	 * the cell selection while it keeps blocks of a flat virtual Grid without column spans (the
	 * range loops then need no item: every row is shown and every row has the same cells), else null
	 */
	private GridCellSelectionLanes cellBlocks() {
		return selectedCells instanceof GridCellSelectionLanes && !hasSpanning && usesBuiltInDataVisualizer()
				&& ((GridCellSelectionLanes) selectedCells).lanes() ? (GridCellSelectionLanes) selectedCells : null;
	}

	/*
	 * addToCellSelection(new Point(x, row)) for the rows [from, to] (valid rows), row by row, x
	 * through columnIndexes: the same checks once per column, no point made
	 */
	private void addCellBlock(final GridCellSelectionLanes cells, final int from, final int to,
			final int[] columnIndexes) {
		addCellBlock(cells, from, to, false, columnIndexes);
	}

	/* addCellBlock for the rows taken from to up to from when downward (a range walked upwards) */
	private void addCellBlock(final GridCellSelectionLanes cells, final int from, final int to,
			final boolean downward, final int[] columnIndexes) {
		final int[] enabled = new int[columnIndexes.length];
		int n = 0;
		for (final int x : columnIndexes) {
			if (x >= 0 && x < columns.size() && getColumn(x).getCellSelectionEnabled()) {
				enabled[n++] = x;
			}
		}
		if (n == 0 || from > to) {
			return;
		}
		if (selectionType == GridSelectionType.SINGLE) {
			// the first cell when nothing is selected, then nothing
			if (cells.isEmpty()) {
				cells.add(new Point(enabled[0], downward ? to : from));
			}
			return;
		}
		final int[] enabledColumns = n == enabled.length ? enabled : Arrays.copyOf(enabled, n);
		if (downward) {
			cells.addBlockDown(from, to, enabledColumns);
		} else {
			cells.addBlock(from, to, enabledColumns);
		}
	}

	/*
	 * the cells getCells(column, cells) names for each of the columns in turn while the cells are kept
	 * as blocks (no spans: every row of a flat virtual Grid is shown), without an item or a point
	 */
	private GridCellSelectionLanes.Cells columnCellBlocks(final GridColumn[] cols) {
		final GridCellSelectionLanes.Cells cells = new GridCellSelectionLanes.Cells();
		if (items.size() > 0) {
			for (final GridColumn column : cols) {
				cells.add(0, items.size() - 1, false, new int[] { column.index });
			}
		}
		return cells;
	}

	/*
	 * the cells getCells(fromItem, toItem, cells) names while the cells are kept as blocks: the rows
	 * from toItem's to fromItem's (upwards when fromItem is above it), each by the visible columns in
	 * display order, without an item or a point; null when an item has no row (the stock walk then
	 * runs, and fails, as it did)
	 */
	private GridCellSelectionLanes.Cells rowRangeCellBlocks(final GridItem fromItem, final GridItem toItem) {
		if (fromItem == null || toItem == null || fromItem.isDisposed() || toItem.isDisposed()) {
			return null;
		}
		final int from = fromItem.getRowIndex();
		final int to = toItem.getRowIndex();
		if (from < 0 || to < 0 || from >= items.size() || to >= items.size()) {
			return null;
		}
		final GridCellSelectionLanes.Cells cells = new GridCellSelectionLanes.Cells();
		cells.add(Math.min(from, to), Math.max(from, to), from < to, visibleCellColumns());
		return cells;
	}

	/*
	 * the columns the column drag's loop walks, from the hovered column to the focus column (back when
	 * decreasing), or null when the walk runs off the columns (the stock loop then fails as it did)
	 */
	private GridColumn[] columnDragWalk(final GridColumn intentCol, final boolean decreasing) {
		final List<GridColumn> walked = new ArrayList<>();
		GridColumn iterCol = intentCol;
		while (iterCol != null) {
			walked.add(iterCol);
			if (iterCol == focusColumn) {
				return walked.toArray(new GridColumn[0]);
			}
			iterCol = decreasing ? getPreviousVisibleColumn(iterCol) : getNextVisibleColumn(iterCol);
		}
		return null;
	}

	/*
	 * updateCellSelection(cells, ...) for the cells a gesture names as blocks while the selection keeps
	 * blocks (cellBlocks() is not null): the stock steps and answers (the anchors, the equality and
	 * containment checks, the snapshot of a ctrl+drag, first-occurrence removal, the column checks,
	 * SINGLE, the order of the cells and the event) without an item, a point or a pass per cell
	 */
	private Event updateCellSelection(final GridCellSelectionLanes.Cells newCells, final int stateMask,
			final boolean dragging, final boolean reverseDuplicateSelections) {
		if ((stateMask & SWT.MOD2) == SWT.MOD2) {
			// shift selection takes the first cell only, ignoring others: the stock path of one cell
			final Vector<Point> firstCell = new Vector<>();
			final Point cell = newCells.firstCell();
			if (cell != null) {
				firstCell.add(cell);
			}
			return updateCellSelection(firstCell, stateMask, dragging, reverseDuplicateSelections);
		}
		shiftSelectionAnchorColumn = null;
		shiftSelectionAnchorItem = null;

		final GridCellSelectionLanes cells = (GridCellSelectionLanes) selectedCells;
		if ((stateMask & SWT.MOD1) != SWT.MOD1) {
			if (cells.sameCells(newCells)) {
				return null;
			}
			selectedCells.clear();
			addCells(newCells);
		} else {
			final boolean reverse = reverseDuplicateSelections && cells.containsCells(newCells);
			if (dragging) {
				selectedCells.clear();
				addCellstThatDoNotAlreadyExist(selectedCells, selectedCellsBeforeRangeSelect);
			}
			if (reverse) {
				cells.removeCells(newCells);
			} else {
				addCells(newCells);
			}
		}

		updateColumnSelection();

		final Event e = new Event();
		if (dragging) {
			e.detail = SWT.DRAG;
			followupCellSelectionEventOwed = true;
		}

		final Rectangle clientArea = getClientArea();
		redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

		return e;
	}

	/* addToCellSelection of each of the cells, in order: block by block while the list keeps blocks */
	private void addCells(final GridCellSelectionLanes.Cells newCells) {
		final GridCellSelectionLanes blocks = cellBlocks();
		if (blocks == null) {
			for (final Point cell : newCells.points()) {
				addToCellSelection(cell);
			}
			return;
		}
		for (int b = 0; b < newCells.blocks; b++) {
			addCellBlock(blocks, newCells.first[b], newCells.last[b], newCells.down[b], newCells.cols[b]);
		}
	}

	/* the columns of a row's cells without spans (getCells(item)): the visible ones, in display order */
	private int[] visibleCellColumns() {
		final int[] indexes = new int[displayOrderedColumns.size()];
		int n = 0;
		for (final GridColumn column : displayOrderedColumns) {
			if (column.isVisible()) {
				indexes[n++] = column.index;
			}
		}
		return Arrays.copyOf(indexes, n);
	}

	/*
	 * the columns a shift range takes in each row without spans: the leftmost of the two (displayed)
	 * and the visible columns after it up to the other, in display order
	 */
	private int[] rangeColumns(final GridColumn a, final GridColumn b) {
		final int low = Math.min(displayPosition(a), displayPosition(b));
		final int high = Math.max(displayPosition(a), displayPosition(b));
		final int[] indexes = new int[high - low + 1];
		int n = 0;
		indexes[n++] = displayOrderedColumns.get(low).index;
		for (int position = low + 1; position <= high; position++) {
			final GridColumn column = displayOrderedColumns.get(position);
			if (column.isVisible()) {
				indexes[n++] = column.index;
			}
		}
		return Arrays.copyOf(indexes, n);
	}

	/*
	 * selectCells(getCells(item)) (or deselectCells) for each row of [from, to] without items or
	 * points while the cells are kept as blocks; false (nothing done) otherwise
	 */
	private boolean rowCells(final int from, final int to, final boolean select) {
		final GridCellSelectionLanes cells = cellBlocks();
		if (cells == null) {
			return false;
		}
		final int start = Math.max(0, from);
		final int end = Math.min(to, items.size() - 1);
		if (start <= end) {
			final int[] indexes = visibleCellColumns();
			if (select) {
				addCellBlock(cells, start, end, indexes);
			} else {
				cells.removeBlock(start, end, indexes);
			}
			updateColumnSelection();
		}
		return true;
	}

	/*
	 * the rows of the selected cells, each once, in the order of their first cell, while the cells
	 * are kept as blocks of existing rows (a row past the count makes the stock loops fail), else null
	 */
	private int[] selectedCellRows() {
		if (selectedCells instanceof GridCellSelectionLanes) {
			final GridCellSelectionLanes cells = (GridCellSelectionLanes) selectedCells;
			if (cells.keepsBlocks() && !cells.hasRowAtOrAfter(getItemCount())) {
				return cells.rowsInOrder();
			}
		}
		return null;
	}

	/* whether a cell of column x is selected, for the lists that count them */
	private boolean columnHasSelectedCells(final int x) {
		return selectedCells instanceof GridCellSelectionLanes
				? ((GridCellSelectionLanes) selectedCells).columnHasCells(x)
				: ((GridCellSelectionList) selectedCells).columnHasCells(x);
	}

	void updateColumnSelection() {
		// Update the list of which columns have all their cells selected
		selectedColumns.clear();
		if (selectedCells instanceof GridCellSelectionList || selectedCells instanceof GridCellSelectionLanes) {
			// the list counts its cells per column: O(columns), not a pass over the selection (an
			// O(n) pass per ctrl+click made one toggle in 200,000 selected cells cost milliseconds)
			for (int x = 0; x < columns.size(); x++) {
				if (columnHasSelectedCells(x)) {
					selectedColumns.add(columns.get(x));
				}
			}
			return;
		}

		for (final Point cell : selectedCells) {
			final GridColumn column = getColumn(cell.x);
			// one entry per column: the list is only asked whether it contains a column, and stock's
			// entry per cell made that a scan of the cell selection per painted header
			if (!(selectedCells instanceof GridCellSelectionList) || !selectedColumns.contains(column)) {
				selectedColumns.add(column);
			}
		}
	}

	/**
	 * Initialize all listeners.
	 */
	private void initListeners() {
		disposeListener = this::onDispose;
		addListener(SWT.Dispose, disposeListener);

		addPaintListener(this::onPaint);

		addListener(SWT.Resize, e -> onResize());
		// brief rule 24, hidden viewports: hidden at once; shown, the next delta probes again and the
		// paint the show brings applies the deltas made meanwhile
		addListener(SWT.Hide, e -> hiddenViewport = viewport != null);
		addListener(SWT.Show, e -> hiddenViewport = false);

		if (getVerticalBar() != null) {
			getVerticalBar().addListener(SWT.Selection, e -> onScrollBarEvent(false, e.detail));
		}

		if (getHorizontalBar() != null) {
			getHorizontalBar().addListener(SWT.Selection, e -> onScrollBarEvent(true, e.detail));
		}

		defaultKeyListener = this::onKeyDown;
		addListener(SWT.KeyDown, defaultKeyListener);

		addTraverseListener(e -> {
			if (moveOnTab) {
				e.doit = false;
				if (selectedItems.isEmpty()) {
					select(0);
					return;
				}
				if (selectedItems.size() == 1) {
					final int index = getSelectionIndex();
					if (SWT.TRAVERSE_TAB_NEXT == e.detail) {
						select(index == getItemCount() - 1 ? 0 : index + 1);
					} else if (SWT.TRAVERSE_TAB_PREVIOUS == e.detail) {
						select(index == 0 ? getItemCount() - 1 : index - 1);
					}
					return;
				}
				return;
			} else {
				e.doit = true;
			}
		});

		addListener(SWT.MouseDoubleClick, this::onMouseDoubleClick);
		addListener(SWT.MouseDown, this::onMouseDown);
		addListener(SWT.MouseUp, this::onMouseUp);

		addMouseMoveListener(this::onMouseMove);

		addMouseTrackListener(new MouseTrackListener() {
			@Override
			public void mouseEnter(final MouseEvent e) {
			}

			@Override
			public void mouseExit(final MouseEvent e) {
				onMouseExit(e);
			}

			@Override
			public void mouseHover(final MouseEvent e) {
			}
		});

		addFocusListener(new FocusListener() {
			@Override
			public void focusGained(final FocusEvent e) {
				onFocusIn();
				redraw();
			}

			@Override
			public void focusLost(final FocusEvent e) {
				redraw();
			}
		});

		// Special code to reflect mouse wheel events if using an external
		// scroller
		addListener(SWT.MouseWheel, this::onMouseWheel);
	}

	void addViewportChangeListener(final Runnable listener) {
		if (listener == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}
		if (!viewportChangeListeners.contains(listener)) {
			viewportChangeListeners.add(listener);
		}
	}

	void removeViewportChangeListener(final Runnable listener) {
		if (listener == null) {
			return;
		}
		viewportChangeListeners.remove(listener);
	}

	private void fireViewportChanged() {
		if (viewportChangeListeners.isEmpty()) {
			return;
		}
		for (Runnable listener : List.copyOf(viewportChangeListeners)) {
			listener.run();
		}
	}

	/**
	 * Disable default key listener
	 */
	public void disableDefaultKeyListener() {
		if (defaultKeyListenerEnabled) {
			removeListener(SWT.KeyDown, defaultKeyListener);
		}
		defaultKeyListenerEnabled = false;
	}

	/**
	 * Enable default key listener
	 */
	public void enableDefaultKeyListener() {
		if (!defaultKeyListenerEnabled) {
			addListener(SWT.KeyDown, defaultKeyListener);
		}
		defaultKeyListenerEnabled = true;
	}

	private void onFocusIn() {
		if (!items.isEmpty() && focusItem == null) {
			focusItem = items.get(0);
		}
	}

	private void onDispose(final Event event) {
		// We only want to dispose of our items and such *after* anybody else who may
		// have been
		// listening to the dispose has had a chance to do whatever.
		removeListener(SWT.Dispose, disposeListener);
		if (deiconifyListener != null) {
			getShell().removeListener(SWT.Deiconify, deiconifyListener);
			deiconifyListener = null;
		}
		notifyListeners(SWT.Dispose, event);
		event.type = SWT.None;

		disposing = true;

		if (GridViewport.UPSTREAM_FIXES) {
			// only the default colour is the Grid's own (a stock defect: stock disposes the caller's
			// colour); the original mode keeps stock's dispose of the colour in use
			ownCellHeaderSelectionBackground.dispose();
		} else {
			cellHeaderSelectionBackground.dispose();
		}

		for (final GridItem item : materializedItems()) {
			item.dispose();
		}
		clearDataRows();

		for (final GridColumnGroup columnGroup : columnGroups) {
			columnGroup.dispose();
		}

		for (final GridColumn col : columns) {
			col.dispose();
		}
	}

	/**
	 * Mouse wheel event handler.
	 *
	 * @param e event
	 */
	private void onMouseWheel(final Event e) {
		// viewport mode: input can arrive before the paint that added items owe; the wheel scrolls
		// the settled bars
		settleScrollbarsForRowQuery();
		if (vScroll.getVisible()) {
			vScroll.handleMouseWheel(e);
			if (getVerticalBar() == null) {
				e.doit = false;
			}
		} else if (hScroll.getVisible()) {
			hScroll.handleMouseWheel(e);
			if (getHorizontalBar() == null) {
				e.doit = false;
			}
		}
	}

	/**
	 * Mouse down event handler.
	 *
	 * @param e event
	 */
	private void onMouseDown(final Event e) {
		// for some reason, SWT prefers the children to get focus if
		// there are any children
		// the setFocus method on Composite will not set focus to the
		// Composite if one of its
		// children can get focus instead. This only affects the table
		// when an editor is open
		// and therefore the table has a child. The solution is to
		// forceFocus()
		if ((getStyle() & SWT.NO_FOCUS) != SWT.NO_FOCUS) {
			forceFocus();
		}

		hideToolTip();

		// if populated will be fired at end of method.
		Event selectionEvent = null;

		cellSelectedOnLastMouseDown = false;
		cellRowSelectedOnLastMouseDown = false;
		cellColumnSelectedOnLastMouseDown = false;

		if (hoveringOnColumnResizer) {
			if (e.button == 1) {
				resizingColumn = true;
				resizingStartX = e.x;
				resizingColumnStartWidth = columnBeingResized.getWidth();
			}
			return;
		}
		if (rowsResizeable && hoveringOnRowResizer) {
			if (e.button == 1) {
				resizingRow = true;
				resizingStartY = e.y;
				resizingRowStartHeight = rowBeingResized.getHeight();
			}
			return;
		}

		if (e.button == 1 && handleColumnHeaderPush(e.x, e.y)) {
			return;
		}

		if (e.button == 1 && handleColumnGroupHeaderClick(e.x, e.y)) {
			return;
		}

		if (e.button == 1 && handleColumnFooterPush(e.x, e.y)) {
			return;
		}

		final GridItem item = getItem(new Point(e.x, e.y));

		if (e.button == 1 && item != null && handleCellClick(item, e.x, e.y)) {
			return;
		}

		if (isListening(SWT.DragDetect)) {
			if (cellSelectionEnabled && hoveringOnSelectionDragArea
					|| !cellSelectionEnabled && item != null && selectedItems.contains(item)) {
				if (dragDetect(e)) {
					return;
				}
			}
		}

		if (item != null) {
			if (cellSelectionEnabled) {
				final GridColumn col = getColumn(new Point(e.x, e.y));
				boolean isSelectedCell = false;
				if (col != null) {
					isSelectedCell = selectedCells.contains(new Point(col.index, item.getRowIndex()));
				}

				if (e.button == 1 || e.button == 3 && col != null && !isSelectedCell) {
					if (col != null) {
						selectionEvent = updateCellSelection(new Point(col.index, item.getRowIndex()), e.stateMask,
								false, true);
						cellSelectedOnLastMouseDown = getCellSelectionCount() > 0;

						if (e.stateMask != SWT.MOD2) {
							focusColumn = col;
							focusItem = item;
						}
						// showColumn(col);
						showItem(item);
						redraw();
					} else if (rowHeaderVisible) {
						if (e.x <= rowHeaderWidth) {

							final boolean shift = (e.stateMask & SWT.MOD2) != 0;
							boolean ctrl = false;
							if (!shift) {
								ctrl = (e.stateMask & SWT.MOD1) != 0;
							}

							int newStateMask = SWT.NONE;
							if (ctrl) {
								newStateMask = SWT.MOD1;
							}

							// the rows from the focus row to this one (or this row) as one block: no item
							// or point per row
							final GridCellSelectionLanes.Cells rows = cellBlocks() == null ? null
									: rowRangeCellBlocks(item, shift ? focusItem : item);
							if (rows != null) {
								selectionEvent = updateCellSelection(rows, newStateMask, shift, ctrl);
							} else {
								final Vector<Point> cells = new Vector<>();

								if (shift) {
									getCells(item, focusItem, cells);
								} else {
									getCells(item, cells);
								}

								selectionEvent = updateCellSelection(cells, newStateMask, shift, ctrl);
							}
							cellRowSelectedOnLastMouseDown = getCellSelectionCount() > 0;

							if (!shift) {
								// set focus back to the first visible column
								focusColumn = getColumn(new Point(rowHeaderWidth + 1, e.y));

								focusItem = item;
							}
							showItem(item);
							redraw();
						}
					}
					intendedFocusColumn = focusColumn;
				}
			} else {
				if (e.button == 2 || e.button > 3) {
					return;
				}

				if (e.button == 3 && selectionType == GridSelectionType.MULTI) {
					if ((e.stateMask & SWT.MOD2) == SWT.MOD2) {
						return;
					}

					if ((e.stateMask & SWT.MOD1) == SWT.MOD1) {
						return;
					}

					if (selectedItems.contains(item)) {
						return;
					}
				}
				selectionEvent = updateSelection(item, e.stateMask);

				focusItem = item;
				showItem(item);
				redraw();
			}
		} else if (e.button == 1 && rowHeaderVisible && e.x <= rowHeaderWidth && e.y < headerHeight()) {
			// Nothing to select
			if (items.size() == 0) {
				return;
			}
			if (cellSelectionEnabled) {
				// click on the top left corner means select everything
				selectionEvent = selectAllCellsInternal();

				focusColumn = getColumn(new Point(rowHeaderWidth + 1, 1));
			} else {
				// click on the top left corner means select everything
				selectionEvent = selectAllRowsInternal();
			}
			focusItem = getItem(getTopIndex());
		} else if (cellSelectionEnabled && e.button == 1 && columnHeadersVisible && e.y <= headerHeight()) {
			// column cell selection
			final GridColumn col = getColumn(new Point(e.x, e.y));

			if (col == null) {
				return;
			}

			if (getItemCount() == 0) {
				return;
			}

			final GridColumnGroup group = col.getColumnGroup();
			if (cellBlocks() != null) {
				// each column's rows as one block: no item or point per row
				final GridColumn[] named = group != null && e.y < groupHeaderHeight() ? group.getColumns()
						: new GridColumn[] { col };
				selectionEvent = updateCellSelection(columnCellBlocks(named), e.stateMask, false, true);
			} else {
				final Vector<Point> cells = new Vector<>();

				if (group != null && e.y < groupHeaderHeight()) {
					getCells(group, cells);
				} else {
					getCells(col, cells);
				}

				selectionEvent = updateCellSelection(cells, e.stateMask, false, true);
			}
			cellColumnSelectedOnLastMouseDown = getCellSelectionCount() > 0;

			GridItem newFocusItem = getItem(0);

			while (newFocusItem != null && getSpanningColumn(newFocusItem, col) != null) {
				newFocusItem = getNextVisibleItem(newFocusItem);
			}

			if (newFocusItem != null) {
				focusColumn = col;
				focusItem = newFocusItem;
			}

			showColumn(col);
			redraw();
		}

		if (selectionEvent != null) {
			selectionEvent.stateMask = e.stateMask;
			selectionEvent.button = e.button;
			selectionEvent.item = item;
			selectionEvent.x = e.x;
			selectionEvent.y = e.y;
			notifyListeners(SWT.Selection, selectionEvent);

			if (!cellSelectionEnabled) {
				if (isListening(SWT.DragDetect)) {
					dragDetect(e);
				}
			}
		}

	}

	/**
	 * Mouse double click event handler.
	 *
	 * @param e event
	 */
	private void onMouseDoubleClick(final Event e) {
		if (e.button != 1) {
			return;
		}

		if (hoveringOnColumnResizer) {
			columnBeingResized.pack();
			columnBeingResized.fireResized();
			for (int index = displayPosition(columnBeingResized) + 1; index < displayOrderedColumns
					.size(); index++) {
				final GridColumn col = displayOrderedColumns.get(index);
				if (col.isVisible()) {
					col.fireMoved();
				}
			}
			resizingColumn = false;
			handleHoverOnColumnResizer(e.x, e.y);
			e.doit = false;
			return;
		} else if (rowsResizeable && hoveringOnRowResizer) {
			final List<GridItem> sel = Arrays.asList(getSelection());
			if (sel.contains(rowBeingResized)) {
				// the user double-clicked a row resizer of a selected row
				// so update all selected rows
				for (final GridItem element : sel) {
					element.pack();
				}
				redraw();
			} else {
				// otherwise only update the row the user double-clicked
				rowBeingResized.pack();
			}

			resizingRow = false;
			handleHoverOnRowResizer(e.x, e.y);
			e.doit = false;
			return;
		}

		if (e.y < headerHeight() && columnHeadersVisible) {
			e.doit = false;
			return;
		}

		final GridItem item = getItem(new Point(e.x, e.y));
		if (item != null) {
			if (isListening(SWT.DefaultSelection)) {
				final Event newEvent = new Event();
				newEvent.item = item;

				notifyListeners(SWT.DefaultSelection, newEvent);
			} else if (item.childCount() > 0) {
				item.setExpanded(!item.isExpanded());

				if (item.isExpanded()) {
					item.fireEvent(SWT.Expand);
				} else {
					item.fireEvent(SWT.Collapse);
				}
			}
		}
	}

	/**
	 * Mouse up handler.
	 *
	 * @param e event
	 */
	private void onMouseUp(final Event e) {
		cellSelectedOnLastMouseDown = false;

		if (resizingColumn) {
			resizingColumn = false;
			handleHoverOnColumnResizer(e.x, e.y); // resets cursor if
			// necessary
			return;
		}
		if (resizingRow) {
			resizingRow = false;
			handleHoverOnRowResizer(e.x, e.y); // resets cursor if
			// necessary
			return;
		}

		if (pushingColumn) {
			pushingColumn = false;
			columnBeingPushed.getHeaderRenderer().setMouseDown(false);
			columnBeingPushed.getHeaderRenderer().setHover(false);
			redraw();
			if (pushingAndHovering) {
				columnBeingPushed.fireListeners();
				selectPushedColumnCells(columnBeingPushed, e);
			}
			setCapture(false);
			return;
		}

		if (draggingColumn) {
			handleColumnDrop();
			return;
		}

		if (cellDragSelectionOccuring || cellRowDragSelectionOccuring || cellColumnDragSelectionOccuring) {
			cellDragSelectionOccuring = false;
			cellRowDragSelectionOccuring = false;
			cellColumnDragSelectionOccuring = false;
			setCursor(null);

			if (followupCellSelectionEventOwed) {
				final Event se = new Event();
				se.button = e.button;
				se.item = getItem(new Point(e.x, e.y));
				se.stateMask = e.stateMask;
				se.x = e.x;
				se.y = e.y;

				notifyListeners(SWT.Selection, se);
				followupCellSelectionEventOwed = false;
			}
		}
	}

	/**
	 * Mouse move event handler.
	 *
	 * @param e event
	 */
	private void onMouseMove(final MouseEvent e) {
		// check to see if the mouse is outside the grid
		// this should only happen when the mouse is captured for inplace
		// tooltips - see bug 203364
		if (inplaceTooltipCapture && (e.x < 0 || e.y < 0 || e.x >= getBounds().width || e.y >= getBounds().height)) {
			setCapture(false);
			inplaceTooltipCapture = false;
			return; // a mouseexit event should occur immediately
		}

		// if populated will be fired at end of method.
		Event selectionEvent = null;

		if ((e.stateMask & SWT.BUTTON1) == 0) {
			handleHovering(e.x, e.y);
		} else {
			if (draggingColumn) {
				handleColumnDragging(e.x);
				return;
			}

			if (resizingColumn) {
				handleColumnResizerDragging(e.x);
				return;
			}
			if (resizingRow) {
				handleRowResizerDragging(e.y);
				return;
			}
			if (pushingColumn) {
				handleColumnHeaderHoverWhilePushing(e.x, e.y);
				return;
			}
			if (cellSelectionEnabled) {
				if (cellDragSelectionEnabled && !cellDragSelectionOccuring && cellSelectedOnLastMouseDown) {
					cellDragSelectionOccuring = true;
					// XXX: make this user definable
					setCursor(getDisplay().getSystemCursor(SWT.CURSOR_CROSS));
					cellDragCTRL = (e.stateMask & SWT.MOD1) != 0;
					if (cellDragCTRL) {
						selectedCellsBeforeRangeSelect.clear();
						selectedCellsBeforeRangeSelect.addAll(selectedCells);
					}
				}
				if (!cellRowDragSelectionOccuring && cellRowSelectedOnLastMouseDown) {
					cellRowDragSelectionOccuring = true;
					setCursor(getDisplay().getSystemCursor(SWT.CURSOR_CROSS));
					cellDragCTRL = (e.stateMask & SWT.MOD1) != 0;
					if (cellDragCTRL) {
						selectedCellsBeforeRangeSelect.clear();
						selectedCellsBeforeRangeSelect.addAll(selectedCells);
					}
				}

				if (!cellColumnDragSelectionOccuring && cellColumnSelectedOnLastMouseDown) {
					cellColumnDragSelectionOccuring = true;
					setCursor(getDisplay().getSystemCursor(SWT.CURSOR_CROSS));
					cellDragCTRL = (e.stateMask & SWT.MOD1) != 0;
					if (cellDragCTRL) {
						selectedCellsBeforeRangeSelect.clear();
						selectedCellsBeforeRangeSelect.addAll(selectedCells);
					}
				}

				final int ctrlFlag = cellDragCTRL ? SWT.MOD1 : SWT.NONE;

				if (cellDragSelectionOccuring && handleCellHover(e.x, e.y)) {
					GridColumn intentColumn = hoveringColumn;
					GridItem intentItem = hoveringItem;

					if (hoveringItem == null) {
						if (e.y > headerHeight()) {
							// then we must be hovering way to the bottom
							intentItem = getPreviousVisibleItem(null);
						} else {
							intentItem = items.get(0);
						}
					}

					if (hoveringColumn == null) {
						if (e.x > rowHeaderWidth) {
							// then we must be hovering way to the right
							intentColumn = getVisibleColumn_DegradeLeft(intentItem,
									displayOrderedColumns.get(displayOrderedColumns.size() - 1));
						} else {
							GridColumn firstCol = displayOrderedColumns.get(0);
							if (!firstCol.isVisible()) {
								firstCol = getNextVisibleColumn(firstCol);
							}
							intentColumn = firstCol;
						}
					}

					showColumn(intentColumn);
					showItem(intentItem);
					selectionEvent = updateCellSelection(new Point(intentColumn.index, intentItem.getRowIndex()),
							ctrlFlag | SWT.MOD2, true, false);
				}
				if (cellRowDragSelectionOccuring && handleCellHover(e.x, e.y)) {
					GridItem intentItem = hoveringItem;

					if (hoveringItem == null) {
						if (e.y > headerHeight()) {
							// then we must be hovering way to the bottom
							intentItem = getPreviousVisibleItem(null);
						} else {
							if (getTopIndex() > 0) {
								intentItem = getPreviousVisibleItem(items.get(getTopIndex()));
							} else {
								intentItem = items.get(0);
							}
						}
					}

					// the rows from the focus row to the hovered one as one block: no item or point per row
					final GridCellSelectionLanes.Cells rows = cellBlocks() == null ? null
							: rowRangeCellBlocks(intentItem, focusItem);
					if (rows != null) {
						showItem(intentItem);
						selectionEvent = updateCellSelection(rows, ctrlFlag, true, false);
					} else {
						final Vector<Point> cells = new Vector<>();

						getCells(intentItem, focusItem, cells);

						showItem(intentItem);
						selectionEvent = updateCellSelection(cells, ctrlFlag, true, false);
					}
				}
				if (cellColumnDragSelectionOccuring && handleCellHover(e.x, e.y)) {
					final GridColumn intentCol = hoveringColumn;

					if (intentCol == null) {
						if (e.y < rowHeaderWidth) {
							// TODO: get the first col to the left
						} else {
							// TODO: get the first col to the right
						}
					}

					if (intentCol == null) {
						return; // temporary
					}

					GridColumn iterCol = intentCol;

					final Vector<Point> newSelected = new Vector<>();

					final boolean decreasing = displayPosition(iterCol) > displayOrderedColumns
							.indexOf(focusColumn);

					// the walked columns' rows as one block each: no item or point per row
					final GridColumn[] walked = cellBlocks() == null ? null : columnDragWalk(intentCol, decreasing);
					if (walked != null) {
						selectionEvent = updateCellSelection(columnCellBlocks(walked), ctrlFlag, true, false);
					} else {
						do {
							getCells(iterCol, newSelected);

							if (iterCol == focusColumn) {
								break;
							}

							if (decreasing) {
								iterCol = getPreviousVisibleColumn(iterCol);
							} else {
								iterCol = getNextVisibleColumn(iterCol);
							}

						} while (true);

						selectionEvent = updateCellSelection(newSelected, ctrlFlag, true, false);
					}
				}

			}
		}

		if (selectionEvent != null) {
			selectionEvent.stateMask = e.stateMask;
			selectionEvent.button = e.button;
			selectionEvent.item = getItem(new Point(e.x, e.y));
			selectionEvent.x = e.x;
			selectionEvent.y = e.y;
			notifyListeners(SWT.Selection, selectionEvent);
		}
	}

	/**
	 * Handles the assignment of the correct values to the hover* field variables
	 * that let the painting code now what to paint as hovered.
	 *
	 * @param x mouse x coordinate
	 * @param y mouse y coordinate
	 */
	private void handleHovering(final int x, final int y) {
		// TODO: need to clean up and refactor hover code
		handleCellHover(x, y);

		// Is this Grid a DragSource ??
		if (cellSelectionEnabled && getData("DragSource") != null) {
			if (handleHoverOnSelectionDragArea(x, y)) {
				return;
			}
		}

		if (columnHeadersVisible) {
			if (handleHoverOnColumnResizer(x, y)) {
				// if (hoveringItem != null || !hoveringDetail.equals("") || hoveringColumn !=
				// null
				// || hoveringColumnHeader != null || hoverColumnGroupHeader != null)
				// {
				// hoveringItem = null;
				// hoveringDetail = "";
				// hoveringColumn = null;
				// hoveringColumnHeader = null;
				// hoverColumnGroupHeader = null;
				//
				// Rectangle clientArea = getClientArea();
				// redraw(clientArea.x,clientArea.y,clientArea.width,clientArea.height,false);
				// }
				return;
			}
		}
		if (rowsResizeable && rowHeaderVisible) {
			if (handleHoverOnRowResizer(x, y)) {
				return;
			}
		}

		// handleCellHover(x, y);
	}

	/**
	 * Refreshes the hover* variables according to the mouse location and current
	 * state of the table. This is useful is some method call, caused the state of
	 * the table to change and therefore the hover effects may have become out of
	 * date.
	 */
	protected void refreshHoverState() {
		// hover follows the mouse only while it is over this Grid; elsewhere (another window on
		// top, another desktop) the cursor position says nothing about this Grid
		if (GridViewport.UPSTREAM_FIXES && getDisplay().getCursorControl() != this) {
			if (hoveringItem != null || hoveringColumn != null || hoveringColumnHeader != null
					|| hoverColumnGroupHeader != null || !hoveringDetail.isEmpty()) {
				onMouseExit(null);
			}
			return;
		}
		final Point p = getDisplay().map(null, this, getDisplay().getCursorLocation());
		handleHovering(p.x, p.y);
	}

	/**
	 * Mouse exit event handler.
	 *
	 * @param e event
	 */
	private void onMouseExit(final MouseEvent e) {
		hoveringItem = null;
		hoveringDetail = "";
		hoveringColumn = null;
		hoveringColumnHeader = null;
		hoverColumnGroupHeader = null;
		hoveringOverText = false;
		hideToolTip();
		redraw();
	}

	/**
	 * Key down event handler.
	 *
	 * @param e event
	 */
	protected void onKeyDown(final Event e) {
		if (focusColumn == null || focusColumn.isDisposed()) {
			if (columns.size() == 0) {
				return;
			}

			focusColumn = getColumn(0);
			intendedFocusColumn = focusColumn;
		}

		if (e.character == '\r' && focusItem != null) {
			final Event newEvent = new Event();
			newEvent.item = focusItem;

			notifyListeners(SWT.DefaultSelection, newEvent);
			return;
		}

		int attemptExpandCollapse = 0;
		if ((e.character == '-' || !cellSelectionEnabled && e.keyCode == SWT.ARROW_LEFT) && focusItem != null
				&& focusItem.isExpanded()) {
			attemptExpandCollapse = SWT.Collapse;
		} else if ((e.character == '+' || !cellSelectionEnabled && e.keyCode == SWT.ARROW_RIGHT) && focusItem != null
				&& !focusItem.isExpanded()) {
			attemptExpandCollapse = SWT.Expand;
		}

		if (attemptExpandCollapse != 0 && focusItem != null && focusItem.hasChildren()) {
			int performExpandCollapse = 0;

			if (cellSelectionEnabled && focusColumn != null && focusColumn.isTree()) {
				performExpandCollapse = attemptExpandCollapse;
			} else if (!cellSelectionEnabled) {
				performExpandCollapse = attemptExpandCollapse;
			}

			if (performExpandCollapse == SWT.Expand) {
				focusItem.setExpanded(true);
				focusItem.fireEvent(SWT.Expand);
				return;
			}
			if (performExpandCollapse == SWT.Collapse) {
				focusItem.setExpanded(false);
				focusItem.fireEvent(SWT.Collapse);
				return;
			}
		}

		if (e.character == ' ') {
			handleSpaceBarDown(e);
		}

		GridItem newSelection = null;
		GridColumn newColumnFocus = null;

		// These two variables are used because the key navigation when the shift key is
		// down is
		// based, not off the focus item/column, but rather off the implied focus (i.e.
		// where the
		// keyboard has extended focus to).
		GridItem impliedFocusItem = focusItem == null || focusItem.isDisposed() ? null : focusItem;
		GridColumn impliedFocusColumn = focusColumn.isDisposed() ? null : focusColumn;

		if (cellSelectionEnabled && e.stateMask == SWT.MOD2) {
			if (shiftSelectionAnchorColumn != null) {
				if (shiftSelectionAnchorItem == null || shiftSelectionAnchorItem.isDisposed()) {
					impliedFocusItem = focusItem;
				} else {
					impliedFocusItem = shiftSelectionAnchorItem;
				}
				impliedFocusColumn = shiftSelectionAnchorColumn.isDisposed() ? null : shiftSelectionAnchorColumn;
			}
		}

		switch (e.keyCode) {
		case SWT.ARROW_RIGHT:
			if (cellSelectionEnabled) {
				if (impliedFocusItem != null && impliedFocusColumn != null) {
					newSelection = impliedFocusItem;

					int index = displayPosition(impliedFocusColumn);

					int jumpAhead = impliedFocusItem.getColumnSpan(impliedFocusColumn.index);

					jumpAhead++;

					while (jumpAhead > 0) {
						index++;
						if (index < displayOrderedColumns.size()) {
							if (displayOrderedColumns.get(index).isVisible()) {
								jumpAhead--;
							}
						} else {
							break;
						}
					}

					if (index < displayOrderedColumns.size()) {
						newColumnFocus = displayOrderedColumns.get(index);
					} else {
						newColumnFocus = impliedFocusColumn;
					}
				}
				intendedFocusColumn = newColumnFocus;
			} else {
				if (impliedFocusItem != null && impliedFocusItem.hasChildren()) {
					newSelection = impliedFocusItem.childAt(0);
				}
			}
			break;
		case SWT.ARROW_LEFT:
			if (cellSelectionEnabled) {
				if (impliedFocusItem != null && impliedFocusColumn != null) {
					newSelection = impliedFocusItem;

					final int index = displayPosition(impliedFocusColumn);

					if (index != 0) {
						newColumnFocus = displayOrderedColumns.get(index - 1);

						newColumnFocus = getVisibleColumn_DegradeLeft(impliedFocusItem, newColumnFocus);

						if (newColumnFocus == null) {
							newColumnFocus = impliedFocusColumn;
						}

					} else {
						newColumnFocus = impliedFocusColumn;
					}
				}
				intendedFocusColumn = newColumnFocus;
			} else {
				if (impliedFocusItem != null && impliedFocusItem.getParentItem() != null) {
					newSelection = impliedFocusItem.getParentItem();
				}
			}
			break;
		case SWT.ARROW_UP:
			if (impliedFocusItem != null) {
				newSelection = getPreviousVisibleItem(impliedFocusItem);
			}

			if (impliedFocusColumn != null) {
				if (newSelection != null) {
					newColumnFocus = getVisibleColumn_DegradeLeft(newSelection, intendedFocusColumn);
				} else {
					newColumnFocus = impliedFocusColumn;
				}
			}

			break;
		case SWT.ARROW_DOWN:
			if (impliedFocusItem != null) {
				newSelection = getNextVisibleItem(impliedFocusItem);
			} else {
				if (items.size() > 0) {
					newSelection = items.get(0);
				}
			}

			if (impliedFocusColumn != null) {
				if (newSelection != null && intendedFocusColumn != null) {
					newColumnFocus = getVisibleColumn_DegradeLeft(newSelection, intendedFocusColumn);
				} else {
					newColumnFocus = impliedFocusColumn;
				}
			}
			break;
		case SWT.HOME:
			if (!cellSelectionEnabled) {
				if (items.size() > 0) {
					newSelection = items.get(0);
				}
			} else {
				if (e.stateMask == SWT.MOD1 && items.size() > 0) {
					impliedFocusItem = items.get(0);
				}
				newSelection = impliedFocusItem;
				newColumnFocus = getVisibleColumn_DegradeRight(newSelection, displayOrderedColumns.get(0));
				intendedFocusColumn = newColumnFocus;
			}

			break;
		case SWT.END:
			if (!cellSelectionEnabled) {
				if (items.size() > 0) {
					newSelection = getPreviousVisibleItem(null);
				}
			} else {
				newSelection = impliedFocusItem;
				newColumnFocus = getVisibleColumn_DegradeLeft(newSelection,
						displayOrderedColumns.get(displayOrderedColumns.size() - 1));
			}

			break;
		case SWT.PAGE_UP:
			final int topIndex = getTopIndex();

			newSelection = items.get(topIndex);

			if (focusItem == newSelection) {
				final RowRange range = getRowRange(getTopIndex(), getVisibleGridHeight(), false, true);
				newSelection = items.get(range.startIndex);
			}

			if (impliedFocusColumn != null) {
				if (newSelection != null && intendedFocusColumn != null) {
					newColumnFocus = getVisibleColumn_DegradeLeft(newSelection, intendedFocusColumn);
				} else {
					newColumnFocus = impliedFocusColumn;
				}
			}
			break;
		case SWT.PAGE_DOWN:
			final int bottomIndex = getBottomIndex();

			newSelection = items.get(bottomIndex);

			if (!isShown(newSelection)) {
				// the item at bottom index is not shown completely
				final GridItem tmpItem = getPreviousVisibleItem(newSelection);
				if (tmpItem != null) {
					newSelection = tmpItem;
				}
			}

			if (focusItem == newSelection) {
				final RowRange range = getRowRange(getBottomIndex(), getVisibleGridHeight(), true, false);
				newSelection = items.get(range.endIndex);
			}

			if (impliedFocusColumn != null) {
				if (newSelection != null && intendedFocusColumn != null) {
					newColumnFocus = getVisibleColumn_DegradeLeft(newSelection, intendedFocusColumn);
				} else {
					newColumnFocus = impliedFocusColumn;
				}
			}
			break;
		default:
			break;
		}

		if (newSelection == null) {
			return;
		}

		if (cellSelectionEnabled) {
			if (e.stateMask != SWT.MOD2) {
				focusColumn = newColumnFocus;
			}
			showColumn(newColumnFocus);

			if (e.stateMask != SWT.MOD2) {
				focusItem = newSelection;
			}
			showItem(newSelection);

			if (e.stateMask != SWT.MOD1 || isMod1Home(e)) {
				final int stateMask = e.stateMask == SWT.MOD1 ? SWT.NONE : e.stateMask;
				final Event selEvent = updateCellSelection(new Point(newColumnFocus.index, newSelection.getRowIndex()),
						stateMask, false, false);
				if (selEvent != null) {
					selEvent.stateMask = stateMask;
					selEvent.character = e.character;
					selEvent.keyCode = e.keyCode;
					notifyListeners(SWT.Selection, selEvent);
				}
			}

			redraw();
		} else {
			Event selectionEvent = null;
			if (selectionType == GridSelectionType.SINGLE || e.stateMask != SWT.MOD1) {
				selectionEvent = updateSelection(newSelection, e.stateMask);
				if (selectionEvent != null) {
					selectionEvent.stateMask = e.stateMask;
					selectionEvent.character = e.character;
					selectionEvent.keyCode = e.keyCode;
				}
			}

			focusItem = newSelection;
			showItem(newSelection);
			redraw();

			if (selectionEvent != null) {
				notifyListeners(SWT.Selection, selectionEvent);
			}
		}
	}

	private boolean isMod1Home(final Event e) {
		return e.stateMask == SWT.MOD1 && e.keyCode == SWT.HOME;
	}

	private void handleSpaceBarDown(final Event event) {
		if (focusItem == null) {
			return;
		}

		if (selectionEnabled && !cellSelectionEnabled && !selectedItems.contains(focusItem)) {
			selectedItems.add(focusItem);
			redraw();
			final Event e = new Event();
			e.item = focusItem;
			e.stateMask = event.stateMask;
			e.character = event.character;
			e.keyCode = event.keyCode;
			notifyListeners(SWT.Selection, e);
		}

		if (!cellSelectionEnabled) {
			boolean checkFirstCol = false;
			boolean first = true;

			for (final GridColumn col : columns) {

				if (first) {
					if (!col.isCheck()) {
						break;
					}

					first = false;
					checkFirstCol = true;
				} else {
					if (col.isCheck()) {
						checkFirstCol = false;
						break;
					}
				}
			}

			if (checkFirstCol) {
				focusItem.setChecked(!focusItem.getChecked());
				redraw();
				focusItem.fireCheckEvent(0);
			}
		}
	}

	/**
	 * Resize event handler.
	 */
	private void onResize() {

		// CGross 1/2/08 - I don't really want to be doing this....
		// I shouldn't be changing something you user configured...
		// leaving out for now
		// if (columnScrolling)
		// {
		// int maxWidth = getClientArea().width;
		// if (rowHeaderVisible)
		// maxWidth -= rowHeaderWidth;
		//
		// for (Iterator cols = columns.iterator(); cols.hasNext();) {
		// GridColumn col = (GridColumn) cols.next();
		// if (col.getWidth() > maxWidth)
		// col.setWidth(maxWidth);
		// }
		// }

		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
		invalidateVisibleColumnCache();
		fireViewportChanged();
		if (viewport != null) {
			// brief rule 24, hidden viewports: an empty client area is hidden, and a resize may show it
			clientEmpty = getClientArea().isEmpty();
			hiddenViewport = false;
			if (viewportHidden()) {
				// the paint that showing brings covers the client area: no bands now
				markHiddenDirty();
				resizedArea = null;
				return;
			}
		}
		if ((getStyle() & SWT.NO_REDRAW_RESIZE) != 0) {
			resizeDamage();
		}
	}

	/* brief rule 24, viewport deltas: the client area the last resize left (origin of the next one's damage) */
	private Rectangle resizedArea;
	private boolean inResizeDamage;
	/* pixels on each side of an old and a new edge that a resize repaints (themed borders, focus lines) */
	private static final int RESIZE_EDGE = 16;
	/** Resizes that repainted only the bands at the moved edges (for tests and benches). */
	int resizeDeltas;
	/** Resizes that repainted the whole client area (the content moved, or no delta applies). */
	int resizeFullRepaints;
	/** Pixels painted by all paints so far (the clip of each paint event; for tests and benches). */
	long paintedPixels;

	/**
	 * A resize as a viewport delta (brief rule 24): the scroll values are settled now (as the next
	 * paint would), and when the rows and columns on screen keep their places the system's
	 * invalidation of the exposed strips (NO_REDRAW_RESIZE) is completed by the bands at the old and
	 * new right and bottom edges: the filler header, cells and footer reach the right edge, the
	 * footer sits on the bottom one. A scroll value that moved, pinned rows, a focus outline, a fill
	 * column (its width follows the client width), column
	 * scrolling or right-to-left mirroring repaint the whole client area, as stock.
	 */
	private void resizeDamage() {
		if (inResizeDamage) {
			// a scroll bar shown or hidden by the settling below resizes the client area again
			return;
		}
		inResizeDamage = true;
		try {
			final Rectangle before = resizedArea;
			final int vBefore = vScroll.getSelection();
			final int hBefore = hScroll.getSelection();
			if (frozenPlanes == 0) {
				updateScrollbars();
				scrollValuesObsolete = false;
			}
			final Rectangle now = getClientArea();
			resizedArea = now;
			if (before == null || before.isEmpty() || now.isEmpty() || frozenPlanes != 0
					|| vScroll.getSelection() != vBefore || hScroll.getSelection() != hBefore
					|| pinnedTopRows + pinnedBottomRows > 0 || (stickyAncestorRows && isTree) || columnScrolling
					|| (getStyle() & SWT.RIGHT_TO_LEFT) != 0 || isFocusControl() && focusItem != null
					|| now.width != before.width && getExtraFill(new Point(1 << 20, 0)) > 0) {
				redraw();
				resizeFullRepaints++;
				return;
			}
			if (now.width != before.width) {
				final int x = Math.max(0, Math.min(before.width, now.width) - RESIZE_EDGE);
				redraw(x, 0, now.width - x, now.height, false);
			}
			if (now.height != before.height) {
				final int footer = columnFootersVisible ? footerHeight() : 0;
				final int y = Math.max(0, Math.min(before.height, now.height) - footer - RESIZE_EDGE);
				redraw(0, y, now.width, now.height - y, false);
			}
			resizeDeltas++;
		} finally {
			inResizeDamage = false;
		}
	}

	/*
	 * Brief rule 24, hidden viewports (user 2026-10-20: "if the viewport becomes visible from hidden
	 * it should paint; while it is hidden the model may make changes and the viewport is dirty and
	 * renders on becoming visible"). In the viewport mode a Grid that is not visible (itself or an
	 * ancestor: an unselected tab or stack page, a collapsed section), has an empty client area,
	 * sits in a minimized shell or lies wholly outside a ScrolledComposite ancestor's client area is
	 * hidden. A delta then still updates the model and its lanes, but issues no invalidation, no
	 * scroll bar update and no measurement: it sets a flag and widens the dirty row range (O(1)).
	 * Becoming visible (shown, resized, restored, scrolled into view) brings one paint, which
	 * settles the scroll values and the window against the current model first: one window patch,
	 * one paint pass.
	 */
	private boolean hiddenViewport;
	private boolean hiddenDirty;
	private boolean clientEmpty;
	private Listener deiconifyListener;
	private ScrolledComposite[] scrolledAncestors;
	/** Deltas coalesced while hidden (for tests and benches). */
	int hiddenDeltas;
	/** Window patches applied by the first paint after deltas made while hidden. */
	int hiddenPatches;
	/** Native work the Grid issued: invalidations, scroll bar updates and measuring GCs. */
	int nativeOps;
	/** Paint events the Grid handled. */
	int paintPasses;
	/** Whole-client invalidations of model deltas merged into one already owed (for tests). */
	int mergedInvalidations;
	/*
	 * Viewport mode: the whole client area was invalidated and no paint has run since. The next
	 * paint repaints the whole client from the model as it is then, so the whole-client
	 * invalidation of a later model delta adds nothing (see invalidateWholeClient). Every paint,
	 * blit, hidden delta and setRedraw clears it: a stale mark costs one extra invalidation, never
	 * a lost one.
	 */
	private boolean wholeClientOwed;

	/**
	 * @return whether the viewport is hidden; once found hidden it stays so (a flag check, no
	 *         native call) until it paints, is shown, resized or restored
	 */
	boolean viewportHidden() {
		if (hiddenViewport) {
			return true;
		}
		if (viewport == null || isDisposed()) {
			return false;
		}
		if (clientEmpty || !isVisible() || minimized() || outsideScrolledAncestor()) {
			hiddenViewport = true;
			return true;
		}
		return false;
	}

	/* a minimized shell paints nothing; its restore repaints what the deltas left dirty */
	private boolean minimized() {
		final org.eclipse.swt.widgets.Shell shell = getShell();
		if (!shell.getMinimized()) {
			return false;
		}
		if (deiconifyListener == null) {
			deiconifyListener = e -> {
				shell.removeListener(SWT.Deiconify, deiconifyListener);
				deiconifyListener = null;
				if (!isDisposed()) {
					hiddenViewport = false;
					if (hiddenDirty) {
						redraw();
					}
				}
			};
			shell.addListener(SWT.Deiconify, deiconifyListener);
		}
		return true;
	}

	/* wholly outside the client area of a ScrolledComposite ancestor (found once) */
	private boolean outsideScrolledAncestor() {
		if (scrolledAncestors == null) {
			final List<ScrolledComposite> found = new ArrayList<>(1);
			for (Composite p = getParent(); p != null; p = p.getParent()) {
				if (p instanceof ScrolledComposite) {
					found.add((ScrolledComposite) p);
				}
			}
			scrolledAncestors = found.toArray(new ScrolledComposite[0]);
		}
		if (scrolledAncestors.length == 0) {
			return false;
		}
		final Point size = getSize();
		for (final ScrolledComposite scrolled : scrolledAncestors) {
			final Rectangle mine = getDisplay().map(this, scrolled, new Rectangle(0, 0, size.x, size.y));
			if (!mine.intersects(scrolled.getClientArea())) {
				return true;
			}
		}
		return false;
	}

	/*
	 * a delta while hidden: the flag, O(1). The dirty window is the whole window: the paint that
	 * showing brings covers the client area (the system invalidates a window that becomes visible),
	 * and it measures the window against the current model, so no row range is kept
	 */
	private void markHiddenDirty() {
		hiddenDeltas++;
		hiddenDirty = true;
		wholeClientOwed = false;
	}

	/* the first paint after hidden deltas: one window patch against the current model */
	private void applyHiddenPatch() {
		hiddenViewport = false;
		if (!hiddenDirty) {
			return;
		}
		hiddenDirty = false;
		hiddenPatches++;
		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
		invalidateVisibleColumnCache();
	}

	/* stock brings the scroll bars up to date at once after a removal (375327); hidden, the paint on show does */
	private void scrollbarsAfterDelta() {
		if (viewportHidden()) {
			markHiddenDirty();
			scrollValuesObsolete = true;
			return;
		}
		updateScrollbars();
	}

	private void invalidateVisibleColumnCache() {
		startColumnIndex = -1;
		endColumnIndex = -1;
	}

	/**
	 * Scrollbar selection event handler.
	 */
	/**
	 * {@inheritDoc}
	 * <p>
	 * While the Grid runs one of its own bulk operations the invalidation is merged and issued
	 * once at the end of the operation.
	 * </p>
	 */
	@Override
	public void redraw() {
		checkWidget();
		if (viewportHidden()) {
			// brief rule 24, hidden viewports: marked dirty, painted when it becomes visible
			markHiddenDirty();
			return;
		}
		if (frozenPlanes == 0) {
			nativeOps++;
			super.redraw();
			wholeClientOwed = viewport != null;
			return;
		}
		pendingPlanes |= frozenPlanes & (PLANE_BODY | PLANE_CHROME);
		invalidatePlanes(~frozenPlanes & (PLANE_BODY | PLANE_CHROME));
	}

	/**
	 * Invalidates the whole client area for a model delta of the Grid's own: an added item, or a
	 * row whose data or extents changed while the scroll values wait for the next paint. In the
	 * viewport mode, a delta made while the whole client is already invalid and unpainted adds
	 * nothing and issues no native call, so adding items to a shown Grid costs one invalidation
	 * until its next paint instead of one per item. The original mode redraws every time, as
	 * stock; a caller's {@link #redraw()} always reaches the platform.
	 */
	private void invalidateWholeClient() {
		if (wholeClientOwed && frozenPlanes == 0 && !viewportHidden()) {
			mergedInvalidations++;
			return;
		}
		redraw();
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void setRedraw(final boolean redraw) {
		super.setRedraw(redraw);
		// what turning drawing off and on invalidates is the platform's: the next delta asks again
		wholeClientOwed = false;
	}

	/**
	 * {@inheritDoc}
	 * <p>
	 * While the Grid runs one of its own bulk operations the invalidation is merged and issued
	 * once at the end of the operation.
	 * </p>
	 */
	@Override
	public void redraw(final int x, final int y, final int width, final int height, final boolean all) {
		checkWidget();
		if (viewportHidden()) {
			markHiddenDirty();
			return;
		}
		if (frozenPlanes == 0) {
			nativeOps++;
			super.redraw(x, y, width, height, all);
			return;
		}
		final Rectangle damage = new Rectangle(x, y, width, height);
		for (final int plane : new int[] { PLANE_BODY, PLANE_CHROME }) {
			for (final Rectangle r : planeRects(plane)) {
				final Rectangle part = r.intersection(damage);
				if (part.isEmpty()) {
					continue;
				}
				if ((frozenPlanes & plane) != 0) {
					pendingPlanes |= plane;
				} else {
					nativeOps++;
					super.redraw(part.x, part.y, part.width, part.height, all);
				}
			}
		}
	}

	/** Freezes the planes of {@code mask} (nested; per-plane depth). */
	void freezePlanes(final int mask) {
		for (int bit = 0; bit < planeDepth.length; bit++) {
			if ((mask & (1 << bit)) != 0 && planeDepth[bit]++ == 0) {
				frozenPlanes |= 1 << bit;
			}
		}
	}

	/** Thaws the planes of {@code mask}; a plane reaching depth 0 is invalidated once if owed. */
	void thawPlanes(final int mask) {
		int owed = 0;
		for (int bit = 0; bit < planeDepth.length; bit++) {
			if ((mask & (1 << bit)) != 0 && --planeDepth[bit] == 0) {
				frozenPlanes &= ~(1 << bit);
				owed |= pendingPlanes & (1 << bit);
				pendingPlanes &= ~(1 << bit);
			}
		}
		if ((mask & PLANE_SCROLLBARS) != 0 && (frozenPlanes & PLANE_SCROLLBARS) == 0 && scrollValuesObsolete
				&& !isDisposed()) {
			owed |= PLANE_BODY;
		}
		invalidatePlanes(owed & (PLANE_BODY | PLANE_CHROME));
	}

	/** Starts a bulk body operation: body paints are merged; headers and scroll bars stay live. */
	private void deferBody() {
		freezePlanes(PLANE_BODY);
	}

	/** Ends a bulk body operation: one body invalidation for all merged damage. */
	private void resumeBody() {
		thawPlanes(PLANE_BODY);
	}

	private void invalidatePlanes(final int mask) {
		if (mask == 0 || isDisposed()) {
			return;
		}
		if (viewportHidden()) {
			markHiddenDirty();
			return;
		}
		if (mask == (PLANE_BODY | PLANE_CHROME)) {
			nativeOps++;
			super.redraw();
			return;
		}
		for (final int plane : new int[] { PLANE_BODY, PLANE_CHROME }) {
			if ((mask & plane) != 0) {
				for (final Rectangle r : planeRects(plane)) {
					if (!r.isEmpty()) {
						nativeOps++;
						super.redraw(r.x, r.y, r.width, r.height, false);
					}
				}
			}
		}
	}

	/** Client rectangles of a plane: body between header and footer; chrome = header + footer. */
	private Rectangle[] planeRects(final int plane) {
		final Rectangle client = getClientArea();
		final int header = columnHeadersVisible ? headerHeight() : 0;
		final int footer = columnFootersVisible ? footerHeight() : 0;
		if (plane == PLANE_BODY) {
			return new Rectangle[] { GridViewportDamage.scrollDamage(client, header, footer, false) };
		}
		return new Rectangle[] { new Rectangle(client.x, client.y, client.width, Math.min(header, client.height)),
				new Rectangle(client.x, Math.max(client.y, client.y + client.height - footer), client.width,
						Math.min(footer, client.height)) };
	}

	/**
	 * Native scroll bar listener: a thumb drag ({@code SWT.DRAG}) moves the scroll bar at once
	 * and paints the body at most once per frame; any other scroll is handled immediately.
	 */
	private void onScrollBarEvent(final boolean horizontal, final int detail) {
		if (detail != SWT.DRAG) {
			onScrollSelection(horizontal);
			return;
		}
		topIndex = -1;
		bottomIndex = -1;
		if (horizontal) {
			invalidateVisibleColumnCache();
		}
		dragFrameHorizontal |= horizontal;
		dragFrameVertical |= !horizontal;
		if (!dragFrameScheduled) {
			dragFrameScheduled = true;
			getDisplay().timerExec(DRAG_FRAME_MS, dragFrame);
		}
	}

	private void onScrollSelection(final boolean horizontal) {
		final int oldTop = paintedTopIndex;
		topIndex = -1;
		bottomIndex = -1;
		if (horizontal) {
			invalidateVisibleColumnCache();
		}
		fireViewportChanged();
		final Rectangle clientArea = getClientArea();
		final Rectangle damage = GridViewportDamage.scrollDamage(
				clientArea,
				columnHeadersVisible ? headerHeight() : 0,
				columnFootersVisible ? footerHeight() : 0,
				horizontal);
		final boolean damaged = damage.width > 0 && damage.height > 0;
		// the pixels move before the hover is refreshed: a scroll under the pointer changes the hovered
		// row, that change invalidates the client area, and a body with a paint pending cannot be moved
		// (bodyPaintedBeforeMove)
		final boolean moved = damaged && (horizontal ? blitBodyHorizontally(damage) : blitBody(oldTop, damage));
		refreshHoverState();
		if (damaged && !moved) {
			redraw(damage.x, damage.y, damage.width, damage.height, false);
		}
	}

	/**
	 * Paints what is pending before the body's pixels move. {@code scroll} paints it too, but with the
	 * rows of the new position, and then moves those pixels once more: the window showed its rows one
	 * step too far until the next full paint (a scroll while the pointer is over the Grid, whose hover
	 * change invalidates the client area; any redraw requested before a scroll in the same event).
	 *
	 * @return {@code true} if that paint reached the body: the body no longer shows the old position
	 *         everywhere, so it cannot be moved and the caller repaints it
	 */
	private boolean bodyPaintedBeforeMove() {
		final int paints = bodyPaintCount;
		update();
		return bodyPaintCount != paints;
	}

	/**
	 * Scrolls the body horizontally by copying the pixels that stay visible (optimization pass,
	 * frozen columns, nebula#696 and #165): the part right of the row header and of the frozen
	 * overlay moves by the change of the horizontal offset; the exposed strip and the header and
	 * footer rows (the column headers move too, their frozen part does not) are repainted. Under
	 * the conditions of {@link #blitBody(int, Rectangle)}, with pixel scrolling, the same frozen
	 * overlay before and after, and no focus outline on screen (the focused row's outline spans the
	 * visible width); otherwise the caller repaints the whole client area.
	 *
	 * @param area the client area (the horizontal scroll damage)
	 * @return whether the blit served the scroll
	 */
	private boolean blitBodyHorizontally(final Rectangle area) {
		// a blit moves pixels and the damage the platform holds: what was owed is asked for again
		wholeClientOwed = false;
		final int oldOffset = paintedHScroll;
		// the viewport mode only: stock's paint under a frozen column is not the same pixels moved
		// (GridScrollPaint_Test, original mode: 18,666 pixels differ after a blit to 200)
		if (viewport == null || !blitScroll || oldOffset < 0 || !isVisible() || columnScrolling || !blitSafe()
				|| isFocusControl() && focusItem != null) {
			return false;
		}
		final int newOffset = getHScrollSelectionInPixels();
		final FixedGridColumns fixed = getFixedGridColumns();
		final boolean overlay = fixed.hasColumns() && newOffset > fixed.offset();
		if (overlay != paintedOverlay) {
			return false;
		}
		final int dx = oldOffset - newOffset;
		final int header = columnHeadersVisible ? headerHeight() : 0;
		final int footer = columnFootersVisible ? footerHeight() : 0;
		final int left = (rowHeaderVisible ? rowHeaderWidth : 0) + (overlay ? getFixedColumnsWidth() : 0);
		final int width = area.width - left;
		final int top = area.y + header;
		final int height = area.height - header - footer;
		if (dx == 0 || width <= 0 || height <= 0 || Math.abs(dx) >= width) {
			return false;
		}
		// the classic tree column's dotted lines take their phase from the absolute pixel column
		if ((dx & 1) != 0 && hasDottedBranches()) {
			return false;
		}
		if (bodyPaintedBeforeMove()) {
			return false;
		}
		// each damaged part gets its own paint: the paint clip is the bounding box of what is
		// invalid, so the strip and the header rows painted together would repaint the whole body
		if (dx > 0) {
			scroll(left + dx, top, left, top, width - dx, height, false);
			redraw(left, top, dx, height, false);
		} else {
			scroll(left, top, left - dx, top, width + dx, height, false);
			redraw(area.x + area.width + dx, top, -dx, height, false);
		}
		update();
		// the first body rows also show the header's overflow (HEADER_OVERFLOW), painted by the header
		final int band = columnHeadersVisible ? Math.min(headerOverflowBelow(getExtraFill(), area.width), height) : 0;
		if (band > 0) {
			redraw(area.x, top, area.width, band, false);
			update();
		}
		if (header > 0) {
			redraw(area.x, area.y, area.width, header, false);
			update();
		}
		if (footer > 0) {
			redraw(area.x, area.y + area.height - footer, area.width, footer, false);
			update();
		}
		paintedHScroll = newOffset;
		hBlitScrollCount++;
		return true;
	}

	/**
	 * Scrolls the body by copying the pixels that stay visible and invalidating only the
	 * exposed strip. Only when the row index gives the pixels between two rows (every row the same
	 * height, or the viewport mode's row index: variable heights and trees, G5) and the painted rows depend on
	 * nothing but their absolute index (default renderers, no spans, pinned planes, insert mark,
	 * column drag, cell hover feedback or child controls such as open cell editors); otherwise
	 * the caller repaints the whole body.
	 */
	private boolean blitBody(final int oldTop, final Rectangle body) {
		// a blit moves pixels and the damage the platform holds: what was owed is asked for again
		wholeClientOwed = false;
		if (!blitScroll || oldTop < 0 || !isVisible() || !blitSafe()) {
			return false;
		}
		final int newTop = getTopIndex();
		// G5: the pixels between the two top rows, from the row index when rows differ in height or
		// hide (a tree): hidden rows add nothing, each visible row its height and line
		final int dy = rowsIndexed() ? viewport.offsetBetween(newTop, oldTop) : (oldTop - newTop) * (itemHeight + 1);
		if (dy == 0 || Math.abs(dy) >= body.height) {
			return false;
		}
		// the classic tree column's dotted branch lines take their phase from the absolute pixel
		// row (BranchRenderer): an odd move would shift the dots of every moved row
		if ((dy & 1) != 0 && hasDottedBranches()) {
			return false;
		}
		// the first body pixel rows also show the header's overflow (HEADER_OVERFLOW): a move down
		// carries them into the body, a move up covers them with row pixels; both are repainted
		final int band = columnHeadersVisible
				? Math.min(headerOverflowBelow(getExtraFill(), getClientArea().width), body.height) : 0;
		if (bodyPaintedBeforeMove()) {
			return false;
		}
		if (dy > 0) {
			scroll(body.x, body.y + dy, body.x, body.y, body.width, body.height - dy, false);
			// the scroll invalidates only the part of its source rectangle that it uncovers; when
			// the move is more than half the body the exposed strip reaches past the source
			redraw(body.x, body.y, body.width, Math.min(dy + band, body.height), false);
		} else {
			scroll(body.x, body.y, body.x, body.y - dy, body.width, body.height + dy, false);
			if (band > 0) {
				// its own paint: one damage rectangle spanning the band and the bottom strip would
				// repaint every row between them
				redraw(body.x, body.y, body.width, band, false);
				update();
			}
			redraw(body.x, body.y + body.height + dy, body.width, -dy, false);
		}
		// paint the exposed strip now, as the native list views do after scrolling their bits:
		// until then the strip would show erased or stale rows
		update();
		paintedTopIndex = newTop;
		blitScrollCount++;
		return true;
	}

	/**
	 * @return {@code true} for renderers that paint a row from its own item and bounds only (the
	 *         default ones and the native look's), so a row's pixels can be moved by a blit
	 */
	private static boolean blitSafeRenderer(final Object renderer, final Class<?> defaultClass) {
		return renderer.getClass() == defaultClass || renderer instanceof GridNativeCellRenderer
				|| renderer instanceof GridNativeLook.EmptyCell;
	}

	/** @return {@code true} if a visible tree column paints the classic dotted branch lines */
	private boolean hasDottedBranches() {
		for (final GridColumn column : displayOrderedColumns) {
			if (column.isVisible() && column.isTree() && column.getCellRenderer().getClass() == DefaultCellRenderer.class) {
				return true;
			}
		}
		return false;
	}

	private boolean blitSafe() {
		if ((!rowsIndexed() && (hasDifferingHeights || isTree)) || hasSpanning || pinnedTopRows + pinnedBottomRows > 0 || (stickyAncestorRows && isTree) || draggingColumn
				|| insertMarkItem != null || !hoveringDetail.isEmpty() || getChildren().length > 0
				|| !blitSafeRenderer(emptyCellRenderer, DefaultEmptyCellRenderer.class)
				|| (rowHeaderVisible && rowHeaderRenderer.getClass() != DefaultRowHeaderRenderer.class)) {
			return false;
		}
		for (final GridColumn column : displayOrderedColumns) {
			if (column.isVisible() && !blitSafeRenderer(column.getCellRenderer(), DefaultCellRenderer.class)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Returns the intersection of the given column and given item.
	 *
	 * @param column column
	 * @param item   item
	 * @return x,y of top left corner of the cell
	 */
	Point getOrigin(final GridColumn column, final GridItem item) {
		int x = 0;

		if (rowHeaderVisible) {
			x += rowHeaderWidth;
		}

		// Fixed columns are pinned to their unscrolled position so cell
		// editors and bounds queries align with the painted overlay.
		if (column == null || !column.isFixed()) {
			x -= getHScrollSelectionInPixels();
		}

		final GridColumnMetrics lanes = columnLanes();
		if (lanes != null) {
			// G6: the prefix sums give what the loop adds, O(1) after a change's O(c) rebuild
			x += lanes.originX(column, 0, false, 0);
		} else {
			for (final GridColumn colIter : displayOrderedColumns) {

				if (colIter == column) {
					break;
				}

				if (colIter.isVisible()) {
					// When laying out a fixed column, only sum widths of
					// preceding fixed columns; scrollable ones sit behind it.
					if (column != null && column.isFixed() && !colIter.isFixed()) {
						continue;
					}
					x += colIter.getWidth();
				}
			}
		}

		int y = 0;
		if (item != null) {
			if (columnHeadersVisible) {
				y += headerHeight();
			}

			int currIndex = getTopIndex();
			final int itemIndex = item.getRowIndex();

			if (itemIndex == -1) {
				SWT.error(SWT.ERROR_INVALID_ARGUMENT);
			}
			if (viewport != null && !usesSparseVirtualItems() && currIndex <= items.size()
					&& itemIndex <= items.size()) {
				y += viewport.offsetBetween(currIndex, itemIndex);
				currIndex = itemIndex;
			}

			while (currIndex != itemIndex) {
				if (currIndex < itemIndex) {
					final GridItem currItem = items.get(currIndex);
					if (currItem.isVisible()) {
						y += currItem.getHeight() + 1;
					}
					currIndex++;
				} else if (currIndex > itemIndex) {
					currIndex--;
					final GridItem currItem = items.get(currIndex);
					if (currItem.isVisible()) {
						y -= currItem.getHeight() + 1;
					}
				}
			}
		} else {
			if (column.getColumnGroup() != null) {
				y += groupHeaderHeight();
			}
		}

		if (item != null && stickyAncestorRows && isTree) {
			final int pinnedY = stickyAncestorTop(item.getRowIndex());
			if (pinnedY != Integer.MIN_VALUE) y = pinnedY;
		}
		return new Point(x, y);
	}

	/**
	 * Determines (which cell/if a cell) has been clicked (mouse down really) and
	 * notifies the appropriate renderer. Returns true when a cell has responded to
	 * this event in some way and prevents the event from triggering an action
	 * further down the chain (like a selection).
	 *
	 * @param item item clicked
	 * @param x    mouse x
	 * @param y    mouse y
	 * @return true if this event has been consumed.
	 */
	private boolean handleCellClick(final GridItem item, final int x, final int y) {

		// if(!isTree)
		// return false;

		final GridColumn col = getColumn(new Point(x, y));
		if (col == null) {
			return false;
		}

		col.getCellRenderer().setBounds(item.getBounds(col.index));
		return col.getCellRenderer().notify(IInternalWidget.LeftMouseButtonDown, new Point(x, y), item);

	}

	/**
	 * Sets the hovering variables (hoverItem,hoveringColumn) as well as hoverDetail
	 * by talking to the cell renderers. Triggers a redraw if necessary.
	 *
	 * @param x mouse x
	 * @param y mouse y
	 * @return true if a new section of the table is now being hovered
	 */
	private boolean handleCellHover(final int x, final int y) {

		String detail = "";

		boolean overText = false;

		final GridColumn col = getColumn(new Point(x, y));
		final GridItem item;
		// If the user select cells and drag, the mouse pointer could be out of the
		// grid's bounds
		if (x >= getClientArea().width - 1) {
			item = hoveringItem;
		} else if (x < getClientArea().x) {
			item = hoveringItem;
		} else {
			item = getItem(new Point(x, y));
		}

		GridColumnGroup hoverColGroup = null;
		GridColumn hoverColHeader = null;

		if (col != null) {
			if (item != null) {
				if (y < getClientArea().height - (columnFootersVisible ? footerHeight() : 0)) {
					col.getCellRenderer().setBounds(item.getBounds(col.index));

					if (col.getCellRenderer().notify(IInternalWidget.MouseMove, new Point(x, y), item)) {
						detail = col.getCellRenderer().getHoverDetail();
					}

					final Rectangle textBounds = col.getCellRenderer().getTextBounds(item, false);

					if (textBounds != null) {
						final Point p = new Point(x - col.getCellRenderer().getBounds().x,
								y - col.getCellRenderer().getBounds().y);
						overText = textBounds.contains(p);
					}
				}
			} else {
				if (y < headerHeight()) {
					if (columnGroups.length != 0 && y < groupHeaderHeight() && col.getColumnGroup() != null) {
						hoverColGroup = col.getColumnGroup();
						hoverColGroup.getHeaderRenderer().setBounds(hoverColGroup.getBounds());
						if (hoverColGroup.getHeaderRenderer().notify(IInternalWidget.MouseMove, new Point(x, y),
								hoverColGroup)) {
							detail = hoverColGroup.getHeaderRenderer().getHoverDetail();
						}

						final Rectangle textBounds = hoverColGroup.getHeaderRenderer().getTextBounds(hoverColGroup,
								false);

						if (textBounds != null) {
							final Point p = new Point(x - hoverColGroup.getHeaderRenderer().getBounds().x,
									y - hoverColGroup.getHeaderRenderer().getBounds().y);
							overText = textBounds.contains(p);
						}
					} else {
						// on col header
						hoverColHeader = col;

						col.getHeaderRenderer().setBounds(col.getBounds());
						if (col.getHeaderRenderer().notify(IInternalWidget.MouseMove, new Point(x, y), col)) {
							detail = col.getHeaderRenderer().getHoverDetail();
						}

						final Rectangle textBounds = col.getHeaderRenderer().getTextBounds(col, false);

						if (textBounds != null) {
							final Point p = new Point(x - col.getHeaderRenderer().getBounds().x,
									y - col.getHeaderRenderer().getBounds().y);
							overText = textBounds.contains(p);
						}
					}
				}
			}
		}

		boolean hoverChange = false;

		if (hoveringItem != item || !hoveringDetail.equals(detail) || hoveringColumn != col
				|| hoverColGroup != hoverColumnGroupHeader || hoverColHeader != hoveringColumnHeader) {
			hoveringItem = item;
			hoveringDetail = detail;
			hoveringColumn = col;
			hoveringColumnHeader = hoverColHeader;
			hoverColumnGroupHeader = hoverColGroup;

			final Rectangle clientArea = getClientArea();
			redraw(clientArea.x, clientArea.y, clientArea.width, clientArea.height, false);

			hoverChange = true;
		}

		// do inplace toolTip stuff
		if (hoverChange || hoveringOverText != overText) {
			hoveringOverText = overText;

			if (overText) {

				Rectangle cellBounds = null;
				Rectangle textBounds = null;
				Rectangle preferredTextBounds = null;

				if (hoveringItem != null && hoveringItem.getToolTipText(col.index) == null && // no inplace tooltips
				// when regular
				// tooltip
						!col.getWordWrap()) // dont show inplace tooltips for cells with wordwrap
				{
					cellBounds = col.getCellRenderer().getBounds();
					if (cellBounds.x + cellBounds.width > getSize().x) {
						cellBounds.width = getSize().x - cellBounds.x;
					}
					textBounds = col.getCellRenderer().getTextBounds(item, false);
					preferredTextBounds = col.getCellRenderer().getTextBounds(item, true);
				} else if (hoveringColumnHeader != null && hoveringColumnHeader.getHeaderTooltip() == null) // no
				// inplace
				// tooltips
				// when
				// regular
				// tooltip
				{
					cellBounds = hoveringColumnHeader.getHeaderRenderer().getBounds();
					if (cellBounds.x + cellBounds.width > getSize().x) {
						cellBounds.width = getSize().x - cellBounds.x;
					}
					textBounds = hoveringColumnHeader.getHeaderRenderer().getTextBounds(col, false);
					preferredTextBounds = hoveringColumnHeader.getHeaderRenderer().getTextBounds(col, true);
				} else if (hoverColumnGroupHeader != null) {
					cellBounds = hoverColumnGroupHeader.getHeaderRenderer().getBounds();
					if (cellBounds.x + cellBounds.width > getSize().x) {
						cellBounds.width = getSize().x - cellBounds.x;
					}
					textBounds = hoverColumnGroupHeader.getHeaderRenderer().getTextBounds(hoverColumnGroupHeader,
							false);
					preferredTextBounds = hoverColumnGroupHeader.getHeaderRenderer()
							.getTextBounds(hoverColumnGroupHeader, true);
				}

				// if we are truncated
				if (textBounds != null && textBounds.width < preferredTextBounds.width) {
					showToolTip(item, col, hoverColumnGroupHeader,
							new Point(cellBounds.x + textBounds.x, cellBounds.y + textBounds.y));
					// the following 2 lines are done here rather than in showToolTip to allow
					// that method to be overridden yet still capture the mouse.
					setCapture(true);
					inplaceTooltipCapture = true;
				}
			} else {
				hideToolTip();
			}
		}

		// do normal cell specific tooltip stuff
		if (hoverChange) {
			String newTip = null;
			if (hoveringItem != null && hoveringColumn != null) {
				// get cell specific tooltip
				newTip = hoveringItem.getToolTipText(hoveringColumn.index);
			} else if (hoveringColumn != null && hoveringColumnHeader != null) {
				// get column header specific tooltip
				newTip = hoveringColumn.getHeaderTooltip();
			}

			if (newTip == null) { // no cell or column header specific tooltip then use base Grid tooltip
				newTip = getToolTipText();
			}

			// Avoid unnecessarily resetting tooltip - this will cause the tooltip to jump
			// around
			if (newTip != null && !newTip.equals(displayedToolTipText)) {
				updateToolTipText(newTip);
			} else if (newTip == null && displayedToolTipText != null) {
				updateToolTipText(null);
			}
			displayedToolTipText = newTip;
		}

		return hoverChange;
	}

	/**
	 * Sets the tooltip for the whole Grid to the given text. This method is made
	 * available for subclasses to override, when a subclass wants to display a
	 * different than the standard SWT/OS tooltip. Generally, those subclasses would
	 * override this event and use this tooltip text in their own tooltip or just
	 * override this method to prevent the SWT/OS tooltip from displaying.
	 *
	 * @param text the tooltip text to display
	 */
	protected void updateToolTipText(final String text) {
		super.setToolTipText(text);
	}

	/**
	 * Marks the scroll values obsolete so they will be recalculated.
	 */
	protected void setScrollValuesObsolete() {
		scrollValuesObsolete = true;
		redraw();
	}

	/**
	 * Inserts a new column into the table.
	 *
	 * @param column new column
	 * @param index  index to insert new column
	 * @return current number of columns
	 */
	int newColumn(final GridColumn column, final int index) {
		freezePlanes(PLANE_CHROME);
		try {
			return newColumnNow(column, index);
		} finally {
			thawPlanes(PLANE_CHROME);
		}
	}

	private int newColumnNow(final GridColumn column, final int index) {

		final int size = columns.size();
		if (index == -1) {
			column.index = size;
			columns.add(column);
			displayOrderedColumns.add(column);
			columnMetrics.invalidate();
		} else {
			column.index = index;
			columns.add(index, column);
			// stock renumbers up to the old size: the last column kept its old index (a duplicate
			// in getColumnOrder, its renderer reading the column before it; UPSTREAM_DEFECTS.tsv)
			final int renumbered = GridViewport.UPSTREAM_FIXES ? columns.size() : size;
			for (int i = index + 1; i < renumbered; i++) {
				columns.get(i).index = i;
			}
			displayOrderedColumns.add(index, column);
			columnMetrics.invalidate();

			dataVisualizer.addColumn(index);
			for (int i = 0; i < renumbered; i++) {
				columns.get(i).setColumnIndex(i);
			}
		}

		estimate(sizingGC -> {
			computeHeaderHeight(sizingGC);
			computeFooterHeight(sizingGC);
		});

		updatePrimaryCheckColumn();

		for (final GridItem item : materializedItems()) {
			item.columnAdded(index);
		}

		scrollValuesObsolete = true;
		redraw();
		clearDisplayOrderedCache();
		return size - 1;
	}

	/**
	 * Removes the given column from the table.
	 *
	 * @param column column to remove
	 */
	void removeColumn(final GridColumn column) {
		freezePlanes(PLANE_CHROME);
		try {
			removeColumnNow(column);
		} finally {
			thawPlanes(PLANE_CHROME);
		}
	}

	private void removeColumnNow(final GridColumn column) {
		boolean selectionModified = false;

		final int index = column.index;

		if (cellSelectionEnabled && selectedCells instanceof GridCellSelectionLanes) {
			// the same cells go and move, without a point per cell
			selectionModified = ((GridCellSelectionLanes) selectedCells).columnRemoved(index);
		} else if (cellSelectionEnabled) {
			final Vector<Point> removeSelectedCells = new Vector<>();

			for (final Point cell : selectedCells) {
				if (cell.x == index) {
					removeSelectedCells.add(cell);
				}
			}

			if (removeSelectedCells.size() > 0) {
				selectedCells.removeAll(removeSelectedCells);
				selectionModified = true;
			}

			for (final Point cell : selectedCells) {
				if (cell.x >= index) {
					cell.x--;
					selectionModified = true;
				}
			}
			if (selectedCells instanceof GridCellSelectionList) {
				((GridCellSelectionList) selectedCells).reindex();
			}
		}

		columns.remove(column);
		final int size = columns.size();
		for (int i = index; i < size; i++) {
			columns.get(i).index = i;
		}
		displayOrderedColumns.remove(column);
		columnMetrics.invalidate();
		dataVisualizer.clearColumn(index);

		if (focusColumn == column) {
			focusColumn = null;
		}

		updatePrimaryCheckColumn();

		scrollValuesObsolete = true;

		// the removed column may have had the tallest header or footer (stock keeps its height)
		if (!disposing) {
			headerContentChanged();
			footerContentChanged();
		}

		redraw();

		int i = 0;
		for (final GridColumn col : columns) {
			col.setColumnIndex(i);
			i++;
		}

		if (selectionModified && !disposing) {
			updateColumnSelection();
		}
		clearDisplayOrderedCache();
	}

	/**
	 * @return {@code true} when the viewport answers the row geometry: the item list holds every row
	 *         (it is not the sparse list of a flat virtual Grid) and rows can be hidden or differ in
	 *         height
	 */
	boolean rowsIndexed() {
		return viewport != null && !usesSparseVirtualItems() && (isTree || hasDifferingHeights);
	}

	/**
	 * Manages the setting of the checkbox column when the SWT.CHECK style was given
	 * to the table. This method will ensure that the first column of the table
	 * always has a checkbox when SWT.CHECK is given to the table.
	 */
	private boolean usesSparseVirtualItems() {
		return items instanceof GridVirtualItemList && !isTree;
	}

	private GridVirtualItemList sparseVirtualItems() {
		return (GridVirtualItemList) items;
	}

	/**
	 * @return whether the selection can be kept by row: a flat virtual Grid without a row view
	 *         (its rows are the logical rows of the sparse list)
	 */
	boolean rowSelectionLanes() {
		return usesSparseVirtualItems() && rowView == null;
	}

	/* the selection while it is kept by row, else null (it may turn into an item list here) */
	private GridRowSelection rowLanes() {
		return selectedItems instanceof GridRowSelection && ((GridRowSelection) selectedItems).lanes()
				? (GridRowSelection) selectedItems
				: null;
	}

	/** @return the item of row {@code row} of the flat virtual Grid, made if it has none */
	GridItem sparseItem(final int row) {
		return items.get(row);
	}

	/** @return the item of row {@code row} of the flat virtual Grid, or null when it has none */
	GridItem sparseMaterialized(final int row) {
		return items instanceof GridVirtualItemList ? ((GridVirtualItemList) items).getMaterialized(row) : null;
	}

	/* the sparse row list moved its rows: a selection kept by row moves with them */
	void sparseRowInserted(final int row) {
		if (selectedItems instanceof GridRowSelection) {
			((GridRowSelection) selectedItems).rowInserted(row);
		}
	}

	void sparseRowRemoved(final int row) {
		if (selectedItems instanceof GridRowSelection) {
			((GridRowSelection) selectedItems).rowRemoved(row);
		}
	}

	void sparseRowsTruncated(final int count) {
		if (selectedItems instanceof GridRowSelection) {
			((GridRowSelection) selectedItems).rowsTruncated(count);
		}
	}

	/** Tests: checks the row selection's lane against its runs (a no-op for an item list). */
	void checkRowSelection() {
		if (selectedItems instanceof GridRowSelection) {
			((GridRowSelection) selectedItems).checkInvariants();
		}
	}

	/** Tests: checks the cell selection's blocks (and its snapshot's) against their lanes. */
	void checkCellSelection() {
		if (selectedCells instanceof GridCellSelectionLanes) {
			((GridCellSelectionLanes) selectedCells).checkInvariants();
			((GridCellSelectionLanes) selectedCellsBeforeRangeSelect).checkInvariants();
		}
	}

	/** Tests: the cell selection's blocks, or -1 when it is a point list. */
	int cellSelectionBlocks() {
		return selectedCells instanceof GridCellSelectionLanes ? ((GridCellSelectionLanes) selectedCells).blockCount()
				: -1;
	}

	void sparseRowsCleared() {
		if (selectedItems instanceof GridRowSelection) {
			((GridRowSelection) selectedItems).rowsCleared();
		}
	}

	private GridRowAddressedDataVisualizer rowAddressedDataVisualizer() {
		return dataVisualizer instanceof GridRowAddressedDataVisualizer
				? (GridRowAddressedDataVisualizer)dataVisualizer
				: null;
	}

	boolean usesRowAddressedDataVisualizer() {
		return rowAddressedDataVisualizer() != null;
	}

	private void insertDataRow(final int index) {
		GridRowAddressedDataVisualizer rows = rowAddressedDataVisualizer();
		if (rows != null) rows.insertRow(this, index);
	}

	private void removeDataRow(final int index) {
		GridRowAddressedDataVisualizer rows = rowAddressedDataVisualizer();
		if (rows != null) rows.removeRow(this, index);
	}

	private void truncateDataRows(final int count) {
		GridRowAddressedDataVisualizer rows = rowAddressedDataVisualizer();
		if (rows != null) rows.truncateRows(this, count);
	}

	private void clearDataRows() {
		GridRowAddressedDataVisualizer rows = rowAddressedDataVisualizer();
		if (rows != null) rows.clearRows(this);
	}

	GridItem materializeVirtualItem(final int index) {
		final GridItem item = new GridItem(this, SWT.NONE, index, true);
		if (residentPages.length > 0) {
			restoreResident(item, viewModelRow(index));
		}
		return item;
	}

	void initializeVirtualItemFacade(final GridItem item) {
		item.initializeHeight(itemHeight);
		item.setHasSetData(false);
	}

	int virtualMaterializedItemCount() {
		if (items instanceof GridRowTree) {
			return ((GridRowTree) items).materializedCount();
		}
		return items instanceof GridVirtualItemList
				? ((GridVirtualItemList) items).materializedCount()
				: items.size();
	}

	private Iterable<GridItem> materializedItems() {
		if (items instanceof GridRowTree && ((GridRowTree) items).hasUnread()) {
			return ((GridRowTree) items).materialized();
		}
		return items instanceof GridVirtualItemList
				? ((GridVirtualItemList) items).materializedSnapshot()
				: items;
	}

	/**
	 * @return whether {@link GridItem#setItemCount(int)} leaves the new children without items until
	 *         they are read (G4 step 2c): a virtual Grid in the viewport mode
	 */
	boolean sparseChildren() {
		return viewport != null && (getStyle() & SWT.VIRTUAL) != 0;
	}

	/*
	 * The row tree's callback for a row nobody has read: the child of its owner it is, now with an
	 * item (a facade on the row, no SetData yet)
	 */
	private GridItem materializeTreeRow(final int slot) {
		final GridRowTree tree = rowTree();
		final GridItem owner = tree.ownerOf(slot);
		return materializeChild(owner, owner.childList().indexOfSlot(slot, tree), slot);
	}

	/**
	 * Makes the item of a child nobody has read.
	 *
	 * @param owner its parent
	 * @param index its index in the parent
	 * @param slot  its row-tree slot
	 * @return the item
	 */
	GridItem materializeChild(final GridItem owner, final int index, final int slot) {
		final GridItem item = new GridItem(owner, slot, true);
		owner.childList().bind(index, item);
		rowTree().bind(slot, item);
		return item;
	}

	/**
	 * Appends children without items to an item ({@link GridItem#setItemCount(int)} of a virtual
	 * Grid in the viewport mode): rows of the row tree, nothing else, until they are read.
	 *
	 * @param owner the parent item
	 * @param count how many
	 */
	void appendVirtualChildren(final GridItem owner, final int count) {
		dropResidentPayloads();
		if (!isTree) {
			materializeVirtualTableForTree();
			isTree = true;
		}
		final GridRowTree tree = rowTree();
		final int row = owner.lastDescendantRow() + 1;
		final int weight = owner.isVisible() && owner.isExpanded() ? itemHeight + 1 : 0;
		owner.appendChildSlots(tree.insertUnread(row, owner, count, weight));
		final GridRowAddressedDataVisualizer rows = rowAddressedDataVisualizer();
		if (rows != null) rows.insertRows(this, row, count);
		if (usesIndexedRowSpans()) rowSpanIndex.rowsChanged();
		if (weight > 0) {
			currentVisibleItems += count;
		}
		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
		redraw();
	}

	/**
	 * Removes children nobody has read (their parent shrinks or is disposed): no item, so no
	 * event; the rows, their data rows and their selected cells go. Such children have no
	 * descendants, so siblings next to each other have rows next to each other.
	 *
	 * @param list the parent's children
	 * @param from the first child to remove
	 * @param to   the child after the last to remove; [from, to) all have no item
	 */
	void removeVirtualRows(final GridChildList list, final int from, final int to) {
		dropResidentPayloads();
		final GridRowTree tree = rowTree();
		final int row = tree.rowOfSlotIndex(list.slot(from));
		final int count = to - from;
		int visibleRows = 0;
		for (int i = to - 1; i >= from; i--) {
			final int slot = list.slot(i);
			if (tree.weightOf(slot) > 0) {
				visibleRows++;
			}
			tree.removeUnread(slot);
		}
		if (usesIndexedRowSpans()) rowSpanIndex.rowsChanged();
		final GridRowAddressedDataVisualizer rows = rowAddressedDataVisualizer();
		if (rows != null) rows.removeRows(this, row, count);
		if (disposing) {
			return;
		}
		boolean deselected = false;
		for (int r = row; r < row + count; r++) {
			deselected |= deselectCellsOfRow(r);
		}
		if (deselected) {
			updateColumnSelection();
		}
		currentVisibleItems -= visibleRows;
		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
		redraw();
		// as removeItem: the scrollbars now (see 375327)
		scrollbarsAfterDelta();
	}

	/**
	 * Shows or hides a child nobody has read (its parent was expanded, collapsed, shown or hidden).
	 *
	 * @param slot    its row-tree slot
	 * @param visible whether it shows
	 */
	void setVirtualRowVisible(final int slot, final boolean visible) {
		final GridRowTree tree = rowTree();
		if ((tree.weightOf(slot) > 0) == visible) {
			return;
		}
		tree.reweighSlot(slot, visible ? itemHeight + 1 : 0);
		updateVisibleItems(visible ? 1 : -1);
	}

	/**
	 * Deselects the cells of a row without an item.
	 *
	 * @param row the row
	 * @return whether a cell was selected
	 */
	boolean deselectCellsOfRow(final int row) {
		if (selectedCells.isEmpty()) {
			return false;
		}
		boolean deselected = false;
		for (int column = 0; column < columns.size(); column++) {
			if (selectedCells.remove(new Point(column, row))) {
				deselected = true;
			}
		}
		return deselected;
	}

	/** @return the row of a row-tree slot */
	int rowOfSlot(final int slot) {
		return rowTree().rowOfSlotIndex(slot);
	}

	private void materializeVirtualTableForTree() {
		if (!(items instanceof GridVirtualItemList)) {
			return;
		}
		final GridVirtualItemList sparse = (GridVirtualItemList) items;
		if (selectedItems instanceof GridRowSelection) {
			// rows are no item positions in a tree: the selected rows become their items first
			((GridRowSelection) selectedItems).degrade();
		}
		sparse.materializeAll();
		rootItems.clear();
		for (int i = 0; i < sparse.size(); i++) {
			rootItems.add(sparse.get(i));
		}
		if (viewport != null) {
			// a virtual tree keeps its rows in the row tree, as a plain one: the sparse list moves
			// every later item on each insertion (O(n)), the row tree none (O(log n))
			final GridRowTree tree = new GridRowTree();
			for (final GridItem root : rootItems) {
				tree.add(root);
			}
			tree.setFacades(this::materializeTreeRow);
			items = tree;
			viewport.itemsReplaced(tree);
		}
	}

	private void disposeSparseVirtualItems() {
		final GridVirtualItemList sparse = sparseVirtualItems();
		for (final GridItem item : sparse.materializedSnapshot()) {
			item.disposeOnly();
		}
		sparse.clear();
		rowSpanIndex.clear();
		clearDataRows();
		rootItems.clear();
		selectedItems.clear();
		selectedCells.clear();
		selectedCellsBeforeRangeSelect.clear();
		focusItem = null;
		currentVisibleItems = 0;
		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
	}

	private void updatePrimaryCheckColumn() {
		if ((getStyle() & SWT.CHECK) == SWT.CHECK) {
			boolean firstCol = true;

			for (final GridColumn col : columns) {
				col.setTableCheck(firstCol);
				firstCol = false;
			}
		}
	}

	/*
	 * Whether the root items are the items themselves: a Grid without child items in the viewport
	 * mode keeps no second list of them (rootItems stays empty, N items do not cost N more slots and
	 * removing one is no linear search). The first child item copies the items into rootItems.
	 */
	private boolean rootsAreItems() {
		return !isTree && items instanceof GridRowTree;
	}

	/* the root items, in order */
	private List<GridItem> roots() {
		return rootsAreItems() ? items : rootItems;
	}

	void newRootItem(final GridItem item, final int index) {
		if (usesSparseVirtualItems() || rootsAreItems()) {
			return;
		}
		if (index == -1 || index >= rootItems.size()) {
			rootItems.add(item);
		} else {
			rootItems.add(index, item);
		}
	}

	void removeRootItem(final GridItem item) {
		if (usesSparseVirtualItems() || rootsAreItems()) {
			return;
		}
		rootItems.remove(item);
	}

	/**
	 * Creates the new item at the given index. Only called from GridItem
	 * constructor.
	 *
	 * @param item  new item
	 * @param index index to insert the item at
	 * @return the index where the item was insert
	 */
	int newItem(final GridItem item, int index, final boolean root) {
		int row = 0;
		dropResidentPayloads();

		if (!isTree && item.getParentItem() != null) {
			if (items instanceof GridVirtualItemList) {
				materializeVirtualTableForTree();
			} else if (rootsAreItems()) {
				// every item so far is a root: they become the tree's list of root items
				rootItems.addAll(items);
			}
			isTree = true;
		}

		// Have to convert indexes, this method needs a flat index, the method is called
		// with indexes
		// that are relative to the level
		if (root && index != -1) {
			if (usesSparseVirtualItems()) {
				if (index >= items.size()) {
					index = -1;
				}
			} else if (index >= roots().size()) {
				index = -1;
			} else {
				index = roots().get(index).getRowIndex();
			}
		} else if (!root) {
			// the rows of the right-most descendant and of a sibling, without making the item of a
			// child nobody has read (G4 step 2c); the same rows as stock's walk
			if (index == -1 || index >= item.getParentItem().childCount()) {
				index = item.getParentItem().lastDescendantRow() + 1;
			} else {
				index = item.getParentItem().childRowAt(index);
			}
		}

		if (items instanceof GridRowTree && !(items.isEmpty() && !userModifiedItemHeight)
				&& !(isRowHeaderVisible() && isAutoWidth())) {
			// the height the item gets below anyway, given before the row tree records the row's
			// extent: rows of one height then keep one extent (no weight and sum lanes, see
			// GridRowTree) instead of passing through the initial height 1 first
			item.initializeHeight(itemHeight);
		}

		if (index == -1) {
			items.add(item);
			row = items.size() - 1;
			insertDataRow(row);
		} else {
			items.add(index, item);
			row = index;
			insertDataRow(row);
			if (!(items instanceof GridVirtualItemList) && !(items instanceof GridRowTree)) {
				for (int i = index + 1; i < items.size(); i++) {
					items.get(i).increaseRow();
				}
			}
		}
		if (usesIndexedRowSpans()) rowSpanIndex.rowsChanged();

		if (GridViewport.ENABLED && !(items.size() == 1 && !userModifiedItemHeight)
				&& !(isRowHeaderVisible() && isAutoWidth())) {
			// nothing to measure: stock still opens a GC per item, a native device context that
			// dominated building a large tree (1,000,000 items: tens of seconds)
			item.initializeHeight(itemHeight);
		} else {
			estimate(sizingGC -> {
				if (items.size() == 1 && !userModifiedItemHeight) {
					itemHeight = computeItemHeight(item, sizingGC);
					// virtual problems here
					if ((getStyle() & SWT.VIRTUAL) != 0) {
						item.setHasSetData(false);
					}
				}

				item.initializeHeight(itemHeight);

				if (isRowHeaderVisible() && isAutoWidth()) {
					rowHeaderWidth = Math.max(rowHeaderWidth, //
							rowHeaderRenderer.computeSize(sizingGC, SWT.DEFAULT, SWT.DEFAULT, item).x);
				}
			});
		}

		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
		if (viewport != null) {
			viewport.inserted(item, row);
		}

		currentVisibleItems++;

		invalidateWholeClient();

		return row;
	}

	/**
	 * Removes the given item from the table. This method is only called from the
	 * item's dispose method.
	 *
	 * @param item item to remove
	 */
	void removeItem(final GridItem item) {
		dropResidentPayloads();

		final Point[] cells = getCells(item);
		boolean selectionModified = false;

		final int index = item.getRowIndex();
		// a row selection drops the row when the row goes (below): ask before
		final GridRowSelection lanes = rowLanes();
		final boolean laneSelected = lanes != null && lanes.contains(item);

		items.remove(item);
		if (viewport != null) {
			viewport.rowsChanged();
		}
		if (usesIndexedRowSpans()) rowSpanIndex.rowsChanged();

		if (usesRowAddressedDataVisualizer()) {
			rowSpanOwnerDisposed(item);
			removeDataRow(index);
		} else {
			dataVisualizer.clearRow(item);
		}

		if (disposing) {
			return;
		}

		if (!(items instanceof GridVirtualItemList) && !(items instanceof GridRowTree)) {
			for (int i = index; i < items.size(); i++) {
				items.get(i).decreaseRow();
			}
		}

		if (lanes != null ? laneSelected : selectedItems.remove(item)) {
			selectionModified = true;
		}

		for (final Point cell : cells) {
			if (selectedCells.remove(cell)) {
				selectionModified = true;
			}
		}

		if (focusItem == item) {
			focusItem = null;
		}

		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
		if (item.isVisible()) {
			currentVisibleItems--;
		}

		if (selectionModified && !disposing) {
			updateColumnSelection();
		}

		redraw();
		// Need to update the scrollbars see see 375327
		scrollbarsAfterDelta();
	}

	/**
	 * Creates the given column group at the given index. This method is only called
	 * from the {@code GridColumnGroup}'s constructor.
	 *
	 * @param group group to add.
	 */
	void newColumnGroup(final GridColumnGroup group) {
		final GridColumnGroup[] newColumnGroups = new GridColumnGroup[columnGroups.length + 1];
		System.arraycopy(columnGroups, 0, newColumnGroups, 0, columnGroups.length);
		newColumnGroups[newColumnGroups.length - 1] = group;
		columnGroups = newColumnGroups;

		// if we just added the first col group, then we need to up the row
		// height
		if (columnGroups.length == 1) {
			computeHeaderHeight();
		}

		scrollValuesObsolete = true;
		redraw();
	}

	/**
	 * Removes the given column group from the table. This method is only called
	 * from the {@code GridColumnGroup}'s dispose method.
	 *
	 * @param group group to remove.
	 */
	void removeColumnGroup(final GridColumnGroup group) {
		final GridColumnGroup[] newColumnGroups = new GridColumnGroup[columnGroups.length - 1];
		int newIndex = 0;
		for (final GridColumnGroup columnGroup : columnGroups) {
			if (columnGroup != group) {
				newColumnGroups[newIndex] = columnGroup;
				newIndex++;
			}
		}
		columnGroups = newColumnGroups;
		warnedFixedGroups.remove(group);

		if (columnGroups.length == 0) {
			computeHeaderHeight();
		}

		scrollValuesObsolete = true;
		redraw();
	}

	/**
	 * Updates the cached number of visible items by the given amount.
	 *
	 * @param amount amount to update cached total
	 */
	void updateVisibleItems(final int amount) {
		currentVisibleItems += amount;
	}

	/**
	 * Returns the current item in focus.
	 *
	 * @return item in focus or {@code null}.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public GridItem getFocusItem() {
		checkWidget();
		return focusItem;
	}

	/**
	 * Returns the current cell in focus. If cell selection is disabled, this method
	 * returns null.
	 *
	 * @return cell in focus or {@code null}. x represents the column and y the row
	 *         the cell is in
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public Point getFocusCell() {
		checkWidget();
		if (!cellSelectionEnabled) {
			return null;
		}

		int x = -1;
		int y = -1;

		if (focusColumn != null) {
			x = focusColumn.index;
		}

		if (focusItem != null) {
			y = focusItem.getRowIndex();
		}

		return new Point(x, y);
	}

	/**
	 * Sets the focused item to the given item.
	 *
	 * @param item item to focus.
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if item is
	 *                                      disposed</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setFocusItem(final GridItem item) {
		checkWidget();
		// TODO: check and make sure this item is valid for focus
		if (item == null || item.isDisposed() || item.getParent() != this) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		focusItem = item;
	}

	/**
	 * Sets the focused item to the given column. Column focus is only applicable
	 * when cell selection is enabled.
	 *
	 * @param column column to focus.
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if item is
	 *                                      disposed</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setFocusColumn(final GridColumn column) {
		checkWidget();
		// TODO: check and make sure this item is valid for focus
		if (column == null || column.isDisposed() || column.getParent() != this || !column.isVisible()) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}

		focusColumn = column;
		intendedFocusColumn = column;
	}

	/**
	 * Returns an array of the columns in their display order.
	 *
	 * @return columns in display order
	 */
	GridColumn[] getColumnsInOrder() {
		checkWidget();
		return displayOrderedColumns.toArray(new GridColumn[columns.size()]);
	}

	/**
	 * Returns true if the table is set to horizontally scroll column-by-column
	 * rather than pixel-by-pixel.
	 *
	 * @return true if the table is scrolled horizontally by column
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean getColumnScrolling() {
		checkWidget();
		return columnScrolling;
	}

	/**
	 * Sets the table scrolling method to either scroll column-by-column (true) or
	 * pixel-by-pixel (false).
	 *
	 * @param columnScrolling true to horizontally scroll by column, false to scroll
	 *                        by pixel
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setColumnScrolling(final boolean columnScrolling) {
		checkWidget();
		if (rowHeaderVisible && !columnScrolling) {
			return;
		}

		this.columnScrolling = columnScrolling;
		scrollValuesObsolete = true;
		redraw();
	}

	/**
	 * Returns the first visible column that is not spanned by any other column that
	 * is either the given column or any of the columns displaying to the left of
	 * the given column. If the given column and subsequent columns to the right are
	 * either not visible or spanned, this method will return null.
	 *
	 * @param item the grid item
	 * @param col  the grid column index
	 * @return the first visible unspanned column, or null if none exists
	 */
	GridColumn getVisibleColumn_DegradeLeft(final GridItem item, final GridColumn col) {
		int index = displayPosition(col);

		GridColumn prevCol = col;

		int i = 0;
		while (!prevCol.isVisible()) {
			i++;
			if (index - i < 0) {
				return null;
			}

			prevCol = displayOrderedColumns.get(index - i);
		}

		index = displayPosition(prevCol);

		for (int j = 0; j < index; j++) {
			final GridColumn tempCol = displayOrderedColumns.get(j);

			if (!tempCol.isVisible()) {
				continue;
			}

			if (item.getColumnSpan(tempCol.index) >= index - j) {
				prevCol = tempCol;
				break;
			}
		}

		return prevCol;
	}

	/**
	 * Returns the first visible column that is not spanned by any other column that
	 * is either the given column or any of the columns displaying to the right of
	 * the given column. If the given column and subsequent columns to the right are
	 * either not visible or spanned, this method will return null.
	 *
	 * @param item the grid item
	 * @param col  the grid column index
	 * @return the first visible unspanned column, or null if none exists
	 */
	GridColumn getVisibleColumn_DegradeRight(final GridItem item, final GridColumn col) {
		int index = displayPosition(col);

		int i = 0;
		GridColumn nextCol = col;
		while (!nextCol.isVisible()) {
			i++;
			if (index + i == displayOrderedColumns.size()) {
				return null;
			}

			nextCol = displayOrderedColumns.get(index + i);
		}

		index = displayPosition(nextCol);
		final int startIndex = index;

		while (index > 0) {

			index--;
			final GridColumn prevCol = displayOrderedColumns.get(index);

			if (item.getColumnSpan(prevCol.index) >= startIndex - index) {
				if (startIndex == displayOrderedColumns.size() - 1) {
					return null;
				} else {
					return getVisibleColumn_DegradeRight(item, displayOrderedColumns.get(startIndex + 1));
				}
			}

		}

		return nextCol;
	}

	/**
	 * Returns true if the cells are selectable in the reciever.
	 *
	 * @return cell selection enablement status.
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public boolean getCellSelectionEnabled() {
		checkWidget();
		return cellSelectionEnabled;
	}

	/**
	 * Sets whether cells are selectable in the receiver.
	 *
	 * @param cellSelection the cellSelection to set
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setCellSelectionEnabled(final boolean cellSelection) {
		checkWidget();
		if (!cellSelection) {
			selectedCells.clear();
			updateColumnSelection();
			redraw();
		} else {
			if ((getStyle() & SWT.SINGLE) == 0) {
				// To keep compatibility, one can selected multiple cells
				selectionType = GridSelectionType.MULTI;
			}
			selectedItems.clear();
			redraw();
		}

		cellSelectionEnabled = cellSelection;
	}

	/**
	 * @return <code>true</code> if cell selection is enabled
	 */
	public boolean isCellSelectionEnabled() {
		return cellSelectionEnabled;
	}

	/**
	 * Sets whether cells are selectable in the receiver by dragging the mouse
	 * cursor.
	 *
	 * @param cellDragSelection the cellDragSelection to set
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setCellDragSelectionEnabled(final boolean cellDragSelection) {
		checkWidget();
		cellDragSelectionEnabled = cellDragSelection;
	}

	/**
	 * @return <code>true</code> if cell drag selection is enabled
	 */
	public boolean isCellDragSelectionEnabled() {
		return cellDragSelectionEnabled;
	}

	/**
	 * Deselects the given cell in the receiver. If the given cell is already
	 * deselected it remains deselected. Invalid cells are ignored.
	 *
	 * @param cell cell to deselect.
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the cell is
	 *                                      null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void deselectCell(final Point cell) {
		checkWidget();

		if (cell == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		final int columnsBefore = selectedColumns.size();
		selectedCells.remove(cell);
		updateColumnSelection();
		redrawCell(cell, selectedColumns.size() != columnsBefore);
	}

	/**
	 * Deselects the given cells. Invalid cells are ignored.
	 *
	 * @param cells the cells to deselect.
	 *
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the set of
	 *                                      cells or any cell is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void deselectCells(final Point[] cells) {
		checkWidget();

		if (cells == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		for (final Point cell : cells) {
			if (cell == null) {
				SWT.error(SWT.ERROR_NULL_ARGUMENT);
			}
		}

		for (final Point cell : cells) {
			selectedCells.remove(cell);
		}

		updateColumnSelection();

		redraw();
	}

	/**
	 * Deselects all selected cells in the receiver.
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void deselectAllCells() {
		checkWidget();
		selectedCells.clear();
		updateColumnSelection();
		redraw();
	}

	/**
	 * Selects the given cell. Invalid cells are ignored.
	 *
	 * @param cell point whose x values is a column index and y value is an item
	 *             index
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the item is
	 *                                      null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void selectCell(final Point cell) {
		checkWidget();

		if (!cellSelectionEnabled) {
			return;
		}

		if (cell == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		final int columnsBefore = selectedColumns.size();
		addToCellSelection(cell);
		updateColumnSelection();
		redrawCell(cell, selectedColumns.size() != columnsBefore);
	}

	/**
	 * Selects the given cells. Invalid cells are ignored.
	 *
	 * @param cells an arry of points whose x value is a column index and y value is
	 *              an item index
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the set of
	 *                                      cells or an individual cell is null</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void selectCells(final Point[] cells) {
		checkWidget();

		if (!cellSelectionEnabled) {
			return;
		}

		if (cells == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		for (final Point cell : cells) {
			if (cell == null) {
				SWT.error(SWT.ERROR_NULL_ARGUMENT);
			}
		}

		for (final Point cell : cells) {
			addToCellSelection(cell);
		}

		updateColumnSelection();
		redraw();
	}

	/**
	 * Selects all cells in the receiver.
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void selectAllCells() {
		checkWidget();
		selectAllCellsInternal();
	}

	/**
	 * Selects all cells in the receiver.
	 *
	 * @return An Event object
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	private Event selectAllCellsInternal() {
		if (!cellSelectionEnabled) {
			return selectAllRowsInternal();
		}

		if (columns.size() == 0) {
			return null;
		}

		if (items.size() == 0) {
			return null;
		}

		int index = 0;
		GridColumn column = displayOrderedColumns.get(index);

		while (!column.isVisible()) {
			index++;

			if (index >= columns.size()) {
				return null;
			}

			column = displayOrderedColumns.get(index);
		}

		final GridColumn oldFocusColumn = focusColumn;
		final GridItem oldFocusItem = focusItem;

		focusColumn = column;
		focusItem = items.get(0);

		final GridItem lastItem = getPreviousVisibleItem(null);
		final GridColumn lastCol = getVisibleColumn_DegradeLeft(lastItem,
				displayOrderedColumns.get(displayOrderedColumns.size() - 1));

		final Event event = updateCellSelection(new Point(lastCol.index, lastItem.getRowIndex()), SWT.MOD2, true,
				false);

		focusColumn = oldFocusColumn;
		focusItem = oldFocusItem;

		updateColumnSelection();

		redraw();
		return event;
	}

	/**
	 * Selects rows in the receiver.
	 *
	 * @return An Event object
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	private Event selectAllRowsInternal() {
		if (cellSelectionEnabled) {
			return selectAllCellsInternal();
		}

		if (GridSelectionType.MULTI != selectionType) {
			return null;
		}

		if (items.size() == 0) {
			return null;
		}

		deselectAll();

		final GridItem oldFocusItem = focusItem;

		final GridItem firstItem = getItem(getTopIndex());
		final GridItem lastItem = getPreviousVisibleItem(null);

		setFocusItem(firstItem);
		updateSelection(firstItem, SWT.NONE);

		final Event event = updateSelection(lastItem, SWT.MOD2);

		setFocusItem(oldFocusItem);

		redraw();
		return event;
	}

	/**
	 * Selects all cells in the given column in the receiver.
	 *
	 * @param col the column to select
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void selectColumn(final int col) {
		checkWidget();
		final GridColumn column = getColumn(col);
		if (columnCells(new GridColumn[] { column })) {
			return;
		}
		final Vector<Point> cells = new Vector<>();
		getCells(column, cells);
		selectCells(cells.toArray(new Point[0]));
	}

	/*
	 * selectCells of the cells of the given columns, column by column (getCells(column) without
	 * spans: every row), without items or points while the cells are kept as blocks; false
	 * (nothing done) otherwise
	 */
	private boolean columnCells(final GridColumn[] cols) {
		final GridCellSelectionLanes cells = cellBlocks();
		if (cells == null) {
			return false;
		}
		if (!cellSelectionEnabled) {
			return true;
		}
		for (final GridColumn column : cols) {
			if (items.size() > 0) {
				addCellBlock(cells, 0, items.size() - 1, new int[] { column.index });
			}
		}
		updateColumnSelection();
		redraw();
		return true;
	}

	/**
	 * Selects all cells in the given column group in the receiver.
	 *
	 * @param colGroup the column group
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void selectColumnGroup(final int colGroup) {
		selectColumnGroup(getColumnGroup(colGroup));
	}

	/**
	 * Selects all cells in the given column group in the receiver.
	 *
	 * @param colGroup the column group
	 *
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void selectColumnGroup(final GridColumnGroup colGroup) {
		checkWidget();
		if (columnCells(colGroup.getColumns())) {
			return;
		}
		final Vector<Point> cells = new Vector<>();
		getCells(colGroup, cells);
		selectCells(cells.toArray(new Point[0]));
	}

	/**
	 * Selects the selection to the given cell. The existing selection is cleared
	 * before selecting the given cell.
	 *
	 * @param cell point whose x values is a column index and y value is an item
	 *             index
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the item is
	 *                                      null</li>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if the cell
	 *                                      is invalid</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setCellSelection(final Point cell) {
		checkWidget();

		if (!cellSelectionEnabled) {
			return;
		}

		if (cell == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		if (!isValidCell(cell)) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}

		selectedCells.clear();
		addToCellSelection(cell);
		updateColumnSelection();
		redraw();
	}

	/**
	 * Selects the selection to the given set of cell. The existing selection is
	 * cleared before selecting the given cells.
	 *
	 * @param cells point array whose x values is a column index and y value is an
	 *              item index
	 * @throws IllegalArgumentException
	 *                                      <ul>
	 *                                      <li>ERROR_NULL_ARGUMENT - if the cell
	 *                                      array or an individual cell is null</li>
	 *                                      <li>ERROR_INVALID_ARGUMENT - if the a
	 *                                      cell is invalid</li>
	 *                                      </ul>
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public void setCellSelection(final Point[] cells) {
		checkWidget();

		if (!cellSelectionEnabled) {
			return;
		}

		if (cells == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}

		for (final Point cell : cells) {
			if (cell == null) {
				SWT.error(SWT.ERROR_NULL_ARGUMENT);
			}

			if (!isValidCell(cell)) {
				SWT.error(SWT.ERROR_INVALID_ARGUMENT);
			}
		}

		selectedCells.clear();
		for (final Point cell : cells) {
			addToCellSelection(cell);
		}

		updateColumnSelection();
		redraw();
	}

	/**
	 * Returns an array of cells that are currently selected in the receiver. The
	 * order of the items is unspecified. An empty array indicates that no items are
	 * selected.
	 * <p>
	 * Note: This is not the actual structure used by the receiver to maintain its
	 * selection, so modifying the array will not affect the receiver.
	 * </p>
	 *
	 * @return an array representing the cell selection
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public Point[] getCellSelection() {
		checkWidget();
		return selectedCells.toArray(new Point[selectedCells.size()]);
	}

	GridColumn getFocusColumn() {
		return focusColumn;
	}

	void updateColumnFocus() {
		if (!focusColumn.isVisible()) {
			final int index = displayPosition(focusColumn);
			if (index > 0) {
				GridColumn prev = displayOrderedColumns.get(index - 1);
				prev = getVisibleColumn_DegradeLeft(focusItem, prev);
				if (prev == null) {
					prev = getVisibleColumn_DegradeRight(focusItem, focusColumn);
				}
				focusColumn = prev;
			} else {
				focusColumn = getVisibleColumn_DegradeRight(focusItem, focusColumn);
			}
		}
	}

	private void getCells(final GridColumn col, final Vector<Point> cells) {

		final int colIndex = col.index;

		int columnAtPosition = 0;
		for (final GridColumn nextCol : displayOrderedColumns) {
			if (!nextCol.isVisible()) {
				continue;
			}

			if (nextCol == col) {
				break;
			}

			columnAtPosition++;
		}

		GridItem item = null;
		if (getItemCount() > 0) {
			item = getItem(0);
		}

		while (item != null) {
			// is cell spanned
			final int position = -1;
			boolean spanned = false;
			for (final GridColumn nextCol : displayOrderedColumns) {
				if (!nextCol.isVisible()) {
					continue;
				}

				if (nextCol == col) {
					break;
				}

				final int span = item.getColumnSpan(nextCol.index);

				if (position + span >= columnAtPosition) {
					spanned = true;
					break;
				}
			}

			if (!spanned && item.getColumnSpan(colIndex) == 0) {
				cells.add(new Point(colIndex, item.getRowIndex()));
			}

			item = getNextVisibleItem(item);
		}
	}

	private void getCells(final GridColumnGroup colGroup, final Vector<Point> cells) {
		final GridColumn[] cols = colGroup.getColumns();
		for (final GridColumn col : cols) {
			getCells(col, cells);
		}
	}

	private void getCells(final GridItem item, final Vector<Point> cells) {
		final int itemIndex = item.getRowIndex();

		int span = 0;

		for (final GridColumn nextCol : displayOrderedColumns) {

			if (span > 0) {
				span--;
				continue;
			}

			if (!nextCol.isVisible()) {
				continue;
			}

			span = item.getColumnSpan(nextCol.index);

			cells.add(new Point(nextCol.index, itemIndex));
		}
	}

	private Point[] getCells(final GridItem item) {
		final Vector<Point> cells = new Vector<>();

		final int itemIndex = item.getRowIndex();

		int span = 0;

		for (final GridColumn nextCol : displayOrderedColumns) {

			if (span > 0) {
				span--;
				continue;
			}

			if (!nextCol.isVisible()) {
				continue;
			}

			span = item.getColumnSpan(nextCol.index);

			cells.add(new Point(nextCol.index, itemIndex));
		}
		return cells.toArray(new Point[] {});
	}

	private void getCells(final GridItem fromItem, final GridItem toItem, final Vector<Point> cells) {
		final boolean descending = fromItem.getRowIndex() < toItem.getRowIndex();

		GridItem iterItem = toItem;

		do {
			getCells(iterItem, cells);

			if (iterItem == fromItem) {
				break;
			}

			if (descending) {
				iterItem = getPreviousVisibleItem(iterItem);
			} else {
				iterItem = getNextVisibleItem(iterItem);
			}
		} while (true);
	}

	private int blend(final int v1, final int v2, final int ratio) {
		return (ratio * v1 + (100 - ratio) * v2) / 100;
	}

	private RGB blend(final RGB c1, final RGB c2, final int ratio) {
		final int r = blend(c1.red, c2.red, ratio);
		final int g = blend(c1.green, c2.green, ratio);
		final int b = blend(c1.blue, c2.blue, ratio);
		return new RGB(r, g, b);
	}

	/**
	 * Returns a point whose x and y values are the to and from column indexes of
	 * the new selection range inclusive of all spanned columns.
	 *
	 * @param fromItem   the starting grid item
	 * @param fromColumn the starting column
	 * @param toItem     the ending grid item
	 * @param toColumn   the ending column
	 * @return a point representing the selection range
	 */
	private Point getSelectionRange(GridItem fromItem, GridColumn fromColumn, GridItem toItem, GridColumn toColumn) {
		if (displayPosition(fromColumn) > displayPosition(toColumn)) {
			final GridColumn temp = fromColumn;
			fromColumn = toColumn;
			toColumn = temp;
		}

		if (fromItem.getRowIndex() > toItem.getRowIndex()) {
			final GridItem temp = fromItem;
			fromItem = toItem;
			toItem = temp;
		}

		boolean firstTime = true;
		GridItem iterItem = fromItem;

		final int fromIndex = fromColumn.index;
		final int toIndex = toColumn.index;

		do {
			if (!firstTime) {
				iterItem = getNextVisibleItem(iterItem);
			} else {
				firstTime = false;
			}

			final Point cols = getRowSelectionRange(iterItem, fromColumn, toColumn);

			// check and see if column spanning means that the range increased
			if (cols.x != fromIndex || cols.y != toIndex) {
				final GridColumn newFrom = getColumn(cols.x);
				final GridColumn newTo = getColumn(cols.y);

				// Unfortunately we have to start all over again from the top with the new range
				return getSelectionRange(fromItem, newFrom, toItem, newTo);
			}
		} while (iterItem != toItem);

		return new Point(fromColumn.index, toColumn.index);
	}

	/**
	 * Returns a point whose x and y value are the to and from column indexes of the
	 * new selection range inclusive of all spanned columns.
	 *
	 * @param item       the grid item
	 * @param fromColumn the starting column
	 * @param toColumn   the ending column
	 * @return a point representing the row selection range
	 */
	private Point getRowSelectionRange(final GridItem item, final GridColumn fromColumn, final GridColumn toColumn) {

		int newFrom = fromColumn.index;
		int newTo = toColumn.index;

		int span = 0;
		int spanningColIndex = -1;
		boolean spanningBeyondToCol = false;

		for (final GridColumn col : displayOrderedColumns) {

			if (!col.isVisible()) {
				if (span > 0) {
					span--;
				}
				continue;
			}

			if (span > 0) {
				if (col == fromColumn) {
					newFrom = spanningColIndex;
				} else if (col == toColumn && span > 1) {
					spanningBeyondToCol = true;
				}

				span--;

				if (spanningBeyondToCol && span == 0) {
					newTo = col.index;
					break;
				}
			} else {
				final int index = col.index;
				span = item.getColumnSpan(index);
				if (span > 0) {
					spanningColIndex = index;
				}

				if (col == toColumn && span > 0) {
					spanningBeyondToCol = true;
				}
			}

			if (col == toColumn && !spanningBeyondToCol) {
				break;
			}

		}

		return new Point(newFrom, newTo);
	}

	/**
	 * Returns the column which is spanning the given column for the given item or
	 * null if it is not being spanned.
	 *
	 * @param item   the grid item
	 * @param column the grid column
	 * @return the spanning column, or null if not spanned
	 */
	private GridColumn getSpanningColumn(final GridItem item, final GridColumn column) {
		int span = 0;
		GridColumn spanningCol = null;

		for (final GridColumn col : displayOrderedColumns) {

			if (col == column) {
				return spanningCol;
			}

			if (span > 0) {
				span--;
				if (span == 0) {
					spanningCol = null;
				}
			} else {
				span = item.getColumnSpan(col.index);

				if (span > 0) {
					spanningCol = col;
				}
			}
		}
		return spanningCol;
	}

	/**
	 * Returns true if the given cell's x and y values are valid column and item
	 * indexes respectively.
	 *
	 * @param cell the cell point to validate
	 * @return true if the cell is valid, false otherwise
	 */
	private boolean isValidCell(final Point cell) {
		if (cell.x < 0 || cell.x >= columns.size()) {
			return false;
		}

		if (cell.y < 0 || cell.y >= items.size()) {
			return false;
		}

		return true;
	}

	/**
	 * Shows the inplace tooltip for the given item and column. The location is the
	 * x and y origin of the text in the cell.
	 * <p>
	 * This method may be overriden to provide their own custom tooltips.
	 *
	 * @param item     the item currently hovered over or null.
	 * @param column   the column currently hovered over or null.
	 * @param group    the group currently hovered over or null.
	 * @param location the x,y origin of the text in the hovered object.
	 */
	protected void showToolTip(final GridItem item, final GridColumn column, final GridColumnGroup group,
			final Point location) {
		if (inplaceToolTip == null) {
			inplaceToolTip = new GridToolTip(this);
		}

		if (group != null) {
			inplaceToolTip.setFont(getFont());
			inplaceToolTip.setText(group.getText());
		} else if (item != null) {
			inplaceToolTip.setFont(item.getFont(column.index));
			inplaceToolTip.setText(item.getText(column.index));
		} else if (column != null) {
			inplaceToolTip.setFont(getFont());
			inplaceToolTip.setText(column.getText());
		}

		final Point p = getDisplay().map(this, null, location);

		inplaceToolTip.setLocation(p);

		inplaceToolTip.setVisible(true);
	}

	/**
	 * Hides the inplace tooltip.
	 * <p>
	 * This method must be overriden when showToolTip is overriden. Subclasses must
	 * call super when overriding this method.
	 */
	protected void hideToolTip() {
		if (inplaceToolTip != null) {
			inplaceToolTip.setVisible(false);
		}
		if (inplaceTooltipCapture) {
			setCapture(false);
			inplaceTooltipCapture = false;
		}
	}

	void recalculateRowHeaderHeight(final GridItem item, final int oldHeight, final int newHeight) {
		checkWidget();

		if (newHeight > itemHeight) {
			itemHeight = newHeight;

			userModifiedItemHeight = false;
			hasDifferingHeights = false;

			itemHeight = computeItemHeight(items.get(0));

			for (final GridItem item2 : items) {
				item2.setHeight(itemHeight);
			}

			setScrollValuesObsolete();
			redraw();
		}

	}

	void recalculateRowHeaderWidth(final GridItem item, final int oldWidth, final int newWidth) {
		if (!isAutoWidth()) {
			return;
		}

		if (newWidth > rowHeaderWidth) {
			rowHeaderWidth = newWidth;
		} else if (newWidth < rowHeaderWidth && oldWidth == rowHeaderWidth) {
			// if the changed width is smaller, and the previous width of that rows header
			// was equal
			// to the current row header width then its possible that we may need to make
			// the new
			// row header width smaller, but to do that we need to ask all the rows all over
			// again
			computeRowHeaderWidth(newWidth);
		}
		redraw();
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void setFont(final Font font) {
		dataVisualizer.setDefaultFont(font);
		defaultFont = font;
		super.setFont(font);
		if (GridViewport.UPSTREAM_FIXES) {
			// headers and footers without their own font measure with the Grid's
			for (final GridColumn column : columns) {
				column.forgetHeaderHeight();
				column.forgetFooterHeight();
			}
			headerContentChanged();
			footerContentChanged();
			// rows measured with the old font: measured again (stock keeps them, drawn clipped)
			if (!userModifiedItemHeight) {
				final int height = items.isEmpty()
						? estimateWithResult(sizingGC -> sizingGC.getFontMetrics().getHeight() + 2)
						: computeItemHeight(items.get(0));
				if (height != itemHeight) {
					if (hasDifferingHeights) {
						// rows sized one by one keep their heights; new rows take the new default
						itemHeight = height;
					} else {
						setItemHeight(height);
						userModifiedItemHeight = false;
					}
				}
			}
		}
	}

	/**
	 * Returns the row header width or 0 if row headers are not visible.
	 *
	 * @return the width of the row headers
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getItemHeaderWidth() {
		checkWidget();
		if (!rowHeaderVisible) {
			return 0;
		}
		return rowHeaderWidth;
	}

	/**
	 * Sets the row header width to the specified value. This automatically disables
	 * the auto width feature of the grid.
	 *
	 * @param width the width of the row header
	 * @see #getItemHeaderWidth()
	 * @see #setAutoWidth(boolean)
	 */
	public void setItemHeaderWidth(final int width) {
		checkWidget();
		rowHeaderWidth = width;
		setAutoWidth(false);
		redraw();
	}

	/**
	 * Sets the number of items contained in the receiver.
	 *
	 * @param count the number of items
	 *
	 * @exception org.eclipse.swt.SWTException
	 *                                         <ul>
	 *                                         <li>ERROR_WIDGET_DISPOSED - if the
	 *                                         receiver has been disposed</li>
	 *                                         <li>ERROR_THREAD_INVALID_ACCESS - if
	 *                                         not called from the thread that
	 *                                         created the receiver</li>
	 *                                         </ul>
	 */
	public void setItemCount(int count) {
		checkWidget();
		count = Math.max(0, count);

		if (usesSparseVirtualItems()) {
			final int logicalCount = count;
			dropResidentPayloads();
			deferBody();
			try {
				final GridVirtualItemList sparse = sparseVirtualItems();
				final int oldCount = sparse.size();
				final List<GridItem> removed = sparse.setLogicalSize(logicalCount);
				truncateDataRows(logicalCount);
				for (final GridItem removedItem : removed) {
					selectedItems.remove(removedItem);
					if (focusItem == removedItem) {
						focusItem = null;
					}
					if (usesIndexedRowSpans()) rowSpanIndex.remove(removedItem);
					removedItem.disposeOnly();
				}
				if (usesIndexedRowSpans() && oldCount != logicalCount) rowSpanIndex.rowsChanged();
				truncateCells(selectedCells, logicalCount);
				truncateCells(selectedCellsBeforeRangeSelect, logicalCount);
				currentVisibleItems = logicalCount;
				if (oldCount != logicalCount && !disposing) {
					updateColumnSelection();
				}
				scrollValuesObsolete = true;
				topIndex = -1;
				bottomIndex = -1;
				pendingPlanes |= PLANE_BODY;
			} finally {
				resumeBody();
			}
			return;
		}

		deferBody();
		pendingPlanes |= PLANE_BODY;
		try {
		if (count < items.size()) {
			selectedCells.clear();
			for (int i = items.size() - 1; i >= count; i--) {
				items.get(i).sendDisposeFirst();
				final GridItem removed = items.remove(i);
				// a tree Grid's rows are not all roots: detach the row from its own parent list
				if (!GridViewport.UPSTREAM_FIXES) {
					rootItems.remove(i);
				} else if (removed.getParentItem() == null) {
					if (!rootsAreItems()) {
						rootItems.remove(removed);
					}
				} else {
					removed.getParentItem().detachChild(removed);
				}
				selectedItems.remove(removed);
				if (removed.isVisible()) {
					currentVisibleItems--;
				}
				removed.disposeOnly();
			}
			if (!disposing) {
				updateColumnSelection();
			}
			scrollValuesObsolete = true;
			topIndex = -1;
			bottomIndex = -1;
		}
		while (count > items.size()) {
			new GridItem(this, SWT.NONE);
		}
		} finally {
			resumeBody();
		}
	}

	/**
	 * Installs a packed sort/filter view. Item index {@code i} then shows model row
	 * {@code permutation.modelRow(i)}; the item count becomes
	 * {@code permutation.getViewCount()}. {@code SWT.SetData} keeps reporting the item
	 * (view) index, so a data callback reads its row as
	 * {@code getRowPermutation().modelRow(event.index)}.
	 * <p>
	 * Only for flat {@code SWT.VIRTUAL} Grids. Passing {@code null} removes the view
	 * and shows all model rows of the previous permutation in model order.
	 * </p>
	 *
	 * @param permutation the view, or {@code null}
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_ARGUMENT - if the Grid is
	 *                                     not {@code SWT.VIRTUAL} or has child
	 *                                     items</li>
	 *                                     </ul>
	 * @exception org.eclipse.swt.SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the receiver
	 *                                     has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 * @see #refreshRowPermutation()
	 * @since 1.3
	 */
	public void setRowPermutation(final RowPermutation permutation) {
		checkWidget();
		if (!usesSparseVirtualItems()) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		final RowView previous = rowView;
		rowGrouping = null;
		if (permutation == null) {
			if (previous != null) {
				rowPermutation = null;
				rowView = null;
				rowPermutationVersion = -1;
				applyRowView(previous.getModelCount(), previous, true);
			}
			return;
		}
		rowPermutation = permutation;
		rowView = permutation;
		rowPermutationVersion = -1;
		applyRowView(permutation.getViewCount(), permutation, false);
	}

	/**
	 * Installs a packed grouping. The Grid then shows, per group, a header item followed by
	 * the group's rows when it is expanded; {@code getRowPermutation()} returns the grouping's
	 * source. In {@code SWT.SetData}, {@code getRowGrouping().isGroupHeader(event.index)}
	 * tells a header from a row, {@code groupOf} gives its group and {@code modelRow} the row.
	 * Passing {@code null} returns to the plain permutation view.
	 * <p>
	 * After {@link RowGrouping#setExpanded(int, boolean)} or a change of the source
	 * permutation, call {@link #refreshRowPermutation()}.
	 * </p>
	 *
	 * @param grouping the grouping, or {@code null}
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_ARGUMENT - if the Grid is
	 *                                     not {@code SWT.VIRTUAL} or has child
	 *                                     items</li>
	 *                                     </ul>
	 * @exception org.eclipse.swt.SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the receiver
	 *                                     has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 * @since 1.3
	 */
	public void setRowGrouping(final RowGrouping grouping) {
		checkWidget();
		if (!usesSparseVirtualItems()) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		if (grouping == null) {
			if (rowGrouping != null) {
				rowGrouping = null;
				rowView = rowPermutation;
				rowPermutationVersion = -1;
				applyRowView(rowPermutation.getViewCount(), rowPermutation, false);
			}
			return;
		}
		rowGrouping = grouping;
		rowPermutation = grouping.getSource();
		rowView = grouping;
		rowPermutationVersion = -1;
		applyRowView(grouping.getViewCount(), grouping, false);
	}

	/**
	 * @return the installed grouping, or {@code null}
	 * @exception org.eclipse.swt.SWTException
	 *                                         <ul>
	 *                                         <li>ERROR_WIDGET_DISPOSED - if the
	 *                                         receiver has been disposed</li>
	 *                                         <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                         called from the thread that created the
	 *                                         receiver</li>
	 *                                         </ul>
	 * @since 1.3
	 */
	public RowGrouping getRowGrouping() {
		checkWidget();
		return rowGrouping;
	}

	/**
	 * @return the installed sort/filter view, or {@code null}
	 * @exception org.eclipse.swt.SWTException
	 *                                         <ul>
	 *                                         <li>ERROR_WIDGET_DISPOSED - if the
	 *                                         receiver has been disposed</li>
	 *                                         <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                         called from the thread that created the
	 *                                         receiver</li>
	 *                                         </ul>
	 * @since 1.3
	 */
	public RowPermutation getRowPermutation() {
		checkWidget();
		return rowPermutation;
	}

	/**
	 * Applies the installed {@link RowPermutation} after it was sorted, filtered or
	 * resized. The item count becomes the view count; materialized items stay at their
	 * index and are cleared as {@link #clear(int, int, boolean)} does (row recycling);
	 * selection and focus follow their model rows, rows filtered out leave the selection.
	 * No event is sent. While the Grid is not visible, viewport notification is deferred
	 * to its next paint.
	 *
	 * @exception org.eclipse.swt.SWTException
	 *                                         <ul>
	 *                                         <li>ERROR_WIDGET_DISPOSED - if the
	 *                                         receiver has been disposed</li>
	 *                                         <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                         called from the thread that created the
	 *                                         receiver</li>
	 *                                         </ul>
	 * @since 1.3
	 */
	public void refreshRowPermutation() {
		checkWidget();
		if (rowView != null) {
			applyRowView(rowView.getViewCount(), rowView, false);
		}
	}

	/**
	 * @return model row whose packed check state {@code item} shows, or -1 when check state lives
	 *         in the data visualizer (no row view installed, or an item the view does not map)
	 */
	int packedCheckRow(final GridItem item) {
		if (rowView == null || !usesSparseVirtualItems()) {
			return -1;
		}
		return sparseVirtualItems().modelOfItemAt(item, item.getRowIndex());
	}

	/**
	 * @return 1 or 0 for the packed check state of {@code lane} at {@code column} of
	 *         {@code item}, or -1 when the data visualizer owns it
	 */
	int packedCheck(final GridItem item, final int column, final int lane) {
		final int row = packedCheckRow(item);
		if (row < 0) {
			return -1;
		}
		final RowStateLanes lanes = column < checkLanes.length ? checkLanes[column] : null;
		return lanes != null && lanes.get(lane, row) ? 1 : 0;
	}

	/**
	 * Stores packed check state; returns false when the data visualizer owns it.
	 */
	boolean setPackedCheck(final GridItem item, final int column, final int lane, final boolean value) {
		final int row = packedCheckRow(item);
		if (row < 0) {
			return false;
		}
		checkLanesOf(column).set(lane, row, value);
		return true;
	}

	private RowStateLanes checkLanesOf(final int column) {
		if (column >= checkLanes.length) {
			checkLanes = Arrays.copyOf(checkLanes, Math.max(column + 1, checkLanes.length * 2));
		}
		RowStateLanes lanes = checkLanes[column];
		if (lanes == null) {
			lanes = new RowStateLanes(3);
			lanes.setCount(rowView.getModelCount());
			checkLanes[column] = lanes;
		}
		return lanes;
	}

	/**
	 * Checks or unchecks a column for all model rows of the installed row view at once (bit
	 * ranges, no item is created), optionally only for rows that pass the filter or are pinned.
	 *
	 * @param column             column index
	 * @param checked            new state
	 * @param passingFilterOnly  {@code true} to touch only displayed rows of the permutation
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_ARGUMENT - if no row view is
	 *                                     installed</li>
	 *                                     </ul>
	 * @exception org.eclipse.swt.SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the receiver
	 *                                     has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 * @since 1.3
	 */
	public void setCheckedAll(final int column, final boolean checked, final boolean passingFilterOnly) {
		checkWidget();
		if (rowView == null || column < 0) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		final RowStateLanes lanes = checkLanesOf(column);
		final int rows = rowView.getModelCount();
		if (!passingFilterOnly || !rowPermutation.isFiltered()) {
			lanes.setRange(LANE_CHECKED, 0, rows, checked);
		} else {
			forEachDisplayedRun(rows, (from, to) -> lanes.setRange(LANE_CHECKED, from, to, checked));
		}
		redraw();
	}

	/**
	 * @param column            column index
	 * @param passingFilterOnly {@code true} to count only displayed rows of the permutation
	 * @return number of checked model rows in the column (bit counts, no item is created)
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_ARGUMENT - if no row view is
	 *                                     installed</li>
	 *                                     </ul>
	 * @exception org.eclipse.swt.SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the receiver
	 *                                     has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 * @since 1.3
	 */
	public int getCheckedCount(final int column, final boolean passingFilterOnly) {
		checkWidget();
		if (rowView == null || column < 0) {
			SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		}
		final RowStateLanes lanes = column < checkLanes.length ? checkLanes[column] : null;
		if (lanes == null) {
			return 0;
		}
		final int rows = rowView.getModelCount();
		if (!passingFilterOnly || !rowPermutation.isFiltered()) {
			return lanes.countRange(LANE_CHECKED, 0, rows);
		}
		final int[] count = new int[1];
		forEachDisplayedRun(rows, (from, to) -> count[0] += lanes.countRange(LANE_CHECKED, from, to));
		return count[0];
	}

	/** Visits maximal runs of displayed model rows, a 64-row word at a time. */
	private void forEachDisplayedRun(final int rows, final RunVisitor visitor) {
		final long[] words = rowPermutation.displayedBits(new long[(rows + 63) >>> 6]);
		int runStart = -1;
		for (int w = 0; w < words.length; w++) {
			final long word = words[w];
			if (word == -1L && runStart >= 0) {
				continue;
			}
			if (word == 0L && runStart < 0) {
				continue;
			}
			for (int b = 0; b < 64; b++) {
				final boolean on = (word & (1L << b)) != 0L;
				final int row = (w << 6) + b;
				if (on && runStart < 0) {
					runStart = row;
				} else if (!on && runStart >= 0) {
					visitor.run(runStart, row);
					runStart = -1;
				}
			}
		}
		if (runStart >= 0) {
			visitor.run(runStart, Math.min(rows, words.length << 6));
		}
	}

	@FunctionalInterface
	private interface RunVisitor {
		void run(int from, int to);
	}

	/**
	 * Runs a SetData callback for {@code item} and remembers it, so that paint-only setters of
	 * that item do not invalidate the Grid the paint is drawing.
	 */
	void fireSetData(final GridItem item, final Event event) {
		final GridItem outer = virtualDataItem;
		virtualDataItem = item;
		try {
			notifyListeners(SWT.SetData, event);
		} finally {
			virtualDataItem = outer;
		}
	}

	/**
	 * Redraw for a paint-only change (text, colour, check state) of {@code item}. Skipped while
	 * the change comes from the SetData callback that this paint fired for the same item: every
	 * item getter fires SetData before it returns, so the running paint already draws the new
	 * value and a second full paint would only repeat it (and flicker).
	 */
	void redrawForItemData(final GridItem item) {
		if (setDataRedrawGuard && painting && virtualDataItem == item) {
			return;
		}
		if (prefetching) {
			return;
		}
		if (!redrawRow(item)) {
			invalidateWholeClient();
		}
	}

	/* paints of one row's rectangle, and changes left to the next paint (package-private counters) */
	int rowDeltaPaints;
	int rowDeltaSkips;

	/**
	 * Rule 24 (delta-only views): O(n) rebuilds of a model-sized index made by a change path. The
	 * row tree and the cell selection apply every change as a delta, so this stays 0; the
	 * differential checks it after each script.
	 *
	 * @return the number of such rebuilds since the Grid was made
	 */
	int fullRebuildCount() {
		return viewport == null ? 0 : viewport.fullRebuilds();
	}

	/**
	 * Brief rule 24, viewport deltas: rebuilds of every column lane after the first build. A column
	 * resize, hide, show, move, fixed change or group expansion is a delta, so only a column added
	 * or removed counts here; the column sweep checks it stays 0.
	 *
	 * @return the number of such rebuilds since the Grid was made
	 */
	int fullReplanCount() {
		return columnMetrics.fullReplans();
	}

	/**
	 * One cell's selection changed (G7 and the optimization pass): in the viewport mode its row is
	 * repainted when it is on screen, nothing when it is not, and the column headers only when a
	 * column gained its first or lost its last selected cell (their selected look); stock repaints
	 * the whole Grid per ctrl+click.
	 *
	 * @param cell           the cell
	 * @param columnsChanged whether the set of columns with a selected cell changed
	 */
	private void redrawCell(final Point cell, final boolean columnsChanged) {
		if (cell.y < 0 || cell.y >= items.size() || usesSparseVirtualItems()
				|| !(selectedCells instanceof GridCellSelectionList || selectedCells instanceof GridCellSelectionLanes)) {
			redraw();
			return;
		}
		if (!redrawRow(items.get(cell.y))) {
			redraw();
			return;
		}
		if (columnsChanged && columnHeadersVisible) {
			redraw(0, 0, getClientArea().width, headerHeight(), false);
		}
	}

	/**
	 * One row's data changed (G7, one model with deltas): on screen, that row's rectangle is
	 * repainted; off screen or hidden, nothing is, since the painted rows and the scroll extents
	 * do not change. Only in the viewport mode with the window known, and when a row can paint
	 * nothing outside its rectangle (no spans, pinned planes or auto height) and no body paint is
	 * frozen. While an earlier delta (an added item) leaves the scroll values to the next paint,
	 * the window is not known without settling the native scroll bars, so the row is left to the
	 * whole-client invalidation that delta owes, as stock repaints it.
	 *
	 * @param item the item whose row changed
	 * @return whether the change was handled ({@code false}: the caller repaints the Grid)
	 */
	private boolean redrawRow(final GridItem item) {
		if (viewport != null && viewportHidden()) {
			// brief rule 24, hidden viewports: the row paints with the window when it is shown
			markHiddenDirty();
			return true;
		}
		if (!rowDeltaPossible(item) || autoHeight) {
			return false;
		}
		if (scrollValuesObsolete) {
			invalidateWholeClient();
			return true;
		}
		final int row = item.getRowIndex();
		if (row < 0) {
			return false;
		}
		// the window: cached by the last paint or scroll, else measured now (the row index, O(log n)) and
		// left uncached again, as stock leaves it for the next paint
		final boolean topCached = topIndex >= 0;
		final boolean bottomCached = bottomIndex >= 0;
		final int top = getTopIndex();
		final int bottom = getBottomIndex();
		if (!topCached) {
			topIndex = -1;
		}
		if (!bottomCached) {
			bottomIndex = -1;
		}
		if (row < top || row > bottom || !item.isVisible()) {
			rowDeltaSkips++;
			return true;
		}
		final Rectangle area = getClientArea();
		final int y = (columnHeadersVisible ? headerHeight() : 0) + viewport.offsetBetween(top, row);
		redraw(area.x, y, area.width, item.getHeight() + 1, false);
		rowDeltaPaints++;
		return true;
	}

	/* a row delta can be applied alone: the viewport mode's row index, no spans, pinned planes or frozen paint */
	private boolean rowDeltaPossible(final GridItem item) {
		return viewport != null && !usesSparseVirtualItems() && !hasSpanning && frozenPlanes == 0
				&& pinnedTopRows + pinnedBottomRows == 0 && !(stickyAncestorRows && isTree) && !item.isDisposed();
	}

	/**
	 * One row's height changed (G7). The scroll extents change wherever the row is, so the scroll
	 * bars are brought up to date at once (as the paint stock asks for would). If that moves what
	 * is on screen (top row, a scroll bar shown or hidden, the client area), the Grid repaints as
	 * stock; otherwise a row on screen repaints from its top down, and a row off screen or hidden
	 * repaints nothing. While an earlier delta (an added item) already leaves the scroll values to
	 * the next paint, the new extents join them there: the bottom row is measured again and the
	 * whole client repaints, as stock does, instead of settling the native scroll bars now.
	 *
	 * @param item the item whose height changed
	 * @return whether the change was handled ({@code false}: the caller repaints as stock)
	 */
	boolean rowExtentChanged(final GridItem item) {
		if (viewport != null && viewportHidden()) {
			// brief rule 24, hidden viewports: the extents are in the row index already; the scroll
			// values and the window settle in the paint that showing brings
			markHiddenDirty();
			scrollValuesObsolete = true;
			bottomIndex = -1;
			return true;
		}
		if (!rowDeltaPossible(item)) {
			return false;
		}
		final int row = item.getRowIndex();
		if (row < 0) {
			return false;
		}
		if (scrollValuesObsolete) {
			bottomIndex = -1;
			invalidateWholeClient();
			return true;
		}
		// what stock had cached stays cached; what it had not is measured again later, as stock does
		final boolean topCached = topIndex >= 0;
		final boolean bottomCached = bottomIndex >= 0;
		final int top = getTopIndex();
		final int bottom = getBottomIndex();
		final boolean onScreen = row >= top && row <= bottom && item.isVisible();
		final Rectangle before = getClientArea();
		final boolean vBefore = vScroll.getVisible(), hBefore = hScroll.getVisible();
		final int selectionBefore = vScroll.getSelection();
		updateScrollbars();
		scrollValuesObsolete = false;
		if (!topCached) {
			topIndex = -1;
		}
		if (!bottomCached || onScreen) {
			bottomIndex = -1;
		}
		if (vScroll.getVisible() != vBefore || hScroll.getVisible() != hBefore || !getClientArea().equals(before)
				|| vScroll.getSelection() != selectionBefore) {
			redraw();
			return true;
		}
		if (onScreen) {
			final int y = (columnHeadersVisible ? headerHeight() : 0) + viewport.offsetBetween(top, row);
			redraw(before.x, y, before.width, before.height - y, false);
			rowDeltaPaints++;
		} else {
			rowDeltaSkips++;
		}
		return true;
	}

	/**
	 * @return model row shown at view index {@code index} under the applied view, or -1 if
	 *         the view changed and was not refreshed yet
	 */
	int viewModelRow(final int index) {
		final RowView p = rowView;
		if (p == null) {
			return index;
		}
		if (p.getVersion() != rowPermutationVersion || index >= p.getViewCount()) {
			return -1;
		}
		return p.modelRow(index);
	}

	private void applyRowView(final int count, final RowView view, final boolean identity) {
		deferBody();
		try {
			applyRowViewNow(count, view, identity);
		} finally {
			resumeBody();
		}
	}

	/* drops the cells of the rows at and after rowCount */
	private static void truncateCells(final List<Point> cells, final int rowCount) {
		if (cells instanceof GridCellSelectionLanes) {
			((GridCellSelectionLanes) cells).rowsTruncated(rowCount);
		} else {
			cells.removeIf(cell -> cell.y >= rowCount);
		}
	}

	private void applyRowViewNow(final int count, final RowView view, final boolean identity) {
		final GridVirtualItemList sparse = sparseVirtualItems();
		final int[] selectedModels = selectedItems instanceof GridRowSelection
				&& ((GridRowSelection) selectedItems).keepsRows()
						? rowModels(((GridRowSelection) selectedItems).rowsInOrder(), sparse)
						: slotModels(selectedItems, sparse);
		final int focusModel = focusItem == null ? -1 : slotModel(focusItem, sparse);
		// cells kept as blocks had no row view: a row without an item is its model row, as for rows
		final boolean cellRows = selectedCells instanceof GridCellSelectionLanes
				&& ((GridCellSelectionLanes) selectedCells).keepsBlocks();
		final int[] cellModels = new int[selectedCells.size()];
		for (int i = 0; i < cellModels.length; i++) {
			final int row = selectedCells.get(i).y;
			final GridItem rowItem = sparse.getMaterialized(row);
			cellModels[i] = rowItem != null ? slotModel(rowItem, sparse) : cellRows ? row : -1;
		}
		final List<Point> cells = new ArrayList<>(selectedCells);
		selectedItems.clear();
		selectedCells.clear();
		selectedCellsBeforeRangeSelect.clear();
		focusItem = null;
		if (!identity) {
			rowPermutationVersion = view.getVersion();
		}
		for (final GridItem removed : sparse.setLogicalSize(count)) {
			removed.disposeOnly();
		}
		for (int slot = 0; slot < sparse.materializedCount(); slot++) {
			sparse.slotItem(slot).clear(false);
			sparse.setSlotModel(slot, viewModelRow(sparse.slotIndex(slot)));
		}
		// without a row view the selection keeps rows again; under one it is a list of items
		final GridRowSelection rowSelection = rowLanes();
		for (final int model : selectedModels) {
			final int v = viewOfModel(model, view, identity);
			if (v >= 0 && rowSelection != null) {
				rowSelection.selectRow(v);
			} else if (v >= 0 && !selectedItems.contains(items.get(v))) {
				selectedItems.add(items.get(v));
			}
		}
		for (int i = 0; i < cellModels.length; i++) {
			final int v = viewOfModel(cellModels[i], view, identity);
			if (v >= 0) {
				selectedCells.add(new Point(cells.get(i).x, v));
			}
		}
		final int focusView = viewOfModel(focusModel, view, identity);
		focusItem = focusView >= 0 ? items.get(focusView) : null;
		if (shiftSelectionAnchorItem != null && shiftSelectionAnchorItem.isDisposed()) {
			shiftSelectionAnchorItem = null;
		}
		if (hoveringItem != null && hoveringItem.isDisposed()) {
			hoveringItem = null;
		}
		currentVisibleItems = count;
		scrollValuesObsolete = true;
		topIndex = -1;
		bottomIndex = -1;
		for (final RowStateLanes lanes : checkLanes) {
			if (lanes != null) {
				lanes.setCount(view.getModelCount());
			}
		}
		dropResidentPayloads();
		if (!disposing) {
			updateColumnSelection();
		}
		redraw();
		if (isVisible()) {
			fireViewportChanged();
		} else {
			viewportEventPending = true;
		}
	}

	private static int viewOfModel(final int model, final RowView view, final boolean identity) {
		if (model < 0 || model >= view.getModelCount()) {
			return -1;
		}
		return identity ? model : view.viewIndex(model);
	}

	/*
	 * The model rows of rows a selection kept by row holds. It had no row view before this one, so a
	 * row without an item is its own model row; a row with an item answers what its slot knows, as
	 * the item list did (an inserted item's slot knows no model row, so it is not carried over).
	 */
	private static int[] rowModels(final int[] rows, final GridVirtualItemList sparse) {
		for (int i = 0; i < rows.length; i++) {
			final GridItem item = sparse.getMaterialized(rows[i]);
			if (item != null) {
				rows[i] = slotModel(item, sparse);
			}
		}
		return rows;
	}

	private static int[] slotModels(final List<GridItem> list, final GridVirtualItemList sparse) {
		final int[] models = new int[list.size()];
		for (int i = 0; i < models.length; i++) {
			models[i] = slotModel(list.get(i), sparse);
		}
		return models;
	}

	private static int slotModel(final GridItem item, final GridVirtualItemList sparse) {
		final int slot = sparse.slotOf(item);
		return slot < 0 ? -1 : sparse.slotModel(slot);
	}

	/**
	 * The child ID of a materialized GridItem. The same source-owned identity
	 * check used by editor and scroll visibility avoids materializing a virtual
	 * row during accessibility hit resolution. Return -1 for a foreign/stale
	 * facade, exactly as an unsuccessful original identity search did.
	 */
	int accessibleRowOf(final GridItem item) {
		final int row = item.getRowIndex();
		return isRowOf(item, row) ? row : -1;
	}

	/** The number of actual root items (unread virtual descendants are not roots). */
	int accessibleRootCount() {
		return isTree ? rootItems.size() : items.size();
	}

	/**
	 * Complete root enumeration requested by accessibility. A tree already owns
	 * the root list, so no descendant row is visited or materialized. This is
	 * O(number of roots), not O(number of all logical descendants).
	 */
	Object[] accessibleRootChildren() {
		final int count = accessibleRootCount();
		final Object[] children = new Object[count];
		for (int i = 0; i < count; i++) {
			children[i] = Integer.valueOf(isTree ? rootItems.get(i).getRowIndex() : i);
		}
		return children;
	}

	/**
	 * Return the original Grid row origin for a native accessibility item.
	 * Logical rows remain valid even when the widget has no columns, both
	 * before a column is added and after its last column is disposed.
	 * Preserve the original first-column coordinate when one is present.
	 */
	Point accessibleItemOrigin(final GridItem item) {
		return getOrigin(columns.isEmpty() ? null : columns.get(0), item);
	}

	/**
	 * Initialize accessibility.
	 */
	private void initAccessible() {
		final Accessible accessible = getAccessible();
		accessible.addAccessibleListener(new AccessibleAdapter() {
			@Override
			public void getDescription(final AccessibleEvent e) {
				final int childID = e.childID;
				if (childID >= 0 && childID < items.size()) {
					String descrption = "";
					for (int i = 0; i < columns.size(); i++) {
						if (i != 0) {
							descrption += columns.get(i).getText() + " : ";
							descrption += items.get(childID).getText(i) + " ";
						}
					}
					e.result = descrption;
				}
			}

			@Override
			public void getName(final AccessibleEvent e) {
				final int childID = e.childID;
				if (childID >= 0 && childID < items.size()) {
					// Name of the items
					e.result = items.get(childID).getText();
				} else if (childID >= items.size() && childID < items.size() + columns.size()) {
					// Name of the column headers
					e.result = columns.get(childID - items.size()).getText();
				} else if (childID >= items.size() + columns.size()
						&& childID < items.size() + columns.size() + columnGroups.length) {
					// Name of the column group headers
					e.result = columnGroups[childID - items.size() - columns.size()].getText();
				} else if (childID >= items.size() + columns.size() + columnGroups.length
						&& childID < items.size() + columns.size() + columnGroups.length + columnGroups.length) {
					// Name of the toggle button for column group headers
					e.result = ACC_TOGGLE_BUTTON_NAME;
				}
			}
		});

		accessible.addAccessibleControlListener(new AccessibleControlAdapter() {
			@Override
			public void getChildAtPoint(final AccessibleControlEvent e) {
				final Point location = toControl(e.x, e.y);
				e.childID = ACC.CHILDID_SELF;

				// The viewport and pinned ancestors both return the original item.
				// Resolve its stable row index directly, rather than walking every
				// row (and materializing cold SWT.VIRTUAL items) for each screen reader hit.
				final GridItem item = getItem(location);
				if (item != null) {
					final int row = accessibleRowOf(item);
					if (row >= 0) {
						e.childID = row;
						return;
					}
				} else {
					// Column Headers
					final GridColumn column = overColumnHeader(location.x, location.y);
					final int itemCount = getItemCount();
					if (column != null) {
						for (int i = 0; i < getColumns().length; i++) {
							if (column.equals(getColumn(i))) {
								e.childID = itemCount + i;
								return;
							}
						}
					} else {
						// Column Group headers
						final GridColumnGroup columnGroup = overColumnGroupHeader(location.x, location.y);
						if (columnGroup != null) {
							for (int i = 0; i < getColumnGroups().length; i++) {
								if (columnGroup.equals(getColumnGroup(i))) {
									final Rectangle toggle = ((DefaultColumnGroupHeaderRenderer) columnGroup
											.getHeaderRenderer()).getToggleBounds();
									if (toggle.contains(location.x, location.y)) {
										// Toggle button for column group
										// header
										e.childID = itemCount + getColumns().length + getColumnGroups().length + i;
									} else {
										// Column Group header
										e.childID = itemCount + getColumns().length + i;
									}
									return;
								}
							}
						}
					}
				}
			}

			@Override
			public void getChildCount(final AccessibleControlEvent e) {
				if (e.childID == ACC.CHILDID_SELF) {
					e.detail = accessibleRootCount();
				}
			}

			@Override
			public void getChildren(final AccessibleControlEvent e) {
				if (e.childID == ACC.CHILDID_SELF) {
					e.children = accessibleRootChildren();
				}
			}

			@Override
			public void getDefaultAction(final AccessibleControlEvent e) {
				final int childID = e.childID;
				if (childID >= 0 && childID < items.size()) {
					if (getItem(childID).hasChildren()) {
						// Action of tree items
						if (getItem(childID).isExpanded()) {
							e.result = ACC_ITEM_ACTION_COLLAPSE;
						} else {
							e.result = ACC_ITEM_ACTION_EXPAND;
						}
					} else {
						// action of default items
						e.result = ACC_ITEM_DEFAULT_ACTION;
					}
				} else if (childID >= items.size() && childID < items.size() + columns.size() + columnGroups.length) {
					// action of column and column group header
					e.result = ACC_COLUMN_DEFAULT_ACTION;
				} else if (childID >= items.size() + columns.size() + columnGroups.length
						&& childID < items.size() + columns.size() + columnGroups.length + columnGroups.length) {
					// action of toggle button of column group header
					e.result = SWT.getMessage("SWT_Press");
				}
			}

			@Override
			public void getLocation(final AccessibleControlEvent e) {
				// location of parent
				Rectangle location = getBounds();
				location.x = 0;
				location.y = 0;
				final int childID = e.childID;

				if (childID >= 0 && childID < items.size()) {
					// location of items
					final GridItem item = getItem(childID);
					if (item != null) {
						final Point p = accessibleItemOrigin(item);
						location.y = p.y;
						location.height = item.getHeight();
					}
				} else if (childID >= items.size() && childID < items.size() + columns.size()) {
					// location of columns headers
					final GridColumn column = getColumn(childID - items.size());
					if (column != null) {
						location.x = getColumnHeaderXPosition(column);
						if (column.getColumnGroup() == null) {
							location.y = 0;
						} else {
							location.y = groupHeaderHeight();
						}
						location.height = headerHeight();
						location.width = column.getWidth();
					}
				} else if (childID >= items.size() + columns.size()
						&& childID < items.size() + columns.size() + columnGroups.length) {
					// location of column group header
					final GridColumnGroup columnGroup = getColumnGroup(childID - items.size() - columns.size());
					if (columnGroup != null) {
						location.y = 0;
						location.height = groupHeaderHeight();
						location.x = getColumnHeaderXPosition(columnGroup.getFirstVisibleColumn());
						int width = 0;
						for (int i = 0; i < columnGroup.getColumns().length; i++) {
							if (columnGroup.getColumns()[i].isVisible()) {
								width += columnGroup.getColumns()[i].getWidth();
							}
						}
						location.width = width;
					}
				} else if (childID >= items.size() + columns.size() + columnGroups.length
						&& childID < items.size() + columns.size() + columnGroups.length + columnGroups.length) {
					// location of toggle button of column group header
					final GridColumnGroup columnGroup = getColumnGroup(
							childID - items.size() - columns.size() - columnGroups.length);
					location = ((DefaultColumnGroupHeaderRenderer) columnGroup.getHeaderRenderer()).getToggleBounds();
				}

				if (location != null) {
					final Point pt = toDisplay(location.x, location.y);
					e.x = pt.x;
					e.y = pt.y;
					e.width = location.width;
					e.height = location.height;
				}
			}

			@Override
			public void getRole(final AccessibleControlEvent e) {
				final int childID = e.childID;
				if (childID >= 0 && childID < items.size()) {
					// role of items
					if (isTree) {
						e.detail = ACC.ROLE_TREEITEM;
					} else {
						e.detail = ACC.ROLE_LISTITEM;
					}
				} else if (childID >= items.size() && childID < items.size() + columns.size() + columnGroups.length) {
					// role of columns headers and column group headers
					e.detail = ACC.ROLE_TABLECOLUMNHEADER;
				} else if (childID >= items.size() + columns.size() + columnGroups.length
						&& childID < items.size() + columns.size() + columnGroups.length + columnGroups.length) {
					// role of toggle button of column group headers
					e.detail = ACC.ROLE_PUSHBUTTON;
				} else if (childID == ACC.CHILDID_SELF) {
					// role of parent
					if (isTree) {
						e.detail = ACC.ROLE_TREE;
					} else {
						e.detail = ACC.ROLE_TABLE;
					}
				}
			}

			@Override
			public void getSelection(final AccessibleControlEvent e) {
				e.childID = ACC.CHILDID_NONE;
				final GridRowSelection lanes = rowLanes();
				if (selectedItems.size() == 1) {
					// Single selection
					e.childID = lanes != null ? lanes.rowAt(0) : selectedItems.get(0).getRowIndex();
				} else if (selectedItems.size() > 1) {
					// multiple selection
					e.childID = ACC.CHILDID_MULTIPLE;
					final int length = selectedItems.size();
					final Object[] children = new Object[length];
					// a row selection answers its rows without making an item per row
					final int[] rows = lanes != null ? lanes.rowsInOrder() : null;

					for (int i = 0; i < length; i++) {
						children[i] = Integer.valueOf(rows != null ? rows[i] : selectedItems.get(i).getRowIndex());
					}
					e.children = children;
				}
			}

			@Override
			public void getState(final AccessibleControlEvent e) {
				final int childID = e.childID;
				if (childID >= 0 && childID < items.size()) {
					// state of items
					e.detail = ACC.STATE_SELECTABLE;
					if (getDisplay().getActiveShell() == getParent().getShell()) {
						e.detail |= ACC.STATE_FOCUSABLE;
					}

					if (selectedItems.contains(getItem(childID))) {
						e.detail |= ACC.STATE_SELECTED;
						if (getDisplay().getActiveShell() == getParent().getShell()) {
							e.detail |= ACC.STATE_FOCUSED;
						}
					}

					if (getItem(childID).getChecked()) {
						e.detail |= ACC.STATE_CHECKED;
					}

					// only for tree type items
					if (getItem(childID).hasChildren()) {
						if (getItem(childID).isExpanded()) {
							e.detail |= ACC.STATE_EXPANDED;
						} else {
							e.detail |= ACC.STATE_COLLAPSED;
						}
					}

					if (!getItem(childID).isVisible()) {
						e.detail |= ACC.STATE_INVISIBLE;
					}
				} else if (childID >= items.size() && childID < items.size() + columns.size() + columnGroups.length) {
					// state of column headers and column group headers
					e.detail = ACC.STATE_READONLY;
				} else if (childID >= items.size() + columns.size() + columnGroups.length
						&& childID < items.size() + columns.size() + columnGroups.length + columnGroups.length) {
					// state of toggle button of column group headers
					if (getColumnGroup(childID - items.size() - columns.size() - columnGroups.length).getExpanded()) {
						e.detail = ACC.STATE_EXPANDED;
					} else {
						e.detail = ACC.STATE_COLLAPSED;
					}
				}
			}

			@Override
			public void getValue(final AccessibleControlEvent e) {
				final int childID = e.childID;
				if (childID >= 0 && childID < items.size()) {
					// value for tree items
					if (isTree) {
						e.result = "" + getItem(childID).getLevel();
					}
				}
			}
		});

		addListener(SWT.Selection, event -> {
			if (selectedItems.size() > 0) {
				final GridRowSelection lanes = rowLanes();
				accessible.setFocus(lanes != null ? lanes.rowAt(selectedItems.size() - 1)
						: selectedItems.get(selectedItems.size() - 1).getRowIndex());
			}
		});

		addTreeListener(new TreeListener() {
			@Override
			public void treeCollapsed(final TreeEvent e) {
				if (getFocusItem() != null) {
					accessible.setFocus(getFocusItem().getRowIndex());
				}
			}

			@Override
			public void treeExpanded(final TreeEvent e) {
				if (getFocusItem() != null) {
					accessible.setFocus(getFocusItem().getRowIndex());
				}
			}
		});
	}

	/**
	 * @return the disposing
	 */
	boolean isDisposing() {
		return disposing;
	}

	/**
	 * @param hasSpanning the hasSpanning to set
	 */
	void setHasSpanning(final boolean hasSpanning) {
		this.hasSpanning = hasSpanning;
	}

	/**
	 * Returns the receiver's tool tip text, or null if it has not been set.
	 *
	 * @return the receiver's tool tip text
	 *
	 * @exception SWTException
	 *                         <ul>
	 *                         <li>ERROR_WIDGET_DISPOSED - if the receiver has been
	 *                         disposed</li>
	 *                         <li>ERROR_THREAD_INVALID_ACCESS - if not called from
	 *                         the thread that created the receiver</li>
	 *                         </ul>
	 */
	@Override
	public String getToolTipText() {
		checkWidget();
		return toolTipText;
	}

	/**
	 * Sets the receiver's tool tip text to the argument, which may be null
	 * indicating that no tool tip text should be shown.
	 *
	 * @param string the new tool tip text (or null)
	 *
	 * @exception SWTException
	 *                         <ul>
	 *                         <li>ERROR_WIDGET_DISPOSED - if the receiver has been
	 *                         disposed</li>
	 *                         <li>ERROR_THREAD_INVALID_ACCESS - if not called from
	 *                         the thread that created the receiver</li>
	 *                         </ul>
	 */
	@Override
	public void setToolTipText(final String string) {
		checkWidget();
		toolTipText = string;
	}

	/**
	 * Updates the row height when the first image is set on an item.
	 *
	 * @param column the column the image is change
	 * @param item   item which images has just been set on.
	 */
	void imageSetOnItem(final int column, final GridItem item) {
		if (sizeOnEveryItemImageChange) {
			if (item == null || item.getImage(column) == null) {
				return;
			}

			int height = item.getImage(column).getBounds().height;
			// FIXME Needs better algorithm
			if (height + 20 > itemHeight) {
				height = computeItemHeight(item);
				setItemHeight(height);
			}
		} else {
			if (firstImageSet || userModifiedItemHeight) {
				return;
			}

			final int height = computeItemHeight(item);
			setItemHeight(height);

			firstImageSet = true;
		}
	}

	/**
	 * Determines if the mouse is hovering on the selection drag area and changes
	 * the pointer and sets field appropriately.
	 * <p>
	 * Note: The 'selection drag area' is that part of the selection, on which a
	 * drag event can be initiated. This is either the border of the selection (i.e.
	 * a cell border between a slected and a non-selected cell) or the complete
	 * selection (i.e. anywhere on a selected cell). What area serves as drag area
	 * is determined by {@link #setDragOnFullSelection(boolean)}.
	 *
	 * @param x the x coordinate
	 * @param y the y coordinate
	 * @return true if the location is in the drag area, false otherwise
	 * @see #setDragOnFullSelection(boolean)
	 */
	private boolean handleHoverOnSelectionDragArea(final int x, final int y) {
		boolean over = false;
		// Point inSelection = null;

		if ((!rowHeaderVisible || x > rowHeaderWidth - SELECTION_DRAG_BORDER_THRESHOLD)
				&& (!columnHeadersVisible || y > headerHeight() - SELECTION_DRAG_BORDER_THRESHOLD)) {
			// not on a header

			// if(!dragOnFullSelection)
			// {
			// // drag area is the border of the selection
			//
			// if(cellSelectionEnabled)
			// {
			// Point neP = new Point( x-SELECTION_DRAG_BORDER_THRESHOLD,
			// y-SELECTION_DRAG_BORDER_THRESHOLD );
			// Point ne = getCell(neP);
			// Point nwP = new Point( x+SELECTION_DRAG_BORDER_THRESHOLD,
			// y-SELECTION_DRAG_BORDER_THRESHOLD );
			// Point nw = getCell(nwP);
			// Point swP = new Point( x+SELECTION_DRAG_BORDER_THRESHOLD,
			// y+SELECTION_DRAG_BORDER_THRESHOLD );
			// Point sw = getCell(swP);
			// Point seP = new Point( x-SELECTION_DRAG_BORDER_THRESHOLD,
			// y+SELECTION_DRAG_BORDER_THRESHOLD );
			// Point se = getCell(seP);
			//
			// boolean neSel = ne != null && isCellSelected(ne);
			// boolean nwSel = nw != null && isCellSelected(nw);
			// boolean swSel = sw != null && isCellSelected(sw);
			// boolean seSel = se != null && isCellSelected(se);
			//
			// over = (neSel || nwSel || swSel || seSel) && (!neSel || !nwSel || !swSel ||
			// !seSel);
			//// inSelection = neSel ? neP : nwSel ? nwP : swSel ? swP : seSel ? seP : null;
			// }
			// else
			// {
			// Point nP = new Point( x, y-SELECTION_DRAG_BORDER_THRESHOLD );
			// GridItem n = getItem(nP);
			// Point sP = new Point( x, y+SELECTION_DRAG_BORDER_THRESHOLD );
			// GridItem s = getItem(sP);
			//
			// boolean nSel = n != null && isSelected(n);
			// boolean sSel = s != null && isSelected(s);
			//
			// over = nSel != sSel;
			//// inSelection = nSel ? nP : sSel ? sP : null;
			// }
			// }
			// else
			// {
			// drag area is the entire selection

			if (cellSelectionEnabled) {
				final Point p = new Point(x, y);
				final Point cell = getCell(p);
				over = cell != null && isCellSelected(cell);
				// inSelection = over ? p : null;
			} else {
				final Point p = new Point(x, y);
				final GridItem item = getItem(p);
				over = item != null && isSelected(item);
				// inSelection = over ? p : null;
			}
		}
		// }

		if (over != hoveringOnSelectionDragArea) {
			// if (over)
			// {
			// // use drag cursor only in border mode
			// if (!dragOnFullSelection)
			// setCursor(getDisplay().getSystemCursor(SWT.CURSOR_SIZEALL));
			//// potentialDragStart = inSelection;
			// }
			// else
			// {
			// setCursor(null);
			//// potentialDragStart = null;
			// }
			hoveringOnSelectionDragArea = over;
		}
		return over;
	}

	/**
	 * Display a mark indicating the point at which an item will be inserted. This
	 * is used as a visual hint to show where a dragged item will be inserted when
	 * dropped on the grid. This method should not be called directly, instead
	 * {@link DND#FEEDBACK_INSERT_BEFORE} or {@link DND#FEEDBACK_INSERT_AFTER}
	 * should be set in {@link DropTargetEvent#feedback} from within a
	 * {@link DropTargetListener}.
	 *
	 * @param item   the insert item. Null will clear the insertion mark.
	 * @param column the column of the cell. Null will make the insertion mark span
	 *               all columns.
	 * @param before true places the insert mark above 'item'. false places the
	 *               insert mark below 'item'.
	 *
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_ARGUMENT - if the item
	 *                                     or column has been disposed</li>
	 *                                     </ul>
	 * @exception SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the
	 *                                     receiver has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 */
	void setInsertMark(final GridItem item, final GridColumn column, final boolean before) {
		checkWidget();
		if (item != null) {
			if (item.isDisposed()) {
				SWT.error(SWT.ERROR_INVALID_ARGUMENT);
			}
		}
		if (column != null) {
			if (column.isDisposed()) {
				SWT.error(SWT.ERROR_INVALID_ARGUMENT);
			}
		}
		insertMarkItem = item;
		insertMarkColumn = column;
		insertMarkBefore = before;
		redraw();
	}

	/**
	 * A helper method for {@link GridDropTargetEffect#dragOver(DropTargetEvent)}.
	 *
	 * @param point the point to check
	 * @return true if point is near the top or bottom border of the visible grid
	 *         area
	 */
	boolean isInDragScrollArea(final Point point) {
		final int rhw = rowHeaderVisible ? rowHeaderWidth : 0;
		final int chh = columnHeadersVisible ? headerHeight() : 0;
		final Rectangle top = new Rectangle(rhw, chh, getClientArea().width - rhw, DRAG_SCROLL_AREA_HEIGHT);
		final Rectangle bottom = new Rectangle(rhw, getClientArea().height - DRAG_SCROLL_AREA_HEIGHT,
				getClientArea().width - rhw, DRAG_SCROLL_AREA_HEIGHT);
		return top.contains(point) || bottom.contains(point);
	}

	/**
	 * Clears the item at the given zero-relative index in the receiver. The text,
	 * icon and other attributes of the item are set to the default value. If the
	 * table was created with the <code>SWT.VIRTUAL</code> style, these attributes
	 * are requested again as needed.
	 *
	 * @param index       the index of the item to clear
	 * @param allChildren <code>true</code> if all child items of the indexed item
	 *                    should be cleared recursively, and <code>false</code>
	 *                    otherwise
	 *
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_RANGE - if the index is
	 *                                     not between 0 and the number of elements
	 *                                     in the list minus 1 (inclusive)</li>
	 *                                     </ul>
	 * @exception SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the
	 *                                     receiver has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 *
	 * @see SWT#VIRTUAL
	 * @see SWT#SetData
	 */
	public void clear(final int index, final boolean allChildren) {
		checkWidget();
		if (index < 0 || index >= items.size()) {
			SWT.error(SWT.ERROR_INVALID_RANGE);
		}

		final GridItem item = usesSparseVirtualItems() ? sparseVirtualItems().getMaterialized(index) : getItem(index);
		if (item != null) {
			item.clear(allChildren);
		} else {
			clearReleasedRowData(index, index);
		}
		dropResidentPayloads();
		redraw();
	}

	/**
	 * Clears the items in the receiver which are between the given zero-relative
	 * start and end indices (inclusive). The text, icon and other attributes of the
	 * items are set to their default values. If the table was created with the
	 * <code>SWT.VIRTUAL</code> style, these attributes are requested again as
	 * needed.
	 *
	 * @param start       the start index of the item to clear
	 * @param end         the end index of the item to clear
	 * @param allChildren <code>true</code> if all child items of the range of items
	 *                    should be cleared recursively, and <code>false</code>
	 *                    otherwise
	 *
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_RANGE - if either the
	 *                                     start or end are not between 0 and the
	 *                                     number of elements in the list minus 1
	 *                                     (inclusive)</li>
	 *                                     </ul>
	 * @exception SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the
	 *                                     receiver has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 *
	 * @see SWT#VIRTUAL
	 * @see SWT#SetData
	 */
	public void clear(final int start, final int end, final boolean allChildren) {
		checkWidget();
		if (start > end) {
			return;
		}

		final int count = items.size();
		if (!(0 <= start && start <= end && end < count)) {
			SWT.error(SWT.ERROR_INVALID_RANGE);
		}
		if (usesSparseVirtualItems()) {
			clearMaterializedRows(start, end, allChildren);
		} else {
			for (int i = start; i <= end; i++) {
				final GridItem item = items.get(i);
				item.clear(allChildren);
			}
		}
		dropResidentPayloads();
		redraw();
	}

	/*
	 * Clears the rows [start, end] of a flat virtual Grid without making an item for a row that has
	 * none: making an item only to reset it would retain an item per row (clearAll would
	 * materialize every row). A row without an item has no item state or SetData flag of its own;
	 * a row whose item RESIDENCY_EVICT_COLD released may still have cells in the row-addressed
	 * visualizer, which are forgotten here by row. Its next read creates the item with default
	 * attributes and asks SWT.SetData, as for a cleared item. Released warm item state is dropped
	 * by the caller.
	 */
	private void clearMaterializedRows(final int start, final int end, final boolean allChildren) {
		final GridVirtualItemList sparse = sparseVirtualItems();
		for (int slot = sparse.firstSlotFrom(start); slot < sparse.materializedCount()
				&& sparse.slotIndex(slot) <= end; slot++) {
			sparse.slotItem(slot).clear(allChildren);
		}
		clearReleasedRowData(start, end);
	}

	/*
	 * Forgets the cells the row-addressed visualizer keeps for rows in [start, end] that have no
	 * item (released rows), in O(log n + stored rows in the range) plus a shift of the stored rows
	 * after it, and without making items. Rows with an item were cleared through GridItem.clear
	 * before (its clearRow also keeps the row-span index current). GridItem.clear forgets an item's
	 * cells only in the default mode (UPSTREAM_FIXES); the original mode keeps them, as stock does,
	 * so it is left unchanged.
	 */
	private void clearReleasedRowData(final int start, final int end) {
		final GridRowAddressedDataVisualizer rows = GridViewport.UPSTREAM_FIXES ? rowAddressedDataVisualizer() : null;
		if (rows != null) {
			rows.clearRowData(this, start, end);
		}
	}

	/**
	 * Clears the items at the given zero-relative indices in the receiver. The
	 * text, icon and other attributes of the items are set to their default values.
	 * If the table was created with the <code>SWT.VIRTUAL</code> style, these
	 * attributes are requested again as needed.
	 *
	 * @param indices     the array of indices of the items
	 * @param allChildren <code>true</code> if all child items of the indexed items
	 *                    should be cleared recursively, and <code>false</code>
	 *                    otherwise
	 *
	 * @exception IllegalArgumentException
	 *                                     <ul>
	 *                                     <li>ERROR_INVALID_RANGE - if the index is
	 *                                     not between 0 and the number of elements
	 *                                     in the list minus 1 (inclusive)</li>
	 *                                     <li>ERROR_NULL_ARGUMENT - if the indices
	 *                                     array is null</li>
	 *                                     </ul>
	 * @exception SWTException
	 *                                     <ul>
	 *                                     <li>ERROR_WIDGET_DISPOSED - if the
	 *                                     receiver has been disposed</li>
	 *                                     <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                     called from the thread that created the
	 *                                     receiver</li>
	 *                                     </ul>
	 *
	 * @see SWT#VIRTUAL
	 * @see SWT#SetData
	 */
	public void clear(final int[] indices, final boolean allChildren) {
		checkWidget();
		if (indices == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}
		if (indices.length == 0) {
			return;
		}

		final int count = items.size();
		for (final int index : indices) {
			if (!(0 <= index && index < count)) {
				SWT.error(SWT.ERROR_INVALID_RANGE);
			}
		}
		final boolean sparse = usesSparseVirtualItems();
		for (final int indice : indices) {
			// a flat virtual row without an item gets none (see clearMaterializedRows)
			final GridItem item = sparse ? sparseVirtualItems().getMaterialized(indice) : items.get(indice);
			if (item != null) {
				item.clear(allChildren);
			} else {
				clearReleasedRowData(indice, indice);
			}
		}
		dropResidentPayloads();
		redraw();
	}

	/**
	 * Clears all the items in the receiver. The text, icon and other attributes of
	 * the items are set to their default values. If the table was created with the
	 * <code>SWT.VIRTUAL</code> style, these attributes are requested again as
	 * needed.
	 *
	 * @param allChildren <code>true</code> if all child items of each item should
	 *                    be cleared recursively, and <code>false</code> otherwise
	 *
	 * @exception SWTException
	 *                         <ul>
	 *                         <li>ERROR_WIDGET_DISPOSED - if the receiver has been
	 *                         disposed</li>
	 *                         <li>ERROR_THREAD_INVALID_ACCESS - if not called from
	 *                         the thread that created the receiver</li>
	 *                         </ul>
	 *
	 * @see SWT#VIRTUAL
	 * @see SWT#SetData
	 */
	public void clearAll(final boolean allChildren) {
		checkWidget();
		if (items.size() > 0) {
			clear(0, items.size() - 1, allChildren);
		}
	}

	/**
	 * @param item a root item
	 * @return the {@code SWT.SetData} index of a root: its index among the roots of a tree Grid,
	 *         its row in a flat one (the same there)
	 */
	int rootIndexForSetData(final GridItem item) {
		return isTree ? rootItems.indexOf(item) : item.getRowIndex();
	}

	/** After {@link GridItem#clear(int, boolean)} or {@link GridItem#clearAll(boolean)}. */
	void itemsCleared() {
		dropResidentPayloads();
		redraw();
	}

	/**
	 * Recalculate the height of the header
	 */
	public void recalculateHeader() {
		if (GridViewport.UPSTREAM_FIXES && painting) {
			// the wrapping header renderers ask while they paint; the default mode measures the
			// header whenever its content or a wrapped header's width changes, before the paint
			return;
		}
		final int previous = getHeaderHeight();
		if (GridViewport.UPSTREAM_FIXES) {
			// stock reuses every column's cached measure, so nothing was recalculated
			for (final GridColumn column : columns) {
				column.forgetHeaderHeight();
			}
		}
		computeHeaderHeight();

		if (previous != getHeaderHeight()) {
			scrollValuesObsolete = true;
			topIndex = -1;
			bottomIndex = -1;
			fireViewportChanged();
			redraw();
		}
	}

	/**
	 * Copies the zero-based half-open item-index interval of the current vertical viewport
	 * into two consecutive slots of a caller-owned array. The first slot is inclusive and
	 * the second is exclusive; an empty viewport writes [0, 0].
	 *
	 * <p>Unlike {@link #getVisibleRange()}, this method never creates a
	 * {@code GridItem[]} and does not enumerate the interval. In a tree Grid the
	 * interval can contain hidden item positions; it is a position window, not
	 * an enumeration of visible tree nodes. As with other SWT queries, callers
	 * must invoke it from the owning UI thread.</p>
	 *
	 * @param target the output array, with two slots starting at {@code offset}
	 * @param offset index of the first output slot
	 * @throws IllegalArgumentException when target is null or the output interval is invalid
	 * @throws org.eclipse.swt.SWTException if this Grid is disposed or called from another thread
	 */
	public void getViewportItemRange(final int[] target, final int offset) {
		checkWidget();
		if (target == null) SWT.error(SWT.ERROR_NULL_ARGUMENT);
		if (offset < 0 || offset > target.length - 2) SWT.error(SWT.ERROR_INVALID_ARGUMENT);
		final int count = items.size();
		int first = 0;
		int endExclusive = 0;
		if (count > 0 && getVisibleGridHeight() > 0) {
			final int top = getTopIndex();
			final int bottom = getBottomIndex();
			if (top >= 0 && top < count && bottom >= top) {
				first = top;
				endExclusive = (int) Math.min((long) count, (long) bottom + 1L);
			}
		}
		target[offset] = first;
		target[offset + 1] = endExclusive;
	}

	/**
	 * Query the grid for all currently visible rows and columns
	 * <p>
	 * <b>This support is provisional and may change</b>
	 * </p>
	 *
	 * @return all currently visible rows and columns
	 */
	public GridVisibleRange getVisibleRange() {
		// FIXME I think we should remember the topIndex in the onPaint-method
		final int topIndex = getTopIndex();
		final int bottomIndex = getBottomIndex();
		final GridVisibleRange range = new GridVisibleRange();
		range.items = GridViewportProjection.visibleItems(items, topIndex, bottomIndex);
		final GridColumnMetrics lanes = columnLanes();
		range.columns = lanes != null
				? lanes.visibleColumns(getHScrollSelectionInPixels(), rowHeaderVisible ? rowHeaderWidth : 0,
						getClientArea().width, isFixedOverlayActive())
				: GridViewportProjection.visibleColumns(
				displayOrderedColumns, getHScrollSelectionInPixels(),
				rowHeaderVisible ? rowHeaderWidth : 0, getClientArea().width,
				isFixedOverlayActive());
		return range;
	}

	int getStartColumnIndex() {
		checkWidget();

		if (startColumnIndex != -1) {
			return startColumnIndex;
		}

		final int selection = hScroll.getVisible() ? getHScrollSelectionInPixels() : 0;
		final GridColumnMetrics lanes = columnLanes();
		startColumnIndex = lanes != null ? lanes.startColumnIndex(selection)
				: GridViewportProjection.startColumnIndex(displayOrderedColumns, selection);

		return startColumnIndex;
	}

	int getEndColumnIndex() {
		checkWidget();

		if (endColumnIndex != -1) {
			return endColumnIndex;
		}

		if (displayOrderedColumns.isEmpty()) {
			endColumnIndex = 0;
		} else if (getVisibleGridWidth() < 1) {
			endColumnIndex = getStartColumnIndex();
		} else {
			int x = -getHScrollSelectionInPixels();
			if (rowHeaderVisible) {
				// row header is actually painted later
				x += rowHeaderWidth;
			}
			final GridColumnMetrics lanes = columnLanes();
			endColumnIndex = lanes != null ? lanes.endColumnIndex(getStartColumnIndex(), x, getClientArea().width)
					: GridViewportProjection.endColumnIndex(
					displayOrderedColumns, getStartColumnIndex(), x, getClientArea().width);
		}
		return endColumnIndex;
	}

	void setSizeOnEveryItemImageChange(final boolean sizeOnEveryItemImageChange) {
		this.sizeOnEveryItemImageChange = sizeOnEveryItemImageChange;
	}

	/**
	 * Returns the width of the row headers.
	 *
	 * @return width of the column header row
	 * @throws org.eclipse.swt.SWTException
	 *                                      <ul>
	 *                                      <li>ERROR_WIDGET_DISPOSED - if the
	 *                                      receiver has been disposed</li>
	 *                                      <li>ERROR_THREAD_INVALID_ACCESS - if not
	 *                                      called from the thread that created the
	 *                                      receiver</li>
	 *                                      </ul>
	 */
	public int getRowHeaderWidth() {
		checkWidget();
		return rowHeaderWidth;
	}

	/**
	 * Sets the value of the auto-height feature. When enabled, this feature resizes
	 * the height of rows to reflect the content of cells with word-wrapping
	 * enabled. Cell word-wrapping is enabled via the
	 * GridColumn.setWordWrap(boolean) method. If column headers have word-wrapping
	 * enabled, this feature will also resize the height of the column headers as
	 * necessary.
	 *
	 * @param enabled Set to true to enable this feature, false (default) otherwise.
	 */
	public void setAutoHeight(final boolean enabled) {
		if (autoHeight == enabled) {
			return;
		}

		checkWidget();
		autoHeight = enabled;
		setRowsResizeable(false); // turn of resizing of row height since it conflicts with this property
		if (GridViewport.UPSTREAM_FIXES) {
			for (final GridColumn column : columns) {
				column.forgetHeaderHeight();
			}
			headerContentChanged();
		}
		redraw();
	}

	/**
	 * Returns the value of the auto-height feature, which resizes row heights and
	 * column header heights based on word-wrapped content.
	 *
	 * @return Returns whether or not the auto-height feature is enabled.
	 * @see #setAutoHeight(boolean)
	 */
	public boolean isAutoHeight() {
		return autoHeight;
	}

	/**
	 * Sets the value of the auto-width feature. When enabled, this feature resizes
	 * the width of the row headers to reflect the content of row headers.
	 *
	 * @param enabled Set to true to enable this feature, false (default) otherwise.
	 * @see #isAutoWidth()
	 */
	public void setAutoWidth(final boolean enabled) {
		if (autoWidth == enabled) {
			return;
		}

		checkWidget();
		autoWidth = enabled;
		redraw();
	}

	/**
	 * Returns the value of the auto-height feature, which resizes row header width
	 * based on content.
	 *
	 * @return Returns whether or not the auto-width feature is enabled.
	 * @see #setAutoWidth(boolean)
	 */
	public boolean isAutoWidth() {
		return autoWidth;
	}

	/**
	 * Sets the value of the word-wrap feature for row headers. When enabled, this
	 * feature will word-wrap the contents of row headers.
	 *
	 * @param enabled Set to true to enable this feature, false (default) otherwise.
	 * @see #isWordWrapHeader()
	 */
	public void setWordWrapHeader(final boolean enabled) {
		if (wordWrapRowHeader == enabled) {
			return;
		}

		checkWidget();
		wordWrapRowHeader = enabled;
		redraw();
	}

	/**
	 * @see org.eclipse.swt.widgets.Control#setForeground(org.eclipse.swt.graphics.Color)
	 */
	@Override
	public void setForeground(final Color color) {
		dataVisualizer.setDefaultForeground(color);
		super.setForeground(color);
	}

	/**
	 * Returns the value of the row header word-wrap feature, which word-wraps the
	 * content of row headers.
	 *
	 * @return Returns whether or not the row header word-wrap feature is enabled.
	 * @see #setWordWrapHeader(boolean)
	 */
	public boolean isWordWrapHeader() {
		return wordWrapRowHeader;
	}

	/**
	 * Refresh hasData {@link GridItem} state if {@link Grid} is virtual
	 */
	public void refreshData() {
		dropResidentPayloads();
		if ((getStyle() & SWT.VIRTUAL) != 0) {
			for (final GridItem item : materializedItems()) {
				item.setHasSetData(false);
			}
		}
	}

	/**
	 * @return <code>true</code> if the mouse navigation is enabled on tab/shift tab
	 */
	public boolean isMoveOnTab() {
		checkWidget();
		return moveOnTab;
	}

	/**
	 * This param allows user to change the current selection by pressing TAB and
	 * SHIFT-TAB
	 *
	 * @param moveOnTab if <code>true</code>, navigation with tab key is enabled.
	 */
	public void setMoveOnTab(final boolean moveOnTab) {
		checkWidget();
		this.moveOnTab = moveOnTab;
	}

	private void computeRowHeaderWidth(final int minWidth) {
		estimate(sizingGC -> {
			int width = minWidth;
			for (final GridItem item : materializedItems()) {
				width = Math.max(width,
						rowHeaderRenderer.computeSize(sizingGC, SWT.DEFAULT, SWT.DEFAULT, item).x);
			}
			if (usesSparseVirtualItems() && !items.isEmpty()) {
				final GridItem last = items.get(items.size() - 1);
				width = Math.max(width,
						rowHeaderRenderer.computeSize(sizingGC, SWT.DEFAULT, SWT.DEFAULT, last).x);
			}
			rowHeaderWidth = width;
		});
	}

	private int estimateWithResult(final ToIntFunction<GC> function) {
		nativeOps++;
		final GC gc = new GC(Grid.this);
		try {
			return function.applyAsInt(gc);
		} finally {
			gc.dispose();
		}
	}

	private void estimate(final Consumer<GC> consumer) {
		estimateWithResult(gc -> {
			consumer.accept(gc);
			return 0;
		});
	}

	/**
	 * @return true if the grid has focus
	 */
	public boolean isFocusOnGrid() {
		checkWidget();
		return getDisplay().getFocusControl() == this;
	}

	/**
	 * Change selection type (single or multi)
	 *
	 * @param selectionType the new selection type
	 */
	public void setSelectionType(final GridSelectionType selectionType) {
		checkWidget();
		this.selectionType = selectionType;
	}

	/**
	 * @see org.eclipse.swt.widgets.Control#addMouseListener(org.eclipse.swt.events.MouseListener)
	 */
	@Override
	public void addMouseListener(final MouseListener sourceListener) {
		checkWidget();
		if (sourceListener == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}
		addListener(SWT.MouseUp, e -> {
			sourceListener.mouseUp(new MouseEvent(e));
		});
		addListener(SWT.MouseDown, e -> {
			sourceListener.mouseDown(new MouseEvent(e));
		});
		addListener(SWT.MouseDoubleClick, e -> {
			if (!isDisposed() && e.doit) {
				sourceListener.mouseDoubleClick(new MouseEvent(e));
			}
		});
	}

	/**
	 * @see org.eclipse.swt.widgets.Widget#addListener(int,
	 *      org.eclipse.swt.widgets.Listener)
	 */
	@Override
	public void addListener(final int eventType, final Listener listener) {
		checkWidget();
		if (listener == null) {
			SWT.error(SWT.ERROR_NULL_ARGUMENT);
		}
		if (eventType == SWT.MouseDoubleClick) {
			super.addListener(SWT.MouseDoubleClick, e -> {
				if (e.doit) {
					listener.handleEvent(e);
				}
			});
		} else {
			super.addListener(eventType, listener);
		}

	}

}
