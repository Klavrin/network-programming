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

topics = {}
subscribers = {}
lock = threading.Lock()
outbox = queue.Queue()  # messages waiting for delivery thread
log_lock = threading.Lock()  # this is to now allow two threads to log at the same time


def log(client, topic, msg_id, result):
    now = datetime.datetime.now().strftime("%H:%M:%S.%f")[:-3]
    line = f"{now} {client} topic={topic or '-'} id={msg_id or '-'} {result}"

    with log_lock:
        # flush=True - display output immediately instead of holding it in a temporary memory buffer
        print(line, flush=True)
        with open(LOG_FILE, "a") as f:
            f.write(line + "\n")


def publish(topic, sender, body):
    """
    Here we give our messages an id and a time. Then we keep our message on disk at put it in the queue.

    Since we are using a lock here: two publishers never get the same id.
    """

    with lock:
        messages = topics.setdefault(topic, [])
        message = {
            "id": len(messages) + 1,
            "topic": topic,
            "sender": sender,
            "body": body,
            "time": datetime.datetime.now(datetime.timezone.utc).isoformat(
                timespec="milliseconds"
            ),
        }
        messages.append(message)
        save(topic)
        outbox.put(message)
    return message


def topic_sizes():
    "return `{topic_name: number_of_messages}` for every message"

    with lock:
        return {name: len(messages) for name, messages in topics.items()}


def topic_file(topic):
    return os.path.join(DATA_DIR, topic + ".json")


def save(topic):
    tmp = topic + ".tmp"
    with open(tmp, "w") as f:
        json.dump(
            topics[topic], f
        )  # write the json representation of our object as json into the file
        f.flush()  # send the buffered data to the os immediately

        # f.fileno() - return file descriptor (a number used by the os to identify the opened file)
        # os.fsync(...) - actually write the file changes instead of leaving them in memory (data that exists in memory might be lost)
        os.fsync(f.fileno())

    # replace the original file with the temp one
    os.replace(tmp, topic_file(topic))


def load():
    """
    read every topic from disk
    """

    os.makedirs(DATA_DIR, exist_ok=True)
    for name in os.listdir(DATA_DIR):
        if name.endswith(".json"):
            with open(os.path.join(DATA_DIR, name)) as f:
                topics[name[:-5]] = json.load(f)  # [:-5] removes ".json"


# task 1


def subscribe(topic):
    """
    register a new subscriber

    each sub has their own queue because:
      - we want everybody to get the message (if we have a shared queue than the first subscriber that grabs it, keeps it, the other subs will never see it)
      - a slow sub doesn't hold up the others

    @returns: own queue
    """
    q = queue.Queue()
    with lock:
        # check if topic exists, if it doesn't - create a new set
        subscribers.setdefault(topic, set()).add(q)
    return q


def unsubscribe(topic, q):
    """
    forget a subscriber
    """
    with lock:
        subscribers.get(topic, set()).discard(q)


# TODO: understand this
def deliver_forever():
    while True:
        message = outbox.get()
        with lock:
            targets = list(subscribers.get(message["topic"], ()))
            for q in targets:
                q.put(message)


def start():
    """
    load the topics from disk and start `deliver_forever` in a daemon thread
    """
    load()
    threading.Thread(target=deliver_forever, daemon=True).start()


def load_tokens():
    with open(TOKENS_FILE) as f:
        return json.load(f)


tokens = load_tokens()


def check_token(header, topic):
    """
    check the value of the authorization header (or gRPC metadata) for a publish to topic

    @returns: (status, name), where status is "ok, "unauthenticated" or "forbidden"
    """

    if not header or not header.startswith("Bearer"):
        return "unauthenticated", None

    entry = tokens.get(header[len("Bearer ") :].strip())
    if entry is None:
        return "unauthenticated", None

    if topic not in entry["topics"]:
        return "forbidden", entry["name"]
    return "ok", entry["name"]
