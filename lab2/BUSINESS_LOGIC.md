# Business logic of the coffee shop

## Products
| product | preparation time |
|---|---|
| coffee | 4 s |
| tea | 3 s |
| croissant | 2 s |

At start the stock of each product is a random number from 10 to 50 (`Stock` constructor).

## Orders
An order is a list of products with quantities, e.g. `coffee 1 tea 1 croissant 2`.
Preparation time = sum over all products of (quantity x time) = 4 + 3 + 2*2 = **11 s**. It is simulated by
waiting (`Order.prepare()`).

* Quantity must be a whole number from 1 to 1000, product must exist, otherwise `ERROR`.
* If any product is more than in stock the whole order is **refused**: `REFUSED croissant: only 3 left`.
* Otherwise the products are taken **immediately** from stock (so nobody else can get them), the client gets
  `ACCEPTED <number> <seconds>` at once, and `READY <number>` later when the preparation is over.

## Queue and workers
`Kitchen` has a FIFO queue (`LinkedBlockingQueue`) and N worker threads, N = number of CPU cores
(`Runtime.availableProcessors()`, or the 2nd server argument). A worker takes the oldest order, prepares it
completely, then takes the next. If all workers are busy, new orders wait in the queue in arrival order.

## Provider and alerts
* A program becomes the provider by sending `PROVIDER`. Only one provider at a time.
* Only the provider may `DELIVER`; the products are added to stock immediately. Anybody else gets `ERROR`.
* After an order, if a product has **less than 5** left, the provider gets `ALERT <product> <left>` immediately.
* If no provider is connected the alert is remembered (`pendingAlerts`) and sent when a provider connects.
  Alerts that are no longer true (stock was refilled meanwhile) are skipped.
* If the provider disconnects the shop simply continues.

## Cancellation (client disappears)
When the connection ends (read returns -1, an `IOException`, or keep-alive fails) `ClientSession` calls
`shop.customerLeft(customer)`:
1. every order of that customer is cancelled: `Order.cancel()` sets the state to CANCELLED and calls `notifyAll()`;
2. an order still in the queue is skipped when its turn comes (`prepare()` returns false at once);
3. an order being prepared: the worker is waiting in `wait(timeout)` on the order, `notifyAll()` wakes it and it
   stops immediately;
4. `cancel()` returns true **only the first time and only if the order was not READY**, and only then the products
   are added back to stock. So products return exactly once, and a finished order is never taken back.

## Life of an order
```
client            ClientSession thread           CoffeeShop / Stock / Kitchen          worker thread
  | ORDER coffee 1 tea 1 |                                |                                  |
  |--------------------->| Items.parse                    |                                  |
  |                      |------------------------------->| stock.tryTake (check+take, one lock)
  |                      |                                | new Order, kitchen.submit        |
  |<--- ACCEPTED 7 7s ---|<-------------------------------|  (log: accepted)                 |
  |                      |                                |                  queue.take()  <-|
  |                      |                                |        order.prepare(): wait 7 s |
  |<------------------------------------ READY 7 ---------------------- send (synchronized) |
```
Refused: `tryTake` returns the shortage text, no order is created. Cancelled: see above.

## Protocol (text lines ending with `\n`, max 256 bytes per line)
| client -> server | server -> client |
|---|---|
| `MENU` | `MENU coffee(4s)=23 tea(3s)=12 croissant(2s)=40` |
| `ORDER coffee 1 tea 1` | `ACCEPTED 7 7s`, later `READY 7`; or `REFUSED croissant: only 3 left` |
| `PROVIDER` | `OK you are the provider` (or `ERROR a provider is already connected`) |
| `DELIVER coffee 20 tea 10` | `DELIVERED coffee x20, tea x10` (non-provider: `ERROR only the provider can deliver`) |
| anything else | `ERROR <reason>` |
| (server starts it) | `ALERT croissant 4` to the provider |

Every `ERROR` case: unknown command, missing/extra parameters, unknown product, bad quantity, line longer
than 256 bytes, random binary data. The server never closes the connection because of bad input.

## Shared data and how it is protected
| shared data | used by | protection |
|---|---|---|
| `Stock.counts` | all session threads, workers (cancel), provider | every `Stock` method is `synchronized`; `tryTake` checks and takes in one call |
| `Order.state` | session thread (cancel), worker (prepare) | `synchronized` methods on the order, worker uses `wait/notifyAll` on it |
| kitchen queue | all sessions (add), workers (take) | `LinkedBlockingQueue` (thread safe, FIFO) |
| `CoffeeShop.orders` (open orders list) | sessions | `synchronized (orders)` |
| `provider`, `pendingAlerts` | sessions, alert code | `synchronized (providerLock)`; sending to the provider happens outside the lock |
| socket output of one connection | session thread (replies), workers (READY), shop (ALERT) | `Connection.send` is `synchronized`, one `write` per message |
| order numbers | sessions | `AtomicInteger` |

Lock rule: no code holds two locks at the same time, and no lock is held while writing to a socket
(except the per-connection one inside `send`), so there are no deadlocks and one slow client cannot block
the shop. Known limit: a client that stays connected but never reads can, once the OS buffers are full,
block the thread that writes to it (only that thread; other clients are unaffected unless it is a worker).

## Where is it in the code? (defense questions)
| question | answer in the code |
|---|---|
| How are received bytes cut into messages? One message in two pieces, or two in one? | `net/Connection.readLine()`: reads byte by byte and only stops at `\n`; bytes after it stay in the stream for the next call. Does not depend on how TCP splits the data. |
| What if a line is too long? | `readLine()` keeps only 256 bytes, discards the rest up to `\n`, throws `LineTooLongException`; `ClientSession` replies `ERROR`. |
| Two clients, last croissant? | `Stock.tryTake` is `synchronized`: check and take are one step. |
| Two threads write to one socket? | `Connection.send` is `synchronized`. |
| How is a vanished client detected? | `readLine()` returns null (closed) or throws `IOException` (reset/keep-alive); `ClientSession.run` then calls `shop.customerLeft`. `setKeepAlive(true)` in `Connection`. |
| How is the order being prepared stopped? | `Order.prepare()` waits with `wait(timeout)`, `Order.cancel()` calls `notifyAll()`. |
| Why are products returned only once? | `Order.cancel()` returns true only the first time. |
| Why does the shop not depend on sockets? | `shop` only knows the `Customer` and `EventLog` interfaces; `ClientSession` implements `Customer`. |
| Where is the provider alert? | `CoffeeShop.alertIfLow` / `alert` / `sendPendingAlerts`. |
| How is invalid input handled? | `ClientSession.handleLine` catches `IllegalArgumentException` (and any `RuntimeException`) and answers `ERROR`. |
| What if one session crashes? | `TcpServer.serve` catches everything per connection; other threads continue. |
| Two computers? | `TcpServer` binds `0.0.0.0`; `ServerApp.printLanAddresses` prints the IPv4 addresses. |
