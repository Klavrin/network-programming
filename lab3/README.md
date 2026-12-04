# Lab 3 - A Local Network Chat (UDP)

A peer-to-peer chat written in plain Java. It uses only `DatagramSocket` / `MulticastSocket` and `javax.crypto`. There is no
server: every running copy is a peer that both sends and receives.

- **General channel:** one multicast datagram reaches everybody.
- **Private messages:** one unicast datagram goes to one peer. It is encrypted with AES-256-GCM.

## Build and run

Needs a JDK (tested with 25). No build tool.

```sh
javac -Xlint:all -d lab3/out $(find lab3/src -name "*.java")
java -Dlogdir=lab3/logs -cp lab3/out Main <name> <port> <passphrase> [interface]
```

Or build and run in one step:

```sh
lab3/run.sh Ana 6000 secret
lab3/run.sh Ana 6000 secret en0      # choose the network interface yourself
```

- **`name`** is 1–20 letters, digits, `_` or `-`, and must be unique in the chat.
- **`port`** must be the same for every peer of one chat.
- **`passphrase`** must be the same for every peer. Without it, a peer cannot read private messages.
- **`interface`** is optional. Without it, the program picks the first network interface that is up, supports multicast and has
  an IPv4 address. It skips loopback and VPN tunnels such as Tailscale. The chosen one is printed at start.

What you can type:

```
hello everyone          general channel (everybody)
/msg Ion see you        private message, only Ion gets it
/users                  who is online, with their endpoints
/quit                   leave the chat (Ctrl-D does the same)
```

A message has at most 500 characters. The chat shows these lines:

```
[general] Ana: hello everyone
[private] Ion: see you at five
[private to Ion] see you at five      (on the sender's own screen)
* Maria joined the chat
* Ion left the chat
```

## Several peers on one computer

Open three terminals and start one peer in each, with the same port and passphrase:

```sh
lab3/run.sh Ana 6000 secret
lab3/run.sh Ion 6000 secret
lab3/run.sh Maria 6000 secret
```

Every peer receives the general channel. A private message reaches only the peer it is for. `BUSINESS_LOGIC.md`
explains how.

## Two computers

1. Both computers must be on the **same local network**. Many Wi-Fi networks block multicast. If the peers don't see each
   other, use a **phone hotspot**.
2. **Tailscale and other VPNs do not carry multicast.** Joining over a VPN does not work.
3. Start a peer on each computer with the same port and passphrase. If the wrong interface is chosen, give it
   explicitly. Find your Wi-Fi interface with `ifconfig`; on a Mac it is usually `en0`.
4. On macOS, when the firewall asks whether `java` may accept incoming connections, click **Allow**.

## Log files

Every peer appends to `lab3/logs/<name>.log`. Each line is one datagram:

```
15:17:35.418 RECV 172.20.10.2:56984 PRIVATE 90B
15:17:40.950 DROP 172.20.10.2:53396 not UTF-8 text 100B
15:17:59.126 SENT 239.255.42.99:7777 GENERAL 40B
```

The fields are the time, the direction (`SENT` / `RECV` / `DROP`), the other endpoint, the message type (or the reason it
was dropped) and the size. A line starting with `#` marks the start of a run.

## Test checklist

| Try | Expected |
|---|---|
| Start Ana, Ion, Maria | Each sees the others join within about 1 s |
| Ana types `hello` | `[general] Ana: hello` on all three, shown once on Ana's screen |
| Ion: `/msg Maria hi` | Only Maria shows `[private] Ion: hi`. Ana's log has no `PRIVATE` line. |
| `/msg Nobody hi` | `* nobody called Nobody is online` |
| `/users` | Names and `ip:port` of everyone, you included |
| Start a second `Ana` | `* the name Ana is already in use…`, and the program exits |
| Ion types `/quit` | Others see `* Ion left the chat` at once |
| Ctrl-C (or `kill -9`) Maria | Others see `* Maria left the chat` after about 15 s |
| A peer started with another passphrase | Private messages to it show `* could not decrypt…`, logged as `DROP` |
| Random bytes to the port (`echo hi \| nc -u 239.255.42.99 6000`) | Logged as `DROP`, the chat keeps working |

## Documentation

- `BUSINESS_LOGIC.md` covers the rules of the chat: the message format, joining, heartbeats, private messages,
  encryption, and answers to the defense questions.
- `CODE.md` covers how the code is organised: packages, classes, sockets, threads and how a call travels.
