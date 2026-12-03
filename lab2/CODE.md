# How the code works

This file describes the structure of the code: the packages, their classes, and how the classes call each other.
The shop's rules are described in [BUSINESS_LOGIC.md](BUSINESS_LOGIC.md).

## Packages

```
src/
├── Main.java            command line: picks the role
├── shop/                business logic (no networking)
├── net/                 reusable TCP code (no coffee)
├── server/              joins net and shop: the server role
└── client/              console program: client and provider roles
```

Dependencies only go one way:

```
Main ──► server ──► shop
  │        │
  │        └──► net
  └──► client ──► net
```

- `shop` imports nothing from `net`, `server` or `java.net`.
- `net` imports nothing from `shop` or `server`.
- Only `server` knows about both of them, and it joins them together.

## `Main` – command line

| Class | Job |
|---|---|
| `Main` | Reads the arguments and starts one role. `server <port> [workers]` calls `ServerApp.run`. `client <host> <port>` and `provider <host> <port>` create a `ConsoleClient`. It also checks that the port is a valid number. |

## `shop` – business logic

| Class | Kind | Job |
|---|---|---|
| `Product` | enum | The three products and their preparation times. `label()` gives the protocol name (`coffee`). `fromName()` looks a product up by that name. |
| `Items` | class | A list of products with quantities, such as `coffee 2 tea 1`. `parse()` turns the words of a command into `Items` or throws `IllegalArgumentException`. `prepSeconds()` sums the preparation times. Orders and deliveries both use it. |
| `Stock` | class | How many of each product the shop has. It starts with a random 10..50 of each. Every method is `synchronized`. `tryTake()` checks and takes the items in one step. `add()` puts items back, for a delivery or a cancelled order. |
| `Order` | class | One order: id, customer, items and a state (`WAITING → PREPARING → READY` or `CANCELLED`). `prepare()` waits out the preparation time on the order's own monitor. `cancel()` sets `CANCELLED` and calls `notifyAll()`, which wakes the waiting worker at once. `cancel()` returns `true` only the first time. |
| `Kitchen` | class | A FIFO `LinkedBlockingQueue<Order>` and N worker threads. `submit()` adds an order to the queue. Each worker loops: `take()` the oldest order, `prepare()` it, then send `READY` to the customer, or log that the order was cancelled. |
| `CoffeeShop` | class | The facade the server talks to: `menu()`, `order()`, `setProvider()`, `deliver()` and `customerLeft()`. It keeps the list of open orders, the current provider and the pending low-stock alerts. |
| `Customer` | interface | Someone the shop can talk to: `notify(message)` and `name()`. The shop sends `READY` and `ALERT` through it without knowing about sockets. |
| `EventLog` | interface | Where the shop writes log lines: `log(who, text)`. |

### Locks inside `shop`

| Data | Owner | Protected by |
|---|---|---|
| Product counts | `Stock` | `synchronized` methods of `Stock` |
| Order state | `Order` | `synchronized` methods of `Order` (monitor also used for `wait`/`notifyAll`) |
| Queue of waiting orders | `Kitchen` | `LinkedBlockingQueue` (thread-safe) |
| List of open orders | `CoffeeShop` | `synchronized (orders)` |
| Provider and pending alerts | `CoffeeShop` | `synchronized (providerLock)` |
| Next order id | `CoffeeShop` | `AtomicInteger` |

## `net` – TCP code

| Class | Kind | Job |
|---|---|---|
| `Connection` | class | Wraps one `Socket`. `readLine()` reads bytes one at a time until `\n`, so messages split by the network or joined into one read still come out as whole lines. It returns `null` when the other side closes the connection, and throws `LineTooLongException` for a line longer than 256 bytes after discarding that line. `send()` is `synchronized`, so two threads writing at the same time cannot mix their bytes. It also turns on TCP keep-alive. |
| `TcpServer` | class | Opens a `ServerSocket` on `0.0.0.0:<port>`, so other computers can connect, and accepts connections forever. Each accepted socket gets its own thread, which calls `ConnectionHandler.handle()`. If one handler fails, only that connection ends. |
| `ConnectionHandler` | interface | What to do with one new connection. `TcpServer` calls it and does not know what the handler does. |
| `LineTooLongException` | exception | Thrown by `readLine()` for lines over the limit. |

