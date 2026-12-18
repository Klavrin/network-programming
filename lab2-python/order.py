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
        with self.condition:
            if self.state != "WAITING":
                return False  # cancelled while it was in the queue

            self.state = "PREPARING"
            end = time.monotonic() + self.seconds

            while self.state == "PREPARING":
                sec_left = end - time.monotonic()

                if sec_left <= 0:
                    self.state = "READY"
                    return True

                self.condition.wait(sec_left)

            return False  # cancelled

    # stop the wait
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
