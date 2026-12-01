package org.eclipse.nebula.widgets.cdatetime;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.TimeZone;

import org.eclipse.nebula.cwt.test.AbstractVTestCase;
import org.eclipse.nebula.cwt.v.VNative;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Listener;

public class SpinnerTests extends AbstractVTestCase {

	private static final long POINTER_TIMEOUT_MILLIS = 5000;

	private CdtTester tester;

	@Override
	protected void setUp() throws Exception {
		tester = new CdtTester(getShell(), CDT.BORDER | CDT.SPINNER);
		recordForwardTraversal();
		tester.setSelection(fixedSelection(tester.getCDateTime().getTimeZone()));
	}

	/*
	 * The selection every test starts from: 15 November 2026, 12:00, in the
	 * CDateTime's time zone. setUp runs before the shell is laid out and
	 * packed, so the shell is sized for this date's text.
	 *
	 * With today's date, testSpinnerSelection depended on the calendar. A
	 * spinner step rolls the active field, here the first field of the default
	 * short pattern ("M/d/yy" in CI's "en" locale, so the month), with
	 * Calendar.roll. Calendar.roll does not carry into the next larger field,
	 * because CDT.ADD_ON_ROLL is not set. On 2026-12-01 the increment click hit
	 * the increment button and rolled December 2026 to January 2026, 334 days
	 * earlier (1796089163593 to 1767231563593), so "time > original" failed.
	 * In January the second decrement would roll to December of the same year.
	 * On the 29th to the 31st a month step clamps the day, so a step up and a
	 * step down would not return to the original.
	 *
	 * From 15 November, every step stays inside its field's range, whether the
	 * first field is the month, the day or the year: up to 15 December, back to
	 * 15 November, down to 15 October. Noon is clear of daylight saving
	 * changes.
	 *
	 * The date also fixes the CDateTime's preferred width, which follows its
	 * text. In CI, "11/30/26" packed a 143 px Spinner and "12/1/26" a 135 px
	 * one. "11/15/26" has a two-digit month and day, like the dates on which
	 * the GTK3 geometry in testNativeSpinnerStepperGeometry was measured.
	 */
	private static Date fixedSelection(TimeZone zone) {
		Calendar calendar = new GregorianCalendar(zone);
		calendar.clear();
		calendar.set(2026, Calendar.NOVEMBER, 15, 12, 0, 0);
		return calendar.getTime();
	}

	/*
	 * A CDateTime's text starts on its first field when it gets the focus, but
	 * on its last field after a TAB_PREVIOUS. VTracker keeps the last
	 * traversal in a static field, so a Shift+Tab in an earlier test class
	 * (FocusTests, SimpleTraversalTests) would carry over into this one.
	 * testSpinnerFieldNext assumes the first field, so record a forward
	 * traversal before the shell opens and the text gets the focus. It comes
	 * after the CDateTime is created so that VTracker's Traverse filter is
	 * installed; the shell is not open yet, so no focus moves.
	 */
	private void recordForwardTraversal() {
		Event event = new Event();
		event.doit = true;
		event.character = SWT.TAB;
		event.keyCode = SWT.TAB;
		tester.getCDateTime().traverse(SWT.TRAVERSE_TAB_NEXT, event);
	}

	public void testSpinnerSelection() throws Exception {
		VNative<Spinner> spinner = tester.getSpinner();
		assertNotNull(spinner);

		long original = tester.getSelection().getTime();
		System.out.println(original);

		clickNativeStepper(spinner, true);

		long time = tester.getSelection().getTime();
		System.out.println(time);

		assertTrue(time > original);

		clickNativeStepper(spinner, false);

		time = tester.getSelection().getTime();
		System.out.println(time);

		assertTrue(time == original);

		clickNativeStepper(spinner, false);

		time = tester.getSelection().getTime();
		System.out.println(time);

		assertTrue(time < original);
	}

