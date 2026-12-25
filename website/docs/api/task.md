---
title: Task
description: The single immutable execution definition type.
---

# Task

```java
public sealed interface Task extends TaskSource permits Sequential, Parallel {
    String name();
    List<Task> children();
    Optional<Hook> hook();
    Optional<Task> before();
    Optional<Task> after();
    Map<Key<?>, Object> bindings();
    Map<String, String> parameters();
    List<String> tags();
    boolean shuffle();
    Optional<Condition> onlyIf();
    Optional<Duration> timeout();
    Optional<RetryPolicy> retry();
    Optional<RepeatPolicy> repeat();
    Optional<String> isolated();
    @Override default Task toTask() { return this; }
}
```

There are exactly two node kinds:

```java
public final class Sequential extends AbstractTask implements Task {
    public static SequentialBuilder builder(String name);
    public boolean independent();
}

public final class Parallel extends AbstractTask implements Task {
    public static ParallelBuilder builder(String name);
    public Optional<Pool> pool();
    public OptionalInt parallelism();
}
```

Repetition is a setting (`repeat(RepeatPolicy)`) on any task, not a third node kind. A step, a condition, a timeout,
a retry, a repetition, and locks are attributes of a `Task`; there are no separate runtime types for them.

## Hooks and phase slots

A leaf task is created by `step("name", hook)`, `before("name", hook)`, or `after("name", hook)`. It has no children,
no `before` or `after` slot, and no settings, and its `hook()` is present. It runs its hook where a non-leaf task runs
its children.

The `before` and `after` slots are always tasks. A hook given to a slot is stored as a leaf task, and a task given to a
slot is stored as that task. During execution and reporting, a slot is a child occurrence under its owner whose
`TaskResult.slot()` is `BEFORE` or `AFTER`.

## Guarantees

- **Immutable.** Deeply immutable structure; collections are defensively copied.
- **Lazy execution.** Discovery calls providers to obtain definitions. Task callbacks run after plan validation.
- **Reusable.** A definition may appear under several parents; each placement is a distinct compiled occurrence with
  distinct identity and per-run state.
- **Not for construction.** Tasks are created by a builder's `build()`; the sealed interface admits no other
  implementation.

## Related

- [Builder](../api/builder) — the typed authoring surface.
- [Result](../api/result) — the immutable execution snapshot.
- [Runner](../api/runner) — compilation, scheduling, and reporting.
