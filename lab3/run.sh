#!/bin/bash
# Builds the project, then starts one peer.
#   ./run.sh <name> <port> <passphrase> [interface]
set -e
here="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$here/out"
javac -Xlint:all -d "$here/out" $(find "$here/src" -name "*.java")
exec java -Dlogdir="$here/logs" -cp "$here/out" Main "$@"
