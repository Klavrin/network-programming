"""
The broker over HTTP, on http.server from the standard library.
    POST /topics/{topic}/messages   queues a message          202 Accepted
    GET  /topics/{topic}/stream     new messages, one JSON per line, as they arrive   200 OK
    GET  /topics                    the topics and their sizes                         200 OK
Usage: python broker.py [port]      (default 8080)
"""
import json
import os
import queue
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
import core

MAX_BODY = 64 * 1024
KEEPALIVE_SECONDS = 15  # an empty line this often, so a dead subscriber is noticed and forgotten


class Handler(BaseHTTPRequestHandler):
    # HTTP/1.0: the connection closes after each answer, so the stream needs no Content-Length

    def client(self):
        return f"{self.client_address[0]}:{self.client_address[1]}"

    def send_json(self, status, data, headers=()):
        payload = json.dumps(data).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        for name, value in headers:
            self.send_header(name, value)
        self.end_headers()
        self.wfile.write(payload)

    def error(self, status, text, topic=None, headers=()):
        core.log(self.client(), topic, None, f"{self.command} {self.path} -> {status} {text}")
        self.send_json(status, {"error": text}, headers)

    def parts(self):
        return self.path.split("?")[0].strip("/").split("/")

    def do_GET(self):
        p = self.parts()
        if p == ["topics"]:
            core.log(self.client(), None, None, "GET /topics -> 200")
            return self.send_json(200, core.topic_sizes())
        if len(p) == 3 and p[0] == "topics" and p[2] == "stream":
            return self.stream(p[1])
        self.error(404, "no such path")

    def do_POST(self):
        p = self.parts()
        if not (len(p) == 3 and p[0] == "topics" and p[2] == "messages"):
            return self.error(404, "no such path")
        topic = p[1]
        if not core.TOPIC_NAME.fullmatch(topic):
            return self.error(400, "bad topic name", topic)

        status, name = core.check_token(self.headers.get("Authorization"), topic)
        if status == "unauthenticated":
            return self.error(401, "missing or unknown token", topic, [("WWW-Authenticate", "Bearer")])
        if status == "forbidden":
            return self.error(403, f"{name} may not publish to {topic}", topic)

        try:
            length = int(self.headers.get("Content-Length", ""))
        except ValueError:
            return self.error(411, "Content-Length needed", topic)
        if not 0 <= length <= MAX_BODY:
            return self.error(413, "body too large", topic)
        try:
            data = json.loads(self.rfile.read(length))
            body = data["body"]
            if not isinstance(body, str) or not isinstance(data.get("sender", ""), str):
                raise ValueError
        except (ValueError, KeyError, TypeError):
            return self.error(400, 'expected JSON {"sender": "...", "body": "..."}', topic)

        # the sender is the owner of the token, so a publisher cannot sign as someone else
        message = core.publish(topic, name, body)
        core.log(self.client(), topic, message["id"], f"POST by {name} -> 202")
        self.send_json(202, message)

    def stream(self, topic):
        if not core.TOPIC_NAME.fullmatch(topic):
            return self.error(400, "bad topic name", topic)
        q = core.subscribe(topic)
        core.log(self.client(), topic, None, "subscribe -> 200")
        try:
            self.send_response(200)
            self.send_header("Content-Type", "application/x-ndjson")
            self.end_headers()
            while True:
                try:
                    message = q.get(timeout=KEEPALIVE_SECONDS)
                except queue.Empty:
                    self.wfile.write(b"\n")
                    continue
                try:
                    self.wfile.write(json.dumps(message).encode() + b"\n")
                except OSError:
                    core.log(self.client(), topic, message["id"], "deliver -> failed, subscriber gone")
                    raise
                core.log(self.client(), topic, message["id"], "deliver -> ok")
        except OSError:
            pass
        finally:
            core.unsubscribe(topic, q)
            core.log(self.client(), topic, None, "unsubscribed")

    def log_message(self, *args):
        pass  # core.log writes our own lines


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8080
    core.start()
    ThreadingHTTPServer.request_queue_size = 128  # listen backlog; the default 5 drops bursts of clients
    server = ThreadingHTTPServer(("0.0.0.0", port), Handler)  # one thread per request
    print(f"HTTP broker on port {port}, topics: {core.topic_sizes()}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
