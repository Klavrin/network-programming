package chat;

import chat.Message.Type;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.List;

/**
 * The rules of the chat: joining, unique names, heartbeats, general and private messages.
 * It knows nothing about sockets: it sends through Network, shows through ChatView, logs through PacketLog.
 * handle() is called by two receive threads, the timer thread calls sweep(); the state is protected by "synchronized".
 */
public class Chat implements DatagramHandler {
    public static final int HEARTBEAT_SECONDS = 5;  // how often we say "I am here"
    public static final int TIMEOUT_SECONDS = 15;   // silent for this long = gone
    public static final int JOIN_WAIT_MS = 1000;    // how long a new peer waits for answers

    private final String name;
    private final String id = randomId(); // new for every run: recognises our own messages, breaks ties
    private final Network network;
    private final MessageCipher cipher;
    private final ChatView view;
    private final PacketLog log;
    private final PeerList peers = new PeerList();
    private boolean joined = false;  // join() has finished
    private boolean refused = false; // the name is taken (or we lost a tie)
    private InetSocketAddress myEndpoint; // learned from our own messages: the source address they arrive with
    private volatile boolean running = true;

    public Chat(String name, Network network, MessageCipher cipher, ChatView view, PacketLog log) {
        this.name = name;
        this.network = network;
        this.cipher = cipher;
        this.view = view;
        this.log = log;
    }

    // ---------------------------------------------------------------- joining and leaving

    /** Announces us and waits JOIN_WAIT_MS for answers. Returns false if the name is already in use. */
    public boolean join() {
        sendAll(Type.JOIN, "");
        pause(JOIN_WAIT_MS);
        synchronized (this) {
            if (refused) {
                sendAll(Type.LEAVE, ""); // in case somebody already added us
                view.show("* the name " + name + " is already in use, choose another one");
                return false;
            }
            joined = true;
        }
        Thread timer = new Thread(this::timerLoop, "timer");
        timer.setDaemon(true);
        timer.start();
        return true;
    }

    public void leave() {
        running = false;
        sendAll(Type.LEAVE, "");
    }

    // ---------------------------------------------------------------- what the user can do

    public void sendGeneral(String text) {
        try {
            Message.checkText(text);
            sendAll(Type.GENERAL, text); // not shown here: it comes back through the group socket, once
        } catch (IllegalArgumentException e) {
            view.show("* " + e.getMessage());
        }
    }

    public void sendPrivate(String toName, String text) {
        try {
            Message.checkText(text);
            Peer peer = peers.findByName(toName);
            if (peer == null) {
                view.show("* nobody called " + toName + " is online");
                return;
            }
            String payload = cipher.encrypt(text, Message.header(Type.PRIVATE, name));
            sendOne(peer.endpoint(), Type.PRIVATE, payload);
            view.show("[private to " + toName + "] " + text);
        } catch (IllegalArgumentException e) {
            view.show("* " + e.getMessage());
        }
    }

    public synchronized void showUsers() {
        List<Peer> list = peers.all();
        view.show("* online (" + (list.size() + 1) + "):");
        view.show("    " + name + "  " + Peer.text(myEndpoint) + "  (you)");
        for (Peer p : list) {
            view.show("    " + p.name() + "  " + Peer.text(p.endpoint()));
        }
    }

    // ---------------------------------------------------------------- incoming datagrams

    /** Never throws: anything wrong with a datagram means it is dropped and logged. */
    @Override
    public synchronized void handle(byte[] data, InetSocketAddress from) {
        try {
            Message m = Message.decode(data);
            String text = null;
            if (m.type() == Type.PRIVATE) {
                text = decryptOrNull(m, from, data.length);
                if (text == null) {
                    return; // already shown and logged
                }
            }
            log.received(from, m.type().name(), data.length);
            process(m, from, text);
        } catch (RuntimeException e) {
            log.dropped(from, e.getMessage(), data.length);
        }
    }

