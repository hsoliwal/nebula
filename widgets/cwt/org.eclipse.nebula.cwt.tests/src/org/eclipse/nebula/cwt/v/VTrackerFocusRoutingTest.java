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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * VTracker's FocusIn routing in an open shell, where forceFocus succeeds and
 * causes FocusIn events (VTrackerFocusReentrancyTest covers a FocusIn whose
 * focus cannot be given). setFocusControl does not route the FocusIn its own
 * forceFocus causes; a nested setFocusControl leaves the rest of the outer
 * call routing FocusIn events again, as before the flag replaced the removal
 * and re-adding of the filter; and no second FocusIn registration of the
 * filter is left behind. No input is posted: only VControl.setFocus,
 * Control.forceFocus and notifyListeners.
 */
public class VTrackerFocusRoutingTest {

	private Display display;
	private Shell shell;
	private Text text;
	private VCanvas c1;
	private VCanvas c2;
	private VButton first;
	private VButton second;
	private VButton third;
	private final List<String> log = new ArrayList<>();

	@Before
	public void setUp() {
		display = Display.getDefault();
		shell = new Shell(display);
		shell.setLayout(new GridLayout(3, false));
		text = new Text(shell, SWT.BORDER);
		text.setLayoutData(new GridData(80, SWT.DEFAULT));
		c1 = new VCanvas(shell, SWT.NONE);
		c1.setLayoutData(new GridData(160, 40));
		c1.getPanel().setLayout(new VGridLayout(2, true));
		first = new VButton(c1.getPanel(), SWT.PUSH);
		first.setText("first");
		second = new VButton(c1.getPanel(), SWT.PUSH);
		second.setText("second");
		c2 = new VCanvas(shell, SWT.NONE);
		c2.setLayoutData(new GridData(80, 40));
		c2.getPanel().setLayout(new VSimpleLayout());
		third = new VButton(c2.getPanel(), SWT.PUSH);
		third.setText("third");
		for (VButton b : new VButton[] { first, second, third }) {
			b.addListener(SWT.FocusIn, e -> log.add(b.getText() + "+"));
			b.addListener(SWT.FocusOut, e -> log.add(b.getText() + "-"));
		}
		c1.addListener(SWT.FocusIn, e -> log.add("c1.FocusIn" + (e.data instanceof VTracker ? "(v)" : "")));
		c1.addListener(SWT.FocusOut, e -> log.add("c1.FocusOut" + (e.data instanceof VTracker ? "(v)" : "")));
		c2.addListener(SWT.FocusIn, e -> log.add("c2.FocusIn" + (e.data instanceof VTracker ? "(v)" : "")));
		c2.addListener(SWT.FocusOut, e -> log.add("c2.FocusOut" + (e.data instanceof VTracker ? "(v)" : "")));
		shell.pack();
		shell.open();
		shell.forceActive();
		spin(300);
		text.forceFocus();
		spin(100);
		assertSame("the native Text has the focus to start with", text, display.getFocusControl());
		assertEquals("one FocusIn registration of VTracker's filter to start with", 1, focusInRegistrations());
		log.clear();
	}

	@After
	public void tearDown() {
		shell.dispose();
		spin(100);
	}

	/*
	 * second.setFocus forces the focus onto c1; that FocusIn is not routed (it
	 * would give the focus to c1's first virtual control).
	 */
	@Test
	public void theFocusInOfItsOwnForceFocusIsNotRouted() {
		assertTrue(second.setFocus());
		spin(50);
		assertFalse("the FocusIn of setFocusControl's own forceFocus was routed: " + log, log.contains("first+"));
		assertEquals("[second+, c1.FocusIn, c1.FocusIn(v)]", log.toString());
		assertSame(c1, display.getFocusControl());
		assertSame(second, VTracker.getFocusControl());
		assertEquals(1, focusInRegistrations());
	}

	/*
	 * A FocusIn listener of second moves the focus to third on c2, inside
	 * second.setFocus and before its forceFocus. The nested call clears the
	 * flag when it returns, so the outer forceFocus's FocusIn on c1 is routed
	 * (to c1's first virtual control), as it was when the nested call added the
	 * filter again. Same events and end state as before the flag, with one
	 * FocusIn registration instead of two.
	 */
	@Test
	public void aNestedSetFocusLeavesTheRestOfTheOuterCallRouted() {
		boolean[] once = { true };
		second.addListener(SWT.FocusIn, e -> {
			if (once[0]) {
				once[0] = false;
				log.add("nest");
				third.setFocus();
			}
		});
		assertTrue(second.setFocus());
		spin(50);
		assertEquals("[second+, nest, third+, c2.FocusIn, c2.FocusIn(v), c2.FocusOut, third-, first+, c1.FocusIn(v), c2.FocusOut(v), c1.FocusIn]",
				log.toString());
		assertSame(c1, display.getFocusControl());
		assertSame(second, VTracker.getFocusControl());
		assertEquals("FocusIn registrations after a nested setFocusControl", 1, focusInRegistrations());
	}

	/**
	 * The FocusIn registrations of VTracker's filter, counted without
	 * reflection: in a shell that is not open, forceFocus fails, and each
	 * registration routes one FocusIn once (a listener stops at 10, should
	 * routing loop).
	 */
	private int focusInRegistrations() {
		Shell meterShell = new Shell(display);
		meterShell.setLayout(new FillLayout());
		VCanvas meter = new VCanvas(meterShell, SWT.NONE);
		meter.getPanel().setLayout(new VSimpleLayout());
		VButton m = new VButton(meter.getPanel(), SWT.PUSH);
		m.setText("m");
		meterShell.setSize(100, 50);
		meterShell.layout(true, true);
		int[] routed = { 0 };
		m.addListener(SWT.FocusIn, e -> {
			if (++routed[0] >= 10) {
				m.setVisible(false);
			}
		});
		meter.notifyListeners(SWT.FocusIn, new Event());
		meterShell.dispose();
		return routed[0];
	}

	private void spin(long millis) {
		long end = System.currentTimeMillis() + millis;
		while (System.currentTimeMillis() < end) {
			if (!display.readAndDispatch()) {
				try {
					Thread.sleep(5);
				} catch (InterruptedException e) {
					return;
				}
			}
		}
	}
}
