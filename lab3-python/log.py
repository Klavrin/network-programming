"""
The log file of one peer: one line per datagram.
    HH:MM:SS.mmm SENT|RECV|DROP ip:port TYPE-or-reason SIZEB
"""
import datetime
import os
import threading

log_file = None
lock = threading.Lock()  # several threads write


def endpoint_text(endpoint):
    """
    Turns an address into text for the screen and the log.
        endpoint  a tuple (ip, port), e.g. ("192.168.1.4", 52360) -> "192.168.1.4:52360"; None -> "?"
    """
    return "?" if endpoint is None else endpoint[0] + ":" + str(endpoint[1])


def open_log(name, port):
    """
    Opens this peer's log file. The folder comes from $LOGDIR (run.sh sets it);
    new lines are appended to <logdir>/<name>.log.
        name  our name, e.g. "Ana" -> logs/Ana.log
        port  the chat port, written in the "# start" line
    """
    global log_file
    log_dir = os.environ.get("LOGDIR", "logs")
    os.makedirs(log_dir, exist_ok=True)
    log_file = open(os.path.join(log_dir, name + ".log"), "a")
    log_file.write(f"# start {name} port {port}\n")  # marks the start of a run


def write(what, endpoint, detail, size):
    """
    Writes one line for one datagram, e.g. "15:17:35.418 RECV 172.20.10.2:56984 PRIVATE 90B".
        what      "SENT", "RECV" or "DROP"
        endpoint  (ip, port) of the other side: where it went, or where it came from
        detail    the message type (e.g. "GENERAL"), or for DROP the reason it was dropped
        size      the datagram's length in bytes
    """
    with lock:
        now = datetime.datetime.now().strftime("%H:%M:%S.%f")[:-3]
        log_file.write(f"{now} {what} {endpoint_text(endpoint)} {detail} {size}B\n")
        log_file.flush()  # every line, so the file is complete even if the program is killed
