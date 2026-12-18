---
title: Tasks
description: One immutable definition type for steps, groups, conditions, repetition, and timeouts.
---

# Tasks

`Task` is the only execution definition type in Paramixel 7: a sealed interface implemented by `Sequential`,
`Parallel`, and `Repeat`. A step, a group, a scope, a conditional, and a timeout boundary are all `Task` nodes with
different typed attributes; `Repeat` is the node kind for bounded repetition.

```java
public sealed interface Task permits Sequential, Parallel, Repeat {
    String name();
    ExecutionMode mode();                 // SEQUENTIAL or PARALLEL
    Optional<Pool> pool();
    boolean dependent();
    List<Task> children();
    Optional<Class<?>> anchor();
    Map<String, Object> bindings();
    Map<String, String> parameters();
    Optional<PhaseHook> before();
    Optional<PhaseHook> after();
    Optional<TaskCallback> body();
    // condition, timeout, retry, repeat, exclusive lock, tags, shuffle seed, isEmpty
}
```

A task holds no status, no fixture, and no timestamps. It is a definition, and a definition is reusable: each inclusion
under a parent compiles into a distinct execution occurrence with its own identity and its own scope.

## Body plus children

A task may have a body, children, or both. Its normal phase order is:

```
admission → condition → before → body → child group → after → terminal
```

The body runs before the children group, and body success gates the children. Finalization never depends on success:
the `after` slot runs once the node has started, whatever failed before it.

```java
Sequential.builder(MySuite.class, environment.name())
        .bind(ENVIRONMENT, environment)
        .before(ID_SET_UP)
        .step(Sequential.builder("Messaging")
                .independent()
                .step(Sequential.builder("Produce")
                        .body(ID_PRODUCE)
                        .step(Sequential.builder("Verify topic").independent().step(ID_VERIFY_TOPIC))
                        .step(Sequential.builder("Verify offsets").independent().step(ID_VERIFY_OFFSETS)))
                .step(ID_CONSUME))
        .after(ID_TEAR_DOWN);
```

## Sequential and parallel

`Sequential.builder(...)` and `Parallel.builder(...)` describe how a task's **direct children** run. `parallel` always
names a `Pool`; a raw string pool identifier does not compile.

```java
final var root = Parallel.builder(MySuite.class, "Compatibility matrix", Pool.named("environments"));
for (final var environment : environments) {
    root.step(Sequential.builder(environment.name())
            .bind(ENVIRONMENT, environment)
            .step(ID_VERIFY));
}
Task definition = root.build();
```

A parallel task has no `dependent()`/`independent()` method: it is always *attempt-all-unless-explicitly-canceled*.
Parallel siblings own separate context scopes, so they cannot see each other's entries; a fixture shared by several
branches is published with `bind` on the parent, and Paramixel does not implicitly synchronize calls on it.

## Dependent and independent

`dependent()` (the default) stops later direct children after any non-passing outcome, including `ABORTED`.
`independent()` attempts every eligible direct child in order. Both are failure-continuation policies, not concurrency
switches, and they affect only the direct children of the task that declares them.

## Attributes

| Attribute | Meaning |
| --- | --- |
| `timeout(Duration)` | Cooperative deadline for the task and its subtree |
| `retry(RetryPolicy)` | Bounded re-attempt of a non-success status |
| `step(Repeat.builder(name).maxIterations(n).until(id))` | Bounded intentional replay with an optional stop predicate |
| `onlyIf(id)` | Runtime condition evaluated after admission; the hook returns `boolean` or `Boolean` |
| `isolated(lockName)` | Exclusive logical lock held for the task's lifetime |
| `tags(String…)` | Runtime context and result metadata |
| `shuffle(seed)` / `shuffle()` | Reproducible child order, recorded in the result |

## Next

- [Lifecycle](../core-concepts/elements) — how fixture ownership and finalization work.
- [Discovery](../core-concepts/discovery) — how factories become a root definition.
- [Data-driven testing](../core-concepts/data-driven-testing) — typed matrices built with a loop.
