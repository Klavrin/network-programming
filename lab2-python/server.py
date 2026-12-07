"""
Starts the coffee shop server.

    python server.py <port> [workers]

Fills the stock, starts the workers, then accepts connections forever:
every client gets its own ClientThread.
"""

import os
import socket
import sys

import shop
from client_thread import ClientThread
from worker import Worker


def main():
    if len(sys.argv) not in (2, 3):
        print("Usage: python server.py <port> [workers]")
        return
    port = number(sys.argv[1])
    workers = number(sys.argv[2]) if len(sys.argv) == 3 else os.cpu_count()

    shop.fill_stock()
    for i in range(1, workers + 1):
        Worker(i).start()

    server_socket = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    # restart at once on the same port
    server_socket.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    # 0.0.0.0 = all network interfaces, so other computers can connect too
    server_socket.bind(("0.0.0.0", port))
    server_socket.listen(50)

    print(f"Coffee shop server listening on 0.0.0.0:{port} with {workers} workers")
    print("Start stock: " + shop.menu())
    print("Other computers can connect to:")
    print_lan_address(port)
    sys.stdout.flush()

    while True:
        try:
            sock, address = server_socket.accept()
            ClientThread(sock, address).start()  # one thread per client
        except OSError as e:
            print(f"accept failed: {e}", file=sys.stderr)


def number(text):
    try:
        value = int(text)
        if 0 < value <= 65535:
            return value
    except ValueError:
        pass
    print("Not a valid number: " + text)
    sys.exit(1)


def print_lan_address(port):
    """
    Prints this computer's LAN address. Python has no simple way to list every network interface,
    so we ask the OS which address it would use to reach the internet (a UDP "connect" sends nothing).
    """
    try:
        probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        probe.connect(("8.8.8.8", 80))
        print(f"  {probe.getsockname()[0]}:{port}")
        probe.close()
    except OSError as e:
        print(f"  (could not find the LAN address: {e})")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass  # Ctrl-C: stop without a long error message
