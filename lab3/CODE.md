# How the code works

This file describes the structure of the code: packages, classes, sockets, threads and how the classes call each other.
The chat's rules are in [BUSINESS_LOGIC.md](BUSINESS_LOGIC.md).

## Packages

```
src/
├── Main.java            command line: reads the arguments, builds the objects
├── chat/                business logic (no sockets)
├── net/                 UDP sockets and the log file
├── crypto/              key derivation and AES-GCM
└── cli/                 keyboard and console output
```

Dependencies:

```
Main ──► cli ────► chat
  ├────► net ────► chat (implements its interfaces)
  └────► crypto ─► chat (implements MessageCipher)
```

- `chat` depends on nothing else in the project.
- `chat` uses `InetSocketAddress` only as a value meaning "an endpoint". It never opens a socket.
- The other packages implement the interfaces defined in `chat`.
- `Main` is the only place that joins the packages together.

## `Main` – command line

| Class | Job |
|---|---|
| `Main` | Checks the arguments (name, port, passphrase, optional interface), then builds `DatagramLog`, `ConsoleView`, `UdpNetwork`, `AesGcmCipher` and `Chat`. It starts the network, calls `chat.join()`, and runs the `CommandLoop`. When the user quits, it calls `chat.leave()` and closes everything. |

## `chat` – business logic

| Class | Kind | Job |
|---|---|---|
| `Chat` | class, implements `DatagramHandler` | The rules: `join()`, `leave()`, `sendGeneral()`, `sendPrivate()`, `showUsers()`. Its `handle()` is called for every datagram that arrives. It decodes the datagram and dispatches by type (`onJoin`, `onSameName`, `onTaken`, `onLeave`, `addPeer`, `showGeneral`). A timer thread sends heartbeats and calls `sweep()`. The constants `HEARTBEAT_SECONDS`, `TIMEOUT_SECONDS` and `JOIN_WAIT_MS` are at the top. |
| `Message` | record | One datagram: type, peerId, name, payload. `encode()` turns it into bytes. `decode()` turns bytes into a message, or throws `IllegalArgumentException` with the reason. It also holds `validName()`, `checkText()`, `header()` and the limits `MAX_TEXT`, `MAX_DATAGRAM` and `MAX_NAME`. `Message.Type` is the enum of the 7 types. |
| `Peer` | class | Another person: id, name, endpoint and the last time we heard from them. `Peer.text(endpoint)` formats an endpoint as `ip:port`. |
| `PeerList` | class | The peers we think are online. Every method is `synchronized`. `add()` refuses a known id or a used name. It also has `findByName()`, `touch()`, `remove()`, `removeSilent(ms)` and `all()`, which returns a copy. |
| `Network` | interface | `sendToAll(bytes)`, `sendTo(endpoint, bytes)` and `groupEndpoint()`. |
| `DatagramHandler` | interface | `handle(bytes, sender)`: the network calls this for every datagram that arrives. |
| `ChatView` | interface | `show(line)`: where the chat prints. |
| `MessageCipher` | interface | `encrypt(text, header)` and `decrypt(payload, header)`. |
| `PacketLog` | interface | `sent`, `received` and `dropped`: one log line per datagram. |
| `DecryptException` | exception | A private message could not be decrypted. |

## `net` – sockets and log

| Class | Kind | Job |
|---|---|---|
| `UdpNetwork` | class, implements `Network` | Opens the two sockets, starts one receive thread per socket, and sends every datagram from the personal socket. A receive thread copies the bytes of each datagram and calls `DatagramHandler.handle`. If the handler throws, the thread catches it and keeps receiving. |
| `InterfaceChooser` | class | Picks the network interface for multicast. It uses the one named on the command line, or else the first one that is up and multicast-capable and is not loopback, point-to-point (VPN) or virtual. |
| `DatagramLog` | class, implements `PacketLog` | Appends `time SENT/RECV/DROP ip:port kind sizeB` to `<logdir>/<name>.log` and flushes after every line. Its methods are `synchronized`. |

## `crypto` – encryption

| Class | Kind | Job |
|---|---|---|
| `AesGcmCipher` | class, implements `MessageCipher` | The constructor derives the key: PBKDF2WithHmacSHA256, a fixed salt, 200 000 iterations, 256 bits. `encrypt()` uses a random 12-byte nonce, AES/GCM with a 128-bit tag, and the header as AAD, and returns Base64(nonce ‖ ciphertext ‖ tag). `decrypt()` reverses this and throws `DecryptException` if the tag doesn't match. |

