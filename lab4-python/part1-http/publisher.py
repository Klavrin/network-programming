"""
Publishes every line the user types to one topic.
Usage: python publisher.py <broker-url> <topic> <name> <token>
   e.g. python publisher.py http://localhost:8080 grades teacher teacher-secret-1
"""
import json
import sys
import urllib.error
import urllib.request


def main():
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    url, topic, name, token = sys.argv[1:]
    print(f"Publishing to [{topic}] as {name}. Type lines, Ctrl-D to quit.")
    for line in sys.stdin:
        line = line.rstrip("\n")
        if not line:
            continue
        request = urllib.request.Request(
            f"{url.rstrip('/')}/topics/{topic}/messages",
            data=json.dumps({"sender": name, "body": line}).encode(),
            headers={"Content-Type": "application/json", "Authorization": f"Bearer {token}"},
            method="POST",
        )
        try:
            with urllib.request.urlopen(request, timeout=10) as answer:
                print(f"  sent, id {json.load(answer)['id']}")
        except urllib.error.HTTPError as e:
            print(f"  refused: {e.code} {e.read().decode(errors='replace')}")
        except OSError as e:
            print(f"  broker unreachable: {e}")


if __name__ == "__main__":
    main()
