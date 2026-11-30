/*******************************************************************************
 * Copyright (c) 2026 Contributors to the Nebula project.
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.nebula.widgets.terminal;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.terminal.control.ITerminalViewControl;
import org.junit.Test;

/**
 * Native GTK/SWT embedding and terminal resource lifecycle.
 * Tests must run in Tycho's SWT UI harness, never JUnit's timeout thread.
 */
public final class TerminalWidgetNativeTest {
    @Test public void parentShellDisposalAlsoClosesTerminalClipboard() throws Exception {
        runWidgetLifecycle(true);
    }

    @Test public void directWidgetDisposalAlsoClosesTerminalClipboard() throws Exception {
        runWidgetLifecycle(false);
    }

    private static void runWidgetLifecycle(boolean disposeParent) throws Exception {
        Display display = Display.getDefault();
        assertSame("Terminal control requires the SWT UI thread",
                display.getThread(), Thread.currentThread());
        Shell shell = new Shell(display, SWT.ON_TOP | SWT.SHELL_TRIM);
        shell.setLayout(new FillLayout());
        shell.setSize(500, 300);
        TerminalWidget widget = new TerminalWidget(shell, SWT.NONE);
        ITerminalViewControl terminal = widget.getTerminalControl();
        Clipboard clipboard = terminal.getClipboard();
        assertNotNull(terminal.getControl());
        assertNotNull(terminal.getRootControl());
        assertNotNull(clipboard);
        assertFalse(clipboard.isDisposed());
        assertFalse(terminal.isConnected());
        assertEquals(0, terminal.getConnectors().length);
        widget.setCharset(StandardCharsets.UTF_8);
        assertEquals(StandardCharsets.UTF_8, terminal.getCharset());
        widget.setScrollbackLimit(42);
        assertEquals(42, terminal.getBufferLineLimit());
        assertFalse("An unconnected terminal must not write input",
                widget.paste("not a remote command"));

        try {
            shell.open();
            shell.forceActive();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            while (System.nanoTime() < deadline && widget.getSize().x == 0) {
                while (display.readAndDispatch()) {
                    // Normal SWT UI event loop.
                }
                Thread.sleep(10);
            }
            assertTrue("Native terminal composite has zero width",
                    widget.getSize().x > 0);
            assertTrue("Native terminal text control has zero width",
                    terminal.getControl().getSize().x > 0);
            if (disposeParent) {
                shell.dispose();
            } else {
                widget.dispose();
            }
            assertTrue(widget.isDisposed());
            assertTrue("Terminal Clipboard leaked when SWT child was disposed",
                    clipboard.isDisposed());
        } finally {
            if (!shell.isDisposed()) {
                shell.dispose();
            }
        }
    }
    @Test public void layeredViewportKeepsTerminalFixedAndReleasesItsClipboard() throws Exception {
        Display display = Display.getDefault();
        assertSame("Terminal integration requires the SWT UI thread",
                display.getThread(), Thread.currentThread());
        Shell shell = new Shell(display, SWT.ON_TOP | SWT.SHELL_TRIM);
        Clipboard clipboard = null;
        try {
            shell.setLayout(new FillLayout());
            shell.setSize(640, 440);
            org.eclipse.swt.custom.LayeredViewport viewport =
                    new org.eclipse.swt.custom.LayeredViewport(shell, SWT.NONE);
            TerminalWidget widget = new TerminalWidget(viewport, SWT.NONE);
            ITerminalViewControl emulator = widget.getTerminalControl();
            clipboard = emulator.getClipboard();
            assertNotNull(emulator.getControl());
            assertFalse(clipboard.isDisposed());
            shell.open();
            shell.forceActive();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            while (viewport.getClientArea().width < 300 && System.nanoTime() < deadline) {
                while (display.readAndDispatch()) { /* original SWT UI thread */ }
                display.update();
                Thread.sleep(10);
            }
            assertTrue("native SWT viewport has no visible client area",
                    viewport.getClientArea().width >= 300);
            org.eclipse.swt.custom.LayeredViewport.Layer console =
                    viewport.addExclusiveControlLayer("Terminal", widget, 48, 50, 200, 100);
            console.setFixed(true);
            assertSame(widget, viewport.getControl(console));
            assertEquals(new org.eclipse.swt.graphics.Rectangle(48, 50, 200, 100),
                    widget.getBounds());
            assertTrue("Eclipse terminal text Control was not laid out",
                    emulator.getControl().getSize().x > 0);
            assertFalse("Terminal construction must not connect a session",
                    emulator.isConnected());
            viewport.setOrigin(80, 60);
            viewport.setZoom(1.5);
            assertEquals("fixed terminal remains at its native viewport pixels",
                    new org.eclipse.swt.graphics.Rectangle(48, 50, 200, 100),
                    widget.getBounds());
            console.setVisible(false);
            assertFalse(widget.getVisible());
            console.setVisible(true);
            assertTrue(widget.getVisible());
            console.remove();
            assertFalse("layer detach does not dispose the app-owned Terminal",
                    widget.isDisposed());
            assertFalse("layer detach must preserve the Terminal clipboard",
                    clipboard.isDisposed());
        } finally {
            if (!shell.isDisposed()) shell.dispose();
        }
        assertNotNull("the embedded Terminal must have a real Clipboard", clipboard);
        assertTrue("native shell disposal closes the original terminal Clipboard",
                clipboard.isDisposed());
    }


