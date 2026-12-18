"""
What the HTTP broker and the gRPC broker share: the topics and their messages (kept on disk),
the tokens of the publishers, the queue with the delivery thread, and the log.
"""
import datetime
import json
import os
import queue
import re
import threading

HERE = os.path.dirname(os.path.abspath(__file__))
DATA_DIR = os.environ.get("DATADIR", os.path.join(HERE, "data"))
LOG_FILE = os.environ.get("LOGFILE", os.path.join(HERE, "broker.log"))
TOKENS_FILE = os.environ.get("TOKENS", os.path.join(HERE, "tokens.json"))
TOPIC_NAME = re.compile(r"[A-Za-z0-9_-]{1,64}")  # also a safe file name

topics = {}                 # topic -> list of messages (dicts), in id order
subscribers = {}            # topic -> set of queue.Queue, one per open subscriber
lock = threading.Lock()     # guards topics, subscribers and the files in DATA_DIR
outbox = queue.Queue()      # published messages, waiting for the delivery thread
log_lock = threading.Lock()


# ---------- log ----------

def log(client, topic, msg_id, result):
    """One line per request or delivery: time, client, topic, message id, result."""
    now = datetime.datetime.now().strftime("%H:%M:%S.%f")[:-3]
    line = f"{now} {client} topic={topic or '-'} id={msg_id or '-'} {result}"
    with log_lock:
        print(line, flush=True)
        with open(LOG_FILE, "a") as f:
            f.write(line + "\n")


# ---------- tokens (task 3) ----------

def load_tokens():
    """tokens.json: {"<token>": {"name": "teacher", "topics": ["grades", "news"]}, ...}"""
    with open(TOKENS_FILE) as f:
        return json.load(f)


tokens = load_tokens()


def check_token(header, topic):
    """
    Checks the value of the Authorization header (or gRPC metadata) for a publish to topic.
    Returns (status, name): status is "ok", "unauthenticated" or "forbidden".
    """
    if not header or not header.startswith("Bearer "):
        return "unauthenticated", None
    entry = tokens.get(header[len("Bearer "):].strip())
    if entry is None:
        return "unauthenticated", None
    if topic not in entry["topics"]:
        return "forbidden", entry["name"]
    return "ok", entry["name"]


# ---------- storage (task 2) ----------

def topic_file(topic):
    return os.path.join(DATA_DIR, topic + ".json")


def load():
    """Reads every topic from disk, so after a restart nothing is lost and the ids go on."""
    os.makedirs(DATA_DIR, exist_ok=True)
    for name in os.listdir(DATA_DIR):
        if name.endswith(".json"):
            with open(os.path.join(DATA_DIR, name)) as f:
                topics[name[:-5]] = json.load(f)


def save(topic):
    """Writes a topic to a temporary file, then puts it in the place of the old one (atomic)."""
    tmp = topic_file(topic) + ".tmp"
    with open(tmp, "w") as f:
        json.dump(topics[topic], f)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, topic_file(topic))


def publish(topic, sender, body):
    """
    Gives the message its id and time, keeps it on disk and puts it in the queue.
    All under one lock: two publishers never get the same id, and the queue is in id order.
    """
    with lock:
        messages = topics.setdefault(topic, [])
        message = {
            "id": len(messages) + 1,
            "topic": topic,
            "sender": sender,
            "body": body,
            "time": datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="milliseconds"),
        }
        messages.append(message)
        save(topic)
        outbox.put(message)
    return message


def topic_sizes():
    with lock:
        return {name: len(messages) for name, messages in topics.items()}


# ---------- subscribers and delivery (task 1) ----------

def subscribe(topic):
    """Registers a new subscriber; returns its own queue, where the delivery thread puts messages."""
    q = queue.Queue()
    with lock:
        subscribers.setdefault(topic, set()).add(q)
    return q


def unsubscribe(topic, q):
    """Forgets a subscriber that is gone."""
    with lock:
        subscribers.get(topic, set()).discard(q)


def deliver_forever():
    """The consumer: takes the messages out of the queue, in order, and hands each one to every
    subscriber of its topic. Each subscriber's own thread then writes it to its connection, so
    a slow or dead subscriber does not stop the others."""
    while True:
        message = outbox.get()
        with lock:
            targets = list(subscribers.get(message["topic"], ()))
        for q in targets:
            q.put(message)


def start():
    load()
    threading.Thread(target=deliver_forever, daemon=True).start()
