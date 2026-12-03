# Jitter — make your localhost feel like a bad network

[![build](https://github.com/<your-username>/jitter/actions/workflows/build.yml/badge.svg)](https://github.com/<your-username>/jitter/actions/workflows/build.yml)
![Java 21](https://img.shields.io/badge/Java-21-blue)
![License: MIT](https://img.shields.io/badge/license-MIT-green)

A TCP chaos proxy in pure Java: inject latency, bandwidth limits, packet slicing, timeouts and resets into any
connection.

> Demo GIF: record it with the steps in GUIDE section 9.3 and save it as `docs/demo.gif`, then replace this line
> with `![demo](docs/demo.gif)`.

## Why

Localhost has close to 0 ms latency and connections that never drop, so timeout, retry and partial-read bugs stay
hidden until production. Jitter sits between your app and the server it talks to and reproduces slow, throttled,
fragmented or broken connections on demand. It works with any TCP application (HTTP, databases, Redis, your own
protocol) because it only sees bytes.

## Quick start

Requires Java 21 or newer. Build the JAR with `mvn clean verify` (or download it from the release page).

```text
# 1. start any server, for example
python -m http.server 8000

# 2. put Jitter in front of it
java -jar target/jitter.jar start --proxy web,9000,localhost:8000

# 3. make it slow, then watch http://localhost:9000 crawl
java -jar target/jitter.jar ctl toxic add web slow latency downstream latency=1500
```

Expected output of step 2:

```text
12:01:07.114 INFO  [main] control server listening on 127.0.0.1:9474
12:01:07.120 INFO  [main] proxy web listening on 127.0.0.1:9000 -> localhost:8000
12:01:07.121 INFO  [main] ready. Control with: java -jar jitter.jar ctl HELP. Press Ctrl-C to stop.
```

Step 3 prints `OK toxic slow added to web`. `java -jar target/jitter.jar ctl reset` removes every toxic again.

## Toxics

Every toxic has a **direction** (`upstream` = client to server, `downstream` = server to client) and a
**toxicity**: the probability from 0.0 to 1.0 (default 1.0) that a given connection is affected. The roll happens
once per connection.

| Toxic | What it simulates | Attributes | Example |
| --- | --- | --- | --- |
| `latency` | A slow or distant network | `latency` (ms, required), `jitter` (ms, default 0) | `ctl toxic add web slow latency downstream latency=1000 jitter=100` |
| `bandwidth` | A congested or 2G-like link | `rate` (KB/s, required, 1 KB = 1024 B) | `ctl toxic add web thin bandwidth downstream rate=64` |
| `slicer` | Data arriving in many tiny TCP pieces | `average_size` (64), `size_variation` (32), `delay` (µs, 0) | `ctl toxic add web frag slicer downstream average_size=10 size_variation=5` |
| `timeout` | A peer that silently stops responding | `timeout` (ms, 0 = never close) | `ctl toxic add web hang timeout upstream timeout=3000` |
| `reset_peer` | A crashed peer: abrupt TCP RST | `timeout` (ms, 0 = on first data) | `ctl toxic add web crash reset_peer upstream` |

Toxics can be added and removed while connections are open. The change applies from the next chunk of data.

## Control protocol

Jitter is controlled over its own line-based text protocol on TCP `127.0.0.1:9474`. `jitter ctl` is a thin
client for it, and `nc` or `telnet` work too.

```text
client:  PING\n
server:  OK PONG\r\n
         END\r\n
```

- One command per `\n`-terminated line, at most 4096 bytes. Command words are case-insensitive.
- Every reply is a status line (`OK`, `OK <message>` or `ERR <CODE> <message>`), zero or more `key=value` data
  lines, then `END`.
- Commands: `PING`, `HELP`, `PROXY LIST|ADD|REMOVE`, `TOXIC ADD|REMOVE|LIST`, `STATS [<proxy>]`, `RESET`, `QUIT`.

The full specification is in [docs/control-protocol.md](docs/control-protocol.md).

## How it works

```text
client app ──► [ProxyServer accept] ──► Connection
                  upstream:   PipeReader ─► queue(64) ─► PipeWriter ─► toxic chain ─► real server
                  downstream: PipeWriter ◄─ queue(64) ◄─ PipeReader ◄──────────────── real server
                              (toxic chain runs here too, before writing to the client)
control client ──► ControlServer ──► CommandHandler ──► ProxyManager ──► ToxicSet (read by every PipeWriter)
```

- **Reader → queue → writer per direction.** The reader stamps each chunk with its arrival time, so a latency
  toxic delays a burst together instead of adding delays one after another.
- **Blocking sockets on virtual threads.** Each connection uses four virtual threads. The code stays simple and
  still scales to hundreds of connections.
- **Backpressure.** A bounded queue (64 × 16 KB) blocks the reader, the kernel buffer fills, and TCP flow
  control slows the sender. Memory per direction is capped at 1 MB.
- **Lock-free toxic changes.** `ToxicSet` publishes immutable lists through `volatile` fields. Each writer
  keeps its own per-connection toxic stages.
- **Correct teardown.** FIN is forwarded with `shutdownOutput()` (half-close). `reset_peer` sets `SO_LINGER` to
  0 so `close()` sends RST.

More detail is in [docs/architecture.md](docs/architecture.md).

### Mapping to the classic socket flow

Jitter is a server toward your app and a client toward the real server.

| Classic call | Server side (`ProxyServer`, `ControlServer`) | Client side (`ProxyServer.setUp`, `CtlCommand`) |
| --- | --- | --- |
| `socket()` | `ServerSocket ss = new ServerSocket();` | `Socket up = new Socket();` |
| `bind()` | `ss.bind(addr, 128);` after `setReuseAddress(true)` | not needed: the OS picks a free local port |
| `listen()` | inside the same `bind(addr, 128)` call; 128 is the backlog | none |
| `accept()` | `Socket client = ss.accept();` | none |
| `connect()` | none | `up.connect(addr, 5000);` (TCP 3-way handshake) |
| `read()` | `in.read(buffer)` in `PipeReader` | same `PipeReader` code, from the upstream |
| `write()` | `out.write(chunk.data()); out.flush();` in `PipeWriter` | same `PipeWriter` code, toward the upstream |
| `close()` | `shutdownOutput()` (FIN), then `close()`; `reset()` sends RST | same |

## Benchmarks

Measured with `java -cp target/jitter.jar com.jitter.bench.Bench` on loopback. Loopback numbers measure Jitter's
CPU cost, not a real network. Machine details and raw output are in [docs/benchmarks.md](docs/benchmarks.md).

| Measurement | Direct | Through Jitter | Overhead |
| --- | --- | --- | --- |
| Throughput, 1 client (MB/s) |  |  |  |
| Throughput, 10 clients (MB/s) |  |  |  |
| Throughput, 50 clients (MB/s) |  |  |  |
| Throughput, 100 clients (MB/s) |  |  |  |
| Round trip p50 (µs) |  |  |  |
| Round trip p95 (µs) |  |  |  |
| Round trip p99 (µs) |  |  |  |

| Toxic setting | Expected | Measured median | Error |
| --- | --- | --- | --- |
| latency=100 | +100 ms |  |  |
| latency=500 | +500 ms |  |  |
| latency=500 jitter=100 | 400–600 ms |  |  |
| bandwidth rate=64 | 64 KB/s |  |  |
| bandwidth rate=1024 | 1024 KB/s |  |  |

## Building from source

```text
mvn clean verify                 # compiles, runs every test, builds target/jitter.jar
java -jar target/jitter.jar help
```

Runtime dependencies: none (JDK only). JUnit 5 is used for tests.

## Limitations and roadmap

- TCP only: no UDP. TLS is forwarded unchanged but not terminated, and there are no HTTP-aware toxics.
- Bandwidth limits apply per connection and direction, not shared across connections.
- Sleep precision is about 1 ms. A FIN is never delayed by a toxic. It still arrives after all earlier data.
- IPv6 literal addresses are not supported in `HOST:PORT` arguments.
- Not a production load balancer. It is a testing tool.
- Future work: UDP support, TLS termination, HTTP-aware toxics, a web dashboard, a JSON config file, bandwidth
  limits shared per proxy, a Docker image.

## Acknowledgements

Inspired by Shopify's [Toxiproxy](https://github.com/Shopify/toxiproxy). Jitter is an independent Java
implementation of the same idea, built from raw sockets with a line-based control protocol.

## License

MIT, see [LICENSE](LICENSE).
