package org.eclipse.nebula.widgets.cdatetime;

import java.time.Instant;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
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
		tester.setLocale(Locale.US);
		tester.setTimeZone(TimeZone.getTimeZone("UTC"));
		tester.setPattern("MM/dd/yyyy");
		// The default style rolls the selected field without carrying into the
		// year. Keep the monotonic up/down test away from month boundaries and
		// short-month clipping, independently of the date and locale of the run.
		tester.setSelection(Date.from(Instant.parse("2026-06-15T12:00:00Z")));
		recordForwardTraversal();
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

		syncExec(() -> assertEquals(Calendar.MONTH, tester.getCDateTime().getCalendarField()));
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

	/**
	 * The default Spinner style wraps months within the same year. Exercise
	 * both December/January crossings with native clicks and fixed instants,
	 * separately from the interior-month monotonic selection assertions.
	 */
	public void testSpinnerMonthWrapSelection() throws Exception {
		VNative<Spinner> spinner = tester.getSpinner();
		assertNotNull(spinner);
		Date december = Date.from(Instant.parse("2026-12-15T12:00:00Z"));
		Date january = Date.from(Instant.parse("2026-01-15T12:00:00Z"));
		tester.setSelection(december);
		syncExec(() -> {
			assertEquals(Calendar.MONTH, tester.getCDateTime().getCalendarField());
			assertEquals(0, tester.getCDateTime().getStyle() & CDT.ADD_ON_ROLL);
		});

		clickNativeStepper(spinner, true);
		assertEquals("December increments to January in the same year", january, tester.getSelection());

		clickNativeStepper(spinner, false);
		assertEquals("January decrements to December in the same year", december, tester.getSelection());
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
	 * Spinner's coordinates. CDateTime's SpinnerLayout lays its text over the
	 * Spinner and leaves the buttons uncovered at the trailing edge, so they
	 * fill the part of the Spinner right of the text. The win32 up-down control
	 * stacks them (increment above decrement); the GTK3 spin button puts them
	 * side by side (decrement, then increment at the trailing edge).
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
	 * The click is posted only once Display.getCursorControl(), SWT's own
	 * hit test of the pointer, reports the Spinner under the pointer.
	 */
	private void clickNativeStepper(VNative<Spinner> spinner, boolean increase) {
		final Point[] screen = new Point[1];
		syncExec(() -> {
			Spinner control = spinner.getControl();
			Rectangle bounds = control.getBounds();
			Point center = nativeStepperCenter(bounds,
					tester.getCDateTime().getTextWidget().getControl().getBounds(),
					"gtk".equals(SWT.getPlatform()), increase);
			screen[0] = control.getParent().toDisplay(bounds.x + center.x, bounds.y + center.y);
			System.out.println("CDATETIME_NATIVE_STEPPER_DIAG platform=" + SWT.getPlatform()
					+ " increase=" + increase + " nativeBounds=" + control.getBounds()
					+ " client=" + control.getClientArea() + " center=" + center
					+ " screen=" + screen[0] + " selection=" + control.getSelection()
					+ " focus=" + control.getDisplay().getFocusControl());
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
	}

}
