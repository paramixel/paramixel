---
title: Discovery
description: How annotated factories become a validated root definition.
---

# Discovery

Discovery validates the matched provider declarations, invokes them to produce definitions, and compiles the composed
plan before executing task callbacks.

## Annotations

| Annotation | Purpose |
| --- | --- |
| `@Paramixel.TaskFactory` | `public static`, no parameters or one `Configuration`, returns a `TaskSource`: a `Task` or a builder |
| `@Paramixel.BeforeRun` | Runs before the discovered factories; gates them |
| `@Paramixel.AfterRun` | Runs after the started run, even when a factory failed |
| `@Paramixel.Disabled` | Excludes a factory or run hook |
| `@Paramixel.Tag` | Selection and reporting metadata; inherited by the factory's root task tags |
| `@Paramixel.Priority` | Discovery and run-hook ordering for a class (declared on the type) |

```java
@Paramixel.TaskFactory
public static Task factory() {
    final var root = Parallel.builder("Environments").pool(Pool.named("environments"));
    for (final var environment : environments) {
        root.step(Sequential.builder(environment.name())
                .bind(ENVIRONMENT, environment)
                .step("verify", MySuite::verify));
    }
    return root.build();
}
```

A factory may return a built `Task` or any builder (`TaskBuilder`), because both implement `TaskSource`; the framework
builds a builder. A factory returning `null` is an explicit skip, reported as a `FACTORY_SKIPPED` warning that names
the method. If every selected factory returns `null`, `paramixel.failIfNoTests` decides the exit code. Any other
invalid shape — not `public static`, parameters other than the sole `Configuration`, or a return type other than
`TaskSource` — fails the run with `CompilationException` **before** any discovered test code runs.

- A class declares at most one `@Paramixel.TaskFactory` method, counting factories inherited from superclasses. A
  subclass overrides an inherited factory by redeclaring a method with the same name and parameter shape.
- There is no anchor class: hooks are method references, so the definition never names a class to resolve identifiers
  against.
- A method cannot be both `@Paramixel.TaskFactory` and a run hook.
- Definition validation failures reported as `CompilationException` retain their `Diagnostic` list in either return
  form.

## Configuration-driven structure

A factory may declare one `Configuration` parameter to receive the run's effective configuration. That is the same
object `Context.configuration()` exposes, and it has already been validated before the factory is invoked, so the
factory can decide what to author rather than only what the authored tasks do:

```java
@Paramixel.TaskFactory
public static Task factory(final Configuration configuration) {
    final var environments = configuration
            .getString("example.environments")
            .map(value -> value.split(","))
            .orElse(new String[] {"postgres"});
    final var root = Parallel.builder("Environments").pool(Pool.named("environments"));
    for (final var environment : environments) {
        root.step(Sequential.builder(environment.trim()).step("verify", MySuite::verify));
    }
    return root.build();
}
```

- The parameter is optional; a no-parameter factory is unchanged, and the return type is independent of it, so all
  combinations of `Task` or a builder with or without the parameter are accepted.
- The type must be exactly `org.paramixel.api.Configuration`; any other parameter count or type fails discovery.
- Combining the parameter with a `null` return lets a factory opt out of contributing a definition at all.
- `@BeforeRun` and `@AfterRun` methods also accept no parameters or one `Configuration` parameter.

## Composed structure

```
Paramixel (independent sequential root)
  run (dependent sequential)
    BeforeRun hooks (when any)
    tasks (parallel, pool "discovery")    ← discovered factories
  AfterRun hooks (when any)
```

- `@BeforeRun` and `@AfterRun` methods are `public static`, take no parameters or one `Configuration`, and return a
  `TaskSource`; returning `null` skips the hook with a warning. Hooks are ordered by `@Paramixel.Priority` on the
  declaring class (higher first), then by package, class, and method name; `AfterRun` hooks run in reverse of that
  order.
- A failing or skipping `BeforeRun` hook skips the factories.
- `AfterRun` hooks still run after a started run. A failing hook does not prevent the remaining `AfterRun` hooks from
  running.
- When no factory contributes a task, nothing is composed and no `BeforeRun` or `AfterRun` task runs. If factories
  exist but all return `null`, the `@BeforeRun` methods have already been invoked to obtain their definitions.
- `tasks` is the fail-fast scope: with `paramixel.failFast=true`, a failed factory (`FAILED`, including a timeout)
  stops admitting later ones. A skipped or aborted factory does not. Fail-fast applies only to discovery runs;
  `Runner.run(TaskSource)` ignores it.
- Capacity of the `discovery` pool defaults to `paramixel.parallelism`; override it with
  `Runner.Builder.pool(Pool.named("discovery"), n)` or `paramixel.parallelism.discovery`. A named pool with no
  configured capacity uses `paramixel.parallelism`.

## Direct execution versus discovery

`Runner.run(TaskSource)` executes exactly the supplied definition — a `Task` or a builder: no classpath scan, no run
hooks, no selection. Discovery happens only through `Runner.run()` and `Runner.run(Selector)`.

## Selection

`Selector` filters by package tree, class, and tag patterns. The selector passed to `Runner.run(Selector)` is used
exactly as given; if it ignores configured `paramixel.match.*` keys, the runner reports a
`SELECTOR_IGNORES_CONFIGURATION` diagnostic instead of merging them silently. When nothing matches, the run reports
`SKIPPED` and `paramixel.failIfNoTests` (default `true`) decides the exit code.

Tag selection reads the factory's annotations. On its discovered root occurrence, Paramixel appends missing annotation
tags after builder tags, skipping duplicates. The merged list appears in `Context.tags()` and `TaskResult.tags()`.

Standalone `@BeforeRun` and `@AfterRun` methods are run-wide. A method carrying both `@TaskFactory` and a run-hook
annotation is rejected when selected as a factory and is otherwise ignored.
