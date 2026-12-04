# Lab 2 (Python version) – Coffee Shop Server

The same program as `lab2-simple/` (Java), written in Python 3.14 with only the standard `socket` and `threading`
modules. The commands, answers and log lines are the same, so the Python and Java programs can talk to each other.
For example, the Java client works with the Python server; that is the "two programming languages" bonus.

| File | What it is |
|---|---|
| `server.py` | `main`: fills the stock, starts the workers, accepts connections (one `ClientThread` each) |
| `products.py` | the 3 products (just numbers 0, 1, 2), parsing `coffee 2 tea 1`, preparation time |
| `shop.py` | the shared data (stock, provider, alerts, queue) under one `lock`, and the rules: order, deliver, alerts, client left |
| `order.py` | one order: `prepare()` waits on a `Condition`, `cancel()` wakes the worker early |
| `worker.py` | a worker thread: takes the oldest order from the queue and prepares it |
| `client_thread.py` | one connection: cuts the received bytes into lines, calls `shop`, sends answers |
| `log.py` | one log line: time, `[ip:port]`, text |
| `client.py` | the client and the provider (same program; the provider sends `PROVIDER` first) |

## Run

Needs Python 3.14, installed with `uv python install 3.14`.

```sh
lab2-python/run.sh server 6000 2              # port 6000, 2 workers (default: one per CPU core)
lab2-python/run.sh client 127.0.0.1 6000
lab2-python/run.sh provider 127.0.0.1 6000
```

Without the script: `uv run --no-project --python 3.14 python lab2-python/server.py 6000 2`, and the same for `client.py`.
There is nothing to compile.

Mixing languages:

```sh
lab2-python/run.sh server 6000 2
lab2-simple/run.sh client 127.0.0.1 6000      # Java client, Python server
```

## Java → Python

| Java | Python |
|---|---|
| `synchronized (lock) { … }` | `with lock: …` (`lock = threading.Lock()`) |
| `synchronized` method + `wait()` / `notifyAll()` | `with self.condition:` + `condition.wait(t)` / `condition.notify_all()` |
| `LinkedBlockingQueue.take()` | `queue.Queue.get()` |
| `class Worker extends Thread`, `run()` | `class Worker(threading.Thread)`, `run()` |
| `ServerSocket(port, 50, 0.0.0.0)` + `accept()` | `socket()`, `bind(("0.0.0.0", port))`, `listen(50)`, `accept()` |
| `in.read()` byte by byte | `recv(4096)` into a buffer, cut at every `\n` |
| `IllegalArgumentException` | `ValueError` |
| `System.exit(0)` from the receiver thread | `os._exit(0)` |

The threads in this server mostly wait: in `accept()`, `recv()`, and the preparation wait. Python's GIL is released while
a thread waits, so a normal Python build serves many clients at once. The locks are still needed, because a thread
can be switched out between "check the stock" and "take it".

## Reading order

1. `products.py`
2. `log.py`
3. `order.py`
4. `worker.py`
5. `shop.py`
6. `client_thread.py`
7. `server.py`
8. `client.py`
