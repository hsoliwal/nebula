/*******************************************************************************
 * Copyright (c) 2026 Contributors to the Nebula project.
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.nebula.widgets.vnc;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure Java, single-reader Hextile (encoding 5) decoder for little-endian
 * 32bpp RGB888. Validation precedes all caller framebuffer mutations.
 *
 * <p>Raw tiles store at most 256 decoded pixels; other tiles store one
 * background and their ordered subrectangles. This bounded-per-tile command
 * journal switches to one private full-rectangle scratch array after a bounded
 * 512 KiB estimated command budget and never mutates caller pixels on failure.
 * No SWT objects or native buffers are owned by this class.</p>
 */
final class RfbHextileDecoder {
    private static final int RAW = 1;
    private static final int BACKGROUND = 2;
    private static final int FOREGROUND = 4;
    private static final int ANY_SUBRECTS = 8;
    private static final int COLORED_SUBRECTS = 16;
    private static final int MAX_PIXELS = 16_777_216;
    private static final long JOURNAL_BUDGET_BYTES = 512L * 1024;
    private static final Subrect[] EMPTY = new Subrect[0];

    private RfbHextileDecoder() { }

    static void decode(DataInputStream input, int[] framebuffer, int stride,
            int x, int y, int w, int h) throws IOException {
        if (input == null || framebuffer == null || x < 0 || y < 0
                || w <= 0 || h <= 0 || stride <= 0
                || (long) x + w > stride
                || (y + (long) h) * stride > framebuffer.length
                || (long) w * h > MAX_PIXELS) {
            throw new IOException("Hextile rectangle is outside the framebuffer");
        }
        int background = 0;
        int foreground = 0;
        boolean backgroundValid = false;
        boolean foregroundValid = false;
        // Fixed 16-pixel scanline; only completed pixels are kept per Raw tile.
        byte[] scanline = new byte[16 * 4];
        StagedRectangle staged = new StagedRectangle(w, h);
        int bottom = y + h;
        int right = x + w;
        for (int top = y; top < bottom; top += 16) {
            int th = Math.min(16, bottom - top);
            for (int left = x; left < right; left += 16) {
                int tw = Math.min(16, right - left);
                int flags = input.readUnsignedByte();
                if ((flags & RAW) != 0) {
                    // RFC 6143: ignore all other bits when Raw is set.
                    if (staged.isDetached()) {
                        // Validated Raw pixels may enter PRIVATE scratch directly.
                        // A later IOException still leaves caller-owned pixels intact.
                        staged.readRaw(input, scanline, left - x, top - y, tw, th);
                    } else {
                        int[] pixels = new int[tw * th];
                        for (int row = 0; row < th; row++) {
                            input.readFully(scanline, 0, tw * 4);
                            for (int col = 0, pos = 0; col < tw; col++, pos += 4) {
                                int blue = scanline[pos] & 255;
                                int green = scanline[pos + 1] & 255;
                                int red = scanline[pos + 2] & 255;
                                pixels[row * tw + col] = (red << 16) | (green << 8) | blue;
                            }
                        }
                        staged.add(new RawTile(left - x, top - y, tw, th, pixels),
                                64L + (long) pixels.length * Integer.BYTES);
                    }
                    backgroundValid = false;
                    foregroundValid = false;
                    continue;
                }
                if ((flags & ~(BACKGROUND | FOREGROUND | ANY_SUBRECTS | COLORED_SUBRECTS)) != 0) {
                    throw new IOException("Reserved Hextile flags without Raw");
                }
                if ((flags & FOREGROUND) != 0 && (flags & COLORED_SUBRECTS) != 0) {
                    throw new IOException("Hextile ForegroundSpecified conflicts with SubrectsColored");
                }
                if ((flags & BACKGROUND) != 0) {
                    background = readRgb(input);
                    backgroundValid = true;
                }
                if (!backgroundValid) {
                    throw new IOException("First non-Raw Hextile tile requires a background");
                }
                if ((flags & FOREGROUND) != 0) {
                    foreground = readRgb(input);
                    foregroundValid = true;
                }
                if ((flags & COLORED_SUBRECTS) != 0) {
                    foregroundValid = false;
                }
                boolean detached = staged.isDetached();
                Subrect[] subrectangles = EMPTY;
                if (detached) {
                    // Only the detached, private rectangle may be mutated
                    // before later Hextile syntax has been validated.
                    staged.fillPrivate(left - x, top - y, tw, th, background);
                }
                if ((flags & ANY_SUBRECTS) != 0) {
                    int count = input.readUnsignedByte();
                    boolean colored = (flags & COLORED_SUBRECTS) != 0;
                    if (count > 0 && !colored && !foregroundValid) {
                        throw new IOException("Hextile subrectangles have no foreground color");
                    }
                    if (count > 0 && !detached) {
                        subrectangles = new Subrect[count];
                    }
                    for (int i = 0; i < count; i++) {
                        int color = colored ? readRgb(input) : foreground;
                        int position = input.readUnsignedByte();
                        int size = input.readUnsignedByte();
                        int sx = position >>> 4;
                        int sy = position & 15;
                        int sw = (size >>> 4) + 1;
                        int sh = (size & 15) + 1;
                        if (sx + sw > tw || sy + sh > th) {
                            throw new IOException("Hextile subrectangle exceeds tile");
                        }
                        if (detached) {
                            staged.fillPrivate(left - x + sx, top - y + sy,
                                    sw, sh, color);
                        } else {
                            subrectangles[i] = new Subrect(sx, sy, sw, sh, color);
                        }
                    }
                } else if ((flags & COLORED_SUBRECTS) != 0) {
                    throw new IOException("Hextile colored-subrect flag without subrectangles");
                }
                if (!detached) {
                    staged.add(new SolidTile(left - x, top - y, tw, th, background,
                            subrectangles), 64L + 48L * subrectangles.length);
                }
            }
        }
        // No failure may publish an incomplete rectangle. Commit only here.
        staged.commit(framebuffer, stride, x, y);
    }

