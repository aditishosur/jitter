# Jitter benchmarks

Template only: every result cell is empty until it is filled from real runs. Run `Bench` three times and report
the median run. Keep the raw output of every run at the bottom of this file.

```text
mvn clean verify
java -Dstdout.encoding=UTF-8 -cp target/jitter.jar com.jitter.bench.Bench            # 512 MB per run, 20000 pings
java -Dstdout.encoding=UTF-8 -cp target/jitter.jar com.jitter.bench.Bench 128 5000   # quicker run
```

## Environment

| Item | Value |
| --- | --- |
| CPU model and cores |  |
| RAM |  |
| OS and version |  |
| Java version (`java -version`) |  |
| Network | loopback (127.0.0.1) unless stated |
| Payload per run | 512 MB, 64 KB writes |
| Latency samples | 20,000 after 2,000 warm-up |
| Other load on the machine |  |

## Overhead (no toxics)

Filled from `Bench` output. Overhead = Through Jitter compared with Direct.

| Measurement | Direct | Through Jitter | Overhead |
| --- | --- | --- | --- |
| Throughput, 1 client (MB/s) |  |  |  |
| Throughput, 10 clients (MB/s) |  |  |  |
| Throughput, 50 clients (MB/s) |  |  |  |
| Throughput, 100 clients (MB/s) |  |  |  |
| Round trip p50 (µs) |  |  |  |
| Round trip p95 (µs) |  |  |  |
| Round trip p99 (µs) |  |  |  |

Loopback numbers measure Jitter's CPU cost, not a real network.

Where the overhead comes from (one line each, fill in after measuring):

- Throughput:
- Round trip:

## Accuracy (toxics)

Measure with `curl -w "%{time_total}"` for latency and `%{speed_download}` for bandwidth, 10 runs each, median.
On Windows PowerShell use `curl.exe`, not `curl`.

| Toxic setting | Expected | Measured median | Error |
| --- | --- | --- | --- |
| latency=100 | +100 ms |  |  |
| latency=500 | +500 ms |  |  |
| latency=500 jitter=100 | 400–600 ms |  |  |
| bandwidth rate=64 | 64 KB/s |  |  |
| bandwidth rate=1024 | 1024 KB/s |  |  |

## Rules for honest numbers

- Loopback numbers measure Jitter's CPU cost, not a real network. Say so under each table.
- Never round in your favour, and keep the raw output below.
- If one result looks odd, rerun and report all runs instead of picking the best.

## Raw output

```text
run 1:

run 2:

run 3:
```
