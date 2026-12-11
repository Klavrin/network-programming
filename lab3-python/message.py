"""
One chat message = one datagram. UTF-8 text, fields separated by "|":
    LANCHAT1|TYPE|peerId|name|payload
The payload is the last field, so it may contain "|" itself.
"""

import re

MAX_TEXT = 500  # characters in one chat message
MAX_DATAGRAM = (
    3000  # bytes: 500 characters can be 2000 UTF-8 bytes, ~2750 once encrypted + Base64
)
TYPES = ("JOIN", "WELCOME", "TAKEN", "HEARTBEAT", "LEAVE", "GENERAL", "PRIVATE")


def valid_name(name):
    """
    True if the name is allowed: 1 to 20 letters, digits, "_" or "-". Also keeps "|" and control characters out.
        name  a peer name, e.g. "Ana"
    """
    return re.fullmatch(r"[A-Za-z0-9_-]{1,20}", name) is not None


def check_text(text):
    """
    Raises ValueError (with the reason) if the text is empty, longer than 500 characters or has control characters.
        text  a chat message, e.g. "hello everyone"
    """
    if text == "":
        raise ValueError("empty message")
    if len(text) > MAX_TEXT:
        raise ValueError(f"message too long (max {MAX_TEXT} characters)")
    if any(ord(c) < 0x20 or 0x7F <= ord(c) <= 0x9F for c in text):
        raise ValueError("message contains control characters")


def encode(type, peer_id, name, payload):
    """
    Builds the bytes of one datagram, e.g. b"LANCHAT1|GENERAL|3fa81c02|Ana|hello".
        type     one of TYPES, e.g. "GENERAL"
        peer_id  the sender's 8-hex-character id
        name     the sender's name
        payload  the text (GENERAL), the encrypted text (PRIVATE), or "" for the rest
    Raises ValueError if the datagram would be over 3000 bytes.
    """
    data = f"LANCHAT1|{type}|{peer_id}|{name}|{payload}".encode("utf-8")
    if len(data) > MAX_DATAGRAM:
        raise ValueError(
            f"message too long to send ({len(data)} bytes, limit {MAX_DATAGRAM})"
        )
    return data


def decode(data):
    """
    Reverses encode: splits a received datagram into its fields and checks every one.
        data  the raw bytes that arrived
    Returns (type, peer_id, name, payload). Raises ValueError (with the reason) for anything that is not a
    valid message; the reason ends up in the DROP line of the log.
    """
    if len(data) > MAX_DATAGRAM:
        raise ValueError(f"too long ({len(data)} bytes)")
    try:
        text = data.decode("utf-8")
    except UnicodeDecodeError:
        raise ValueError("not UTF-8 text")

    if not text.startswith("LANCHAT1|"):
        raise ValueError("not a chat message")

    fields = text.split("|", 4)
    if len(fields) != 5:
        raise ValueError("wrong number of fields")
    _, type, peer_id, name, payload = fields

    if type not in TYPES:
        raise ValueError("unknown type")

    if re.fullmatch(r"[0-9a-f]{8}", peer_id) is None:
        raise ValueError("bad peer id")

    if not valid_name(name):
        raise ValueError("bad name")

    if type == "GENERAL":
        check_text(payload)

    return type, peer_id, name, payload
