"""
Shows each message of one topic as it arrives.
Usage: python subscriber.py <broker-url> <topic>
   e.g. python subscriber.py http://localhost:8080 grades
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
        for line in answer:           # the answer stays open: one JSON message per line
            if line.strip():          # empty lines are only the broker's keep-alives
                m = json.loads(line)
                print(f"[{m['topic']}] {m['sender']}: {m['body']}", flush=True)
    print("The broker closed the stream.")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
