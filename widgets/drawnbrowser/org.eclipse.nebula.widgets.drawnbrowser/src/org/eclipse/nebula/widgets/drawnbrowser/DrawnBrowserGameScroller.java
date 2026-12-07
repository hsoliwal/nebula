/*******************************************************************************
 * Copyright (c) 2026 Synexia and contributors.
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 ******************************************************************************/
package org.eclipse.nebula.widgets.drawnbrowser;

import java.util.Objects;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Listener;

/**
 * Optional mobile-game gesture presentation for the original DrawnBrowser.
 * The SWT-owned browser retains text, focus, accessibility, layout and damage
 * control; this object consumes already-normalized pixel deltas and velocity.
 * No game engine, SDL3, SWT fork extension or second input owner is required.
 */
public final class DrawnBrowserGameScroller implements AutoCloseable {
    private static final int FRAME_MILLIS = 16;
    private static final double DECAY_PER_SECOND = 8.0;
    private static final double MAX_VELOCITY = 10_000.0;
    private static final double MIN_VELOCITY = 30.0;
    private static final double MAX_FRAME_SECONDS = 0.05;

    private final DrawnBrowser browser;
    private final Display display;
    private final Listener onDisposed = event -> close();
    private final Runnable tick = this::onFrame;
    private boolean closed, scheduled;
    private double velocity, subpixel;
    private long lastNanos;

    public DrawnBrowserGameScroller(DrawnBrowser browser) {
        this.browser = Objects.requireNonNull(browser, "browser");
        display = browser.getDisplay(); // UI-thread and widget-validity check
        browser.addListener(SWT.Dispose, onDisposed);
    }

    /**
     * Present a game-style pan without replacing the existing DrawnBrowser
     * scroll model or any nested HTML event handling. Finger moving upward
     * scrolls the document downward. Call from SWT's owning UI thread only.
     */
    public void pan(float pixelDx, float pixelDy) {
        checkOwner();
        if (!Float.isFinite(pixelDx) || !Float.isFinite(pixelDy)) throw new IllegalArgumentException("finite delta required");
        stopAnimation();
        scrollBy(-pixelDy);
    }

    /**
     * Two-contact centroid drag is supported. The original browser has no
     * public zoom/rotate API: scale/rotation are intentionally not applied.
     */
    public void transform(float pixelDx, float pixelDy, float scale, float rotationRadians) {
        checkOwner();
        if (!Float.isFinite(scale) || scale <= 0 || !Float.isFinite(rotationRadians))
            throw new IllegalArgumentException("finite transform required");
        pan(pixelDx, pixelDy);
    }

    /**
     * Opt-in kinetic scroll driven by the last normalized vertical finger
     * velocity (pixels/second). Uses the same SWT Display.timerExec scheduler
     * as the existing widget; no background game thread is created.
     */
    public void fling(float fingerVelocityY) {
        checkOwner();
        if (!Float.isFinite(fingerVelocityY)) throw new IllegalArgumentException("finite velocity required");
        stopAnimation();
        velocity = Math.max(-MAX_VELOCITY, Math.min(MAX_VELOCITY, -fingerVelocityY));
        if (Math.abs(velocity) < MIN_VELOCITY) { velocity = 0; return; }
        lastNanos = System.nanoTime();
        schedule();
    }

    /** Stop current kinetic movement; does not alter the page or pointer capture. */
    public void cancel() {
        checkOwner();
        stopAnimation();
    }

    public boolean isAnimating() {
        checkOwner();
        return scheduled;
    }

    private void checkOwner() {
        if (closed || browser.isDisposed()) SWT.error(SWT.ERROR_WIDGET_DISPOSED);
        browser.getDisplay(); // enforces SWT's native thread contract
    }

    private void scrollBy(double dy) {
        double desired = dy + subpixel;
        if (!Double.isFinite(desired)) return;
        // The kernel clamps gesture velocity. Nevertheless, callers may pass
        // arbitrarily large deltas. Never cast an unbounded double to int.
        long requested = Math.round(desired);
        subpixel = desired - requested;
        if (requested == 0) return;
        long before = browser.getScrollY();
        // Never add an unbounded long delta to even an int-sized scroll
        // position: saturate before adding rather than overflow to the top.
        long upper = (long) Integer.MAX_VALUE - before;
        long lower = -before;
        boolean clipped = requested > upper || requested < lower;
        long candidate = clipped ? (requested > 0 ? Integer.MAX_VALUE : 0) : before + requested;
        browser.setScrollY((int) candidate);
        if (clipped || browser.getScrollY() != candidate) subpixel = 0; // scrollbar clamped
    }

    private void schedule() {
        if (closed || scheduled || browser.isDisposed()) return;
        scheduled = true;
        display.timerExec(FRAME_MILLIS, tick);
    }

    private void stopAnimation() {
        velocity = 0;
        if (scheduled && !display.isDisposed()) display.timerExec(-1, tick);
        scheduled = false;
    }

    private void onFrame() {
        scheduled = false;
        if (closed || browser.isDisposed() || display.isDisposed()) return;
        long now = System.nanoTime();
        double seconds = Math.min(MAX_FRAME_SECONDS, Math.max(0.0, (now - lastNanos) / 1_000_000_000.0));
        lastNanos = now;
        double decay = Math.exp(-DECAY_PER_SECOND * seconds);
        double moved = velocity * (1.0 - decay) / DECAY_PER_SECOND;
        velocity *= decay;
        int before = browser.getScrollY();
        scrollBy(moved);
        if (closed || browser.isDisposed() || Math.abs(velocity) < MIN_VELOCITY
                || (Math.abs(moved) >= 1 && browser.getScrollY() == before)) {
            stopAnimation();
        } else {
            schedule();
        }
    }

    @Override public void close() {
        if (closed) return;
        if (!display.isDisposed() && Thread.currentThread() != display.getThread())
            SWT.error(SWT.ERROR_THREAD_INVALID_ACCESS);
        closed = true;
        stopAnimation();
        if (!browser.isDisposed()) browser.removeListener(SWT.Dispose, onDisposed);
    }
}
