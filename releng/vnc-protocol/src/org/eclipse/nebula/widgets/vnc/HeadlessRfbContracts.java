/*******************************************************************************
 * Copyright (c) 2026 Contributors to the Nebula project.
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.nebula.widgets.vnc;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pure Java, no-JUnit/no-Maven smoke gate for the exact RFB product sources.
 * This complements, but never replaces, Tycho/SWT native acceptance.
 */
public final class HeadlessRfbContracts {
    private HeadlessRfbContracts() { }

    public static void main(String[] args) throws Exception {
        tightFourKDesktopAsLegalRects();
        tilePaletteAndRre();
        vencryptCertificateOnly();
        richCursorPixelsAndBounds();
        boundedAtomicQueue();
        legacyVncResponse();
        inputEventsOverLoopback();
        streamNoSymbolWireContract();
        hextileTileStatesAndRawFlags();
        System.out.println("NEBULA_RFB_HEADLESS=PASSED 9");
    }

    private static void tightFourKDesktopAsLegalRects() throws IOException {
        int stride = 4096;
        int[] frame = new int[stride * 2];
        byte[] red = {(byte) 0x80, 0x11, 0x22, 0x33};
        byte[] green = {(byte) 0x80, 0x44, 0x55, 0x66};
        try (RfbTightDecoder decoder = new RfbTightDecoder()) {
            decoder.decode(input(red), frame, stride, 0, 0, 2048, 2);
            decoder.decode(input(green), frame, stride, 2048, 0, 2048, 2);
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < stride; col++) {
                    check(frame[row * stride + col] ==
                            (col < 2048 ? 0x112233 : 0x445566),
                            "Incorrect split 4K Tight framebuffer");
                }
            }
            boolean rejected = false;
            try {
                decoder.decode(input(red), frame, stride, 0, 0, 2049, 2);
            } catch (IOException expected) {
                rejected = true;
            }
            check(rejected, "A single >2048px Tight rectangle must be rejected");
        }
    }

    private static void tilePaletteAndRre() throws IOException {
        int[] paletteFrame = new int[2];
        byte[] packedTile = {2, 0x33, 0x22, 0x11, 0x66, 0x55, 0x44, 0x40};
        int[] rreFrame = new int[1];
        byte[] rre = {0, 0, 0, 0, 0x33, 0x22, 0x11, 0};
        try (RfbTileDecoder decoder = new RfbTileDecoder()) {
            decoder.decodeTrle(input(packedTile), paletteFrame, 2, 0, 0, 2, 1);
            decoder.decodeRre(input(rre), rreFrame, 1, 0, 0, 1, 1);
        }
        check(Arrays.equals(paletteFrame, new int[] {0x112233, 0x445566}),
                "TRLE packed palette incorrect");
        check(rreFrame[0] == 0x112233, "RRE background incorrect");
    }

    private static void vencryptCertificateOnly() throws IOException {
        // Server: v0.2 accepted, one offered subtype X509None=260, final ACK.
        byte[] offer = {0, 2, 0, 1, 0, 0, 1, 4, 1};
        ByteArrayOutputStream response = new ByteArrayOutputStream();
        int selected = RfbVeNCrypt.negotiate(input(offer),
                new DataOutputStream(response), false);
        check(selected == RfbVeNCrypt.X509_NONE, "VeNCrypt subtype mismatch");
        check(Arrays.equals(response.toByteArray(), new byte[] {0, 2, 0, 0, 1, 4}),
                "VeNCrypt version/subtype output mismatch");
        boolean rejected = false;
        try {
            RfbVeNCrypt.negotiate(input(offer),
                    new DataOutputStream(new ByteArrayOutputStream()), true);
        } catch (IOException expected) {
            rejected = true;
        }
        check(rejected, "VeNCrypt must not downgrade requested VNC authentication");
    }

    private static void richCursorPixelsAndBounds() throws IOException {
        byte[] packed = {0, 0, (byte) 255, 0, 0, (byte) 255, 0, 0, (byte) 0xc0};
        RfbCursorDecoder.Shape shape =
                RfbCursorDecoder.readRich(input(packed), 1, 0, 2, 1);
        check(shape.width() == 2 && shape.hotspotX() == 1,
                "RichCursor size/hotspot invalid");
        check(Arrays.equals(shape.argbCopy(), new int[] {0xffff0000, 0xff00ff00}),
                "RichCursor RGB/opacity invalid");
        boolean rejected = false;
        try {
            RfbCursorDecoder.readRich(input(packed), 0, 0, 513, 1);
        } catch (IOException expected) {
            rejected = true;
        }
        check(rejected, "Oversized RichCursor must fail closed");
    }

    private static void boundedAtomicQueue() {
        AtomicInteger bytes = new AtomicInteger();
        check(RfbClient.reserveQueueBytes(bytes, 4 * 1024 * 1024),
                "A full 4MiB queue reservation must be supported");
        check(!RfbClient.reserveQueueBytes(bytes, 1),
                "Queue must reject excess bytes");
        check(bytes.get() == 4 * 1024 * 1024,
                "Queue budget must not increase on rejection");
        check(!RfbClient.reserveQueueBytes(bytes, -1),
                "Negative queue packet length must be rejected");
    }

    private static void legacyVncResponse() throws IOException {
        byte[] challenge = new byte[16];
        byte[] answer = RfbClient.vncResponse(challenge, new char[] {'s','e','c','r','e','t'});
        check(answer.length == 16, "Legacy VNC challenge-response length");
        Arrays.fill(answer, (byte) 0);
    }

    /** RFC 6143 Hextile raw-bit precedence and carried color invariants. */
    private static void hextileTileStatesAndRawFlags() throws IOException {
        // Raw ignores all other flag bits; wire pixels are B,G,R,pad.
        int[] raw = new int[1];
        RfbHextileDecoder.decode(input(new byte[] {
                (byte) 0xff, 0x33, 0x22, 0x11, 0
        }), raw, 1, 0, 0, 1, 1);
        check(raw[0] == 0x112233, "Hextile Raw should ignore non-Raw flags");

        // A 17x1 rectangle has two tiles; background carries to tile two.
        int[] carried = new int[17];
        RfbHextileDecoder.decode(input(new byte[] {
                2, 0x33, 0x22, 0x11, 0, 0
        }), carried, 17, 0, 0, 17, 1);
        for (int rgb : carried) {
            check(rgb == 0x112233, "Hextile background did not carry");
        }
        boolean invalid = false;
        try {
            RfbHextileDecoder.decode(input(new byte[] {0}), new int[1],
                    1, 0, 0, 1, 1);
        } catch (IOException expected) {
            invalid = true;
        }
        check(invalid, "Hextile first non-Raw tile must supply background");

        invalid = false;
        try {
            RfbHextileDecoder.decode(input(new byte[] {30}), new int[1],
                    1, 0, 0, 1, 1);
        } catch (IOException expected) {
            invalid = true;
        }
        check(invalid, "Hextile colored subrectangles cannot specify foreground");
    }

    /** Tests actual RFB 3.8 packets without SWT, Tycho, or external servers. */
    private static void inputEventsOverLoopback() throws Exception {
        try (ServerSocket server = new ServerSocket(
                    0, 1, InetAddress.getByName("127.0.0.1"))) {
            ExecutorService peerPool = Executors.newSingleThreadExecutor();
            CountDownLatch connected = new CountDownLatch(1);
            CountDownLatch frameReady = new CountDownLatch(1);
            AtomicReference<RfbClient.Frame> receivedFrame = new AtomicReference<>();
            Future<?> peer = peerPool.submit(() -> {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(5000);
                    DataInputStream in = new DataInputStream(socket.getInputStream());
                    DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                    out.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                    byte[] banner = new byte[12];
                    in.readFully(banner);
                    check(Arrays.equals(banner,
                            "RFB 003.008\n".getBytes(StandardCharsets.US_ASCII)),
                            "Client RFB version mismatch");
                    out.writeByte(1); // one supported security method
                    out.writeByte(1); // None; permitted on loopback only
                    out.flush();
                    check(in.readUnsignedByte() == 1, "No-security selection");
                    out.writeInt(0); // successful SecurityResult
                    out.flush();
                    check(in.readUnsignedByte() == 1, "Shared desktop flag");
                    out.writeShort(2);
                    out.writeShort(1);
                    out.write(new byte[16]); // server's pixel format
                    out.writeInt(0); // empty desktop name
                    out.flush();

                    in.skipNBytes(20); // client SetPixelFormat
                    check(in.readUnsignedByte() == 2, "SetEncodings type");
                    in.skipNBytes(1);
                    int codecs = in.readUnsignedShort();
                    check(codecs >= 7 && codecs <= 24, "Invalid encoding count");
                    in.skipNBytes(4L * codecs);
                    check(in.readUnsignedByte() == 3, "Initial FramebufferUpdateRequest");
                    in.skipNBytes(9);

                    check(in.readUnsignedByte() == 5, "PointerEvent type");
                    check(in.readUnsignedByte() == 1, "Pointer button mask");
                    check(in.readUnsignedShort() == 1 && in.readUnsignedShort() == 0,
                            "Pointer coordinates");
                    check(in.readUnsignedByte() == 4, "KeyEvent down type");
                    check(in.readUnsignedByte() == 1, "KeyEvent down state");
                    in.skipNBytes(2);
                    check(in.readInt() == 0x41, "KeyEvent down keysym");
                    check(in.readUnsignedByte() == 4, "KeyEvent up type");
                    check(in.readUnsignedByte() == 0, "KeyEvent up state");
                    in.skipNBytes(2);
                    check(in.readInt() == 0x41, "KeyEvent up keysym");
                    check(in.readUnsignedByte() == 6, "ClientCutText type");
                    in.skipNBytes(3);
                    int length = in.readInt();
                    check(length == 4, "Latin-1 clipboard byte length");
                    byte[] clipboard = new byte[length];
                    in.readFully(clipboard);
                    check("café".equals(new String(clipboard,
                            StandardCharsets.ISO_8859_1)),
                            "Latin-1 clipboard wire contents");

                    // A legal LastRect ends the update despite a placeholder
                    // count of 65535, without waiting for any more rectangles.
                    out.writeByte(0); // FramebufferUpdate
                    out.writeByte(0); // padding
                    out.writeShort(65535);
                    out.writeShort(0); out.writeShort(0); // Raw rect origin
                    out.writeShort(2); out.writeShort(1); // 2x1
                    out.writeInt(0); // Raw
                    out.write(new byte[] {0x33, 0x22, 0x11, 0,
                            0x66, 0x55, 0x44, 0});
                    out.writeShort(0); out.writeShort(0); // LastRect pos
                    out.writeShort(0); out.writeShort(0); // LastRect empty
                    out.writeInt(-224);
                    out.flush();
                    check(frameReady.await(4, TimeUnit.SECONDS),
                            "LastRect did not complete the advertised update");
                } catch (Exception error) {
                    throw new AssertionError("RFB scripted loopback peer failed", error);
                }
            });
            try (RfbClient client = new RfbClient(new RfbClient.Listener() {
                @Override
                public void connected(String title, int width, int height) {
                    check(width == 2 && height == 1, "ServerInit dimensions");
                    connected.countDown();
                }

                @Override
                public void frame(RfbClient.Frame snapshot) {
                    if (snapshot.sequence() >= 2) {
                        receivedFrame.set(snapshot);
                        frameReady.countDown();
                    }
                }
            })) {
                client.connectAsync("127.0.0.1", server.getLocalPort(), null, false);
                check(connected.await(5, TimeUnit.SECONDS), "RFB loopback handshake timeout");
                check(!client.pointer(1, 2, 0), "Pointer outside framebuffer accepted");
                check(client.pointer(1, 1, 0), "Pointer packet rejected");
                check(!client.key(true, 0), "Invalid zero keysym accepted");
                check(client.key(true, 0x41) && client.key(false, 0x41),
                        "Valid key packet rejected");
                check(client.sendClipboard("café"), "Latin-1 clipboard rejected");
                boolean refused = false;
                try {
                    client.sendClipboard("\u20ac");
                } catch (IllegalArgumentException expected) {
                    refused = true;
                }
                check(refused, "Unsupported legacy clipboard Unicode accepted");
                peer.get(6, TimeUnit.SECONDS);
                check(frameReady.await(3, TimeUnit.SECONDS),
                        "Frame not published after LastRect");
                check(Arrays.equals(receivedFrame.get().rgbCopy(),
                        new int[] {0x112233, 0x445566}),
                        "Decoded LastRect pixel data incorrect");
            } finally {
                peerPool.shutdownNow();
            }
        }
    }

    /** Validate caller-owned stream NoSymbol semantics on the actual Java 21 RFB client. */
    private static void streamNoSymbolWireContract() throws IOException {
        ByteArrayOutputStream serverBytes = new ByteArrayOutputStream();
        DataOutputStream server = new DataOutputStream(serverBytes);
        server.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII));
        server.writeByte(1); // one offered security type
        server.writeByte(1); // explicitly approved None
        server.writeInt(0); // SecurityResult OK
        server.writeShort(2); // framebuffer width
        server.writeShort(1); // framebuffer height
        server.write(new byte[16]); // server pixel format
        server.writeInt(0); // empty desktop name

        ByteArrayOutputStream outbound = new ByteArrayOutputStream();
        try (RfbClient client = RfbClient.open(
                new ByteArrayInputStream(serverBytes.toByteArray()), outbound, true)) {
            int before = outbound.size();
            boolean rejected = false;
            try {
                client.sendKey(true, 0);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            check(rejected, "NoSymbol key press must be refused");
            rejected = false;
            try {
                client.sendKey(false, 0);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            check(rejected && outbound.size() == before,
                    "NoSymbol key release must be refused without writing bytes");

            client.sendKey(true, 0x41);
            client.sendKey(false, 0x41);
            byte[] sent = outbound.toByteArray();
            check(sent.length == before + 16, "Valid key down/up wire length must be 16 bytes");
            DataInputStream events = new DataInputStream(
                    new ByteArrayInputStream(sent, before, 16));
            check(events.readUnsignedByte() == 4 && events.readUnsignedByte() == 1
                            && events.readUnsignedShort() == 0 && events.readInt() == 0x41,
                    "Valid key press wire packet changed");
            check(events.readUnsignedByte() == 4 && events.readUnsignedByte() == 0
                            && events.readUnsignedShort() == 0 && events.readInt() == 0x41
                            && events.available() == 0,
                    "Valid key release wire packet changed");

            client.close();
            boolean closed = false;
            try {
                client.sendKey(true, 0);
            } catch (IOException expected) {
                closed = true;
            }
            check(closed, "Closed stream must preserve IOException precedence");
        }
    }

    private static DataInputStream input(byte[] bytes) {
        return new DataInputStream(new ByteArrayInputStream(bytes));
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
