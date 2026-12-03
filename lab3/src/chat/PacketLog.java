package chat;

import java.net.InetSocketAddress;

/** Where the chat writes one line for every datagram it sends, receives or drops. */
public interface PacketLog {
    void sent(InetSocketAddress to, String kind, int bytes);

    void received(InetSocketAddress from, String kind, int bytes);

    void dropped(InetSocketAddress from, String reason, int bytes);
}
