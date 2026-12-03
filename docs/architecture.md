# Jitter architecture

Jitter is one JVM with three parts:

- The **data plane** moves bytes: `ProxyServer`, `Connection`, `PipeReader`, `PipeWriter`.
- The **control plane** changes settings at runtime: `ControlServer`, `CommandHandler`, `ProxyManager`.
- The **toxic engine** (`ToxicSet`, `Toxic`, `ToxicStage`) is where they meet. The control plane edits a
  `ToxicSet`, and every `PipeWriter` reads it before each chunk.

```text
                       ┌──────────────────────── Connection ────────────────────────┐
client ──► accept ──►  │ upstream:   PipeReader ─► queue(64) ─► PipeWriter[toxics] ─►│──► upstream server
                       │ downstream: PipeWriter[toxics] ◄─ queue(64) ◄─ PipeReader ◄─│◄── upstream server
                       └─────────────────────────────▲──────────────────────────────┘
                                                     │ reads volatile snapshot
jitter ctl ──► ControlServer ──► CommandHandler ──► ProxyManager ──► ToxicSet (per proxy)
```

## Components

| Component | Package | Responsibility |
| --- | --- | --- |
| `Main` | `com.jitter` | Entry point; dispatches to `start`, `ctl`, `help`, `version` |
| `StartCommand`, `CtlCommand`, `Args`, `UsageException` | `cli` | Parse flags; start the server; send control commands |
| `ProxyManager` | `core` | Owns all proxies by name, the shared scheduler and default settings |
| `ProxyServer` | `core` | One listening socket; accept loop; dials upstream; enforces max connections; owns its `ToxicSet` and `ProxyStats` |
| `Connection` | `core` | One client socket + one upstream socket + four threads; close and reset logic |
| `PipeReader` | `core` | Reads bytes from one socket into `Chunk`s and puts them in the queue |
| `PipeWriter` | `core` | Takes chunks, runs the toxic chain, writes to the other socket, handles FIN |
| `Chunk`, `Direction`, `Endpoint`, `ProxySettings`, `ProxyStats` | `core` | Small value types and counters |
| `Toxic` (abstract) and 5 subclasses | `toxic` | Toxic configuration; creates a per-connection `ToxicStage` |
| `ToxicStage`, `Stage` | `toxic` | One step of the chain: receives a chunk, passes zero or more chunks to `next` |
| `ToxicSet` | `toxic` | Thread-safe list of a proxy's toxics, published as immutable lists per direction |
| `ToxicFactory`, `Attrs` | `toxic` | Builds a toxic from `key=value` strings with full validation |
| `TokenBucket` | `toxic` | Rate limiter used by the bandwidth toxic, with injectable clock and sleeper |
| `ToxicContext` | `toxic` | What a toxic may touch: its connection, a random source, a timer |
| `ControlServer`, `LineReader` | `control` | TCP server for control commands; size-limited line reading |
| `CommandHandler`, `Response`, `ControlException` | `control` | Parses one command line and returns a protocol response |
| `Log`, `IO` | `util` | Timestamped stderr logging; quiet close |
| `Bench` | `bench` | Throughput and latency benchmark, direct vs through Jitter |

## Threading model

| Thread | Kind | How many |
| --- | --- | --- |
| Accept loop | Platform | 1 per proxy |
| Connection setup (dial upstream) | Virtual | 1 per new client, short-lived |
| PipeReader + PipeWriter | Virtual | 4 per connection (2 per direction) |
| Control accept loop | Platform | 1 |
| Control client handler | Virtual | 1 per `jitter ctl` connection |
| Scheduler (timeout and reset timers) | Platform | 1, shared |

Virtual threads let the code use plain blocking calls (`in.read()`, `Thread.sleep()`) while thousands of them
share a few OS threads. One rule: no `synchronized` lock is ever held during socket I/O or sleep, because in
Java 21 that pins the virtual thread to its carrier. `ProxyManager` uses a `ReentrantLock` around `bind()`, and
the data path takes no shared locks at all.

