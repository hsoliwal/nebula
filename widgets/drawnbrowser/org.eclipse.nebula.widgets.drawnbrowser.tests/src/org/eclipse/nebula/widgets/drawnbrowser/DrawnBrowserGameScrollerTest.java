/*******************************************************************************
 * Copyright (c) 2026 Synexia and contributors.
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 ******************************************************************************/
package org.eclipse.nebula.widgets.drawnbrowser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Real SWT Display and DrawnBrowser scrolling, complementary to the portable proof. */
public class DrawnBrowserGameScrollerTest {
    private Display display;
    private Shell shell;
    private DrawnBrowser browser;

    @Before public void setUp() {
        display = Display.getDefault();
        shell = new Shell(display, SWT.NO_TRIM | SWT.ON_TOP);
        shell.setLayout(new FillLayout());
        browser = new DrawnBrowser(shell, SWT.NONE);
        shell.setBounds(40, 40, 320, 240);
        StringBuilder html = new StringBuilder();
        for (int i = 0; i < 500; i++) html.append("<p>game gesture row ").append(i).append("</p>");
        browser.setText(html.toString());
        shell.open();
        pump(75);
    }

    @After public void tearDown() { if (shell != null && !shell.isDisposed()) shell.dispose(); }

    private void pump(int millis) {
        long until = System.nanoTime() + millis * 1_000_000L;
        while (System.nanoTime() < until) {
            while (display.readAndDispatch()) { }
            try { Thread.sleep(2); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
        }
    }

    @Test public void gamePanUsesExistingPixelScrollModelAndDisposalCancelsFling() {
        DrawnBrowserGameScroller scroller = new DrawnBrowserGameScroller(browser);
        scroller.pan(0, -75);
        assertEquals(75, browser.getScrollY());
        scroller.transform(10, -25, 1.1f, 0.25f);
        assertEquals(100, browser.getScrollY());
        scroller.fling(-900);
        assertTrue(scroller.isAnimating());
        pump(100);
        assertTrue(browser.getScrollY() > 100);
        scroller.cancel();
        assertTrue(!scroller.isAnimating());
        scroller.fling(-900);
        browser.dispose(); // No queued timer may animate a disposed native Control.
        scroller.close(); // idempotent
        pump(50);
        assertTrue(browser.isDisposed());
    }
}
