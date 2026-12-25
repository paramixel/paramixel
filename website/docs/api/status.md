---
title: Status
description: The outcome enum, the immutable status value, severity ordering, and reasons.
---

# Status

```java
Status status = Status.failed("assertion failed", cause);
status.outcome();     // Outcome.FAILED
status.isFailed();    // true
status.message();     // Optional[assertion failed]
status.throwable();   // Optional[cause]
```

`Status` is a final immutable class wrapping an `Outcome` plus an optional message and throwable. `Outcome` is the
closed enum used for aggregation, retry triggers, and result counters:

| `Outcome` | Terminal | Meaning |
| --- | --- | --- |
| `PASSED` | yes | Every required phase succeeded |
| `SKIPPED` | yes | Condition false, dependency unsatisfied, selection, or stop policy |
| `ABORTED` | yes | Assumption or precondition abort |
| `CANCELED` | yes | Run cancellation, shutdown, or a descendant canceled by a timeout |
| `FAILED` | yes | Operation, runtime validation, timeout, or finalizer failed |

In-flight progress is described by `TaskPhase` events, not by a status kind. `Status` has factory methods `passed()`,
`failed(...)`, `skipped(...)`, `aborted(...)`, and `canceled(...)`, each taking an optional message and cause where it
makes sense, plus predicate accessors `isPassed()`, `isFailed()`, `isSkipped()`, `isAborted()`, and `isCanceled()`.

`ABORTED` and `CANCELED` are intentionally distinct: an assumption failure is a test verdict, while cancellation means
the task never produced one.

## Severity

`Status.mostSevere(collection)` and `Outcome.mostSevere(collection)` implement
`FAILED > CANCELED > ABORTED > SKIPPED > PASSED`. An empty collection aggregates to `PASSED`.

## Exceptions and statuses

| Thrown | Recorded as |
| --- | --- |
| Any checked exception, `RuntimeException`, assertion failure | `FAILED` |
| `AbortException.abort(...)` | `ABORTED` |
| `SkipException.skip(...)` | `SKIPPED` |
| `FailException.fail(...)` | `FAILED` |
| Cancellation-driven interruption | `CANCELED` |
| Timeout expiry | `FAILED` with an explicit timeout reason |