    private static int readRgb(DataInputStream input) throws IOException {
        int blue = input.readUnsignedByte();
        int green = input.readUnsignedByte();
        int red = input.readUnsignedByte();
        input.readUnsignedByte(); // 32-bit alignment byte
        return (red << 16) | (green << 8) | blue;
    }

    private static void fill(int[] target, int stride, int x, int y,
            int w, int h, int color) {
        for (int row = 0; row < h; row++) {
            int from = (y + row) * stride + x;
            Arrays.fill(target, from, from + w, color);
        }
    }

    /**
     * Bound retained tile commands, switching to a detached full rectangle
     * before a malicious or very skinny frame can accumulate unbounded objects.
     * A failed read never writes to the caller's framebuffer.
     */
    private static final class StagedRectangle {
        private final int width;
        private final int height;
        private List<PendingTile> commands = new ArrayList<>();
        private long estimatedBytes;
        private int[] scratch;

        StagedRectangle(int width, int height) {
            this.width = width;
            this.height = height;
        }

        boolean isDetached() {
            return scratch != null;
        }

        /** Decode Raw directly into detached scratch, never caller-owned memory. */
        void readRaw(DataInputStream input, byte[] scanline,
                int relX, int relY, int tw, int th) throws IOException {
            int[] privateFrame = scratch;
            for (int row = 0; row < th; row++) {
                input.readFully(scanline, 0, tw * 4);
                int offset = (relY + row) * width + relX;
                for (int col = 0, pos = 0; col < tw; col++, pos += 4) {
                    int blue = scanline[pos] & 255;
                    int green = scanline[pos + 1] & 255;
                    int red = scanline[pos + 2] & 255;
                    privateFrame[offset + col] = (red << 16) | (green << 8) | blue;
                }
            }
        }

        void fillPrivate(int relX, int relY, int w, int h, int rgb) {
            RfbHextileDecoder.fill(scratch, width, relX, relY, w, h, rgb);
        }

        void add(PendingTile command, long cost) {
            if (scratch != null) {
                throw new IllegalStateException("journal command after scratch transition");
            }
            commands.add(command);
            estimatedBytes += cost;
            if (estimatedBytes > JOURNAL_BUDGET_BYTES) {
                // The validated rectangle pixel limit bounds this array to
                // MAX_PIXELS * Integer.BYTES (64 MiB). It remains private.
                int[] detached = new int[width * height];
                for (PendingTile pending : commands) {
                    pending.commit(detached, width, 0, 0);
                }
                scratch = detached;
                commands.clear();
                commands = null;
            }
        }

        void commit(int[] destination, int stride, int offsetX, int offsetY) {
            if (scratch != null) {
                for (int row = 0; row < height; row++) {
                    System.arraycopy(scratch, row * width, destination,
                            (offsetY + row) * stride + offsetX, width);
                }
            } else {
                for (PendingTile pending : commands) {
                    pending.commit(destination, stride, offsetX, offsetY);
                }
            }
        }
    }

    private interface PendingTile {
        void commit(int[] framebuffer, int stride, int offsetX, int offsetY);
    }

    private record RawTile(int x, int y, int w, int h, int[] pixels) implements PendingTile {
        @Override
        public void commit(int[] framebuffer, int stride, int offsetX, int offsetY) {
            for (int row = 0; row < h; row++) {
                System.arraycopy(pixels, row * w, framebuffer,
                        (offsetY + y + row) * stride + offsetX + x, w);
            }
        }
    }

    private record SolidTile(int x, int y, int w, int h, int background,
            Subrect[] subrectangles) implements PendingTile {
        @Override
        public void commit(int[] framebuffer, int stride, int offsetX, int offsetY) {
            fill(framebuffer, stride, offsetX + x, offsetY + y, w, h, background);
            for (Subrect op : subrectangles) {
                fill(framebuffer, stride, offsetX + x + op.x, offsetY + y + op.y,
                        op.w, op.h, op.color);
            }
        }
    }

    private record Subrect(int x, int y, int w, int h, int color) { }
}
