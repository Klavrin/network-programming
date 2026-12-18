# Lab 4 – A message broker (Python)

Publishers send messages to a topic. The broker gives each one an id (1, 2, 3… for each topic) and a time, saves it to disk and puts it in a queue. Then a background thread delivers it to every subscriber of that topic.

| File | What it is |
|---|---|
| `core.py` | Code both brokers share: topics, disk storage (`data/<topic>.json`, atomic writes), tokens, the queue and delivery thread, and the log (`broker.log`) |
| `tokens.json` | Publisher tokens: `token -> {name, topics it may publish to}` |
| `part1-http/` | Part 1: broker on `http.server`, publisher and subscriber on `urllib` |
| `part2-grpc/` | Part 2: `broker.proto`, broker, publisher and subscriber on gRPC |

Requirements: [uv](https://docs.astral.sh/uv/). `run.sh` uses it to get Python 3.14, plus `grpcio`/`grpcio-tools` for Part 2. Before the gRPC programs run, `run.sh` generates `broker_pb2*.py` from `broker.proto`.

## Part 1 – HTTP

```
./run.sh http broker 8080
./run.sh http subscriber http://localhost:8080 grades
./run.sh http publisher  http://localhost:8080 grades teacher teacher-secret-1
```

| Request | Answer |
|---|---|
| `POST /topics/{topic}/messages` body `{"sender","body"}`, header `Authorization: Bearer <token>` | `202` + the message; `400` bad JSON or topic name; `401` + `WWW-Authenticate: Bearer` if the token is missing or unknown; `403` if the token may not publish to that topic |
| `GET /topics/{topic}/stream` | `200`; the answer stays open and sends one JSON message per line (an empty line every 15 s keeps it alive) |
| `GET /topics` | `200` `{"grades": 17, "news": 9}` |

```
curl -i -X POST -H "Authorization: Bearer teacher-secret-1" -d '{"sender":"teacher","body":"hi"}' localhost:8080/topics/grades/messages
curl -N localhost:8080/topics/grades/stream
curl localhost:8080/topics
```

## Part 2 – gRPC

```
./run.sh grpc broker 50051
./run.sh grpc subscriber localhost:50051 grades
./run.sh grpc publisher  localhost:50051 grades teacher teacher-secret-1
```

The publisher sends its token in the `authorization: Bearer <token>` metadata. A missing or unknown token is rejected with `UNAUTHENTICATED`. A topic the token may not publish to is rejected with `PERMISSION_DENIED`.

## Notes
- For a demo on two computers, give the other computer the broker's LAN address (`http://192.168.x.y:8080` or `192.168.x.y:50051`).
- A message's `sender` is the name that goes with its token. A publisher can't sign messages as someone else.
- To start from zero, delete `data/` (all messages) and `broker.log`.
