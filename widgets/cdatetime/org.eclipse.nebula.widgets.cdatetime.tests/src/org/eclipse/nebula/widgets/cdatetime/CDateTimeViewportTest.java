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
package org.eclipse.nebula.widgets.cdatetime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.eclipse.nebula.widgets.cdatetime.internal.HideWatch;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link CDateTimeViewport} on a display (docs/m3/every-widget, aspect H): the drop-down closes when the combo or an
 * ancestor hides, a hidden combo opens nothing, and a SIMPLE combo's picker refresh held while hidden runs once on show.
 */
public class CDateTimeViewportTest {

	private Display display;
	private Shell shell;
	private Composite holder;

	@Before
	public void setUp() {
		assumeTrue("viewport mode", CDateTimeViewport.ENABLED);
		display = Display.getDefault();
		shell = new Shell(display);
		shell.setLayout(new FillLayout());
		shell.setBounds(10, 10, 320, 320);
		holder = new Composite(shell, SWT.NONE);
		holder.setLayout(new FillLayout());
	}

	@After
	public void tearDown() {
		shell.dispose();
	}

	private CDateTime combo(int style) {
		CDateTime cdt = new CDateTime(holder, CDT.BORDER | style);
		shell.open();
		shell.layout(true, true);
		flush();
		return cdt;
	}

	private void flush() {
		for (int i = 0; i < 20; i++) {
			while (display.readAndDispatch()) {
				// drain
			}
		}
	}

	/*
	 * Waits until the combo has received at least the given number of actual native Paint events and then no further
	 * Paint for a quiet interval. GTK paints a reveal or a redraw through its frame clock, after readAndDispatch() has
	 * drained the queue and after update() has returned, so a drained queue does not mean that the pixels on the screen
	 * are current. No Paint is synthesized and no redraw is requested here.
	 */
	private void awaitNativePaint(CDateTime cdt, List<Rectangle> paints, int minimum, String message) {
		long started = System.nanoTime(), quietSince = started;
		int observed = paints.size();
		while (observed < minimum || System.nanoTime() - quietSince < 200_000_000L) {
			if (System.nanoTime() - started > 5_000_000_000L) {
				throw new AssertionError(message + ": observed " + paints.size() + " native Paint events, required " + minimum);
			}
			cdt.update();
			if (!display.readAndDispatch()) {
				try {
					Thread.sleep(5L);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					throw new AssertionError("interrupted awaiting native SWT.Paint", interrupted);
				}
			}
			if (paints.size() != observed) {
				observed = paints.size();
				quietSince = System.nanoTime();
			}
		}
	}

	private static List<Rectangle> recordPaints(CDateTime cdt) {
		List<Rectangle> paints = new ArrayList<>();
		cdt.addListener(SWT.Paint, e -> paints.add(new Rectangle(e.x, e.y, e.width, e.height)));
		return paints;
	}

	private static ImageData capture(CDateTime cdt) {
		Point size = cdt.getSize();
		Image image = new Image(cdt.getDisplay(), size.x, size.y);
		GC gc = new GC(cdt);
		gc.copyArea(image, 0, 0);
		gc.dispose();
		ImageData data = image.getImageData();
		image.dispose();
		return data;
	}

	private static int[] pixels(ImageData data) {
		int[] out = new int[data.width * data.height];
		for (int y = 0; y < data.height; y++) {
			data.getPixels(0, y, data.width, out, y * data.width);
		}
		return out;
	}

	/* on a mismatch, keeps both images as PNG under -Dm3.test.pixels.dir, when it is set */
	private static void savePixels(String name, ImageData expected, ImageData actual) {
		String dir = System.getProperty("m3.test.pixels.dir");
		if (dir == null) {
			return;
		}
		try {
			ImageLoader loader = new ImageLoader();
			loader.data = new ImageData[] { expected };
			loader.save(dir + "/pixels-" + name + "-expected.png", SWT.IMAGE_PNG);
			loader.data = new ImageData[] { actual };
			loader.save(dir + "/pixels-" + name + "-actual.png", SWT.IMAGE_PNG);
		} catch (RuntimeException e) {
			// a diagnostic only: the assertion that follows reports the mismatch
		}
	}

