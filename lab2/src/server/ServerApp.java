package server;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import net.TcpServer;
import shop.CoffeeShop;
import shop.Kitchen;
import shop.Stock;

/** Builds the shop and the TCP server and starts them (the "server" role). */
public class ServerApp {
    public static void run(int port, int workers) throws IOException {
        Log log = new Log();
        Stock stock = new Stock();
        Kitchen kitchen = new Kitchen(workers, log);
        CoffeeShop shop = new CoffeeShop(stock, kitchen, log);

        // every new connection gets its own ClientSession
        TcpServer tcp = new TcpServer(port, connection -> new ClientSession(connection, shop, log).run());

        printStartInfo(port, workers, shop);
        tcp.run();
    }

    private static void printStartInfo(int port, int workers, CoffeeShop shop) {
        System.out.println("Coffee shop server listening on 0.0.0.0:" + port + " with " + workers + " workers");
        System.out.println("Start stock: " + shop.menu());
        System.out.println("Other computers can connect to:");
        printLanAddresses(port);
    }

    /** Lists this computer's IPv4 addresses, so the second computer knows where to connect. */
    private static void printLanAddresses(int port) {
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
