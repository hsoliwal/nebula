/*******************************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal - initial API and implementation
 *******************************************************************************/
package org.eclipse.nebula.widgets.xviewer.tests;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.jface.viewers.ILabelProviderListener;
import org.eclipse.jface.viewers.ITreeContentProvider;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.jface.viewers.ViewerComparator;
import org.eclipse.jface.viewers.ViewerFilter;
import org.eclipse.nebula.widgets.xviewer.XViewer;
import org.eclipse.nebula.widgets.xviewer.XViewerFactory;
import org.eclipse.nebula.widgets.xviewer.XViewerLabelProvider;
import org.eclipse.nebula.widgets.xviewer.XViewerViewportContentProvider;
import org.eclipse.nebula.widgets.xviewer.core.model.SortDataType;
import org.eclipse.nebula.widgets.xviewer.core.model.XViewerAlign;
import org.eclipse.nebula.widgets.xviewer.core.model.XViewerColumn;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * XViewer viewport: a 1,000,000-node model (100,000 roots x 9 children) on a {@code SWT.VIRTUAL} tree materializes
 * only the rows the native tree shows, and the viewport bridge orders, filters and expands exactly like the eager
 * JFace path.
 */
public class XViewerViewport_Test {
   private static final int ROOTS = 100_000;
   private static final int KIDS = 9;
   /** Visible rows of a 600 px tree plus native overscan, with headroom. */
   private static final int MATERIALIZED_BOUND = 256;
   /**
    * Where the scroll bar counts rows (not GTK): rows above and below the shown rows a native row request may still be
    * for (rounding of the scroll bar). See {@link #requestableRows(Tree)}.
    */
   private static final int WINDOW_SLACK = 2;
   /**
    * GTK3 only: pixels above or below the shown rows that the native tree still paints, and so asks rows for. GTK 3.24's
    * {@code gtk_tree_view_draw} paints the rows through a {@code GtkPixelCache} ({@code _gtk_pixel_cache_draw} with
    * {@code draw_bin}), whose surface is the view plus {@code DEFAULT_EXTRA_SIZE} = 64 px of the tree
    * ({@code gtkpixelcache.c}, {@code _gtk_pixel_cache_create_surface_if_needed}). {@code _gtk_pixel_cache_set_position}
    * puts that band below the view when it moves down, above it when it moves up, and above it at the end of the tree
    * ({@code MIN (view_pos.y, canvas_rect->height - cache->surface_h)}). Every row in the band is drawn, so the cell
    * data function asks for it (SWT.SetData). This is the original widget's own bounded overscan: release verification
    * run 46277658456 asked for row 99976 while rows 99979.. were shown at the end (page 479 px of 23 px rows), which
    * is the first row of that band.
    */
   private static final int GTK_PIXEL_CACHE_EXTRA = 64;
   /**
    * Scroll positions a GTK round trip may paint between its two ends: about 13 frame-clock frames per 200 ms
    * animated leg, two legs, with headroom.
    */
   private static final int MAX_ANIMATION_FRAMES = 30;

   private Display display;
   private Shell shell;

   @Before
   public void setUp() {
      display = Display.getDefault();
      shell = new Shell(display);
      shell.setLayout(new GridLayout(1, false));
      shell.setBounds(10, 10, 800, 600);
   }

   @After
   public void tearDown() {
      shell.dispose();
   }