    @Test public void pinnedNativeHeaderStaysAbovePanningTerminalOnRealScreen() throws Exception {
        Display display = Display.getDefault();
        assertSame("native test must execute on the SWT UI thread",
                display.getThread(), Thread.currentThread());
        Shell shell = new Shell(display, SWT.ON_TOP | SWT.SHELL_TRIM);
        Clipboard clipboard = null;
        TerminalWidget terminal = null;
        org.eclipse.swt.widgets.Canvas header = null;
        try {
            shell.setLayout(new FillLayout());
            shell.setLocation(60, 60);
            shell.setSize(640, 440);
            org.eclipse.swt.custom.LayeredViewport viewport =
                    new org.eclipse.swt.custom.LayeredViewport(shell, SWT.NONE);
            terminal = new TerminalWidget(viewport, SWT.NONE);
            ITerminalViewControl emulator = terminal.getTerminalControl();
            clipboard = emulator.getClipboard();
            header = new org.eclipse.swt.widgets.Canvas(viewport, SWT.NONE);
            org.eclipse.swt.graphics.Color red = display.getSystemColor(SWT.COLOR_RED);
            org.eclipse.swt.widgets.Canvas paintedHeader = header;
            paintedHeader.setBackground(red);
            paintedHeader.addPaintListener(event -> {
                event.gc.setBackground(red);
                event.gc.fillRectangle(paintedHeader.getClientArea());
            });
            shell.open();
            shell.forceActive();
            org.eclipse.swt.graphics.Rectangle shellBounds = shell.getBounds();
            display.setCursorLocation(shellBounds.x + shellBounds.width + 40,
                    shellBounds.y + shellBounds.height + 40);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            while (viewport.getClientArea().width < 300 && System.nanoTime() < deadline) {
                while (display.readAndDispatch()) { /* SWT UI thread */ }
                display.update();
                Thread.sleep(10);
            }
            assertTrue("native SWT viewport has no area", viewport.getClientArea().width >= 300);
            org.eclipse.swt.custom.LayeredViewport.Layer terminalLayer =
                    viewport.addExclusiveControlLayer("Terminal content", terminal, 0, 0, 580, 360);
            org.eclipse.swt.custom.LayeredViewport.Layer pinned =
                    viewport.addExclusiveControlLayer("Pinned terminal header", header, 40, 20, 320, 48);
            pinned.setFixed(true);
            viewport.setOrigin(0, 80);
            viewport.setZoom(1.25);
            assertEquals(new org.eclipse.swt.graphics.Rectangle(40, 20, 320, 48),
                    header.getBounds());
            assertTrue("terminal must pass underneath the fixed native header",
                    terminal.getBounds().intersects(header.getBounds()));
            assertFalse("constructing Terminal must not open a network session",
                    emulator.isConnected());
            awaitNativeHeaderPixel(display, terminal, header, true);
            pinned.setVisible(false);
            assertFalse(header.getVisible());
            awaitNativeHeaderPixel(display, terminal, header, false);
            pinned.setVisible(true);
            awaitNativeHeaderPixel(display, terminal, header, true);
            pinned.remove();
            terminalLayer.remove();
            assertFalse("native Control belongs to the application, not Layer.remove",
                    terminal.isDisposed());
            assertFalse(clipboard.isDisposed());
        } finally {
            if (!shell.isDisposed()) shell.dispose();
        }
        assertNotNull(clipboard);
        assertTrue("Terminal clipboard must close on parent shell disposal", clipboard.isDisposed());
        assertTrue("Terminal native Control must close on shell disposal", terminal.isDisposed());
        assertTrue("pinned SWT Canvas must close on shell disposal", header.isDisposed());
    }


    /** Native screen pixel oracle: logical visibility alone cannot establish OS Z-order. */
    private static boolean headerIsRedOnScreen(Display display, org.eclipse.swt.widgets.Canvas header) {
        org.eclipse.swt.graphics.Rectangle bounds = header.getClientArea();
        if (bounds.width < 4 || bounds.height < 4) return false;
        org.eclipse.swt.graphics.Point pixel = header.toDisplay(bounds.width / 2, bounds.height / 2);
        org.eclipse.swt.graphics.Image capture = new org.eclipse.swt.graphics.Image(display, 1, 1);
        try {
            org.eclipse.swt.graphics.GC screen = new org.eclipse.swt.graphics.GC(display);
            try {
                screen.copyArea(capture, pixel.x, pixel.y);
            } finally {
                screen.dispose();
            }
            org.eclipse.swt.graphics.ImageData data = capture.getImageData();
            org.eclipse.swt.graphics.RGB rgb = data.palette.getRGB(data.getPixel(0, 0));
            return rgb.red >= 250 && rgb.green <= 5 && rgb.blue <= 5;
        } finally {
            capture.dispose();
        }
    }

    private static void awaitNativeHeaderPixel(Display display, org.eclipse.swt.widgets.Control beneath,
            org.eclipse.swt.widgets.Canvas header, boolean expectedRed) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        int stable = 0;
        while (System.nanoTime() < deadline) {
            beneath.redraw();
            beneath.update();
            if (header.getVisible()) {
                header.redraw();
                header.update();
            }
            for (int delivered = 0; delivered < 1000 && display.readAndDispatch(); delivered++) {
                // Deliver native paints and display-level compositor changes.
            }
            display.update();
            stable = headerIsRedOnScreen(display, header) == expectedRed ? stable + 1 : 0;
            if (stable >= 2) return;
            Thread.sleep(30);
        }
        fail("SWT screen sample did not settle to expected pinned-header color (red="
                + expectedRed + ") after native paints");
    }

}
