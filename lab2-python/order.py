"""
One order. A worker "prepares" it by waiting; cancel() can stop that wait at once.

State: WAITING -> PREPARING -> READY, or CANCELLED (when its client disappears).
The worker and the client's thread both use the order, so everything happens under its Condition
(a lock that a thread can also wait on, like synchronized + wait/notifyAll in Java).
"""

import threading
import time

import products


class Order:
    def __init__(self, order_id, client, items):
        self.id = order_id
        self.client = client
        self.items = items
        self.seconds = products.prep_seconds(items)  # preparation time
        self.state = "WAITING"
        self.condition = threading.Condition()

    def prepare(self):
        """Called by a worker. Returns True when the order is READY, False if it was cancelled."""
        with self.condition:
            if self.state != "WAITING":
                return False  # cancelled while it was in the queue

            self.state = "PREPARING"
            end = time.monotonic() + self.seconds

            while self.state == "PREPARING":
                left = end - time.monotonic()
                if left <= 0:
                    self.state = "READY"
                    return True
                self.condition.wait(
                    left
                )  # cancel() wakes us up early with notify_all()

            return False  # the state became CANCELLED

    def cancel(self):
        """Returns True only the first time, and only if the order was not READY yet."""
        with self.condition:
            if self.state in ("READY", "CANCELLED"):
                return False

            self.state = "CANCELLED"
            self.condition.notify_all()  # wake up the worker waiting in prepare()

            return True

    def is_finished(self):
        with self.condition:
            return self.state in ("READY", "CANCELLED")
