/*******************************************************************************
 * Copyright (c) 2026 Contributors to the Nebula project.
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.nebula.widgets.vnc;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Standalone RFB 3.3/3.7/3.8 client with a single framebuffer reader and a
 * bounded asynchronous outgoing queue. No SWT objects are accessed by its
 * I/O threads. Designed for embedding by {@link VncCanvas} or other widgets.
 *
 * Supported encodings: Raw, CopyRect, RRE, Hextile, Tight, TRLE, ZRLE and DesktopSize. Only requested
 * encodings are accepted. Wire pixels use negotiated 32-bit little-endian
 * true color (8 bits each of red, green and blue).
 *
 * RFB "None" and DES-based VNC authentication provide no transport privacy.
 * Connections outside loopback require an explicit opt-in; use SSH tunnelling
 * or another secured transport when crossing a trust boundary.
 *
 * <p>{@link #open(InputStream, OutputStream, boolean)} instead creates a
 * synchronous RFB 3.8 session on caller-supplied, already-connected streams.
 * The host owns TLS/SSH, host identity, credentials, and connection policy.
 * Only RFB security type None is supported there and must be explicitly
 * enabled. Such a session never opens sockets, discovers hosts, or forwards
 * input implicitly; it is read with {@link #nextFrame()} and written with
 * {@link #sendPointer(int, int, int)} and {@link #sendKey(boolean, int)}.</p>
 */
public final class RfbClient implements AutoCloseable {

    public interface Listener {
        default void connected(String desktopName, int width, int height) { }
        default void frame(Frame frame) { }
        default void bell() { }
        default void clipboard(String text) { }
        default void cursor(CursorFrame shape) { }
        default void disconnected(IOException cause) { }
    }

    /**
     * Read-only snapshot. The framebuffer is cloned by the decoder before
     * publication. The returned public pixel array is a defensive copy.
     */
    public static final class Frame {
        private final int width;
        private final int height;
        private final int[] rgb;
        private final String title;
        private final long sequence;
        private final int dirtyX;
        private final int dirtyY;
        private final int dirtyWidth;
        private final int dirtyHeight;

        Frame(int width, int height, int[] rgb, String title, long sequence,
                int dirtyX, int dirtyY, int dirtyWidth, int dirtyHeight) {
            this(width, height, rgb, title, sequence,
                    dirtyX, dirtyY, dirtyWidth, dirtyHeight, true);
        }

        private Frame(int width, int height, int[] rgb, String title, long sequence,
                int dirtyX, int dirtyY, int dirtyWidth, int dirtyHeight,
                boolean copyPixels) {
            this.width = width;
            this.height = height;
            this.rgb = copyPixels ? rgb.clone() : rgb;
            this.title = title;
            this.sequence = sequence;
            this.dirtyX = dirtyX;
            this.dirtyY = dirtyY;
            this.dirtyWidth = dirtyWidth;
            this.dirtyHeight = dirtyHeight;
        }

        /**
         * Merge damage from a frame that the SWT event thread has not yet
         * presented. The newest immutable pixels remain authoritative, and
         * no second framebuffer clone is needed to widen the damage bounds.
         */
        Frame withAdditionalDamage(Frame previous) {
            if (previous == null) {
                return this;
            }
            if (previous.width != width || previous.height != height) {
                return new Frame(width, height, rgb, title, sequence,
                        0, 0, width, height, false);
            }
            int x0 = Math.min(dirtyX, previous.dirtyX);
            int y0 = Math.min(dirtyY, previous.dirtyY);
            int right = Math.max(dirtyX + dirtyWidth, previous.dirtyX + previous.dirtyWidth);
            int bottom = Math.max(dirtyY + dirtyHeight, previous.dirtyY + previous.dirtyHeight);
            return new Frame(width, height, rgb, title, sequence,
                    x0, y0, right - x0, bottom - y0, false);
        }

        public int width() { return width; }
        public int height() { return height; }
        public String title() { return title; }
        public long sequence() { return sequence; }
        /** Inclusive top-left of the changed region in remote pixel coordinates. */
        public int dirtyX() { return dirtyX; }
        public int dirtyY() { return dirtyY; }
        public int dirtyWidth() { return dirtyWidth; }
        public int dirtyHeight() { return dirtyHeight; }
        public int[] rgbCopy() { return rgb.clone(); }

        // Widget-side read-only use. No pixels array escapes to public callers.
        int[] rgbForDisplay() { return rgb; }
    }

    /** Immutable remote cursor shape; null in Listener.cursor means use default. */
    public static final class CursorFrame {
        private final int width, height, hotspotX, hotspotY;
        private final int[] argb;

