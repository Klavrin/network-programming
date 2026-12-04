"""
One connected client (or the provider). Its thread reads the commands, asks the shop, and sends the answers.
When the connection ends, the shop cancels the client's orders.
"""

import socket
import threading

import log
import products
import shop

MAX_LINE = 256  # longest command line, in bytes


class ClientThread(threading.Thread):
    def __init__(self, sock, address):
        super().__init__(daemon=True)
        self.sock = sock
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_KEEPALIVE, 1)  # notice a client whose network is gone
        self.endpoint = f"{address[0]}:{address[1]}"  # "ip:port" of the client, for the log
        self.orders = []                 # only this thread uses it, so no lock is needed
        self.buffer = b""                # bytes received but not used yet (the start of the next line)
        self.line_too_long = False       # set by read_line()
        self.send_lock = threading.Lock()

    def run(self):
        log.log(self.endpoint, "connected")
        try:
            while True:
                line = self.read_line()
                if line is None:
                    break  # the client closed the connection
                if self.line_too_long:
                    self.error(f"line too long (max {MAX_LINE} bytes)")
                else:
                    self.handle_line(line)
        except OSError as e:
            log.log(self.endpoint, f"connection lost: {e}")
        shop.client_left(self)
        self.close()
        log.log(self.endpoint, "disconnected")

    def handle_line(self, line):
        """One command line. Any problem becomes an ERROR answer; the connection stays open."""
        try:
            words = line.split() or [""]
            command = words[0].upper()
            if command == "MENU":
                self.no_arguments(words)
                self.send("MENU " + shop.menu())
            elif command == "ORDER":
                self.send(shop.order(self, products.parse(words)))
            elif command == "PROVIDER":
                self.no_arguments(words)
                shop.become_provider(self)
            elif command == "DELIVER":
                self.send(shop.deliver(self, products.parse(words)))
            else:
                raise ValueError("unknown command (use MENU, ORDER, PROVIDER, DELIVER)")
        except ValueError as e:
            self.error(str(e))
        except Exception as e:
            self.error("internal error")
            log.log(self.endpoint, f"unexpected exception: {e!r}")

    def no_arguments(self, words):
        if len(words) != 1:
            raise ValueError(f"{words[0].upper()} takes no arguments")

    def error(self, reason):
        self.send("ERROR " + reason)
        log.log(self.endpoint, "error: " + reason)

    def read_line(self):
        """
        Returns the next line (without '\\n'), or None when the client closed the connection.
        TCP has no message borders: one recv() can return half a line, or several lines.
        So we keep the bytes in self.buffer and cut them at every '\\n'.
        """
        self.line_too_long = False
        while b"\n" not in self.buffer:
            if len(self.buffer) > MAX_LINE:
                self.line_too_long = True
                self.buffer = b""  # throw the bytes away, but keep reading to the end of the line
            data = self.sock.recv(4096)
            if not data:  # recv() returns b"" when the other side closed the connection
                return None
            self.buffer += data

        line, self.buffer = self.buffer.split(b"\n", 1)  # the line, and what comes after it
        if len(line) > MAX_LINE:
            self.line_too_long = True
        if line.endswith(b"\r"):
            line = line[:-1]  # accept "\r\n" too
        return line.decode("utf-8", errors="replace")  # random bytes become "?" signs, never a crash

    def send(self, line):
        """
        Sends one line. With a lock, because a worker (READY) or another client's thread (ALERT)
        can send to this client at the same time as this thread answers it.
        """
        with self.send_lock:
            try:
                self.sock.sendall((line + "\n").encode("utf-8"))
            except OSError:
                self.close()  # recv() in run() then ends and the client is cleaned up

    def close(self):
        try:
            self.sock.shutdown(socket.SHUT_RDWR)  # wakes up a thread blocked in recv()
        except OSError:
            pass  # already closed
        self.sock.close()
