/* SPDX-License-Identifier: EPL-2.0 */
package org.eclipse.nebula.widgets.vnc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

/** Bounded, deterministic protocol tests; no sockets or live VNC server. */
public final class RfbProtocolTest {
    private static byte[] update() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(0); out.writeByte(0); out.writeShort(1);
        out.writeShort(0); out.writeShort(0); out.writeShort(2); out.writeShort(1);
        out.writeInt(0); // Raw
        out.write(new byte[] {0x11,0x22,0x33,0, (byte) 0xff,0,0,0});
        return bytes.toByteArray();
    }

    private static byte[] scriptedServer(int security, int width, int height, byte[] updates)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII));
        out.writeByte(1); out.writeByte(security);
        out.writeInt(0); // success result
        out.writeShort(width); out.writeShort(height);
        out.write(new byte[16]); // server pixel format
        out.writeInt(4);
        out.write("demo".getBytes(StandardCharsets.US_ASCII));
        out.write(updates);
        return bytes.toByteArray();
    }

    @Test
    public void rawAndOverlapPreservePixelsAndProtectSnapshots() throws IOException {
        RfbFramebuffer framebuffer = new RfbFramebuffer(4, 3);
        byte[] raw = {1,2,3,0,4,5,6,0,7,8,9,0,10,11,12,0};
        framebuffer.readRaw(new DataInputStream(new ByteArrayInputStream(raw)),0,0,4,1);
        assertEquals(0xff030201, framebuffer.snapshot().argb()[0]);
        framebuffer.copyRect(0, 1, 4, 1, 0, 0);
        framebuffer.copyRect(0, 2, 4, 1, 0, 1);
        assertEquals(0xff030201, framebuffer.snapshot().argb()[8]);
        framebuffer.copyRect(1, 0, 3, 1, 0, 0);
        assertEquals(0xff030201, framebuffer.snapshot().argb()[1]);
        int[] snapshot = framebuffer.snapshot().argb();
        snapshot[0] = 0;
        assertEquals(0xff030201, framebuffer.snapshot().argb()[0]);
        assertThrows(IllegalArgumentException.class, () -> framebuffer.copyRect(3,2,2,1,0,0));
        assertThrows(IllegalArgumentException.class, () -> new RfbFramebuffer(8192,8192));
    }

    @Test
    public void protocolWireUpdatesAndExplicitSecurityRefusal() throws IOException {
        byte[] bytes = scriptedServer(1, 2, 1, update());
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (RfbClient client = RfbClient.open(new ByteArrayInputStream(bytes), output, true)) {
            assertEquals("demo", client.desktopName());
            assertEquals(0xff332211, client.nextFrame().argb()[0]);
            assertEquals(0xff0000ff, client.currentFrame().argb()[1]);
            client.sendPointer(1, 0, 1);
            client.sendKey(true, 0x61);
            assertTrue(output.size() > 30);
        }
        assertThrows(IOException.class,
                () -> RfbClient.open(new ByteArrayInputStream(bytes), new ByteArrayOutputStream(), false));
        byte[] incompatible = scriptedServer(2, 2, 1, update());
        assertThrows(IOException.class,
                () -> RfbClient.open(new ByteArrayInputStream(incompatible), new ByteArrayOutputStream(), true));
    }
    @Test
    public void unsupportedVersionAndMalformedInitializationFailClosed() throws IOException {
        byte[] version = scriptedServer(1, 2, 1, update());
        version[10] = '7';
        assertThrows(IOException.class,
                () -> RfbClient.open(new ByteArrayInputStream(version), new ByteArrayOutputStream(), true));
        byte[] zeroWidth = scriptedServer(1, 0, 1, update());
        assertThrows(IOException.class,
                () -> RfbClient.open(new ByteArrayInputStream(zeroWidth), new ByteArrayOutputStream(), true));
        assertThrows(IOException.class,
                () -> RfbClient.open(new ByteArrayInputStream(new byte[] {1,2,3}),
                        new ByteArrayOutputStream(), true));
    }

    @Test
    public void unknownEncodingAndOutOfBoundsRectangleFailClosed() throws IOException {
        ByteArrayOutputStream unknown = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(unknown);
        out.writeByte(0); out.writeByte(0); out.writeShort(1);
        out.writeShort(0); out.writeShort(0); out.writeShort(2); out.writeShort(1);
        out.writeInt(42);
        try (RfbClient client = RfbClient.open(new ByteArrayInputStream(scriptedServer(1,2,1,unknown.toByteArray())),
                new ByteArrayOutputStream(), true)) {
            assertThrows(IOException.class, client::nextFrame);
        }
        ByteArrayOutputStream outside = new ByteArrayOutputStream();
        DataOutputStream dst = new DataOutputStream(outside);
        dst.writeByte(0); dst.writeByte(0); dst.writeShort(1);
        dst.writeShort(1); dst.writeShort(0); dst.writeShort(2); dst.writeShort(1);
        dst.writeInt(0);
        try (RfbClient client = RfbClient.open(new ByteArrayInputStream(scriptedServer(1,2,1,outside.toByteArray())),
                new ByteArrayOutputStream(), true)) {
            assertThrows(IOException.class, client::nextFrame);
        }
    }

    @Test
    public void desktopResizeRequestsFullRefresh() throws IOException {
        ByteArrayOutputStream update = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(update);
        out.writeByte(0); out.writeByte(0); out.writeShort(1);
        out.writeShort(65535); out.writeShort(32768); // DesktopSize origin is ignored
        out.writeShort(3); out.writeShort(2);
        out.writeInt(-223); // DesktopSize
        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        try (RfbClient client = RfbClient.open(new ByteArrayInputStream(scriptedServer(1,2,1,update.toByteArray())),
                wire, true)) {
            RfbFramebuffer.Frame frame = client.nextFrame();
            assertEquals(3,frame.width());
            assertEquals(2,frame.height());
        }
        byte[] sent = wire.toByteArray();
        assertEquals(3, sent[sent.length - 10] & 0xff); // FramebufferUpdateRequest
        assertEquals(0, sent[sent.length - 9] & 0xff); // full, not incremental
    }


    @Test
    public void desktopResizeInvalidDimensionsFailClosed() throws IOException {
        ByteArrayOutputStream update = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(update);
        out.writeByte(0); out.writeByte(0); out.writeShort(1);
        out.writeShort(65535); out.writeShort(1); // position is still ignored
        out.writeShort(0); out.writeShort(2); // invalid zero-width framebuffer
        out.writeInt(-223); // DesktopSize
        try (RfbClient client = RfbClient.open(
                new ByteArrayInputStream(scriptedServer(1, 2, 1, update.toByteArray())),
                new ByteArrayOutputStream(), true)) {
            assertThrows(IOException.class, client::nextFrame);
        }
    }

    @Test
    public void streamNoSymbolIsRejectedWithoutWritingKeyboardPacket() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (RfbClient client = RfbClient.open(
                new ByteArrayInputStream(scriptedServer(1, 2, 1, new byte[0])),
                output, true)) {
            int before = output.size();
            assertThrows(IllegalArgumentException.class, () -> client.sendKey(true, 0));
            assertThrows(IllegalArgumentException.class, () -> client.sendKey(false, 0));
            assertEquals(before, output.size());

            client.sendKey(true, 0x41);
            client.sendKey(false, 0x41);
            byte[] sent = output.toByteArray();
            assertEquals(before + 16, sent.length);
            DataInputStream events = new DataInputStream(
                    new ByteArrayInputStream(sent, before, 16));
            assertEquals(4, events.readUnsignedByte());
            assertEquals(1, events.readUnsignedByte());
            assertEquals(0, events.readUnsignedShort());
            assertEquals(0x41, events.readInt());
            assertEquals(4, events.readUnsignedByte());
            assertEquals(0, events.readUnsignedByte());
            assertEquals(0, events.readUnsignedShort());
            assertEquals(0x41, events.readInt());
            assertEquals(0, events.available());

            client.close();
            assertThrows(IOException.class, () -> client.sendKey(true, 0));
        }
    }


    @Test
    public void dispatcherNoSymbolErrorClosesQueueAndNotifies() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        AtomicReference<IOException> observed = new AtomicReference<>();
        CountDownLatch notified = new CountDownLatch(1);
        try (RfbClient client = RfbClient.open(
                    new ByteArrayInputStream(scriptedServer(1, 2, 1, new byte[0])),
                    output, true);
             RfbInputDispatcher sender = new RfbInputDispatcher(client, problem -> {
                 observed.set(problem);
                 notified.countDown();
             })) {
            int before = output.size();
            assertTrue(sender.offerKey(true, 0));
            assertTrue("Runtime error should reach listener",
                    notified.await(5, TimeUnit.SECONDS));
            assertNotNull(observed.get());
            assertTrue(observed.get().getCause() instanceof IllegalArgumentException);
            assertFalse("Dead input worker must reject new commands",
                    sender.offerKey(true, 0x41));
            assertEquals(before, output.size());
        }
    }

    @Test
    public void dispatcherTransportErrorClosesQueueAndNotifies() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        AtomicBoolean failWrites = new AtomicBoolean(false);
        OutputStream sink = new OutputStream() {
            @Override public void write(int value) throws IOException {
                if (failWrites.get()) {
                    throw new IOException("injected RFB write failure");
                }
                output.write(value);
            }
        };
        AtomicReference<IOException> observed = new AtomicReference<>();
        CountDownLatch notified = new CountDownLatch(1);
        try (RfbClient client = RfbClient.open(
                    new ByteArrayInputStream(scriptedServer(1, 2, 1, new byte[0])),
                    sink, true);
             RfbInputDispatcher sender = new RfbInputDispatcher(client, problem -> {
                 observed.set(problem);
                 notified.countDown();
             })) {
            int before = output.size();
            failWrites.set(true);
            assertTrue(sender.offerKey(true, 0x41));
            assertTrue("I/O error should reach listener",
                    notified.await(5, TimeUnit.SECONDS));
            assertNotNull(observed.get());
            assertEquals("injected RFB write failure", observed.get().getMessage());
            assertFalse(sender.offerPointer(1, 0, 0));
            assertEquals(before, output.size());
        }
    }

    @Test
    public void oversizedServerClipboardAndTruncatedRawFailClosed() throws IOException {
        ByteArrayOutputStream clipboard = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(clipboard);
        out.writeByte(3); out.write(new byte[3]); out.writeInt(65_537);
        try (RfbClient client = RfbClient.open(new ByteArrayInputStream(
                scriptedServer(1,2,1,clipboard.toByteArray())), new ByteArrayOutputStream(), true)) {
            assertThrows(IOException.class, client::nextFrame);
        }
        byte[] complete = update();
        byte[] truncated = new byte[complete.length - 1];
        System.arraycopy(complete,0,truncated,0,truncated.length);
        try (RfbClient client = RfbClient.open(new ByteArrayInputStream(
                scriptedServer(1,2,1,truncated)),new ByteArrayOutputStream(),true)) {
            assertThrows(IOException.class,client::nextFrame);
        }
    }

}
