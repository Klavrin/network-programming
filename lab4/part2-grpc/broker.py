"""
python3.18 broker.py [port]
"""

import datetime
import os
import queue
import sys
from concurrent import futures
from operator import truediv

import grpc

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
import broker_pb2
import broker_pb2_grpc

import core

MAX_WORKERS = 100


def to_proto(m):
    # create message from .proto
    msg = broker_pb2.Message(
        id=m["id"], topic=m["topic"], sender=m["sender"], body=m["body"]
    )
    msg.time.FromDatetime(datetime.datetime.fromisoformat(m["time"]))
    return msg


class Broker(broker_pb2_grpc.BrokerServicer):
    def ListTopics(self, request, context):
        core.log(context.peer(), None, None, "ListTopics -> OK")
        return broker_pb2.ListTopicsReply(sizes=core.topic_sizes())

    # context -> obj for each call
    def Publish(self, request, context):
        client, topic = context.peer(), request.topic
        if not core.TOPIC_NAME.fullmatch(topic):
            core.log(client, topic, None, "Publish -> INVALID_ARGUMENT bad topic name")
            context.abort(grpc.StatusCode.INVALID_ARGUMENT, "bad topic name")
        status, name = core.check_token(
            dict(context.invocation_metadata()).get("authorization"), topic
        )
        if status == "unauthenticated":
            core.log(client, topic, None, "Publish -> UNAUTHENTICATED ")
            context.abort(grpc.StatusCode.UNAUTHENTICATED, "missing or unknown token")

        if status == "forbidden":
            core.log(client, topic, None, f"Publish by {name} -> PERMISSION_DENIED")
            context.abort(
                grpc.StatusCode.PERMISSION_DENIED, f"{name} may not publish to {topic}"
            )

        # the sender owns the token
        message = core.publish(topic, name, request.body)
        core.log(client, topic, message["id"], f"Publish by {name} -> OK")
        return broker_pb2.PublishReply(id=message["id"])

    def Subscribe(self, request, context):
        client, topic = context.peer(), request.topic
        if not core.TOPIC_NAME.fullmatch(topic):
            core.log(
                client, topic, None, "Subscribe -> INVALID_ARGUMENT bad topic name"
            )
            context.abort(grpc.StatusCode.INVALID_ARGUMENT, "bad topic name")

        q = core.subscribe(topic)
        core.log(client, topic, None, "Subscribe -> OK")

        try:
            while context.is_active():
                try:
                    message = q.get(timeout=1)
                except queue.Empty:
                    continue
                yield to_proto(message)
                core.log(client, topic, message["id"], "deliver -> ok")
        finally:
            core.unsubscribe(topic, q)
            core.log(client, topic, None, "unsubscribed")


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 50051
    core.start()
    # create the server and the thread pool
    server = grpc.server(futures.ThreadPoolExecutor(max_workers=MAX_WORKERS))
    broker_pb2_grpc.add_BrokerServicer_to_server(Broker(), server)
    server.add_insecure_port(f"0.0.0.0:{port}")
    server.start()
    print(f"gRPC broker on port {port}, topics: {core.topic_sizes()}", flush=True)

    try:
        server.wait_for_termination()
    except KeyboardInterrupt:
        server.stop(0)


if __name__ == "__main__":
    main()
