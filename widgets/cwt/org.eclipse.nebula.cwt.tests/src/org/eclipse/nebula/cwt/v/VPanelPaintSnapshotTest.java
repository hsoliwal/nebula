/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *******************************************************************************/
package org.eclipse.nebula.cwt.v;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The reusable child paint snapshot belongs to the VPanel being painted, not to
 * the VPanelPainter that several panels may share (nebula #231, head
 * 33b314f20238). The painter keeps the exact VPanel / ArrayList admission, the
 * 256-child bound and the public getChildren() fallback. A panel lends its
 * cleared snapshot to one paint at a time and keeps none once it is disposed.
 * The package hooks are looked up reflectively so that this class also runs,
 * and fails, against a VPanel that has no snapshot. No input is posted; the
 * shell is opened only so that the children of the order tests really paint.
 */
public class VPanelPaintSnapshotTest {

	private static final VLayout FIXED = new VLayout() {
		@Override
		protected Point computeSize(VPanel panel, int wHint, int hHint, boolean flushCache) {
			return new Point(240, 120);
		}

		@Override
		protected void layout(VPanel panel, boolean flushCache) {
			// children keep the bounds the test gives them
		}
	};

	private Display display;
	private Shell shell;
	private VCanvas canvas;
	private Image image;
	private GC gc;

	@Before
	public void setUp() {
		display = Display.getDefault();
		shell = new Shell(display);
		shell.setLayout(new FillLayout());
		canvas = new VCanvas(shell, SWT.NONE);
		shell.setSize(240, 120);
		image = new Image(display, 240, 120);
		gc = new GC(image);
	}

	@After
	public void tearDown() {
		gc.dispose();
		image.dispose();
		shell.dispose();
	}

	@Test
	public void panelsSharingOnePainterKeepTheirOwnSnapshots() throws Exception {
		VPanelPainter painter = new VPanelPainter();
		VPanel small = panel(painter, 64);
		VPanel large = panel(painter, 128);
		for (int i = 0; i < 3; i++) {
			painter.paintContent(small, event());
			painter.paintContent(large, event());
		}
		VControl[] smallSnapshot = borrow(small, 64);
		VControl[] largeSnapshot = borrow(large, 128);
		assertCleared(smallSnapshot, 64);
		assertCleared(largeSnapshot, 128);
		giveBack(small, smallSnapshot);
		giveBack(large, largeSnapshot);
		for (int i = 0; i < 3; i++) {
			painter.paintContent(small, event());
			painter.paintContent(large, event());
		}
		assertSame("the small panel paints with its own snapshot", smallSnapshot, borrow(small, 64));
		assertSame("the large panel paints with its own snapshot", largeSnapshot, borrow(large, 128));
	}

	@Test
	public void disposedPanelKeepsNoSnapshot() throws Exception {
		VPanelPainter painter = new VPanelPainter();
		VPanel panel = panel(painter, 8);
		painter.paintContent(panel, event());
		assertCleared(borrow(panel, 8), 8);
		painter.paintContent(panel, event());
		panel.dispose();
		assertNull("a disposed panel lends no snapshot", borrow(panel, 8));
		giveBack(panel, new VControl[8]);
		assertNull("a disposed panel takes no snapshot back", borrow(panel, 8));
	}

	@Test
	public void childPaintFailureLeavesTheSnapshotCleared() throws Exception {
		shell.open();
		VPanelPainter painter = new VPanelPainter();
		List<String> painted = new ArrayList<>();
		VPanel panel = paintedPanel(painter, "c", 3, painted);
		panel.getChildren()[1].addListener(SWT.Paint, e -> {
			throw new IllegalStateException("child paint failure");
		});
		try {
			painter.paintContent(panel, event());
			fail("a child paint failure reaches the caller");
		} catch (IllegalStateException expected) {
			// the original painter does not catch child failures either
		}
		assertEquals(Arrays.asList("c0", "c1"), painted);
		assertCleared(borrow(panel, 3), 3);
	}

	@Test
	public void nestedPaintOfAnotherPanelKeepsTheOuterOrder() {
		shell.open();
		VPanelPainter painter = new VPanelPainter();
		List<String> painted = new ArrayList<>();
		VPanel outer = paintedPanel(painter, "a", 3, painted);
		VPanel inner = paintedPanel(painter, "b", 3, painted);
		outer.getChildren()[0].addListener(SWT.Paint, e -> painter.paintContent(inner, event()));
		painter.paintContent(outer, event());
		assertEquals(Arrays.asList("a0", "b0", "b1", "b2", "a1", "a2"), painted);
	}

