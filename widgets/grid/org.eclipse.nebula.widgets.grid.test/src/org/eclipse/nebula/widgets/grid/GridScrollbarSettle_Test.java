/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/
package org.eclipse.nebula.widgets.grid;

import static org.junit.Assert.assertEquals;

import java.util.Random;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.ScrollBar;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Arithmetic scroll bar settling must end in the state of the measured two-pass algorithm: the
 * same visibility, maximum, thumb and selection for both bars, across a resize sweep that crosses
 * both thresholds, with no more visibility toggles.
 */
public class GridScrollbarSettle_Test {

	private Display display;
	/*
	 * one shell per Grid: Grid settles its bars when it paints, so neither may cover the other
	 * (overlapping, the covered Grid never painted and kept the bars of its previous size)
	 */
	private Shell shell, measuredShell;

	@Before
	public void setUp() {
		display = Display.getDefault();
		// the measured Grid is the reference; the settling Grid under test opens last, on top (on X11
		// without a window manager both shells open at the same place), and is painted by the
		// platform only (GridTestUtil.settleAsPainted)
		measuredShell = new Shell(display);
		measuredShell.setSize(800, 700);
		measuredShell.open();
		shell = new Shell(display);
		shell.setSize(800, 700);
		shell.open();
	}

	@After
	public void tearDown() {
		shell.dispose();
		measuredShell.dispose();
	}

	@Test
	public void resizeSweepMatchesTheTwoPassAlgorithm() {
		final Grid settled = grid(shell, true);
		final Grid measured = grid(measuredShell, false);
		final Random random = new Random(5L);
		for (int i = 0; i < 300; i++) {
			// around both thresholds: content is 6 x 80 = 480 wide and 30 rows high
			final int w = 380 + random.nextInt(200);
			final int h = 400 + random.nextInt(300);
			settled.setSize(w, h);
			measured.setSize(w, h);
			settle(measured, settled);
			assertBars("size " + w + "x" + h, measured.getVerticalBar(), settled.getVerticalBar());
			assertBars("size " + w + "x" + h, measured.getHorizontalBar(), settled.getHorizontalBar());
		}
	}

	private static void assertBars(final String msg, final ScrollBar expected, final ScrollBar actual) {
		assertEquals(msg + " visible", java.lang.Boolean.valueOf(expected.getVisible()), java.lang.Boolean.valueOf(actual.getVisible()));
		if (expected.getVisible()) {
			assertEquals(msg + " max", expected.getMaximum(), actual.getMaximum());
			assertEquals(msg + " thumb", expected.getThumb(), actual.getThumb());
			assertEquals(msg + " selection", expected.getSelection(), actual.getSelection());
		}
	}

	private static Grid grid(final Shell shell, final boolean settleScrollbars) {
		final Grid grid = new Grid(shell, SWT.V_SCROLL | SWT.H_SCROLL);
		grid.settleScrollbars = settleScrollbars;
		grid.setHeaderVisible(true);
		for (int c = 0; c < 6; c++) {
			new GridColumn(grid, SWT.NONE).setWidth(80);
		}
		for (int r = 0; r < 30; r++) {
			new GridItem(grid, SWT.NONE).setText("row " + r);
		}
		return grid;
	}

	/*
	 * Both Grids painted after the resize. win32: a redraw, update and readAndDispatch drain paints
	 * both, as before. GTK3: update() paints nothing and the frame clock paints after the drain
	 * returned; on X11 without a window manager both shells open at the same place, so the covered
	 * reference never painted, and the original mode (stock sizes its bars in its paint) compared
	 * bars of earlier sizes. There the Grid under test gets the platform's paints only, and the
	 * reference is painted as a shown Grid would be (GridTestUtil.settleAsPainted).
	 */
	private void settle(final Grid reference, final Grid candidate) {
		if (!"gtk".equals(SWT.getPlatform())) {
			for (final Grid grid : new Grid[] { candidate, reference }) {
				grid.redraw();
				grid.update();
				while (display.readAndDispatch()) {
					// drain
				}
			}
			return;
		}
		GridTestUtil.settleAsPainted(display, new Grid[] { reference }, new Grid[] { candidate });
	}
}
