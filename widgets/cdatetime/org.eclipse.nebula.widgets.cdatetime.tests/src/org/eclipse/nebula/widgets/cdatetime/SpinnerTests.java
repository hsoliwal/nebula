package org.eclipse.nebula.widgets.cdatetime;

import java.util.Date;

import org.eclipse.nebula.cwt.test.AbstractVTestCase;
import org.eclipse.nebula.cwt.v.VNative;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Spinner;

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

		Point[] arrows = getArrowCenters();

		moveTo(arrows[0].x, arrows[0].y);
		click();

		long time = tester.getSelection().getTime();
		System.out.println(time);

		assertTrue(time > original);

		moveTo(arrows[1].x, arrows[1].y);
		click();

		time = tester.getSelection().getTime();
		System.out.println(time);

		assertTrue(time == original);

		click();

		time = tester.getSelection().getTime();
		System.out.println(time);

		assertTrue(time < original);
	}

	/**
	 * The display locations of the centres of the spinner's increment and
	 * decrement buttons. CDateTime's SpinnerLayout lays the text over the
	 * spinner and leaves its buttons uncovered at the trailing edge, so they
	 * fill the part of the spinner right of the text. The win32 up-down control
	 * and the Cocoa stepper stack them (increment above decrement); the GTK3
	 * spin button puts them side by side (decrement, then increment at the
	 * trailing edge).
	 *
	 * @return {increment, decrement}
	 */
	private Point[] getArrowCenters() {
		final Point[] arrows = new Point[2];
		final Rectangle[] area = new Rectangle[1];
		final boolean sideBySide = "gtk".equals(SWT.getPlatform());
		syncExec(() -> {
			Spinner control = tester.getSpinner().getControl();
			Rectangle s = control.getBounds();
			Rectangle t = tester.getCDateTime().getTextWidget().getControl().getBounds();
			int left = Math.max(s.x, t.x + t.width);
			int right = s.x + s.width;
			area[0] = new Rectangle(left, s.y, right - left, s.height);
			Point increment;
			Point decrement;
			if (sideBySide) {
				int y = s.y + s.height / 2;
				increment = new Point(left + area[0].width * 3 / 4, y);
				decrement = new Point(left + area[0].width / 4, y);
			} else {
				int x = left + area[0].width / 2;
				increment = new Point(x, s.y + s.height / 4);
				decrement = new Point(x, s.y + s.height * 3 / 4);
			}
			arrows[0] = control.getParent().toDisplay(increment);
			arrows[1] = control.getParent().toDisplay(decrement);
		});
		System.out.println("spinner buttons " + area[0] + " increment " + arrows[0] + " decrement " + arrows[1]);
		assertTrue("the text covers the spinner's buttons: " + area[0], area[0].width > 0 && area[0].height > 0);
		return arrows;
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

}
