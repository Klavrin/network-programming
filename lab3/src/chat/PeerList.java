package chat;

import java.util.ArrayList;
import java.util.List;

/**
 * The peers we think are online. Used by the receive threads and by the timer thread,
 * so every method is synchronized.
 */
public class PeerList {
    private final List<Peer> peers = new ArrayList<>();

    /** Adds the peer. Returns false (and adds nothing) if its id is known or its name belongs to another id. */
    public synchronized boolean add(Peer peer) {
        if (findById(peer.id()) != null) {
            return false;
        }
        Peer sameName = findByName(peer.name());
        if (sameName != null) {
            return false;
        }
        peers.add(peer);
        return true;
    }

    public synchronized Peer findById(String id) {
        for (Peer p : peers) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    public synchronized Peer findByName(String name) {
        for (Peer p : peers) {
            if (p.name().equals(name)) {
                return p;
            }
        }
        return null;
    }

    /** We heard from this peer just now. Does nothing for an unknown id. */
    public synchronized void touch(String id) {
        Peer p = findById(id);
        if (p != null) {
            p.touch();
        }
    }

    /** Returns the removed peer, or null if it was not in the list. */
    public synchronized Peer remove(String id) {
        Peer p = findById(id);
        if (p != null) {
            peers.remove(p);
        }
        return p;
    }

    /** Removes and returns the peers not heard from for more than maxSilenceMs. */
    public synchronized List<Peer> removeSilent(long maxSilenceMs) {
        long now = System.currentTimeMillis();
        List<Peer> gone = new ArrayList<>();
        for (Peer p : peers) {
            if (now - p.lastSeen() > maxSilenceMs) {
                gone.add(p);
            }
        }
        peers.removeAll(gone);
        return gone;
    }

    /** A copy, so the caller can loop without holding the lock. */
    public synchronized List<Peer> all() {
        return new ArrayList<>(peers);
    }
}
