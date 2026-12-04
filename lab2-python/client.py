"""
The client and the provider (same program).

    python client.py <host> <port>             a client
    python client.py <host> <port> provider    the provider

Two threads: the main thread reads the keyboard and sends,
the receiver thread prints every line from the server as soon as it arrives.
"""

import os
import socket
import sys
import threading

quitting = False  # True when WE close the connection


def main():
    global quitting
    if len(sys.argv) not in (3, 4):
        print("Usage: python client.py <host> <port> [provider]")
        return
    host = sys.argv[1]
    port = int(sys.argv[2])
    provider = len(sys.argv) == 4 and sys.argv[3] == "provider"

    sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    sock.settimeout(5)  # give up connecting after 5 s
    try:
        sock.connect((host, port))
    except OSError as e:
        print(f"Cannot connect to {host}:{port} ({e})")
        return
    sock.settimeout(None)  # from now on wait as long as needed
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_KEEPALIVE, 1)
    print(f"Connected to {host}:{port}. Commands: MENU, ORDER coffee 1 tea 2, "
          f"DELIVER coffee 10 (provider only). Ctrl-D to quit.", flush=True)

    threading.Thread(target=receive, args=(sock,), daemon=True).start()

    if provider:
        send(sock, "PROVIDER")  # tell the server who we are

    try:
        while True:
            line = input()  # raises EOFError on Ctrl-D
            if line.strip():
                send(sock, line)
    except (EOFError, KeyboardInterrupt):
        pass
    quitting = True
    sock.close()


def send(sock, line):
    """Only the main thread sends, so no lock is needed here."""
    try:
        sock.sendall((line + "\n").encode("utf-8"))
    except OSError:
        print("Cannot send, server is gone.", flush=True)
        os._exit(0)


def receive(sock):
    """Runs in its own thread: keeps the received bytes and prints a line at every '\\n'."""
    buffer = b""
    try:
        while True:
            data = sock.recv(4096)
            if not data:  # b"" = the server closed the connection
                break
            buffer += data
            while b"\n" in buffer:
                line, buffer = buffer.split(b"\n", 1)
                print("server> " + line.decode("utf-8", errors="replace"), flush=True)
    except OSError:
        pass  # connection broken: same as closed
    if not quitting:
        print("Server disconnected.", flush=True)
    os._exit(0)  # ends the whole program, even while the main thread waits for the keyboard


if __name__ == "__main__":
    main()
