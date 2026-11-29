/****************************************************************************
 * Copyright (c) 2008, 2009 Jeremy Dowdall
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 * 
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    Jeremy Dowdall <jeremyd@aspencloud.com> - initial API and implementation
 *    Hitesh Soliwal (Synexia) - keyboard traversal into the canvas, for its virtual controls
 *****************************************************************************/
package org.eclipse.nebula.cwt.v;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;

/**
 * A Canvas that hosts a top-level {@link VPanel}.
 * <p>
 * Keyboard traversal: SWT gives a Canvas the focus on traversal only when it hooks key events
 * (Composite.setTabGroupFocus), and the virtual controls attach their key listeners only while they
 * have the focus. So while it does not have the focus, the canvas hooks KeyDown, and SWT's own
 * traversal (with every Traverse filter and listener of the control it starts on) can give it the
 * focus; VTracker then hands the focus to the first shown, enabled virtual control. Once the canvas
 * has the focus the hook is removed, so its traversal keys (Tab, Return, Escape) behave as before.
 * A canvas with no such virtual control declines the focus. A canvas whose keys the application
 * handles (another KeyDown or KeyUp listener, as CDateTime's picker canvas) keeps its own behaviour.
 * </p>
 */
public class VCanvas extends Canvas {

	private VPanel panel;

	private boolean keysHooked;

	/* a mouse button went down on this canvas and the click is still being handled (see setFocus) */
	private boolean pressed;

	/* this canvas's own MouseDown and MouseUp, so that setFocus can tell its own click from other focus requests */
	private final Listener pressListener = new Listener() {
		public void handleEvent(Event event) {
			if(event.type == SWT.MouseDown) {
				pressed = true;
				// cleared after the current event, also when no MouseUp follows (a menu or a drag took the release)
				getDisplay().asyncExec(() -> pressed = false);
			} else {
				pressed = false;
			}
		}
	};

	/*
	 * KeyDown while unfocused (the traversal hook), and the canvas's own FocusIn and FocusOut; VTracker
	 * also sends the widget FocusIn/FocusOut for its virtual focus (event.data is the VTracker), which
	 * does not move the native focus and is ignored here
	 */
	private final Listener focusHostListener = new Listener() {
		public void handleEvent(Event event) {
			if(event.data instanceof VTracker) {
				return;
			}
			if(event.type == SWT.FocusIn) {
				hookKeys(false);
			} else if(event.type == SWT.FocusOut) {
				hookKeys(true);
			}
		}
	};
	
	public VCanvas(Composite parent, int style) {
		super(parent, style);
		panel = new VPanel(this, SWT.NONE);
		if((style & SWT.NO_FOCUS) == 0) {
			hookKeys(true);
			addListener(SWT.FocusIn, focusHostListener);
			addListener(SWT.FocusOut, focusHostListener);
			addListener(SWT.MouseDown, pressListener);
			addListener(SWT.MouseUp, pressListener);
		}
	}

	private void hookKeys(boolean hook) {
		if(hook != keysHooked) {
			keysHooked = hook;
			if(hook) {
				addListener(SWT.KeyDown, focusHostListener);
			} else {
				removeListener(SWT.KeyDown, focusHostListener);
			}
		}
	}

	/**
	 * Declines the focus while it would not reach a virtual control: the canvas is a focus host, does
	 * not have the focus yet and no virtual control of it is shown, enabled and focusable. SWT's
	 * traversal (and a click on GTK) then goes on as it did before the canvas hooked keys.
	 */
	@Override
	public boolean forceFocus() {
		checkWidget();
		if(isFocusHost() && !isFocusControl() && VTracker.getNewFocus(panel, true) == null) {
			return false;
		}
		return super.forceFocus();
	}

	/**
	 * Declines the focus SWT gives a key-hooking childless canvas on a mouse down on it (win32
	 * setFocusOnMouseDown right after the MouseDown, GTK setFocus right after the button press), so
	 * that a click leaves the focus where it was before the canvas hooked keys: a click on a focusable
	 * virtual control has already focused the canvas through VTracker during the MouseDown, while a
	 * click on a NO_FOCUS or disabled virtual control or on an empty area does not move the focus.
	 * Only this canvas's own click is declined; other setFocus calls, and keyboard traversal (through
	 * forceFocus), are not affected. (Cocoa takes a key-hooking view as first responder without
	 * setFocus, and win32 calls setFocusOnMouseDown before the MouseDown for a canvas with DragDetect
	 * and MouseDown listeners; those paths are not covered here.)
	 */
	@Override
	public boolean setFocus() {
		checkWidget();
		if(pressed && isFocusHost() && !isFocusControl()) {
			return false;
		}
		return super.setFocus();
	}

	/**
	 * @return true if this canvas only hosts its virtual controls' focus: it accepts the focus and no
	 *         listener but its own traversal hook handles its KeyDown or KeyUp events
	 */
	boolean isFocusHost() {
		if(isDisposed() || (getStyle() & SWT.NO_FOCUS) != 0 || getListeners(SWT.KeyUp).length != 0) {
			return false;
		}
		for(Listener listener : getListeners(SWT.KeyDown)) {
			if(listener != focusHostListener) {
				return false;
			}
		}
		return true;
	}

	public VPanel getPanel() {
		return panel;
	}

}