	@Test
	public void hidingTheComboClosesItsDropDown() {
		CDateTime cdt = combo(CDT.DROP_DOWN);
		cdt.setOpen(true);
		flush();
		assertTrue("open", cdt.isOpen());
		cdt.setVisible(false);
		flush();
		assertFalse("closed by the hide", cdt.isOpen());
		assertEquals(1, cdt.viewport.closes);
	}

	@Test
	public void hidingAnAncestorClosesItsDropDown() {
		CDateTime cdt = combo(CDT.DROP_DOWN);
		cdt.setOpen(true);
		flush();
		assertTrue("open", cdt.isOpen());
		holder.setVisible(false);
		flush();
		assertFalse("closed by the ancestor's hide", cdt.isOpen());
		assertEquals(1, cdt.viewport.closes);
		assertFalse("no ancestor watch while closed", cdt.viewport.isWatching());
	}

	@Test
	public void aHiddenComboOpensNothing() {
		CDateTime cdt = combo(CDT.DROP_DOWN);
		holder.setVisible(false);
		cdt.setOpen(true);
		flush();
		assertFalse("not open", cdt.isOpen());
		assertEquals(1, cdt.viewport.refused);
		holder.setVisible(true);
		flush();
		cdt.setOpen(true);
		flush();
		assertTrue("opens once shown", cdt.isOpen());
		cdt.setOpen(false);
	}

	@Test
	public void simplePickerRefreshHeldWhileHiddenRunsOnceOnShow() {
		CDateTime cdt = combo(CDT.SIMPLE);
		List<Rectangle> paints = recordPaints(cdt);
		Calendar calendar = Calendar.getInstance();
		calendar.add(Calendar.MONTH, -14);
		Date then = calendar.getTime();
		holder.setVisible(false);
		cdt.setSelection(then);
		flush();
		assertTrue("refresh held while hidden: " + cdt.viewport.held, cdt.viewport.held > 0);
		assertEquals("nothing caught up while hidden", 0, cdt.viewport.caughtUp);
		/*
		 * The catch-up count in the first Paint of the combo after the reveal: when that Paint is dispatched (display
		 * filters run before every listener) and when the picker is painted in it (its own cwt Paint listener).
		 */
		int[] passes = { 0 };
		int[] atFirstPaint = { -1, -1 };
		Listener paintStarts = e -> {
			if (e.widget == cdt && passes[0]++ == 0) {
				atFirstPaint[0] = cdt.viewport.caughtUp;
			}
		};
		Listener pickerPainted = e -> {
			if (passes[0] == 1 && atFirstPaint[1] < 0) {
				atFirstPaint[1] = cdt.viewport.caughtUp;
			}
		};
		display.addFilter(SWT.Paint, paintStarts);
		cdt.picker.addListener(SWT.Paint, pickerPainted);
		try {
			paints.clear();
			holder.setVisible(true);
			awaitNativePaint(cdt, paints, 1, "the revealed combo did not paint");
		} finally {
			display.removeFilter(SWT.Paint, paintStarts);
			cdt.picker.removeListener(SWT.Paint, pickerPainted);
		}
		assertEquals("caught up once", 1, cdt.viewport.caughtUp);
		assertEquals("the first paint after the reveal painted the caught-up picker", 1, atFirstPaint[1]);
		if (HideWatch.PART_VISIBLE >= 0) {
			// SWT.PartVisible tells the combo of the reveal before any paint; stock SWT tells it with the first paint
			assertEquals("caught up before the first paint after the reveal", 1, atFirstPaint[0]);
		}
		ImageData shownImage = capture(cdt);
		int[] shown = pixels(shownImage);
		cdt.m3RefreshPicker(); // the stock refresh of the same state
		int before = paints.size();
		cdt.redraw(0, 0, cdt.getSize().x, cdt.getSize().y, true);
		awaitNativePaint(cdt, paints, before + 1, "the stock refresh did not paint");
		ImageData stockImage = capture(cdt);
		int[] stock = pixels(stockImage);
		if (!Arrays.equals(stock, shown)) {
			savePixels("cdatetime-held-refresh-reveal", stockImage, shownImage);
		}
		assertArrayEquals("pixels equal a stock refresh", stock, shown);
		assertEquals("caught up only once", 1, cdt.viewport.caughtUp);
	}
}
