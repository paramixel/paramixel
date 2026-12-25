---
title: Retry, Repeat, Timeout, and Cleanup
description: Bounded advanced policies with distinct semantics.
---

# Retry, Repeat, Timeout, and Cleanup

## Retry is not repeat

| Policy | Purpose | Stop condition |
| --- | --- | --- |
| `retry(RetryPolicy)` | Re-attempt a non-success outcome | Attempt limit, non-triggering outcome |
| `repeat(RepeatPolicy)` | Intentional replay of a task | `maxIterations`, optional `until` predicate |

Both policies require a finite bound between 1 and 10,000 (`maxAttempts` / `maxIterations`). A larger value is rejected
as unbounded work. A task may carry `retry` or `repeat`, not both; the compiler rejects that with `RETRY_AND_REPEAT`.

A repeat `until` predicate is a `RepeatCondition`: it runs on an execution worker after each iteration, receiving the
context and that iteration's `Status`, and returns `true` to stop. If it throws, the failure is recorded on that
iteration, the task fails, and repetition stops.

```java
Sequential.builder("flaky")
        .retry(RetryPolicy.builder()
                .maxAttempts(3)
                .backoff(Backoff.linear(Duration.ofMillis(100)))
                .build())
        .step("probe", MySuite::probe);
```

```java
Sequential.builder("readiness")
        .repeat(RepeatPolicy.builder()
                .maxIterations(5)
                .until(MySuite::ready)
                .backoff(Backoff.fixed(Duration.ofMillis(250)))
                .build())
        .step("probe", MySuite::probe);
```

- Retry triggers default to `FAILED`, and only `FAILED` and `SKIPPED` are accepted by `retryOn(Outcome...)`.
  `PASSED` is rejected so a passing task is never re-run, and `CANCELED` and `ABORTED` are rejected so cancellation and
  assumption failures are not retried automatically.
- Attempts never overlap.
- A retried or repeated task owns its context scope, so an owned fixture is rebuilt per attempt: the `before` task runs
  again and the `after` task runs between attempts.
- A successful later retry attempt passes the task while all attempts remain visible in the result as `ATTEMPT` nodes.
- `RepeatPolicy.times(n)` is shorthand for a fixed count with no predicate and no delay. The delay between iterations
  is called `backoff`, matching `RetryPolicy`.

## Timeout

```java
Sequential.builder("bounded").timeout(Duration.ofSeconds(2)).step("work", MySuite::work);
```

The timeout uses a monotonic clock. On expiry the running callback is interrupted, no new work is admitted in the
subtree, and finalizers run only after quiescence. If a callback ignores interruption past
`paramixel.shutdown.graceMillis`, the result is `quiescent=false`: cleanup is withheld, permits stay held, and the exit
code is non-zero. Paramixel does not claim it can stop arbitrary Java code.

## Cleanup

The `after` slot is the cleanup mechanism:

- It runs once the node has started, whatever failed before it, and it is a single slot.
- Several cleanup phases are composed into one subtree:
  `.after(Sequential.builder("cleanup").independent().step("stop-app", MySuite::stopApp).step("stop-db", MySuite::stopDb))`.
  A `Sequential` cleanup subtree is dependent by default, so a failing cleanup step skips the later ones;
  `independent()` makes every step run.
- They are not implicit destructors: a fixture implementing `AutoCloseable` is not closed unless a slot closes it.
- The original operational failure stays primary; a cleanup failure adds to the occurrence's failures without hiding it.
- If cancellation interrupts the run, an `after` subtree still runs: finalization is not skipped. A cleanup that hangs is
  still interrupted, and a cleanup that ignores interruption produces a non-quiescent result.
