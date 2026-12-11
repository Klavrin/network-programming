"""
The UDP part of a peer. Two sockets:

group socket    0.0.0.0:<chat port>, shared with the other peers on this computer, joined to the group.
                Only receives: every peer gets every multicast datagram.
personal socket 0.0.0.0:<port chosen by the OS>. Sends everything and receives the unicast datagrams,
                so a private message sent to it reaches only this peer.
"""
import re
import socket
import struct
import subprocess
import sys
import threading

GROUP = "239.255.42.99"  # multicast address (239.x.x.x = private use, stays in the LAN)
BUFFER_SIZE = 4096       # bigger than the 3000-byte limit, so too-long datagrams are seen whole and dropped

personal_socket = None


def interface_ip(name):
    """
    Returns the IPv4 address of the network interface used for multicast, e.g. "192.168.1.4".
        name  the interface name from the 4th argument, e.g. "en0", or None to choose automatically
    """
    if name is None:
        # shortcut: takes the interface of the default route (no packet is sent); if a VPN owns that route,
        # give the interface by name instead
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            s.connect(("8.8.8.8", 80))
            return s.getsockname()[0]
        except OSError:
            raise OSError("no suitable network interface found; give one as the 4th argument (e.g. en0)")
        finally:
            s.close()
    try:
        out = subprocess.run(["ifconfig", name], capture_output=True, text=True).stdout
    except FileNotFoundError:
        out = ""
    found = re.search(r"inet (?:addr:)?(\d+\.\d+\.\d+\.\d+)", out)
    if found is None:
        raise OSError(f"no network interface called {name} with an IPv4 address")
    return found.group(1)


def start(port, ip, handler):
    """
    Opens both sockets and starts one receive thread for each.
        port     the chat port (2nd argument), the same for every peer
        ip       our interface address from interface_ip
        handler  the function called for every datagram that arrives, as handler(data, sender);
                 main.py passes chat.handle
    """
    global personal_socket
    group_socket = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    group_socket.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)  # many peers on one computer share the port
    if hasattr(socket, "SO_REUSEPORT"):
        group_socket.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEPORT, 1)  # macOS needs this one too
    group_socket.bind(("0.0.0.0", port))
    membership = socket.inet_aton(GROUP) + socket.inet_aton(ip)
    group_socket.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, membership)

    personal_socket = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    personal_socket.bind(("0.0.0.0", 0))  # port 0 = the OS picks a free port
    personal_socket.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(ip))
    personal_socket.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, struct.pack("B", 1))  # stay in the LAN
    personal_socket.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_LOOP, struct.pack("B", 1))  # peers here get it

    for sock in (group_socket, personal_socket):
        threading.Thread(target=receive_loop, args=(sock, handler), daemon=True).start()


def send(data, endpoint):
    """
    Sends one datagram from the personal socket.
        data      the bytes, from message.encode
        endpoint  (ip, port) to send to: the group ("239.255.42.99", port) or one peer's personal socket
    """
    try:
        personal_socket.sendto(data, endpoint)
    except OSError as e:
        print("send failed:", e, file=sys.stderr)  # UDP: we just lose this datagram


def receive_loop(sock, handler):
    """
    Runs in its own thread: waits for datagrams on one socket and passes each to the handler.
        sock     the group socket or the personal socket
        handler  see start
    """
    while True:
        data, sender = sock.recvfrom(BUFFER_SIZE)
        handler(data, sender)
