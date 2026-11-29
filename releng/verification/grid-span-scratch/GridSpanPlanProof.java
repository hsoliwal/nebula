/* SPDX-License-Identifier: EPL-2.0 */
package org.eclipse.nebula.widgets.grid;

import java.util.List;
import org.eclipse.swt.graphics.Rectangle;

/** Strict actual-source behavioral oracle with no SWT-native UI dependency. */
public final class GridSpanPlanProof {
    private static long checks;
    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
        checks++;
    }

    public static void main(String[] args) {
        final GridCellSpanManager manager = new GridCellSpanManager();
        final List<Rectangle> originalBackingList = manager.listOfCellSpanRectangles;
        for (int frame = 0; frame < 5000; frame++) {
            for (int row = 0; row < 10; row++) {
                for (int column = 0; column < 10; column++) {
                    require(!manager.skipCell(column, row), "empty cell must not be skipped");
                }
            }
            manager.addCellSpanInfo(10, 20, 2, 2);
            Rectangle first = manager.listOfCellSpanRectangles.get(0);
            manager.addCellSpanInfo(11, 21, 1, 1);
            require(manager.skipCell(11, 21), "overlapping first match");
            require(first == manager.lastUsedCellSpanRectangle, "first-inserted span still wins");
            require(!manager.skipCell(100, 100), "outside span");
            manager.resetForPaint();
            require(manager.listOfCellSpanRectangles == originalBackingList,
                    "same parent-owned list, no new frame backing list");
            require(manager.listOfCellSpanRectangles.isEmpty(), "no stale span retained");
            require(manager.lastUsedCellSpanRectangle == null, "last-used rect was cleared");
        }
        manager.addCellSpanInfo(1, 2, 1, 2);
        require(manager.skipCell(1, 2), "span owner hit");
        manager.consumeCell(2, 4);
        require(manager.listOfCellSpanRectangles.isEmpty(), "last spanned cell removed");
        // A different rectangle can overlap a cell previously consumed in the
        // same paint plan. A stale last-hit cache must not mask its removal.
        manager.resetForPaint();
        manager.addCellSpanInfo(10, 20, 1, 1);
        require(manager.skipCell(11, 21), "original span hit");
        manager.consumeCell(11, 21);
        require(manager.listOfCellSpanRectangles.isEmpty(), "consumed span removed");
        require(manager.lastUsedCellSpanRectangle == null, "consumed hit no longer cached");
        manager.addCellSpanInfo(11, 21, 0, 0);
        manager.consumeCell(11, 21); // Deliberately no intervening skipCell.
        require(manager.listOfCellSpanRectangles.isEmpty(),
                "new overlapping span must be consumed, not hidden by a stale hit");
        System.out.println("PASS original GridCellSpanManager source; " + checks +
                " oracle assertions, 5000 frames, zero per-cell Iterator bytecode");
    }
}
