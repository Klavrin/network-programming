# Business logic of the chat

## Peers

- There is no server. Every running copy of the program is a **peer** that sends and receives.
- Each peer has three things:
  - a **name**, which is unique in the chat;
  - a **peer id**, 8 random hex characters made new on every start;
  - a **personal endpoint**, the `ip:port` of its personal socket. The OS picks the port.
- The peer id lets a peer recognise its own datagrams. It also breaks ties when two peers want the same name.

## Channels

| Channel | How it is sent | Who receives it | Encrypted |
|---|---|---|---|
| general | 1 datagram to the multicast group `239.255.42.99:<port>` | every peer, the author too | no |
| private | 1 datagram to the receiver's personal endpoint | only the receiver | yes (AES-256-GCM) |

## Two sockets per peer

| Socket | Bound to | Joins the group | Sends | Receives |
|---|---|---|---|---|
| group socket | `0.0.0.0:<chat port>`, shared with other peers on the same computer (`SO_REUSEADDR`) | yes | nothing | every multicast datagram (general, JOIN, HEARTBEAT, LEAVE) |
| personal socket | `0.0.0.0:<free port chosen by the OS>` | no | **everything** | unicast datagrams (PRIVATE, WELCOME, TAKEN) |

Why two sockets:
- **Several peers on one computer all get the general channel.** A multicast datagram is delivered to *every* socket that
  joined the group on that port.
- **A unicast datagram to a shared port reaches only one of the sockets bound to it.** A private message sent to the chat
  port would land at a random peer on that computer. So private messages go to the receiver's personal port, which no
  other socket uses.
- **The source address of a datagram is the sender's personal endpoint.** Every datagram is sent from the personal
  socket, so the receiver learns the endpoint from `recvfrom` and the message doesn't need to carry it.

## Message format

One message is one datagram of UTF-8 text with 5 fields separated by `|`:

```
LANCHAT1|TYPE|peerId|name|payload
```

The payload is the last field, so it may contain `|` itself.

| Type | Sent to | Payload | Meaning |
|---|---|---|---|
| `JOIN` | group | empty | "I am starting with this name" |
| `WELCOME` | the joiner | empty | "I am online" (reply to JOIN) |
| `TAKEN` | the joiner | empty | "this name is already mine" (reply to JOIN) |
| `HEARTBEAT` | group | empty | "I am still here" (every 5 s) |
| `LEAVE` | group | empty | "goodbye" (on `/quit`) |
| `GENERAL` | group | the text | message for everybody |
| `PRIVATE` | one peer | Base64(nonce ‖ ciphertext ‖ tag) | encrypted message for one peer |

UDP keeps message borders: one `sendto` is one `recvfrom`. That is why the format needs no delimiter between messages
and no length prefix.

### Limits and dropped datagrams

- A text has at most **500 characters**. That is at most 2000 UTF-8 bytes, and about 2750 bytes once encrypted and Base64-encoded.
- A datagram may be at most **3000 bytes**. The receive buffer is 4096 bytes, so a longer datagram is seen whole and
  dropped.
- A datagram is **dropped and logged** for any of these reasons:
  - it is not valid UTF-8;
  - it lacks the `LANCHAT1` prefix;
  - it has the wrong number of fields or an unknown type;
  - its peer id or name is invalid;
  - its general text is empty, too long or has control characters;
  - its private message cannot be decrypted.
- Nothing a datagram contains can crash the chat. Every error becomes a `DROP` line in the log.

## Joining and names

1. The new peer sends `JOIN` to the group and waits **1 second**.
2. Every peer that is already online handles the `JOIN`:
   - If the name is **its own**, it answers `TAKEN` to the joiner's endpoint.
   - Otherwise it adds the joiner (`* X joined the chat`) and answers `WELCOME`, so the joiner learns about it.
3. The joiner adds each peer that sent `WELCOME`. After 1 s it knows everybody who is online.
4. If it got `TAKEN`, it prints "name already in use", sends `LEAVE` and exits.

When two peers start with the same name at the same moment, neither has joined yet. Each sees the other's `JOIN` with its
own name. The rule is that **the larger peer id gives up**. Both peers apply the same rule, so exactly one keeps the
name.

## Who is online

| Event | What the others do |
|---|---|
| `HEARTBEAT` every **5 s** | refresh "last heard" time (a heartbeat from an unknown peer adds it) |
| `/quit` → `LEAVE` | remove the peer at once, show `* X left the chat` |
| nothing heard for **15 s** | the timer removes the peer, shows `* X left the chat` |

A killed process cannot send `LEAVE`. UDP has no connection to break, so nothing tells the others it is gone. They only
notice that its heartbeats have stopped, 10–15 s later.

## Own messages

