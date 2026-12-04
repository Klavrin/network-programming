import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;

/**
 * Starts the coffee shop server.
 *
 *     java -cp out Server <port> [workers]
 *
 * Fills the stock, starts the workers, then accepts connections forever:
 * every client gets its own ClientThread.
 */
public class Server {

    public static void main(String[] args) throws IOException {
        if (args.length != 1 && args.length != 2) {
            System.out.println("Usage: java -cp out Server <port> [workers]");
            return;
        }
        int port = number(args[0]);
        int workers = args.length == 2 ? number(args[1]) : Runtime.getRuntime().availableProcessors();

        Shop.fillStock();
        for (int i = 1; i <= workers; i++) {
            new Worker(i).start();
        }

        // 0.0.0.0 = all network interfaces, so other computers can connect too
        ServerSocket serverSocket = new ServerSocket(port, 50, InetAddress.getByName("0.0.0.0"));
        System.out.println("Coffee shop server listening on 0.0.0.0:" + port + " with " + workers + " workers");
        System.out.println("Start stock: " + Shop.menu());
        System.out.println("Other computers can connect to:");
        printLanAddresses(port);

        while (true) {
            try {
                Socket socket = serverSocket.accept();
                new ClientThread(socket).start(); // one thread per client
            } catch (IOException e) {
                System.err.println("accept failed: " + e);
            }
        }
    }

    static int number(String text) {
        try {
            int value = Integer.parseInt(text);
            if (value > 0 && value <= 65535) {
                return value;
            }
        } catch (NumberFormatException e) {
            // fall through
        }
        System.out.println("Not a valid number: " + text);
        System.exit(1);
        return 0;
    }

    /** Prints this computer's IPv4 addresses, so another computer knows where to connect. */
    static void printLanAddresses(int port) {
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address) {
                        System.out.println("  " + address.getHostAddress() + ":" + port + "  (" + nic.getName() + ")");
                    }
                }
            }
        } catch (IOException e) {
            System.out.println("  (could not read network interfaces: " + e.getMessage() + ")");
        }
    }
}