## `server` – the server role

| Class | Kind | Job |
|---|---|---|
| `ServerApp` | class | Builds the objects (`Log`, `Stock`, `Kitchen`, `CoffeeShop` and `TcpServer`) and starts the server. It prints the start stock and this computer's LAN IPv4 addresses. Its handler creates a new `ClientSession` for every connection. |
| `ClientSession` | class, implements `Customer` | The conversation with one connected program. It reads lines, finds the command (`MENU`, `ORDER`, `PROVIDER` or `DELIVER`), calls `CoffeeShop` and writes the reply. Any `IllegalArgumentException` becomes an `ERROR <reason>` reply. When the connection ends, normally or with an error, it calls `shop.customerLeft(this)`. As a `Customer`, its `notify()` sends a line on the connection. |
| `Log` | class, implements `EventLog` | Prints `time [ip:port] text` to the console. |

## `client` – the client and provider roles

| Class | Kind | Job |
|---|---|---|
| `ConsoleClient` | class | Connects to `<host>:<port>`, with a 5 s connect timeout. It uses two threads, described below. In the provider role it first sends `PROVIDER`. It uses the same `Connection` class as the server. |

The two threads in `ConsoleClient`:
- The **receiver** thread prints every line from the server as `server> …` as soon as it arrives. It ends the program when the server disappears.
- The **main** thread reads the keyboard and sends each line typed.

## Threads in the server

| Thread | How many | Created by | Does |
|---|---|---|---|
| main | 1 | JVM | Runs the `TcpServer` accept loop |
| `client-<port>` | 1 per connection | `TcpServer` | Runs one `ClientSession` |
| `worker-<n>` | N (default: CPU cores) | `Kitchen` | Prepares orders from the queue |

## How a call travels

**An order**

```
ClientSession.readCommands ─► Connection.readLine            "ORDER tea 1"
ClientSession.runCommand   ─► Items.parse
                           ─► CoffeeShop.order
                                ├─ Stock.tryTake              (refused → "REFUSED …")
                                ├─ new Order, remember it
                                ├─ Kitchen.submit             (queue)
                                └─ alertIfLow ─► provider.notify("ALERT …")
                           ◄─ "ACCEPTED id time"  ─► Connection.send
worker thread: Kitchen.workLoop ─► queue.take ─► Order.prepare (wait)
                                ─► customer.notify("READY id") ─► Connection.send
```

**A client disappears**

```
Connection.readLine returns null / throws IOException
ClientSession.run (finally) ─► CoffeeShop.customerLeft
                                 ├─ clear the provider if it was this one
                                 └─ for each of its orders: Order.cancel() ─► true? ─► Stock.add
Order.cancel ─► notifyAll ─► the worker waiting in Order.prepare wakes up, returns false, logs "stops"
A cancelled order that is still in the queue is skipped by the worker that takes it
(prepare() returns false at once).
```

**A provider connects**

```
"PROVIDER" ─► CoffeeShop.setProvider ─► "OK you are the provider"
                                     ─► sendPendingAlerts (only those still below 5)
```

## SOLID in this code

- **Single responsibility.** Each class does one job. `Stock` counts, `Kitchen` schedules work, `Connection` frames lines, `ClientSession` translates the protocol, and `Main` parses arguments.
- **Open/closed.** To add a product, you add one line to `Product`. `Stock`, `Items` and `menu()` loop over `Product.values()`, so they need no change.
- **Liskov substitution.** Anything that implements `Customer` (a socket session, or a test object) works wherever the shop expects a customer.
- **Interface segregation.** The interfaces are small. `Customer` has 2 methods, while `EventLog` and `ConnectionHandler` have 1 each.
- **Dependency inversion.** `shop` depends on the `Customer` and `EventLog` interfaces, not on `server` classes. `TcpServer` depends on `ConnectionHandler`, not on `ClientSession`. `ServerApp` is the only place that joins these together.
