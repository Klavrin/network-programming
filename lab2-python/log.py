import threading
from datetime import datetime

# cream un lock ca toate thread-urile sa-l imparteasca
_lock = threading.Lock()


def log(who, text):
    time = datetime.now().strftime("%H:%M:%S.%f")[:-3]
    # mutex
    with _lock:
        print(f"{time} [{who}] {text}", flush=True)
