---
title: Troubleshooting
description: Common failures and the invariant behind them.
---

# Troubleshooting

## "Task 'suite': timeout(...) must be called before the first step(...)"

Builder settings (`before`, `bind`, `onlyIf`, `tags`, `shuffle`, `timeout`, `retry`, `repeat`, `isolated`, `independent`,
`pool`, `parallelism`) must be called before the first `step(...)`. Move them up the chain so the builder reads in
execution order; only `after(...)` may be called at any time.

## "Task 'suite': timeout(...) has already been called"

Each setting and each hook slot may be called at most once per builder. Compose several setup or cleanup phases into one
task, for example `.after(Sequential.builder("cleanup").independent().step("stop-app", ...).step("stop-db", ...))`.

## "Duplicate bind name on task 'suite': environment"

A node bound the same key name twice, either with `bind(key, value)` or a `Binder`, or bound two keys with the same name
and different types. Names must be unique per node. Two keys with the same name on different nodes are allowed and the
nearest declaration wins.

## "Pool 'x' is already active on this ancestry path"

Nested groups named the same pool. Use a different pool name for nested groups, or leave `pool(...)` off so each
`Parallel` uses its own anonymous pool. The restriction is intentional so a capacity change cannot turn a passing plan
into a deadlock.

## "Context entry ... holds X but Y was requested" / `ContextException` on a typed key

`require(key)` and `find(key)` check the stored value against the key's type, and a missing entry fails `require`.
Use a `Key<T>` whose type matches the stored value, and use `find(key)` where absence is expected — typically in an
`after` task releasing whatever a partial `before` managed to store.

## `put(...)` or `remove(...)` throws `ContextException`

The key name is declared with `bind` in a visible scope. A binding is a plan parameter and cannot be overridden or
removed by runtime state. Use a distinct key for runtime state created in a `before` task.

## Everything is `SKIPPED`

- A dependent sequence stops after the first non-passing child, including `ABORTED` and `SKIPPED`.
- An `onlyIf(...)` condition evaluated to false.
- A `before` task failed, so its children were skipped.
- A discovery run had `paramixel.failFast=true` and an earlier factory failed.

Inspect the child `reason()` and the parent `phases()`; a skipped child always carries an explicit reason.

## `result.isQuiescent()` is false

A callback ignored interruption after a timeout or cancellation. Cleanup was withheld on purpose to avoid touching
resources that are still being mutated, permits remain held, and the exit code is non-zero. Fix the callback to honor
interruption (for example, let `InterruptedException` propagate).

## A listener exception broke reporting but not the test

Listener failures are isolated and recorded as `LISTENER_FAILURE` diagnostics. Check `result.diagnostics()` and the
`onDiagnostic` callback.

## Nothing was discovered

`Runner.run()` with no matching `@Paramixel.TaskFactory` reports `SKIPPED` and fails by default
(`paramixel.failIfNoTests=true`). Check the selector, `@Disabled`, and tag filters. A factory that returns `null` is an
explicit skip and is reported with a `FACTORY_SKIPPED` diagnostic.