   @Test
   public void millionNodeVirtualViewerMaterializesOnlyVisibleRows() {
      XViewer viewer = viewer(SWT.VIRTUAL, ROOTS, KIDS);
      assertTrue(viewer.isViewport());
      assertTrue(viewer.getContentProvider() instanceof XViewerViewportContentProvider);
      assertTrue(((XViewerViewportContentProvider) viewer.getContentProvider()).getDelegate() instanceof Model);
      // the root rows the native tree asks for, seen after the viewer's own SetData listener has filled them; while
      // scrolling, each must be a row the tree shows at that moment (on GTK, or one its pixel cache paints next to
      // them, see requestableRows), and the scroll positions they are shown at count
      Set<Integer> requestedRoots = new HashSet<>();
      List<String> outsideWindow = new ArrayList<>();
      Set<Integer> requestTops = new HashSet<>();
      boolean[] scrolling = {false};
      viewer.getTree().addListener(SWT.SetData, event -> {
         if (((TreeItem) event.item).getParentItem() != null) {
            return;
         }
         requestedRoots.add(Integer.valueOf(event.index));
         if (scrolling[0]) {
            int[] window = shownWindow((Tree) event.widget);
            requestTops.add(Integer.valueOf(window[0]));
            int[] requestable = requestableRows((Tree) event.widget);
            if (event.index < requestable[0] || event.index > requestable[1]) {
               outsideWindow.add(event.index + " (top " + window[0] + ", page " + window[1] + ", requestable " //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                  + requestable[0] + ".." + requestable[1] + ")"); //$NON-NLS-1$ //$NON-NLS-2$
            }
         }
      });
      // on GTK, the scroll positions the tree actually painted at, recorded by paints, not by row requests
      boolean gtk = "gtk".equals(SWT.getPlatform()); //$NON-NLS-1$
      Set<Integer> paintedTops = new HashSet<>();
      if (gtk) {
         viewer.getTree().addListener(SWT.Paint, event -> {
            if (scrolling[0]) {
               paintedTops.add(Integer.valueOf(shownWindow((Tree) event.widget)[0]));
            }
         });
      }
      Integer[] roots = Model.roots(ROOTS);
      viewer.setInputXViewer(roots);
      shell.open();
      pump();
      Tree tree = viewer.getTree();
      XViewerViewportContentProvider bridge = (XViewerViewportContentProvider) viewer.getContentProvider();
      assertEquals(ROOTS, tree.getItemCount());
      int first = viewer.getViewportMaterializedCount();
      assertTrue("materialized after first paint: " + first, first > 0 && first <= MATERIALIZED_BOUND);
      assertEquals("one request per root row", first, bridge.getMaterializedRootCount());

      // SWT GTK3 animates setTopItem (see settleScroll): a frame painted while the animation runs shows, and so
      // materializes, a page of rows between the two ends. Such rows are legitimate only if they are on screen (on
      // GTK, or in its pixel-cache band) when the native tree asks for them; no other row may be materialized while
      // scrolling.
      scrolling[0] = true;
      tree.setTopItem(tree.getItem(ROOTS - 1));
      tree.update();
      pump();
      scrolling[0] = false;
      int scrolled = viewer.getViewportMaterializedCount();
      assertTrue("materialized after scroll to end: " + scrolled, scrolled - first <= MATERIALIZED_BOUND);
      // API reads, not native requests: not checked against the shown rows
      assertEquals("n" + (ROOTS - 1), tree.getItem(ROOTS - 1).getText(0));
      assertSame("item data is the caller's element", roots[ROOTS - 1], tree.getItem(ROOTS - 1).getData());
      assertEquals("one request per root row", scrolled, bridge.getMaterializedRootCount());
      // the frames of the scroll to the end that are still to come; without an animation there are none, so nothing
      // more is materialized, and on GTK every row asked for while scrolling to the end comes at a painted position
      int beforeSettle = viewer.getViewportMaterializedCount();
      scrolling[0] = true;
      settleScroll(tree, () -> endSelection(tree), 1);
      scrolling[0] = false;
      assertTrue("rows asked for outside the shown rows while scrolling to the end: " + outsideWindow, //$NON-NLS-1$
         outsideWindow.isEmpty());
      int resident = viewer.getViewportMaterializedCount();
      if (gtk) {
         Set<Integer> unpaintedFirst = new HashSet<>(requestTops);
         unpaintedFirst.removeAll(paintedTops);
         assertTrue("rows asked for while scrolling to the end at scroll positions the tree did not paint: " //$NON-NLS-1$
            + unpaintedFirst + ", painted " + paintedTops, unpaintedFirst.isEmpty()); //$NON-NLS-1$
      } else {
         assertEquals("rows materialized once the scroll to the end had been shown", beforeSettle, resident); //$NON-NLS-1$
      }
      Set<Integer> residentRoots = new HashSet<>(requestedRoots);
      assertEquals("each resident root row was asked for by the native tree", resident, residentRoots.size()); //$NON-NLS-1$
      int endTop = shownWindow(tree)[0];

      // the round trip: no resident row is asked for again, every row asked for is on screen then and (on GTK) at a
      // scroll position the tree painted, the painted positions between the ends are no more than animation frames,
      // and every row first shown on the way is counted once; without an animation no row is shown on the way
      requestedRoots.clear();
      requestTops.clear();
      paintedTops.clear();
      scrolling[0] = true;
      tree.setTopItem(tree.getItem(0));
      tree.update();
      settleScroll(tree, () -> 0, 0);
      tree.setTopItem(tree.getItem(ROOTS - 1));
      tree.update();
      settleScroll(tree, () -> endSelection(tree), 1);
      scrolling[0] = false;
      Set<Integer> shownOnTheWay = new HashSet<>(requestedRoots);
      shownOnTheWay.removeAll(residentRoots);
      Set<Integer> askedAgain = new HashSet<>(requestedRoots);
      askedAgain.retainAll(residentRoots);
      Set<Integer> unpaintedTops = new HashSet<>(requestTops);
      unpaintedTops.removeAll(paintedTops);
      Set<Integer> paintedBetween = new HashSet<>(paintedTops);
      paintedBetween.remove(Integer.valueOf(0));
      paintedBetween.remove(Integer.valueOf(endTop));
      int page = shownWindow(tree)[1];
      System.out.println("XVIEWER_VIEWPORT million round trip: " + resident + " resident rows, " //$NON-NLS-1$ //$NON-NLS-2$
         + shownOnTheWay.size() + " rows first shown on the way at " + requestTops.size() + " scroll positions, " //$NON-NLS-1$ //$NON-NLS-2$
         + askedAgain.size() + " resident rows asked for again, " + outsideWindow.size() //$NON-NLS-1$
         + " rows asked for off screen, page " + page //$NON-NLS-1$
         + (gtk ? ", " + paintedBetween.size() + " painted positions between the ends" : "")); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
      assertTrue("rows asked for outside the shown rows during the round trip: " + outsideWindow, //$NON-NLS-1$
         outsideWindow.isEmpty());
      assertTrue("resident rows are not requested again: " + askedAgain, askedAgain.isEmpty()); //$NON-NLS-1$
      if (gtk) {
         assertTrue("rows asked for at scroll positions the tree did not paint: " + unpaintedTops //$NON-NLS-1$
            + ", painted " + paintedTops, unpaintedTops.isEmpty()); //$NON-NLS-1$
         assertTrue("more painted scroll positions between the ends than a round trip has animation frames: " //$NON-NLS-1$
            + paintedBetween.size(), paintedBetween.size() <= MAX_ANIMATION_FRAMES);
      } else {
         assertTrue("a round trip without a scroll animation shows no row between its ends: " + shownOnTheWay.size(), //$NON-NLS-1$
            shownOnTheWay.isEmpty());
      }
      assertEquals("each row first shown on the way is counted once", resident + shownOnTheWay.size(), //$NON-NLS-1$
         viewer.getViewportMaterializedCount());
      assertEquals("one request per root row", viewer.getViewportMaterializedCount(), //$NON-NLS-1$
         bridge.getMaterializedRootCount());
      int roundTrip = viewer.getViewportMaterializedCount();
      assertSame(roots[0], tree.getItem(0).getData());

      Integer root = Integer.valueOf(ROOTS - 1);
      viewer.setExpandedState(root, true);
      pump();
      assertEquals(KIDS, tree.getItem(ROOTS - 1).getItemCount());
      // the status line is recomputed on load, sort, refresh and mouse-up, not by an API expansion
      viewer.updateStatusLabel();
      // the status text is a MessageFormat pattern, so the count carries the locale's grouping (100,009)
      String shown = MessageFormat.format("{0}", Integer.valueOf(ROOTS + KIDS));
      String status = viewer.getStatusLabel().getText();
      assertTrue(status, status.contains(shown));
      assertTrue(viewer.getViewportMaterializedCount() - roundTrip <= MATERIALIZED_BOUND);
   }

   @Test
   public void viewportOrdersFiltersAndExpandsLikeEagerViewer() {
      XViewer eager = viewer(SWT.NONE, 200, 3);
      XViewer lazy = viewer(SWT.VIRTUAL, 200, 3);
      assertTrue(!eager.isViewport() && eager.getViewportMaterializedCount() == -1);
      for (XViewer v : new XViewer[] {eager, lazy}) {
         v.setInputXViewer(Model.roots(200));
         v.setComparator(new ViewerComparator() {
            @Override
            public int compare(Viewer viewer, Object a, Object b) {
               return Integer.compare(((Integer) b).intValue(), ((Integer) a).intValue());
            }
         });
         v.addFilter(new ViewerFilter() {
            @Override
            public boolean select(Viewer viewer, Object parent, Object element) {
               return ((Integer) element).intValue() % 3 != 1;
            }
         });
         v.setExpandedState(Integer.valueOf(198), true);
      }
      shell.open();
      pump();
      assertEquals(texts(eager.getTree()), texts(lazy.getTree()));
      assertEquals(eager.getStatusLabel().getText(), lazy.getStatusLabel().getText());
      assertEquals(eager.getExpandedElements().length, lazy.getExpandedElements().length);
   }

   @Test
   public void stateSurvivesScrollingAwayAndBack() {
      XViewer viewer = viewer(SWT.VIRTUAL, 20_000, 3);
      viewer.setInputXViewer(Model.roots(20_000));
      shell.open();
      pump();
      Tree tree = viewer.getTree();
      viewer.setExpandedState(Integer.valueOf(2), true);
      viewer.setSelection(new org.eclipse.jface.viewers.StructuredSelection(Integer.valueOf(4)));
      tree.setTopItem(tree.getItem(0));
      settleScroll(tree, () -> 0, 0);
      // Native SWT can scroll the selected row into view. Restore the actual
      // visible anchor when testing a round trip, not a different fixed row.
      TreeItem topBefore = visibleTopItem(tree);
      int selectionBefore = tree.getVerticalBar().getSelection();
      String before = state(viewer);
      String pixels = pixels(tree);

      tree.setTopItem(tree.getItem(19_999));
      int requested = tree.getVerticalBar().getSelection();
      tree.update();
      settleScroll(tree, () -> endSelection(tree), 1);
      int away = tree.getVerticalBar().getSelection();
      tree.setTopItem(topBefore);
      tree.update();
      settleScroll(tree, () -> selectionBefore, 0);
      System.out.println("XVIEWER_VIEWPORT round trip: scroll bar " + requested + " when away was asked, " + away //$NON-NLS-1$ //$NON-NLS-2$
         + " settled away, " + tree.getVerticalBar().getSelection() + " settled back"); //$NON-NLS-1$ //$NON-NLS-2$
      assertEquals(before, state(viewer));
      assertEquals(pixels, pixels(tree));
   }

   /**
    * Pumps until the scroll has reached the position it was asked for. SWT GTK3 scrolls {@code Tree.setTopItem()}
    * through {@code gtk_tree_view_scroll_to_cell}, which (with GTK animations enabled) animates the vertical adjustment
    * over 200 ms of frame-clock ticks ({@code gtk_adjustment_animate_to_value}) instead of setting it. {@link #pump()}
    * returns at the first moment nothing is pending, which can fall between two animation frames: a CI run read row
    * 17126 at the top after the round trip back to row 0. Waiting until the position held still was not enough
    * either: on a loaded runner the animation stalled for longer than that, and a run settled away at 369644 on the
    * way to 459561 and back at 137191 instead of 0, reading row 5961 at the top. So the vertical scroll bar's
    * selection must reach {@code target} (within {@code tolerance}) and stay there for three checks 20 ms apart.
    * {@code Tree.getTopItem()} cannot tell: on GTK it answers the item of the last {@code setTopItem()} while the
    * adjustment still has the value it had at that call. Fails after 10 s.
    *
    * @param target the selection of the requested position (read again at each check)
    * @param tolerance how far the selection may be from it (rounding of the bar's pixel values on GTK)
    */
   private void settleScroll(Tree tree, java.util.function.IntSupplier target, int tolerance) {
      int selection = Integer.MIN_VALUE;
      int wanted = target.getAsInt();
      int held = 0;
      long deadline = System.currentTimeMillis() + 10_000;
      while (System.currentTimeMillis() < deadline) {
         pump();
         selection = tree.getVerticalBar().getSelection();
         wanted = target.getAsInt();
         held = Math.abs(selection - wanted) <= tolerance ? held + 1 : 0;
         if (held >= 3) {
            return;
         }
         try {
            Thread.sleep(20);
         } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            break;
         }
      }
      throw new AssertionError("the scroll did not reach scroll bar " + wanted + " in 10 s: scroll bar " + selection //$NON-NLS-1$ //$NON-NLS-2$
         + ", top row " + visibleTopItem(tree).getText(0)); //$NON-NLS-1$
   }

