package org.eclipse.nebula.widgets.cdatetime;

import java.util.Date;

import org.eclipse.nebula.cwt.test.AbstractVTestCase;
import org.eclipse.nebula.cwt.v.VNative;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Listener;

public class SpinnerTests extends AbstractVTestCase {

	private CdtTester tester;
	private static final int STEPPER_QUARTERS = 4;
	private static final int GTK_INCREMENT_QUARTERS_FROM_RIGHT = 2;
	private static final int GTK_DECREMENT_QUARTERS_FROM_RIGHT = 6;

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
	 * Native Spinner steppers are vertically stacked on Win32, but side by side
	 * on GTK3. Resolve the target inside the actual native Spinner, rather than
	 * assuming CDateTime's outer border has the same geometry on both platforms.
	 * A logical quarter of the control height tracks its DPI-scaled arrow size.
	 */
	private static Point nativeStepperCenter(Point size, boolean gtk, boolean increase) {
		int quarter = Math.max(1, size.y / STEPPER_QUARTERS);
		int x = size.x - (gtk
				? (increase ? GTK_INCREMENT_QUARTERS_FROM_RIGHT : GTK_DECREMENT_QUARTERS_FROM_RIGHT) * quarter
				: quarter);
		int y = gtk ? size.y / 2 : (increase ? quarter : size.y - quarter);
		if (x <= 0 || x >= size.x || y <= 0 || y >= size.y) {
			throw new AssertionError("native Spinner stepper outside " + size);
		}
		return new Point(x, y);
	}

	private void clickNativeStepper(VNative<Spinner> spinner, boolean increase) {
		final Point[] screen = new Point[1];
		syncExec(() -> {
			Spinner control = spinner.getControl();
			Point center = nativeStepperCenter(control.getSize(), "gtk".equals(SWT.getPlatform()), increase);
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

	public void testNativeSpinnerStepperGeometry() {
		Point bounds = new Point(120, 24);
		Point gtkUp = nativeStepperCenter(bounds, true, true);
		Point gtkDown = nativeStepperCenter(bounds, true, false);
		Point winUp = nativeStepperCenter(bounds, false, true);
		Point winDown = nativeStepperCenter(bounds, false, false);
		assertEquals(108, gtkUp.x);
		assertEquals(84, gtkDown.x);
		assertEquals(12, gtkUp.y);
		assertEquals(12, gtkDown.y);
		assertEquals(114, winUp.x);
		assertEquals(114, winDown.x);
		assertEquals(6, winUp.y);
		assertEquals(18, winDown.y);
	}

}
