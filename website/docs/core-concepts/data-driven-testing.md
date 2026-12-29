---
title: Data-Driven Testing
description: Typed matrices without casts or repeated class tokens.
---

# Data-Driven Testing

A matrix is a loop over the items while the definition is authored. Each item produces its own builder, bindings, and
hooks, so every item can hold a different fixture type with no casts and no repeated class token.

```java
private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);

final var root = Parallel.builder("Environments").pool(Pool.named("environments"));
for (final var environment : environments) {
    root.step(Sequential.builder(environment.name())
            .bind(ENVIRONMENT, environment)
            .before("start", MySuite::start)
            .step("verify", MySuite::verify)
            .after("stop", MySuite::stop));
}
Parallel definition = root.build();
```

## Rules

- Iteration order is preserved; a set or map with nondeterministic iteration order is the caller's choice and is not
  presented as stable.
- The loop runs while the definition is authored. It may capture application objects, but must not run test hooks,
  create fixtures, or acquire runtime resources: those belong in the branch's `before` task.
- `step(TaskSource)` snapshots the task immediately, so a branch helper can be built and then passed in.
- Heterogeneous branches are allowed: one item may bind `A` and another bind `B`, with no casts.

## Shuffling

```java
final var matrix = Parallel.builder("Matrix").pool(Pool.named("environments")).shuffle();
for (final var environment : environments) {
    matrix.step(Sequential.builder(environment.name())
            .bind(ENVIRONMENT, environment)
            .step("verify", MySuite::verify));
}
Parallel definition = matrix.build();
```

`shuffle()` opts the task's direct children into shuffling. There is no per-task seed: the single seed comes from
`Runner.Builder.shuffle(long)` or is generated for the run and reported in `Result.shuffleSeed()`. Shuffling reorders
admission for the task's direct children, and the resolved order is recorded on the node's `TaskResult`
(`executionOrder()`). The same definition plus run seed always yields the same order.

## Sharing state

Each branch owns its own context scope, and a value bound on a branch is visible only inside that branch. Cross-branch
mutable state in a static field is shared and unsynchronized; if branches run in parallel, guard it or use `isolated`.
