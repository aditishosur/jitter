# Jitter control protocol

The CLI is a thin client: `jitter ctl` sends exactly one protocol line and prints the reply. The protocol below
is the real API.

## Transport and wire format

- Transport: TCP, default address `127.0.0.1:9474` (set with `jitter start --control HOST:PORT`).
- Encoding: UTF-8. One request per line, ended by `\n`. A `\r` just before the `\n` is removed.
- Words are separated by one or more spaces. Command words are case-insensitive. Names and values are
  case-sensitive.
- Maximum request line: 4096 bytes. A longer line gets `ERR LINE_TOO_LONG ...` + `END`, and then the server
  closes the connection.
- Blank lines are ignored.
- Every response is a status line, then zero or more data lines, then a line containing exactly `END`. All
  response lines end with `\r\n`.
- Status line: `OK`, `OK <message>` or `ERR <CODE> <message>`. Error messages are always a single line.
- Data lines are `key=value` pairs separated by spaces, so a data line can never be `END`.
- Several commands can be sent on one connection (pipelining). The server answers them in order.
- A control connection that stays idle for 300000 ms (5 minutes) is closed.

```text
client:  PING\n
server:  OK PONG\r\n
         END\r\n
```

## Commands

| Command | Success reply | Notes |
| --- | --- | --- |
| `PING` | `OK PONG` | Health check |
| `HELP` | `OK` + one data line per command |  |
| `PROXY LIST` | `OK` + one line per proxy, sorted by name | `name= listen= upstream= active= toxics=` |
| `PROXY ADD <name> <listen> <upstream>` | `OK proxy <name> listening on <host:port>` | `<listen>` may be a bare port (host 127.0.0.1); port 0 picks a free one and the reply shows it |
| `PROXY REMOVE <name>` | `OK proxy <name> removed` | Closes the listener and all its connections |
| `TOXIC ADD <proxy> <name> <type> <direction> [toxicity=F] [key=value ...]` | `OK toxic <name> added to <proxy>` | `toxicity` defaults to 1.0 |
| `TOXIC REMOVE <proxy> <name>` | `OK toxic <name> removed from <proxy>` |  |
| `TOXIC LIST <proxy>` | `OK` + one line per toxic, in chain order | `name= type= direction= toxicity=` + its attributes |
| `STATS [<proxy>]` | `OK` + one line per proxy | See below |
| `RESET` | `OK all toxics removed` | Proxies keep running |
| `QUIT` | `OK bye` | The server closes the connection after replying |

`STATS` data line:

```text
proxy=web listen=127.0.0.1:9000 upstream=localhost:8000 active=0 total=3 rejected=0 upstream_failures=0 bytes_up=1422 bytes_down=60218 toxics=1
```

| Field | Meaning |
| --- | --- |
| `active` | Connections open right now |
| `total` | Connections fully set up (client accepted and upstream reached) since the proxy started |
| `rejected` | Clients closed at once because `--max-connections` was reached |
| `upstream_failures` | Clients closed because the upstream could not be reached within the connect timeout |
| `bytes_up` / `bytes_down` | Bytes written toward the upstream / toward the client |
| `toxics` | Number of toxics installed on this proxy |

## Toxic attributes and validation

`<direction>` is `upstream` (client → server) or `downstream` (server → client).

| Type | Attribute | Unit | Required | Default | Valid range |
| --- | --- | --- | --- | --- | --- |
| latency | `latency` | ms | yes | none | 0 – 600000 |
| latency | `jitter` | ms | no | 0 | 0 – 600000 |
| bandwidth | `rate` | KB/s | yes | none | 1 – 10000000 |
| slicer | `average_size` | bytes | no | 64 | 1 – 1048576 |
| slicer | `size_variation` | bytes | no | 32 | 0 – (average_size − 1) |
| slicer | `delay` | µs | no | 0 | 0 – 1000000 |
| timeout | `timeout` | ms | no | 0 | 0 – 3600000 |
| reset_peer | `timeout` | ms | no | 0 | 0 – 3600000 |
| all | `toxicity` | probability | no | 1.0 | 0.0 – 1.0 |

Names of proxies and toxics must match `[A-Za-z0-9_-]{1,32}`. An unknown attribute key is an error, so a typo
such as `latncy=300` fails loudly instead of being ignored. A duplicate key is also an error.

## Error codes

| Code | When | Example message |
| --- | --- | --- |
| `UNKNOWN_COMMAND` | First word not recognised | `unknown command 'FOO', try HELP` |
| `BAD_ARGS` | Wrong word count, bad number, bad range, unknown type or attribute | `latency: expected integer 0..600000, got 'abc'` |
| `NOT_FOUND` | Proxy or toxic does not exist | `no proxy named 'db'` |
| `ALREADY_EXISTS` | Duplicate proxy or toxic name | `toxic 'slow' already exists on 'web'` |
| `BIND_FAILED` | Listen port in use or not allowed | `cannot listen on 127.0.0.1:9000: Address already in use` |
| `LINE_TOO_LONG` | Request over 4096 bytes | `request line exceeds 4096 bytes` |
| `INTERNAL` | Unexpected exception (a bug) | `java.lang.IllegalStateException: ...` |

## Talking to it without the CLI

```text
$ nc localhost 9474
TOXIC LIST web
OK
name=slow type=latency direction=downstream toxicity=1.0 latency=1000 jitter=100
END
```

On Windows without `nc`, use `telnet localhost 9474` or `java -jar jitter.jar ctl` (interactive mode, prompt
`jitter> `).

## CLI reference

```text
jitter start [options]
  --proxy NAME,LISTEN,UPSTREAM   repeatable; LISTEN = PORT or HOST:PORT, UPSTREAM = HOST:PORT
  --control HOST:PORT            control server address (default 127.0.0.1:9474)
  --max-connections N            per proxy (default 256)
  --buffer-size BYTES            per socket read (default 16384, range 1024..1048576)
  --connect-timeout MS           upstream dial timeout (default 5000)
  --verbose                      DEBUG logging

jitter ctl [--control HOST:PORT] [COMMAND WORDS...]
  with words:    sends them as one line, prints the reply, exits 0 on OK and 1 on ERR
  without words: interactive prompt; one command per line; QUIT or Ctrl-D to leave

jitter help        print usage, exit 0
jitter version     print "jitter 1.0.0", exit 0
```

Exit codes: 0 success, 1 runtime error (bind failed, control server unreachable, ERR reply), 2 usage error
(unknown flag or missing value).