   /** @return the vertical scroll bar's selection at the last scroll position (the end of the tree) */
   private static int endSelection(Tree tree) {
      org.eclipse.swt.widgets.ScrollBar bar = tree.getVerticalBar();
      return bar.getMaximum() - bar.getThumb();
   }


   /**
    * The original XViewer must capture encounter order without retaining a LinkedList
    * node for every input occurrence. One-shot callers and null/duplicate identity
    * have the same source semantics as the previous implementation.
    */
   @Test
   public void densePrecomputeStagingPreservesInputOccurrenceIdentity() throws Exception {
      XViewer viewer = viewer(SWT.NONE, 4, 0);
      java.lang.reflect.Method copy = XViewer.class.getDeclaredMethod("getInputObjects", Object.class); //$NON-NLS-1$
      copy.setAccessible(true);
      Object first = new Object();
      Object second = new Object();
      Object[] entries = {first, null, first, second};
      @SuppressWarnings("unchecked")
      List<Object> captured = (List<Object>) copy.invoke(viewer, (Object) entries);
      assertTrue("the precompute snapshot uses an indexed dynamic array", captured instanceof ArrayList<?>); //$NON-NLS-1$
      assertEquals(entries.length, captured.size());
      for (int i = 0; i < entries.length; i++) {
         assertSame(entries[i], captured.get(i));
      }
      java.util.Collection<Object> oneShot = new java.util.AbstractCollection<>() {
         private boolean consumed;
         @Override public int size() {
            throw new AssertionError("the source size is not a prepass"); //$NON-NLS-1$
         }
         @Override public java.util.Iterator<Object> iterator() {
            if (consumed) {
               throw new AssertionError("the input was visited twice"); //$NON-NLS-1$
            }
            consumed = true;
            return java.util.Arrays.asList(entries).iterator();
         }
      };
      @SuppressWarnings("unchecked")
      List<Object> fromCollection = (List<Object>) copy.invoke(viewer, oneShot);
      for (int i = 0; i < entries.length; i++) {
         assertSame(entries[i], fromCollection.get(i));
      }
      assertTrue(((List<?>) copy.invoke(viewer, new Object())).isEmpty());
   }

