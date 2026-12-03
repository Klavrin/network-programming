package net;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Generic TCP server: accepts connections and gives each one to a ConnectionHandler
 * in its own thread, so a slow or broken client never blocks the others.
 */
public class TcpServer {
    private final int port;
    private final ConnectionHandler handler;

    public TcpServer(int port, ConnectionHandler handler) {
        this.port = port;
        this.handler = handler;
    }

    /** Binds to all interfaces (0.0.0.0) so other computers can connect, then accepts forever. */
    public void run() throws IOException {
        try (ServerSocket server = new ServerSocket(port, 50, InetAddress.getByName("0.0.0.0"))) {
            while (true) {
                acceptOne(server);
            }
        }
    }

    private void acceptOne(ServerSocket server) {
        try {
            Socket socket = server.accept();
            Thread thread = new Thread(() -> serve(socket), "client-" + socket.getPort());
            thread.start();
        } catch (IOException e) {
            System.err.println("accept failed: " + e);
            pause(); // do not spin at 100% CPU if accept keeps failing
        }
    }

    private void serve(Socket socket) {
        try {
            handler.handle(new Connection(socket));
        } catch (Exception e) {
            System.err.println("connection handler failed: " + e); // one bad client must not stop the server
        } finally {
            try {
                socket.close();
            } catch (IOException e) {
                // already closed
            }
        }
    }

    private void pause() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
