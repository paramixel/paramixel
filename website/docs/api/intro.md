---
title: API Overview
description: The public surface of Paramixel 7.
---

# API Overview

The public API is `org.paramixel.api`, with sub-packages for exceptions, selectors, and support types.

| Type | Role |
| --- | --- |
| `Task` | The immutable definition: a sealed interface implemented by `Sequential` and `Parallel` |
| `Sequential`, `Parallel` | The two node kinds, each with a static `builder` factory |
| `TaskBuilder`, `SequentialBuilder`, `ParallelBuilder` | Authoring |
| `Hook`, `Condition`, `RepeatCondition` | The functional interfaces a definition refers to as method references or lambdas |
| `TaskSource` | Anything that produces a `Task`: a built task or a builder |
| `Key`, `Binder`, `Bindings` | Typed context keys and reusable binding contributors |
| `Pool` | Logical concurrency budget (a value object) |
| `Context` | Per-occurrence metadata plus the scope's typed state store |
| `Configuration` | Typed access to configuration properties |
| `Runner` | Compile, schedule, report; one run at a time |
| `Result`, `TaskResult`, `PhaseResult`, `Failure`, `Diagnostic` | Immutable outcome model |
| `Outcome`, `Status` | The outcome enum and the immutable status value wrapping it |
| `TaskPhase` | Lifecycle phases reported by events |
| `Listener`, `TaskEvent` | Event contract |
| `Paramixel` | Discovery annotations: `@TaskFactory`, `@BeforeRun`, `@AfterRun`, `@Priority`, `@Disabled`, `@Tag`, `@Tags` |
| `Launcher` | CLI entry point that owns `System.exit` |
| `Version` | The framework version string |
| `selector.Selector` | Discovery selection |
| `support.RetryPolicy`, `support.RepeatPolicy`, `support.Backoff` | Retry and repetition policies and delay schedules |
| `exception.*` | `ParamixelException` and its subtypes; see [Exceptions](../api/exception-reference) |

## Minimal example

```java
private static final Key<String> BROWSER = Key.of("browser", String.class);

@Paramixel.TaskFactory
public static Task factory() {
    return Sequential.builder("Smoke tests")
            .step("ping", SmokeTest::ping)
            .step("version", SmokeTest::version)
            .build();
}

private static void ping(final Context context) {
    // ...
}

private static void version(final Context context) {
    // ...
}

try (Runner runner = Runner.builder().build()) {
    Result result = runner.run(factory());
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
