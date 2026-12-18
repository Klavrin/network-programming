"""
Publishes every line the user types to one topic.
Usage: python publisher.py <broker-address> <topic> <name> <token>
   e.g. python publisher.py localhost:50051 grades teacher teacher-secret-1
"""
import sys

import grpc

import broker_pb2
import broker_pb2_grpc


def main():
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    address, topic, name, token = sys.argv[1:]
    stub = broker_pb2_grpc.BrokerStub(grpc.insecure_channel(address))
    print(f"Publishing to [{topic}] as {name}. Type lines, Ctrl-D to quit.")
    for line in sys.stdin:
        line = line.rstrip("\n")
        if not line:
            continue
        try:
            reply = stub.Publish(
                broker_pb2.PublishRequest(topic=topic, sender=name, body=line),
                metadata=[("authorization", f"Bearer {token}")],
                timeout=10,
            )
            print(f"  sent, id {reply.id}")
        except grpc.RpcError as e:
            print(f"  refused: {e.code().name} {e.details()}")


if __name__ == "__main__":
    main()
