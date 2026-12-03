package chat;

import java.net.InetSocketAddress;

/** Another person in the chat: id, name, personal endpoint and the time we last heard from it. */
public class Peer {
    private final String id;
    private final String name;
    private final InetSocketAddress endpoint;
    private long lastSeen = System.currentTimeMillis();

    public Peer(String id, String name, InetSocketAddress endpoint) {
        this.id = id;
        this.name = name;
        this.endpoint = endpoint;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public InetSocketAddress endpoint() {
        return endpoint;
    }

    /** Only called while holding the PeerList lock. */
    void touch() {
        lastSeen = System.currentTimeMillis();
    }

    /** Only called while holding the PeerList lock. */
    long lastSeen() {
        return lastSeen;
    }

    /** "ip:port" - same text everywhere (screen and log). */
    public static String text(InetSocketAddress endpoint) {
        if (endpoint == null) {
            return "?";
        }
        return endpoint.getAddress().getHostAddress() + ":" + endpoint.getPort();
    }
}
