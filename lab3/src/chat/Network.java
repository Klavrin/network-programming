package chat;

import java.net.InetSocketAddress;

/** What the chat needs from the network: send to everybody, or to one peer. */
public interface Network {
    /** One datagram to the multicast group: every peer receives it. */
    void sendToAll(byte[] data);

    /** One datagram to one peer's personal endpoint: nobody else receives it. */
    void sendTo(InetSocketAddress endpoint, byte[] data);

    /** The group address and port (only used to write the log). */
    InetSocketAddress groupEndpoint();
}
