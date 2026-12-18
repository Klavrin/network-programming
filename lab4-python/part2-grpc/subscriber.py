"""
Shows each message of one topic as it arrives.
Usage: python subscriber.py <broker-address> <topic>
   e.g. python subscriber.py localhost:50051 grades
"""
import sys

import grpc

import broker_pb2
import broker_pb2_grpc


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    address, topic = sys.argv[1:]
    stub = broker_pb2_grpc.BrokerStub(grpc.insecure_channel(address))
    print(f"Subscribed to [{topic}].", flush=True)
    try:
        for m in stub.Subscribe(broker_pb2.SubscribeRequest(topic=topic)):  # the stream stays open
            print(f"[{m.topic}] {m.sender}: {m.body}", flush=True)
    except grpc.RpcError as e:
        print(f"Stream ended: {e.code().name} {e.details()}")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
