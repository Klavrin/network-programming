"""
The rules of the chat: joining, unique names, heartbeats, general and private messages.
handle() is called by two receive threads, the timer thread removes silent peers; one lock protects the state.

Words used in this file:
    type      the kind of message, one of the 7 strings in message.TYPES:
                  "JOIN"       I am starting with this name          (to the group)
                  "WELCOME"    I am online, answer to a JOIN         (to the joiner)
                  "TAKEN"      this name is already mine             (to the joiner)
                  "HEARTBEAT"  I am still here, every 5 s            (to the group)
                  "LEAVE"      goodbye                               (to the group)
                  "GENERAL"    a chat line for everybody             (to the group)
                  "PRIVATE"    an encrypted chat line for one peer   (to one peer)
    payload   the last field of the datagram: the text for GENERAL, the encrypted text for PRIVATE, "" for the rest
    endpoint  where a datagram goes or comes from, a tuple (ip, port), e.g. ("192.168.1.4", 52360)
    peer id   8 random hex characters, e.g. "3fa81c02", new every time a peer starts
"""

import secrets
import sys
import threading
import time
from re import L

import crypto
import log
import message
import network

HEARTBEAT_SECONDS = 5  # how often we say "I am here"
TIMEOUT_SECONDS = 15  # silent for this long = gone
JOIN_WAIT_SECONDS = 1  # how long a new peer waits for answers

my_name = ""  # set by main.py
key = b""  # set by main.py
group_endpoint = None  # set by main.py
my_id = secrets.token_hex(
    4
)  # 8 hex chars, new every run: recognises our own messages, breaks ties
my_endpoint = None  # learned from our own messages: the source address they arrive with
peers = {}  # peer id -> {"name", "endpoint", "last_seen"}
joined = False  # join() has finished
refused = False  # the name is taken (or we lost a tie)
lock = threading.RLock()


def show(line):
    """
    Prints one line on the screen. Used instead of print() because several threads print at once,
    and one write() per line keeps their lines from mixing.
        line  the text to show, without "\\n"
    """
    sys.stdout.write(line + "\n")
    sys.stdout.flush()  # force stdout buffer to write all queued data


# ---------------------------------------------------------------- sending


def send_all(type, payload=""):
    """
    Sends one datagram to the multicast group: every peer receives it, we do too.
        type     "JOIN", "HEARTBEAT", "LEAVE" or "GENERAL" (the types that go to everybody)
        payload  the chat text for "GENERAL", empty for the others
    """
    send_one(group_endpoint, type, payload)


def send_one(endpoint, type, payload=""):
    """
    Builds a datagram with our id and name, sends it to one address and writes a SENT line in the log.
        endpoint  (ip, port) to send to: one peer's personal socket, or the group (see send_all)
        type      one of message.TYPES, e.g. "WELCOME"
        payload   the text (GENERAL), the encrypted text (PRIVATE), or "" for the rest
    """
    data = message.encode(type, my_id, my_name, payload)
    network.send(data, endpoint)
    log.write("SENT", endpoint, type, len(data))


def send_self(text):
    if text == "" or text == None:
        show("No text")
    else:
        send_one(my_endpoint, "PRIVATE", crypto.encrypt(key, text, my_name))


# ---------------------------------------------------------------- joining and leaving


def join():
    """Announces us and waits for answers. Returns False if the name is already in use."""
    global joined
    send_all("JOIN")

    time.sleep(JOIN_WAIT_SECONDS)
    with lock:
        if refused:
            send_all("LEAVE")  # in case somebody already added us
            show(f"* the name {my_name} is already in use, choose another one")
            return False
        joined = True

    threading.Thread(target=timer_loop, daemon=True).start()
    return True


def leave():
    """Tells everybody we are going (on /quit or Ctrl-D), so they remove us at once instead of after 15 s."""
    send_all("LEAVE")


# ---------------------------------------------------------------- what the user can do


def send_general(text):
    """
    The user typed a normal line: sends it to everybody, not encrypted.
        text  what the user typed, e.g. "hello everyone"
    A text that is empty, too long or has control characters is not sent; the reason is shown instead.
    """
    try:
        message.check_text(text)
        send_all("GENERAL", text)
    except ValueError as e:
        show("* " + str(e))


def send_private(to_name, text):
    """
    The user typed "/msg Ion see you": encrypts the text and sends it only to that peer's personal socket.
        to_name  the receiver's name, e.g. "Ion"; if nobody online has it, that is shown and nothing is sent
        text     the message, e.g. "see you"
    """
    try:
        message.check_text(text)
        with lock:
            peer = next((p for p in peers.values() if p["name"] == to_name), None)
        if peer is None:
            show(f"* nobody called {to_name} is online")
            return
        send_one(peer["endpoint"], "PRIVATE", crypto.encrypt(key, text, my_name))
        show(f"[private to {to_name}] {text}")
    except ValueError as e:
        show("* " + str(e))


