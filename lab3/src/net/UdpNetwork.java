package net;

import chat.DatagramHandler;
import chat.Network;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketAddress;
import java.net.StandardSocketOptions;
import java.util.Arrays;

/**
 * The UDP part of a peer. TWO sockets:
 *
 * 1. group socket    bound to 0.0.0.0:<chat port> (shared with the other peers on this computer),
 *                    joined to the multicast group. Only RECEIVES: every peer gets every multicast datagram.
 * 2. personal socket bound to 0.0.0.0:<port chosen by the OS>, different for every peer. SENDS everything
 *                    (multicast too) and RECEIVES the unicast datagrams (private messages, join answers).
 *
 * Because every datagram is sent from the personal socket, its source address is the peer's personal endpoint.
 * Nobody else is bound to that port, so a datagram sent to it reaches only that peer.
 */
public class UdpNetwork implements Network {
    public static final String GROUP = "239.255.42.99"; // multicast address (239.x.x.x = private use, stays in the LAN)
    private static final int BUFFER_SIZE = 4096;         // bigger than the 3000-byte limit, so too-long datagrams are seen whole

    private final int port;
    private final NetworkInterface nif;
    private final InetSocketAddress group;
    private MulticastSocket groupSocket;
    private MulticastSocket personalSocket;

    public UdpNetwork(int port, NetworkInterface nif) throws IOException {
        this.port = port;
        this.nif = nif;
        this.group = new InetSocketAddress(InetAddress.getByName(GROUP), port);
    }

    /** Opens both sockets and starts one receive thread for each. */
    public void start(DatagramHandler handler) throws IOException {
        InetAddress any = InetAddress.getByName("0.0.0.0");

        groupSocket = new MulticastSocket((SocketAddress) null); // not bound yet, so we can set the options first
        groupSocket.setReuseAddress(true);                       // many peers on one computer share the port
        groupSocket.bind(new InetSocketAddress(any, port));
        groupSocket.joinGroup(group, nif);

        personalSocket = new MulticastSocket(new InetSocketAddress(any, 0)); // port 0 = the OS picks a free port
        personalSocket.setOption(StandardSocketOptions.IP_MULTICAST_IF, nif); // multicast leaves through this interface
        personalSocket.setOption(StandardSocketOptions.IP_MULTICAST_TTL, 1);  // do not go past the local network
        personalSocket.setOption(StandardSocketOptions.IP_MULTICAST_LOOP, true); // peers on this computer get our multicast

        startReceiver(groupSocket, handler, "group-receiver");
        startReceiver(personalSocket, handler, "personal-receiver");
    }

    @Override
    public void sendToAll(byte[] data) {
        send(new DatagramPacket(data, data.length, group));
    }

    @Override
    public void sendTo(InetSocketAddress endpoint, byte[] data) {
        send(new DatagramPacket(data, data.length, endpoint));
    }

    @Override
    public InetSocketAddress groupEndpoint() {
        return group;
    }

    public void close() {
        groupSocket.close(); // makes the blocked receive() throw, which ends the receive thread
        personalSocket.close();
    }

    private void send(DatagramPacket packet) {
        try {
            personalSocket.send(packet);
        } catch (IOException e) {
            System.err.println("send failed: " + e); // UDP: we just lose this datagram
        }
    }

    private void startReceiver(MulticastSocket socket, DatagramHandler handler, String threadName) {
        Thread thread = new Thread(() -> receiveLoop(socket, handler), threadName);
        thread.setDaemon(true);
        thread.start();
    }

    private void receiveLoop(MulticastSocket socket, DatagramHandler handler) {
        byte[] buffer = new byte[BUFFER_SIZE];
        while (!socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                byte[] data = Arrays.copyOf(packet.getData(), packet.getLength());
                handler.handle(data, new InetSocketAddress(packet.getAddress(), packet.getPort()));
            } catch (IOException e) {
                if (!socket.isClosed()) {
                    System.err.println("receive failed: " + e);
                }
            } catch (RuntimeException e) {
                System.err.println("handler failed: " + e); // one bad datagram must not stop the loop
            }
        }
    }
}
