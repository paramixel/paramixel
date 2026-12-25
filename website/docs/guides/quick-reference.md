---
title: Quick Reference
description: The 7.0 authoring and execution surface on one page.
---

# Quick Reference

## Imports

```java
import org.paramixel.api.*;
import org.paramixel.api.exception.*;
import org.paramixel.api.selector.*;
import org.paramixel.api.support.*;
```

## Authoring

```java
private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);

final var root = Parallel.builder("Matrix").pool(Pool.named("environments"));
for (final var env : environments) {
    root.step(Sequential.builder(env.name())
            .bind(ENVIRONMENT, env)
            .before("start", MySuite::start)
            .step(Sequential.builder("checks")
                    .step("health", MySuite::health)
                    .step("metrics", MySuite::metrics))
            .after("stop", MySuite::stop));
}
Parallel definition = root.build();

private static void health(final Context context) {
    context.require(ENVIRONMENT).checkHealth();
}
```

| Call | Meaning |
| --- | --- |
| `Sequential.builder(name)` | Sequential node; dependent by default, add `.independent()` for all-run continuation |
| `Parallel.builder(name)` | Parallel node; add `.pool(Pool.named("p"))` for a shared named budget or `.parallelism(n)` for an anonymous pool |
| `.repeat(RepeatPolicy…)` | Bounded repetition setting on any task: `RepeatPolicy.times(n)` or builder with `maxIterations`, `until`, `backoff` |
| `.bind(Key, value)` / `.bind(Binder)` | Plan parameter: a value that already exists at build time |
| `.before(name, hook)` / `.before(TaskSource)` | One setup slot; compose several phases with a sequential subtree |
| `.after(name, hook)` / `.after(TaskSource)` | One cleanup slot; runs once the node has started, whatever failed; may be declared any time |
| `.step(name, hook)` | Leaf child task whose hook is a `Hook` method reference or lambda |
| `.step(TaskSource)` | Child subtree, snapshotted immediately |
| `.independent()` | Sequential failure continuation; dependent is the default, and parallel has neither |
| `.onlyIf(Condition)` | Runtime condition; the method reference takes `Context` and returns `boolean` |
| `.retry(RetryPolicy…)` | Bounded re-attempt; `retryOn` takes `Outcome` |
| `.timeout(Duration)` | Cooperative deadline |
| `.isolated("lock")` | Exclusive logical lock |
| `.shuffle()` / `.tags(…)` | Ordering using the run seed and metadata |
| `.build()` | Immutable snapshot of the concrete node type |

Settings, `before`, and `bind` must be declared before the first `step(...)`. Each of them may be called at most once
per builder.

## Running

```java
final var configuration = Configuration.defaultConfiguration();
final int exitCode;
try (Runner runner = Runner.builder()
        .configuration(configuration)
        .pool(Pool.named("environments"), 3)
        .listener(Listener.defaultListener(configuration))
        .build()) {
    exitCode = runner.run(definition).exitCode();
}
System.exit(exitCode);
```

`Runner.run(TaskSource)` accepts a built `Task` or a builder. `Runner.run(Selector)` and `Runner.run()` discover
factories.

## Outcomes and statuses

`Outcome` values: `PASSED`, `SKIPPED`, `ABORTED`, `CANCELED`, `FAILED`; severity
`FAILED > CANCELED > ABORTED > SKIPPED > PASSED`. `Status` wraps an `Outcome` with an optional message and throwable.

## Signals

```java
throw FailException.fail("assertion");
throw SkipException.skip("not applicable");
throw AbortException.abort("precondition");
```

## Configuration

| Key | Default |
| --- | --- |
| `paramixel.parallelism` | processors |
| `paramixel.parallelism.<pool>` | `paramixel.parallelism` |
| `paramixel.workers` | processors |
| `paramixel.shutdown.graceMillis` | `10000` |
| `paramixel.failureOnSkip` / `failureOnAbort` | `true` |
| `paramixel.failIfNoTests` | `true` |
| `paramixel.failFast` | `false` |

The remaining keys — `paramixel.ansi`, `paramixel.report.file`, `paramixel.match.*`, and `paramixel.listener.*` — are
listed in [Properties](../configuration/properties).
