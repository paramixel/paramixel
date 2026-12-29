---
title: Result Tree and Metadata
description: Stable identities, paths, tags, timings, and attempts.
---

# Result Tree and Metadata

The public read model is `Result` → `TaskResult` → `PhaseResult` / `Failure`, with `Diagnostic` for run-level messages.
There is one immutable post-run snapshot; there is no mutable descriptor tree.

## Identity

| Identifier | Derived from | Stable across |
| --- | --- | --- |
| `runId` | Generated per run | — |
| `occurrenceId` | Structural ordinal path (`0`, `0.1`, `0.1.2`) | Identical plan structure |
| `definitionId` | Structural fingerprint of the definition node | Every placement of the same definition |
| `path` | Display names from the root | Identical definition |

Identifiers never incorporate thread identity, object identity hashes, wall-clock time, or completion order. Display
path levels are separated by ` > `.

## Metadata

`TaskResult` exposes:

- `nodeType()` (`TASK` or `ATTEMPT`), `slot()` (`CHILD`, `BEFORE`, or `AFTER`), and 1-based `attempt()` on attempt nodes;
- `parameters()` — the values declared with `bind`, rendered at build time; `Context.put` values are never included;
- `tags()`, `pool()`, `isolated()`, and `executionOrder()`;
- `status()`, `phases()`, `children()`, `failures()` with the primary failure first, and `reason()` for skips,
  cancellations, and timeouts;
- timings: `queuedAt()`, `admittedAt()`, `startedAt()`, `completedAt()`, `waitDuration()`, `executionDuration()`,
  `finalizationDuration()`, and `timedOut()`.

`PhaseResult` carries the `TaskPhase` (`ADMITTED`, `CONDITION`, `BEFORE`, `TIMEOUT`, `CHILDREN`, `AFTER`, `TERMINAL`),
a display name, status, and failures. A leaf task runs its hook in the `CHILDREN` phase; a `before` or `after` task is
reported as a child occurrence whose `slot()` is `BEFORE` or `AFTER`.

## Aggregation

`status()` is the aggregate over conditions, phases, children, and the terminal attempt. Aggregation follows
`FAILED > CANCELED > ABORTED > SKIPPED > PASSED`. A retried or repeated occurrence keeps its `ATTEMPT` children as
history while the counters count each logical occurrence once.
