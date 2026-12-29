---
title: Properties
description: paramixel.properties keys, defaults, and precedence.
---

# Properties

Configuration is layered. A JVM system property overrides the same key in the classpath `paramixel.properties`, and a
built-in default applies only when neither sets the key. A runner may add a final layer for pool capacities via
`Runner.Builder.pool(Pool, int)`, which overrides both; see [System Properties](../configuration/system-properties) for
the full precedence.

| Key | Purpose | Default |
| --- | --- | --- |
| `paramixel.parallelism` | Default admission budget: discovered root tasks, the `discovery` pool, anonymous pools without `parallelism(n)`, and named pools without a configured capacity; a positive integer | processors |
| `paramixel.parallelism.<name>` | Capacity of the named pool `<name>` | `paramixel.parallelism` |
| `paramixel.workers` | Maximum execution worker threads | processors |
| `paramixel.shutdown.graceMillis` | Bounded wait for a canceled callback to quiesce | `10000` |
| `paramixel.listener.queue.capacity` | Queued listener events at which normal work pauses; in-flight and cleanup events have a bounded reserve | `8192` |
| `paramixel.listener.drainTimeoutMillis` | Maximum interval without listener progress under backpressure or during final delivery | `30000` |
| `paramixel.ansi` | Console color: `true`, `false`, `auto` | `auto` |
| `paramixel.failureOnSkip` | Map a skipped run to a failing exit code | `true` |
| `paramixel.failureOnAbort` | Map an aborted run to a failing exit code | `true` |
| `paramixel.failIfNoTests` | Fail when discovery finds nothing | `true` |
| `paramixel.failFast` | In a discovery run, stop admitting further factories after one fails (skips and aborts do not count) | `false` |
| `paramixel.report.file` | Report file; format follows the extension | none |
| `paramixel.match.package.regex` | Discovery package filter | none |
| `paramixel.match.class.regex` | Discovery class filter | none |
| `paramixel.match.tag.regex` | Discovery tag filter | none |
| `paramixel.listener.exclude` | Comma-separated console sections to suppress; see [Reporting](../integrations/reporting) | none |

The Maven plugin also reads `paramixel.skipTests` and `paramixel.strictThreadLifecycle` (see
[Maven Plugin](../integrations/maven-plugin)); these keys do not produce unknown-key warnings.

## Pool expressions

A pool capacity (`paramixel.parallelism.<name>`, including `paramixel.parallelism.discovery`) is a positive integer, or
`@cores`, `@cores*N`, `@cores/N`, resolved once against `Runtime.availableProcessors()` and never below one. The root
`paramixel.parallelism` key and `paramixel.workers` accept only positive integers.

```properties
paramixel.parallelism.environments=3
paramixel.parallelism.checks=@cores*2
```

A `Parallel` without `pool(...)` gets its own anonymous pool sized by `parallelism(n)` when set and otherwise by
`paramixel.parallelism`. A named pool is a run-wide budget shared by every node that names it; its capacity comes from
`Runner.Builder.pool(Pool, int)`, then `paramixel.parallelism.<name>`, then `paramixel.parallelism`. A defined pool that
is unused is ignored.

A pool capacity is a cap, not a reservation: it bounds how many direct children of parallel tasks hold a permit from
that pool at one time, reserves no share of the runner, and does not guarantee concurrency. `paramixel.workers` bounds
how many task callbacks run at once, so a capacity above the worker limit adds no concurrency.

## Validation

An unknown `paramixel.*` key is reported as a `UNKNOWN_CONFIGURATION_KEY` warning. The effective values of
`paramixel.failureOnSkip`, `paramixel.failureOnAbort`, `paramixel.failIfNoTests`, and `paramixel.failFast` accept only
`true` or `false`, ignoring case and surrounding whitespace. An absent flag uses its default. A malformed value raises
`ConfigurationException` before factory invocation or task execution. `paramixel.workers`,
`paramixel.shutdown.graceMillis`, `paramixel.listener.queue.capacity`, `paramixel.listener.drainTimeoutMillis`, and (in
discovery runs, which read it) `paramixel.parallelism` must be positive numbers; a non-numeric or non-positive value
also raises `ConfigurationException`. Invalid plans, including invalid user pool capacities, nested same-pool usage,
and acquisition cycles, raise `CompilationException` before task callbacks run.

## Example

```properties
paramixel.workers=8
paramixel.parallelism=4
paramixel.parallelism.environments=@cores
paramixel.parallelism.checks=16
paramixel.failureOnSkip=true
paramixel.report.file=target/paramixel-report.json
```
