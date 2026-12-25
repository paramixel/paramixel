---
title: Result
description: The immutable outcome of a run, and the single source of truth for reporting.
---

# Result

`Result` is a read-only interface supplied by the framework; obtain it from a `Runner` run.

| Accessor | Meaning |
| --- | --- |
| `runId()` | Stable identifier of the run |
| `status()` | Semantic aggregate `Status`, never rewritten by exit policy |
| `exitCode()` | Process exit code after `failureOnSkip`, `failureOnAbort`, `failIfNoTests`, and infrastructure failures |
| `isQuiescent()` | `false` when task work may still be running and cleanup was withheld; independent of listener delivery |
| `startedAt()` / `completedAt()` | `Optional<Instant>` run timestamps |
| `root()` | `Optional<TaskResult>` root of the immutable tree; empty when nothing executed |
| `failures()` | Run-level infrastructure failures |
| `diagnostics()` | Warnings and infrastructure notes (`Diagnostic`) |
| `configurationSummary()` | Redacted summary of the effective Paramixel configuration |
| `shuffleSeed()` | `Optional<Long>` run shuffle seed used for every shuffled task |
| `occurrenceCount()` / `attemptCount()` | Logical occurrences and attempt/iteration nodes |
| `passedCount()`, `failedCount()`, `skippedCount()`, `abortedCount()`, `canceledCount()` | Occurrences per final outcome |
| `timedOutCount()` | Occurrences whose own timeout expired |

## TaskResult

```text
TaskResult
  nodeType (TASK or ATTEMPT), occurrenceId, definitionId, parentOccurrenceId, name, path
  parameters (the node's rendered bind values), slot (CHILD, BEFORE, AFTER)
  tags, pool, isolated, executionOrder
  status, phases, children, failures, reason, attempt, timedOut
  queuedAt, admittedAt, startedAt, completedAt, wait/execution/finalization durations
```

`parameters()` holds the node's plan parameters: the values it declared with `bind`, rendered at build time. They are
never copied onto descendants, and a value stored at runtime with `Context.put` is not a parameter.

`tags()` contains the node's builder tags. On a discovered factory's root occurrence and its attempts, `@Paramixel.Tag`
annotation values are appended after builder tags, skipping duplicates.

`slot()` says whether the node is an ordinary child of its parent or that parent's `before` or `after` task. The
`before` and `after` slots are always tasks: a hook in a slot is reported as a leaf occurrence with `Slot.BEFORE` or
`Slot.AFTER`, and a subtree slot has its own children beneath it.

`nodeType()` distinguishes a logical task occurrence (`TASK`) from one attempt or iteration of a retried or repeated
task (`ATTEMPT`). `attempt()` is the 1-based index on an attempt node and zero on a task node. A retried or repeated
occurrence contains its `ATTEMPT` children with their own statuses, timings, and failures, so a successful retry keeps
its historical failures visible while the final aggregate passes.

The counters count each **logical occurrence once**: a retried task contributes one passed occurrence and increments
`attemptCount()`, while the failed steps inside earlier attempts stay visible in the tree as `ATTEMPT` children and are
not counted as failed occurrences. A passing run therefore reports `failedCount() == 0` even when it retried.

## Statuses

`Outcome` values are `PASSED`, `SKIPPED`, `ABORTED`, `CANCELED`, and `FAILED`. Aggregation is
`FAILED > CANCELED > ABORTED > SKIPPED > PASSED`, so a group with passed and skipped children aggregates to `SKIPPED`
rather than hiding the partial execution.

## Reporting

Console output, JSON, XML, HTML, and text reports are generated from the same `Result`. Report formats follow the file
extension configured with `paramixel.report.file`; secrets are redacted and the full environment is never dumped.
Reporters must distinguish a successful retry from its historical attempts: use `attemptCount()` and the `ATTEMPT`
nodes for retry history, and the status counters for occurrence outcomes. If listener delivery stalls, the event stream
and configured reports may be incomplete. The result returned by `Runner` remains authoritative for task outcomes and
includes a `LISTENER_DRAIN_TIMEOUT` infrastructure failure and a nonzero exit code.
