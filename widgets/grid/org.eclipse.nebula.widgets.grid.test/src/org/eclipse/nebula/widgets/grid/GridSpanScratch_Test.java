/*******************************************************************************
 * Copyright (c) 2026 Synexia and contributors.
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.nebula.widgets.grid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.Test;

/** Contract checks for reusing span plans inside the original native Grid owner. */
public final class GridSpanScratch_Test {

    @Test
    public void resetReusesTheListWithoutLeakingPriorSpans() {
        final GridCellSpanManager plan = new GridCellSpanManager();
        final List<Rectangle> retained = plan.listOfCellSpanRectangles;
        for (int frame = 0; frame < 10_000; frame++) {
            plan.addCellSpanInfo(10, 20, 2, 2);
            assertTrue(plan.skipCell(11, 21));
            assertTrue(plan.lastUsedCellSpanRectangle != null);
            plan.resetForPaint();
            assertSame("same parent-owned backing List every frame", retained,
                    plan.listOfCellSpanRectangles);
            assertEquals("no stale rectangle references after repaint", 0, retained.size());
            assertNull(plan.lastUsedCellSpanRectangle);
            assertFalse("old coordinates must not suppress a future cell", plan.skipCell(11, 21));
        }
        plan.addCellSpanInfo(2, 3, 0, 0);
        assertTrue(plan.skipCell(2, 3));
        plan.consumeCell(2, 3);
        assertEquals("consume preserves the original span contract", 0, retained.size());
    }
    @Test
    public void indexedSpanSearchKeepsFirstMatchAndEmptyCellContract() {
        final GridCellSpanManager plan = new GridCellSpanManager();
        for (int row = 0; row < 100; row++) {
            for (int column = 0; column < 100; column++) {
                assertFalse("empty paint lane cannot hide a cell", plan.skipCell(column, row));
            }
        }
        plan.addCellSpanInfo(3, 4, 3, 3);
        final Rectangle first = plan.listOfCellSpanRectangles.get(0);
        plan.addCellSpanInfo(4, 5, 1, 1);
        assertTrue(plan.skipCell(4, 5));
        assertSame("overlapping spans retain the original first-match order",
                first, plan.lastUsedCellSpanRectangle);
        assertFalse(plan.skipCell(100, 100));
        plan.resetForPaint();
        assertFalse("reused span plan does not inherit previous-cell hits", plan.skipCell(4, 5));
        assertEquals(0, plan.listOfCellSpanRectangles.size());
    }


    @Test
    public void consumedHitDoesNotMaskNewOverlappingSpan() {
        final GridCellSpanManager plan = new GridCellSpanManager();
        final List<Rectangle> backing = plan.listOfCellSpanRectangles;
        plan.addCellSpanInfo(10, 20, 1, 1);
        final Rectangle old = backing.get(0);
        assertTrue(plan.skipCell(11, 21));
        assertSame(old, plan.lastUsedCellSpanRectangle);
        plan.consumeCell(11, 21);
        assertTrue("old span consumed", backing.isEmpty());
        assertNull("consumed last-hit must be retired", plan.lastUsedCellSpanRectangle);
        plan.addCellSpanInfo(11, 21, 0, 0);
        final Rectangle replacement = backing.get(0);
        assertNotSame("replacement is a different geometry owner", old, replacement);
        // No intervening lookup: old cached hit must not suppress new consumption.
        plan.consumeCell(11, 21);
        assertTrue("new overlapping span consumed", backing.isEmpty());
        assertSame("paint-local backing List retains one identity", backing,
                plan.listOfCellSpanRectangles);
    }

    @Test
    public void nestedPaintPlansNeverAliasAndReleaseInEitherOrder() throws Exception {
        final Shell shell = new Shell(Display.getDefault());
        try {
            final Grid grid = new Grid(shell, SWT.NONE);
            final Method acquire = Grid.class.getDeclaredMethod("acquireSpanScratch");
            final Method release = Grid.class.getDeclaredMethod("releaseSpanScratch", GridCellSpanManager.class);
            acquire.setAccessible(true);
            release.setAccessible(true);

            final GridCellSpanManager first = (GridCellSpanManager) acquire.invoke(grid);
            final GridCellSpanManager second = (GridCellSpanManager) acquire.invoke(grid);
            final GridCellSpanManager nested = (GridCellSpanManager) acquire.invoke(grid);
            assertNotSame("body and pinned row plans must not alias", first, second);
            assertNotSame("nested native paints must not corrupt body spans", first, nested);
            assertNotSame("nested native paints must not corrupt pinned spans", second, nested);

            first.addCellSpanInfo(1, 2, 1, 1);
            second.addCellSpanInfo(3, 4, 1, 1);
            nested.addCellSpanInfo(5, 6, 1, 1);
            assertTrue(first.skipCell(1, 2));
            assertTrue(second.skipCell(3, 4));
            assertTrue(nested.skipCell(5, 6));

            release.invoke(grid, nested);
            assertFalse("releasing an overflow plan must not clear a busy original plan",
                    first.listOfCellSpanRectangles.isEmpty());
            release.invoke(grid, second);
            release.invoke(grid, first);

            final GridCellSpanManager nextBody = (GridCellSpanManager) acquire.invoke(grid);
            final GridCellSpanManager nextPinned = (GridCellSpanManager) acquire.invoke(grid);
            assertSame("steady body paint reuses its original scratch", first, nextBody);
            assertSame("steady pinned paint reuses its original scratch", second, nextPinned);
            assertFalse("body cannot inherit a previous frame span", nextBody.skipCell(1, 2));
            assertFalse("pinned cannot inherit a previous frame span", nextPinned.skipCell(3, 4));
            release.invoke(grid, nextPinned);
            release.invoke(grid, nextBody);
        } finally {
            shell.dispose();
        }
    }
}
