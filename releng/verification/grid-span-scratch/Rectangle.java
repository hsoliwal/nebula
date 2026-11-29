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
    public boolean contains(int column, int row) {
        return column >= x && row >= y
                && (long) column < (long) x + width
                && (long) row < (long) y + height;
    }
}