## Life of one connection

1. The accept loop gets a client socket and takes a permit from the proxy's `Semaphore`. If no permit is left,
   it closes the client and counts it as rejected.
2. A setup virtual thread dials the upstream with the connect timeout (default 5000 ms). On failure it closes
   the client, counts an upstream failure and releases the permit.
3. Both sockets get `TCP_NODELAY` and `SO_KEEPALIVE`.
4. `Connection.start()` builds two directions. Each is a `PipeReader` thread, an `ArrayBlockingQueue<Chunk>` of
   64 slots and a `PipeWriter` thread.
5. The reader reads up to 16 KB, copies it into a `Chunk` stamped with `System.nanoTime()` and puts it in the
   queue. When the queue is full, `put` blocks.
6. The writer takes a chunk, fetches the current toxics for its direction, runs the chain, then writes and
   flushes to the other socket.
7. When the reader hits end of stream (the peer sent FIN), it puts the `EOF` marker. The writer then calls
   `shutdownOutput()`, which sends FIN to the other peer, and reports the direction finished.
8. When both directions have finished, both sockets close and the permit is released.
9. On any I/O error the connection closes: both sockets close, the other threads are interrupted, and the
   permit is released exactly once.

## Backpressure

If the writer is slow (a bandwidth toxic, or a slow receiver), the queue fills and the reader blocks in `put`.
The reader stops calling `read`, so the kernel receive buffer fills. TCP then advertises a zero receive window,
and the sender's OS stops sending. Memory stays bounded at 64 × 16 KB = 1 MB per direction, and TCP flow
control does the rest.

## The toxic contract

```java
@FunctionalInterface
public interface ToxicStage {
    void process(Chunk chunk, Stage next) throws IOException, InterruptedException;
    ToxicStage PASS_THROUGH = (chunk, next) -> next.accept(chunk);
}
```

A `Toxic` is immutable configuration shared by all connections. A `ToxicStage` holds per-connection state, such
as one connection's token bucket. A stage can delay a chunk (sleep, then `next.accept`), split it (call `next`
several times with slices), drop it (return without calling `next`) or kill the connection (`close` or
`reset`).

### How the writer runs the chain

```text
for each chunk taken from the queue:
    toxics = proxy.toxics().forDirection(myDirection)       // immutable snapshot, no lock
    if toxics is a different list object than last time:
        drop cached stages whose toxic is no longer in the list
    runChain(toxics, 0, chunk)

runChain(toxics, i, chunk):
    if i == toxics.size: write chunk to socket, flush, count bytes; return
    stage = cache[toxics[i]]
    if missing: stage = ctx.roll(toxicity) ? toxic.newStage(ctx) : PASS_THROUGH
    stage.process(chunk, next -> runChain(toxics, i + 1, next))
```

The cache is a `HashMap<Toxic, ToxicStage>` owned by one writer thread, so it needs no lock. `Toxic` does not
override `equals`, so the map compares by identity. Re-adding a toxic with the same name creates a new object
and a fresh stage.

### ToxicSet

- Writes (`add`, `remove`, `clear`) are `synchronized` and rare. They do no I/O.
- After each write it rebuilds two immutable lists and stores them in `volatile` fields.
- Readers (`forDirection`) just read a volatile field. They never block, and they always see a complete list.
- Toxic names are unique per proxy. `add` returns false on a duplicate name.

### Toxic algorithms

- **latency**: `delay = latency + uniform(-jitter, +jitter)`, clamped at 0. The writer sleeps until
  `chunk.receivedAtNanos + delay`, so time spent in the queue counts. One writer per direction means chunks are
  never reordered.
- **bandwidth**: token bucket with rate `r = rate × 1024` B/s and capacity `C = max(1024, r / 10)` (100 ms of
  traffic), starting full. Chunks are cut into slices of at most `C` bytes. Each slice waits until enough tokens
  have refilled.