	public void testSpinnerFieldNext() throws Exception {
		VNative<Spinner> spinner = tester.getSpinner();
		assertNotNull(spinner);

		int original = tester.getCDateTime().activeField;
		System.out.println(original);

		moveToEdge(tester.getCDateTime(), SWT.RIGHT);
		moveX(-10);

		click(2);

		int active = tester.getCDateTime().activeField;
		System.out.println(active);

		assertTrue(active > original);
	}


	/**
	 * The centre of the native Spinner's increment or decrement button, in the
	 * Spinner's coordinates, estimated from the part of the Spinner that the
	 * text leaves uncovered. CDateTime's SpinnerLayout lays its text over the
	 * Spinner and leaves the trailing edge uncovered. The win32 up-down control
	 * stacks its buttons there (increment above decrement) and fills that part.
	 * On GTK3 the uncovered part was 67 px in every CI run (143 - 76 and
	 * 135 - 68). That is SpinnerLayout's fixed GTK width, not a measurement of
	 * the buttons, which are side by side (decrement, then increment at the
	 * trailing edge). GTK3 therefore uses {@link #gtkStepperCenter} whenever
	 * the increment button's window is measured. This estimate remains for
	 * win32 and as the GTK fallback.
	 *
	 * @param spinner the Spinner's bounds in its parent
	 * @param text the bounds of the text laid over it, in the same parent
	 */
	private static Point nativeStepperCenter(Rectangle spinner, Rectangle text, boolean gtk, boolean increase) {
		int left = Math.max(0, text.x + text.width - spinner.x);
		int width = spinner.width - left;
		if (width <= 0 || spinner.height <= 0) {
			throw new AssertionError("the text covers the native Spinner's buttons: spinner " + spinner + " text " + text);
		}
		int x = gtk ? left + (increase ? width * 3 / 4 : width / 4) : left + width / 2;
		int y = gtk ? spinner.height / 2 : (increase ? spinner.height / 4 : spinner.height * 3 / 4);
		if (x <= 0 || x >= spinner.width || y <= 0 || y >= spinner.height) {
			throw new AssertionError("native Spinner stepper outside " + spinner);
		}
		return new Point(x, y);
	}

	/**
	 * The centre of the GTK3 spin button's increment or decrement button, in
	 * the Spinner's coordinates, from the measured position of the increment
	 * button's input window.
	 * <p>
	 * A horizontal GtkSpinButton allocates its two buttons at the trailing
	 * edge, inside its border: the decrement button, then the increment button.
	 * Both are "button" CSS nodes with the same style and icon size, so they
	 * are equally wide. Each gets an input-only GDK window over its
	 * allocation, and SWT maps a GTK3 Spinner from the increment button's
	 * window (see {@link #clickNativeStepper}). Spinner.toDisplay(0, 0), less
	 * the Spinner's top left corner mapped through its parent, is therefore
	 * the increment button's top left corner, and its y is the border width.
	 * In CI it was (117, 1) in the 143x30 Spinner. So the increment button
	 * spans x 117 to 141 (25 px; column 142 is the border), the decrement
	 * button x 92 to 116, and their centres are x 129 and 104. The estimate
	 * from the uncovered part put the decrement point at x 92, the decrement
	 * button's first column.
	 *
	 * @param spinner the Spinner's bounds in its parent
	 * @param text the bounds of the text laid over it, in the same parent
	 * @param upWindow the increment button window's top left corner, relative
	 *            to the Spinner's top left corner
	 */
	private static Point gtkStepperCenter(Rectangle spinner, Rectangle text, Point upWindow, boolean increase) {
		int border = upWindow.y;
		int buttonWidth = spinner.width - border - upWindow.x;
		int buttonHeight = spinner.height - 2 * border;
		int downLeft = upWindow.x - buttonWidth;
		int textRight = Math.max(0, text.x + text.width - spinner.x);
		if (border < 0 || buttonWidth <= 0 || buttonHeight <= 0 || downLeft < textRight) {
			throw new AssertionError("no room for two " + buttonWidth + " px buttons left of the increment button window "
					+ upWindow + " and right of the text: spinner " + spinner + " text " + text);
		}
		int x = (increase ? upWindow.x : downLeft) + buttonWidth / 2;
		int y = border + buttonHeight / 2;
		return new Point(x, y);
	}