   @Test
   public void arrayIndexedViewportPathKeepsRootFirstAndCallerIdentity() throws Exception {
      XViewer viewer = viewer(SWT.VIRTUAL, 7, 2);
      Integer[] roots = Model.roots(7);
      viewer.setInputXViewer(roots);
      shell.open();
      pump();
      assertTrue(viewer.isViewport());
      java.lang.reflect.Method path = XViewer.class.getDeclaredMethod("viewportPath", Object.class); //$NON-NLS-1$
      path.setAccessible(true);
      Integer child = Integer.valueOf(7 + 4 * 2 + 1);
      org.eclipse.jface.viewers.TreePath result =
         (org.eclipse.jface.viewers.TreePath) path.invoke(viewer, child);
      assertEquals(2, result.getSegmentCount());
      assertEquals(Integer.valueOf(4), result.getSegment(0));
      assertSame(child, result.getSegment(1));
      org.eclipse.jface.viewers.TreePath rootPath =
         (org.eclipse.jface.viewers.TreePath) path.invoke(viewer, roots[3]);
      assertEquals(1, rootPath.getSegmentCount());
      assertSame(roots[3], rootPath.getSegment(0));
   }

   /** Native SWT can emit duplicate SetData callbacks after a viewport round trip.
    * Their JFace replace callback is still required, but they are not new residents. */
   @Test
   public void repeatedNativeRootRequestsCountOnlyDistinctRows() {
      XViewer viewer = viewer(SWT.VIRTUAL, 64, 2);
      Integer[] roots = Model.roots(64);
      viewer.setInputXViewer(roots);
      shell.open();
      pump();
      Tree tree = viewer.getTree();
      assertSame(roots[0], tree.getItem(0).getData());
      XViewerViewportContentProvider bridge =
            (XViewerViewportContentProvider) viewer.getContentProvider();
      int count = viewer.getViewportMaterializedCount();
      int rootCount = bridge.getMaterializedRootCount();
      assertTrue("initial visible roots must materialize", count > 0);
      assertEquals("initial requests describe distinct roots", count, rootCount);
      for (int repeated = 0; repeated < 128; repeated++) {
         bridge.updateElement(viewer.getInput(), 0);
      }
      assertEquals("repeat SetData callbacks must not inflate residency",
            count, viewer.getViewportMaterializedCount());
      assertEquals("packed bitset cardinality remains unchanged",
            rootCount, bridge.getMaterializedRootCount());
      assertSame("native row retains the caller element", roots[0], tree.getItem(0).getData());
   }

