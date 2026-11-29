package org.eclipse.nebula.widgets.cdatetime;

import java.util.Date;

import org.eclipse.nebula.cwt.test.AbstractVTestCase;
import org.eclipse.nebula.cwt.v.VNative;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Listener;

public class SpinnerTests extends AbstractVTestCase {

	private CdtTester tester;

	@Override
	protected void setUp() throws Exception {
		tester = new CdtTester(getShell(), CDT.BORDER | CDT.SPINNER);
		tester.setSelection(new Date());
	}

	public void testSpinnerSelection() throws Exception {
		VNative<Spinner> spinner = tester.getSpinner();
		assertNotNull(spinner);

		long original = tester.getSelection().getTime();
		System.out.println(original);

		activateNativeSpinnerShell();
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

	/**
	 * A standalone Tycho test starts with a fresh X11 window manager session.
	 * Its first synthetic left click may only activate the test shell; a full
	 * suite may have activated it through an earlier native GUI test.
	 * Require real SWT activation before posting a Spinner mouse event.
	 * Never repeat an edit or suppress the original selection assertions.
	 */
	private void activateNativeSpinnerShell() {
		if (!"gtk".equals(SWT.getPlatform())) return;
		final boolean[] active = {false};
		for (int attempt = 0; attempt < 100; attempt++) {
			syncExec(() -> getShell().forceActive());
			processEvents();
			syncExec(() -> active[0] = getDisplay().getActiveShell() == getShell());
			if (active[0]) {
				System.out.println("CDATETIME_NATIVE_SHELL_ACTIVE=PASS attempt=" + attempt);
				return;
			}
			pause(20);
		}
		throw new AssertionError("native Spinner test shell did not activate under GTK");
	}

	private void clickNativeStepper(VNative<Spinner> spinner, boolean increase) {
		final Point[] screen = new Point[1];
		syncExec(() -> {
			Spinner control = spinner.getControl();
			Point center = nativeStepperCenter(control.getBounds(),
					tester.getCDateTime().getTextWidget().getControl().getBounds(),
					"gtk".equals(SWT.getPlatform()), increase);
			screen[0] = control.toDisplay(center);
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
			syncExec(() -> System.out.println("CDATETIME_NATIVE_POINTER_DIAG expected="
					+ screen[0] + " actual=" + spinner.getControl().getDisplay().getCursorLocation()));
			click();
		} finally {
			syncExec(() -> spinner.getControl().removeListener(SWT.Selection, probe));
		}
		syncExec(() -> System.out.println("CDATETIME_NATIVE_AFTER_DIAG nativeEvents="
				+ nativeSelections[0] + " selection=" + spinner.getControl().getSelection()
				+ " focus=" + spinner.getControl().getDisplay().getFocusControl()));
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
