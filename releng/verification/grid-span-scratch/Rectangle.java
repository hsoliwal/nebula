/* SPDX-License-Identifier: EPL-2.0 */
package org.eclipse.swt.graphics;

/** Test-only SWT Rectangle stand-in: never packaged with production Grid. */
public final class Rectangle {
    public final int x, y, width, height;
    public Rectangle(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }
    // Match SWT Rectangle's structural equality; identity-only stubs hide
    // stale-cache defects in List.remove(Object).
    @Override public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof Rectangle r)) return false;
        return x == r.x && y == r.y && width == r.width && height == r.height;
    }
    @Override public int hashCode() {
        int h = x;
        h = 31 * h + y;
        h = 31 * h + width;
        return 31 * h + height;
    }
    public boolean contains(int column, int row) {
        return column >= x && row >= y
                && (long) column < (long) x + width
                && (long) row < (long) y + height;
    }
}
