"""The server's log: one line per event, with the time and who it is about (ip:port)."""

import threading
from datetime import datetime

_lock = threading.Lock()  # several threads log at the same time: one whole line at a time


def log(who, text):
    time = datetime.now().strftime("%H:%M:%S.%f")[:-3]  # 14:02:58.812
    with _lock:
        print(f"{time} [{who}] {text}", flush=True)