Every peer is in the multicast group with loopback on, so its own multicast datagrams come back to it.
- **Own messages are recognised by peer id.** Anything carrying our own id is ignored, except `GENERAL`.
- **Own `GENERAL` is shown once.** The author doesn't print it when sending. It is shown when it comes back
  through the group socket. The personal socket is not bound to the chat port, so it doesn't receive a second copy.
- **Own endpoint.** The peer learns it from the source address of its own returning datagrams. `/users` shows it.

## Private messages

- **`/msg name text`:** the sender looks the name up in its peer list. If the name is unknown, it shows
  `* nobody called name is online`. Otherwise it encrypts the text and sends one datagram to that peer's personal endpoint.
- **To a peer that left a second ago:** the datagram is sent and simply lost. UDP gives no error, and nobody is
  bound to that port anymore. The sender still has the peer in its list until the `LEAVE` arrives or 15 s pass.
- **Possible delivery confirmation (not built):** the receiver would answer with an `ACK` carrying a message number. The
  sender would resend after a timeout, and give up after a few tries.

## Encryption (private messages only)

- **Key:** PBKDF2-HMAC-SHA256(passphrase, fixed salt, 200 000 iterations) gives a 256-bit AES key. Every peer with the
  same passphrase derives the same key.
  - The KDF makes each guess of the passphrase slow, and turns any passphrase into a key of exactly the right length.
  - The salt is fixed because all peers must reach the same key without talking first. The cost is that one
    precomputed table works against every chat.
- **Cipher:** AES/GCM, with a **new random 12-byte nonce for every message** from `SecureRandom`. The nonce is sent in
  front of the ciphertext.
  - Reusing a nonce with the same key would leak the XOR of two plaintexts, and would let an attacker forge tags.
- **Integrity:** GCM adds a 16-byte tag. The header `PRIVATE|<sender name>` is protected as associated data. If a single bit of
  the ciphertext or the sender name changes, decryption fails, and the message is dropped and reported.
- **Who can read it:** everyone who knows the passphrase, so every member of the chat. Only Ana and Ion could read it if
  each pair agreed on its own key, for example with a Diffie–Hellman key exchange.

## Life of a general message

1. Ana types `hello`.
2. `CommandLoop` calls `Chat.sendGeneral`, which builds `LANCHAT1|GENERAL|<id>|Ana|hello`.
3. The personal socket sends it to `239.255.42.99:<port>`.
4. Every group socket on the LAN receives it, Ana's own included.
5. `Chat.handle` decodes it and prints `[general] Ana: hello`.

## Defense and control questions: where to look

| Question | Answer / code |
|---|---|
| T1.1 Why bind 0.0.0.0 | Receives on every interface, including multicast datagrams addressed to the group. 127.0.0.1 would see only local traffic. `UdpNetwork.start` |
| T1.2 Several peers, same port | `setReuseAddress(true)` before `bind`. All of them receive multicast. `UdpNetwork.start` |
| T1.3 Own message comes back | Recognised by peer id. Only `GENERAL` is shown. `Chat.process` |
| T1.4 Why 500 characters | Keeps a datagram small, ideally under about 1400 bytes so it isn't fragmented. 100 000 characters would be over the 65 507-byte UDP maximum, so the send fails. `Message.checkText` |
| T2.1 Learning who is online | `JOIN` → `WELCOME` replies within 1 s. `Chat.join`, `Chat.onJoin` |
| T2.2 Killed peer | Heartbeats stop, and the peer is removed after 15 s. UDP has no connection. `Chat.sweep` |
| T2.3 Same name, same moment | The larger peer id gives up. `Chat.onSameName` |
| T3.1 Private to the right peer | Sent to its personal port, not the shared one. `Chat.sendPrivate`, `UdpNetwork` |
| T3.2 Why not broadcast it with a name | Every peer would receive it and could read it, and it would cost the whole network |
| T3.3 Peer left a second ago | Lost silently (see above) |
| T3.4 Know it arrived | `ACK` + resend after a timeout (see above) |
| T4.1–4 | See *Encryption*. `AesGcmCipher` |
| C1 TCP promises UDP lacks | No connection, delivery, order, duplicate protection or flow control. Rebuilt here: presence, through heartbeats. Done without: delivery and order. |
| C2 sendto = recvfrom | UDP keeps message borders, TCP is a byte stream. See *Message format*. |
| C3 Datagram size | Up to 65 507 bytes of data over IPv4. Over about 1400 bytes it gets IP-fragmented, and losing one fragment loses the whole datagram. |
| C4 Broadcast vs multicast | Broadcast goes to every host on the subnet. Multicast goes only to hosts that joined the group. With broadcast you would send to `255.255.255.255` with `SO_BROADCAST` and join nothing. |
| C5 Sockets | Two. See *Two sockets per peer*. |
| C6 UDP checksum | Catches accidental bit errors. Anyone can recompute it after changing a datagram, which is why the GCM tag (keyed) is needed. |
