# Lab 2 (simple version) – Coffee Shop Server

Same program as `lab2/`, with the same commands, answers and log lines, written as plainly as possible:
no packages, no interfaces, every file small.

| File | What it is |
|---|---|
| `src/Server.java` | `main`: fills the stock, starts the workers, accepts connections (one `ClientThread` each) |
| `src/Products.java` | the 3 products (just numbers 0, 1, 2), parsing `coffee 2 tea 1`, preparation time |
| `src/Shop.java` | the shared data (stock, provider, alerts, queue) under one `lock`, and the rules: order, deliver, alerts, client left |
| `src/Order.java` | one order: `prepare()` waits, `cancel()` wakes the worker early |
| `src/Worker.java` | a worker thread: takes the oldest order from the queue and prepares it |
| `src/ClientThread.java` | one connection: reads lines, calls `Shop`, sends answers |
| `src/Log.java` | one log line: time, `[ip:port]`, text |
| `src/Client.java` | the client and the provider (same program; the provider sends `PROVIDER` first) |

## Run

```sh
lab2-simple/run.sh server 6000 2              # port 6000, 2 workers (default: one per CPU core)
lab2-simple/run.sh client 127.0.0.1 6000
lab2-simple/run.sh provider 127.0.0.1 6000
```

Without the script:

```sh
javac -d lab2-simple/out lab2-simple/src/*.java
java -cp lab2-simple/out Server 6000 2
java -cp lab2-simple/out Client 127.0.0.1 6000
java -cp lab2-simple/out Client 127.0.0.1 6000 provider
```

On a Mac, don't use port 5000: macOS uses it for AirPlay.

## Reading order

1. `Products.java`: products are just numbers.
2. `Order.java`: an order's states, and how a cancel stops a worker.
3. `Worker.java`: the consumer side of the queue.
4. `Shop.java`: the shared data, the one lock, and every rule of the shop.
5. `ClientThread.java`: how bytes become lines, and lines become calls to `Shop`.
6. `Server.java`: how everything is started.
7. `Client.java`: the other end of the connection.