    private String decryptOrNull(Message m, InetSocketAddress from, int size) {
        try {
            String text = cipher.decrypt(m.payload(), Message.header(Type.PRIVATE, m.name()));
            Message.checkText(text);
            return text;
        } catch (DecryptException e) {
            log.dropped(from, "cannot decrypt PRIVATE", size);
            view.show("* could not decrypt a private message from " + m.name());
            return null;
        }
    }

    private void process(Message m, InetSocketAddress from, String text) {
        if (m.peerId().equals(id)) {
            myEndpoint = from;
            if (m.type() == Type.GENERAL) {
                showGeneral(m); // our own general message, back from the group: shown exactly once
            }
            return; // everything else that we sent ourselves is ignored
        }
        peers.touch(m.peerId());
        switch (m.type()) {
            case JOIN -> onJoin(m, from);
            case WELCOME -> addPeer(m, from);
            case TAKEN -> onTaken(m);
            case HEARTBEAT -> addPeer(m, from);
            case LEAVE -> onLeave(m);
            case GENERAL -> showGeneral(m);
            case PRIVATE -> view.show("[private] " + m.name() + ": " + text);
        }
    }

    private void showGeneral(Message m) {
        view.show("[general] " + m.name() + ": " + m.payload());
    }

    private void onJoin(Message m, InetSocketAddress from) {
        if (m.name().equals(name)) {
            onSameName(m, from);
            return;
        }
        Peer sameName = peers.findByName(m.name());
        if (sameName != null && !sameName.id().equals(m.peerId())) {
            return; // the name belongs to somebody else; that peer answers TAKEN
        }
        addPeer(m, from);
        sendOne(from, Type.WELCOME, ""); // "I am here": the new peer learns about us
    }

    /** Somebody else is joining with MY name. */
    private void onSameName(Message m, InetSocketAddress from) {
        if (joined) {
            sendOne(from, Type.TAKEN, ""); // I was first
        } else if (id.compareTo(m.peerId()) > 0) {
            refused = true; // we both started at the same moment: the larger id gives up
        }
        // else: I have the smaller id, so I keep the name and the other one will give up
    }

    private void onTaken(Message m) {
        if (!joined && m.name().equals(name)) {
            refused = true;
        }
    }

    private void onLeave(Message m) {
        Peer gone = peers.remove(m.peerId());
        if (gone != null) {
            view.show("* " + gone.name() + " left the chat");
        }
    }

    /** Remembers a peer we did not know. Used for JOIN, WELCOME and HEARTBEAT. */
    private void addPeer(Message m, InetSocketAddress from) {
        if (m.name().equals(name)) {
            return; // never list somebody with our own name
        }
        if (peers.add(new Peer(m.peerId(), m.name(), from))) {
            view.show("* " + m.name() + " joined the chat");
        }
    }

    // ---------------------------------------------------------------- timer: heartbeat and timeouts

    private void timerLoop() {
        long lastBeat = System.currentTimeMillis();
        while (running) {
            pause(1000);
            sweep();
            long now = System.currentTimeMillis();
            if (now - lastBeat >= HEARTBEAT_SECONDS * 1000L) {
                sendAll(Type.HEARTBEAT, "");
                lastBeat = now;
            }
        }
    }

    /** Removes the peers that were silent for TIMEOUT_SECONDS. */
    private synchronized void sweep() {
        for (Peer p : peers.removeSilent(TIMEOUT_SECONDS * 1000L)) {
            view.show("* " + p.name() + " left the chat");
        }
    }

    // ---------------------------------------------------------------- sending

    private void sendAll(Type type, String payload) {
        byte[] data = new Message(type, id, name, payload).encode();
        network.sendToAll(data);
        log.sent(network.groupEndpoint(), type.name(), data.length);
    }

    private void sendOne(InetSocketAddress to, Type type, String payload) {
        byte[] data = new Message(type, id, name, payload).encode();
        network.sendTo(to, data);
        log.sent(to, type.name(), data.length);
    }

    private static String randomId() {
        return String.format("%08x", new SecureRandom().nextInt());
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
