#!/bin/bash
# Builds the project, then starts one role.
#   ./run.sh server 5000 [workers]
#   ./run.sh client <host> <port>
#   ./run.sh provider <host> <port>
set -e
here="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$here/out"
javac -Xlint:all -d "$here/out" $(find "$here/src" -name "*.java")
exec java -cp "$here/out" Main "$@"