	@Test
	public void reentrantPaintOfTheSamePanelKeepsBothPasses() {
		shell.open();
		VPanelPainter painter = new VPanelPainter();
		List<String> painted = new ArrayList<>();
		VPanel panel = paintedPanel(painter, "a", 3, painted);
		boolean[] nested = { false };
		panel.getChildren()[1].addListener(SWT.Paint, e -> {
			if (!nested[0]) {
				nested[0] = true;
				painter.paintContent(panel, event());
			}
		});
		painter.paintContent(panel, event());
		assertEquals(Arrays.asList("a0", "a1", "a0", "a1", "a2", "a2"), painted);
	}

	@Test
	public void childrenChangedDuringPaintTakeEffectOnTheNextPaint() {
		shell.open();
		VPanelPainter painter = new VPanelPainter();
		List<String> painted = new ArrayList<>();
		VPanel panel = paintedPanel(painter, "a", 3, painted);
		VControl last = panel.getChildren()[2];
		panel.getChildren()[0].addListener(SWT.Paint, e -> panel.removeChild(last));
		painter.paintContent(panel, event());
		painter.paintContent(panel, event());
		assertEquals(Arrays.asList("a0", "a1", "a2", "a0", "a1"), painted);
	}

	@Test
	public void panelSubclassKeepsItsGetChildrenOverride() {
		shell.open();
		VPanelPainter painter = new VPanelPainter();
		List<String> painted = new ArrayList<>();
		VPanel reversed = new VPanel(canvas.getPanel(), SWT.NONE) {
			@Override
			public VControl[] getChildren() {
				VControl[] children = super.getChildren();
				Collections.reverse(Arrays.asList(children));
				return children;
			}
		};
		reversed.setLayout(FIXED);
		reversed.setPainter(painter);
		for (int i = 0; i < 3; i++) {
			new VLabel(reversed, SWT.NONE);
		}
		record(reversed, "r", painted);
		painter.paintContent(reversed, event());
		assertEquals(Arrays.asList("r2", "r1", "r0"), painted);
	}

	private VPanel panel(VPanelPainter painter, int children) {
		VPanel panel = new VPanel(canvas.getPanel(), SWT.NONE);
		panel.setLayout(FIXED);
		panel.setPainter(painter);
		for (int i = 0; i < children; i++) {
			new VLabel(panel, SWT.NONE);
		}
		return panel;
	}

	private VPanel paintedPanel(VPanelPainter painter, String prefix, int children, List<String> painted) {
		VPanel panel = panel(painter, children);
		record(panel, prefix, painted);
		return panel;
	}

	private static void record(VPanel panel, String prefix, List<String> painted) {
		panel.setBounds(0, 0, 240, 120);
		VControl[] children = panel.children.toArray(new VControl[0]);
		for (int i = 0; i < children.length; i++) {
			String name = prefix + i;
			children[i].setBounds(10 * i, 0, 10, 10);
			children[i].addListener(SWT.Paint, e -> painted.add(name));
		}
	}

	private Event event() {
		Event event = new Event();
		event.display = display;
		event.widget = canvas;
		event.gc = gc;
		event.x = 0;
		event.y = 0;
		event.width = 240;
		event.height = 120;
		return event;
	}

	private static void assertCleared(VControl[] snapshot, int count) {
		assertNotNull("the panel lends a snapshot", snapshot);
		assertEquals(count, snapshot.length);
		for (VControl reference : snapshot) {
			assertNull("a lent snapshot holds no child reference", reference);
		}
	}

	private static VControl[] borrow(VPanel panel, int count) throws Exception {
		return (VControl[]) invoke(hook("acquirePaintSnapshot", int.class), panel, count);
	}

	private static void giveBack(VPanel panel, VControl[] snapshot) throws Exception {
		invoke(hook("releasePaintSnapshot", VControl[].class), panel, (Object) snapshot);
	}

	private static Method hook(String name, Class<?>... types) {
		try {
			Method method = VPanel.class.getDeclaredMethod(name, types);
			method.setAccessible(true);
			return method;
		} catch (NoSuchMethodException e) {
			throw new AssertionError("VPanel owns no child paint snapshot: " + name + " is missing", e);
		}
	}

	private static Object invoke(Method method, VPanel panel, Object... arguments) throws Exception {
		try {
			return method.invoke(panel, arguments);
		} catch (InvocationTargetException e) {
			Throwable cause = e.getCause();
			if (cause instanceof Exception) {
				throw (Exception) cause;
			}
			throw new AssertionError(cause);
		}
	}
}
