---
title: Listener
description: Event delivery, isolation, ordering, and bounded buffering.
---

# Listener

```java
public interface Listener {
    default void onRunStarted(Configuration configuration) {}
    default void onDiscoveryStarted() {}
    default void onDiscoveryCompleted(Task root) {}
    default void onDiagnostic(Diagnostic diagnostic) {}
    default void onTaskEvent(TaskEvent event) {}
    default void onRunCompleted(Result result) {}
}
```

`Listener.NOOP` ignores everything; `Listener.defaultListener(configuration)` returns the standard console chain plus a
report-file writer when `paramixel.report.file` is set.

## Delivery model

- Events are produced by the scheduler and delivered by one dispatcher thread, so listener code never runs while the
  scheduler holds a permit or lock.
- At `paramixel.listener.queue.capacity` (default 8192) queued events, the scheduler pauses admission and ordinary
  callbacks rather than dropping events. Task deadlines still advance. A bounded reserve sized to the compiled plan
  holds events from in-flight work, timeouts, cancellation, and cleanup until the listener catches up.
- An exception thrown by a listener is isolated and recorded as a `LISTENER_FAILURE` diagnostic; it never changes a
  task's status.
- `paramixel.listener.drainTimeoutMillis` (default 30000) limits how long delivery can make **no progress** while under
  backpressure or during final delivery. A slow listener that keeps making progress does not lose events. A stalled
  listener is interrupted, undelivered events are discarded, and any still-active run is cooperatively canceled.
  The returned `Result` records a `LISTENER_DRAIN_TIMEOUT` infrastructure failure and has a nonzero exit code, even if
  the completed tasks passed. An uncooperative listener may still be running; task quiescence does not imply listener
  quiescence.
- `onRunCompleted` runs on the dispatcher thread only after the complete event stream has been delivered. If the
  completion callback itself stalls, the same no-progress interval bounds the wait for it.
- The `Result` passed to `onRunCompleted` already carries the run's diagnostics, including infrastructure diagnostics
  such as `NON_QUIESCENT`, so console summaries and report files show them.
- `onDiscoveryCompleted` is invoked only when discovery produced a root task.
- A listener must not re-enter the running `Runner`.

## Diagnostics

`onDiagnostic(Diagnostic)` reports conditions that do not fail the run but change behavior. A `Diagnostic` has
`severity()` (`ERROR` or `WARNING`), a stable `code()`, `message()`, `path()`, and an optional `hint()`. Run-level
warnings include:

- `UNKNOWN_CONFIGURATION_KEY` — an unknown `paramixel.*` configuration key, once per key, at run start;
- `SELECTOR_IGNORES_CONFIGURATION` — a configured `paramixel.match.*` key that an explicit `Runner.run(Selector)`
  ignores;
- `FACTORY_SKIPPED` — a discovered factory or run hook that returned `null`;
- compiler warnings, such as `EMPTY_TASK` for a task that declares no work;
- `RUN_CANCELED` — a run cancellation request, for example from `Runner.close()`;
- `LISTENER_FAILURE` — an exception thrown by a listener.

`CompilationException.diagnostics()` exposes the collected `Diagnostic` entries for an invalid plan; `Result.failures()`
carries run-level infrastructure failures.

## TaskEvent

```java
public interface TaskEvent {
    long sequence();                        // monotonic per run
    String runId();
    String occurrenceId();
    Optional<String> parentOccurrenceId();
    String name();
    String path();
    TaskPhase phase();
    int attempt();
    Optional<Status> status();
    Instant timestamp();
    Optional<Duration> elapsed();
}
```

`TaskPhase` values: `ADMITTED`, `CONDITION`, `BEFORE`, `TIMEOUT`, `CHILDREN`, `AFTER`, `TERMINAL`. A leaf task runs its
hook in the `CHILDREN` phase, where a non-leaf task runs its children; there is no separate body phase. A complete
stream delivers exactly one `TERMINAL` event per occurrence; events for the same occurrence always respect legal phase
order. `elapsed()` is present only on `TIMEOUT` and `TERMINAL` events.
