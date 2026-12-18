---
title: API Overview
description: The public surface of Paramixel 7.
---

# API Overview

The public API is `org.paramixel.api`, with sub-packages for exceptions, selectors, and support types.

| Type | Role |
| --- | --- |
| `Task` | The immutable definition: a sealed interface |
| `Sequential`, `Parallel`, `Repeat` | The three built node types, each with static `builder` factories |
| `TaskBuilder`, `SequentialBuilder`, `ParallelBuilder`, `RepeatBuilder` | Authoring |
| `PhaseHook`, `TaskCallback` | A node's `before`/`after` slot and a resolved hook callback |
| `Pool` | Logical concurrency budget (a value object) |
| `Context` | Per-occurrence metadata plus the scope's state store |
| `Configuration` | Typed access to configuration properties |
| `Runner` | Compile, schedule, report; one run at a time |
| `Result`, `TaskResult`, `PhaseResult`, `Failure` | Immutable outcome tree |
| `Status` | Immutable status value; `Status.Kind` is the enum |
| `ExecutionMode`, `TaskPhase` | Enumerations |
| `Listener`, `TaskEvent` | Event contract |
| `Paramixel` | Discovery annotations and `@Paramixel.Id` |
| `Launcher` | CLI entry point that owns `System.exit` |
| `Version` | The framework version string |
| `selector.Selector` | Discovery selection |
| `support.RetryPolicy`, `support.RepeatPolicy`, `support.Backoff` | Retry and repetition policies and delay schedules |
| `exception.*` | `ParamixelException` and its subtypes; see [Exceptions](../api/exception-reference) |

## Minimal example

```java
SequentialBuilder definition = Sequential.builder(SmokeTest.class, "Smoke tests")
        .step("ping")
        .step("version");

@Paramixel.Id("ping")
public static void ping(final Context context) {
    // ...
}

@Paramixel.Id("version")
public static void version(final Context context) {
    // ...
}

try (Runner runner = Runner.builder().build()) {
    Result result = runner.run(definition);
    System.exit(result.exitCode());
}
```

## Guarantees that shape the API

1. Definitions are immutable and lazy.
2. Runner flags are validated before discovery providers are invoked. Plan validation completes before task callbacks
   run; discovery providers run first to obtain the definitions.
3. Pools are logical budgets, not thread pools.
4. Waiting never occupies a worker thread.
5. Timeouts are cooperative; non-quiescent work is reported honestly.
6. `Result` is a single immutable source of truth for console, file, and integration reporting.