        CursorFrame(RfbCursorDecoder.Shape decoded) {
            this.width = decoded.width();
            this.height = decoded.height();
            this.hotspotX = decoded.hotspotX();
            this.hotspotY = decoded.hotspotY();
            this.argb = decoded.argbCopy();
        }
        public int width() { return width; }
        public int height() { return height; }
        public int hotspotX() { return hotspotX; }
        public int hotspotY() { return hotspotY; }
        public int[] argbCopy() { return argb.clone(); }
        int[] argbForDisplay() { return argb; }
    }

    private static final int MAX_PIXELS = 16_777_216;
    private static final int MAX_TITLE_BYTES = 65_536;
    private static final int MAX_CLIPBOARD_BYTES = 1_048_576;
    private static final int MAX_QUEUE_SIZE = 256;
    private static final int MAX_QUEUE_BYTES = 4 * 1024 * 1024;
    private static final int ENCODING_RAW = 0;
    private static final int ENCODING_COPY_RECT = 1;
    private static final int ENCODING_HEXTILE = 5;
    private static final int ENCODING_RRE = 2;
    private static final int ENCODING_TRLE = 15;
    private static final int ENCODING_ZRLE = 16;
    private static final int ENCODING_TIGHT = 7;
    private static final int ENCODING_RICH_CURSOR = -239;
    private static final int ENCODING_X_CURSOR = -240;
    private static final int ENCODING_LAST_RECT = -224;
    private static final int ENCODING_DESKTOP_SIZE = -223;

    private final Listener listener;
    private final RfbTileDecoder tileDecoder = new RfbTileDecoder();
    private final RfbTightDecoder tightDecoder = new RfbTightDecoder();
    private final BlockingQueue<byte[]> outbound = new ArrayBlockingQueue<>(MAX_QUEUE_SIZE);
    private final AtomicInteger queuedBytes = new AtomicInteger();
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile Socket socket;
    /* Non-null only for a caller-owned stream session created by open(). */
    private final StreamSession streamSession;
    private volatile Thread readerThread;
    private volatile Thread writerThread;
    private volatile IOException writerFailure;
    private volatile int width;
    private volatile int height;
    private int[] framebuffer;
    // Reused exclusively by the single RFB reader thread (including Hextile).
    private byte[] rawScanline = new byte[0];
    private String title = "";
    private long sequence;

    public RfbClient(Listener listener) {
        this.listener = Objects.requireNonNull(listener, "listener");
        this.streamSession = null;
    }

    private RfbClient(StreamSession session) {
        this.listener = new Listener() { };
        this.streamSession = session;
    }

    /** Establish the RFB handshake only after the caller explicitly chooses its security policy. */
    public static RfbClient open(InputStream in, OutputStream out, boolean allowUnauthenticatedNone)
            throws IOException {
        return new RfbClient(new StreamSession(in, out, allowUnauthenticatedNone));
    }

    /** The server's desktop name of a caller-owned stream session. */
    public String desktopName() {
        return streamSession().desktopName;
    }

    /** The current framebuffer of a caller-owned stream session. */
    public RfbFramebuffer.Frame currentFrame() {
        return streamSession().framebuffer.frame();
    }

    /** Read the next completed framebuffer update; Bell and clipboard messages are ignored. */
    public RfbFramebuffer.Frame nextFrame() throws IOException {
        StreamSession session = streamSession();
        session.readUpdate();
        return session.framebuffer.frame();
    }

    /** Sends a pointer event on a caller-owned stream session. */
    public void sendPointer(int x, int y, int buttons) throws IOException {
        streamSession().sendPointer(x, y, buttons);
    }

    /** Sends a key event on a caller-owned stream session. */
    public void sendKey(boolean pressed, int keysym) throws IOException {
        streamSession().sendKey(pressed, keysym);
    }

    /* The live framebuffer of a stream session, painted by VncViewer.attach. */
    RfbFramebuffer streamFramebuffer() {
        return streamSession().framebuffer;
    }

    /* Reads one stream-session update without taking a whole-frame snapshot. */
    void readStreamUpdate() throws IOException {
        streamSession().readUpdate();
    }

    private StreamSession streamSession() {
        if (streamSession == null) {
            throw new IllegalStateException("Not a caller-owned stream session; use RfbClient.open");
        }
        return streamSession;
    }

    /**
     * Open from a worker. The caller's password is copied and is never held
     * after authentication. The caller should also clear its own char[].
     *
     * @param allowUnencryptedRemote explicit opt-in to non-loopback plaintext
     */
    public void connectAsync(String host, int port, char[] password, boolean allowUnencryptedRemote) {
        start(host, port, password, allowUnencryptedRemote, false, false);
    }