- **slicer**: splits each chunk into pieces of `average_size ± size_variation` bytes (at least 1), each written
  and flushed on its own, with `delay` µs between pieces. With `TCP_NODELAY` each piece usually leaves as its own
  segment.
- **timeout**: drops every chunk. If `timeout > 0`, its stage schedules `connection.close()` after `timeout` ms.
  The scheduled task runs only if the toxic is still installed and the connection is still open.
- **reset_peer**: with `timeout = 0`, resets the connection on the first chunk and drops it. Otherwise it
  schedules `connection.reset()` and passes data through until then. `reset()` sets `SO_LINGER` to (on, 0) on
  both sockets and closes them, so the OS sends RST.

## Connection close rules

| Method | Trigger | Effect |
| --- | --- | --- |
| `directionFinished()` | A writer delivered `EOF` and called `shutdownOutput()` | Increments a counter; at 2, calls `close("both sides finished")` |
| `close(reason)` | Normal end, timeout toxic, proxy removed, I/O error | Once only (`AtomicBoolean`): close both sockets, interrupt the other threads, tell the proxy (permit released, active count decremented) |
| `reset(reason)` | reset_peer toxic | Sets linger 0 on both sockets, then `close(reason)` |

Closing a socket makes any thread blocked in `read` or `write` on it throw `SocketException`. Interrupting makes
threads blocked in `take`, `put` or `sleep` throw `InterruptedException`. Together they guarantee that all four
threads exit.

## Error handling

| Situation | Behaviour | Logged as |
| --- | --- | --- |
| Listen port already in use | `PROXY ADD` returns `ERR BIND_FAILED`; at startup, exit code 1 | ERROR |
| Upstream refuses or times out | Close client; `upstream_failures` +1 | WARN |
| Max connections reached | Close new client at once; `rejected` +1 | WARN |
| Peer resets mid-stream | Close the connection | DEBUG |
| Exception inside a toxic | Close that connection only | ERROR with stack trace |
| Bad control command | `ERR <CODE> <message>`; control connection stays open | none |
| Control line over 4096 bytes | `ERR LINE_TOO_LONG`, then close that control connection | WARN |

## Key design decisions

| Decision | Chosen | Rejected alternative | Why |
| --- | --- | --- | --- |
| I/O model | Blocking sockets + virtual threads | NIO `Selector` | Readable line by line; scales to hundreds of connections |
| Pipe structure | Reader thread → queue → writer thread | One thread that reads and writes | Latency is measured from arrival; with one thread, delays would add up |
| Where toxics run | Writer side only | Reader side | The reader must keep stamping arrival times |
| Toxicity roll | Once per connection per toxic | Once per chunk | "Some users are on a bad network"; per-chunk rolls would flicker |
| Toxic order | Insertion order, per direction | Sorted by type | Predictable; you control the chain |
| Control protocol | Line-based text over TCP | HTTP + JSON | Works with `nc`/`telnet`; no JSON library |
| Abrupt close | `setSoLinger(true, 0)` then `close()` | Plain `close()` | Plain close sends FIN, which looks like a clean shutdown |
| Nagle | `TCP_NODELAY` on both sockets | Nagle on | Nagle would merge the slicer's pieces and add its own delays |
| Dependencies | JDK only (JUnit for tests) | picocli, Gson, Netty | Single small JAR; everything is visible |

## Defaults

| Setting | Default | Flag |
| --- | --- | --- |
| Control address | 127.0.0.1:9474 | `--control` |
| Buffer per read | 16384 bytes | `--buffer-size` |
| Queue capacity | 64 chunks | none |
| Max connections per proxy | 256 | `--max-connections` |
| Upstream connect timeout | 5000 ms | `--connect-timeout` |
| Listen backlog | 128 | none |
| Control idle timeout | 300000 ms | none |