def show_users():
    """The user typed "/users": shows everybody online with their ip:port, us included."""
    with lock:
        show(f"* online ({len(peers) + 1}):")
        show(f"    {my_name}  {log.endpoint_text(my_endpoint)}  (you)")
        for p in peers.values():
            show(f"    {p['name']}  {log.endpoint_text(p['endpoint'])}")


# ---------------------------------------------------------------- incoming datagrams


def handle(data, sender):
    """
    Called by network.py for every datagram that arrives, on either socket.
    Checks it, decrypts it if it is PRIVATE, logs it and passes it to process().
        data    the raw bytes of the datagram
        sender  (ip, port) it came from: the sender's personal socket
    Never raises: anything wrong with a datagram means it is dropped and logged.
    """
    with lock:
        try:
            type, peer_id, name, payload = message.decode(data)
            text = None
            if type == "PRIVATE":
                text = crypto.decrypt(key, payload, name)
                if text is None:
                    log.write("DROP", sender, "cannot decrypt PRIVATE", len(data))
                    show(f"* could not decrypt a private message from {name}")
                    return
                message.check_text(text)
            log.write("RECV", sender, type, len(data))
            process(type, peer_id, name, payload, text, sender)
        except Exception as e:
            log.write("DROP", sender, str(e), len(data))


def process(type, peer_id, name, payload, text, sender):
    """
    Does what one valid message asks for (the 4 fields come from message.decode).
        type     one of message.TYPES, e.g. "JOIN"
        peer_id  the sender's peer id; equal to my_id when the message is our own, back from the group
        name     the sender's name, e.g. "Ana"
        payload  the chat text for GENERAL, "" for the control messages
        text     the decrypted text for PRIVATE, None for every other type
        sender   (ip, port) of the sender's personal socket: where we answer and send private messages
    """
    global my_endpoint, refused
    if peer_id == my_id:
        my_endpoint = sender
        if type == "GENERAL":
            show(
                f"[general] {name}: {payload}"
            )  # our own general message, back from the group: shown once
        elif type == "PRIVATE":
            show(f"[to self]: {crypto.decrypt(key, payload, my_name)}")
        return  # everything else that we sent ourselves is ignored

    if peer_id in peers:
        peers[peer_id]["last_seen"] = time.time()

    if type == "JOIN":
        if name == my_name:  # somebody else is joining with MY name
            if joined:
                send_one(sender, "TAKEN")  # I was first
            elif my_id > peer_id:
                refused = (
                    True  # we both started at the same moment: the larger id gives up
                )
            return
        if any(p["name"] == name and pid != peer_id for pid, p in peers.items()):
            return  # the name belongs to somebody else; that peer answers TAKEN
        add_peer(peer_id, name, sender)
        send_one(sender, "WELCOME")  # "I am here": the new peer learns about us
    elif type in ("WELCOME", "HEARTBEAT"):
        add_peer(peer_id, name, sender)
    elif type == "TAKEN":
        if not joined and name == my_name:
            refused = True
    elif type == "LEAVE":
        gone = peers.pop(peer_id, None)
        if gone is not None:
            show(f"* {gone['name']} left the chat")
    elif type == "GENERAL":
        show(f"[general] {name}: {payload}")
    elif type == "PRIVATE":
        show(f"[private] {name}: {text}")


def add_peer(peer_id, name, endpoint):
    """
    Adds a peer we did not know yet and shows "* name joined the chat". Used for JOIN, WELCOME and HEARTBEAT.
        peer_id   its peer id; nothing happens if it is already in the list
        name      its name; nothing happens if it is our name or another peer already has it
        endpoint  (ip, port) of its personal socket
    """
    if name == my_name or peer_id in peers:
        return  # never list somebody with our own name
    if any(p["name"] == name for p in peers.values()):
        return
    peers[peer_id] = {"name": name, "endpoint": endpoint, "last_seen": time.time()}
    show(f"* {name} joined the chat")


# ---------------------------------------------------------------- timer: heartbeat and timeouts


def timer_loop():
    """Runs in its own thread: every second removes the peers silent for 15 s, every 5 s sends a HEARTBEAT."""
    last_beat = time.time()
    while True:
        time.sleep(1)
        with lock:
            now = time.time()
            for peer_id in [
                pid
                for pid, p in peers.items()
                if now - p["last_seen"] > TIMEOUT_SECONDS
            ]:
                show(f"* {peers.pop(peer_id)['name']} left the chat")
        if now - last_beat >= HEARTBEAT_SECONDS:
            send_all("HEARTBEAT")
            last_beat = now
