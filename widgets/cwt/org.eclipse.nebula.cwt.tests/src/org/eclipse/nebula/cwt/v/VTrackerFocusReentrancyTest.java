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
import static org.junit.Assert.assertNotSame;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * VTracker routes a FocusIn to a virtual control once, also when the focus
 * cannot be given (forceFocus false), here because the shell is not open.
 * setFocusControl used to remove its FocusIn filter and add it again in a
 * finally block. During the dispatch of that FocusIn, SWT's EventTable put
 * the re-added filter after the one being called, so the same event was
 * routed again; with a second registration of the filter, which a nested
 * setFocusControl left behind, that repeated without end (a test JVM hung in
 * Shell.open). No input is posted: the FocusIn goes through the Display
 * filters with notifyListeners. A listener stops the old behaviour after a
 * few routings, so that this test fails rather than hangs on it.
 */
public class VTrackerFocusReentrancyTest {

	private static final int LIMIT = 10;

	private Display display;
	private Shell shell;
	private VCanvas canvas;
	private VButton first;
	private VButton second;
	private int routed;

	@Before
	public void setUp() {
		display = Display.getDefault();
		shell = new Shell(display);
		shell.setLayout(new FillLayout());
		canvas = new VCanvas(shell, SWT.NONE);
		canvas.getPanel().setLayout(new VSimpleLayout());
		first = new VButton(canvas.getPanel(), SWT.PUSH);
		first.setText("first");
		second = new VButton(canvas.getPanel(), SWT.PUSH);
		second.setText("second");
		shell.setSize(200, 100);
		shell.layout(true, true);
		// the shell is not opened, so forceFocus on the canvas fails
		Listener counter = event -> {
			routed++;
			if (routed >= LIMIT) {
				// stops a re-dispatch loop: VTracker then finds no shown virtual control
				first.setVisible(false);
				second.setVisible(false);
			}
		};
		first.addListener(SWT.FocusIn, counter);
		second.addListener(SWT.FocusIn, counter);
	}

	@After
	public void tearDown() {
		shell.dispose();
		while (display.readAndDispatch()) {
			// process pending events
		}
	}

	@Test
	public void aFocusInWhoseFocusCannotBeGivenIsRoutedOnce() {
		canvas.notifyListeners(SWT.FocusIn, new Event());
		assertEquals("routings of one FocusIn", 1, routed);
		assertNotSame("a focus that was not given is not recorded", first, VTracker.getFocusControl());
	}

	@Test
	public void aNestedSetFocusLeavesTheFocusInRoutedOnce() {
		boolean[] nest = { true };
		first.addListener(SWT.FocusIn, event -> {
			if (nest[0]) {
				// a focus listener that moves the focus: setFocusControl nested in setFocusControl
				nest[0] = false;
				second.setFocus();
			}
		});
		canvas.notifyListeners(SWT.FocusIn, new Event());
		assertEquals("routings of the FocusIn and of the nested setFocus", 2, routed);

		first.setVisible(true);
		second.setVisible(true);
		routed = 0;
		canvas.notifyListeners(SWT.FocusIn, new Event());
		assertEquals("routings of the next FocusIn", 1, routed);
	}
}