   @Test
   public void packedRootWalkMatchesNativeMaterializedItemsAndDistinctCount() throws Exception {
      final int count = 4097;
      XViewer viewer = viewer(SWT.VIRTUAL, count, 0);
      Integer[] roots = Model.roots(count);
      viewer.setInputXViewer(roots);
      shell.open();
      pump();
      Tree tree = viewer.getTree();
      XViewerViewportContentProvider bridge =
            (XViewerViewportContentProvider) viewer.getContentProvider();
      // Explicit API/native bridge requests across word boundaries and far-apart rows.
      for (int index : new int[] {0, 31, 32, 63, 64, 127, 128, 2048, 4096}) {
         bridge.updateElement(viewer.getInput(), index);
         bridge.updateElement(viewer.getInput(), index);
      }
      java.lang.reflect.Method isMarked = XViewerViewportContentProvider.class
            .getDeclaredMethod("isRootMaterialized", int.class); //$NON-NLS-1$
      java.lang.reflect.Method next = XViewerViewportContentProvider.class
            .getDeclaredMethod("nextMaterializedRoot", int.class, int.class); //$NON-NLS-1$
      java.lang.reflect.Method collect = XViewer.class
            .getDeclaredMethod("materializedRootItems"); //$NON-NLS-1$
      isMarked.setAccessible(true);
      next.setAccessible(true);
      collect.setAccessible(true);
      List<Integer> expected = new ArrayList<>();
      for (int i = 0; i < count; i++) {
         if (((Boolean) isMarked.invoke(bridge, Integer.valueOf(i))).booleanValue()) {
            expected.add(Integer.valueOf(i));
         }
      }
      assertEquals(expected.size(), bridge.getMaterializedRootCount());
      int index = ((Integer) next.invoke(bridge, Integer.valueOf(0), Integer.valueOf(count))).intValue();
      for (Integer marked : expected) {
         assertEquals(marked.intValue(), index);
         index = ((Integer) next.invoke(bridge, Integer.valueOf(index + 1), Integer.valueOf(count))).intValue();
      }
      assertEquals(-1, index);
      int before = bridge.getMaterializedCount();
      TreeItem[] actual = (TreeItem[]) collect.invoke(viewer);
      assertEquals(expected.size(), actual.length);
      for (int i = 0; i < actual.length; i++) {
         int row = expected.get(i).intValue();
         assertSame(tree.getItem(row), actual[i]);
         assertSame(roots[row], actual[i].getData());
      }
      assertEquals("walking materialized roots must not materialize unread rows", before, //$NON-NLS-1$
            bridge.getMaterializedCount());
      assertEquals(expected.size(), bridge.getMaterializedRootCount());
   }

   /**
    * A failed parent ordering leaves its deferred rows pending. When filling another
    * parent later re-enters the first one, retiring earlier requests must not skip
    * a subsequent request belonging to the still-active outer drain.
    * Observe the actual JFace replacement call, independent of filtered child probes.
    */
   @Test
   public void nestedDeferredDrainRetainsLaterNativeRequests() throws Exception {
      assertNestedDeferredDrain(false);
      assertNestedDeferredDrain(true);
   }

