---
title: Tasks
description: One immutable definition type for steps, groups, conditions, repetition, and timeouts.
---

# Tasks

`Task` is the only execution definition type in Paramixel 7: a sealed interface implemented by `Sequential` and
`Parallel`. A step, a group, a scope, a conditional, a repeated task, and a timeout boundary are all `Task` nodes with
different typed attributes.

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
}
```

A task holds no status, no fixture, and no timestamps. It is a definition, and a definition is reusable: each inclusion
under a parent compiles into a distinct execution occurrence with its own identity and its own scope.

## Steps and phase slots

A step is either `step("name", hook)`, which creates a leaf task whose `hook()` is present, or `step(taskSource)`, which
adds the snapshot of another task. A leaf runs its hook where a non-leaf runs its children. The `before` and `after`
slots hold tasks as well: `before("name", hook)` stores a leaf in the slot.

A node's normal phase order is:

```
admission → condition → before → children (or leaf hook) → after → terminal
```

A condition that returns false skips the node with an explicit reason. Finalization never depends on success: the
`after` task runs once the node has started, whatever failed before it.

```java
Sequential.builder(environment.name())
        .bind(ENVIRONMENT, environment)
        .before("set-up", MySuite::setUp)
        .step(Sequential.builder("Messaging")
                .independent()
                .step(Sequential.builder("Produce")
                        .step("produce", MySuite::produce)
                        .step(Sequential.builder("Verify topic")
                                .independent()
                                .step("verify-topic", MySuite::verifyTopic))
                        .step(Sequential.builder("Verify offsets")
                                .independent()
                                .step("verify-offsets", MySuite::verifyOffsets)))
                .step("consume", MySuite::consume))
        .after("tear-down", MySuite::tearDown);
```

## Sequential and parallel

`Sequential.builder(name)` and `Parallel.builder(name)` describe how a task's **direct children** run.

```java
final var root = Parallel.builder("Compatibility matrix").pool(Pool.named("environments"));
for (final var environment : environments) {
    root.step(Sequential.builder(environment.name())
            .bind(ENVIRONMENT, environment)
            .step("verify", MySuite::verify));
}
Task definition = root.build();
```

A `Parallel` without `pool(...)` gets its own anonymous pool, sized by `parallelism(n)` or `paramixel.parallelism`; a
named pool is a run-wide budget shared by every node that names it. A parallel task has no dependent/independent
setting: it is always attempt-all-unless-explicitly-canceled. Parallel siblings own separate context scopes, so they
cannot see each other's entries; a fixture shared by several branches is published with `bind` on the parent, and
Paramixel does not implicitly synchronize calls on it.

## Dependent and independent

A `Sequential` is dependent by default: it stops later direct children after any non-passing outcome, including
`ABORTED`. `independent()` attempts every eligible direct child in order. Both are failure-continuation policies, not
concurrency switches, and they affect only the direct children of the task that declares them.

## Settings

Settings and `before` must be declared before the first `step(...)`; `after` may be declared at any time.

| Setting | Meaning |
| --- | --- |
| `timeout(Duration)` | Cooperative deadline for the task and its subtree |
| `retry(RetryPolicy)` | Bounded re-attempt of a non-success outcome |
| `repeat(RepeatPolicy)` | Bounded intentional replay with an optional `until` predicate and backoff |
| `onlyIf(Condition)` | Runtime condition evaluated after admission |
| `isolated(lockName)` | Exclusive logical lock held for the task's lifetime |
| `tags(String...)` | Context and result metadata |
| `shuffle()` | Shuffle direct children using the run's single shuffle seed |
| `pool(Pool)` / `parallelism(int)` | Parallel capacity: a shared named pool or an anonymous pool of that size |

## Next

- [Lifecycle](../core-concepts/elements) — how fixture ownership and finalization work.
- [Discovery](../core-concepts/discovery) — how factories become a root definition.
- [Data-driven testing](../core-concepts/data-driven-testing) — typed matrices built with a loop.
