#!/bin/bash
# Runs one program of lab 4 with Python 3.14 (through uv).
#   lab4-python/run.sh http broker|publisher|subscriber [args...]
#   lab4-python/run.sh grpc broker|publisher|subscriber [args...]
# The gRPC part first generates broker_pb2.py and broker_pb2_grpc.py from broker.proto.
here="$(cd "$(dirname "$0")" && pwd)"
part="$1"; program="$2"; shift 2
case "$part" in
  http)
    exec uv run --no-project --python 3.14 python -u "$here/part1-http/$program.py" "$@" ;;
  grpc)
    uv="uv run --no-project --python 3.14 --with grpcio --with grpcio-tools"
    dir="$here/part2-grpc"
    if [ ! -f "$dir/broker_pb2_grpc.py" ] || [ "$dir/broker.proto" -nt "$dir/broker_pb2_grpc.py" ]; then
      (cd "$dir" && $uv python -m grpc_tools.protoc -I. --python_out=. --grpc_python_out=. broker.proto) || exit 1
    fi
    exec $uv python -u "$dir/$program.py" "$@" ;;
  *)
    echo "usage: $0 http|grpc broker|publisher|subscriber [args...]"; exit 1 ;;
esac
