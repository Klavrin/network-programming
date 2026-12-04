import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

/**
 * The client and the provider (same program).
 *
 *     java -cp out Client <host> <port>             a client
 *     java -cp out Client <host> <port> provider    the provider
 *
 * Two threads: the main thread reads the keyboard and sends,
 * the receiver thread prints every line from the server as soon as it arrives.
 */
public class Client {
    static volatile boolean quitting = false; // true when WE close the connection

    public static void main(String[] args) throws IOException {
        if (args.length != 2 && args.length != 3) {
            System.out.println("Usage: java -cp out Client <host> <port> [provider]");
            return;
        }
        String host = args[0];
        int port = Integer.parseInt(args[1]);
        boolean provider = args.length == 3 && args[2].equals("provider");

        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), 5000); // give up after 5 s
        } catch (IOException e) {
            System.out.println("Cannot connect to " + host + ":" + port + " (" + e.getMessage() + ")");
            return;
        }
        socket.setKeepAlive(true);
        System.out.println("Connected to " + host + ":" + port + ". Commands: MENU, ORDER coffee 1 tea 2, "
                + "DELIVER coffee 10 (provider only). Ctrl-D to quit.");

        InputStream in = new BufferedInputStream(socket.getInputStream());
        OutputStream out = socket.getOutputStream();

        Thread receiver = new Thread(() -> receive(in));
        receiver.setDaemon(true);
        receiver.start();

        if (provider) {
            send(out, "PROVIDER"); // tell the server who we are
        }

        Scanner keyboard = new Scanner(System.in);
        while (keyboard.hasNextLine()) { // false on Ctrl-D
            String line = keyboard.nextLine();
            if (!line.isBlank()) {
                send(out, line);
            }
        }
        quitting = true;
        socket.close();
    }

    /** Only the main thread sends, so no lock is needed here. */
    static void send(OutputStream out, String line) {
        try {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            System.out.println("Cannot send, server is gone.");
            System.exit(0);
        }
    }

    /** Runs in its own thread: reads bytes, prints a line at every '\n'. */
    static void receive(InputStream in) {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        try {
            int b = in.read();
            while (b != -1) { // -1 = the server closed the connection
                if (b == '\n') {
                    System.out.println("server> " + line.toString(StandardCharsets.UTF_8));
                    line.reset();
                } else {
                    line.write(b);
                }
                b = in.read();
            }
        } catch (IOException e) {
            // connection broken: same as closed
        }
        if (!quitting) {
            System.out.println("Server disconnected.");
        }
        System.exit(0); // the main thread may be waiting for the keyboard
    }
}
