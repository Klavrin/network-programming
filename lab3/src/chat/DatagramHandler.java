package chat;

import java.net.InetSocketAddress;

/** Called by the network code for every datagram that arrives, from any socket. */
public interface DatagramHandler {
    void handle(byte[] data, InetSocketAddress sender);
}
