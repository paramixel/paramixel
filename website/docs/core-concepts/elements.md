---
title: Lifecycle and Scope
description: Fixture ownership, phases, finalization order, and failure precedence.
---

# Lifecycle and Scope

## Fixture ownership

A fixture is an ordinary object a hook creates and stores in the context under a typed `Key`. There is no instance type
and no factory the framework owns: the `before` task builds it, the steps read it by key, and the `after` task releases
it. Data that already exists when the plan is built is declared with `bind` instead, so it is also reported as a plan
parameter.

```java
private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);
private static final Key<Scenario> FIXTURE = Key.of("fixture", Scenario.class);

Sequential.builder("scenario")
        .bind(ENVIRONMENT, environment)
        .before("start", MySuite::start)
        .step("verify", MySuite::verify)
        .after("stop", MySuite::stop);

private static void start(final Context context) {
    final var fixture = new Scenario(context.require(ENVIRONMENT));
    context.put(FIXTURE, fixture);
    fixture.start();
}

private static void stop(final Context context) {
    context.find(FIXTURE).ifPresent(Scenario::stop);
}
```

- The fixture belongs to the scope of the group that created it, so every descendant resolves it and parallel siblings
  never share one.
- Task hooks run only after plan compilation, when the occurrence is admitted. Bound values are rendered when the
  definition is built; discovery providers run before compilation to obtain definitions.
- An `after` task uses `find`, so a partially completed `before` task cannot mask the original failure.
- A `before` hook that throws must clean up objects it acquired but never stored, because Paramixel can only release
  what a later `after` hook can `find`.

## Phases

```
admission → condition → before → children (or leaf hook) → after → terminal
```

| Situation | Scope | Normal work | After | Terminal |
| --- | --- | --- | --- | --- |
| Never admitted | absent | never | never | `SKIPPED`/`CANCELED` with reason |
| Condition false | absent | never | never | `SKIPPED` with reason |
| `before` task fails | present | children skipped | runs | failure preserved |
| Hook or child fails | present | dependent siblings skipped | runs | aggregate |
| `after` task fails | present | already settled | — | cleanup failure retained |
| Success | present | normal | runs | `PASSED` |

A node has one `before` slot and one `after` slot. Each slot is always a task and runs as an occurrence under its
owner: the console and report trees show it there with a `[before]` or `[after]` marker (`Slot.BEFORE`/`Slot.AFTER` in
the result), and a subtree slot keeps its own children beneath it. The slot is part of the owner's scope chain, so a
value it `put`s inside a `Sequential` is visible to the owner's steps, while a value written inside a `Parallel` branch
stays in that branch.

## Scope and sharing

- A scope owner is the run root, every direct child of a `Parallel` group, and every task carrying `retry` or `repeat`.
- A bound value is visible from the node that declared it downward, nearest declaration first. Bindings are plan
  parameters: `put` on a bound key name throws `ContextException`, and `remove` cannot delete a binding.
- A parallel group's children each own a scope, so they never see each other's entries. The fixture decides what is
  thread-safe; Paramixel does not synchronize shared objects.
- Objects that are not thread-safe belong in separate child scopes or behind `isolated(lockName)`.

## Failure precedence

The operation's failure is primary. Later finalization failures are appended in attempt order, and the original stack
trace is never replaced. A parent aggregates `FAILED > CANCELED > ABORTED > SKIPPED > PASSED`.

## No implicit closing

Paramixel does not close a fixture merely because it implements `AutoCloseable`. Use the `after` slot so ownership and
the exact release point stay explicit and cannot double-close.
