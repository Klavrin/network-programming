import os
import queue
import random
import threading

import log
import products
from order import Order

LOW_STOCK = 5
STOCK_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "stock.txt")

lock = threading.Lock()  # protects the 4 variables below
stock = [0, 0, 0]
pending_alert = [False, False, False]  # remember the alerts for the provider
last_order_id = 0
provider = None  # ClientThread that is provider

order_queue = queue.Queue()  # orders waiting for a worker (FIFO)


def fill_stock():
    # reuse the saved stock if the file is good, otherwise start with random amounts
    saved = load_stock()

    if saved is not None:
        stock[:] = saved
    else:
        for i in range(3):
            stock[i] = random.randint(10, 50)
        log.log("server", "no usable stock.txt, starting with random stock")
        save_stock()


def load_stock():
    try:
        with open(STOCK_FILE) as f:
            numbers = [int(n) for n in f.read().split()]
    except (OSError, ValueError):
        return None

    if len(numbers) != 3 or min(numbers) < 0:
        return None
    return numbers


def save_stock():
    temp = STOCK_FILE + ".tmp"
    with open(temp, "w") as f:
        f.write(" ".join(str(n) for n in stock))
    os.replace(temp, STOCK_FILE)


def menu():
    with lock:
        return f"coffee(4s)={stock[0]} tea(3s)={stock[1]} croissant(2s)={stock[2]}"


# ------------------------------------------------------------------ ORDER


def order(client, items):
    global last_order_id
    missing = []

    with lock:
        # check the stock
        for i in range(3):
            if items[i] > stock[i]:
                missing.append(f"{products.NAMES[i]}: only {stock[i]} left")

        if not missing:
            for i in range(3):
                stock[i] -= items[i]
            save_stock()
            last_order_id += 1

            order_id = last_order_id

    if missing:
        reason = ", ".join(missing)
        log.log(client.endpoint, f"order refused ({products.text(items)}): {reason}")
        return "REFUSED " + reason

    new_order = Order(order_id, client, items)

    # remove old orders
    client.orders = [o for o in client.orders if not o.is_finished()]
    # remembered, so it can be cancelled if the client leaves
    client.orders.append(new_order)

    order_queue.put(new_order)  # a free worker will take it
    log.log(
        client.endpoint,
        f"order {order_id} accepted ({products.text(items)}), prep "
        f"{new_order.seconds}s, orders waiting: {order_queue.qsize()}",
    )
    alert_if_low(items)
    return f"ACCEPTED {order_id} {new_order.seconds}s"  # answered at once; READY comes later


def alert_if_low(items):
    for i in range(3):
        # ignore products that haven't been ordered
        if items[i] == 0:
            continue

        with lock:
            left = stock[i]
            if left >= LOW_STOCK:
                continue

            # find out who the provider is
            target = provider
            if target is None:
                pending_alert[i] = True  # sent when a provider connects

        name = products.NAMES[i]

        if target is None:
            log.log("server", f"low stock of {name}, no provider connected: alert kept")
        else:
            target.send(f"ALERT {name} {left}")  # outside the lock: sending can be slow
            log.log(target.endpoint, f"alert sent: {name} {left}")


# ------------------------------------------------------------------ PROVIDER and DELIVER


def become_provider(client):
    global provider
    alerts = []

    with lock:
        if provider is not None and provider is not client:
            raise ValueError("a provider is already connected")

        # the client becomes the provider
        provider = client

        for i in range(3):
            if (
                pending_alert[i] and stock[i] < LOW_STOCK
            ):  # only alerts that are still true
                alerts.append(f"{products.NAMES[i]} {stock[i]}")
            pending_alert[i] = False

    client.send("OK you are the provider")
    log.log(client.endpoint, "became the provider")

    for alert in alerts:
        client.send("ALERT " + alert)
        log.log(client.endpoint, "alert sent: " + alert)


def deliver(client, items):
    with lock:
        if provider is not client:
            raise ValueError("only the provider can deliver")
        for i in range(3):
            stock[i] += items[i]
        save_stock()

    log.log(client.endpoint, f"delivery ({products.text(items)})")
    return "DELIVERED " + products.text(items)


# ------------------------------------------------------------------ CANCEL


def cancel_order(client, order_id):
    for o in client.orders:
        if o.id == order_id and o.cancel():
            with lock:
                for i in range(3):
                    stock[i] += o.items[i]
                save_stock()
            log.log(
                client.endpoint,
                f"order {o.id} cancelled by client, products back in stock ({products.text(o.items)})",
            )
            return f"CANCELLED {o.id}"
    raise ValueError(
        f"order {order_id} cannot be cancelled (ready, already cancelled, or not yours)"
    )


# ------------------------------------------------------------------ a client is gone


def client_left(client):
    global provider
    was_provider = False

    with lock:
        if provider is client:
            provider = None
            was_provider = True

    if was_provider:
        log.log(client.endpoint, "provider left, the shop continues")

    for o in client.orders:
        if o.cancel():  # True only once, so the products go back only once
            with lock:
                for i in range(3):
                    stock[i] += o.items[i]
                save_stock()
            log.log(
                client.endpoint,
                f"order {o.id} cancelled, products back in stock ({products.text(o.items)})",
            )
