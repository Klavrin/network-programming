"""
python3.14 subscriber.py <broker-url> <topic>

Shows each message of one topic as it arrives.
"""

import json
import sys
import urllib.request


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)

    url, topic = sys.argv[1:]
    with urllib.request.urlopen(f"{url.rstrip('/')}/topics/{topic}/stream") as answer:
        print(f"Subscribed to [{topic}].", flush=True)
        for line in answer:
            if line.strip():  # if not empty line
                m = json.loads(line)
                print(f"[{m['topic']}] {m['sender']}: {m['body']}", flush=True)

    print("The broker closed the stream.")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
