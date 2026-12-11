"""
Encryption of private messages with AES-256-GCM.
payload = Base64( nonce (12 bytes) + ciphertext + tag (16 bytes) )
"PRIVATE|<sender name>" is protected as associated data: a changed sender name makes decryption fail.
"""
import base64
import hashlib
import os

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

# all peers must get the same key from the same passphrase, so the salt is fixed
SALT = b"lab3-lanchat-fixed-salt"


def derive_key(passphrase):
    """
    Turns the passphrase into the 32-byte AES key. Same passphrase on every peer = same key.
        passphrase  the 3rd command-line argument, e.g. "secret"
    PBKDF2 makes every passphrase guess slow and turns any passphrase into a key of exactly the right length.
    """
    return hashlib.pbkdf2_hmac("sha256", passphrase.encode("utf-8"), SALT, 200_000, 32)


def encrypt(key, text, sender):
    """
    Encrypts a private message. Returns the Base64 text that goes in the payload field.
        key     the 32-byte key from derive_key
        text    the message, e.g. "see you"
        sender  our name; it is protected (not hidden), so the receiver can trust who sent it
    """
    nonce = os.urandom(12)  # a new nonce for every message: never reuse one with the same key
    sealed = AESGCM(key).encrypt(nonce, text.encode("utf-8"), f"PRIVATE|{sender}".encode("utf-8"))
    return base64.b64encode(nonce + sealed).decode("ascii")


def decrypt(key, payload, sender):
    """
    Reverses encrypt. Returns the text, or None if the key is wrong (another passphrase) or anything was changed.
        key      the 32-byte key from derive_key
        payload  the Base64 text from the datagram's payload field
        sender   the name field of the datagram; must be the same name that encrypt got
    """
    try:
        data = base64.b64decode(payload, validate=True)
        if len(data) < 12 + 16:
            return None
        plain = AESGCM(key).decrypt(data[:12], data[12:], f"PRIVATE|{sender}".encode("utf-8"))
        return plain.decode("utf-8")
    except Exception:
        return None