   private void assertNestedDeferredDrain(boolean filtered) throws Exception {
      ReplacementObservedViewer viewer = (ReplacementObservedViewer) viewer(SWT.VIRTUAL, 2, 3, true);
      // Keep the original model order; exercise both provider child-probe paths.
      viewer.setComparator(null);
      viewer.resetFilters();
      if (filtered) {
         viewer.addFilter(new ViewerFilter() {
            @Override
            public boolean select(Viewer changed, Object parent, Object element) {
               return true;
            }
         });
      }
      Integer[] roots = Model.roots(2);
      viewer.setInputXViewer(roots);
      Tree tree = viewer.getTree();
      XViewerViewportContentProvider bridge =
            (XViewerViewportContentProvider) viewer.getContentProvider();
      // Explicit requests on a real, unopened SWT tree: no paint/scroll event can
      // accidentally deliver the missing child before the regression assertion.
      assertEquals(2, tree.getItemCount());
      bridge.updateElement(viewer.getInput(), 0);
      bridge.updateElement(viewer.getInput(), 1);
      TreeItem rootA = tree.getItem(0);
      TreeItem rootB = tree.getItem(1);
      assertSame(roots[0], rootA.getData());
      assertSame(roots[1], rootB.getData());
      viewer.setChildCount(roots[0], 3);
      viewer.setChildCount(roots[1], 3);
      assertEquals(3, rootA.getItemCount());
      assertEquals(3, rootB.getItemCount());
      assertTrue(!rootA.getExpanded() && !rootB.getExpanded());
      Model model = (Model) bridge.getDelegate();
      java.lang.reflect.Method invalidate =
            XViewerViewportContentProvider.class.getDeclaredMethod("invalidate"); //$NON-NLS-1$
      invalidate.setAccessible(true);
      invalidate.invoke(bridge);

      IllegalStateException rejected = new IllegalStateException("first B ordering rejected"); //$NON-NLS-1$
      boolean[] failB = {true}, queuedA = {false}, nested = {false};
      List<Integer> delivered = new ArrayList<>();
      model.beforeChildren = parent -> {
         if (roots[1].equals(parent) && failB[0]) {
            failB[0] = false;
            bridge.updateElement(roots[1], 0);
            throw rejected;
         }
         if (roots[0].equals(parent) && !queuedA[0]) {
            queuedA[0] = true;
            bridge.updateElement(roots[0], 0);
            bridge.updateElement(roots[0], 1);
         }
      };
      try {
         try {
            bridge.updateElement(roots[1], 2);
            org.junit.Assert.fail("first ordering must fail"); //$NON-NLS-1$
         } catch (IllegalStateException expected) {
            assertSame(rejected, expected);
         }
         viewer.beforeReplace = element -> {
            if (element instanceof Integer && ((Integer) element).intValue() >= 2) {
               Integer id = (Integer) element;
               // Repeated native requests remain legal; compare first deliveries.
               if (!delivered.contains(id)) {
                  delivered.add(id);
               }
               if (id.intValue() == 2 && !nested[0]) {
                  nested[0] = true;
                  bridge.updateElement(roots[1], 1);
               }
            }
         };
         bridge.updateElement(roots[0], 2);
         assertTrue("outer ordering queued A0 and A1", queuedA[0]); //$NON-NLS-1$
         assertTrue("nested parent ordering ran", nested[0]); //$NON-NLS-1$
         assertTrue("deferred B0 delivered: " + delivered, delivered.contains(Integer.valueOf(5))); //$NON-NLS-1$
         assertTrue("immediate B1 delivered: " + delivered, delivered.contains(Integer.valueOf(6))); //$NON-NLS-1$
         assertTrue("deferred A1 not lost after nested removal: " + delivered, //$NON-NLS-1$
               delivered.contains(Integer.valueOf(3)));
         assertTrue("immediate A2 delivered: " + delivered, delivered.contains(Integer.valueOf(4))); //$NON-NLS-1$
         assertEquals("ordered first deliveries (filtered=" + filtered + ")", //$NON-NLS-1$ //$NON-NLS-2$
               List.of(Integer.valueOf(2), Integer.valueOf(5), Integer.valueOf(6),
                     Integer.valueOf(3), Integer.valueOf(4)), delivered);
      } finally {
         model.beforeChildren = null;
         viewer.beforeReplace = null;
      }
      // The observer forwards to the actual native JFace replacement. Check its
      // resulting row data only after asserting delivery, never to cause delivery.
      assertSame(Integer.valueOf(3), rootA.getItem(1).getData());
      assertSame(Integer.valueOf(5), rootB.getItem(0).getData());
      tree.dispose();
   }

   @Test
   public void cachedOrderRetriesUnvisitedDeferredRowsAfterReplacementFailure() throws Exception {
      assertCachedOrderRetry(false);
      assertCachedOrderRetry(true);
   }

   private void assertCachedOrderRetry(boolean filtered) throws Exception {
      ReplacementObservedViewer viewer = (ReplacementObservedViewer) viewer(SWT.VIRTUAL, 2, 3, true);
      viewer.setComparator(null);
      viewer.resetFilters();
      if (filtered) {
         viewer.addFilter(new ViewerFilter() {
            @Override
            public boolean select(Viewer changed, Object parent, Object element) {
               return true;
            }
         });
      }
      Integer[] roots = Model.roots(2);
      viewer.setInputXViewer(roots);
      Tree tree = viewer.getTree();
      XViewerViewportContentProvider bridge =
            (XViewerViewportContentProvider) viewer.getContentProvider();
      assertEquals(2, tree.getItemCount());
      bridge.updateElement(viewer.getInput(), 0);
      TreeItem rootA = tree.getItem(0);
      assertSame(roots[0], rootA.getData());
      viewer.setChildCount(roots[0], 3);
      assertEquals(3, rootA.getItemCount());
      assertTrue(!rootA.getExpanded());
      Model model = (Model) bridge.getDelegate();
      java.lang.reflect.Method invalidate =
            XViewerViewportContentProvider.class.getDeclaredMethod("invalidate"); //$NON-NLS-1$
      invalidate.setAccessible(true);
      invalidate.invoke(bridge);

      IllegalStateException rejected = new IllegalStateException("first replacement rejected"); //$NON-NLS-1$
      int[] orderings = {0};
      boolean[] rejectFirst = {true};
      List<Integer> delivered = new ArrayList<>();
      model.beforeChildren = parent -> {
         if (roots[0].equals(parent) && ++orderings[0] == 1) {
            bridge.updateElement(roots[0], 0);
            bridge.updateElement(roots[0], 1);
         }
      };
      viewer.beforeReplace = element -> {
         if (element instanceof Integer) {
            Integer id = (Integer) element;
            if (id.intValue() == 2 && rejectFirst[0]) {
               rejectFirst[0] = false;
               throw rejected;
            }
            if (id.intValue() >= 2 && !delivered.contains(id)) {
               delivered.add(id);
            }
         }
      };
      try {
         try {
            bridge.updateElement(roots[0], 2);
            org.junit.Assert.fail("first replacement must fail"); //$NON-NLS-1$
         } catch (IllegalStateException expected) {
            assertSame(rejected, expected);
         }
         assertTrue("failed drain did not deliver later rows", delivered.isEmpty()); //$NON-NLS-1$
         assertEquals(1, orderings[0]);
         // No invalidation, refresh or event pump: the cached order must resume
         // the retained A1 before the new A2, without reordering the model.
         bridge.updateElement(roots[0], 2);
         assertEquals("cached-order retry (filtered=" + filtered + ")", //$NON-NLS-1$ //$NON-NLS-2$
               List.of(Integer.valueOf(3), Integer.valueOf(4)), delivered);
         assertEquals("retry must not reorder the parent", 1, orderings[0]); //$NON-NLS-1$
      } finally {
         model.beforeChildren = null;
         viewer.beforeReplace = null;
      }
      assertSame(Integer.valueOf(3), rootA.getItem(1).getData());
      assertSame(Integer.valueOf(4), rootA.getItem(2).getData());
      tree.dispose();
   }

