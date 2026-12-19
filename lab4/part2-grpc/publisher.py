"""
Publishes every line the user types to one topic.
"""

import sys

import broker_pb2
import broker_pb2_grpc
import grpc


def main():
    if len(sys.argv) != 5:
        sys.exit(__doc__)

    address, topic, name, token = sys.argv[1:]
    stub = broker_pb2_grpc.BrokerStub(grpc.insecure_channel(address))
    print(f"Publishing to [{topic}] as {name}.")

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
            print(f" sent, id {reply.id}")
        except grpc.RpcError as e:
            print(f" refused: {e.code().name} {e.details()}")


if __name__ == "__main__":
    main()
