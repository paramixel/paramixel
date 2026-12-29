---
title: Builder Variants
description: Sequential and parallel builder views, and repetition as a setting.
---

# Builder Variants

There are two node kinds. Each is a public type with a static `builder` factory, and `build()` returns that node type.

| Node | Builder | Created by | Extra policy methods |
| --- | --- | --- | --- |
| `Sequential` | `SequentialBuilder` | `Sequential.builder(name)` | `independent()` |
| `Parallel` | `ParallelBuilder` | `Parallel.builder(name)` | `pool(Pool)`, `parallelism(int)` |

Repetition is not a node kind: any task carries `.repeat(RepeatPolicy)` as a setting.

## Sequential

```java
Sequential.builder("Validation")
        .independent()
        .step("checkA", Validation::checkA)
        .step("checkB", Validation::checkB);
```

A sequential task is dependent by default: the first non-passing child stops later siblings. With `independent()`,
every eligible child runs in order. If `checkA` fails and `checkB` passes, both run and the group aggregates `FAILED`.

## Parallel

```java
final var matrix = Parallel.builder("Environments").pool(Pool.named("environments"));
for (final var environment : environments) {
    matrix.step(Sequential.builder(environment.name())
            .bind(ENVIRONMENT, environment)
            .step("verify", MySuite::verify));
}
```

Every direct child holds one permit from the pool for its whole lifetime. A `Parallel` with no `pool(...)` gets its own
anonymous pool, sized by `parallelism(n)` when set and otherwise by `paramixel.parallelism`; the two capacity methods
are mutually exclusive. Use a named pool only when several nodes must share one budget.

## Repetition

```java
Sequential.builder("readiness")
        .repeat(RepeatPolicy.builder()
                .maxIterations(5)
                .until(MySuite::ready)
                .backoff(Backoff.fixed(Duration.ofMillis(250)))
                .build())
        .step("probe", MySuite::probe);
```

`maxIterations` is mandatory and bounds the repetition between 1 and 10,000. Each iteration is a distinct attempt in
the result tree, and a repeated task owns its context scope, so every iteration starts with an empty scope. The optional
`until` predicate is a `RepeatCondition` receiving the iteration's status and returning `true` to stop.
