"""
The shop's shared data and rules: stock, orders, the provider, deliveries and alerts.

Several threads use this data at the same time, so it is protected by ONE lock: "lock".
The queue is the exception: queue.Queue is thread-safe by itself.
"""

import queue
import random
import threading

import log
import products
from order import Order

LOW_STOCK = 5  # below this, the provider gets an ALERT

lock = threading.Lock()  # protects the 4 variables below
stock = [0, 0, 0]  # how many of each product we have
last_order_id = 0
provider = None  # the ClientThread that said PROVIDER
pending_alert = [False, False, False]  # alerts kept while no provider is connected

order_queue = queue.Queue()  # orders waiting for a worker (FIFO)


def fill_stock():
    """At start: a random amount from 10 to 50 of each product."""
    for i in range(3):
        stock[i] = random.randint(10, 50)


def menu():
    """ "coffee(4s)=28 tea(3s)=22 croissant(2s)=16" """
    with lock:
        return f"coffee(4s)={stock[0]} tea(3s)={stock[1]} croissant(2s)={stock[2]}"


# ------------------------------------------------------------------ ORDER


def order(client, items):
    """Takes the products at once and queues the order, or refuses it. Returns the answer for the client."""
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
    """After an order: tell the provider about every ordered product that is now below LOW_STOCK."""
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
    """Makes this client the provider and sends it the alerts it missed."""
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
    """Only the provider may add products to the stock. Returns the answer for the client."""
    with lock:
        if provider is not client:
            raise ValueError("only the provider can deliver")
        for i in range(3):
            stock[i] += items[i]

    log.log(client.endpoint, f"delivery ({products.text(items)})")
    return "DELIVERED " + products.text(items)


# ------------------------------------------------------------------ a client is gone


def client_left(client):
    """Forgets the provider role and cancels all the client's orders: their products go back to the stock."""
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
            log.log(
                client.endpoint,
                f"order {o.id} cancelled, products back in stock ({products.text(o.items)})",
            )
