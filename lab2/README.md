# Lab 2 - Coffee Shop Server

A TCP coffee shop written in plain Java (only `ServerSocket` and `Socket`, no HTTP/RPC/messaging libraries).
One program, three roles: **server**, **client**, **provider** (client and provider are the same console program).

## Build and run

Needs a JDK (tested with 25). No build tool.

```sh
javac -Xlint:all -d lab2/out $(find lab2/src -name "*.java")

java -cp lab2/out Main server 5000          # workers = number of CPU cores
java -cp lab2/out Main server 5000 2        # force 2 workers (good for demos)
java -cp lab2/out Main client localhost 5000
java -cp lab2/out Main provider localhost 5000
```

Or let the script build and run in one step: `lab2/run.sh server 5000`, `lab2/run.sh client localhost 5000`.

Commands typed in client/provider (not case sensitive):

```
MENU
ORDER coffee 2 tea 1 croissant 3
PROVIDER                      (only the provider program sends this, automatically)
DELIVER coffee 20 tea 10      (provider only)
```
Ctrl-D ends the program. Every server message is printed as soon as it arrives, even while you type.

## Two computers on the same network (bonus)

1. On computer A start the server: `lab2/run.sh server 5000`. It listens on `0.0.0.0` and prints its
   LAN addresses at start, for example `192.168.1.20:5000 (en0)`.
2. On macOS the first time you may get a firewall popup "Do you want the application java to accept incoming
   network connections?" - click **Allow**. (Or: System Settings > Network > Firewall.)
3. On computer B (same Wi-Fi/LAN): `lab2/run.sh client 192.168.1.20 5000` (use the address printed by the server).
   The provider can run on a third machine the same way.
4. If it does not connect: check both are on the same network, the firewall allows java, and the port is
   free. `lsof -iTCP:5000 -sTCP:LISTEN` on computer A should show `*:5000`.

## Demo: more clients than workers

```sh
lab2/run.sh server 5000 2           # terminal 1: 2 workers
lab2/run.sh client localhost 5000   # terminals 2, 3, 4
```
In each client type `ORDER coffee 2 tea 1` (takes 11 s). Clients 1 and 2 are served at once, client 3 gets
`ACCEPTED` immediately but `READY` only when a worker is free (the server log shows the order starting later).
Close a client with Ctrl-C while its order is being prepared: the log shows the order cancelled and `MENU` in
another client shows the products back in stock.

Quick tests without the console program work too, e.g. `printf 'MENU\nFOO\n' | nc localhost 5000`.

## Folder map

```
src/Main.java            command line only
src/client/              ConsoleClient (receiver thread + keyboard loop)
src/server/              ServerApp (wiring), ClientSession (protocol), Log
src/net/                 Connection (line cutting, synchronized send), TcpServer, ConnectionHandler
src/shop/                business logic: Product, Items, Stock, Order, Kitchen, CoffeeShop, Customer, EventLog
```
`shop` never imports `java.net` or the `net`/`server` packages. See `BUSINESS_LOGIC.md` for the rules and
how each control question maps to the code.

See `CODE.md` for how the code is organised: packages, classes, threads and how a call travels through them.
