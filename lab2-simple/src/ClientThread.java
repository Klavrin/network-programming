import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One connected client (or the provider). Its thread reads the commands, asks the Shop, and sends the answers.
 * When the connection ends, the Shop cancels the client's orders.
 */
public class ClientThread extends Thread {
    static final int MAX_LINE = 256; // longest command line, in bytes

    Socket socket;
    InputStream in;
    OutputStream out;
    String endpoint;                        // "ip:port" of the client, for the log
    List<Order> orders = new ArrayList<>(); // only this thread uses it, so no lock is needed
    boolean lineTooLong = false;            // set by readLine()

    ClientThread(Socket socket) throws IOException {
        this.socket = socket;
        socket.setKeepAlive(true); // lets the OS notice a client whose network is gone
        this.in = new BufferedInputStream(socket.getInputStream());
        this.out = socket.getOutputStream();
        this.endpoint = socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
    }

    @Override
    public void run() {
        Log.log(endpoint, "connected");
        try {
            while (true) {
                String line = readLine();
                if (line == null) {
                    break; // the client closed the connection
                }
                if (lineTooLong) {
                    error("line too long (max " + MAX_LINE + " bytes)");
                } else {
                    handleLine(line);
                }
            }
        } catch (IOException e) {
            Log.log(endpoint, "connection lost: " + e.getMessage());
        }
        Shop.clientLeft(this);
        close();
        Log.log(endpoint, "disconnected");
    }

    /** One command line. Any problem becomes an ERROR answer; the connection stays open. */
    void handleLine(String line) {
        try {
            String[] words = line.trim().split("\\s+");
            String command = words[0].toUpperCase(Locale.ROOT);
            if (command.equals("MENU")) {
                noArguments(words);
                send("MENU " + Shop.menu());
            } else if (command.equals("ORDER")) {
                send(Shop.order(this, Products.parse(words)));
            } else if (command.equals("PROVIDER")) {
                noArguments(words);
                Shop.becomeProvider(this);
            } else if (command.equals("DELIVER")) {
                send(Shop.deliver(this, Products.parse(words)));
            } else {
                throw new IllegalArgumentException("unknown command (use MENU, ORDER, PROVIDER, DELIVER)");
            }
        } catch (IllegalArgumentException e) {
            error(e.getMessage());
        } catch (RuntimeException e) {
            error("internal error");
            Log.log(endpoint, "unexpected exception: " + e);
        }
    }

    void noArguments(String[] words) {
        if (words.length != 1) {
            throw new IllegalArgumentException(words[0].toUpperCase(Locale.ROOT) + " takes no arguments");
        }
    }

    void error(String reason) {
        send("ERROR " + reason);
        Log.log(endpoint, "error: " + reason);
    }

    /**
     * Reads bytes until '\n'. TCP has no message borders: a line may come in several pieces,
     * or several lines in one piece. We only stop at '\n', so we always get whole lines.
     * Returns null when the client closed the connection.
     */
    String readLine() throws IOException {
        byte[] buffer = new byte[MAX_LINE];
        int length = 0;
        lineTooLong = false;
        while (true) {
            int b = in.read();
            if (b == -1) {
                return null;
            }
            if (b == '\n') {
                break;
            }
            if (length < MAX_LINE) {
                buffer[length] = (byte) b;
                length++;
            } else {
                lineTooLong = true; // keep reading to the end of the line, but throw the bytes away
            }
        }
        if (length > 0 && buffer[length - 1] == '\r') {
            length--; // accept "\r\n" too
        }
        return new String(buffer, 0, length, StandardCharsets.UTF_8);
    }

    /**
     * Sends one line. synchronized, because a worker (READY) or another client's thread (ALERT)
     * can send to this client at the same time as this thread answers it.
     */
    synchronized void send(String line) {
        try {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            close(); // readLine() in run() then fails and the client is cleaned up
        }
    }

    void close() {
        try {
            socket.close();
        } catch (IOException e) {
            // already closed
        }
    }
}
