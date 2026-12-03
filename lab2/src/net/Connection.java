package net;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * One TCP connection that speaks "lines" (text ending with \n).
 * TCP is only a stream of bytes with no message borders, so we cut the lines ourselves.
 */
public class Connection {
    public static final int MAX_LINE = 256;

    private final Socket socket;
    private final InputStream in;
    private final OutputStream out;
    private final String endpoint;

    public Connection(Socket socket) throws IOException {
        this.socket = socket;
        this.socket.setKeepAlive(true); // lets the OS notice a peer that vanished without closing
        this.in = new BufferedInputStream(socket.getInputStream()); // only to avoid a syscall per byte
        this.out = socket.getOutputStream();
        this.endpoint = socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
    }

    /**
     * Reads bytes one by one until '\n'. Whatever the network does (a line in two pieces,
     * two lines in one piece), we only stop at '\n', so lines always come out whole.
     * Returns null when the other side closed the connection.
     * A line longer than MAX_LINE is read to its end and thrown away, then LineTooLongException is thrown,
     * so the next call starts cleanly at the next line.
     */
    public String readLine() throws IOException, LineTooLongException {
        byte[] buffer = new byte[MAX_LINE];
        int length = 0;
        boolean tooLong = false;
        while (true) {
            int b = in.read();
            if (b == -1) {
                return null; // closed (a half-received line is dropped)
            }
            if (b == '\n') {
                break;
            }
            if (length < MAX_LINE) {
                buffer[length] = (byte) b;
                length++;
            } else {
                tooLong = true; // keep reading, but throw the bytes away
            }
        }
        if (tooLong) {
            throw new LineTooLongException(MAX_LINE);
        }
        if (length > 0 && buffer[length - 1] == '\r') {
            length--; // accept \r\n line ends too (telnet, Windows)
        }
        return new String(buffer, 0, length, StandardCharsets.UTF_8);
    }

    /**
     * Sends one line. synchronized: a worker thread (READY) and the session thread (replies)
     * both write to this connection, and their bytes must not mix.
     */
    public synchronized void send(String line) throws IOException {
        try {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8)); // one write per message
            out.flush();
        } catch (IOException e) {
            close(); // a broken connection is useless, this also wakes up the reading thread
            throw e;
        }
    }

    /** "ip:port" of the other side, for logging. */
    public String endpoint() {
        return endpoint;
    }

    public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            // nothing useful to do if closing fails
        }
    }
}