	/*
	 * Clicks the centre of the native Spinner's increment or decrement button.
	 *
	 * The point is mapped to the display through the Spinner's parent, the
	 * CDateTime. On GTK3, Spinner.toDisplay (and Display.map from the Spinner)
	 * does not start at the Spinner's top left corner. SWT maps a Spinner from
	 * the first child of the GDK window it is drawn on. GDK lists the newest
	 * child first, and the GtkSpinButton creates its increment button's input
	 * window last, so the mapping starts at that button. In CI,
	 * Spinner.toDisplay(0, 0) was 117 px right of and 1 px below the Spinner's
	 * top left corner, the click point lay outside the 143 px wide shell, and
	 * the click reached no SWT control.
	 *
	 * That offset is the increment button's position. On GTK3 the click points
	 * are therefore computed from it (gtkStepperCenter), not from the part of
	 * the Spinner that the text leaves uncovered. Where the offset is not
	 * inside the Spinner (win32, which maps the Spinner from its own corner,
	 * or a GTK SWT that does so), nativeStepperCenter's estimate is used.
	 * CDATETIME_NATIVE_STEPPER_DIAG records which one was used.
	 *
	 * The click is posted only once Display.getCursorControl(), SWT's own
	 * hit test of the pointer, reports the Spinner under the pointer.
	 */
	private void clickNativeStepper(VNative<Spinner> spinner, boolean increase) {
		final Point[] screen = new Point[1];
		syncExec(() -> {
			Spinner control = spinner.getControl();
			Rectangle bounds = control.getBounds();
			Rectangle text = tester.getCDateTime().getTextWidget().getControl().getBounds();
			Point corner = control.getParent().toDisplay(bounds.x, bounds.y);
			Point mapped = control.toDisplay(0, 0);
			Point upWindow = new Point(mapped.x - corner.x, mapped.y - corner.y);
			boolean gtk = "gtk".equals(SWT.getPlatform());
			boolean measured = gtk && upWindow.x > 0 && upWindow.x < bounds.width
					&& upWindow.y >= 0 && upWindow.y < bounds.height / 2;
			Point center = measured ? gtkStepperCenter(bounds, text, upWindow, increase)
					: nativeStepperCenter(bounds, text, gtk, increase);
			screen[0] = control.getParent().toDisplay(bounds.x + center.x, bounds.y + center.y);
			System.out.println("CDATETIME_NATIVE_STEPPER_DIAG platform=" + SWT.getPlatform()
					+ " increase=" + increase + " nativeBounds=" + control.getBounds()
					+ " client=" + control.getClientArea() + " center=" + center
					+ " screen=" + screen[0] + " selection=" + control.getSelection()
					+ " focus=" + control.getDisplay().getFocusControl()
					+ " text=" + text + " upWindow=" + upWindow
					+ " stepper=" + (measured ? "gtk-increment-window" : "uncovered-part"));
		});
		final int[] nativeSelections = {0};
		final Listener probe = event -> {
			nativeSelections[0]++;
			System.out.println("CDATETIME_NATIVE_SELECTION_EVENT count=" + nativeSelections[0]
					+ " value=" + spinner.getControl().getSelection());
		};
		syncExec(() -> spinner.getControl().addListener(SWT.Selection, probe));
		try {
			moveTo(screen[0].x, screen[0].y);
			awaitPointerOver(spinner.getControl(), screen[0]);
			click();
		} finally {
			syncExec(() -> spinner.getControl().removeListener(SWT.Selection, probe));
		}
		syncExec(() -> System.out.println("CDATETIME_NATIVE_AFTER_DIAG nativeEvents="
				+ nativeSelections[0] + " selection=" + spinner.getControl().getSelection()
				+ " focus=" + spinner.getControl().getDisplay().getFocusControl()));
	}