## `cli` – console

| Class | Kind | Job |
|---|---|---|
| `CommandLoop` | class | Reads keyboard lines. Plain text calls `chat.sendGeneral`. `/msg name text` calls `chat.sendPrivate`. `/users` calls `chat.showUsers`. `/quit` or Ctrl-D returns. Anything else starting with `/` gets an error. To add a command, add one `else if` in `handleLine`. |
| `ConsoleView` | class, implements `ChatView` | `System.out.println`. Several threads call it, and `println` is synchronized, so their lines never mix. |

## Sockets

| Socket | Class | Bound to | Options |
|---|---|---|---|
| group | `MulticastSocket` | `0.0.0.0:<chat port>` | `SO_REUSEADDR` (set before `bind`), `joinGroup(239.255.42.99, interface)` |
| personal | `MulticastSocket` | `0.0.0.0:0` (the OS picks the port) | `IP_MULTICAST_IF` = interface, `IP_MULTICAST_TTL` = 1, `IP_MULTICAST_LOOP` = on |

## Threads

| Thread | Created by | Does |
|---|---|---|
| main | JVM | `CommandLoop`: reads the keyboard and sends |
| `group-receiver` | `UdpNetwork` | `receive()` on the group socket, then `chat.handle()` |
| `personal-receiver` | `UdpNetwork` | `receive()` on the personal socket, then `chat.handle()` |
| `timer` | `Chat.join` | Every second, `sweep()`; every 5 s, sends `HEARTBEAT` |

`Chat.handle`, `sweep` and `showUsers` are `synchronized` on the `Chat` object, so the three threads never change its state
at the same time. `PeerList` has its own lock as well.

## How a call travels

**General message**

```
CommandLoop.handleLine("hello")
  └─ Chat.sendGeneral ─► Message.checkText ─► sendAll(GENERAL)
        └─ Message.encode ─► UdpNetwork.sendToAll ─► personal socket ─► 239.255.42.99:<port>
                         └─ PacketLog.sent
every peer's group-receiver ─► Chat.handle ─► Message.decode ─► PacketLog.received
                                         └─ process ─► showGeneral ─► ChatView.show("[general] Ana: hello")
```

**Private message**

```
CommandLoop ─► Chat.sendPrivate("Ion", text)
  ├─ PeerList.findByName("Ion")               (null → "* nobody called Ion is online")
  ├─ MessageCipher.encrypt(text, "PRIVATE|Ana")
  └─ sendOne(Ion's endpoint, PRIVATE) ─► UdpNetwork.sendTo
Ion's personal-receiver ─► Chat.handle ─► Message.decode
  └─ decryptOrNull ─► MessageCipher.decrypt   (fails → DROP + "* could not decrypt…")
  └─ process ─► ChatView.show("[private] Ana: …")
```

**Joining**

```
Main ─► UdpNetwork.start(chat) ─► Chat.join ─► sendAll(JOIN) ─► sleep 1 s
others: Chat.handle ─► onJoin ─► same name? sendOne(TAKEN) : addPeer + sendOne(WELCOME)
joiner: Chat.handle ─► WELCOME → addPeer | TAKEN → refused = true
Chat.join: refused? → print, sendAll(LEAVE), return false (Main exits) : start timer thread
```

**A peer is killed**

```
no more HEARTBEATs from it
timer thread ─► Chat.sweep ─► PeerList.removeSilent(15 s) ─► ChatView.show("* X left the chat")
```

## SOLID in this code

- **Single responsibility.** Each class has one job:
  - `Message`: the format.
  - `PeerList`: who is online.
  - `Chat`: the rules.
  - `UdpNetwork`: the sockets.
  - `AesGcmCipher`: encryption.
  - `DatagramLog`: the log file.
  - `CommandLoop`: parsing what the user types.
- **Open/closed.** To add a message type, add an enum value and one `case` in `Chat.process`. To add a command, add one
  `else if` in `CommandLoop`. Encryption can be swapped with no change to `Chat`.
- **Liskov substitution.** Any `Network`, `ChatView`, `MessageCipher` or `PacketLog` works in `Chat`. A fake network,
  for example, can test the rules without sockets.
- **Interface segregation.** The interfaces are small, with 1–3 methods each.
- **Dependency inversion.** `Chat` depends only on interfaces it owns. `UdpNetwork`, `AesGcmCipher`, `DatagramLog` and
  `ConsoleView` implement them, and `Main` wires them together.
