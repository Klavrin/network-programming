import sys

import chat
import crypto
import log
import message
import network


def command_loop():
    """Reads what the user types, one line at a time, and calls chat.py. Returns on /quit or Ctrl-D."""
    while True:
        try:
            line = input().strip()
        except EOFError:
            return  # user quits

        if line == "":
            continue
        if line == "/quit":
            return
        elif line == "/users":
            chat.show_users()
        if line.startswith("/me "):
            parts = line.split()
            msg = " ".join(parts[1:])
            chat.send_self(msg)
        elif line.startswith("/msg "):
            parts = line.split(None, 2)  # "/msg", name, rest of the line
            if len(parts) < 3:
                chat.show("* usage: /msg name text")  # wtf is show?
            else:
                chat.send_private(parts[1], parts[2])  # wtf is send_private?
        elif line.startswith("/"):
            chat.show("* unknown command. Use: text, /msg name text, /users, /quit")
        else:
            chat.send_general(line)  # wtf is send_general?


def main():
    """Checks the arguments <name> <port> <passphrase> [interface], starts the peer and runs until the user quits."""
    if len(sys.argv) not in (4, 5):
        print("Usage:")
        print("  python main.py <name> <port> <passphrase> [interface]")
        print("Example: lab3-python/run.sh Ana 5000 secret en0")
        return

    name = sys.argv[1]
    if not message.valid_name(name):
        print("Name must be 1 to 20 letters, digits, _ or -")
        return
    try:
        port = int(sys.argv[2])
        assert 0 < port <= 65535
    except (ValueError, AssertionError):
        print("Not a valid port:", sys.argv[2])
        sys.exit(1)

    chat.my_name = name
    chat.group_endpoint = (network.GROUP, port)
    chat.key = crypto.derive_key(sys.argv[3])

    try:
        ip = network.interface_ip(sys.argv[4] if len(sys.argv) == 5 else None)
        print(f"Using interface {ip}, group {network.GROUP}:{port}")
        log.open_log(name, port)  # wtf is log and wtf is open_log
        network.start(
            port, ip, chat.handle
        )  # from now on datagrams reach chat.handle() - wtf is chat.handle?
    except OSError as e:
        print("Cannot start:", e)
        sys.exit(1)

    if not chat.join():
        sys.exit(1)
    print(f"You are {name}. Type text, /msg name text, /users, /quit (or Ctrl-D).")
    try:
        command_loop()
    except KeyboardInterrupt:
        sys.exit(130)  # like a killed process: no LEAVE, the others notice after 15 s
    chat.leave()


if __name__ == "__main__":
    main()