	/*
	 * Waits until the pointer, moved to the given display point, is over the
	 * given control. The move is posted as native input, so the window system
	 * applies it asynchronously; Display.getCursorControl() asks it which
	 * control is under the pointer now.
	 */
	private void awaitPointerOver(Control control, Point screen) {
		final boolean[] over = new boolean[1];
		// described on the UI thread: a widget's toString elsewhere is "*Wrong Thread*"
		final String[] state = new String[1];
		long deadline = System.currentTimeMillis() + POINTER_TIMEOUT_MILLIS;
		while (true) {
			processEvents();
			syncExec(() -> {
				Control under = control.getDisplay().getCursorControl();
				over[0] = under == control;
				state[0] = "expected=" + screen + " actual=" + control.getDisplay().getCursorLocation()
						+ " underCursor=" + under + " target=" + control;
			});
			if (over[0]) {
				System.out.println("CDATETIME_NATIVE_POINTER_DIAG " + state[0]);
				return;
			}
			if (System.currentTimeMillis() > deadline) {
				fail("the pointer is not over the target " + POINTER_TIMEOUT_MILLIS + " ms after it was moved: "
						+ state[0]);
			}
			pause(50);
		}
	}

	/*
	 * The geometries CDateTime's SpinnerLayout produced. GTK3 (CI): a 143x30
	 * spinner with the text over its first 76 px; in release verification
	 * 46259855051 clicks at x 126 and 92 stepped up and down. win32 (local,
	 * 100 %): a 116x19 spinner with the text over its first 95 px; the points
	 * lie in the upper and lower half of the native up-down window.
	 *
	 * GTK3, measured: in #773's diagnostic Java CI run 46386698815,
	 * Spinner.toDisplay(0, 0) was (686, 518) and the 143x30 Spinner's top left
	 * corner, mapped through its parent, was (569, 517). The increment
	 * button's window was therefore at (117, 1).
	 */
	public void testNativeSpinnerStepperGeometry() {
		Rectangle gtkSpinner = new Rectangle(0, 0, 143, 30);
		Rectangle gtkText = new Rectangle(0, 0, 76, 30);
		assertEquals(new Point(126, 15), nativeStepperCenter(gtkSpinner, gtkText, true, true));
		assertEquals(new Point(92, 15), nativeStepperCenter(gtkSpinner, gtkText, true, false));

		Rectangle winSpinner = new Rectangle(0, 0, 116, 19);
		Rectangle winText = new Rectangle(0, 2, 95, 19);
		assertEquals(new Point(105, 4), nativeStepperCenter(winSpinner, winText, false, true));
		assertEquals(new Point(105, 14), nativeStepperCenter(winSpinner, winText, false, false));

		// a spinner whose buttons the text covers gives no point to click
		boolean refused = false;
		try {
			nativeStepperCenter(winSpinner, new Rectangle(0, 0, 116, 19), false, true);
		} catch (AssertionError expected) {
			refused = true;
		}
		assertTrue("covered buttons give no point", refused);

		// GTK3, from the increment button's window: the centres of the 25 px
		// buttons at x 92..116 and 117..141
		Point upWindow = new Point(117, 1);
		assertEquals(new Point(129, 15), gtkStepperCenter(gtkSpinner, gtkText, upWindow, true));
		assertEquals(new Point(104, 15), gtkStepperCenter(gtkSpinner, gtkText, upWindow, false));

		// a narrower Spinner, as "12/1/26" packed (135 px, text over 68 px),
		// has its buttons at its trailing edge, so a window 8 px further left
		// gives points 8 px further left
		Rectangle narrowSpinner = new Rectangle(0, 0, 135, 30);
		Rectangle narrowText = new Rectangle(0, 0, 68, 30);
		assertEquals(new Point(121, 15), gtkStepperCenter(narrowSpinner, narrowText, new Point(109, 1), true));
		assertEquals(new Point(96, 15), gtkStepperCenter(narrowSpinner, narrowText, new Point(109, 1), false));

		// a window too far left for two equal buttons right of the text (the
		// decrement button's window would be) gives no point to click
		refused = false;
		try {
			gtkStepperCenter(gtkSpinner, gtkText, new Point(92, 1), true);
		} catch (AssertionError expected) {
			refused = true;
		}
		assertTrue("buttons reaching under the text give no point", refused);
	}

}
