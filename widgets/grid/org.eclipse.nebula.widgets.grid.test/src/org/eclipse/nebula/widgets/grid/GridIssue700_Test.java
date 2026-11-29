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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * EclipseNebula/nebula#700: disposing the item a {@link GridEditor} edits, when the removal hides
 * the vertical scroll bar, laid the editor out on the half-removed item and failed in
 * {@code GridItem.getCellSize} with "Index out of bounds".
 */
public class GridIssue700_Test {

	private Display display;
	private Shell shell;

	@Before
	public void setUp() {
		display = Display.getDefault();
		shell = new Shell(display);
		shell.setSize(400, 400);
		shell.open();
	}

	@After
	public void tearDown() {
		shell.dispose();
	}

	@Test
	public void disposingTheEditedLastItemThatHidesTheScrollBar() {
		final Grid grid = new Grid(shell, SWT.V_SCROLL | SWT.H_SCROLL);
		new GridColumn(grid, SWT.NONE).setWidth(120);
		final int rows = 6;
		for (int i = 0; i < rows; i++) {
			new GridItem(grid, SWT.NONE).setText("row " + i);
		}
		// the tallest Grid that still needs the vertical scroll bar for all rows: one row less fits.
		// The bar shows below one threshold height, which a bisection finds; every probe lets the Grid
		// paint, where stock sizes its scroll bars (on GTK3 from the frame clock, see settle)
		int fits = 400;
		int needs = 20;
		grid.setBounds(10, 10, 200, fits);
		settle(grid);
		assertFalse("precondition: all rows fit at " + fits, grid.getVerticalBar().getVisible());
		while (fits - needs > 1) {
			final int height = (fits + needs) / 2;
			grid.setBounds(10, 10, 200, height);
			settle(grid);
			if (grid.getVerticalBar().getVisible()) {
				needs = height;
			} else {
				fits = height;
			}
		}
		grid.setBounds(10, 10, 200, needs);
		settle(grid);
		assertTrue("precondition: vertical scroll bar shown", grid.getVerticalBar().getVisible());

		final GridItem last = grid.getItem(rows - 1);
		final GridEditor editor = new GridEditor(grid);
		editor.grabHorizontal = true;
		final Text text = new Text(grid, SWT.NONE);
		editor.setEditor(text, last, 0);
		grid.showItem(last);
		settle(grid);

		last.dispose(); // threw IllegalArgumentException("Index out of bounds") before the fix
		// the paint after the removal hides the bar (stock sizes its bars there) and lays the editor out
		settle(grid);

		assertEquals(rows - 1, grid.getItemCount());
		assertFalse("the scroll bar was hidden by the removal", grid.getVerticalBar().getVisible());
		editor.layout();
		assertEquals("editor of the removed item is parked off screen", new Point(0, 0), text.getSize());
	}

	/*
	 * Lets the Grid paint once more. A readAndDispatch drain is not enough on GTK3: Control.update()
	 * only flushes X11 exposes and GTK paints from its frame clock after the queue ran empty, so the
	 * original mode (stock, which sizes its scroll bars in its paint) never showed the bar and the
	 * precondition failed at every height (GridTestUtil.awaitGridPaints).
	 */
	private void settle(final Grid grid) {
		final int paints = grid.paintPasses;
		grid.redraw();
		grid.update();
		GridTestUtil.awaitGridPaints(display, grid, paints + 1);
	}
}
