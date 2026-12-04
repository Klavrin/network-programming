#!/bin/bash
# Starts one role with Python 3.14 (installed with uv):
#   lab2-python/run.sh server <port> [workers]
#   lab2-python/run.sh client <host> <port>
#   lab2-python/run.sh provider <host> <port>
here="$(cd "$(dirname "$0")" && pwd)"
python="uv run --no-project --python 3.14 python -u"   # -u: print at once, no output buffering
case "$1" in
    server)   exec $python "$here/server.py" "${@:2}" ;;
    client)   exec $python "$here/client.py" "$2" "$3" ;;
    provider) exec $python "$here/client.py" "$2" "$3" provider ;;
    *)        echo "Usage: $0 server <port> [workers] | client <host> <port> | provider <host> <port>" ;;
esac
