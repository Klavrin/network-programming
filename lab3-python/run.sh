#!/bin/bash
# Starts one peer with Python 3.14 (installed with uv); AES-GCM comes from the cryptography package.
#   lab3-python/run.sh <name> <port> <passphrase> [interface]
here="$(cd "$(dirname "$0")" && pwd)"
LOGDIR="$here/logs" exec uv run --no-project --python 3.14 --with cryptography python -u "$here/main.py" "$@"