   private static String state(XViewer viewer) {
      Tree tree = viewer.getTree();
      StringBuilder s = new StringBuilder();
      s.append(((org.eclipse.jface.viewers.IStructuredSelection) viewer.getSelection()).toList());
      s.append('|').append(java.util.Arrays.asList(viewer.getExpandedElements()));
      s.append('|').append(visibleTopItem(tree).getText(0));
      s.append('|').append(viewer.getStatusLabel().getText());
      for (int i = 0; i < 8; i++) {
         s.append('|').append(tree.getItem(i).getText(0)).append(tree.getItem(i).getExpanded());
      }
      return s.toString();
   }

   /**
    * The row actually shown at the top of the tree. SWT GTK's {@code Tree.getTopItem()} answers the selected row
    * instead while the vertical adjustment still equals the value its last {@code setTopItem()} cached
    * ({@code Tree._getCachedTopItem}): here, after {@code setTopItem(item 0)} on the unscrolled tree with row 4
    * selected, it returned row 4 while row 0 was at the top. On GTK3 the rows live in the tree view's bin window,
    * whose y = 0 is the first pixel row below the header, so the row there is hit-tested instead (GTK4 counts the
    * header in the same coordinates).
    */
   private static TreeItem visibleTopItem(Tree tree) {
      if (!"gtk".equals(SWT.getPlatform())) {
         return tree.getTopItem();
      }
      int x = tree.getColumn(0).getWidth() * 3 / 4;
      TreeItem item = tree.getItem(new org.eclipse.swt.graphics.Point(x, 1));
      if (item == null && tree.getHeaderVisible()) {
         item = tree.getItem(new org.eclipse.swt.graphics.Point(x, tree.getHeaderHeight() + 1));
      }
      assertTrue("no row at the top of the tree", item != null);
      return item;
   }

   /**
    * The root rows the tree shows now, read from its vertical scroll bar so that it holds whether the bar counts rows
    * (win32) or pixels (GTK): {top row, rows in a page rounded up}. For the million-node tree while it shows its
    * {@link #ROOTS} root rows only (all of one height); the count is not read from the tree, which on win32 walks the
    * rows.
    */
   private static int[] shownWindow(Tree tree) {
      org.eclipse.swt.widgets.ScrollBar bar = tree.getVerticalBar();
      long rows = ROOTS;
      long max = Math.max(1, bar.getMaximum());
      return new int[] {(int) (bar.getSelection() * rows / max), (int) ((bar.getThumb() * rows + max - 1) / max)};
   }

   /**
    * The root rows a native row request may be for now: {first, last}, read from the vertical scroll bar like
    * {@link #shownWindow(Tree)}. On GTK the bar counts pixels, and these are exactly the rows that meet the shown pixels
    * widened by {@link #GTK_PIXEL_CACHE_EXTRA} above and below (all {@link #ROOTS} root rows have one height while
    * requests are checked); no rounding slack is added. Elsewhere the bar counts rows, and these are the shown rows
    * plus {@link #WINDOW_SLACK} above and below, as they are also on GTK while the bar has no extent yet.
    */
   private static int[] requestableRows(Tree tree) {
      org.eclipse.swt.widgets.ScrollBar bar = tree.getVerticalBar();
      if (!"gtk".equals(SWT.getPlatform()) || bar.getMaximum() <= 0) { //$NON-NLS-1$
         int[] window = shownWindow(tree);
         return new int[] {window[0] - WINDOW_SLACK, window[0] + window[1] + WINDOW_SLACK};
      }
      long rows = ROOTS;
      long max = bar.getMaximum();
      long from = Math.max(0L, (long) bar.getSelection() - GTK_PIXEL_CACHE_EXTRA);
      long to = Math.min(max, (long) bar.getSelection() + bar.getThumb() + GTK_PIXEL_CACHE_EXTRA);
      // the band is the pixels [from, to): rows from the one holding pixel from to the one holding the band's end
      return new int[] {(int) (from * rows / max), (int) ((to * rows - 1) / max)};
   }

