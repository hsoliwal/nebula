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
package org.eclipse.nebula.widgets.cdatetime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.Date;

import org.eclipse.nebula.cwt.v.VTracker;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Keyboard traversal into a SIMPLE CDateTime, as up to Nebula 2.3.0: Tab and
 * Shift+Tab stop on it, with the focus on the CDateTime itself and no virtual
 * control focused, and while it has the focus it hooks no key. A DROP_DOWN
 * CDateTime still takes the focus in its text. Only Control.traverse is used,
 * no input is posted, so this runs alongside FocusTests' key-posting sequences.
 */
public class SimpleTraversalTests {

	private Display display;
	private Shell shell;
	private Button before;
	private Button after;

	@Before
	public void setUp() {
		display = Display.getDefault();
		shell = new Shell(display);
		shell.setLayout(new GridLayout(3, false));
	}

	@After
	public void tearDown() {
		/*
		 * VTracker keeps the last traversal in a static field, and a CDateTime's
		 * text starts on its last field when it gets the focus after a
		 * TAB_PREVIOUS. Leave it at TAB_NEXT, so that the CDateTimes of later test
		 * classes (SpinnerTests.testSpinnerFieldNext reads the starting field)
		 * start on their first field, as they do without this class.
		 */
		if (before != null && !before.isDisposed() && VTracker.getLastTraverse() == SWT.TRAVERSE_TAB_PREVIOUS) {
			Event event = new Event();
			event.doit = true;
			event.character = SWT.TAB;
			event.keyCode = SWT.TAB;
			before.traverse(SWT.TRAVERSE_TAB_NEXT, event);
			spin();
		}
		shell.dispose();
		spin();
	}

	@Test
	public void simpleDateIsATabStopBothWays() {
		assertTabStop(open(CDT.BORDER | CDT.SIMPLE, null, false));
	}

	@Test
	public void simpleDateWithSelectionIsATabStopBothWays() {
		assertTabStop(open(CDT.BORDER | CDT.SIMPLE, null, true));
	}

	@Test
	public void simpleDateKeepsTheStopWhenItsPatternRebuildsThePicker() {
		assertTabStop(open(CDT.BORDER | CDT.SIMPLE | CDT.TAB_FIELDS, "MM/dd/yyyy", true));
	}

	@Test
	public void simpleTimeAndDateTimeAreTabStops() {
		assertTabStop(open(CDT.BORDER | CDT.SIMPLE | CDT.TIME_SHORT, null, true));
		tearDown();
		setUp();
		assertTabStop(open(CDT.BORDER | CDT.SIMPLE | CDT.TIME_SHORT | CDT.CLOCK_DISCRETE, null, true));
		tearDown();
		setUp();
		assertTabStop(open(CDT.BORDER | CDT.SIMPLE | CDT.DATE_SHORT | CDT.TIME_SHORT, null, true));
	}

	/**
	 * A month-only picker has a focusable button per month: VTracker, given the
	 * CDateTime's focus, would focus January whatever the selection. The
	 * traversal does not stop there, as before this change.
	 */
	@Test
	public void monthOnlySimpleIsNotGivenAnArbitraryMonthByTraversal() {
		CDateTime cdt = open(CDT.BORDER | CDT.SIMPLE, "MMMM", true);
		traverse(SWT.TRAVERSE_TAB_NEXT);
		assertSame(after, display.getFocusControl());
		assertEquals(0, cdt.getListeners(SWT.KeyDown).length);
	}

	@Test
	public void dropDownTakesTheFocusInItsTextAsBefore() {
		CDateTime cdt = open(CDT.BORDER | CDT.DROP_DOWN, null, false);
		assertEquals("a DROP_DOWN CDateTime hooks no key itself", 0, cdt.getListeners(SWT.KeyDown).length);
		traverse(SWT.TRAVERSE_TAB_NEXT);
		assertSame(cdt.getTextWidget().getControl(), display.getFocusControl());
		traverse(SWT.TRAVERSE_TAB_NEXT);
		assertSame(after, display.getFocusControl());
		traverse(SWT.TRAVERSE_TAB_PREVIOUS);
		assertSame(cdt.getTextWidget().getControl(), display.getFocusControl());
	}

