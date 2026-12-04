"""
A worker thread: takes the oldest order from the queue, prepares it, tells the client it is READY.
The server starts one worker per CPU core.
"""

import threading

import log
import shop


class Worker(threading.Thread):
    def __init__(self, number):
        super().__init__(daemon=True)  # daemon: does not keep the program alive on its own
        self.number = number

    def run(self):
        while True:
            order = shop.order_queue.get()  # waits until there is an order (oldest first)
            who = order.client.endpoint
            log.log(who, f"worker {self.number} starts order {order.id} ({order.seconds}s)")
            if order.prepare():
                order.client.send(f"READY {order.id}")
                log.log(who, f"order {order.id} ready (worker {self.number})")
            else:
                log.log(who, f"worker {self.number} stops order {order.id} (cancelled)")
