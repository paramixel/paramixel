---
title: Runner
description: Compile a definition, execute it with bounded concurrency, and report the result.
---

# Runner

```java
Runner runner = Runner.builder()
        .configuration(Configuration.defaultConfiguration())
        .pool(Pool.named("environments"), 3)
        .listener(listener)
        .build();

Result direct = runner.run(definition);       // Task or builder; no discovery, no run hooks
Result discovered = runner.run(selector);     // discover exactly this selection
Result configured = runner.run();             // use the configured selection
int exitCode = direct.exitCode();
```

`Runner` is `AutoCloseable`. `close()` requests cooperative cancellation of an active run, including one that is still
discovering factories, and is idempotent. A closed runner rejects further runs. Discovery checks cancellation between
provider calls. A provider already invoked can finish its current call. When it returns normally and cancellation is
observed before compilation, the runner discards partial definitions, does not signal discovery completion, and returns
`CANCELED` with no root and exit code `1`. Provider exceptions still surface.

## Entry points

| Method | Behavior |
| --- | --- |
| `run(TaskSource)` | Executes the supplied definition, which may be a built `Task` or a builder. No classpath scan and no `@BeforeRun`/`@AfterRun`. |
| `run(Selector)` | Discovers factories with exactly that selector. A configured `paramixel.match.*` key the selector does not use is reported as a warning instead of being merged silently. |
| `run()` | Discovers with the configured selection. |

## Contract

- **One run at a time per instance.** A concurrent call throws `IllegalStateException`; independent runners may run
  concurrently and share no mutable framework state.
- **Validation first.** Malformed runner flags throw `ConfigurationException` before provider or task callbacks run.
  Discovery invokes providers to produce definitions. Definition and plan validation complete before task callbacks run.
  A `CompilationException` surfaces regardless of the factory return type; an invalid factory or run-hook method shape
  is also reported as a `CompilationException`.
- **Synchronous completion.** A normal run returns after every occurrence settled and every finalizer ran.
- **Non-quiescent runs.** A run whose callback ignored cancellation past the grace period returns with
  `result.isQuiescent() == false`, withheld cleanup, and a non-zero exit code.
- **Pool capacity precedence.** `Runner.Builder.pool(Pool, int)` → `paramixel.parallelism.<name>` →
  `paramixel.parallelism`. A capacity is a cap, not a reservation: it creates no threads and does not guarantee
  concurrency, and `paramixel.workers` separately bounds execution threads, so a capacity above that limit adds no
  concurrency.

## Builder

```java
Runner.Builder builder = Runner.builder()
        .configuration(configuration)
        .pool(Pool.named("environments"), 3)
        .listener(listener)
        .shuffle(seed);          // or shuffle() to generate a seed
```

`shuffle` sets the single run seed used by every task that opts in with `.shuffle()`. The effective seed is reported
in `Result.shuffleSeed()`; when the builder is not told to shuffle, the runner still records a generated seed so the
result always carries one.

## Launcher and exit codes

`Launcher` is the command-line entry point. `Launcher.execute(String...)` runs discovery and returns the exit code
without terminating the JVM; `Launcher.main(String[])` calls `System.exit` with it. It accepts only `--help` or `-h`;
any other nonblank argument is a usage error. Select a subset with `paramixel.match.*` or by calling `Runner` with a
`Selector` from your own `main` method.

| Exit code | Meaning |
| --- | --- |
| `0` | The run passed under the configured exit policy, or help was requested |
| `1` | The run failed, was canceled, reporting was incomplete, or the exit policy mapped it to failure |
| `2` | A usage error, or a configuration, definition, or discovery error that prevented the run from starting |

## Next

- [Result](../api/result) — the outcome tree.
- [Listener](../api/listener) — event delivery.