   /** SHA-256 of the control's own rendering (Control.print), independent of window occlusion. */
   static String pixels(org.eclipse.swt.widgets.Control control) {
      org.eclipse.swt.graphics.Point size = control.getSize();
      Image image = new Image(control.getDisplay(), size.x, size.y);
      org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(image);
      try {
         control.print(gc);
         org.eclipse.swt.graphics.ImageData data = image.getImageData();
         java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
         md.update(data.data);
         StringBuilder hex = new StringBuilder();
         for (byte b : md.digest()) {
            hex.append(String.format("%02x", b & 0xff));
         }
         return hex.toString();
      } catch (java.security.NoSuchAlgorithmException ex) {
         throw new IllegalStateException(ex);
      } finally {
         gc.dispose();
         image.dispose();
      }
   }

   @Test
   public void plainTreeKeepsCallerContentProvider() {
      XViewer viewer = viewer(SWT.NONE, 5, 1);
      assertTrue(viewer.getContentProvider() instanceof Model);
      viewer.setInputXViewer(Model.roots(5));
      assertSame(viewer.getTree().getItem(0).getData(), viewer.getTree().getItem(0).getData());
   }

   private static List<String> texts(Tree tree) {
      List<String> out = new ArrayList<>();
      for (int i = 0; i < tree.getItemCount(); i++) {
         TreeItem item = tree.getItem(i);
         out.add(item.getText(0));
         if (item.getExpanded()) {
            for (int j = 0; j < item.getItemCount(); j++) {
               out.add("  " + item.getItem(j).getText(0));
            }
         }
      }
      return out;
   }

   private void pump() {
      for (int i = 0; i < 10_000 && display.readAndDispatch(); i++) {
         // drain pending paint and async work
      }
   }

   private XViewer viewer(int style, int roots, int kids) {
      return viewer(style, roots, kids, false);
   }

   private XViewer viewer(int style, int roots, int kids, boolean observeReplacement) {
      Composite parent = new Composite(shell, SWT.NONE);
      parent.setLayout(new GridLayout(1, false));
      parent.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
      XViewerColumn name =
         new XViewerColumn("tt.name", "Name", 200, XViewerAlign.Left, true, SortDataType.String, false, null);
      XViewerFactory factory = new XViewerFactory("tt.viewport.test") {
         @Override
         public boolean isAdmin() {
            return false;
         }
      };
      factory.registerColumns(name);
      int treeStyle = style | SWT.MULTI | SWT.FULL_SELECTION;
      XViewer viewer = observeReplacement ? new ReplacementObservedViewer(parent, treeStyle, factory)
            : new XViewer(parent, treeStyle, factory);
      viewer.getTree().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
      viewer.setContentProvider(new Model(roots, kids));
      viewer.setLabelProvider(new Labels(viewer));
      viewer.setForcePend(true);
      return viewer;
   }

   /** Observe the exact provider-to-JFace replacement boundary without replacing SWT. */
   private static final class ReplacementObservedViewer extends XViewer {
      java.util.function.Consumer<Object> beforeReplace;

      ReplacementObservedViewer(Composite parent, int style, XViewerFactory factory) {
         super(parent, style, factory);
      }

      @Override
      public void replace(Object parent, int index, Object element) {
         if (beforeReplace != null) {
            beforeReplace.accept(element);
         }
         super.replace(parent, index, element);
      }
   }

   /** Integer ids: roots 0..R-1, child j of root r is R + r*K + j; no per-node objects beyond the ids. */
   static final class Model implements ITreeContentProvider {
      private final int roots;
      private final int kids;
      java.util.function.Consumer<Object> beforeChildren;

      Model(int roots, int kids) {
         this.roots = roots;
         this.kids = kids;
      }

      static Integer[] roots(int count) {
         Integer[] r = new Integer[count];
         for (int i = 0; i < count; i++) {
            r[i] = Integer.valueOf(i);
         }
         return r;
      }

      @Override
      public Object[] getElements(Object input) {
         return input instanceof List ? ((List<?>) input).toArray() : (Object[]) input;
      }

      @Override
      public Object[] getChildren(Object parent) {
         if (!(parent instanceof Integer)) {
            return getElements(parent);
         }
         if (beforeChildren != null) {
            beforeChildren.accept(parent);
         }
         int id = ((Integer) parent).intValue();
         if (id >= roots) {
            return new Object[0];
         }
         Object[] c = new Object[kids];
         for (int j = 0; j < kids; j++) {
            c[j] = Integer.valueOf(roots + id * kids + j);
         }
         return c;
      }

      @Override
      public Object getParent(Object element) {
         int id = ((Integer) element).intValue();
         return id < roots ? null : Integer.valueOf((id - roots) / kids);
      }

      @Override
      public boolean hasChildren(Object element) {
         return element instanceof Integer && ((Integer) element).intValue() < roots && kids > 0;
      }
   }

   static final class Labels extends XViewerLabelProvider {
      Labels(XViewer viewer) {
         super(viewer);
      }

      @Override
      public Image getColumnImage(Object element, XViewerColumn xCol, int columnIndex) {
         return null;
      }

      @Override
      public String getColumnText(Object element, XViewerColumn xCol, int columnIndex) {
         return "n" + element;
      }

      @Override
      public void addListener(ILabelProviderListener listener) {
         // stateless
      }

      @Override
      public void dispose() {
         // stateless
      }

      @Override
      public boolean isLabelProperty(Object element, String property) {
         return false;
      }

      @Override
      public void removeListener(ILabelProviderListener listener) {
         // stateless
      }
   }
}