	/**
	 * On a mouse down, SWT focuses a key-hooking childless canvas with
	 * setFocus (win32 WM_LBUTTONDOWN, GTK button press). For an unfocused
	 * SIMPLE CDateTime, which hooks KeyDown only for the traversal, that call
	 * must not move the focus nor take the virtual focus from another widget,
	 * as it did not before the hook (SWT did not call it then). The MouseDown
	 * goes through VTracker's filter only; no input is posted.
	 */
	@Test
	public void mouseDownFocusOfAnUnfocusedSimpleLeavesTheFocusAlone() {
		CDateTime cdt = open(CDT.BORDER | CDT.SIMPLE, null, false);
		CDateTime dropDown = addDropDown();
		Control text = dropDown.getTextWidget().getControl();
		text.setFocus();
		spin();
		assertSame(text, display.getFocusControl());
		assertSame(dropDown.getTextWidget(), VTracker.getFocusControl());

		int[] focusOut = new int[1];
		dropDown.addListener(SWT.FocusOut, e -> focusOut[0]++);
		Event down = new Event();
		down.button = 1;
		down.x = 1;
		down.y = 1;
		cdt.notifyListeners(SWT.MouseDown, down);
		try {
			assertEquals(false, cdt.setFocus());
		} finally {
			Event up = new Event();
			up.button = 1;
			up.x = 1;
			up.y = 1;
			cdt.notifyListeners(SWT.MouseUp, up);
		}
		spin();
		assertSame(text, display.getFocusControl());
		assertSame(dropDown.getTextWidget(), VTracker.getFocusControl());
		assertEquals("no FocusOut for the DROP_DOWN CDateTime", 0, focusOut[0]);
	}

	/**
	 * setFocus on a disposed CDateTime returns false, as BaseCombo.setFocus
	 * does, rather than throwing: an asyncExec(() -> cdt.setFocus()) can run
	 * after a dialog closed.
	 */
	@Test
	public void setFocusOnADisposedCDateTimeReturnsFalse() {
		CDateTime simple = open(CDT.BORDER | CDT.SIMPLE, null, false);
		CDateTime dropDown = addDropDown();
		dropDown.dispose();
		simple.dispose();
		spin();
		assertEquals(false, dropDown.setFocus());
		assertEquals(false, simple.setFocus());
	}

	private void assertTabStop(CDateTime cdt) {
		assertSame(before, display.getFocusControl());
		assertEquals("unfocused, the CDateTime hooks KeyDown", 1, cdt.getListeners(SWT.KeyDown).length);

		traverse(SWT.TRAVERSE_TAB_NEXT);
		assertSame("Tab stops on the SIMPLE CDateTime", cdt, display.getFocusControl());
		assertNull("no virtual control gets the focus", VTracker.getFocusControl());
		assertEquals("focused, the CDateTime hooks no key", 0, cdt.getListeners(SWT.KeyDown).length);

		traverse(SWT.TRAVERSE_TAB_NEXT);
		assertSame(after, display.getFocusControl());
		assertEquals("unfocused again, it hooks KeyDown again", 1, cdt.getListeners(SWT.KeyDown).length);

		traverse(SWT.TRAVERSE_TAB_PREVIOUS);
		assertSame("Shift+Tab stops on the SIMPLE CDateTime", cdt, display.getFocusControl());
		assertNull(VTracker.getFocusControl());

		traverse(SWT.TRAVERSE_TAB_PREVIOUS);
		assertSame(before, display.getFocusControl());
	}

	/**
	 * A DROP_DOWN CDateTime added after open(), so that the shell's first tab
	 * item is the "before" button. With a DROP_DOWN first, Shell.open's
	 * bringToTop gives the shell FocusIn, which VTracker hands to the
	 * DROP_DOWN's text; that forceFocus can fail while the shell is not yet
	 * visible, and VTracker's FocusIn filter, which removes and re-adds itself
	 * around setFocusControl, then gets the same event again without end
	 * (seen as a hang in a local run).
	 */
	private CDateTime addDropDown() {
		CDateTime dropDown = new CDateTime(shell, CDT.BORDER | CDT.DROP_DOWN);
		shell.pack();
		spin();
		return dropDown;
	}

	private CDateTime open(int style, String pattern, boolean select) {
		before = new Button(shell, SWT.PUSH);
		before.setText("before");
		CDateTime cdt = new CDateTime(shell, style);
		if (pattern != null) {
			cdt.setPattern(pattern);
		}
		if (select) {
			cdt.setSelection(new Date());
		}
		after = new Button(shell, SWT.PUSH);
		after.setText("after");
		shell.pack();
		shell.open();
		long end = System.currentTimeMillis() + 2000;
		while (display.getFocusControl() == null && System.currentTimeMillis() < end) {
			spin();
		}
		before.setFocus();
		spin();
		return cdt;
	}

	/** The traversal a Tab or Shift+Tab key press makes, on the focus control. */
	private void traverse(int detail) {
		Control focus = display.getFocusControl();
		assertNotNull("no focus control to traverse from", focus);
		Event event = new Event();
		event.doit = true;
		event.character = SWT.TAB;
		event.keyCode = SWT.TAB;
		event.stateMask = detail == SWT.TRAVERSE_TAB_PREVIOUS ? SWT.SHIFT : 0;
		focus.traverse(detail, event);
		spin();
	}

	private void spin() {
		while (display.readAndDispatch()) {
			// process pending events
		}
	}
}