    /**
     * Connect to an RFB endpoint that is already wrapped in direct TLS.
     * Standard JVM trust anchors and HTTPS-style hostname verification apply.
     * This is intentionally not VeNCrypt security negotiation.
     */
    public void connectTlsAsync(String host, int port, char[] password) {
        start(host, port, password, false, true, false);
    }

    /**
     * Negotiate VeNCrypt v0.2 and require X509None or X509Vnc, with default
     * JVM certificate trust and hostname verification. Never silently
     * downgrade to RFB None, VNCAuth or anonymous TLS.
     */
    public void connectVeNCryptAsync(String host, int port, char[] password) {
        start(host, port, password, false, false, true);
    }

    private record SessionStreams(DataInputStream input, DataOutputStream output) { }

    private void start(String host, int port, char[] password,
            boolean allowUnencryptedRemote, boolean tls, boolean vencrypt) {
        Objects.requireNonNull(host, "host");
        if (host.isBlank() || port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid RFB address or port");
        }
        if (streamSession != null) {
            throw new IllegalStateException("A caller-owned stream session cannot open a socket");
        }
        if (closed.get() || !started.compareAndSet(false, true)) {
            throw new IllegalStateException("RfbClient is closed or already started");
        }
        char[] secret = password == null ? new char[0] : password.clone();
        readerThread = new Thread(() -> {
            IOException problem = null;
            try {
                InetAddress address = InetAddress.getByName(host);
                if (!tls && !vencrypt && !address.isLoopbackAddress() && !allowUnencryptedRemote) {
                    throw new IOException("Unencrypted remote RFB requires explicit opt-in; use an SSH tunnel");
                }
                Socket connection = new Socket();
                socket = connection;
                if (closed.get()) {
                    return;
                }
                connection.connect(new InetSocketAddress(address, port), 10_000);
                connection.setTcpNoDelay(true);
                // Bound the negotiation against peers that stall after TCP connect.
                connection.setSoTimeout(15_000);
                if (tls) {
                    SSLSocket secure = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                            .createSocket(connection, host, port, true);
                    socket = secure;
                    SSLParameters params = secure.getSSLParameters();
                    params.setEndpointIdentificationAlgorithm("HTTPS");
                    secure.setSSLParameters(params);
                    secure.setSoTimeout(15_000);
                    secure.startHandshake();
                    connection = secure;
                }
                // Unbuffered pre-TLS VeNCrypt streams prevent byte-ahead reads
                // from stealing the first bytes of the TLS handshake.
                DataInputStream input = new DataInputStream(vencrypt
                        ? connection.getInputStream()
                        : new BufferedInputStream(connection.getInputStream()));
                DataOutputStream output = new DataOutputStream(vencrypt
                        ? connection.getOutputStream()
                        : new BufferedOutputStream(connection.getOutputStream()));
                SessionStreams streams = authenticate(input, output, secret, vencrypt, connection, host, port);
                input = streams.input();
                output = streams.output();
                Arrays.fill(secret, '\0');
                initialize(input, output);
                // After negotiation, idle desktops must not time out.
                Socket established = socket;
                if (established != null) {
                    established.setSoTimeout(0);
                }
                if (closed.get()) {
                    return;
                }
                final DataOutputStream sessionOutput = output;
                writerThread = new Thread(() -> writeLoop(sessionOutput), "Nebula-RFB-writer");
                writerThread.setDaemon(true);
                writerThread.start();
                listener.connected(title, width, height);
                publish();
                readLoop(input);
            } catch (IOException e) {
                if (!closed.get()) {
                    problem = e;
                }
            } catch (RuntimeException e) {
                if (!closed.get()) {
                    problem = new IOException("Unexpected RFB client error", e);
                }
            } finally {
                Arrays.fill(secret, '\0');
                if (problem == null) {
                    problem = writerFailure;
                }
                close();
                tileDecoder.close();
                tightDecoder.close();
                listener.disconnected(problem);
            }
        }, "Nebula-RFB-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    private SessionStreams authenticate(DataInputStream input, DataOutputStream output,
            char[] password, boolean vencrypt, Socket connection, String host, int port)
            throws IOException {
        byte[] banner = new byte[12];
        input.readFully(banner);
        String version = new String(banner, StandardCharsets.US_ASCII);
        if (!version.matches("RFB 003\\.[0-9]{3}\\n")) {
            throw new IOException("Unsupported RFB protocol banner");
        }
        int offered = Integer.parseInt(version.substring(8, 11));
        if (offered < 3) {
            throw new IOException("Unsupported RFB protocol version: " + version.trim());
        }
        int minor = offered >= 8 ? 8 : offered >= 7 ? 7 : 3;
        if (vencrypt && minor < 7) {
            throw new IOException("VeNCrypt requires RFB 3.7 or later");
        }
        output.write(("RFB 003.00" + minor + "\n").getBytes(StandardCharsets.US_ASCII));
        output.flush();

        int security;
        if (minor == 3) {
            security = input.readInt();
            if (security == 0) {
                throw new IOException("RFB handshake refused: " + readText(input, MAX_TITLE_BYTES));
            }
        } else {
            int count = input.readUnsignedByte();
            if (count == 0) {
                throw new IOException("RFB handshake refused: " + readText(input, MAX_TITLE_BYTES));
            }
            byte[] methods = new byte[count];
            input.readFully(methods);
            boolean none = false;
            boolean vnc = false;
            boolean supportedVeNCrypt = false;
            for (byte method : methods) {
                none |= method == 1;
                vnc |= method == 2;
                supportedVeNCrypt |= (method & 0xff) == RfbVeNCrypt.SECURITY_TYPE;
            }
            if (vencrypt) {
                if (!supportedVeNCrypt) {
                    throw new IOException("Server does not offer VeNCrypt; refusing plaintext downgrade");
                }
                security = RfbVeNCrypt.SECURITY_TYPE;
            } else if (vnc && password.length > 0) {
                security = 2;
            } else if (none && password.length == 0) {
                security = 1;
            } else {
                // A caller supplying credentials must never silently get
                // an unauthenticated session instead of an authenticated one.
                throw new IOException("Server requires unsupported RFB security or a password");
            }
            output.writeByte(security);
            output.flush();
        }

        if (!vencrypt && security == 1 && password.length > 0) {
            throw new IOException("Server offered unauthenticated RFB while credentials were supplied");
        }

        if (security == RfbVeNCrypt.SECURITY_TYPE) {
            int subtype = RfbVeNCrypt.negotiate(input, output, password.length > 0);
            SSLSocket secure = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                    .createSocket(connection, host, port, true);
            socket = secure;
            SSLParameters params = secure.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS");
            secure.setSSLParameters(params);
            secure.setSoTimeout(15_000);
            secure.startHandshake();
            input = new DataInputStream(new BufferedInputStream(secure.getInputStream()));
            output = new DataOutputStream(new BufferedOutputStream(secure.getOutputStream()));
            security = subtype == RfbVeNCrypt.X509_VNC ? 2 : 1;
        }

        if (security == 2) {
            if (password.length == 0) {
                throw new IOException("RFB VNC authentication requires a password");
            }
            byte[] challenge = new byte[16];
            byte[] response = null;
            try {
                input.readFully(challenge);
                response = vncResponse(challenge, password);
                output.write(response);
                output.flush();
            } finally {
                if (response != null) {
                    Arrays.fill(response, (byte) 0);
                }
                Arrays.fill(challenge, (byte) 0);
            }
        } else if (security != 1) {
            throw new IOException("Unsupported RFB security scheme: " + security);
        }

        // RFB 3.7 with security None has no SecurityResult.
        if (minor == 8 || security == 2 || vencrypt) {
            int result = input.readInt();
            if (result != 0) {
                String reason = minor == 8 ? readText(input, MAX_TITLE_BYTES) : "authentication rejected";
                throw new IOException("RFB security failed: " + reason);
            }
        }
        return new SessionStreams(input, output);
    }

    static byte[] vncResponse(byte[] challenge, char[] password) throws IOException {
        if (challenge.length != 16) {
            throw new IllegalArgumentException("VNC challenge must have 16 bytes");
        }
        byte[] key = new byte[8];
        try {
            for (int i = 0; i < Math.min(8, password.length); i++) {
                if (password[i] > 255) {
                    throw new IOException("VNC authentication only supports single-byte characters");
                }
                key[i] = (byte) (Integer.reverse(password[i] & 0xff) >>> 24);
            }
            Cipher des = Cipher.getInstance("DES/ECB/NoPadding");
            des.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "DES"));
            return des.doFinal(challenge);
        } catch (GeneralSecurityException e) {
            throw new IOException("VNC authentication unavailable", e);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private void initialize(DataInputStream input, DataOutputStream output) throws IOException {
        output.writeByte(1); // shared desktop
        output.flush();
        int w = input.readUnsignedShort();
        int h = input.readUnsignedShort();
        validateSize(w, h);
        input.skipNBytes(16); // server's pixel format
        title = readText(input, MAX_TITLE_BYTES);
        width = w;
        height = h;
        framebuffer = new int[w * h];

        // SetPixelFormat: 32bpp, depth 24, little-endian, true-color RGB888.
        output.writeByte(0);
        output.write(new byte[3]);
        output.writeByte(32);
        output.writeByte(24);
        output.writeByte(0);
        output.writeByte(1);
        output.writeShort(255);
        output.writeShort(255);
        output.writeShort(255);
        output.writeByte(16);
        output.writeByte(8);
        output.writeByte(0);
        output.write(new byte[3]);

        output.writeByte(2); // SetEncodings
        output.writeByte(0);
        output.writeShort(11);
        output.writeInt(ENCODING_RICH_CURSOR);
        output.writeInt(ENCODING_X_CURSOR);
        output.writeInt(ENCODING_ZRLE);
        output.writeInt(ENCODING_TIGHT);
        output.writeInt(ENCODING_TRLE);
        output.writeInt(ENCODING_HEXTILE);
        output.writeInt(ENCODING_COPY_RECT);
        output.writeInt(ENCODING_RRE);
        output.writeInt(ENCODING_RAW);
        output.writeInt(ENCODING_DESKTOP_SIZE);
        output.writeInt(ENCODING_LAST_RECT);
        output.write(requestUpdate(false));
        output.flush();
    }

    private void readLoop(DataInputStream input) throws IOException {
        while (!closed.get()) {
            int message = input.readUnsignedByte();
            switch (message) {
                case 0 -> readFramebufferUpdate(input);
                case 1 -> { // SetColorMapEntries: consumed; true-color is requested.
                    input.readUnsignedByte();
                    input.readUnsignedShort();
                    int count = input.readUnsignedShort();
                    input.skipNBytes(6L * count);
                }
                case 2 -> listener.bell();
                case 3 -> {
                    input.skipNBytes(3);
                    listener.clipboard(readText(input, MAX_CLIPBOARD_BYTES));
                }
                default -> throw new IOException("Unsupported server-to-client message: " + message);
            }
        }
    }

    private void readFramebufferUpdate(DataInputStream input) throws IOException {
        input.readUnsignedByte(); // padding
        int rectangles = input.readUnsignedShort();
        int damageX = Integer.MAX_VALUE;
        int damageY = Integer.MAX_VALUE;
        int damageRight = 0;
        int damageBottom = 0;
        boolean resized = false;
        for (int r = 0; r < rectangles; r++) {
            int x = input.readUnsignedShort();
            int y = input.readUnsignedShort();
            int w = input.readUnsignedShort();
            int h = input.readUnsignedShort();
            int encoding = input.readInt();

            if (encoding == ENCODING_LAST_RECT) {
                // LastRect terminates an update even if the advertised count
                // was 65535. It carries no further payload.
                break;
            }
            if (encoding == ENCODING_DESKTOP_SIZE) {
                // RFC 6143 §7.8.2 explicitly says x and y are ignored.
                resize(w, h);
                resized = true;
                continue;
            }
            // Cursor pseudo-encoding x/y are hotspot coordinates, not
            // framebuffer coordinates. Never apply regular rect validation.
            if (encoding == ENCODING_RICH_CURSOR || encoding == ENCODING_X_CURSOR) {
                RfbCursorDecoder.Shape decoded = encoding == ENCODING_RICH_CURSOR
                        ? RfbCursorDecoder.readRich(input, x, y, w, h)
                        : RfbCursorDecoder.readX(input, x, y, w, h);
                listener.cursor(decoded == null ? null : new CursorFrame(decoded));
                continue;
            }
            validateRect(x, y, w, h);
            switch (encoding) {
                case ENCODING_RAW -> decodeRaw(input, x, y, w, h);
                case ENCODING_COPY_RECT -> decodeCopy(input, x, y, w, h);
                case ENCODING_HEXTILE -> RfbHextileDecoder.decode(input, framebuffer, width, x, y, w, h);
                case ENCODING_RRE -> tileDecoder.decodeRre(input, framebuffer, width, x, y, w, h);
                case ENCODING_TRLE -> tileDecoder.decodeTrle(input, framebuffer, width, x, y, w, h);
                case ENCODING_ZRLE -> tileDecoder.decodeZrle(input, framebuffer, width, x, y, w, h);
                case ENCODING_TIGHT -> tightDecoder.decode(input, framebuffer, width, x, y, w, h);
                default -> throw new IOException("Unrequested RFB encoding: " + encoding);
            }
            damageX = Math.min(damageX, x);
            damageY = Math.min(damageY, y);
            damageRight = Math.max(damageRight, x + w);
            damageBottom = Math.max(damageBottom, y + h);
        }
        // DesktopSize invalidates the complete old image, including if
        // update rectangles were sent before/after the pseudo encoding.
        if (resized) {
            publish();
        } else if (damageX != Integer.MAX_VALUE) {
            publish(damageX, damageY, damageRight - damageX, damageBottom - damageY);
        }
        // Zero-rectangle updates must not clone an unchanged framebuffer.
        if (!enqueue(requestUpdate(true))) {
            throw new IOException("RFB outgoing queue full or connection closing");
        }
    }

    private void decodeRaw(DataInputStream input, int x, int y, int w, int h)
            throws IOException {
        int required = w * 4; // negotiated 32-bit little-endian RGB888
        if (rawScanline.length < required) {
            rawScanline = new byte[required];
        }
        for (int row = 0; row < h; row++) {
            input.readFully(rawScanline, 0, required);
            int offset = (y + row) * width + x;
            for (int col = 0, bytePos = 0; col < w; col++, bytePos += 4) {
                int blue = rawScanline[bytePos] & 0xff;
                int green = rawScanline[bytePos + 1] & 0xff;
                int red = rawScanline[bytePos + 2] & 0xff;
                framebuffer[offset + col] = (red << 16) | (green << 8) | blue;
            }
        }
    }

    private void decodeCopy(DataInputStream input, int x, int y, int w, int h)
            throws IOException {
        int sourceX = input.readUnsignedShort();
        int sourceY = input.readUnsignedShort();
        validateRect(sourceX, sourceY, w, h);
        // Overlap-safe row-wise CopyRect, without a w*h scratch allocation.
        if (y > sourceY) {
            for (int row = h - 1; row >= 0; row--) {
                System.arraycopy(framebuffer, (sourceY + row) * width + sourceX,
                        framebuffer, (y + row) * width + x, w);
            }
        } else {
            for (int row = 0; row < h; row++) {
                System.arraycopy(framebuffer, (sourceY + row) * width + sourceX,
                        framebuffer, (y + row) * width + x, w);
            }
        }
    }

    private void resize(int w, int h) throws IOException {
        validateSize(w, h);
        int[] next = new int[w * h];
        int copyRows = Math.min(height, h);
        int copyCols = Math.min(width, w);
        for (int row = 0; row < copyRows; row++) {
            System.arraycopy(framebuffer, row * width, next, row * w, copyCols);
        }
        width = w;
        height = h;
        framebuffer = next;
    }

    private void publish() {
        publish(0, 0, width, height);
    }

    private void publish(int x, int y, int w, int h) {
        listener.frame(new Frame(width, height, framebuffer, title, ++sequence,
                x, y, w, h));
    }

    private static int readRgb(DataInputStream in) throws IOException {
        int blue = in.readUnsignedByte();
        int green = in.readUnsignedByte();
        int red = in.readUnsignedByte();
        in.readUnsignedByte(); // 32-bit pixel's high byte
        return (red << 16) | (green << 8) | blue;
    }

    private static String readText(DataInputStream input, int maxBytes) throws IOException {
        int length = input.readInt();
        if (length < 0 || length > maxBytes) {
            throw new IOException("Invalid RFB text length: " + length);
        }
        byte[] bytes = new byte[length];
        input.readFully(bytes);
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static void validateSize(int w, int h) throws IOException {
        if (w <= 0 || h <= 0 || (long) w * h > MAX_PIXELS) {
            throw new IOException("Invalid RFB framebuffer dimensions: " + w + "x" + h);
        }
    }

    private void validateRect(int x, int y, int w, int h) throws IOException {
        if (w <= 0 || h <= 0 || x >= width || y >= height
                || (long) x + w > width || (long) y + h > height) {
            throw new IOException("Invalid RFB rectangle");
        }
    }

    private byte[] requestUpdate(boolean incremental) {
        byte[] request = new byte[10];
        request[0] = 3;
        request[1] = (byte) (incremental ? 1 : 0);
        request[6] = (byte) (width >>> 8);
        request[7] = (byte) width;
        request[8] = (byte) (height >>> 8);
        request[9] = (byte) height;
        return request;
    }

    public boolean requestRefresh() {
        return enqueue(requestUpdate(false));
    }

    public boolean pointer(int mask, int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return false;
        }
        return enqueue(new byte[] {5, (byte) (mask & 255),
                (byte) (x >>> 8), (byte) x, (byte) (y >>> 8), (byte) y});
    }

    public boolean key(boolean down, int keysym) {
        if (keysym == 0) {
            return false;
        }
        return enqueue(new byte[] {4, (byte) (down ? 1 : 0), 0, 0,
                (byte) (keysym >>> 24), (byte) (keysym >>> 16),
                (byte) (keysym >>> 8), (byte) keysym});
    }

    public boolean sendClipboard(String text) {
        Objects.requireNonNull(text, "text");
        if (text.chars().anyMatch(ch -> ch > 255)) {
            throw new IllegalArgumentException("RFB 3.x clipboard supports Latin-1 only");
        }
        byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
        if (bytes.length > MAX_CLIPBOARD_BYTES) {
            throw new IllegalArgumentException("Clipboard exceeds 1 MiB");
        }
        ByteArrayOutputStream raw = new ByteArrayOutputStream(8 + bytes.length);
        try (DataOutputStream data = new DataOutputStream(raw)) {
            data.writeInt(6 << 24); // type 6 + three padding bytes
            data.writeInt(bytes.length);
            data.write(bytes);
        } catch (IOException impossible) {
            throw new AssertionError(impossible);
        }
        return enqueue(raw.toByteArray());
    }

    /**
     * A count-only queue permits 256 one-megabyte clipboard messages, even
     * though the client is nominally bounded. Reserve a byte budget before
     * publishing a message, and roll it back on queue rejection.
     */
    /**
     * Atomic byte-budget admission, also exercised by the headless concurrent
     * queue test. The caller must release the reservation exactly once.
     */
    static boolean reserveQueueBytes(AtomicInteger budget, int bytes) {
        if (bytes < 0 || bytes > MAX_QUEUE_BYTES) {
            return false;
        }
        int previous;
        do {
            previous = budget.get();
            if (previous < 0 || previous > MAX_QUEUE_BYTES - bytes) {
                return false;
            }
        } while (!budget.compareAndSet(previous, previous + bytes));
        return true;
    }

    private boolean enqueue(byte[] packet) {
        if (!started.get() || closed.get() || !reserveQueueBytes(queuedBytes, packet.length)) {
            return false;
        }
        if (closed.get() || !outbound.offer(packet)) {
            queuedBytes.addAndGet(-packet.length);
            return false;
        }
        return true;
    }

    private void writeLoop(DataOutputStream output) {
        try {
            while (!closed.get()) {
                byte[] packet = outbound.take();
                queuedBytes.addAndGet(-packet.length);
                output.write(packet);
                output.flush();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            writerFailure = e;
            close();
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            // No reader thread will ever own the Inflater if never started.
            if (!started.get()) {
                tileDecoder.close();
                tightDecoder.close();
            }
            Socket current = socket;
            if (current != null) {
                try {
                    current.close();
                } catch (IOException ignored) {
                    // The peer may already have closed the connection.
                }
            }
            Thread writer = writerThread;
            if (writer != null) {
                writer.interrupt();
            }
            // Never retain unsent clipboard data in a defunct session.
            byte[] packet;
            while ((packet = outbound.poll()) != null) {
                queuedBytes.addAndGet(-packet.length);
                Arrays.fill(packet, (byte) 0);
            }
            StreamSession session = streamSession;
            if (session != null) {
                try {
                    session.close();
                } catch (IOException ignored) {
                    // Caller-supplied streams may already have been closed.
                }
            }
        }
    }

    /*
     * Client-side RFB 3.8 session on caller-supplied, already-connected streams.
     * Only RFB security type None is supported and must be explicitly enabled.
     */
    private static final class StreamSession {
        private static final byte[] RFB38 = "RFB 003.008\n".getBytes(StandardCharsets.US_ASCII);
        private final DataInputStream input;
        private final DataOutputStream output;
        private final Object outputLock = new Object();
        private final RfbFramebuffer framebuffer;
        private final String desktopName;
        private volatile boolean closed;

        StreamSession(InputStream in, OutputStream out, boolean allowNone) throws IOException {
            input = new DataInputStream(Objects.requireNonNull(in, "in"));
            output = new DataOutputStream(Objects.requireNonNull(out, "out"));
            byte[] version = new byte[12];
            input.readFully(version);
            if (!Arrays.equals(version, RFB38)) {
                throw new IOException("unsupported RFB version; only 3.8 is implemented");
            }
            synchronized (outputLock) {
                output.write(RFB38);
                output.flush();
            }
            int count = input.readUnsignedByte();
            if (count == 0) {
                throw new IOException("server refused RFB security negotiation");
            }
            boolean serverOffersNone = false;
            for (int i = 0; i < count; i++) {
                serverOffersNone |= input.readUnsignedByte() == 1;
            }
            if (!allowNone || !serverOffersNone) {
                throw new IOException("RFB None security not explicitly approved or not offered");
            }
            synchronized (outputLock) {
                output.writeByte(1);
                output.flush();
            }
            int securityResult = input.readInt();
            if (securityResult != 0) {
                throw new IOException("RFB security handshake failed");
            }
            synchronized (outputLock) {
                output.writeByte(1); // shared desktop
                output.flush();
            }
            int width = input.readUnsignedShort();
            int height = input.readUnsignedShort();
            byte[] serverPixelFormat = new byte[16];
            input.readFully(serverPixelFormat);
            long nameLength = Integer.toUnsignedLong(input.readInt());
            if (nameLength > 4096) {
                throw new IOException("RFB server name exceeds limit");
            }
            byte[] name = new byte[(int) nameLength];
            input.readFully(name);
            desktopName = new String(name, StandardCharsets.UTF_8);
            try {
                framebuffer = new RfbFramebuffer(width, height);
            } catch (IllegalArgumentException e) {
                throw new IOException("invalid RFB server framebuffer", e);
            }
            synchronized (outputLock) {
                output.writeByte(0); // SetPixelFormat
                output.write(new byte[3]);
                output.writeByte(32); // bpp
                output.writeByte(24); // depth
                output.writeByte(0); // little endian
                output.writeByte(1); // true colour
                output.writeShort(255); // red max
                output.writeShort(255); // green max
                output.writeShort(255); // blue max
                output.writeByte(16); // red shift
                output.writeByte(8); // green shift
                output.writeByte(0); // blue shift
                output.write(new byte[3]);
                output.writeByte(2); // SetEncodings
                output.writeByte(0);
                output.writeShort(3);
                output.writeInt(0); // Raw
                output.writeInt(1); // CopyRect
                output.writeInt(-223); // DesktopSize
                requestUpdateLocked(false);
            }
        }

        /* Reads until the next completed framebuffer update; Bell and clipboard messages are ignored. */
        void readUpdate() throws IOException {
            while (!closed) {
                int message = input.readUnsignedByte();
                if (message == 2) { // Bell
                    continue;
                }
                if (message == 3) { // ServerCutText: never auto-install remote clipboard
                    input.skipNBytes(3);
                    long length = Integer.toUnsignedLong(input.readInt());
                    if (length > 65_536) {
                        throw new IOException("RFB clipboard exceeds limit");
                    }
                    input.skipNBytes(length);
                    continue;
                }
                if (message != 0) {
                    throw new IOException("unsupported RFB server message: " + message);
                }
                input.readUnsignedByte(); // padding
                int count = input.readUnsignedShort();
                if (count > 4096) {
                    throw new IOException("too many RFB update rectangles");
                }
                boolean resized = false;
                try {
                    for (int i = 0; i < count; i++) {
                        int x = input.readUnsignedShort();
                        int y = input.readUnsignedShort();
                        int w = input.readUnsignedShort();
                        int h = input.readUnsignedShort();
                        int encoding = input.readInt();
                        switch (encoding) {
                            case 0 -> framebuffer.readRaw(input, x, y, w, h);
                            case 1 -> framebuffer.copyRect(x, y, w, h,
                                    input.readUnsignedShort(), input.readUnsignedShort());
                            case -223 -> {
                                // RFC 6143 §7.8.2: DesktopSize x/y are ignored.
                                framebuffer.resize(w, h);
                                resized = true;
                            }
                            default -> throw new IOException("unsupported RFB encoding: " + encoding);
                        }
                    }
                } catch (IllegalArgumentException e) {
                    throw new IOException("invalid RFB rectangle", e);
                }
                synchronized (outputLock) {
                    requestUpdateLocked(!resized);
                }
                return;
            }
            throw new IOException("RFB session closed");
        }

        void sendPointer(int x, int y, int buttons) throws IOException {
            if (x < 0 || y < 0 || x >= framebuffer.width() || y >= framebuffer.height()
                    || (buttons & ~0xff) != 0) {
                throw new IllegalArgumentException("invalid RFB pointer event");
            }
            synchronized (outputLock) {
                requireOpen();
                output.writeByte(5);
                output.writeByte(buttons);
                output.writeShort(x);
                output.writeShort(y);
                output.flush();
            }
        }

        void sendKey(boolean pressed, int keysym) throws IOException {
            synchronized (outputLock) {
                requireOpen();
                // X11 NoSymbol is not a key event; the socket client rejects it too.
                if (keysym == 0) {
                    throw new IllegalArgumentException("RFB NoSymbol keysym cannot be sent");
                }
                output.writeByte(4);
                output.writeByte(pressed ? 1 : 0);
                output.writeShort(0);
                output.writeInt(keysym);
                output.flush();
            }
        }

        private void requestUpdateLocked(boolean incremental) throws IOException {
            requireOpen();
            output.writeByte(3);
            output.writeByte(incremental ? 1 : 0);
            output.writeShort(0);
            output.writeShort(0);
            output.writeShort(framebuffer.width());
            output.writeShort(framebuffer.height());
            output.flush();
        }

        private void requireOpen() throws IOException {
            if (closed) {
                throw new IOException("RFB session closed");
            }
        }

        void close() throws IOException {
            closed = true;
            try {
                input.close();
            } finally {
                output.close();
            }
        }
    }
}
