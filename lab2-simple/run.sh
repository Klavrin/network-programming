#!/bin/bash
# Builds, then starts one role:
#   lab2-simple/run.sh server <port> [workers]
#   lab2-simple/run.sh client <host> <port>
#   lab2-simple/run.sh provider <host> <port>
set -e
here="$(cd "$(dirname "$0")" && pwd)"
javac -Xlint:all -d "$here/out" "$here"/src/*.java
case "$1" in
    server)   exec java -cp "$here/out" Server "${@:2}" ;;
    client)   exec java -cp "$here/out" Client "$2" "$3" ;;
    provider) exec java -cp "$here/out" Client "$2" "$3" provider ;;
    *)        echo "Usage: $0 server <port> [workers] | client <host> <port> | provider <host> <port>" ;;
esac
